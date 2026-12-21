package app.stashopt.ui

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.stashopt.core.StashCategory
import app.stashopt.core.Limits
import java.text.NumberFormat

/** The app's looks. [dark] null = follows the system (Material You). */
enum class AppTheme(val label: String, val dark: Boolean?, val note: String) {
    ARC_DARK("ARC Dark", true, "Near-black with ARC yellow"),
    OLED("OLED Black", true, "True black, saves battery on OLED screens"),
    LIGHT("Light", false, "Light grey with dark yellow"),
    MATERIAL_YOU("Material You", null, "Your wallpaper's colours (Android 12 and later)"),
    MIDNIGHT("Midnight", true, "Cool blue dark"),
    RUST("Rust", true, "Warm dark"),
    HIGH_CONTRAST("High contrast", true, "Black, white borders, bright yellow");

    companion object {
        fun parse(s: String?, fallback: AppTheme = ARC_DARK) = entries.firstOrNull { it.name == s } ?: fallback
        val darkOnes get() = entries.filter { it.dark != false }
        val lightOnes get() = entries.filter { it.dark != true }
    }
}

/** Extra colours the Material scheme has no slot for. */
data class Look(val hairline: Color, val cardBorder: Boolean, val tileBack: Color)
val LocalLook = staticCompositionLocalOf { Look(Color(0x22FFFFFF), false, Color(0xFF15181E)) }

private fun dark(bg: Long, card: Long, accent: Long, onAccent: Long = 0xFF1A1400, raised: Long = card, text: Long = 0xFFF2F2F2, muted: Long = 0xFFA1A1A6) = darkColorScheme(
    primary = Color(accent), onPrimary = Color(onAccent), primaryContainer = Color(accent).copy(alpha = 0.22f).compositeOver(Color(card)), onPrimaryContainer = Color(text),
    secondary = Color(0xFF5FC9A8), onSecondary = Color(0xFF00201A), secondaryContainer = Color(raised), onSecondaryContainer = Color(text),
    tertiary = Color(0xFF7AA2FF), tertiaryContainer = Color(raised), onTertiaryContainer = Color(text),
    background = Color(bg), onBackground = Color(text), surface = Color(bg), onSurface = Color(text),
    surfaceVariant = Color(raised), onSurfaceVariant = Color(muted),
    surfaceContainerLowest = Color(bg), surfaceContainerLow = Color(card), surfaceContainer = Color(card),
    surfaceContainerHigh = Color(raised), surfaceContainerHighest = Color(raised),
    outline = Color(muted).copy(alpha = 0.6f), outlineVariant = Color(muted).copy(alpha = 0.25f),
    error = Color(0xFFFF6B5E), errorContainer = Color(0xFF3A1512), onErrorContainer = Color(0xFFFFDAD5),
)

fun schemeFor(t: AppTheme): ColorScheme = when (t) {
    AppTheme.ARC_DARK, AppTheme.MATERIAL_YOU -> dark(0xFF0B0B0C, 0xFF1C1C1E, 0xFFF2C14E, raised = 0xFF2C2C2E)
    AppTheme.OLED -> dark(0xFF000000, 0xFF0E0E0F, 0xFFF2C14E, raised = 0xFF1A1A1C)
    AppTheme.MIDNIGHT -> dark(0xFF0B1020, 0xFF161D33, 0xFF7AA2FF, onAccent = 0xFF081230, raised = 0xFF222B47, muted = 0xFF9AA4C0)
    AppTheme.RUST -> dark(0xFF14100C, 0xFF221B15, 0xFFE07A4F, onAccent = 0xFF2A0F04, raised = 0xFF30271F, muted = 0xFFB8A898)
    AppTheme.HIGH_CONTRAST -> dark(0xFF000000, 0xFF000000, 0xFFFFD84D, raised = 0xFF141414, text = 0xFFFFFFFF, muted = 0xFFE0E0E0)
    AppTheme.LIGHT -> lightColorScheme(
        primary = Color(0xFF8A6500), onPrimary = Color.White, primaryContainer = Color(0xFFFFE8B0), onPrimaryContainer = Color(0xFF2A1F00),
        secondary = Color(0xFF1E7D62), secondaryContainer = Color(0xFFE5E5EA), onSecondaryContainer = Color(0xFF1C1C1E),
        tertiaryContainer = Color(0xFFE5E5EA),
        background = Color(0xFFF2F2F7), surface = Color(0xFFF2F2F7), onSurface = Color(0xFF1C1C1E),
        surfaceVariant = Color(0xFFE5E5EA), onSurfaceVariant = Color(0xFF5C5C62),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
        surfaceContainerHigh = Color(0xFFF7F7FA), surfaceContainerHighest = Color(0xFFE5E5EA),
        outlineVariant = Color(0x1F000000),
    )
}

/** Whether the dark side is showing now: Dark mode, or Automatic at night. */
@Composable
fun isNight(p: UiPrefs.Appearance): Boolean = when (p.mode) {
    UiPrefs.Mode.LIGHT -> false; UiPrefs.Mode.DARK -> true; UiPrefs.Mode.AUTO -> isSystemInDarkTheme()
}

