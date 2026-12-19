package com.stashoptimizer.data.arc

import com.stashoptimizer.core.arc.ArcParsing
import com.stashoptimizer.core.model.ExtraItem
import com.stashoptimizer.core.model.StashSize
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.paste.ItemMatcher
import com.stashoptimizer.core.plan.ArcProgress
import com.stashoptimizer.core.plan.Needs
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

/** What a sync found, shown for checking before anything is saved. */
data class SyncReview(
    val rows: Map<String, Int>,
    /** Names ARC Tracker sent that couldn't be matched at all; left out. */
    val unmatched: List<String>,
    /** Items in your stash that game data doesn't know yet: saved as placeholders with stack size 1. */
    val placeholders: Map<String, ExtraItem>,
    val capacity: Int?,
    val moduleLevels: Map<String, Int>,
    val benchLevels: Map<String, Int>,
    val needs: Map<String, Int>,
    val readFromGameAt: Long?,
    /** Parts that couldn't be read (for example a missing scope), in plain English. The stash still loads. */
    val warnings: List<String>,
    val takenAt: Long,
)

/** Pulls stash, stash size, workshop levels, quest states and project phases from ARC Tracker. */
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
        val catalog = gameData.catalog()
        return fetch(keys, catalog)
    }

    // Internal so tests can run the whole pipeline without the Android Keystore.
    internal suspend fun fetch(keys: ArcKeys, catalog: GameCatalog): ArcResult<SyncReview> {
        val entries = ArrayList<com.stashoptimizer.core.arc.ArcStashEntry>()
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

        val warnings = ArrayList<String>()
        fun <T> soft(r: ArcResult<T>): T? = when (r) {
            is ArcResult.Ok -> r.value
            is ArcResult.Failed -> {
                // A missing scope or empty section shouldn't block loading the stash.
                if (r.error !is ArcError.NoData) warnings += r.error.message
                null
            }
        }
        val levels = soft(client.hideout(keys))?.let { ArcParsing.hideoutLevels(it) }.orEmpty()
        val quests = soft(client.incompleteQuests(keys))?.let { ArcParsing.questStates(it, assumeOpen = true) }.orEmpty()
        val projects = soft(client.projects(keys))?.let { ArcParsing.projects(it) }.orEmpty()

        val matcher = ItemMatcher(catalog.items)
        val rows = LinkedHashMap<String, Int>()
        val unmatched = ArrayList<String>()
        val placeholders = LinkedHashMap<String, ExtraItem>()
        for (e in entries) {
            val id = matcher.match(e.id, e.name)
            val rawId = e.id
            when {
                id != null -> rows[id] = (rows[id] ?: 0) + e.qty
                rawId != null -> {
                    placeholders[rawId] = ExtraItem(e.name ?: rawId, e.type ?: "Misc", e.value ?: 0, e.stackSize ?: 1)
                    rows[rawId] = (rows[rawId] ?: 0) + e.qty
                }
                else -> unmatched += e.name ?: "?"
            }
        }

        val needs = Needs.compute(
            ArcProgress(
                moduleLevels = levels,
                quests = quests,
                projectPhasesDone = projects.associate { it.id to it.phasesDone },
                projectContributed = projects.associate { it.id to it.contributed },
            ),
            catalog.modules, catalog.quests, catalog.projects,
        )
        val craftBenchIds = catalog.craftBenches.map { it.first }.toSet()
        return ArcResult.Ok(
            SyncReview(
                rows = rows,
                unmatched = unmatched,
                placeholders = placeholders,
                capacity = capacity ?: levels[STASH_MODULE]?.takeIf { it > 0 }?.let(StashSize::forLevel),
                moduleLevels = levels,
                benchLevels = levels.filterKeys { it in craftBenchIds },
                needs = needs,
                readFromGameAt = readAt,
                warnings = warnings.distinct(),
                takenAt = System.currentTimeMillis(),
            ),
        )
    }

    /** Saves a reviewed sync: replaces or adds to the stash and updates stash size, workshop levels and needs. */
    suspend fun apply(review: SyncReview, rows: Map<String, Int>, replace: Boolean, label: String = "ARC Tracker sync") {
        state.update(label) { s ->
            StateOps.load(s, rows, replace).copy(
                capacity = review.capacity?.takeIf { it > 0 } ?: s.capacity,
                benchLevels = s.benchLevels + review.benchLevels,
                arcNeeds = review.needs,
                extraItems = s.extraItems + review.placeholders.filterKeys { it in rows },
            )
        }
        db.snapshots().insert(
            SyncSnapshotEntity(
                takenAt = review.takenAt,
                readFromGameAt = review.readFromGameAt,
                capacity = review.capacity,
                stash = review.rows,
                moduleLevels = review.moduleLevels,
                needs = review.needs,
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
        private const val STASH_MODULE = "stash"
    }
}
