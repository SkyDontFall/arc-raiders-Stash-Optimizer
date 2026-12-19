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
import app.stashopt.core.Kind
import app.stashopt.core.Limits
import java.text.NumberFormat

@Composable
fun StashTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicDarkColorScheme(ctx)
    else darkColorScheme(primary = Color(0xFFE8B33A), secondary = Color(0xFF5FC9A8), background = Color(0xFF121212), surface = Color(0xFF1A1C20))
    MaterialTheme(colorScheme = scheme, content = content)
}

val KindColors = mapOf(
    Kind.MAT to Color(0xFF6E9BD1), Kind.USE to Color(0xFFE8B33A), Kind.GEAR to Color(0xFFD9705B),
    Kind.TRIN to Color(0xFFB98BD6), Kind.OTH to Color(0xFF8C8F96), Kind.RES to Color(0xFF5FB8A8),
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