/** Which theme is showing now, from the saved choice and the system's dark mode. */
@Composable
fun currentTheme(p: UiPrefs.Appearance): AppTheme = if (isNight(p)) p.darkTheme else p.lightTheme

/** Material You needs Android 12. */
val hasMaterialYou get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun StashTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val prefs by UiPrefs.get(ctx).appearance.collectAsState()
    val t = currentTheme(prefs)
    val night = isNight(prefs)
    val scheme = if (t == AppTheme.MATERIAL_YOU && hasMaterialYou)
        (if (night) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)) else schemeFor(t)
    val look = when (t) {
        AppTheme.OLED -> Look(Color(0x33FFFFFF), true, Color(0xFF15181E))
        AppTheme.HIGH_CONTRAST -> Look(Color(0xCCFFFFFF), true, Color(0xFF15181E))
        AppTheme.LIGHT -> Look(Color(0x1F000000), false, Color(0xFF2A2D33))
        AppTheme.MATERIAL_YOU -> if (night) Look(Color(0x1FFFFFFF), false, Color(0xFF15181E)) else Look(Color(0x1F000000), false, Color(0xFF2A2D33))
        else -> Look(Color(0x1FFFFFFF), false, Color(0xFF15181E))
    }
    val hc = t == AppTheme.HIGH_CONTRAST
    CompositionLocalProvider(LocalLook provides look) {
        MaterialTheme(colorScheme = scheme, typography = appTypography(hc), shapes = AppShapes, content = content)
    }
}

/** Large titles and clear hierarchy, after Apple's type scale. Numbers use tabular figures. */
private fun appTypography(heavy: Boolean): Typography {
    val b = Typography()
    val w = if (heavy) FontWeight.SemiBold else FontWeight.Normal
    return b.copy(
        displaySmall = b.displaySmall.copy(fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
        headlineMedium = b.headlineMedium.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        titleLarge = b.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = b.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = b.bodyLarge.copy(fontSize = 17.sp, fontWeight = w),
        bodyMedium = b.bodyMedium.copy(fontSize = 15.sp, fontWeight = w),
        bodySmall = b.bodySmall.copy(fontSize = 13.sp, fontWeight = w),
        labelLarge = b.labelLarge.copy(fontFeatureSettings = "tnum"),
        labelMedium = b.labelMedium.copy(fontFeatureSettings = "tnum"),
    )
}

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(24.dp),
)

/** Stash category colours, used in the stash map and its summary bar. Checked for contrast on every theme's cards. */
val CategoryColors: Map<StashCategory, Color> = mapOf(
    StashCategory.WEAPONS to Color(0xFFE0735E), StashCategory.MODS to Color(0xFFE59A6B), StashCategory.AUGMENTS to Color(0xFFD9A35B),
    StashCategory.AMMO to Color(0xFFE8C04A), StashCategory.QUICK_USE to Color(0xFF7CC47F), StashCategory.KEYS to Color(0xFF9AA0A8),
    StashCategory.MATERIALS to Color(0xFF6E9BD1), StashCategory.NATURE to Color(0xFF6FBF9A), StashCategory.RECYCLABLES to Color(0xFF8E8BD6),
    StashCategory.RESEARCH to Color(0xFF5FB8C8), StashCategory.TRINKETS to Color(0xFFC48BD6), StashCategory.OTHER to Color(0xFF8C8F96),
)

val Good = Color(0xFF5FC9A8)
val Warn = Color(0xFFE89B3A)

private val nf = NumberFormat.getIntegerInstance()
fun fmt(n: Number) = nf.format(n)

fun ago(t: Long): String {
    if (t <= 0) return "never"
    val m = ((System.currentTimeMillis() - t) / 60000).coerceAtLeast(0)
    return when { m < 1 -> "just now"; m < 60 -> "$m minutes ago"; m < 2880 -> "${m / 60} hours ago"; else -> "${m / 1440} days ago" }
}

/** Required MetaForge attribution. */
@Composable
fun MetaForgeCredit(modifier: Modifier = Modifier) {
    val link = MaterialTheme.colorScheme.primary
    Text(
        buildAnnotatedString {
            withLink(LinkAnnotation.Url("https://metaforge.app", androidx.compose.ui.text.TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) {
                append("Game data from MetaForge")
            }
        },
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier.padding(vertical = 12.dp),
    )
}

/** A number field that keeps its own text while typing and sends clamped values. */
@Composable
fun NumberField(value: Int, onValue: (Int) -> Unit, label: String, modifier: Modifier = Modifier, max: Int = Limits.MAX_QTY, blankZero: Boolean = false) {
    var text by remember(value) { mutableStateOf(if (blankZero && value == 0) "" else value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            val clean = t.filter { it.isDigit() }.take(6)
            text = clean
            // An empty field is left alone while typing, so the row doesn't vanish.
            val n = clean.toLongOrNull()?.coerceAtMost(max.toLong())?.toInt()
            if (n != null && n != value) onValue(n) else if (n == null && blankZero && value != 0) onValue(0)
        },
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
fun SectionTitle(t: String, modifier: Modifier = Modifier) =
    Text(t, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(top = 20.dp, bottom = 8.dp))
