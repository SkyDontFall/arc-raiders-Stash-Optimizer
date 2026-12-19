package com.stashoptimizer.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * Motion tokens. Spatial movement uses springs, which bounce a little, like a mechanical part
 * settling. Colour and opacity changes use short tweens. With the system "Remove animations"
 * setting on, [LocalReducedMotion] is true: components skip decorative loops and snap instead.
 */
object StashMotion {
    /** Sharp in, soft settle: panels sliding into place. */
    val EaseEmphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EaseOut: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EaseIn: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    const val Short = 150
    const val Medium = 280
    const val Long = 450
    const val ExtraLong = 700

    /** Per-item delay for staggered entrances (grid cells, list rows). */
    const val StaggerMs = 28

    fun <T> bouncy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
    fun <T> snappy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
    fun <T> gentle(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)
    fun <T> fade(durationMs: Int = Short): FiniteAnimationSpec<T> = tween(durationMs, easing = EaseOut)
    fun <T> emphasized(durationMs: Int = Medium, delayMs: Int = 0): FiniteAnimationSpec<T> =
        tween(durationMs, delayMs, easing = EaseEmphasized)
}

/** True when the user turned animations off in system settings. */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
internal fun rememberSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

/** [spec], or an instant snap when reduced motion is on. */
@Composable
@ReadOnlyComposable
fun <T> motionSpec(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
    if (LocalReducedMotion.current) snap() else spec
