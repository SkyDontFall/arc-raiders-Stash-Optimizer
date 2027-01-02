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
import app.stashopt.core.Types

/**
 * Workshop station icons, redrawn in 2.2 to match the game's workshop rail
 * (docs/reference/ingame-station-icons.png) with hard edges. Each glyph is built from exact shapes
 * (rectangles, discs, ellipses, rotated bars and straight-edged polygons) whose sizes were fitted
 * to a 16x upscale of the in-game chip, instead of tracing its blurry outline, so straight edges stay
 * straight and corners stay sharp. The viewport is the whole chip: 24 units = the circle's diameter.
 * Subpaths may overlap: they are filled non-zero, with holes wound the other way.
 */
private fun glyph(name: String, d: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes(d), pathFillType = PathFillType.NonZero, fill = SolidColor(Color.White)).build()

private val SCRAPPY = glyph("scrappy",
    "M17.81 6.76 L17.68 7.26 L17.47 7.64 L17.35 7.75 L17.21 7.82 L17.09 7.83 L16.97 7.77 L16.86 7.62 L16.79 7.38 L16.77 7.07 L16.80 6.77 L16.88 6.44 L17.01" +
    " 6.15 L17.17 5.92 L17.32 5.80 L17.43 5.77 L17.54 5.78 L17.64 5.84 L17.73 5.96 L17.82 6.31Z M15.62 6.40 L15.74 6.81 L15.83 7.28 L15.85 7.75 L15.80 8.15" +
    " L15.91 8.19 L15.75 8.27 L15.60 8.41 L15.48 8.58 L15.43 8.72 L15.40 8.93 L15.43 9.13 L15.48 9.27 L15.60 9.44 L15.75 9.58 L15.98 9.69 L16.19 9.71 L16.4" +
    "4 9.67 L16.63 9.58 L16.81 9.40 L16.92 9.23 L16.97 9.01 L17.04 9.12 L18.49 9.60 L17.29 10.00 L17.25 10.48 L17.29 10.49 L17.04 11.99 L17.05 12.35 L17.00" +
    " 12.82 L16.85 13.44 L16.68 13.89 L16.37 14.46 L15.97 15.00 L15.49 15.49 L15.08 15.82 L14.64 16.11 L14.00 16.44 L13.31 16.70 L12.60 16.88 L12.60 19.16 " +
    "L11.90 19.16 L11.90 16.98 L11.27 17.01 L10.58 16.98 L10.58 19.16 L9.88 19.16 L9.88 16.87 L9.24 16.70 L8.55 16.44 L7.91 16.11 L7.33 15.71 L6.81 15.25 L" +
    "6.37 14.74 L6.01 14.18 L5.75 13.59 L5.58 12.97 L5.50 12.35 L5.50 6.88 L6.21 7.10 L7.01 7.48 L7.74 7.97 L8.40 8.56 L8.96 9.25 L9.34 9.87 L9.70 10.68 L9" +
    ".93 11.50 L10.24 11.50 L10.15 10.99 L10.13 10.54 L10.17 10.12 L10.28 9.71 L10.42 9.47 L10.56 9.32 L10.75 9.20 L10.96 9.17 L11.19 9.21 L11.45 9.35 L11." +
    "71 9.59 L11.92 9.87 L12.13 10.25 L12.28 10.62 L12.40 11.08 L12.46 11.50 L13.17 11.50 L13.37 10.65 L13.30 10.35 L13.29 10.09 L13.31 9.76 L13.37 9.51 L1" +
    "3.49 9.20 L13.62 8.98 L13.78 8.77 L14.02 8.54 L13.78 8.21 L13.59 7.85 L13.44 7.47 L13.32 6.99 L13.26 6.51 L13.26 6.13 L13.32 5.77 L13.44 5.42 L13.65 5" +
    ".12 L13.88 4.96 L14.19 4.91 L14.53 5.00 L14.82 5.19 L15.14 5.53 L15.39 5.90Z")
private val WORKBENCH = glyph("workbench",
    "M17.60 5.80 L17.60 10.80 L6.40 10.80 L6.40 5.80Z M17.60 18.80 L15.20 18.80 L15.20 15.00 L8.80 15.00 L8.80 18.80 L6.40 18.80 L6.40 12.60 L17.60 12.60Z")
