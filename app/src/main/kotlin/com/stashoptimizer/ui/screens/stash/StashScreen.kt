package com.stashoptimizer.ui.screens.stash

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.ui.common.Muted
import com.stashoptimizer.ui.common.NumberDialog
import com.stashoptimizer.ui.common.fmt
import com.stashoptimizer.ui.components.ButtonKind
import com.stashoptimizer.ui.components.HudPanel
import com.stashoptimizer.ui.components.ItemRow
import com.stashoptimizer.ui.components.QuantityStepper
import com.stashoptimizer.ui.components.StashButton
import com.stashoptimizer.ui.components.StashIconButton
import com.stashoptimizer.ui.components.StashTopBar
import com.stashoptimizer.ui.components.enterStagger
import com.stashoptimizer.ui.theme.Stash

private sealed interface Editing {
    data class Qty(val item: Item, val qty: Int) : Editing
    data class Keep(val item: Item, val qty: Int) : Editing
}

@Composable
fun StashScreen(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    viewModel: StashViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val addQuery by viewModel.addQuery.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var sortMenu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Editing?>(null) }

    Column(Modifier.fillMaxSize()) {
        StashTopBar(
            title = "My stash",
            eyebrow = ui?.let { "${fmt(it.totalItems)} items · ${fmt(it.snapshot.plan.before)} slots" },
            scrolled = list.canScrollBackward,
            actions = {
                StashIconButton(Icons.Outlined.Sort, "Sort", { sortMenu = true })
                DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                    StashSort.entries.forEach { o ->
                        DropdownMenuItem(text = { Text((if (o == sort) "✓ " else "") + o.label) }, onClick = { viewModel.sort.value = o; sortMenu = false })
                    }
                }
                StashIconButton(Icons.Outlined.DeleteSweep, "Empty my stash list", { confirmClear = true })
                StashIconButton(Icons.Outlined.Settings, "Settings", onOpenSettings)
            },
        )
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Muted("Change any number with + and −, or tap it to type. \"Keep at least\" stops the plan from crafting, moving or selling below that amount.")
            }
            item {
                OutlinedTextField(
                    value = addQuery,
                    onValueChange = { viewModel.addQuery.value = it },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { androidx.compose.material3.Icon(Icons.Outlined.Search, null) },
                    placeholder = { Text("Add an item: type its name") },
                    singleLine = true,
                )
            }
            val sugg = ui?.suggestions.orEmpty()
            if (addQuery.isNotBlank()) {
                if (sugg.isEmpty()) item { Muted("No item by that name.") }
                itemsIndexed(sugg, key = { _, p -> "add-${p.first.id}" }) { _, (item, have) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { viewModel.add(item) }.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(item.type + if (have > 0) " · have ${fmt(have)}" else "", style = MaterialTheme.typography.bodySmall, color = Stash.colors.textMuted)
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { viewModel.filter.value = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Filter my items") },
                    singleLine = true,
                )
            }
            val rows = ui?.rows.orEmpty()
            if (rows.isEmpty()) item {
                Muted(if ((ui?.totalItems ?: 0) > 0) "Nothing matches." else "No items yet. Add them above, or load your stash.")
            }
            itemsIndexed(rows, key = { _, r -> r.item.id }) { i, r ->
                val subtitle = buildString {
                    append("${r.slots} slot${if (r.slots == 1) "" else "s"} · stacks to ${r.item.stackSize}")
                    if (r.reserved > 0) append(" · keeping ${fmt(r.reserved)}")
                    if (r.item.placeholder) append(" · not in game data yet")
                }
                Column(Modifier.enterStagger(i, key = r.item.id)) {
                    ItemRow(
                        item = r.item,
                        slots = r.slots,
                        keepAtLeast = r.keep.takeIf { it > 0 },
                        subtitle = subtitle,
                        onClick = { editing = Editing.Keep(r.item, r.keep) },
                        trailing = {
                            QuantityStepper(
                                value = r.qty,
                                onChange = { v -> viewModel.step(r.item, v - r.qty) },
                                onValueClick = { editing = Editing.Qty(r.item, r.qty) },
                                label = "How many ${r.item.name}",
                            )
                        },
                    )
                    TextButton(onClick = { editing = Editing.Keep(r.item, r.keep) }) {
                        Text(if (r.keep > 0) "Keep at least ${fmt(r.keep)}" else "Set keep at least")
                    }
                }
            }
        }
    }

    when (val e = editing) {
        is Editing.Qty -> NumberDialog("How many ${e.item.name}?", e.qty, onDismiss = { editing = null }) {
            viewModel.setQty(e.item, it); editing = null
        }
        is Editing.Keep -> NumberDialog("Keep at least how many ${e.item.name}?", e.qty, label = "Keep at least", onDismiss = { editing = null }) {
            viewModel.setKeep(e.item, it); editing = null
        }
        null -> Unit
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Empty your stash list?") },
            text = { Text("This removes every item from the list. Undo brings it back.") },
            confirmButton = { TextButton(onClick = { viewModel.clearAll(); confirmClear = false }) { Text("Empty it") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}
