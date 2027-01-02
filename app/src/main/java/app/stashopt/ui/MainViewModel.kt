package app.stashopt.ui

import android.app.Application
import android.net.Uri
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.stashopt.core.*
import app.stashopt.BuildConfig
import app.stashopt.data.RefreshStatus
import app.stashopt.data.Repository
import app.stashopt.data.ReviewRow
import app.stashopt.net.Errors
import app.stashopt.repo
import app.stashopt.security.KeyInfo
import app.stashopt.security.KeyKind
import app.stashopt.security.KeyVault
import app.stashopt.widget.StashWidget
import app.stashopt.work.Jobs
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class Msg(val text: String, val undo: Boolean = false)

/** A step done from Today, kept as a one-line card with its own Undo until Today is left. [inv]/[out] = what it changed. */
data class Recent(val key: String, val label: String, val inv: Map<String, Int>, val out: Map<String, Int>)

data class Review(val source: String, val rows: List<ReviewRow>, val capacity: Int?, val used: Int? = null, val extras: app.stashopt.data.SyncExtras? = null,
    /** The account it is for. */
    val profile: String) {
    val synced get() = source == ARC
    val unmatched get() = rows.count { it.matched == null }
    companion object { const val ARC = "ARC Tracker" }
}

data class Computed(val plan: Plan, val mapNow: StashMap)

/** One account in the switcher: its name, how full its stash is and when it last synced. */
data class ProfileSummary(val id: String, val name: String, val used: Int, val slots: Int, val lastSync: Long, val active: Boolean)

/** The game data banner at the top of every screen. */
data class DataBanner(val text: String, val state: State) {
    enum class State { RUNNING, OK, FAILED }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo: Repository = app.repo
    private val vault: KeyVault get() = repo.vault

    val data: StateFlow<GameData?> = repo.data
    val state: StateFlow<AppState> = repo.state

