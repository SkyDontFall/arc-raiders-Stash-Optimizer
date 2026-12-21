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
import app.stashopt.core.UserSync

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

/** Section names saved before 2.2 used raw keys (quick_use); 2.2 saves game names. */
private fun sectionName(sec: String) = UserSync.loadoutSection(sec) ?: sec.replace('_', ' ').replaceFirstChar { it.uppercase() }

/** A weapon's tier from its name ("Renegade IV" -> "IV"), or null. */
private fun tierOf(name: String?): String? = name?.substringAfterLast(' ')?.takeIf { it in setOf("I", "II", "III", "IV") }

/** The loadout ARC Tracker read at the last sync, laid out as the game's loadout screen: weapons with their attachments, then equipment, backpack, quick use, safe pocket. */
@Composable
fun LoadoutCard(d: GameData, s: AppState, modifier: Modifier = Modifier) {
    if (s.loadout.isEmpty()) return
    val (open, toggle) = rememberSectionOpen("stash.loadout", default = false)
    val count = s.loadout.values.sumOf { it.size }
    AppCard(modifier) {
        Row(Modifier.fillMaxWidth().clickable(onClick = toggle).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Loadout", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("$count item${if (count == 1) "" else "s"} you're taking in, not in your stash", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (open) "Hide loadout" else "Show loadout")
        }
        if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
            for ((sec, items) in s.loadout) {
                val name = sectionName(sec)
                Text(name.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                if (name == "Weapons") Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((id, q) in items) WeaponRow(d, id, q, s.loadoutMods[id].orEmpty())
                } else TileRow(d, items, width = 48.dp, showNames = false)
            }
        }
    }
}

/** One gun as the game shows it: its tile with the tier badge, name, and its attachments as small tiles beside it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeaponRow(d: GameData, id: String, qty: Int, mods: Map<String, Int>) {
    val item = d.byId[id]
    Row(verticalAlignment = Alignment.Top) {
        ItemTile(d, id, qty.takeIf { it > 1 }, width = 64.dp, showName = false, note = tierOf(item?.n))
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(item?.n ?: id, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (mods.isEmpty()) Text("No attachments", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((m, n) in mods) ItemTile(d, m, n.takeIf { it > 1 }, width = 36.dp, showName = false)
                }
            }
        }
    }
}
