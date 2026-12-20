package app.stashopt.data

import android.content.Context
import android.util.AtomicFile
import app.stashopt.core.*
import app.stashopt.net.ArcTrackerClient
import app.stashopt.net.MetaForgeClient
import app.stashopt.security.KeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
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
data class ReviewRow(val key: String, val label: String, val qty: Int, val matched: String?)

class Repository(private val ctx: Context, val vault: KeyVault) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val stateFile = AtomicFile(File(ctx.filesDir, "state.json"))
    private val dataFile = AtomicFile(File(ctx.filesDir, "gamedata.json"))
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
            val d = choice.data
            if (choice.note != null) {
                // The saved copy is old or incomplete: remove it so it can't come back.
                try { dataFile.delete() } catch (_: Exception) { }
                saveStatus(_status.value.copy(switchNote = choice.note))
            }
            setData(d)
            val s = try {
                if (stateFile.baseFile.exists()) json.decodeFromString(AppState.serializer(), String(stateFile.readFully(), Charsets.UTF_8)) else AppState()
            } catch (e: Exception) { AppState() }
            _state.value = StateSanitizer.clean(s, d)
        }
        loaded = true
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

    val canUndo get() = history.isNotEmpty()

    suspend fun update(record: Boolean = true, fn: (AppState) -> AppState) = lock.withLock {
        val before = _state.value
        val after = StateSanitizer.clean(fn(before), _data.value)
        if (after == before) return@withLock
        if (record) { history.addLast(before); while (history.size > 40) history.removeFirst() }
        _state.value = after
        persist(after)
    }

    suspend fun undo(): Boolean = lock.withLock {
        val prev = history.removeLastOrNull() ?: return@withLock false
        _state.value = prev
        persist(prev)
        true
    }

    private suspend fun persist(s: AppState) = withContext(Dispatchers.IO) {
        val out = stateFile.startWrite()
        try {
            out.write(json.encodeToString(AppState.serializer(), s).toByteArray(Charsets.UTF_8))
            stateFile.finishWrite(out)
        } catch (e: Exception) { stateFile.failWrite(out) }
    }

    // ---- Matching ----

    fun match(id: String?, name: String?): String? = matcher?.match(id, name, _state.value.manualMatches)

    fun reviewRows(entries: List<Pair<Pair<String?, String?>, Int>>): List<ReviewRow> {
        val merged = LinkedHashMap<String, ReviewRow>()
        for ((idName, qty) in entries) {
            val (id, name) = idName
            val key = Matcher.manualKey(id ?: name ?: continue)
            val m = match(id, name)
            val label = name ?: id ?: "?"
            val prev = merged[key]
            merged[key] = ReviewRow(key, label, Limits.qty((prev?.qty ?: 0).toLong() + qty), m)
        }
        return merged.values.toList()
    }

    suspend fun applyRows(rows: List<ReviewRow>, replace: Boolean, capacity: Int?, fromSync: Boolean) = update { s ->
        val add = HashMap<String, Int>()
        for (r in rows) { val id = r.matched ?: continue; add[id] = Limits.qty((add[id] ?: 0).toLong() + r.qty) }
        val inv = if (replace) add else HashMap(s.inv).also { m -> add.forEach { (k, v) -> m[k] = Limits.qty((m[k] ?: 0).toLong() + v) } }
        s.copy(
            inv = inv,
            slots = capacity ?: s.slots,
            lastSync = if (fromSync) System.currentTimeMillis() else s.lastSync,
        )
    }

    suspend fun rememberMatch(key: String, id: String) = update(record = false) { it.copy(manualMatches = it.manualMatches + (key to id)) }

    // ---- ARC Tracker ----

    data class Synced(val rows: List<ReviewRow>, val capacity: Int?, val raw: String)

    suspend fun fetchStash(): Synced = withContext(Dispatchers.IO) {
        val r = arcTracker.fetchStash()
        Synced(reviewRows(r.entries.map { (it.id to it.name) to it.qty }), r.capacity, r.rawFirstPage)
    }

    /** Background sync: replaces the stash with what ARC Tracker has, skipping unmatched items. */
    suspend fun backgroundSync() {
        ensureLoaded()
        val s = fetchStash()
        applyRows(s.rows, replace = true, capacity = s.capacity, fromSync = true)
        syncHideout()
    }

    /**
     * Reads the player's workshop levels from ARC Tracker and applies them: sets each station's
     * level and marks its upgrades up to that level as done. Returns a short note, or null when
     * the levels were applied. Never throws.
     */
    suspend fun syncHideout(): String? = withContext(Dispatchers.IO) {
        val d = _data.value ?: return@withContext null
        val body = try { arcTracker.fetchUserHideout() } catch (e: Exception) {
            return@withContext if (e is app.stashopt.net.HttpFailure && e.code == 403)
                "To fill in workshop levels automatically, make a new ARC Tracker API key with Stash and Hideout ticked."
            else "Couldn't read your workshop levels from ARC Tracker, so they weren't changed."
        }
        if (d.stations.isEmpty()) return@withContext NO_STATIONS_NOTE
        val levels = Workshop.parseUserHideout(body, d.stations)
            ?: return@withContext "ARC Tracker's workshop answer couldn't be read, so your levels weren't changed. Try Update game data, then read your levels again."
        update(record = false) { s ->
            val doneIds = d.goals.filter { g -> g.st != null && g.lv in 1..(levels[g.st] ?: 0) }.map { it.id }
            s.copy(bench = s.bench + levels, done = s.done + doneIds)
        }
        null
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
        return st.okVersion != versionCode || now - maxOf(d.metaforgeAt, st.lastOkAt) > STALE_MS || !DataHealth.of(d).complete
    }

    /** True while a refresh is running (from the screen or in the background). */
    val refreshing get() = refreshLock.isLocked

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
        val oldHealth = _data.value?.let { DataHealth.of(it) }
        progress("Checking the data…")
        val (d, rep) = GameDataBuilder.build(items, quests, bundledCommunity(), System.currentTimeMillis(), workshop)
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
        const val NO_STATIONS_NOTE = "Your game data has no workshop stations to put your levels on. Update game data, then read your levels again."
    }

    // ---- Backup ----

    fun exportBackup(): String = Backup.encode(_state.value, System.currentTimeMillis())
    fun readBackup(text: String): Backup.Result = Backup.decode(text, _data.value)
    suspend fun restore(s: AppState) = update { s }
}
