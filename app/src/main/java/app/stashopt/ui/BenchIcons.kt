package app.stashopt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stashopt.core.GameData

/**
 * Workshop station icons retraced in 2.2 from the game's own workshop rail
 * (docs/reference/ingame-station-icons.png): each glyph's outline was traced from a 16x upscale of
 * the in-game chip and simplified, so the shapes, stroke weights and how much of the circle they
 * fill match the game. The viewport is the whole chip: 24 units = the circle's diameter. Workbench
 * and Medical Lab are plain geometry, measured from the same picture. Scrappy's rooster, the bench,
 * the Gear Bench shield, the Gunsmith's gun and gear, the Explosives grenade, the Utility Station's
 * crossed tools, the Refiner's orbits, the Medical Lab cross and the Research Station microscope.
 */
private fun glyph(name: String, d: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes(d), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.White)).build()

private val SCRAPPY = glyph("scrappy",
    "M17.22 5.46 L16.86 5.41 L16.71 5.84 L16.76 8.30 L16.97 9.03 L16.73 9.39 L16.11 9.62 L15.62 9.31 L15.44 9.00 L15.54 8.53 L16.27 7.91 L16.24 7.50 L15.72" +
    " 6.26 L14.97 5.41 L14.38 4.99 L13.60 4.76 L13.24 4.86 L13.16 7.78 L13.34 8.02 L13.94 8.15 L14.02 8.35 L13.29 9.26 L13.19 11.09 L12.88 11.48 L12.62 11." +
    "33 L12.44 10.47 L11.84 9.65 L11.15 9.13 L10.60 9.00 L10.27 9.18 L10.24 11.15 L10.11 11.35 L9.88 11.41 L9.67 11.09 L9.59 10.34 L9.08 9.23 L8.20 8.17 L7" +
    ".73 7.76 L6.93 7.34 L5.92 7.03 L5.46 7.11 L5.38 11.82 L5.74 13.53 L6.16 14.46 L7.27 15.67 L7.91 16.22 L9.44 16.84 L9.80 17.12 L10.01 19.14 L10.32 19.2" +
    "2 L10.63 19.03 L10.63 17.48 L11.02 17.15 L11.53 17.15 L11.84 17.35 L11.90 19.01 L12.16 19.22 L12.52 19.14 L12.70 17.15 L14.82 16.09 L16.11 14.82 L16.5" +
    "8 14.07 L17.09 12.44 L17.20 10.58 L17.46 10.24 L18.36 9.72 L18.26 9.44 L17.35 8.95 L17.07 8.53 L17.17 8.07 L17.77 7.29 L17.92 6.85 L17.84 6.13Z")
private val WORKBENCH = glyph("workbench",
    "M6.4 5.8H17.6V10.8H6.4Z M6.4 12.7H17.6V18.8H15.3V14.8H8.7V18.8H6.4Z")
private val GEAR_BENCH = glyph("equipment_bench",
    "M9.72 8.77 L9.47 8.95 L9.36 9.28 L9.36 13.24 L9.47 14.25 L9.80 15.23 L10.29 15.96 L11.12 16.47 L12.36 16.58 L13.01 16.42 L13.97 15.65 L14.53 14.25 L14" +
    ".64 13.22 L14.59 9.05 L14.12 8.74Z M18.13 7.19 L17.53 7.42 L16.40 8.72 L16.29 9.21 L16.32 13.78 L16.16 14.84 L15.83 15.98 L15.18 17.04 L14.59 17.59 L1" +
    "3.22 18.41 L13.11 19.58 L13.40 20.09 L13.73 20.12 L14.69 19.84 L16.11 18.88 L16.99 17.82 L17.87 16.01 L18.31 13.16 L18.31 7.71Z M5.87 7.19 L5.69 7.71 " +
    "L5.69 13.16 L6.13 16.01 L7.01 17.82 L7.89 18.88 L9.31 19.84 L10.14 20.09 L10.60 20.09 L10.89 19.55 L10.73 18.34 L9.47 17.64 L8.74 16.97 L8.12 15.91 L7" +
    ".68 13.99 L7.71 9.21 L7.60 8.72 L6.47 7.42Z M7.32 5.33 L7.53 5.77 L8.53 6.75 L9.34 7.09 L14.87 7.06 L15.47 6.75 L16.68 5.43 L16.50 5.15 L15.93 5.07 L8" +
    ".07 5.07 L7.50 5.15Z")
