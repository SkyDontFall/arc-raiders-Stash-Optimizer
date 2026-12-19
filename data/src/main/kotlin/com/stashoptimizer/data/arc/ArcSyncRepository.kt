package com.stashoptimizer.data.arc

import com.stashoptimizer.core.arc.ArcParsing
import com.stashoptimizer.core.arc.ArcStashEntry
import com.stashoptimizer.core.model.ExtraItem
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.paste.ItemMatcher
import com.stashoptimizer.data.db.StashDatabase
import com.stashoptimizer.data.db.SyncSnapshotEntity
import com.stashoptimizer.data.gamedata.GameCatalog
import com.stashoptimizer.data.gamedata.GameDataRepository
import com.stashoptimizer.data.keys.ArcKeys
import com.stashoptimizer.data.keys.SecureKeyStore
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.state.StateRepository
import javax.inject.Inject
import javax.inject.Singleton

/** A stash line ARC Tracker sent that matched no item: it can be matched by hand. */
data class UnmatchedLine(
    /** What a hand-made match is remembered under: the ARC Tracker id, or [ItemMatcher.nameKey] of the name. */
    val key: String,
    val name: String,
    val qty: Int,
    /** True when ARC Tracker gave an id: until it's matched it's kept as a placeholder in [SyncReview.rows]. */
    val hasId: Boolean,
)

/** What a sync found, shown for checking before anything is saved. */
data class SyncReview(
    val rows: Map<String, Int>,
    /** Lines that matched no item. Those with an id are also in [rows] as placeholders; those without are left out. */
    val unmatched: List<UnmatchedLine>,
    /** Items in your stash that game data doesn't know yet: saved as placeholders with stack size 1. */
    val placeholders: Map<String, ExtraItem>,
    val capacity: Int?,
    val readFromGameAt: Long?,
    val takenAt: Long,
)

/**
 * Loads the stash and stash size from ARC Tracker: the only thing ARC Tracker is used for. Item names are matched to
 * MetaForge items (ARC Tracker writes `heavy_ammo`, MetaForge `heavy-ammo`), using matches you made by hand first.
 */
