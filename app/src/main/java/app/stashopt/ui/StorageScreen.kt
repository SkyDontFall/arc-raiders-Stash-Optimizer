@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.stashopt.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.core.*


/** Storage furniture the plan fills, crafting choices and what is stored, on the Outpost tab. */
@Composable
fun StorageSection(vm: MainViewModel, d: GameData, s: AppState) {
    var editing by remember { mutableStateOf<Furniture?>(null) }
    var pickCatalog by remember { mutableStateOf(false) }

    Column {
        SectionTitle("Crafting choices")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Also suggest crafting weapons, shields and attachments", Modifier.weight(1f))
            Switch(s.gear, { vm.setGear(it) })
        }
        if (s.never.isEmpty()) Text("You can hide any craft from the plan with \"Never suggest this\".", style = MaterialTheme.typography.bodySmall)
        else {
            Text("Never suggested (tap to allow again):", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (id in s.never) InputChip(true, { vm.unnever(id) }, { Text((d.byId[id]?.n ?: id) + " ✕") })
            }
        }

        SectionTitle("Storage the plan fills")
        Text("Each furniture slot holds one stack. Things in furniture can't be used for crafting. Storage pieces you mark as owned above are added here.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ pickCatalog = true }) { Text("Add furniture") }
            OutlinedButton({ editing = Furniture("c" + System.currentTimeMillis(), "", 4, setOf(Accepts.TRINKETS)) }) { Text("Add your own") }
        }
        if (s.furn.isEmpty()) Text("No furniture added yet.", Modifier.padding(vertical = 8.dp))
        if (s.furn.isNotEmpty()) InsetGroup(Modifier.padding(top = 8.dp)) {
            for (f in s.furn) row {
                InsetRow(f.name, subtitle = "${f.slots} slots · takes ${acceptsLabel(f.accepts)}", trailing = {
                    Row {
                        IconButton({ editing = f }) { Icon(Icons.Filled.Edit, "Edit ${f.name}") }
                        IconButton({ vm.removeFurniture(f.uid) }) { Icon(Icons.Filled.Delete, "Remove ${f.name}") }
                    }
                })
            }
        }

        SectionTitle(if (s.outpostFrom.isNotEmpty()) "On display in your Outpost" else "Stored in your outpost")
        if (s.outpostFrom.isNotEmpty()) Text("From ARC Tracker: what stands on your shelves, cabinets and racks. It isn't in your stash, so the plan doesn't use it.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (s.out.isEmpty()) Text("Nothing stored yet. When you tap \"I moved these\" on the plan, the items show up here.", style = MaterialTheme.typography.bodySmall)
        if (s.out.isNotEmpty()) InsetGroup(Modifier.padding(top = 8.dp)) {
            for ((id, q) in s.out) row {
                InsetRow(d.byId[id]?.n ?: id, subtitle = "${fmt(q)} stored", trailing = { TextButton({ vm.unstore(id) }) { Text("Back to stash") } })
            }
        }
    }

    if (pickCatalog) AlertDialog(
        onDismissRequest = { pickCatalog = false },
        title = { Text("Add furniture") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (f in FurnitureCatalog.pieces) ListItem(
                    headlineContent = { Text(f.name) },
                    supportingContent = { Text("${f.slots} slots · ${acceptsLabel(f.accepts)}") },
                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    trailingContent = { TextButton({ vm.saveFurniture(f.copy(uid = f.uid + "_" + System.currentTimeMillis())); pickCatalog = false }) { Text("Add") } },
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton({ pickCatalog = false }) { Text("Close") } },
    )
    editing?.let { f -> FurnitureDialog(f, onSave = { vm.saveFurniture(it); editing = null }, onDismiss = { editing = null }) }
}

fun acceptsLabel(a: Set<Accepts>) = a.joinToString(", ") {
    when (it) { Accepts.TRINKETS -> "trinkets"; Accepts.WEAPONS -> "weapons"; Accepts.RECYCLABLES -> "recyclables"; Accepts.FOOD -> "Scrappy food" }
}

@Composable
private fun FurnitureDialog(f: Furniture, onSave: (Furniture) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(f.name) }
    var slots by remember { mutableIntStateOf(f.slots) }
    var acc by remember { mutableStateOf(f.accepts) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (f.name.isEmpty()) "Your own furniture" else "Edit furniture") },
        text = {
            Column {
                OutlinedTextField(name, { name = it.take(Limits.MAX_NAME) }, label = { Text("Name") }, singleLine = true)
                NumberField(slots, { slots = it }, "Slots", max = Limits.MAX_FURNITURE_SLOTS)
                for (a in Accepts.entries) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(a in acc, { on -> acc = if (on) acc + a else acc - a })
                    Text(acceptsLabel(setOf(a)))
                }
            }
        },
        confirmButton = {
            TextButton({ onSave(f.copy(name = name.ifBlank { "Furniture" }, slots = slots.coerceIn(1, Limits.MAX_FURNITURE_SLOTS), accepts = acc)) }, enabled = acc.isNotEmpty() && slots > 0) { Text("Save") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