private val GUNSMITH = glyph("weapon_bench",
    "M6.44 7.76 L5.77 8.35 L5.61 8.69 L6.18 9.85 L5.82 10.91 L5.41 11.35 L4.58 11.46 L4.27 11.66 L4.24 12.80 L4.53 13.09 L5.41 13.27 L5.87 13.89 L6.08 14.8" +
    "7 L5.59 15.52 L5.51 15.96 L6.05 16.63 L6.59 16.81 L7.40 16.29 L7.99 16.34 L8.97 16.89 L9.16 17.82 L9.39 18.13 L10.47 18.21 L10.78 17.92 L10.97 16.99 L" +
    "11.72 16.34 L11.64 15.65 L11.12 14.74 L9.47 14.72 L8.64 14.28 L8.09 13.73 L7.66 12.80 L7.66 11.90 L8.17 10.86 L9.10 10.03 L9.16 9.47 L8.59 8.35 L7.58 " +
    "8.38 L6.83 7.78Z M10.03 5.07 L9.44 5.53 L9.36 6.03 L12.41 9.21 L12.49 9.59 L11.97 10.27 L11.92 10.73 L13.27 12.28 L13.22 12.59 L12.47 13.55 L12.47 14." +
    "46 L12.93 15.10 L13.86 15.41 L14.15 15.67 L14.15 16.06 L13.47 17.84 L13.45 18.34 L13.94 18.75 L14.84 19.11 L15.34 19.11 L15.65 18.75 L16.71 16.24 L17." +
    "09 16.14 L17.56 16.37 L17.92 16.29 L19.47 14.74 L19.58 14.33 L10.45 5.15Z M13.66 13.34 L14.15 13.42 L14.51 13.89 L14.43 14.35 L13.97 14.72 L13.45 14.6" +
    "1 L13.14 14.12 L13.22 13.68Z")
private val EXPLOSIVES = glyph("explosives_bench",
    "M15.67 8.69 L15.23 8.82 L9.16 12.67 L8.90 13.03 L9.34 14.02 L12.03 17.95 L13.40 18.88 L14.90 19.22 L16.66 18.93 L17.97 18.13 L18.59 17.38 L19.09 16.42" +
    " L19.27 15.44 L19.19 14.20 L18.65 12.93 L16.29 9.26Z M9.65 4.99 L9.13 5.12 L6.03 7.09 L5.59 7.81 L4.66 12.54 L6.65 15.75 L7.06 16.06 L7.58 15.93 L8.07" +
    " 15.47 L7.94 14.92 L6.28 12.23 L6.93 8.90 L7.16 8.33 L8.20 7.55 L8.51 7.53 L8.84 7.76 L9.21 8.33 L9.21 8.66 L8.22 9.54 L8.12 9.88 L8.64 10.68 L9.03 10" +
    ".73 L13.19 8.15 L13.66 7.66 L13.37 6.96 L12.96 6.67 L11.79 7.19 L11.38 7.14 L10.97 6.75 L9.98 5.20Z")