    val computed: StateFlow<Computed?> = combine(repo.data, repo.state) { d, s -> d to s }
        .mapLatest { (d, s) ->
            if (d == null) null else withContext(Dispatchers.Default) {
                val o = Optimizer(d); val p = o.plan(s); Computed(p, o.map(s, p, after = false))
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _msgs = MutableSharedFlow<Msg>(extraBufferCapacity = 8)
    val msgs: SharedFlow<Msg> = _msgs

    val keys = MutableStateFlow<Map<KeyKind, KeyInfo>>(emptyMap())
    val keyTest = MutableStateFlow<Map<KeyKind, String>>(emptyMap())
    val busy = MutableStateFlow<String?>(null)
    val recent = MutableStateFlow<List<Recent>>(emptyList())
    /** A note from the last attempt to read workshop levels from ARC Tracker (null = fine or not tried). */
    val hideoutNote = MutableStateFlow<String?>(null)
    val review = MutableStateFlow<Review?>(null)
    val restorePreview = MutableStateFlow<Backup.Result.Ok?>(null)
    /** True when a saved key can't be unlocked right now. */
    val keysUnreadable = MutableStateFlow(false)
    val debugRaw = MutableStateFlow<Map<String, String>>(emptyMap())
    private var lastStashRaw = ""

    val profiles: StateFlow<ProfileList> = repo.profiles
    /** Every account with its stash use, for the switcher sheet and Settings. Filled by [loadProfileSummaries]. */
    val profileSummaries = MutableStateFlow<List<ProfileSummary>>(emptyList())

    val refreshStatus: StateFlow<RefreshStatus> = repo.refreshStatus
    /** What the current game data has, counted. Null until it has loaded. */
    val health: StateFlow<DataHealth?> = repo.data.map { it?.let(DataHealth::of) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val banner = MutableStateFlow<DataBanner?>(null)
    /** True while game data is being downloaded. */
    val updatingData: StateFlow<Boolean> = banner.map { it?.state == DataBanner.State.RUNNING }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun refreshKeyInfo() = viewModelScope.launch {
        keys.value = KeyKind.entries.associateWith { vault.info(it) }
        keysUnreadable.value = keys.value.values.any { it.unreadable }
    }

    private fun say(t: String, undo: Boolean = false) { _msgs.tryEmit(Msg(t, undo)) }

    private fun change(msg: String? = null, record: Boolean = true, fn: (AppState) -> AppState) = viewModelScope.launch {
        val saved = repo.update(record = record, fn = fn)
        if (msg != null && saved) say(msg, undo = record)
        try { StashWidget().updateAll(getApplication()) } catch (_: Exception) {}
    }

    fun undo() = viewModelScope.launch {
        // The cards go too: their own Undo would put the same items back a second time.
        if (repo.undo()) { clearRecent(); say("Undone") } else say("Nothing to undo")
    }

    private fun diff(a: Map<String, Int>, b: Map<String, Int>): Map<String, Int> =
        (a.keys + b.keys).associateWith { (b[it] ?: 0) - (a[it] ?: 0) }.filterValues { it != 0 }

    /** A step action that changes the stash: recorded so its card can undo exactly it, whatever came after. */
    private fun act(key: String, label: String, msg: String, fn: (AppState) -> AppState) { viewModelScope.launch {
        // A second tap before the new plan is ready would do the same step again.
        val plan = computed.value?.plan
        if (plan !== actedPlan) { actedPlan = plan; actedKeys.clear() }
        if (!actedKeys.add(key)) return@launch
        var rec: Recent? = null
        val saved = repo.update { s -> fn(s).also { a -> rec = Recent(key, label, diff(s.inv, a.inv), diff(s.out, a.out)) } }
        rec?.takeIf { it.inv.isNotEmpty() || it.out.isNotEmpty() }?.let { r -> recent.value = recent.value.filter { it.key != key } + r }
        if (saved) say(msg, undo = true)
        updateWidget()
    } }
    private var actedPlan: Plan? = null
    private val actedKeys = HashSet<String>()

    /** Puts back what one recent step changed. */
    fun undoRecent(r: Recent) = viewModelScope.launch {
        fun back(m: Map<String, Int>, d: Map<String, Int>) = HashMap(m).also { x -> d.forEach { (k, v) -> x[k] = Limits.qty(((x[k] ?: 0) - v).toLong()) } }.filterValues { it > 0 }
        repo.update { s -> s.copy(inv = back(s.inv, r.inv), out = back(s.out, r.out)) }
        recent.value = recent.value - r
        actedKeys.remove(r.key)
        say("Undone: ${r.label}")
        updateWidget()
    }
    fun clearRecent() { recent.value = emptyList(); actedKeys.clear() }

    // ---- Stash ----
    fun setQty(id: String, q: Int) = change { s -> s.copy(inv = s.inv + (id to Limits.qty(q))) }
    fun delta(id: String, d: Int) = change { s -> s.copy(inv = s.inv + (id to Limits.qty((s.inv[id] ?: 0) + d))) }
    fun setKeep(id: String, q: Int) = change { s -> s.copy(keep = if (q > 0) s.keep + (id to Limits.qty(q)) else s.keep - id) }
    fun addItem(id: String) = change("Added") { s -> s.copy(inv = s.inv + (id to Limits.qty((s.inv[id] ?: 0) + 1))) }
    fun removeItem(id: String) = change("Removed", true) { s -> s.copy(inv = s.inv - id) }
    fun clearStash() = change("Stash list emptied") { s -> s.copy(inv = emptyMap()) }
    fun example() = change("Loaded an example stash") { s ->
        val d = data.value ?: return@change s
        val m = Matcher(d.items)
        val ex = mapOf("metal_parts" to 187, "plastic_parts" to 94, "rubber_parts" to 112, "fabric" to 73, "chemicals" to 88, "wires" to 41,
            "electrical_components" to 24, "mechanical_components" to 19, "steel_spring" to 21, "duct_tape" to 17, "arc_alloy" to 23, "oil" to 19,
            "simple_gun_parts" to 16, "battery" to 18, "durable_cloth" to 16, "bandage" to 12, "light_ammo" to 320, "medium_ammo" to 185,
            "heavy_ammo" to 90, "rubber_duck" to 3, "film_reel" to 2, "lemon" to 16, "apricot" to 14, "rusted_tools" to 4, "cat_bed" to 2)
        s.copy(inv = ex.mapNotNull { (k, v) -> m.match(k, null)?.let { it to v } }.toMap())
    }

    // ---- Plan actions ----
    fun didCraft() { val p = computed.value?.plan ?: return
        act("all_crafts", "Crafted the planned items", "Stash updated with your crafts") { s ->
            PlanSteps.craft(s, p.crafts)
        }
    }
    /** One craft step done (swiped on Today). */
    fun craftedOne(id: String) { val c = computed.value?.plan?.crafts?.firstOrNull { it.id == id } ?: return
        act("c_$id", "Crafted ${fmt(c.crafts)} × ${name(id)}", "Marked as crafted") { s ->
            PlanSteps.craft(s, listOf(c))
        }
    }
    fun didMove() { val p = computed.value?.plan ?: return
        act("moves", "Moved items to your Outpost", "Moved to your outpost") { s -> PlanSteps.move(s, p.moves) }
    }
    /** One furniture piece filled (swiped on Today). */
    fun movedOne(f: FurnitureFill) = act("m_${f.furniture.uid}", "Moved items to ${f.furniture.name}", "Moved to ${f.furniture.name}") { s -> PlanSteps.move(s, f.items) }
    fun sold(id: String, q: Int) = act("s_$id", "Sold ${fmt(q)} × ${name(id)}", "Marked as sold") { s -> s.copy(inv = s.inv + (id to ((s.inv[id] ?: 0) - q).coerceAtLeast(0))) }
    fun handedIn(id: String, q: Int) = act("h_$id", "Handed in ${fmt(q)} × ${name(id)}", "Marked as handed in") { s -> s.copy(inv = s.inv + (id to ((s.inv[id] ?: 0) - q).coerceAtLeast(0))) }
    fun recycled(id: String, q: Int) = act("s_$id", "Recycled ${fmt(q)} × ${name(id)}", "Marked as recycled") { s ->
        val it = data.value?.byId?.get(id)
        val inv = HashMap(s.inv); inv[id] = ((inv[id] ?: 0) - q).coerceAtLeast(0)
        it?.ry?.forEach { (i, qq) -> inv[i] = Limits.qty((inv[i] ?: 0).toLong() + qq.toLong() * q) }
        s.copy(inv = inv.filterValues { v -> v > 0 })
    }
    fun never(id: String) = change("Step hidden") { s -> s.copy(never = s.never + id) }
    fun unnever(id: String) = change("Step restored") { s -> s.copy(never = s.never - id) }
    fun unneverAll() = change("All steps restored") { s -> s.copy(never = emptySet()) }
    fun setLearned(id: String, on: Boolean) = change(if (on) "Marked as learned" else "Not learned") { s ->
        s.copy(learnedByHand = if (on) s.learnedByHand + id else s.learnedByHand - id)
    }
    private fun name(id: String) = data.value?.byId?.get(id)?.n ?: id
    fun keepAll(id: String) = change("Always keeping these") { s -> s.copy(keep = s.keep + (id to (s.inv[id] ?: 0))) }
    fun stopKeeping(id: String) = change("Stopped keeping") { s -> s.copy(keep = s.keep - id) }
    fun stopKeepingAll() = change("Stopped keeping everything") { s -> s.copy(keep = emptyMap()) }

    // ---- Goals ----
    fun toggleGoal(id: String) = change { s -> GoalStates.set(s, id, if (id in s.goals) GoalState.NONE else GoalState.SAVING) }
    /** Sets a goal's one state. Marking it Done can be undone from the snackbar. */
    fun setGoalState(id: String, st: GoalState) {
        val was = GoalStates.of(state.value, id)
        val msg = when {
            st == GoalState.DONE -> "Marked done"
            st == GoalState.SAVING && was != GoalState.SAVING -> "Added to your Wishlist"
            st == GoalState.NONE && was == GoalState.SAVING -> "Removed from your Wishlist"
            else -> null
        }
        change(msg, record = true) { s -> GoalStates.set(s, id, st) }
    }

    /** The game level the user typed in (0 clears it). */
    fun setLevelByHand(n: Int) = change(if (n > 0) "Level set to $n" else "Level cleared") { s -> s.copy(levelByHand = n.coerceIn(0, PlayerLevel.MAX)) }

    // ---- Wishlist ----
    /** Wants [n] of an item (0 takes it off the Wishlist). */
    fun setItemWish(id: String, n: Int) {
        val had = state.value.itemWishes[id] ?: 0
        change(when { n <= 0 && had > 0 -> "Removed from your Wishlist"; n > 0 && had == 0 -> "Added to your Wishlist"; else -> null }) { s -> Wishlist.setItem(s, id, n) }
    }
    /** A section of the Wishlist after a drag, top first. */
    fun reorderWishes(keys: List<String>) = change(record = true) { s -> Wishlist.reorder(s, keys) }
    fun wishDone(key: String) = change("Done: " + (data.value?.let { Wishlist.name(it, key) } ?: "wish")) { s -> Wishlist.done(s, key, System.currentTimeMillis()) }
    fun removeWish(key: String) = change("Removed from your Wishlist") { s ->
        if (Wishlist.isItem(key)) Wishlist.setItem(s, key.removePrefix(Wishlist.ITEM), 0) else Wishlist.setGoal(s, key, false)
    }
    /** Outpost furniture: Own it (one). */
    fun setOwned(id: String, own: Boolean) = setOwnedQty(id, if (own) 1 else 0)

    /**
     * Outpost furniture: how many the user owns. Owned storage pieces with a known size go into the
     * storage plan, one entry per piece.
     */
    fun setOwnedQty(id: String, n: Int) = change(if (n > 0) "Owned: $n" else null) { s ->
        OutpostSync.withOwnedQty(s, id, n, data.value?.goalById?.get(id)?.item)
    }
    /** First-run shortcut: the starter pieces from the Outpost Migration count as owned. */
    fun ownStarters() = change("Starter furniture marked as owned") { s ->
        OutpostSync.withStarters(s, data.value?.goals.orEmpty())
    }

    // ---- Storage ----
    /** A stash size set by hand, from the level and expeditions picker or the number box (level null). */
    fun setStashSize(slots: Int, level: Int?, expeditions: Int?, ermal: Int = 0) =
        change("Stash size set to ${Limits.slots(slots)} slots") { s -> StashSize.setByHand(s, slots, level, expeditions, System.currentTimeMillis(), ermal) }

    /** Sets a station's level and marks its upgrades up to that level as done (and later ones as not done). */
    fun setStationLevel(st: String, level: Int?) = change { s ->
        if (level == null) s.copy(bench = s.bench - st) else GoalStates.stationLevels(s, mapOf(st to level), data.value?.goals.orEmpty())
    }

    fun readHideoutLevels() = viewModelScope.launch {
        val id = openAccount
        busy.value = "Reading your workshop levels from ARC Tracker…"
        val note = repo.syncHideout(id)
        if (id == openAccount) { hideoutNote.value = note; say(note ?: "Workshop levels updated from ARC Tracker") }
        busy.value = null
    }
    fun setGear(on: Boolean) = change { s -> s.copy(gear = on) }
    fun saveFurniture(f: Furniture) = change("Furniture saved") { s ->
        val i = s.furn.indexOfFirst { it.uid == f.uid }
        s.copy(furn = if (i >= 0) s.furn.toMutableList().also { it[i] = f } else s.furn + f)
    }
    fun removeFurniture(uid: String) = change("Furniture removed") { s -> s.copy(furn = s.furn.filter { it.uid != uid }) }
    fun unstore(id: String) = change("Back in your stash") { s ->
        val q = s.out[id] ?: 0
        s.copy(out = s.out - id, inv = s.inv + (id to Limits.qty((s.inv[id] ?: 0).toLong() + q)))
    }

    // ---- Load ----
    private val openAccount get() = profiles.value.active

    /** Stops a sync when the user opened another account meanwhile: its answers belong to the one it started for. */
    private class AccountSwitched : Exception()
    private fun stillOpen(id: String) { if (id != openAccount) throw AccountSwitched() }

    fun sync() = viewModelScope.launch {
        val id = openAccount
        busy.value = "Loading your stash from ARC Tracker…"
        try {
            val r = repo.fetchStash(id)
            stillOpen(id)
            lastStashRaw = r.raw
            review.value = Review(Review.ARC, r.rows, r.capacity, r.used, r.extras, id)
            setConn(true, "Connected: ${r.rows.size} item types found in your stash.")
            notRead(syncRest(id))?.let { say(it) }
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            if (id == openAccount) {
                val m = Errors.arcTracker(e); say(m)
                if (e is app.stashopt.net.HttpFailure && e.code in listOf(401, 403, 404)) setConn(e.code == 404, m)
            }
        }
        busy.value = null
    }
    fun checkPaste(text: String) {
        val lines = PasteParser.parse(text)
        if (lines.isEmpty()) { say("No items found. Use lines like \"Metal Parts 87\"."); return }
        review.value = Review("your list", repo.reviewRows(lines.map { (it.id to it.name) to it.qty }, byWords = true), null, profile = openAccount)
    }
    fun pickMatch(key: String, id: String) {
        val r = review.value ?: return
        review.value = r.copy(rows = r.rows.map { if (it.key == key) it.copy(matched = id) else it })
        viewModelScope.launch { repo.rememberMatch(r.profile, key, id) }
    }
    fun applyReview(replace: Boolean) {
        val r = review.value ?: return
        viewModelScope.launch {
            val saved = repo.applyRows(r.profile, r.rows, replace, r.capacity, fromSync = r.synced, used = r.used, extras = r.extras)
            review.value = null
            if (saved) say(if (replace) "Stash replaced" else "Added to your stash", undo = true)
            try { StashWidget().updateAll(getApplication()) } catch (_: Exception) {}
        }
    }
    fun cancelReview() { review.value = null }

    // ---- Settings ----
    /** Result of saving a key: an error, or where it went and an optional note (e.g. it was in the wrong box). */
    data class KeySaved(val error: String? = null, val savedAs: KeyKind? = null, val note: String? = null)

    fun submitKey(intended: KeyKind, raw: String): KeySaved {
        return when (val c = KeyVault.clean(intended, raw)) {
            is KeyVault.Companion.Cleaned.Bad -> KeySaved(error = c.why)
            is KeyVault.Companion.Cleaned.Ok -> {
                viewModelScope.launch {
                    try { vault.set(c.kind, c.value) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        say("The phone's key storage isn't working, so the key wasn't saved. Restart the phone and try again.")
                        refreshKeyInfo()
                        return@launch
                    }
                    clearClipboard()
                    refreshKeyInfo()
                    keyTest.value = keyTest.value - c.kind
                    if (c.kind != KeyKind.METAFORGE) setConn(null, "")
                }
                KeySaved(savedAs = c.kind, note = if (c.swapped) "That was your ${c.kind.label}, so it was saved there instead." else null)
            }
        }
    }

    fun saveKey(kind: KeyKind, value: String): String? {
        val r = submitKey(kind, value)
        if (r.error == null) say(r.note ?: "${(r.savedAs ?: kind).label} saved")
        return r.error
    }

    /** Reads the clipboard only when the user taps Paste. */
    fun clipboardText(): String? {
        val cm = getApplication<Application>().getSystemService(android.content.ClipboardManager::class.java) ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(getApplication()).toString().take(400)
    }

    /** After a key is saved, don't leave it on the clipboard. */
    private fun clearClipboard() {
        val cm = getApplication<Application>().getSystemService(android.content.ClipboardManager::class.java) ?: return
        try {
            if (android.os.Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip()
            else cm.setPrimaryClip(android.content.ClipData.newPlainText("", ""))
        } catch (_: Exception) {}
    }

    fun clearKey(kind: KeyKind) = viewModelScope.launch {
        try { vault.clear(kind) } catch (e: java.io.IOException) { say("Couldn't remove the key. Check that the phone has free storage."); return@launch }
        refreshKeyInfo()
        if (kind != KeyKind.METAFORGE) setConn(null, "")
        say("${kind.label} removed")
    }

    fun testKey(kind: KeyKind) = if (kind == KeyKind.METAFORGE) viewModelScope.launch {
        keyTest.value = keyTest.value + (kind to "Testing…")
        keyTest.value = keyTest.value + (kind to withContext(Dispatchers.IO) { repo.metaForge.test() })
    } else testArc()

    // ---- ARC Tracker connection status (no key material stored here) ----
    data class Conn(val ok: Boolean?, val at: Long, val msg: String, val testing: Boolean = false)
    private val uiPrefs = app.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)
    val conn = MutableStateFlow(Conn(
        if (uiPrefs.contains("conn_ok")) uiPrefs.getBoolean("conn_ok", false) else null,
        uiPrefs.getLong("conn_at", 0), uiPrefs.getString("conn_msg", "") ?: "",
    ))
    private fun setConn(ok: Boolean?, msg: String) {
        val now = System.currentTimeMillis()
        conn.value = Conn(ok, if (ok == null) 0 else now, msg)
        uiPrefs.edit().apply { if (ok == null) remove("conn_ok") else putBoolean("conn_ok", ok); putLong("conn_at", if (ok == null) 0 else now); putString("conn_msg", msg) }.apply()
    }

    fun testArc() = viewModelScope.launch {
        conn.value = conn.value.copy(testing = true)
        val (ok, msg) = withContext(Dispatchers.IO) { repo.arcTracker.test() }
        setConn(ok, msg)
    }

    /** True when the phone has a working internet connection right now. */
    private fun online(): Boolean = try {
        val cm = getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java)
        cm?.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    } catch (_: Exception) { true }

    /**
     * Downloads the latest game data, showing progress and the outcome in the banner.
     * [quiet] (the automatic try on launch): a failure clears the banner instead of showing an
     * error; the reason is kept for the Game data card in Settings.
     */
    fun refreshData(quiet: Boolean = false) {
        if (updatingData.value) return
        val start = DataBanner("Getting the latest game data from MetaForge…", DataBanner.State.RUNNING)
        banner.value = start
        viewModelScope.launch {
            val result = try {
                when (val r = repo.refreshGameData(BuildConfig.VERSION_CODE) { banner.value = DataBanner(it, DataBanner.State.RUNNING) }) {
                    is Repository.RefreshResult.Ok -> {
                        val h = r.health
                        DataBanner("Game data updated: ${fmt(h.items)} items, ${h.stations} workshop stations, ${h.outpost} Outpost rooms, " +
                            "${h.projects} projects, ${h.quests} quests, ${h.research} researches" +
                            (if (r.dropped > 0) " (${r.dropped} bad records skipped)" else "") + ".", DataBanner.State.OK)
                    }
                    is Repository.RefreshResult.Kept -> DataBanner(r.why, DataBanner.State.FAILED)
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                DataBanner("Couldn't get the latest game data. ${Errors.metaForge(e)} The app is using the game data it has.", DataBanner.State.FAILED)
            }
            banner.value = if (quiet && result.state == DataBanner.State.FAILED) null else result
            if (result.state == DataBanner.State.OK) {
                rematchReview()
                // Fill in the Workshop tab straight away when ARC Tracker is set up.
                if (keys.value[KeyKind.ARC_APP]?.set == true && keys.value[KeyKind.ARC_USER]?.set == true) {
                    val id = openAccount
                    val note = repo.syncHideout(id)
                    if (id == openAccount) hideoutNote.value = note
                }
                else if (hideoutNote.value == Repository.NO_STATIONS_NOTE) hideoutNote.value = null
                delay(8000)
                if (banner.value === result) banner.value = null
            }
        }
    }

    fun dismissBanner() { if (!updatingData.value) banner.value = null }

    /** After new game data arrives, try again to match the rows that weren't matched. */
    private fun rematchReview() {
        val r = review.value ?: return
        review.value = r.copy(rows = r.rows.map { row -> if (row.matched != null) row else row.copy(matched = repo.match(null, row.label, byWords = !r.synced) ?: repo.match(row.label, null, byWords = !r.synced)) })
    }

    /** The background sync switch: one for the phone, as there is one job for all accounts. */
    val bgSync: StateFlow<UiPrefs.BgSync?> = UiPrefs.get(app).bgSync
    fun setBgSync(on: Boolean, unmetered: Boolean) {
        UiPrefs.get(getApplication()).setBgSync(UiPrefs.BgSync(on, unmetered))
        Jobs.setBackgroundSync(getApplication(), on, unmetered)
    }
    /** Up to 2.4.3 each account had its own switch for that one job: start from what the job really does. */
    private suspend fun migrateBgSync() {
        if (bgSync.value != null) return
        val job = try { Jobs.backgroundSync(getApplication()) } catch (e: CancellationException) { throw e } catch (e: Exception) { return }
        if (bgSync.value == null) UiPrefs.get(getApplication()).setBgSync(job)
    }

    fun exportBackup(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt").let { it ?: throw java.io.IOException("No file to write to") }.use { it.write(repo.exportBackup().toByteArray()) }
            say("Backup saved (your keys are not in it)")
        } catch (e: Exception) { say("Couldn't save the backup there.") }
    }
    fun readBackup(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val cr = getApplication<Application>().contentResolver
            val bytes = cr.openInputStream(uri)?.use { inp ->
                val buf = java.io.ByteArrayOutputStream(); val b = ByteArray(16384); var total = 0L
                while (true) { val n = inp.read(b); if (n < 0) break; total += n; if (total > Limits.MAX_BACKUP_BYTES) throw IllegalStateException("big"); buf.write(b, 0, n) }
                buf.toByteArray()
            } ?: throw IllegalStateException()
            when (val r = repo.readBackup(String(bytes, Charsets.UTF_8))) {
                is Backup.Result.Ok -> restorePreview.value = r
                is Backup.Result.Bad -> say(r.why)
            }
        } catch (e: IllegalStateException) { say("That file is too big to be a backup from this app.")
        } catch (e: Exception) { say("Couldn't read that file.") }
    }
    fun confirmRestore() { val r = restorePreview.value ?: return
        viewModelScope.launch {
            val saved = repo.restore(r); restorePreview.value = null
            if (!saved) {
                if (r.profiles.isNotEmpty()) say("Couldn't restore the backup, so nothing was changed. Check that the phone has free storage.")
                return@launch
            }
            say(if (r.profiles.isEmpty()) "Backup restored" else "Backup restored: ${r.profiles.size} account${if (r.profiles.size == 1) "" else "s"}", undo = r.profiles.isEmpty())
            if (r.profiles.isNotEmpty()) afterProfileChange()
        }
    }
    fun cancelRestore() { restorePreview.value = null }

    // ---- Accounts ----
    fun loadProfileSummaries() = viewModelScope.launch {
        val d = data.value ?: return@launch
        val states = repo.allStates()
        val active = profiles.value.active
        profileSummaries.value = withContext(Dispatchers.Default) {
            val o = Optimizer(d)
            states.map { p ->
                val used = o.plan(p.state).usedNow
                ProfileSummary(p.id, p.name, used, p.state.slots, p.state.lastSync, p.id == active)
            }
        }
    }

    fun switchProfile(id: String) = viewModelScope.launch {
        if (id == profiles.value.active) return@launch
        repo.switchProfile(id)
        afterProfileChange()
        say("Switched to ${profiles.value.activeProfile.name}")
    }

    /** Adds an account and opens it; with an API key it syncs straight away and shows the review sheet. */
    fun addProfile(name: String, rawKey: String): String? {
        val key = rawKey.trim()
        val clean = if (key.isEmpty()) null else when (val c = KeyVault.clean(KeyKind.ARC_USER, key)) {
            is KeyVault.Companion.Cleaned.Bad -> return c.why
            is KeyVault.Companion.Cleaned.Ok -> if (c.kind != KeyKind.ARC_USER) return "That's an app key. Paste this account's API key, the one that starts with arc_u1_." else c.value
        }
        val nameErr = Profiles.add(profiles.value, name).let { (it as? Profiles.Change.Bad)?.why }
        if (nameErr != null) return nameErr
        viewModelScope.launch {
            val err = repo.addProfile(name, clean)
            if (err != null) { say(err); return@launch }
            if (clean != null) clearClipboard()
            afterProfileChange()
            say("Added ${profiles.value.activeProfile.name}")
            if (clean != null && keys.value[KeyKind.ARC_APP]?.set == true) sync()
        }
        return null
    }

    fun renameProfile(id: String, name: String): String? {
        val err = (Profiles.rename(profiles.value, id, name) as? Profiles.Change.Bad)?.why
        if (err != null) return err
        viewModelScope.launch { repo.renameProfile(id, name)?.let { say(it) }; loadProfileSummaries(); updateWidget() }
        return null
    }

    fun removeProfile(id: String) = viewModelScope.launch {
        val name = profiles.value.profiles.firstOrNull { it.id == id }?.name ?: return@launch
        val err = repo.removeProfile(id)
        if (err != null) { say(err); return@launch }
        afterProfileChange()
        say("Removed $name and its API key")
    }

    /** After the open account changed: per-account things on screen start fresh. */
    private suspend fun afterProfileChange() {
        review.value = null
        clearRecent()
        hideoutNote.value = null
        keyTest.value = emptyMap()
        lastStashRaw = ""
        syncChanges.value = null
        setConn(null, "")
        refreshKeyInfo().join()
        loadProfileSummaries()
        updateWidget()
    }

    private suspend fun updateWidget() { try { StashWidget().updateAll(getApplication()) } catch (_: Exception) {} }
    /** Hides the warning until the keys are read again. */
    fun hideKeyWarning() { keysUnreadable.value = false }

    /** Missing scopes from the last progress sync (quests, projects, blueprints, profile). */
    val progressNote = MutableStateFlow<String?>(null)
    private var lastProgressRaw: Map<String, String> = emptyMap()

    /** Outpost sync: a problem to show on the Outpost tab, and whether the share code card is needed (private read refused). */
    val outpostNote = MutableStateFlow<String?>(null)
    val outpostNeedsCode = MutableStateFlow(false)

    /** Saves the public Outpost share code (blank clears it) and reads the Outpost from it. */
    fun setOutpostCode(text: String) = viewModelScope.launch {
        if (text.isNotBlank() && OutpostSync.code(text) == null) { say("An Outpost code is 8 letters and numbers, like XFCUESZG."); return@launch }
        busy.value = "Reading your Outpost…"
        val id = openAccount
        val r = repo.setOutpostCode(text, id)
        if (id == openAccount) {
            outpostNote.value = r.note
            outpostNeedsCode.value = r.needsCode
            if (r.note == null && text.isNotBlank()) say("Outpost synced from ARC Tracker")
        }
        busy.value = null
    }

    /** After the stash: the workshop, quests, projects, blueprints, profile, loadout and Outpost of account [id]. Returns the parts that couldn't be read. */
    private suspend fun syncRest(id: String): List<String> {
        val note = repo.syncHideout(id)
        stillOpen(id)
        hideoutNote.value = note
        val r = repo.syncProgress(id)
        stillOpen(id)
        lastProgressRaw = r.raw
        outpostNote.value = r.outpostNote
        outpostNeedsCode.value = r.outpostNeedsCode
        progressNote.value = if (r.missingScopes.isEmpty()) null
            else "To fill in ${r.missingScopes.distinct().joinToString(", ") { it.lowercase() }} automatically, make a new ARC Tracker API key with those ticked too."
        return listOfNotNull("workshop levels".takeIf { note == Repository.HIDEOUT_FAILED_NOTE }) + r.failed.distinct()
    }
    private fun notRead(parts: List<String>): String? =
        if (parts.isEmpty()) null else "Couldn't read your ${parts.joinToString(", ")} from ARC Tracker, so they weren't updated. Try again later."

    /** What the last pull-to-refresh changed in the stash: item id to (count before, count after). Shown from the "Synced" line. */
    val syncChanges = MutableStateFlow<Map<String, Pair<Int, Int>>?>(null)

    /** Pull to refresh: stash straight in (no review), then workshop and progress. */
    fun refreshAll() = viewModelScope.launch {
        if (keys.value.values.any { it.unreadable }) refreshKeyInfo().join() // may have been a passing error
        if (keys.value[KeyKind.ARC_APP]?.set != true || keys.value[KeyKind.ARC_USER]?.set != true) {
            say(if (keysUnreadable.value) "A saved key can't be unlocked right now. See Settings." else "Connect ARC Tracker first, in Settings.")
            return@launch
        }
        val id = openAccount
        busy.value = "Syncing with ARC Tracker…"
        try {
            val r = repo.fetchStash(id)
            stillOpen(id)
            lastStashRaw = r.raw
            val before = state.value.inv
            val saved = repo.applyRows(id, r.rows, true, r.capacity, fromSync = true, used = r.used, extras = r.extras)
            stillOpen(id)
            val after = state.value.inv
            syncChanges.value = (before.keys + after.keys).mapNotNull { id -> val a = before[id] ?: 0; val b = after[id] ?: 0; if (a != b) id to (a to b) else null }.toMap()
            val missed = notRead(syncRest(id))
            if (missed != null) say(missed) else if (saved) say("Synced with ARC Tracker")
            updateWidget()
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) { if (id == openAccount) say(Errors.arcTracker(e)) }
        busy.value = null
    }

    // ---- Debug (only reachable in debug builds) ----
    fun loadDebug() = viewModelScope.launch {
        val out = LinkedHashMap<String, String>()
        for (p in listOf("items", "quests")) out["MetaForge $p (first record)"] = try { withContext(Dispatchers.IO) { repo.metaForge.rawSample(p) }.take(6000) } catch (e: Exception) { Errors.plain(e) }
        out["ARC Tracker stash (first page, from the last sync)"] = lastStashRaw.ifEmpty { "Sync once to see it." }.take(6000)
        for ((k, v) in lastProgressRaw) out["ARC Tracker $k (from the last sync)"] = v
        debugRaw.value = out
    }

    // Last in the class: these start at once, so every property they read must already be set.
    init {
        viewModelScope.launch { for (p in repo.problems) { _msgs.subscriptionCount.first { it > 0 }; say(p) } }
        viewModelScope.launch { migrateBgSync() }
        // A sync replaces the stash: undoing a step done before it would change items twice.
        viewModelScope.launch { state.map { it.lastSync }.distinctUntilChanged().collect { clearRecent() } }
        viewModelScope.launch {
            repo.ensureLoaded()
            refreshKeyInfo()
            // First open after an install or update, data older than a week, or data with parts missing:
            // fetch the latest game data once so the app starts from a complete base.
            // Quiet: the app already has game data, so a failed automatic try doesn't interrupt.
            if (repo.needsAutoRefresh(BuildConfig.VERSION_CODE) && online()) refreshData(quiet = true)
        }
    }
}
