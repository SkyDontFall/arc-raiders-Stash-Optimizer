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


@Composable
fun StorageScreen(vm: MainViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val d = data ?: return
    var editing by remember { mutableStateOf<Furniture?>(null) }
    var pickCatalog by remember { mutableStateOf(false) }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Main stash", style = MaterialTheme.typography.titleLarge)
        Text("Each stash upgrade adds 24 slots, from 64 up to 280. An ARC Tracker sync sets this when it knows.", style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            var open by remember { mutableStateOf(false) }
            Box {
                OutlinedButton({ open = true }) { Text(((s.slots - 64) / 24).let { l -> if ((s.slots - 64) % 24 == 0 && l in 0..9) "Level ${l + 1}" else "Custom" }) }
                DropdownMenu(open, { open = false }) {
                    for (i in 0..9) DropdownMenuItem({ Text("Level ${i + 1}: ${64 + 24 * i} slots") }, { vm.setSlots(64 + 24 * i); open = false })
                }
            }
            NumberField(s.slots, { vm.setSlots(it) }, "Slots", Modifier.width(120.dp), max = Limits.MAX_SLOTS)
        }

        SectionTitle("Workshop levels")
        Text("Station levels are now on Goals → Workshop, with what each upgrade needs and what it crafts.", style = MaterialTheme.typography.bodySmall)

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

        SectionTitle("Outpost furniture")
        Text("Each furniture slot holds one stack. Things in furniture can't be used for crafting.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ pickCatalog = true }) { Text("Add furniture") }
            OutlinedButton({ editing = Furniture("c" + System.currentTimeMillis(), "", 4, setOf(Accepts.TRINKETS)) }) { Text("Add your own") }
        }
        if (s.furn.isEmpty()) Text("No furniture added yet.", Modifier.padding(vertical = 8.dp))
        for (f in s.furn) ListItem(
            headlineContent = { Text(f.name) },
            supportingContent = { Text("${f.slots} slots · takes ${acceptsLabel(f.accepts)}") },
            trailingContent = {
                Row {
                    IconButton({ editing = f }) { Icon(Icons.Filled.Edit, "Edit ${f.name}") }
                    IconButton({ vm.removeFurniture(f.uid) }) { Icon(Icons.Filled.Delete, "Remove ${f.name}") }
                }
            },
        )

        SectionTitle("Stored in your outpost")
        if (s.out.isEmpty()) Text("Nothing stored yet. When you tap \"I moved these\" on the plan, the items show up here.", style = MaterialTheme.typography.bodySmall)
        for ((id, q) in s.out) ListItem(
            headlineContent = { Text(d.byId[id]?.n ?: id, fontWeight = FontWeight.SemiBold) },
            supportingContent = { Text("${fmt(q)} stored") },
            trailingContent = { TextButton({ vm.unstore(id) }) { Text("Back to stash") } },
        )
        Spacer(Modifier.height(24.dp))
    }

    if (pickCatalog) AlertDialog(
        onDismissRequest = { pickCatalog = false },
        title = { Text("Add furniture") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (f in FurnitureCatalog.pieces) ListItem(
                    headlineContent = { Text(f.name) },
                    supportingContent = { Text("${f.slots} slots · ${acceptsLabel(f.accepts)}") },
                    modifier = Modifier.padding(0.dp).let { m -> m },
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
