package com.stashoptimizer.ui.screens.storage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.stashoptimizer.core.model.Accepts
import com.stashoptimizer.core.model.FurnitureType
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.core.model.OwnedFurniture
import com.stashoptimizer.core.model.Slots
import com.stashoptimizer.core.model.StashSize
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.model.UserState
import com.stashoptimizer.data.plan.PlanEngine
import com.stashoptimizer.data.plan.PlanSnapshot
import com.stashoptimizer.data.state.StateRepository
import com.stashoptimizer.ui.common.Muted
import com.stashoptimizer.ui.common.NumberDialog
import com.stashoptimizer.ui.common.SwitchRow
import com.stashoptimizer.ui.common.UiMessages
import com.stashoptimizer.ui.common.fmt
import com.stashoptimizer.ui.components.ButtonKind
import com.stashoptimizer.ui.components.HudPanel
import com.stashoptimizer.ui.components.ItemRow
import com.stashoptimizer.ui.components.SectionHeader
import com.stashoptimizer.ui.components.StashButton
import com.stashoptimizer.ui.components.StashIconButton
import com.stashoptimizer.ui.components.StashTopBar
import com.stashoptimizer.ui.components.Tag
import com.stashoptimizer.ui.theme.Stash
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StorageViewModel @Inject constructor(
    engine: PlanEngine,
    private val state: StateRepository,
    private val messages: UiMessages,
) : ViewModel() {
    val snapshot: StateFlow<PlanSnapshot?> = engine.snapshot

    private fun change(label: String, message: String? = null, transform: (UserState) -> UserState) = viewModelScope.launch {
        if (state.update(label, transform = transform) && message != null) messages.show(message, undoable = true)
    }

    fun setCapacity(n: Int) = change("Stash size ${fmt(n)}") { it.copy(capacity = n.coerceIn(1, StashSize.MAX_TYPED)) }
    fun setBench(id: String, level: Int?) = change("Workshop level") {
        it.copy(benchLevels = if (level == null) it.benchLevels - id else it.benchLevels + (id to level))
    }
    fun setGear(on: Boolean) = change("Suggest weapons and gear") { it.copy(includeGear = on) }
    fun unNever(id: String) = change("Suggest again") { StateOps.never(it, id, false) }
    fun addFurniture(t: FurnitureType) = change("Added ${t.name}", "${t.name} added") {
        it.copy(furniture = it.furniture + OwnedFurniture(System.currentTimeMillis(), t.key))
    }
    fun removeFurniture(f: OwnedFurniture, name: String) = change("Removed $name", "$name removed") { s ->
        s.copy(furniture = s.furniture.filter { it.id != f.id })
    }
    fun addType(name: String, slots: Int, accepts: Set<Accepts>) = change("New furniture type $name", "$name added to the furniture list") { s ->
        val key = "custom_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') + "_" + System.currentTimeMillis() % 100000
        s.copy(furnitureTypes = s.furnitureTypes + FurnitureType(key, name.trim(), slots, accepts))
    }
    fun unstore(item: Item) = change("Back to stash: ${item.name}", "${item.name} is back in your stash") { StateOps.unstore(it, item.id) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorageScreen(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    viewModel: StorageViewModel = hiltViewModel(),
) {
    val snap by viewModel.snapshot.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var typeSize by remember { mutableStateOf(false) }
    var sizeMenu by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var newType by remember { mutableStateOf(false) }
    var benchMenu by remember { mutableStateOf<String?>(null) }
    val s = snap

    Column(Modifier.fillMaxSize()) {
        StashTopBar(
            title = "Storage",
            eyebrow = s?.let { "${fmt(it.state.capacity)} stash slots · ${it.state.furniture.size} furniture" },
            scrolled = list.canScrollBackward,
            actions = { StashIconButton(Icons.Outlined.Settings, "Settings", onOpenSettings) },
        )
        if (s == null) return@Column
        val st = s.state
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SectionHeader("Main stash", eyebrow = "Capacity") }
            item {
                HudPanel {
                    Text("Stash size", style = MaterialTheme.typography.titleMedium)
                    Muted("Each stash upgrade adds 24 slots, from 64 up to 280. Syncing with ARC Tracker sets this for you.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column {
                            val lvl = StashSize.levelOf(st.capacity)
                            StashButton(
                                if (lvl != null) "Level $lvl: ${st.capacity} slots" else "${st.capacity} slots",
                                onClick = { sizeMenu = true }, kind = ButtonKind.Tonal,
                            )
                            DropdownMenu(sizeMenu, onDismissRequest = { sizeMenu = false }) {
                                StashSize.levels.forEachIndexed { i, n ->
                                    DropdownMenuItem(text = { Text("Level ${i + 1}: $n slots") }, onClick = { viewModel.setCapacity(n); sizeMenu = false })
                                }
                            }
                        }
                        StashButton("Type a number", onClick = { typeSize = true }, kind = ButtonKind.Outline)
                    }
                }
            }

            item { SectionHeader("Workshop levels", eyebrow = "Crafting") }
            item {
                HudPanel {
                    Muted("Set these so the plan only suggests things you can craft. \"Don't know\" allows everything.")
                    s.catalog.craftBenches.forEach { (id, max) ->
                        val level = st.benchLevels[id]
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s.catalog.benchName(id), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Column {
                                TextButton(onClick = { benchMenu = id }) {
                                    Text(when (level) { null -> "Don't know"; 0 -> "Not built"; else -> "Level $level" })
                                }
                                DropdownMenu(benchMenu == id, onDismissRequest = { benchMenu = null }) {
                                    DropdownMenuItem(text = { Text("Don't know") }, onClick = { viewModel.setBench(id, null); benchMenu = null })
                                    (0..max).forEach { l ->
                                        DropdownMenuItem(text = { Text(if (l == 0) "Not built" else "Level $l") }, onClick = { viewModel.setBench(id, l); benchMenu = null })
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader("Crafting choices", eyebrow = "Plan") }
            item {
                HudPanel {
                    SwitchRow("Also suggest crafting weapons, shields and attachments", st.includeGear, viewModel::setGear)
                    if (st.never.isEmpty()) {
                        Muted("You can hide any craft from the plan with \"Never suggest this\".")
                    } else {
                        Text("Never suggested", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            st.never.sortedBy { s.name(it) }.forEach { id ->
                                StashButton("${s.name(id)} ✕", onClick = { viewModel.unNever(id) }, kind = ButtonKind.Ghost)
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader("Outpost furniture", eyebrow = "Outpost", count = st.furniture.size) {
                    Column {
                        StashButton("Add", onClick = { addMenu = true }, kind = ButtonKind.Tonal)
                        DropdownMenu(addMenu, onDismissRequest = { addMenu = false }) {
                            st.furnitureTypes.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text("${t.name} (${t.slots} slots, ${t.acceptsLabel()})") },
                                    onClick = { viewModel.addFurniture(t); addMenu = false },
                                )
                            }
                            DropdownMenuItem(text = { Text("New kind of furniture…") }, onClick = { newType = true; addMenu = false })
                        }
                    }
                }
            }
            item { Muted("Each furniture slot holds one full stack. Shelves take trinkets, racks take weapons, and the Diner Cupboard also takes recyclables and Scrappy's food. Things in furniture can't be used for crafting.") }
            if (st.furniture.isEmpty()) item { Muted("No furniture added yet.") }
            val types = st.furnitureTypes.associateBy { it.key }
            items(st.furniture, key = { "f-${it.id}" }) { f ->
                val t = types[f.typeKey]
                val load = s.plan.furniture.firstOrNull { it.furniture.id == f.id }
                HudPanel(accent = if (t?.accepts?.contains(Accepts.WEAPONS) == true) Stash.colors.gear else Stash.colors.trinkets) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t?.name ?: f.typeKey, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Muted(if (t != null) "${t.slots} slots · ${t.acceptsLabel()}" + (load?.let { " · ${it.slotsFilled} used after the plan" } ?: "") else "Unknown furniture")
                        }
                        StashIconButton(Icons.Outlined.Close, "Remove ${t?.name ?: "furniture"}", { viewModel.removeFurniture(f, t?.name ?: "Furniture") })
                    }
                }
            }

            item { SectionHeader("Stored in your outpost", eyebrow = "Stored", count = st.stored.size) }
            if (st.stored.isEmpty()) item { Muted("Nothing stored yet. When you tap \"I moved these\" on the plan, the items show up here.") }
            items(st.stored.entries.toList(), key = { "s-${it.key}" }) { (id, q) ->
                val item = s.itemsById[id] ?: Item.placeholder(id, id, null)
                ItemRow(
                    item = item, slots = Slots.of(item, q), subtitle = "${fmt(q)} stored",
                    trailing = { StashButton("Back to stash", onClick = { viewModel.unstore(item) }, kind = ButtonKind.Ghost) },
                )
            }
        }
    }

    if (typeSize && s != null) {
        NumberDialog("Stash size", s.state.capacity, label = "Slots", max = StashSize.MAX_TYPED, onDismiss = { typeSize = false }) {
            if (it > 0) viewModel.setCapacity(it); typeSize = false
        }
    }
    if (newType) NewFurnitureDialog(onDismiss = { newType = false }) { n, sl, a -> viewModel.addType(n, sl, a); newType = false }
}

@Composable
private fun NewFurnitureDialog(onDismiss: () -> Unit, onSave: (String, Int, Set<Accepts>) -> Unit) {
    var name by remember { mutableStateOf("") }
    var slots by remember { mutableStateOf("") }
    var accepts by remember { mutableStateOf(setOf(Accepts.TRINKETS)) }
    val n = slots.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New kind of furniture") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(
                    slots, { t -> slots = t.filter(Char::isDigit).take(3) }, label = { Text("Slots") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Text("It takes", style = MaterialTheme.typography.titleSmall)
                Accepts.entries.forEach { a ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(a in accepts, { on -> accepts = if (on) accepts + a else accepts - a })
                        Text(a.label.replaceFirstChar { it.uppercase() })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, n ?: 0, accepts) },
                enabled = name.isNotBlank() && n != null && n in 1..200 && accepts.isNotEmpty(),
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
