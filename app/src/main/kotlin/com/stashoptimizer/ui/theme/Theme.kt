package com.stashoptimizer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/** How the app picks light or dark. Dark is the default, as the plan asks. */
enum class ThemeMode { DARK, LIGHT, SYSTEM }

private val DarkScheme: ColorScheme = darkColorScheme(
    primary = Palette.Ember,
    onPrimary = Palette.Ink900,
    primaryContainer = Color(0xFF4A2A08),
    onPrimaryContainer = Color(0xFFFFD9A8),
    inversePrimary = Color(0xFFA8520A),
    secondary = Palette.Teal,
    onSecondary = Palette.Ink900,
    secondaryContainer = Color(0xFF0F3B37),
    onSecondaryContainer = Color(0xFFA8F0E6),
    tertiary = Palette.Sun,
    onTertiary = Palette.Ink900,
    tertiaryContainer = Color(0xFF4A3A06),
    onTertiaryContainer = Color(0xFFFFE9A3),
    error = Palette.Danger,
    onError = Palette.Ink900,
    errorContainer = Color(0xFF4F1810),
    onErrorContainer = Color(0xFFFFDAD3),
    background = Palette.Ink900,
    onBackground = Palette.Paper,
    surface = Palette.Ink900,
    onSurface = Palette.Paper,
    surfaceVariant = Palette.Ink700,
    onSurfaceVariant = Palette.PaperMute,
    surfaceTint = Palette.Ember,
    inverseSurface = Palette.Paper,
    inverseOnSurface = Palette.Ink900,
    outline = Palette.Ink500,
    outlineVariant = Palette.Ink600,
    scrim = Color.Black,
    surfaceBright = Palette.Ink600,
    surfaceDim = Palette.Void,
    surfaceContainerLowest = Palette.Void,
    surfaceContainerLow = Palette.Ink850,
    surfaceContainer = Palette.Ink800,
    surfaceContainerHigh = Palette.Ink700,
    surfaceContainerHighest = Palette.Ink600,
)

private val LightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFFA8520A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCBC),
    onPrimaryContainer = Color(0xFF331A00),
    inversePrimary = Palette.Ember,
    secondary = Color(0xFF00695F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB4EDE4),
    onSecondaryContainer = Color(0xFF00201C),
    tertiary = Color(0xFF7A5A00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE08A),
    onTertiaryContainer = Color(0xFF261A00),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD3),
    onErrorContainer = Color(0xFF410002),
    background = Palette.Paper,
    onBackground = Palette.Ink800,
    surface = Palette.Paper,
    onSurface = Palette.Ink800,
    surfaceVariant = Color(0xFFE4DFD3),
    onSurfaceVariant = Color(0xFF55524A),
    surfaceTint = Color(0xFFA8520A),
    inverseSurface = Palette.Ink800,
    inverseOnSurface = Palette.Paper,
    outline = Color(0xFF8A867C),
    outlineVariant = Color(0xFFCFCABD),
    scrim = Color.Black,
    surfaceBright = Color(0xFFFBF9F3),
    surfaceDim = Color(0xFFDCD8CC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F4EC),
    surfaceContainer = Color(0xFFECE8DE),
    surfaceContainerHigh = Color(0xFFE6E2D7),
    surfaceContainerHighest = Color(0xFFDFDACE),
)

/**
 * The app theme: Material 3 Expressive (spring-based motion scheme) with the stash palette,
 * chamfered shapes and condensed type. Wrap all app content in it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StashTheme(
    mode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val reduced = rememberSystemReducedMotion()
    CompositionLocalProvider(
        LocalStashColors provides if (dark) StashColors() else LightStashColors,
        LocalStashType provides StashType(),
        LocalReducedMotion provides reduced,
    ) {
        MaterialExpressiveTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = StashMaterialShapes,
            typography = StashTypography,
        ) {
            // Text outside Material surfaces (panels, the backdrop) defaults to on-surface ink.
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
        }
    }
}

/** Shorthand: `Stash.colors.kind(category)`, `Stash.type.hero`. */
object Stash {
    val colors: StashColors
        @Composable @ReadOnlyComposable get() = LocalStashColors.current
    val type: StashType
        @Composable @ReadOnlyComposable get() = LocalStashType.current
    val scheme: ColorScheme
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme
    val reducedMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReducedMotion.current
}