private val GEAR_BENCH = glyph("equipment_bench",
    "M15.80 7.00 L8.20 7.00 L6.80 5.00 L17.20 5.00Z M9.40 14.20 L9.40 8.60 L14.60 8.60 L14.59 14.45 L14.51 14.87 L14.37 15.27 L14.16 15.64 L13.90 15.98 L13" +
    ".65 16.21 L13.30 16.45 L12.92 16.63 L12.59 16.73 L12.17 16.79 L11.75 16.79 L11.41 16.73 L11.01 16.60 L10.63 16.41 L10.35 16.21 L10.05 15.91 L9.84 15.6" +
    "4 L9.63 15.27 L9.51 14.95 L9.42 14.54Z M10.38 18.11 L11.00 18.29 L11.00 20.12 L10.34 19.98 L9.55 19.71 L8.80 19.34 L8.10 18.88 L7.47 18.33 L6.92 17.70" +
    " L6.46 17.00 L6.09 16.25 L5.94 15.86 L5.77 15.25 L5.65 14.64 L5.61 14.22 L5.60 6.80 L7.40 7.90 L7.40 13.95 L7.49 14.70 L7.60 15.14 L7.75 15.56 L7.94 1" +
    "5.97 L8.26 16.48 L8.54 16.83 L8.86 17.16 L9.20 17.45 L9.57 17.71 L9.97 17.93Z M16.56 14.40 L16.60 13.80 L16.60 7.90 L18.40 6.80 L18.39 14.22 L18.35 14" +
    ".64 L18.23 15.25 L18.12 15.66 L17.91 16.25 L17.54 17.00 L17.08 17.70 L16.53 18.33 L15.90 18.88 L15.20 19.34 L14.45 19.71 L13.66 19.98 L13.00 20.12 L13" +
    ".00 18.29 L13.62 18.11 L14.30 17.78 L14.92 17.36 L15.36 16.94 L15.82 16.36 L16.19 15.70 L16.44 14.99Z")
private val GUNSMITH = glyph("weapon_bench",
    "M8.70 8.17 L10.17 9.70 L10.04 10.00 L9.43 10.05 L8.91 10.21 L8.44 10.50 L8.04 10.88 L7.75 11.34 L7.56 11.86 L7.50 12.40 L7.56 12.94 L7.71 13.39 L7.95 " +
    "13.80 L8.26 14.15 L8.63 14.44 L9.05 14.65 L9.51 14.77 L9.98 14.80 L10.49 14.73 L10.49 15.06 L11.48 16.51 L10.85 16.70 L10.85 18.00 L8.95 18.00 L8.95 1" +
    "6.70 L8.22 16.47 L7.53 16.11 L6.61 17.03 L5.27 15.69 L6.19 14.77 L5.83 14.08 L5.60 13.35 L4.30 13.35 L4.30 11.45 L5.60 11.45 L5.83 10.72 L6.19 10.03 L" +
    "5.27 9.11 L6.61 7.77 L7.53 8.69 L7.95 8.45Z M9.31 6.00 L9.39 5.56 L10.01 5.04 L10.34 5.04 L19.63 14.33 L17.87 16.37 L16.99 16.06 L16.68 16.22 L15.34 1" +
    "9.16 L13.42 18.36 L14.20 15.67 L12.88 15.10 L12.44 14.46 L12.44 13.55 L13.34 12.36 L11.87 10.68 L12.49 9.28Z M14.52 14.05 L14.48 13.77 L14.34 13.53 L1" +
    "4.12 13.35 L13.85 13.28 L13.57 13.32 L13.33 13.46 L13.15 13.68 L13.08 13.95 L13.12 14.23 L13.26 14.47 L13.48 14.65 L13.75 14.72 L14.03 14.68 L14.27 14" +
    ".54 L14.45 14.32Z")
private val EXPLOSIVES = glyph("explosives_bench",
    "M8.83 12.96 L15.85 8.54 L18.59 12.88 L18.90 13.48 L19.14 14.26 L19.23 14.93 L19.20 15.61 L19.02 16.40 L18.69 17.15 L18.22 17.81 L17.63 18.37 L16.94 18" +
    ".80 L16.18 19.10 L15.38 19.23 L14.56 19.21 L13.77 19.03 L13.27 18.83 L12.68 18.48 L12.26 18.14 L11.89 17.75 L11.57 17.31Z M9.23 5.04 L9.70 4.97 L11.38" +
    " 7.16 L11.74 7.24 L13.03 6.65 L13.71 7.71 L8.95 10.78 L8.53 10.63 L8.09 9.70 L9.21 8.74 L9.18 8.22 L8.66 7.55 L8.28 7.50 L7.22 8.25 L6.28 12.31 L8.12 " +
    "15.44 L7.11 16.11 L6.18 15.10 L4.63 12.52 L5.59 7.78 L6.00 7.09Z")