private val UTILITY = glyph("utility_bench",
    "M9.44 13.37 L9.08 13.29 L8.82 13.42 L4.45 17.82 L4.37 18.21 L5.61 19.55 L6.03 19.63 L6.23 19.53 L10.66 15.08 L10.60 14.51Z M6.34 4.60 L4.53 6.41 L4.37" +
    " 6.70 L4.47 7.11 L5.28 7.78 L6.16 7.47 L6.59 7.66 L7.09 8.20 L7.32 9.05 L7.68 9.57 L14.43 16.32 L14.95 16.68 L15.75 16.89 L16.34 17.41 L16.53 17.84 L1" +
    "6.22 18.72 L16.42 19.06 L17.02 19.60 L17.59 19.47 L19.40 17.66 L19.55 17.35 L19.45 16.99 L18.67 16.32 L18.34 16.32 L17.79 16.60 L17.38 16.47 L16.81 15" +
    ".85 L16.60 15.03 L16.37 14.66 L9.31 7.60 L8.15 7.19 L7.53 6.62 L7.40 6.18 L7.66 5.72 L7.68 5.35 L7.22 4.73 L6.75 4.45Z M18.67 4.42 L17.92 4.16 L17.17 " +
    "4.19 L16.45 4.50 L15.80 5.12 L15.49 5.77 L15.23 6.96 L13.24 9.08 L13.34 9.62 L14.41 10.68 L15.03 10.73 L16.97 8.84 L18.47 8.46 L19.09 8.07 L19.47 7.63" +
    " L19.84 6.80 L19.84 5.95 L19.50 5.20Z M17.28 5.30 L17.72 5.25 L18.21 5.41 L18.72 6.05 L18.62 6.96 L18.26 7.34 L17.90 7.50 L17.04 7.34 L16.55 6.70 L16." +
    "53 6.13 L16.68 5.74Z")
private val REFINER = glyph("refiner",
    "M5.48 13.37 L4.47 15.23 L4.11 16.63 L4.16 18.05 L4.73 19.06 L5.72 19.76 L7.06 19.91 L8.72 19.55 L10.47 18.67 L10.66 18.47 L10.55 18.03 L9.52 17.25 L9." +
    "13 17.28 L7.24 18.00 L6.57 18.00 L6.10 17.69 L5.97 17.22 L6.03 16.66 L6.70 14.95 L6.75 14.48 L5.92 13.40Z M11.87 10.73 L11.04 11.15 L10.76 11.72 L10.7" +
    "3 12.16 L11.15 12.96 L11.72 13.24 L12.16 13.27 L12.96 12.85 L13.24 12.28 L13.27 11.84 L12.88 11.07 L12.44 10.81Z M13.53 5.33 L13.34 5.56 L13.40 5.90 L" +
    "14.51 6.75 L16.78 6.00 L17.43 6.00 L17.90 6.31 L18.03 6.72 L17.95 7.53 L17.30 9.05 L17.25 9.52 L18.08 10.60 L18.52 10.63 L19.50 8.84 L19.89 7.37 L19.8" +
    "4 5.95 L19.27 4.94 L18.28 4.24 L16.94 4.09 L15.28 4.45Z M4.97 4.71 L4.37 5.43 L4.11 6.21 L4.11 7.37 L4.45 8.72 L6.03 11.69 L7.50 13.63 L8.64 14.87 L10" +
    ".19 16.34 L12.34 18.00 L15.28 19.55 L16.45 19.86 L17.56 19.91 L18.41 19.71 L19.06 19.27 L19.63 18.57 L19.89 17.79 L19.89 16.66 L19.55 15.28 L17.97 12." +
    "31 L15.36 9.13 L13.81 7.66 L11.66 6.00 L8.90 4.53 L7.68 4.16 L6.44 4.09 L5.59 4.29Z M6.21 6.18 L6.75 5.97 L7.34 6.03 L9.75 7.06 L12.34 8.90 L14.66 11." +
    "15 L16.42 13.40 L17.53 15.41 L18.03 17.02 L17.95 17.59 L17.69 17.90 L17.25 18.03 L16.66 17.97 L14.61 17.15 L12.41 15.70 L10.09 13.63 L8.30 11.59 L6.91" +
    " 9.49 L6.03 7.37 L5.97 6.70Z")
