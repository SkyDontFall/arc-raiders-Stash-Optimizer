package app.stashopt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stashopt.core.GameData

/**
 * A drawn icon and colour for each workshop station, so they can be told apart at a glance.
 * No official station pictures are available to bundle, so these are outline icons; anything
 * unknown (a station a later update adds) gets the fallback.
 */
private data class BenchLook(val icon: ImageVector, val color: Color)

private val LOOKS = mapOf(
    "workbench" to BenchLook(Icons.Filled.Handyman, Color(0xFFB0A38A)),
    "equipment_bench" to BenchLook(Icons.Filled.Shield, Color(0xFF6E9BD1)),
    "explosives_bench" to BenchLook(Icons.Filled.LocalFireDepartment, Color(0xFFE07A4F)),
    "med_station" to BenchLook(Icons.Filled.MedicalServices, Color(0xFF5FC9A8)),
    "refiner" to BenchLook(Icons.Filled.Opacity, Color(0xFFE8B33A)),
    "utility_bench" to BenchLook(Icons.Filled.Build, Color(0xFF9FB86A)),
    "weapon_bench" to BenchLook(Icons.Filled.GpsFixed, Color(0xFFD9705B)),
    "research_station" to BenchLook(Icons.Filled.Science, Color(0xFFB98BD6)),
    "scrappy" to BenchLook(Icons.Filled.Pets, Color(0xFFE8C07A)),
)
private val FALLBACK = BenchLook(Icons.Filled.Construction, Color(0xFF8C8F96))

fun hasBenchIcon(id: String) = id in LOOKS

/** The station's icon on a tinted rounded tile. */
@Composable
fun BenchIcon(id: String, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    val look = LOOKS[id] ?: FALLBACK
    Box(
        modifier.size(size).background(look.color.copy(alpha = 0.18f), RoundedCornerShape(size * 0.28f)),
        contentAlignment = Alignment.Center,
    ) { Icon(look.icon, null, tint = look.color, modifier = Modifier.size(size * 0.6f)) }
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
