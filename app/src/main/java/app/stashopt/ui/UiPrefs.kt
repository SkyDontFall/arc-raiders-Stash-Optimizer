package app.stashopt.ui

import android.content.Context
import android.content.SharedPreferences
import app.stashopt.core.StashSort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Per-phone display choices (not per account, not in backups): theme, stash sort, map density,
 * and which onboarding tips have been seen.
 */
class UiPrefs private constructor(private val p: SharedPreferences) {
    /** Light, Dark or Automatic (day theme by day, night theme at night, following the system). */
    enum class Mode(val label: String) { LIGHT("Light"), DARK("Dark"), AUTO("Automatic") }

    /** [lightTheme] is used in Light mode and by day; [darkTheme] in Dark mode and at night. */
    data class Appearance(val mode: Mode, val lightTheme: AppTheme, val darkTheme: AppTheme)

    private val _appearance = MutableStateFlow(readAppearance())
    val appearance: StateFlow<Appearance> = _appearance

    /** 2.2 keys first; before 2.2 there was one theme plus a Follow system switch, carried over here. */
    private fun readAppearance(): Appearance {
        val light = AppTheme.parse(p.getString("theme_light", null), AppTheme.LIGHT).takeIf { it.dark != true } ?: AppTheme.LIGHT
        val dark = AppTheme.parse(p.getString("theme_dark", null), AppTheme.ARC_DARK).takeIf { it.dark != false } ?: AppTheme.ARC_DARK
        p.getString("theme_mode", null)?.let { m -> Mode.entries.firstOrNull { it.name == m }?.let { return Appearance(it, light, dark) } }
        if (p.getBoolean("theme_follow", false)) return Appearance(Mode.AUTO, light, dark)
        val t = AppTheme.parse(p.getString("theme", null))
        return when (t.dark) {
            false -> Appearance(Mode.LIGHT, t, dark)
            true -> Appearance(Mode.DARK, light, t)
            null -> Appearance(Mode.AUTO, t, t)
        }
    }

    fun setAppearance(a: Appearance) {
        p.edit().putString("theme_mode", a.mode.name).putString("theme_light", a.lightTheme.name).putString("theme_dark", a.darkTheme.name).apply()
        _appearance.value = a
    }

    private val _sort = MutableStateFlow(StashSort.parse(p.getString("stash_sort", null)))
    val sort: StateFlow<StashSort> = _sort
    fun setSort(s: StashSort) { p.edit().putString("stash_sort", s.name).apply(); _sort.value = s }

    private val _mapCols = MutableStateFlow(p.getInt("map_cols", 10).takeIf { it in setOf(8, 10, 14) } ?: 10)
    val mapCols: StateFlow<Int> = _mapCols
    fun setMapCols(n: Int) { p.edit().putInt("map_cols", n).apply(); _mapCols.value = n }

    // ---- Background sync: one switch for the phone, for all accounts ----
    data class BgSync(val on: Boolean = false, val unmetered: Boolean = false)
    private val _bgSync = MutableStateFlow(if (p.contains("bg_sync")) BgSync(p.getBoolean("bg_sync", false), p.getBoolean("bg_unmetered", false)) else null)
    /** Null until it was set once. */
    val bgSync: StateFlow<BgSync?> = _bgSync
    fun setBgSync(b: BgSync) { p.edit().putBoolean("bg_sync", b.on).putBoolean("bg_unmetered", b.unmetered).apply(); _bgSync.value = b }

    // ---- Collapsible sections: open or closed, remembered per section ----
    private val _sections = MutableStateFlow(p.getStringSet("sections", emptySet())!!.associate { it.substringAfter(':') to it.startsWith("open:") })
    /** Section key to open (true) or closed (false); absent = the section's default. */
    val sections: StateFlow<Map<String, Boolean>> = _sections
    fun setSection(key: String, open: Boolean) {
        val n = _sections.value + (key to open)
        p.edit().putStringSet("sections", n.entries.take(300).map { (k, v) -> (if (v) "open:" else "closed:") + k }.toSet()).apply()
        _sections.value = n
    }

    // ---- Onboarding ----
    private val _tips = MutableStateFlow(p.getStringSet("tips_seen", emptySet())!!.toSet())
    val tipsSeen: StateFlow<Set<String>> = _tips
    fun seeTip(id: String) { val n = _tips.value + id; p.edit().putStringSet("tips_seen", n).apply(); _tips.value = n }

    private val _intro = MutableStateFlow(p.getBoolean("intro_done", false))
    val introDone: StateFlow<Boolean> = _intro
    fun finishIntro() { p.edit().putBoolean("intro_done", true).apply(); _intro.value = true }
    fun replayIntro() { p.edit().putBoolean("intro_done", false).apply(); _intro.value = false }
    fun resetTips() { p.edit().remove("tips_seen").apply(); _tips.value = emptySet() }

    companion object {
        @Volatile private var inst: UiPrefs? = null
        fun get(ctx: Context): UiPrefs = inst ?: synchronized(this) {
            inst ?: UiPrefs(ctx.applicationContext.getSharedPreferences("ui", Context.MODE_PRIVATE)).also { inst = it }
        }
    }
}
