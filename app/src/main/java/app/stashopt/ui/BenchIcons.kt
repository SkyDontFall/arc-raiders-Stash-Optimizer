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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stashopt.core.GameData

/**
 * Workshop station icons drawn after the game's own glyphs (the round chips on the workshop bar):
 * Scrappy's rooster, the workbench table, the Gear Bench shield, the Gunsmith's gun and gear, the
 * Explosives grenade, the Utility Station's crossed tools, the Refiner's orbit, the Medical Lab
 * cross and the Research Station microscope. Light glyph on a dark slate circle, as in game.
 */
private fun glyph(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

private val INK = SolidColor(Color.White)
private fun ImageVector.Builder.fill(evenOdd: Boolean = false, d: PathBuilder.() -> Unit) =
    path(fill = INK, pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero, pathBuilder = d)
private fun ImageVector.Builder.line(w: Float = 2f, d: PathBuilder.() -> Unit) =
    path(stroke = INK, strokeLineWidth = w, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = d)
private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) { moveTo(cx - r, cy); arcToRelative(r, r, 0f, true, true, 2 * r, 0f); arcToRelative(r, r, 0f, true, true, -2 * r, 0f); close() }

private val SCRAPPY = glyph("scrappy") {
    fill {
        circle(8.2f, 7.4f, 2.5f)
        moveTo(5.9f, 6.9f); lineTo(3.8f, 7.9f); lineTo(5.9f, 8.6f); close()           // beak
        moveTo(6.6f, 5.2f); lineTo(7.2f, 3.2f); lineTo(8.3f, 4.6f); lineTo(9.4f, 3.1f); lineTo(10.0f, 5.4f); close() // comb
        moveTo(6.8f, 9.6f); curveTo(6.2f, 14.5f, 8.6f, 18.2f, 12.6f, 18.2f); curveTo(16.6f, 18.2f, 19.2f, 15.6f, 19.6f, 12.2f)
        lineTo(21.2f, 5.2f); lineTo(17.6f, 9.4f); lineTo(18.4f, 4.4f); lineTo(15.2f, 10.6f); curveTo(13.0f, 11.6f, 10.6f, 11.2f, 9.8f, 9.4f); close() // body and tail
    }
    line(1.6f) { moveTo(11.4f, 18f); lineTo(10.8f, 21.2f); moveTo(14.2f, 18f); lineTo(14.8f, 21.2f) }
}
private val WORKBENCH = glyph("workbench") {
    fill { moveTo(3f, 5.5f); lineTo(21f, 5.5f); lineTo(21f, 8.5f); lineTo(3f, 8.5f); close() }
    fill { moveTo(4.5f, 8.5f); lineTo(7f, 8.5f); lineTo(7f, 19.5f); lineTo(4.5f, 19.5f); close(); moveTo(17f, 8.5f); lineTo(19.5f, 8.5f); lineTo(19.5f, 19.5f); lineTo(17f, 19.5f); close() }
    fill { moveTo(7f, 13f); lineTo(17f, 13f); lineTo(17f, 15f); lineTo(7f, 15f); close() }
}
private val GEAR_BENCH = glyph("gear") {
    line(2.2f) { moveTo(5f, 4f); lineTo(19f, 4f); lineTo(19f, 11f); curveTo(19f, 15.8f, 15.6f, 19f, 12f, 21f); curveTo(8.4f, 19f, 5f, 15.8f, 5f, 11f); close() }
    line(2.2f) { moveTo(9f, 7.5f); lineTo(9f, 11.5f); curveTo(9f, 13.4f, 10.3f, 14.6f, 12f, 14.6f); curveTo(13.7f, 14.6f, 15f, 13.4f, 15f, 11.5f); lineTo(15f, 7.5f) }
}
private val GUNSMITH = glyph("gunsmith") {
    fill { moveTo(2.5f, 6.5f); lineTo(15.5f, 6.5f); lineTo(15.5f, 9.8f); lineTo(11.8f, 9.8f); lineTo(10.2f, 15.6f); lineTo(7.2f, 15.6f); lineTo(8.4f, 9.8f); lineTo(2.5f, 9.8f); close() }
    line(2f) { circle(17.2f, 15.6f, 2.6f) }
    line(1.8f) {
        for (i in 0 until 8) { val a = Math.toRadians(i * 45.0); moveTo(17.2f + 3.6f * kotlin.math.cos(a).toFloat(), 15.6f + 3.6f * kotlin.math.sin(a).toFloat()); lineTo(17.2f + 4.6f * kotlin.math.cos(a).toFloat(), 15.6f + 4.6f * kotlin.math.sin(a).toFloat()) }
    }
}
private val EXPLOSIVES = glyph("explosives") {
    fill { circle(12.5f, 14.5f, 6.5f) }
    fill { moveTo(10f, 6.2f); lineTo(15f, 6.2f); lineTo(15f, 8.8f); lineTo(10f, 8.8f); close() }
    line(2f) { moveTo(14.5f, 6.6f); curveTo(17.5f, 6.6f, 19.6f, 8.6f, 20f, 11.5f) }
    line(1.6f) { circle(7.6f, 5.6f, 1.9f) }
}
private val UTILITY = glyph("utility") {
    line(2.4f) { moveTo(7.2f, 7.2f); lineTo(19f, 19f); moveTo(17f, 5f); lineTo(9.5f, 12.5f) }
    line(2f) { moveTo(3.6f, 6.2f); curveTo(3.6f, 4.1f, 5.4f, 3.2f, 7f, 3.6f); lineTo(5.6f, 5.6f); lineTo(7f, 7f); lineTo(9f, 5.6f); curveTo(9.4f, 7.2f, 8.3f, 9f, 6.2f, 9f) }
    fill { moveTo(4.2f, 16.6f); lineTo(7.4f, 13.4f); lineTo(10.6f, 16.6f); lineTo(7.4f, 19.8f); close() }
}
private val REFINER = glyph("refiner") {
    fill { circle(12f, 12f, 3.4f) }
    line(1.8f) {
        moveTo(3.6f, 17.2f); arcTo(9.6f, 3.6f, -35f, true, true, 20.4f, 6.8f); arcTo(9.6f, 3.6f, -35f, true, true, 3.6f, 17.2f); close()
    }
}
private val MEDICAL = glyph("medical") {
    fill(evenOdd = true) {
        moveTo(6f, 4f); lineTo(18f, 4f); curveTo(19.1f, 4f, 20f, 4.9f, 20f, 6f); lineTo(20f, 18f); curveTo(20f, 19.1f, 19.1f, 20f, 18f, 20f)
        lineTo(6f, 20f); curveTo(4.9f, 20f, 4f, 19.1f, 4f, 18f); lineTo(4f, 6f); curveTo(4f, 4.9f, 4.9f, 4f, 6f, 4f); close()
        moveTo(10.6f, 7.2f); lineTo(13.4f, 7.2f); lineTo(13.4f, 10.6f); lineTo(16.8f, 10.6f); lineTo(16.8f, 13.4f); lineTo(13.4f, 13.4f); lineTo(13.4f, 16.8f)
        lineTo(10.6f, 16.8f); lineTo(10.6f, 13.4f); lineTo(7.2f, 13.4f); lineTo(7.2f, 10.6f); lineTo(10.6f, 10.6f); close()
    }
}
private val RESEARCH = glyph("research") {
    fill { moveTo(8.6f, 2.8f); lineTo(11.4f, 2.2f); lineTo(13.8f, 11.8f); lineTo(11f, 12.4f); close() }
    line(2f) { moveTo(13.4f, 8.2f); curveTo(17.6f, 9f, 18.6f, 14.8f, 15.4f, 18f); moveTo(8.4f, 15.4f); lineTo(14.6f, 15.4f) }
    fill { moveTo(5f, 18.6f); lineTo(19f, 18.6f); lineTo(19f, 21f); lineTo(5f, 21f); close() }
}
private val FALLBACK_GLYPH = glyph("station") { line(2f) { circle(12f, 12f, 6f) } }

private val GLYPHS = mapOf(
    "scrappy" to SCRAPPY, "workbench" to WORKBENCH, "equipment_bench" to GEAR_BENCH, "weapon_bench" to GUNSMITH,
    "explosives_bench" to EXPLOSIVES, "utility_bench" to UTILITY, "refiner" to REFINER, "med_station" to MEDICAL, "research_station" to RESEARCH,
)

/** The workshop bar's order in game. */
val BENCH_ORDER = listOf("scrappy", "workbench", "equipment_bench", "weapon_bench", "explosives_bench", "utility_bench", "refiner", "med_station", "research_station")

private val CHIP = Color(0xFF353B4F)
private val GLYPH_INK = Color(0xFFD7DAE3)

/** I, II, III, IV... as the workshop shows levels. */
fun roman(n: Int): String = listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII").getOrElse(n) { n.toString() }

fun hasBenchIcon(id: String) = id in GLYPHS

/** The station's glyph on a round dark chip, like the game's workshop bar. */
@Composable
fun BenchIcon(id: String, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(CHIP, CircleShape), contentAlignment = Alignment.Center) {
        Icon(GLYPHS[id] ?: FALLBACK_GLYPH, null, tint = GLYPH_INK, modifier = Modifier.size(size * 0.62f))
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