private val UTILITY = glyph("utility_bench",
    "M4.41 6.76 L6.46 4.71 L7.45 5.70 L6.78 6.37 L7.91 7.50 L8.30 7.11 L8.72 7.54 L8.69 7.57 L16.33 15.21 L15.62 15.92 L16.36 15.18 L16.79 15.60 L16.40 15." +
    "99 L17.53 17.12 L18.20 16.45 L19.19 17.44 L17.14 19.49 L16.15 18.50 L16.82 17.83 L15.69 16.70 L15.30 17.09 L14.88 16.66 L14.91 16.63 L7.27 8.99 L7.24 " +
    "9.02 L6.81 8.60 L7.20 8.21 L6.07 7.08 L5.40 7.75Z M19.97 6.01 L19.99 6.56 L19.95 6.87 L19.87 7.17 L19.75 7.46 L19.60 7.73 L19.24 8.15 L19.00 8.35 L18." +
    "73 8.52 L18.45 8.65 L18.14 8.74 L17.84 8.79 L17.52 8.80 L16.92 8.70 L14.31 11.31 L12.69 9.69 L15.30 7.08 L15.21 6.64 L15.21 6.24 L15.28 5.78 L15.41 5." +
    "41 L15.60 5.07 L15.90 4.70 L16.20 4.45 L16.54 4.25 L17.06 4.06 L17.60 4.00 L18.14 4.06 L18.66 4.25 L19.12 4.54 L19.50 4.94 L19.79 5.41 L19.90 5.70Z M1" +
    "8.59 6.56 L18.57 6.17 L18.41 5.82 L18.13 5.55 L17.76 5.41 L17.37 5.43 L17.02 5.59 L16.75 5.87 L16.61 6.24 L16.63 6.63 L16.79 6.98 L17.07 7.25 L17.44 7" +
    ".39 L17.83 7.37 L18.18 7.21 L18.45 6.93Z M9.76 12.95 L11.25 14.44 L5.52 20.17 L4.03 18.68Z")
private val REFINER = glyph("refiner",
    "M18.74 4.44 L19.11 4.69 L19.31 4.89 L19.48 5.13 L19.63 5.39 L19.81 6.01 L19.86 6.53 L19.85 6.92 L19.74 7.74 L19.56 8.41 L19.40 8.87 L18.99 9.84 L18.38" +
    " 10.99 L17.76 10.17 L17.15 9.44 L17.51 8.77 L17.74 8.28 L17.90 7.83 L18.01 7.42 L18.06 7.05 L18.04 6.63 L17.96 6.38 L17.82 6.18 L17.62 6.04 L17.27 5.9" +
    "4 L16.95 5.94 L16.58 5.99 L16.17 6.10 L15.72 6.26 L15.23 6.49 L14.56 6.85 L13.83 6.24 L13.01 5.62 L13.91 5.13 L14.65 4.79 L15.59 4.44 L16.26 4.26 L17." +
    "08 4.15 L17.65 4.15 L18.31 4.27Z M19.48 18.87 L19.21 19.21 L18.87 19.48 L18.46 19.68 L17.99 19.81 L17.47 19.86 L16.89 19.84 L16.04 19.69 L15.36 19.49 " +
    "L14.65 19.21 L13.66 18.74 L12.90 18.32 L12.13 17.83 L11.36 17.28 L10.59 16.68 L9.84 16.04 L9.11 15.36 L8.41 14.65 L7.52 13.66 L6.91 12.90 L6.35 12.13 " +
    "L5.84 11.36 L5.39 10.59 L5.01 9.84 L4.69 9.11 L4.44 8.41 L4.26 7.74 L4.16 7.11 L4.14 6.53 L4.19 6.01 L4.32 5.54 L4.52 5.13 L4.79 4.79 L5.13 4.52 L5.54" +
    " 4.32 L6.01 4.19 L6.53 4.14 L7.11 4.16 L7.74 4.26 L8.41 4.44 L9.11 4.69 L9.84 5.01 L10.59 5.39 L11.36 5.84 L12.13 6.35 L12.90 6.91 L13.66 7.52 L14.89 " +
    "8.64 L15.59 9.35 L16.26 10.09 L17.28 11.36 L17.83 12.13 L18.32 12.90 L18.74 13.66 L19.11 14.40 L19.40 15.13 L19.63 15.82 L19.74 16.26 L19.84 16.89 L19" +
    ".86 17.47 L19.81 17.99 L19.68 18.46Z M17.46 17.80 L17.66 17.66 L17.80 17.46 L17.88 17.21 L17.91 16.92 L17.88 16.57 L17.80 16.18 L17.46 15.28 L16.91 14" +
    ".26 L16.04 12.96 L15.12 11.81 L14.08 10.66 L12.96 9.56 L11.61 8.40 L10.47 7.56 L9.38 6.88 L8.88 6.62 L8.25 6.34 L7.82 6.20 L7.43 6.12 L7.08 6.09 L6.79" +
    " 6.12 L6.54 6.20 L6.34 6.34 L6.20 6.54 L6.12 6.79 L6.09 7.08 L6.12 7.43 L6.20 7.82 L6.34 8.25 L6.79 9.21 L7.43 10.28 L8.25 11.42 L9.05 12.39 L10.10 13" +
    ".53 L11.04 14.44 L12.19 15.44 L13.34 16.31 L14.44 17.02 L15.44 17.53 L16.32 17.83 L16.69 17.90 L17.02 17.91 L17.21 17.88Z M13.24 11.88 L13.24 12.12 L1" +
    "3.20 12.36 L13.10 12.59 L12.97 12.79 L12.79 12.97 L12.59 13.10 L12.36 13.20 L12.12 13.24 L11.88 13.24 L11.64 13.20 L11.41 13.10 L11.21 12.97 L11.03 12" +
    ".79 L10.90 12.59 L10.80 12.36 L10.76 12.12 L10.76 11.88 L10.80 11.64 L10.90 11.41 L11.03 11.21 L11.21 11.03 L11.41 10.90 L11.64 10.80 L11.88 10.76 L12" +
    ".12 10.76 L12.36 10.80 L12.59 10.90 L12.79 11.03 L12.97 11.21 L13.10 11.41 L13.20 11.64Z M5.26 13.66 L5.62 13.01 L6.24 13.83 L6.85 14.56 L6.49 15.23 L" +
    "6.26 15.72 L6.05 16.31 L5.96 16.71 L5.93 17.06 L5.96 17.37 L6.08 17.69 L6.24 17.87 L6.46 17.99 L6.73 18.06 L7.05 18.06 L7.42 18.01 L7.83 17.90 L8.28 1" +
    "7.74 L8.77 17.51 L9.44 17.15 L10.17 17.76 L10.99 18.38 L10.09 18.87 L9.11 19.31 L8.18 19.63 L7.32 19.81 L6.72 19.86 L6.01 19.81 L5.39 19.63 L5.13 19.4" +
    "8 L4.89 19.31 L4.69 19.11 L4.52 18.87 L4.37 18.61 L4.27 18.31 L4.16 17.82 L4.15 17.08 L4.26 16.26 L4.51 15.36 L4.79 14.65Z")