private val MEDICAL = glyph("med_station",
    "M5.8 4.95H18.2A1 1 0 0 1 19.2 5.95V18.05A1 1 0 0 1 18.2 19.05H5.8A1 1 0 0 1 4.8 18.05V5.95A1 1 0 0 1 5.8 4.95Z M10.6 7.6V10.6H7.6V13.4H10.6V16.4H13.4V" +
    "13.4H16.4V10.6H13.4V7.6Z")
private val RESEARCH = glyph("research_station",
    "M8.41 13.60 L8.41 13.86 L8.74 14.17 L9.21 14.12 L9.21 13.76 L9.00 13.53 L8.66 13.45Z M12.62 7.03 L12.18 6.96 L11.69 7.34 L9.00 11.53 L8.61 12.44 L8.84" +
    " 12.88 L9.28 13.24 L10.14 13.45 L10.53 13.16 L12.08 10.89 L12.57 10.78 L13.03 10.97 L13.97 11.72 L14.69 12.85 L14.90 14.35 L14.61 15.47 L13.71 16.66 L" +
    "13.14 17.07 L12.31 17.38 L11.59 17.51 L7.01 17.56 L6.80 17.72 L6.67 18.16 L6.75 18.78 L7.01 19.03 L16.81 19.09 L17.25 18.78 L17.33 18.16 L17.12 17.64 " +
    "L15.85 17.48 L15.54 17.25 L15.57 16.94 L16.22 15.72 L16.40 14.95 L16.47 13.71 L16.24 12.47 L15.21 10.73 L13.37 9.28 L13.29 8.87 L13.60 8.28 L13.66 7.8" +
    "4 L13.42 7.50Z M12.44 5.90 L12.52 6.34 L13.66 7.16 L14.15 7.34 L14.53 7.19 L14.46 6.78 L13.34 5.97 L12.85 5.74Z")
private val FALLBACK_GLYPH = glyph("station", "M12 6.5A5.5 5.5 0 1 1 11.99 6.5Z M12 8.5A3.5 3.5 0 1 0 12.01 8.5Z")

private val GLYPHS = mapOf(
    "scrappy" to SCRAPPY, "workbench" to WORKBENCH, "equipment_bench" to GEAR_BENCH, "weapon_bench" to GUNSMITH,
    "explosives_bench" to EXPLOSIVES, "utility_bench" to UTILITY, "refiner" to REFINER, "med_station" to MEDICAL, "research_station" to RESEARCH,
)

/** The workshop bar's order in game. */
val BENCH_ORDER = listOf("scrappy", "workbench", "equipment_bench", "weapon_bench", "explosives_bench", "utility_bench", "refiner", "med_station", "research_station")

private val CHIP = Color(0xFF353B4F)
private val GLYPH_INK = Color(0xFFA9ABB1)

/** I, II, III, IV... as the workshop shows levels. */
fun roman(n: Int): String = listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII").getOrElse(n) { n.toString() }

fun hasBenchIcon(id: String) = id in GLYPHS

/** The station's glyph on a round dark chip, like the game's workshop bar. */
@Composable
fun BenchIcon(id: String, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(CHIP, CircleShape), contentAlignment = Alignment.Center) {
        Icon(GLYPHS[id] ?: FALLBACK_GLYPH, null, tint = GLYPH_INK, modifier = Modifier.size(size))
    }
}

/** "[icon] Gear Bench 2" for craft steps and recipes. Several benches are joined with "or". */
@Composable
fun BenchLabel(d: GameData, benches: List<String>, level: Int, style: TextStyle = MaterialTheme.typography.bodySmall, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, prefix: String = "") {
    if (benches.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (prefix.isNotEmpty()) Text(prefix, style = style, color = color)
        benches.forEachIndexed { i, b ->
            if (i > 0) Text(" or ", style = style, color = color)
            BenchIcon(b, 20.dp)
            Text(" ${d.benches[b] ?: b} $level", style = style, color = color)
        }
    }
}
