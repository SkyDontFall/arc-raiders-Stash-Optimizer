package app.stashopt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stashopt.core.AppState
import app.stashopt.core.GameData
import app.stashopt.core.StashCategory
import app.stashopt.core.UserSync
import app.stashopt.core.Wishlist

/**
 * Stash value and overflow, like ARC Tracker's stash header. Value = game value of every item counted
 * (overflow left out). "N stacks in overflow" opens the read-only Overflow sheet (2.4).
 */
@Composable
fun StashSummary(d: GameData, s: AppState, modifier: Modifier = Modifier) {
    val value = remember(s.inv, d) { s.inv.entries.sumOf { (id, q) -> (d.byId[id]?.v ?: 0L) * q } }
    val stacks = maxOf(s.arcOverflow, s.overflow.size)
    var open by remember { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("Value ${fmt(value)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (stacks > 0) {
            Text(" · ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.clip(RoundedCornerShape(6.dp)).clickable { open = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$stacks stack${if (stacks == 1) "" else "s"} in overflow", style = MaterialTheme.typography.labelMedium, color = Warn)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Show overflow", Modifier.size(16.dp), tint = Warn)
            }
        }
    }
    if (open) OverflowSheet(d, s) { open = false }
}

/**
 * What sits in the game's stash overflow (2.4). Read-only: the player can't use these until the game
 * moves them into the stash, so there are no actions here, only what each item would go to.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverflowSheet(d: GameData, s: AppState, onDismiss: () -> Unit) {
    val items = remember(s.overflow, d) { s.overflow.entries.sortedWith(compareBy({ StashCategory.of(d.byId[it.key]).ordinal }, { d.byId[it.key]?.n ?: it.key })) }
    val progress = remember(s, d) { Wishlist.allocate(s, d) }
    val unmatched = (s.arcOverflow - s.overflow.size).coerceAtLeast(0)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        LazyColumn(Modifier.padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                    Text("Overflow", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.Lock, "Read-only", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Items the game is holding until they fit in your stash. Your plans count them as waiting, never as ready.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
            item {
                InsetGroup(Modifier.padding(top = 12.dp), footer = buildString {
                    append("Read from the game at your last sync. You can't change these here.")
                    if (unmatched > 0) append(" $unmatched more stack${if (unmatched == 1) "" else "s"} couldn't be matched to an item.")
                }) {
                    if (items.isEmpty()) row { InsetRow("No items to show", subtitle = "The app couldn't match what ARC Tracker listed.") }
                    for ((id, q) in items) row(IconInset + 8.dp) {
                        val goesTo = progress.filter { (it.waiting[id] ?: 0) > 0 }.map { it.wish.name }
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ItemIcon(d.byId[id], id, 32.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                                Text(d.byId[id]?.n ?: id, style = MaterialTheme.typography.bodyLarge)
                                Text(if (goesTo.isEmpty()) "Not needed by your Wishlist" else "Waiting for " + goesTo.take(2).joinToString(", ") + if (goesTo.size > 2) " and ${goesTo.size - 2} more" else "",
                                    style = MaterialTheme.typography.bodySmall, color = if (goesTo.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary, maxLines = 2)
                            }
                            Text("\u00d7" + fmt(q), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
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