private val MEDICAL = glyph("med_station",
    "M5.41 5.01 L18.50 5.00 L18.77 5.05 L18.99 5.21 L19.15 5.43 L19.20 5.70 L19.20 18.30 L19.15 18.57 L18.99 18.79 L18.77 18.95 L18.50 19.00 L5.50 19.00 L5" +
    ".23 18.95 L5.01 18.79 L4.85 18.57 L4.80 18.30 L4.80 5.70 L4.85 5.43 L5.01 5.21 L5.23 5.05Z M10.60 16.10 L13.40 16.10 L13.40 13.40 L16.20 13.40 L16.20 " +
    "10.60 L13.40 10.60 L13.40 7.90 L10.60 7.90 L10.60 10.60 L7.80 10.60 L7.80 13.40 L10.60 13.40Z")
private val RESEARCH = glyph("research_station",
    "M11.99 6.42 L12.49 5.67 L14.74 7.18 L14.24 7.93Z M9.73 10.69 L9.48 10.52 L11.96 6.82 L13.87 8.11 L13.24 9.05 L13.82 9.24 L14.32 9.49 L14.79 9.79 L15.2" +
    "1 10.15 L15.59 10.56 L15.92 11.02 L16.18 11.51 L16.39 12.03 L16.55 12.70 L16.60 13.30 L16.60 17.40 L17.40 17.40 L17.40 19.20 L6.60 19.20 L6.60 17.40 L" +
    "14.32 17.40 L14.56 17.22 L14.76 16.98 L14.94 16.61 L15.00 16.20 L15.10 16.20 L15.10 13.40 L15.05 12.84 L14.93 12.40 L14.74 11.97 L14.54 11.66 L14.24 1" +
    "1.30 L13.82 10.94 L13.33 10.66 L12.80 10.48 L12.33 10.41 L11.39 11.80 L10.44 11.16 L11.14 11.63 L9.81 13.63 L8.40 12.68Z M7.98 13.48 L8.28 13.03 L9.53" +
    " 13.86 L9.22 14.32Z")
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
    if (Types.IN_RAID in benches) { Text("Only during a raid", style = style, color = color); return }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (prefix.isNotEmpty()) Text(prefix, style = style, color = color)
        benches.forEachIndexed { i, b ->
            if (i > 0) Text(" or ", style = style, color = color)
            BenchIcon(b, 20.dp)
            Text(" ${d.benches[b] ?: b} $level", style = style, color = color)
        }
    }
}
