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
    data class Appearance(val theme: AppTheme, val followSystem: Boolean, val lightTheme: AppTheme, val darkTheme: AppTheme)

    private val _appearance = MutableStateFlow(readAppearance())
    val appearance: StateFlow<Appearance> = _appearance

    private fun readAppearance() = Appearance(
        AppTheme.parse(p.getString("theme", null)),
        p.getBoolean("theme_follow", false),
        AppTheme.parse(p.getString("theme_light", null), AppTheme.LIGHT).takeIf { it.dark != true } ?: AppTheme.LIGHT,
        AppTheme.parse(p.getString("theme_dark", null), AppTheme.ARC_DARK).takeIf { it.dark != false } ?: AppTheme.ARC_DARK,
    )

    fun setAppearance(a: Appearance) {
        p.edit().putString("theme", a.theme.name).putBoolean("theme_follow", a.followSystem)
            .putString("theme_light", a.lightTheme.name).putString("theme_dark", a.darkTheme.name).apply()
        _appearance.value = a
    }

    private val _sort = MutableStateFlow(StashSort.parse(p.getString("stash_sort", null)))
    val sort: StateFlow<StashSort> = _sort
    fun setSort(s: StashSort) { p.edit().putString("stash_sort", s.name).apply(); _sort.value = s }

    private val _mapCols = MutableStateFlow(p.getInt("map_cols", 10).takeIf { it in setOf(8, 10, 14) } ?: 10)
    val mapCols: StateFlow<Int> = _mapCols
    fun setMapCols(n: Int) { p.edit().putInt("map_cols", n).apply(); _mapCols.value = n }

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