@Singleton
class ArcSyncRepository @Inject constructor(
    private val client: ArcTrackerClient,
    private val keyStore: SecureKeyStore,
    private val gameData: GameDataRepository,
    private val state: StateRepository,
    private val prefs: AppPrefs,
    private val db: StashDatabase,
) {
    val lastReplies get() = client.lastReplies

    suspend fun fetch(): ArcResult<SyncReview> {
        val keys = keyStore.keys() ?: return ArcResult.Failed(ArcError.MissingKeys)
        return fetch(keys, gameData.catalog(), state.current().idOverrides)
    }

    // Internal so tests can run the whole pipeline without the Android Keystore.
    internal suspend fun fetch(keys: ArcKeys, catalog: GameCatalog, overrides: Map<String, String> = emptyMap()): ArcResult<SyncReview> {
        val entries = ArrayList<ArcStashEntry>()
        var capacity: Int? = null
        var readAt: Long? = null
        val perPage = 500
        for (page in 1..MAX_PAGES) {
            when (val r = client.stashPage(keys, page, perPage)) {
                is ArcResult.Failed -> return r
                is ArcResult.Ok -> {
                    val p = ArcParsing.stashPage(r.value)
                    entries += p.entries
                    capacity = capacity ?: p.capacity
                    readAt = readAt ?: p.readFromGameAt
                    val more = p.hasMore ?: (p.entries.size >= perPage)
                    if (!more || p.entries.isEmpty()) break
                }
            }
        }
        return ArcResult.Ok(review(entries, catalog, overrides, capacity, readAt))
    }

    private fun review(
        entries: List<ArcStashEntry>,
        catalog: GameCatalog,
        overrides: Map<String, String>,
        capacity: Int?,
        readAt: Long?,
    ): SyncReview {
        val matcher = ItemMatcher(catalog.items, overrides)
        val rows = LinkedHashMap<String, Int>()
        val placeholders = LinkedHashMap<String, ExtraItem>()
        val unmatched = LinkedHashMap<String, UnmatchedLine>()
        for (e in entries) {
            val id = matcher.match(e.id, e.name)
            val rawId = e.id
            when {
                id != null -> rows[id] = (rows[id] ?: 0) + e.qty
                rawId != null -> {
                    placeholders[rawId] = ExtraItem(e.name ?: rawId, e.type ?: "Misc", e.value ?: 0, e.stackSize ?: 1)
                    rows[rawId] = (rows[rawId] ?: 0) + e.qty
                    val prev = unmatched[rawId]
                    unmatched[rawId] = UnmatchedLine(rawId, e.name ?: rawId, (prev?.qty ?: 0) + e.qty, hasId = true)
                }
                else -> {
                    val name = e.name ?: continue
                    val key = ItemMatcher.nameKey(name)
                    val prev = unmatched[key]
                    unmatched[key] = UnmatchedLine(key, name, (prev?.qty ?: 0) + e.qty, hasId = false)
                }
            }
        }
        return SyncReview(rows, unmatched.values.toList(), placeholders, capacity, readAt, System.currentTimeMillis())
    }

    /**
     * Matches an unmatched line to [itemId] by hand: moves its amount onto that item in the review and remembers the
     * choice for every later sync.
     */
    suspend fun match(review: SyncReview, line: UnmatchedLine, itemId: String): SyncReview {
        state.update("Matched ${line.name}", undoable = false) { StateOps.rememberMatch(it, line.key, itemId) }
        val rows = LinkedHashMap(review.rows)
        // A placeholder's amount may have been changed (or set to 0) in the review; use that.
        val qty = if (line.hasId) rows.remove(line.key) ?: 0 else line.qty
        if (qty > 0) rows[itemId] = (rows[itemId] ?: 0) + qty
        return review.copy(
            rows = rows,
            unmatched = review.unmatched - line,
            placeholders = review.placeholders - line.key,
        )
    }

    /** Saves a reviewed sync: replaces or adds to the stash and sets the stash size. */
    suspend fun apply(review: SyncReview, rows: Map<String, Int>, replace: Boolean, label: String = "ARC Tracker sync") {
        state.update(label) { s ->
            StateOps.load(s, rows, replace).copy(
                capacity = review.capacity?.takeIf { it > 0 } ?: s.capacity,
                extraItems = s.extraItems + review.placeholders.filterKeys { it in rows },
            )
        }
        db.snapshots().insert(
            SyncSnapshotEntity(
                takenAt = review.takenAt,
                readFromGameAt = review.readFromGameAt,
                capacity = review.capacity,
                stash = review.rows,
            ),
        )
        db.snapshots().prune()
        prefs.recordSync(review.takenAt, review.readFromGameAt)
    }

    /** For background sync: fetch and replace the stash without a review step. */
    suspend fun syncNow(): ArcError? = when (val r = fetch()) {
        is ArcResult.Failed -> {
            prefs.recordSyncError(r.error.message)
            r.error
        }
        is ArcResult.Ok -> {
            apply(r.value, r.value.rows, replace = true, label = "Background sync")
            null
        }
    }

    data class KeyTest(val ok: Boolean, val message: String)

    /** The Test button: one small stash request with the saved keys. */
    suspend fun testKeys(): KeyTest {
        val keys = keyStore.keys() ?: return KeyTest(false, ArcError.MissingKeys.message)
        return when (val r = client.stashPage(keys, page = 1, perPage = 1)) {
            is ArcResult.Ok -> KeyTest(true, "Both keys work. ARC Tracker can read your stash.")
            is ArcResult.Failed -> when (r.error) {
                is ArcError.NoData -> KeyTest(true, "Your keys work, but ARC Tracker has no stash for you yet. Open the ARC Tracker app so it can read your stash.")
                else -> KeyTest(false, r.error.message)
            }
        }
    }

    companion object {
        private const val MAX_PAGES = 20
    }
}
