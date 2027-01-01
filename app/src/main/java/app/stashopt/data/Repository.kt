package app.stashopt.data

import android.content.Context
import android.util.AtomicFile
import app.stashopt.core.*
import app.stashopt.net.ArcTrackerClient
import app.stashopt.net.MetaForgeClient
import app.stashopt.security.KeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.FileOutputStream
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** How the last game data refresh went, kept for the Settings status card. */
data class RefreshStatus(
    val lastTryAt: Long = 0,
    val lastOkAt: Long = 0,
    /** Plain reason the last try failed, or null when it worked (or never ran). */
    val lastError: String? = null,
    /** App version code that last refreshed successfully. */
    val okVersion: Int = 0,
    /** Set when the app replaced old saved data with the copy that came with it. */
    val switchNote: String? = null,
)

/** One row of the check-before-saving list. */
/**
 * What a stash sync brings besides items: perk research goals done, stacks in overflow, and the
 * overflow items matched to MetaForge ids (null when ARC Tracker sent no overflow list).
 */
data class SyncExtras(val perks: Set<String>, val overflow: Int?, val overflowItems: Map<String, Int>? = null, val overflowUnmatched: Int = 0)

data class ReviewRow(val key: String, val label: String, val qty: Int, val matched: String?)

class Repository(private val ctx: Context, val vault: KeyVault) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val profilePrefs = ctx.getSharedPreferences("profiles", Context.MODE_PRIVATE)
    private val _profiles = MutableStateFlow(readProfiles())
    /** The game accounts, and which one is open. Each has its own state file and API key. */
    val profiles: StateFlow<ProfileList> = _profiles.asStateFlow()
    private fun stateFileFor(id: String): AtomicFile = AtomicFile(File(ctx.filesDir, Profiles.stateFile(id)))
    private var stateFile: AtomicFile = stateFileFor(_profiles.value.active)
    private val dataFile = AtomicFile(File(ctx.filesDir, "gamedata.json"))
    private val questsFile = AtomicFile(File(ctx.filesDir, "arctracker-quests.json"))
    private val lock = Mutex()
    private val refreshLock = Mutex()
    private val prefs = ctx.getSharedPreferences("gamedata", Context.MODE_PRIVATE)

    private val _status = MutableStateFlow(readStatus())
    val refreshStatus: StateFlow<RefreshStatus> = _status.asStateFlow()

    private fun readStatus() = RefreshStatus(
        lastTryAt = prefs.getLong("try_at", 0),
        lastOkAt = prefs.getLong("ok_at", 0),
        lastError = prefs.getString("error", null),
        okVersion = prefs.getInt("ok_version", 0),
        switchNote = prefs.getString("switch_note", null),
    )

    private fun saveStatus(s: RefreshStatus) {
        _status.value = s
        prefs.edit().putLong("try_at", s.lastTryAt).putLong("ok_at", s.lastOkAt).putString("error", s.lastError)
            .putInt("ok_version", s.okVersion).putString("switch_note", s.switchNote).apply()
    }

    init { vault.active = _profiles.value.active }

    private fun readProfiles(): ProfileList = Profiles.clean(try {
        profilePrefs.getString("list", null)?.let { json.decodeFromString(ProfileList.serializer(), it) }
    } catch (e: Exception) { null })

    private fun saveProfiles(l: ProfileList) {
        val c = Profiles.clean(l)
        _profiles.value = c
        vault.active = c.active
        profilePrefs.edit().putString("list", json.encodeToString(ProfileList.serializer(), c)).apply()
    }

    val metaForge = MetaForgeClient(vault)
    val arcTracker = ArcTrackerClient(vault)

    private val _data = MutableStateFlow<GameData?>(null)
    val data: StateFlow<GameData?> = _data.asStateFlow()
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()
    @Volatile private var matcher: Matcher? = null
    private val history = ArrayDeque<AppState>()
    @Volatile var loaded = false
        private set

    suspend fun ensureLoaded() = lock.withLock {
        if (loaded) return@withLock
        withContext(Dispatchers.IO) {
            val choice = DataChoice.choose(readCachedData(), readBundledData())
            val d = withQuests(withFurniture(choice.data), bundledQuests())
            if (choice.note != null) {
                // The saved copy is old or incomplete: remove it so it can't come back.
                try { dataFile.delete() } catch (_: Exception) { }
                saveStatus(_status.value.copy(switchNote = choice.note))
            }
            setData(d)
            _state.value = StateSanitizer.clean(readStateFile(stateFile), d)
        }
        loaded = true
    }

    /** Problems with the saved stash files that the user must hear about. Read by the view model. */
    val problems = Channel<String>(Channel.CONFLATED)

    /** An account's saved state, empty when it has none. A file that can't be read is set aside as <name>.bad<time>, never overwritten. */
    private fun readStateFile(f: AtomicFile): AppState = try {
        json.decodeFromString(AppState.serializer(), String(f.readFully(), Charsets.UTF_8))
    } catch (e: Exception) {
        if (f.baseFile.exists()) {
            val kept = f.baseFile.renameTo(File(f.baseFile.path + ".bad" + System.currentTimeMillis()))
            problems.trySend("A saved stash couldn't be read, so that account starts empty." + if (kept) " The damaged file was kept." else "")
        }
        AppState()
    }

    /** Saves all of [states] or, when one can't be written, none of them: then it throws. */
    private fun writeStateFiles(states: List<Pair<AtomicFile, AppState>>) {
        val started = ArrayList<Pair<AtomicFile, FileOutputStream>>()
        try {
            for ((f, s) in states) {
                val out = f.startWrite()
                started += f to out
                out.write(json.encodeToString(AppState.serializer(), s).toByteArray(Charsets.UTF_8))
                out.fd.sync() // finishWrite hides a failed sync
            }
        } catch (e: Exception) {
            for ((f, out) in started) f.failWrite(out)
            throw e
        }
        for ((f, out) in started) f.finishWrite(out)
    }

    /** Saves one account's state. False when it couldn't be written; the user is told. */
    private suspend fun persist(f: AtomicFile, s: AppState): Boolean = withContext(Dispatchers.IO) {
        try { writeStateFiles(listOf(f to s)); true } catch (e: Exception) {
            problems.trySend("Your last change couldn't be saved. Check that the phone has free storage, then change something again.")
            false
        }
    }

    /** Only with [lock] held. */
    private fun savedState(id: String): AppState =
        if (id == _profiles.value.active) _state.value else StateSanitizer.clean(readStateFile(stateFileFor(id)), _data.value)

    private suspend fun stateOf(id: String): AppState = lock.withLock { withContext(Dispatchers.IO) { savedState(id) } }

    // ---- Accounts ----

    /** Opens another account. Every screen follows; undo starts fresh, and switching isn't an undo step. */
    suspend fun switchProfile(id: String): Unit = lock.withLock {
        val l = _profiles.value
        if (id == l.active || l.profiles.none { it.id == id }) return@withLock
        withContext(Dispatchers.IO) {
            saveProfiles(Profiles.switch(l, id))
            stateFile = stateFileFor(id)
            history.clear()
            _state.value = StateSanitizer.clean(readStateFile(stateFile), _data.value)
        }
    }

    /** Adds an account (with its API key when given) and opens it. Returns an error to show, or null. */
    suspend fun addProfile(name: String, apiKey: String?): String? {
        val id = lock.withLock {
            when (val r = Profiles.add(_profiles.value, name)) {
                is Profiles.Change.Bad -> return r.why
                is Profiles.Change.Ok -> try {
                    // Ids are used again: without a key, make sure none is left from a removed account.
                    if (apiKey != null) vault.set(app.stashopt.security.KeyKind.ARC_USER, apiKey, r.id)
                    else vault.clear(app.stashopt.security.KeyKind.ARC_USER, r.id)
                    withContext(Dispatchers.IO) {
                        // A new account starts empty.
                        writeStateFiles(listOf(stateFileFor(r.id) to AppState()))
                        saveProfiles(r.list.copy(active = _profiles.value.active))
                    }
                    r.id
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    return "Couldn't save the new account on this phone. Check that it has free storage, or restart it, then try again."
                }
            }
        }
        switchProfile(id)
        return null
    }

    suspend fun renameProfile(id: String, name: String): String? = lock.withLock {
        when (val r = Profiles.rename(_profiles.value, id, name)) {
            is Profiles.Change.Bad -> r.why
            is Profiles.Change.Ok -> { saveProfiles(r.list); null }
        }
    }

    /** Removes an account: its saved stash and its API key are deleted. */
    suspend fun removeProfile(id: String): String? {
        val r = lock.withLock {
            when (val r = Profiles.remove(_profiles.value, id)) {
                is Profiles.Change.Bad -> return@withLock r
                is Profiles.Change.Ok -> {
                    val wasActive = _profiles.value.active == id
                    withContext(Dispatchers.IO) {
                        saveProfiles(r.list)
                        deleteStateFile(id)
                        if (wasActive) {
                            stateFile = stateFileFor(r.list.active)
                            history.clear()
                            _state.value = StateSanitizer.clean(readStateFile(stateFile), _data.value)
                        }
                    }
                    r
                }
            }
        }
        if (r is Profiles.Change.Bad) return r.why
        clearKeyOf(id)
        return null
    }

    /** Deletes a removed account's API key. */
    private suspend fun clearKeyOf(id: String) {
        try { vault.clear(app.stashopt.security.KeyKind.ARC_USER, id) } catch (e: java.io.IOException) {
            problems.trySend("An account was removed, but its API key couldn't be deleted from this phone. Delete that key on arctracker.io.")
        }
    }

    private fun deleteStateFile(id: String) {
        val f = stateFileFor(id)
        f.delete()
        ctx.filesDir.listFiles { x -> x.name.startsWith(f.baseFile.name + ".bad") }?.forEach { it.delete() }
    }

    /** Every account's saved state, the open one included, for the switcher and backups. */
    suspend fun allStates(): List<ProfileState> = lock.withLock {
        withContext(Dispatchers.IO) {
            val l = _profiles.value
            l.profiles.map { p -> ProfileState(p.id, p.name, savedState(p.id)) }
        }
    }

    /** Puts synced data into one account, open or not. Never an undo step. */
    private suspend fun syncInto(id: String, fn: (AppState) -> AppState): Unit = lock.withLock {
        if (id == _profiles.value.active) { updateOpen(record = false, fromSync = true, fn = fn); return@withLock }
        if (_profiles.value.profiles.none { it.id == id }) return@withLock
        withContext(Dispatchers.IO) {
            val before = savedState(id)
            val after = StateSanitizer.clean(fn(before), _data.value)
            if (after != before) persist(stateFileFor(id), after)
        }
    }

    /** Game data saved before 2.0 has no furniture goals: add them from the bundled catalogue. */
    private fun withFurniture(d: GameData): GameData = if (d.goals.any { it.g == Groups.FURNITURE }) d else try {
        GameDataBuilder.validate(d.copy(goals = d.goals + Workshop.furnitureGoals(bundledWorkshop(), Matcher(d.items))))
    } catch (e: Exception) { d }

    /**
     * Quest hand-ins come from ARC Tracker (2.3): it lists every quest, MetaForge's list is stale.
     * Quests ARC Tracker knows replace MetaForge's; MetaForge-only quests stay.
     */
    private fun withQuests(d: GameData, quests: List<ArcQuests.Quest>): GameData = if (quests.isEmpty()) d else try {
        GameDataBuilder.validate(ArcQuests.apply(d, quests))
    } catch (e: Exception) { d }

    /** The last quest list a refresh downloaded, else the copy bundled with the app. */
    private fun bundledQuests(): List<ArcQuests.Quest> = try {
        questsFile.takeIf { it.baseFile.exists() }?.let { ArcQuests.parse(String(it.readFully(), Charsets.UTF_8)) }.orEmpty()
    } catch (e: Exception) { emptyList() }.ifEmpty {
        try {
            ArcQuests.parse(ctx.assets.open("arctracker-quests.json").use { it.readBytes().toString(Charsets.UTF_8) })
        } catch (e: Exception) { emptyList() }
    }

    private fun saveQuests(q: List<ArcQuests.Quest>) {
        val out = try { questsFile.startWrite() } catch (e: Exception) { return }
        try {
            out.write(ArcQuests.trim(q, java.time.Instant.now().toString()).toByteArray(Charsets.UTF_8)); questsFile.finishWrite(out)
        } catch (e: Exception) { questsFile.failWrite(out) }
    }

    private fun setData(d: GameData) { _data.value = d; matcher = Matcher(d.items) }

    private fun readCachedData(): GameData? = try {
        if (dataFile.baseFile.exists()) GameDataBuilder.decode(String(dataFile.readFully(), Charsets.UTF_8)).takeIf { it.items.isNotEmpty() } else null
    } catch (e: Exception) { null }

    private fun readBundledData(): GameData =
        GameDataBuilder.decode(ctx.assets.open("gamedata.json").use { it.readBytes().toString(Charsets.UTF_8) })

    fun bundledCommunity(): JsonObject =
        Json.parseToJsonElement(ctx.assets.open("community.json").use { it.readBytes().toString(Charsets.UTF_8) }) as JsonObject

    fun bundledWorkshop(): WorkshopData =
        Workshop.parseBundled(ctx.assets.open("arctracker.json").use { it.readBytes().toString(Charsets.UTF_8) })

    // ---- State changes with undo (last 40) ----

    /**
     * Changes the open account's state. [fromSync] keeps ARC Tracker's used-slot count; any other
     * change to the stash list drops it, since it no longer describes the list. With [profile], nothing
     * happens when another account is open by now. [fn] can run more than once: it must only depend on
     * its input. Returns false when the change was left out or couldn't be saved.
     */
    suspend fun update(record: Boolean = true, fromSync: Boolean = false, profile: String? = null, fn: (AppState) -> AppState): Boolean = lock.withLock {
        if (profile != null && profile != _profiles.value.active) false else updateOpen(record, fromSync, fn)
    }

    /** Only with [lock] held. A change that isn't an undo step also goes into the undo copies, so undo doesn't take it away. */
    private suspend fun updateOpen(record: Boolean, fromSync: Boolean, fn: (AppState) -> AppState): Boolean {
        fun next(s: AppState) = fn(s).let { StateSanitizer.clean(if (fromSync) it else StashSize.afterEdit(s, it), _data.value) }
        val before = _state.value
        val after = next(before)
        if (!record) withContext(Dispatchers.Default) { for (i in history.indices) history[i] = next(history[i]) }
        if (after == before) return true
        if (record) { history.addLast(before); while (history.size > 40) history.removeFirst() }
        _state.value = after
        return persist(stateFile, after)
    }

    suspend fun undo(): Boolean = lock.withLock {
        // A background sync can make an undo copy the same as the stash now: skip those.
        var prev = history.removeLastOrNull()
        while (prev != null && prev == _state.value) prev = history.removeLastOrNull()
        if (prev == null) return@withLock false
        _state.value = prev
        persist(stateFile, prev)
        true
    }

    // ---- Matching ----

    /** [byWords]: also accept a name that is only close. For pasted lists, which the user checks; never for synced items. */
    fun match(id: String?, name: String?, byWords: Boolean, manual: Map<String, String> = _state.value.manualMatches): String? =
        matcher?.match(id, name, manual, byWords)

    fun reviewRows(entries: List<Pair<Pair<String?, String?>, Int>>, byWords: Boolean, manual: Map<String, String> = _state.value.manualMatches): List<ReviewRow> {
        val merged = LinkedHashMap<String, ReviewRow>()
        for ((idName, qty) in entries) {
            val (id, name) = idName
            val key = Matcher.manualKey(id ?: name ?: continue)
            val m = match(id, name, byWords, manual)
            val label = name ?: id ?: "?"
            val prev = merged[key]
            merged[key] = ReviewRow(key, label, Limits.qty((prev?.qty ?: 0).toLong() + qty), m)
        }
        return merged.values.toList()
    }

    /** Puts rows into the stash of [profile], if that account is still open. */
    suspend fun applyRows(profile: String, rows: List<ReviewRow>, replace: Boolean, capacity: Int?, fromSync: Boolean, used: Int? = null, extras: SyncExtras? = null): Boolean {
        val now = System.currentTimeMillis()
        return update(fromSync = fromSync, profile = profile) { s -> withRows(s, rows, replace, capacity, fromSync, used, now).let { if (extras != null) withExtras(it, extras) else it } }
    }

    /** Perks researched (marked done with the sync badge), the overflow count and overflow items, from the stash sync. */
    private fun withExtras(s: AppState, e: SyncExtras): AppState =
        GoalStates.syncDone(s, e.perks).copy(arcOverflow = e.overflow ?: 0, overflow = e.overflowItems ?: emptyMap(), overflowUnmatched = e.overflowUnmatched)

    /**
     * The stash with the rows put in. A sync sets the stash size when ARC Tracker reports one, and
     * keeps its used-slot count only when the list was replaced and every row matched.
     */
    private fun withRows(s: AppState, rows: List<ReviewRow>, replace: Boolean, capacity: Int?, fromSync: Boolean, used: Int?, now: Long): AppState {
        val add = HashMap<String, Int>()
        for (r in rows) { val id = r.matched ?: continue; add[id] = Limits.qty((add[id] ?: 0).toLong() + r.qty) }
        val inv = if (replace) add else HashMap(s.inv).also { m -> add.forEach { (k, v) -> m[k] = Limits.qty((m[k] ?: 0).toLong() + v) } }
        val withInv = s.copy(inv = inv, lastSync = if (fromSync) now else s.lastSync)
        return if (fromSync) StashSize.afterSync(withInv, capacity, used.takeIf { replace }, now)
        else if (capacity != null) withInv.copy(slots = Limits.slots(capacity)) else withInv
    }

    suspend fun rememberMatch(profile: String, key: String, id: String) = update(record = false, profile = profile) { it.copy(manualMatches = it.manualMatches + (key to id)) }

    // ---- ARC Tracker ----

    data class Synced(val rows: List<ReviewRow>, val capacity: Int?, val raw: String, val used: Int? = null, val extras: SyncExtras? = null)

    suspend fun fetchStash(profile: String): Synced = withContext(Dispatchers.IO) {
        val r = arcTracker.fetchStash(profile)
        val manual = stateOf(profile).manualMatches
        val d = _data.value
        val split = if (d != null && r.overflowEntries != null) ArcTrackerParser.splitOverflow(r.overflowEntries, d) else null
        val perks = (d?.let { ArcTrackerParser.perkGoals(r.research, it) } ?: emptySet()) + split?.perks.orEmpty()
        // Real overflow items (2.4): matched like stash rows, kept apart from the stash (read-only, waiting).
        val over = split?.real?.let { real ->
            HashMap<String, Int>().also { m -> for (row in reviewRows(real.map { (it.id to it.name) to it.qty }, byWords = false, manual)) row.matched?.let { id -> m[id] = Limits.qty((m[id] ?: 0).toLong() + row.qty) } }
        }
        val unmatched = split?.real?.count { match(it.id, it.name, byWords = false, manual) == null } ?: 0
        Synced(reviewRows(r.entries.map { (it.id to it.name) to it.qty }, byWords = false, manual), r.capacity, r.rawFirstPage, r.used, SyncExtras(perks, r.overflow ?: split?.real?.size, over, unmatched))
    }

    /**
     * Background sync: for every account with an API key, replaces the stash with what ARC Tracker
     * has (skipping unmatched items) and reads workshop levels. Throws only if every account failed.
     */
    suspend fun backgroundSync() {
        ensureLoaded()
        var failure: Exception? = null
        var anyOk = false
        for (p in _profiles.value.profiles) {
            if (!arcTracker.hasKeys(p.id)) continue
            try {
                val s = fetchStash(p.id)
                val now = System.currentTimeMillis()
                syncInto(p.id) { st -> withRows(st, s.rows, true, s.capacity, true, s.used, now).let { x -> s.extras?.let { withExtras(x, it) } ?: x } }
                syncHideout(p.id)
                syncProgress(p.id)
                anyOk = true
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                failure = e
            }
        }
        if (!anyOk) failure?.let { throw it }
    }

    /**
     * Reads the player's workshop levels from ARC Tracker and applies them: sets each station's
     * level and marks its upgrades up to that level as done. Returns a short note, or null when
     * the levels were applied. Never throws.
     */
    suspend fun syncHideout(profile: String = vault.active): String? = withContext(Dispatchers.IO) {
        val d = _data.value ?: return@withContext null
        val body = try { arcTracker.fetchUserHideout(profile) } catch (e: Exception) {
            return@withContext if (e is app.stashopt.net.HttpFailure && e.code == 403)
                "To fill in workshop levels automatically, make a new ARC Tracker API key with Stash and Hideout ticked."
            else "Couldn't read your workshop levels from ARC Tracker, so they weren't changed."
        }
        if (d.stations.isEmpty()) return@withContext NO_STATIONS_NOTE
        val levels = Workshop.parseUserHideout(body, d.stations)
            ?: return@withContext "ARC Tracker's workshop answer couldn't be read, so your levels weren't changed. Try Update game data, then read your levels again."
        val stashLevel = Workshop.userModuleLevel(body, "stash")
        syncInto(profile) { s ->
            // Rooms come from the Outpost layout once it syncs; until then, one room per Research Station level.
            val rooms = if (s.outpostFrom.isEmpty()) UserSync.outpostRoomsDone(levels["research_station"] ?: 0, d.goals) else emptySet()
            val doneIds = d.goals.filter { g -> g.st != null && g.lv in 1..(levels[g.st] ?: 0) }.map { it.id } + rooms
            GoalStates.syncDone(s.copy(bench = s.bench + levels, benchSynced = levels, arcStashLevel = stashLevel ?: s.arcStashLevel), doneIds)
        }
        null
    }

    /** What the last progress sync read, and which scopes were missing. Raw bodies are kept for the debug screen. */
    data class ProgressResult(val done: Int, val missingScopes: List<String>, val failed: List<String>, val raw: Map<String, String>, val outpostNote: String? = null, val outpostNeedsCode: Boolean = false)

    /**
     * Reads quests, projects, blueprints and profile from ARC Tracker and marks what is done.
     * Each part is optional: a missing scope (403) or an unreadable answer only skips that part.
     */
    suspend fun syncProgress(profile: String = vault.active): ProgressResult = withContext(Dispatchers.IO) {
        val d = _data.value ?: return@withContext ProgressResult(0, emptyList(), emptyList(), emptyMap())
        val m = matcher ?: Matcher(d.items)
        val missing = ArrayList<String>(); val failed = ArrayList<String>(); val raw = LinkedHashMap<String, String>()
        suspend fun get(path: String, scope: String, params: Map<String, String> = emptyMap()): String? = try {
            arcTracker.fetchUser(path, params, profile).also { raw[path] = it.take(6000) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (e is app.stashopt.net.HttpFailure && e.code == 403) missing += scope else failed += path
            null
        }
        val done = HashSet<String>()
        get("quests", "Quests", mapOf("filter" to "completed"))?.let { done += UserSync.doneQuests(it, d.goals, assumeDone = true) }
        get("projects", "Projects")?.let { done += UserSync.doneProjectPhases(it, d.goals) }
        var learned: Set<String>? = null
        get("blueprints", "Blueprints", mapOf("filter" to "learned"))?.let { val (items, goals) = UserSync.learnedBlueprints(it, d, m, assumeLearned = true); learned = items; done += goals }
        var loadout: UserSync.Loadout? = null
        get("loadout", "Loadout")?.let { loadout = UserSync.loadout(it, m, stateOf(profile).manualMatches) { id -> d.byId[id]?.t } }
        var player: Pair<String?, Int?> = null to null
        get("profile", "Profile")?.let { player = UserSync.profile(it) }
        var progress: Map<String, List<Int>>? = null
        get("quests", "Quests", mapOf("filter" to "incomplete"))?.let { progress = UserSync.questProgress(it, d.goals) }
        // The website's /api/me routes (game level, designs, private Outpost) refuse apps: they want the
        // website's own client header (live check 2026-12-21), so the app no longer calls them.
        syncInto(profile) { s ->
            GoalStates.syncDone(s, done).copy(
                learned = learned ?: s.learned,
                loadout = loadout?.sections ?: s.loadout, loadoutMods = loadout?.mods ?: s.loadoutMods,
                player = player.first ?: s.player, playerLevel = player.second ?: s.playerLevel,
                // ARC Tracker's incomplete list has no objective counts (live check, 2.3): an answer without
                // counts clears old ones, so no stale "a/b objectives" line stays behind.
                questProgress = progress ?: s.questProgress,
            )
        }
        val outpost = syncOutpost(profile)
        outpost.raw?.let { raw["outpost"] = it.take(6000) }
        ProgressResult(done.size, missing, failed, raw, outpost.note, outpost.needsCode)
    }

    /** How an Outpost sync went: a note for the Outpost tab (null = synced) and the raw body for the debug screen. */
    data class OutpostResult(val note: String?, val raw: String?, val needsCode: Boolean = false)

    /**
     * Outpost furniture, rooms and station levels, from the public share code the user pasted
     * (/api/v1/outposts/{code}). ARC Tracker's private Outpost route is website-only. Never throws.
     */
    suspend fun syncOutpost(profile: String = vault.active): OutpostResult = withContext(Dispatchers.IO) {
        val d = _data.value ?: return@withContext OutpostResult(null, null)
        var raw: String? = null
        var layout: OutpostLayout? = null
        var from = ""
        val code = stateOf(profile).outpostCode.takeIf { it.isNotEmpty() }
        if (code != null) {
            try {
                raw = arcTracker.fetchOutpost(code)
                layout = OutpostSync.parse(raw, d.goals, d.stations); from = "code"
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                return@withContext OutpostResult(
                    if (e is app.stashopt.net.HttpFailure && e.code == 404) "ARC Tracker has no public Outpost with code $code. Check the code, or make the Outpost public again."
                    else "Couldn't read your Outpost from ARC Tracker, so furniture counts weren't changed.", raw)
            }
        }
        val l = layout ?: return@withContext OutpostResult(
            if (code == null) null else "ARC Tracker's Outpost answer couldn't be read, so furniture counts weren't changed.", raw, needsCode = code == null)
        val now = System.currentTimeMillis()
        syncInto(profile) { s ->
            val shown = OutpostSync.displayed(l, matcher ?: Matcher(d.items))
            val withFurn = OutpostSync.owned(s, l.furniture).let { if (l.decorations.isNotEmpty()) it.copy(out = shown) else it }
            val bench = s.bench + l.stations.filter { (k, v) -> v > (s.bench[k] ?: -1) }
            val roomsDone = OutpostSync.roomsDone(l.rooms.size, d.goals)
            GoalStates.syncDone(withFurn.copy(bench = bench, outpostFrom = from,
                outpostStats = OutpostStats(l.rooms.size, l.pieces, l.stations.size, l.worth ?: 0, l.tier ?: "", now)), roomsDone)
        }
        OutpostResult(null, raw)
    }

    /** Saves the share code of the user's public Outpost (blank clears it) and syncs from it. */
    suspend fun setOutpostCode(text: String, profile: String = vault.active): OutpostResult {
        val code = OutpostSync.code(text) ?: ""
        update(record = false, profile = profile) { it.copy(outpostCode = code, outpostFrom = if (code.isEmpty() && it.outpostFrom == "code") "" else it.outpostFrom) }
        return if (code.isEmpty()) OutpostResult(null, null) else syncOutpost(profile)
    }

    // ---- Game data refresh ----

    sealed interface RefreshResult {
        data class Ok(val items: Int, val goals: Int, val dropped: Int, val workshopLive: Boolean, val health: DataHealth) : RefreshResult
        data class Kept(val why: String) : RefreshResult
    }

    /**
     * True when the app should fetch game data by itself: this app version hasn't refreshed yet,
     * the data is more than 7 days old, or it is missing a part.
     */
    fun needsAutoRefresh(versionCode: Int, now: Long = System.currentTimeMillis()): Boolean {
        val d = _data.value ?: return false
        val st = _status.value
        // After a failed try, wait before trying again by itself, so a bad connection doesn't
        // bring the same error back on every launch. Update game data in Settings still works any time.
        if (st.lastError != null && now - st.lastTryAt in 0 until RETRY_AFTER_FAIL_MS) return false
        return st.okVersion != versionCode || now - maxOf(d.metaforgeAt, st.lastOkAt) > STALE_MS || !DataHealth.of(d).complete
    }

    /**
     * Runs one refresh at a time and records how it went. Throws on network failure, after
     * saving the reason for the Settings status card.
     */
    suspend fun refreshGameData(versionCode: Int, progress: (String) -> Unit): RefreshResult = refreshLock.withLock {
        val started = System.currentTimeMillis()
        try {
            val r = doRefresh(progress)
            val st = _status.value
            saveStatus(when (r) {
                is RefreshResult.Ok -> st.copy(lastTryAt = started, lastOkAt = System.currentTimeMillis(), lastError = null, okVersion = versionCode, switchNote = null)
                is RefreshResult.Kept -> st.copy(lastTryAt = started, lastError = r.why)
            })
            r
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            saveStatus(_status.value.copy(lastTryAt = started, lastError = app.stashopt.net.Errors.metaForge(e)))
            throw e
        }
    }

    private suspend fun doRefresh(progress: (String) -> Unit): RefreshResult = withContext(Dispatchers.IO) {
        ensureLoaded()
        val items = metaForge.fetchAll("items", components = true, maxPages = 40) { progress("Getting the latest game data from MetaForge: items, page $it…") }
        val quests = metaForge.fetchAll("quests", components = false, maxPages = 10) { progress("Getting the latest game data from MetaForge: quests, page $it…") }
        progress("Downloading workshop and project costs from ARC Tracker…")
        val hideout = try { Workshop.parseHideout(arcTracker.fetchPublic("hideout")) } catch (e: Exception) { null }
        val projects = try { Workshop.parseProjects(arcTracker.fetchPublic("projects")) } catch (e: Exception) { null }
        val workshop = Workshop.merge(bundledWorkshop(), hideout, projects, System.currentTimeMillis())
        progress("Downloading quest hand-ins from ARC Tracker…")
        val liveQuests = try { ArcQuests.parse(arcTracker.fetchPublic("quests")) } catch (e: Exception) { emptyList() }
        val arcQuests = liveQuests.ifEmpty { bundledQuests() }
        val oldHealth = _data.value?.let { DataHealth.of(it) }
        progress("Checking the data…")
        val (built, rep) = GameDataBuilder.build(items, quests, bundledCommunity(), System.currentTimeMillis(), workshop)
        val d = withQuests(built, arcQuests)
        val old = _data.value
        if (d.items.isEmpty() || (old != null && d.items.size < old.items.size * 0.8)) {
            return@withContext RefreshResult.Kept("The new data had far fewer items than before (${d.items.size} vs ${old?.items?.size}), so the app kept the data it had.")
        }
        if (oldHealth != null && !DataHealth.of(d).covers(oldHealth)) {
            return@withContext RefreshResult.Kept("The new data was missing ${DataHealth.of(d).missing.joinToString(", ")}, so the app kept the data it had.")
        }
        val validated = GameDataBuilder.validate(d)
        val out = dataFile.startWrite()
        try {
            out.write(GameDataBuilder.encode(validated).toByteArray(Charsets.UTF_8)); dataFile.finishWrite(out)
        } catch (e: Exception) { dataFile.failWrite(out); throw e }
        if (liveQuests.isNotEmpty()) saveQuests(liveQuests)
        lock.withLock { setData(validated); _state.value = StateSanitizer.clean(_state.value, validated) }
        progress("Fetching pictures for new items…")
        try { fetchMissingIcons(items, validated) } catch (_: Exception) { }
        RefreshResult.Ok(validated.items.size, validated.goals.size, rep.dropped, hideout != null || projects != null, DataHealth.of(validated))
    }

    // ---- Icons for items that aren't bundled (added by a refresh) ----

    private val iconClient by lazy { app.stashopt.net.Http.clientFor("static.metaforge.app") { emptyMap() } }

    private fun hasIcon(id: String): Boolean =
        File(ctx.filesDir, "icons/$id.webp").exists() || try { ctx.assets.open("icons/$id.webp").close(); true } catch (e: Exception) { false }

    /** Downloads at most 150 missing pictures from MetaForge's image host. No keys are sent; size is capped. */
    private fun fetchMissingIcons(raw: List<JsonObject>, d: GameData) {
        val dir = File(ctx.filesDir, "icons").apply { mkdirs() }
        val urls = raw.mapNotNull { o ->
            val id = (o["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.lowercase() ?: return@mapNotNull null
            val u = (o["icon"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
            id to u
        }.toMap()
        var n = 0
        for (it in d.items) {
            if (n >= 150) break
            if (hasIcon(it.id)) continue
            val url = urls[it.id]?.toHttpUrlOrNull() ?: continue
            if (url.scheme != "https" || url.host != "static.metaforge.app") continue
            n++
            val bytes = try {
                iconClient.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { r ->
                    val body = r.body ?: return@use null
                    if (!r.isSuccessful || body.contentLength() > 3_000_000) null
                    else body.source().let { src -> if (src.request(3_000_001)) null else src.buffer.readByteArray() }
                }
            } catch (e: Exception) { null } ?: continue
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) continue
            val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
            val small = android.graphics.Bitmap.createScaledBitmap(bmp, 112, 112, true)
            File(dir, "${it.id}.webp").outputStream().use { out ->
                @Suppress("DEPRECATION")
                small.compress(if (android.os.Build.VERSION.SDK_INT >= 30) android.graphics.Bitmap.CompressFormat.WEBP_LOSSY else android.graphics.Bitmap.CompressFormat.WEBP, 80, out)
            }
            app.stashopt.ui.Icons2.forget(it.id)
        }
    }

    companion object {
        const val STALE_MS = 7L * 24 * 60 * 60 * 1000
        const val RETRY_AFTER_FAIL_MS = 6L * 60 * 60 * 1000
        const val NO_STATIONS_NOTE = "Your game data has no workshop stations to put your levels on. Update game data, then read your levels again."
    }

    // ---- Backup ----

    suspend fun exportBackup(): String = Backup.encodeAll(allStates(), _profiles.value.active, System.currentTimeMillis())
    fun readBackup(text: String): Backup.Result = Backup.decode(text, _data.value)

    /**
     * Restores a backup. An old one-account backup goes into the open account (an undo step).
     * A backup with accounts replaces every account; keys of accounts that stay are kept, and
     * keys of accounts the backup doesn't have are deleted. False when it couldn't be saved: then a
     * backup with accounts has changed nothing.
     */
    suspend fun restore(r: Backup.Result.Ok): Boolean {
        if (r.profiles.isEmpty()) return update { r.state }
        val gone = lock.withLock {
            withContext(Dispatchers.IO) {
                val old = _profiles.value.profiles.map { it.id }
                val keep = r.profiles.map { it.id }.toSet()
                try { writeStateFiles(r.profiles.map { stateFileFor(it.id) to StateSanitizer.clean(it.state, _data.value) }) }
                catch (e: Exception) { return@withContext null }
                old.filter { it !in keep }.forEach(::deleteStateFile)
                saveProfiles(ProfileList(r.profiles.map { Profile(it.id, it.name) }, r.active))
                stateFile = stateFileFor(_profiles.value.active)
                history.clear()
                _state.value = StateSanitizer.clean(readStateFile(stateFile), _data.value)
                old.filter { it !in keep }
            }
        } ?: return false
        for (id in gone) clearKeyOf(id)
        return true
    }
}
