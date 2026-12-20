package app.stashopt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stashopt.core.AppState
import app.stashopt.core.GameData

/** Stash value and overflow, like ARC Tracker's stash header. Value = game value of every item counted. */
@Composable
fun StashSummary(d: GameData, s: AppState, modifier: Modifier = Modifier) {
    val value = remember(s.inv, d) { s.inv.entries.sumOf { (id, q) -> (d.byId[id]?.v ?: 0L) * q } }
    val parts = listOfNotNull(
        "Value ${fmt(value)}",
        s.arcOverflow.takeIf { it > 0 }?.let { "$it stack${if (it == 1) "" else "s"} in overflow" },
    )
    Text(parts.joinToString(" · "), style = MaterialTheme.typography.labelMedium,
        color = if (s.arcOverflow > 0) Warn else MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

private val SECTION_NAMES = mapOf("equipment" to "Equipment", "weapons" to "Weapons", "backpack" to "Backpack", "quick_use" to "Quick use",
    "quickuse" to "Quick use", "quickUse" to "Quick use", "safe_pocket" to "Safe pocket", "safePocket" to "Safe pocket", "augment" to "Augment", "shield" to "Shield")

/** The loadout ARC Tracker read at the last sync: a folded card with one row of icons per section. */
@Composable
fun LoadoutCard(d: GameData, s: AppState, modifier: Modifier = Modifier) {
    if (s.loadout.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val count = s.loadout.values.sumOf { it.size }
    AppCard(modifier) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Loadout", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("$count item${if (count == 1) "" else "s"} you're taking in, not in your stash", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (open) "Hide loadout" else "Show loadout")
        }
        if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
            for ((sec, items) in s.loadout) {
                Text(SECTION_NAMES[sec] ?: sec.replace('_', ' ').replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
                TileRow(d, items, width = 48.dp, showNames = false)
            }
        }
    }
}
