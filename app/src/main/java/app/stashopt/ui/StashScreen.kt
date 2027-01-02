@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.stashopt.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.core.*

/** Stash: list and map of the same stash, with sync, paste, add and sort in the toolbar row. */
@Composable
fun StashScreen(vm: MainViewModel, go: (String) -> Unit, openHelp: (String) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val c by vm.computed.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val d = data ?: return
    var mapView by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                SegmentedButton(!mapView, { mapView = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("List") }
                SegmentedButton(mapView, { mapView = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Map") }
            }
            if (!mapView) IconButton({ sorting = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
            Box {
                var menu by remember { mutableStateOf(false) }
                IconButton({ menu = true }) { Icon(Icons.Filled.Add, "Add") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Add an item") }, { menu = false; adding = true }, leadingIcon = { Icon(Icons.Filled.Search, null) })
                    DropdownMenuItem({ Text("Paste a list") }, { menu = false; go("load") }, leadingIcon = { Icon(Icons.Filled.ContentPaste, null) })
                }
            }
        }
        PullToRefreshBox(isRefreshing = busy != null, onRefresh = { vm.refreshAll() }, modifier = Modifier.weight(1f)) {
            when {
                s.inv.isEmpty() -> Column(Modifier.padding(16.dp)) {
                    TipBanner("stash", Modifier.padding(bottom = 12.dp)) { openHelp("stash") }
                    EmptyCard("No items yet", "Pull down to sync from ARC Tracker, or add items yourself.") {
                        Button({ go("load") }, Modifier.fillMaxWidth()) { Text("Load my stash") }
                    }
                }
                mapView -> { val comp = c; if (comp == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else StashMapPage(vm, d, s, comp, openHelp = { openHelp("map") }) }
                else -> StashList(vm, d, s, c, openHelp = { openHelp("stash") })
            }
        }
    }
    if (sorting) SortSheet { sorting = false }
    if (adding) AddItemSheet(vm, d) { adding = false }
}

@Composable
private fun StashList(vm: MainViewModel, d: GameData, s: AppState, c: Computed?, openHelp: () -> Unit) {
    val prefs = UiPrefs.get(LocalContext.current)
    val sort by prefs.sort.collectAsState()
    val opt = remember(d) { Optimizer(d) }
    var filter by rememberSaveable { mutableStateOf("") }
    var only by remember { mutableStateOf(emptySet<StashCategory>()) }
    val sx = rememberSections()
    var edit by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val res = c?.plan?.reserve ?: emptyMap()
    val planned = remember(c) { c?.plan?.let(StashView::planned) ?: emptySet() }
    val sections = remember(s.inv, filter, sort, only, planned, d) { StashView.arrange(d, s.inv, sort, opt::slots, filter, only, planned) }
    val present = remember(s.inv, d) { StashView.bySlots(d, s.inv, opt::slots).map { it.first } }
    val total = remember(s.inv, d) { opt.used(s.inv) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                TipBanner("stash", Modifier.padding(vertical = 8.dp), openHelp)
                OutlinedTextField(filter, { filter = it.take(80) }, placeholder = { Text("Search my items") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth())
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(only.isEmpty(), { only = emptySet() }, { Text("All") })
                for (cat in present) FilterChip(cat in only, { only = if (cat in only) only - cat else only + cat }, { Text(cat.label) },
                    leadingIcon = { Box(Modifier.size(8.dp).clip(CircleShape).background(CategoryColors.getValue(cat))) })
            }
            SyncedLine(vm, d, s, Modifier.padding(horizontal = 20.dp, vertical = 2.dp))
            Text("${sort.label} · ${fmt(total)} slots", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp))
            StashSummary(d, s, Modifier.padding(horizontal = 20.dp, vertical = 2.dp))
            LoadoutCard(d, s, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (sections.isEmpty()) item { Text("Nothing matches.", Modifier.padding(20.dp)) }
        for (sec in sections) {
            val cat = sec.category
            val isFolded = cat != null && !sx.open("stash.cat." + cat.name)
            if (cat != null) stickyHeader(key = "h_" + cat.name) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).clickable { sx.toggle("stash.cat." + cat.name) }.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(CategoryColors.getValue(cat)))
                    Text(cat.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp).weight(1f))
                    val share = if (sort == StashSort.BIGGEST && total > 0) " · ${sec.slots * 100 / total}%" else ""
                    Text("${sec.ids.size} items · ${fmt(sec.slots)} slots$share", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(if (isFolded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess, if (isFolded) "Show" else "Hide", Modifier.padding(start = 4.dp).size(20.dp))
                }
            }
            if (!isFolded) items(sec.ids, key = { it }) { id ->
                StashRow(d, id, s.inv[id] ?: 0, opt.slots(id, s.inv[id] ?: 0), res[id], s.keep[id], showCategory = cat == null) { edit = id }
            }
        }
        item {
            TextButton({ confirmClear = true }, Modifier.padding(16.dp)) { Text("Empty my stash list", color = MaterialTheme.colorScheme.error) }
        }
    }
    edit?.let { ItemEditSheet(vm, d, s, it, opt) { edit = null } }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Empty your stash list?") },
        text = { Text("You can undo this right after.") },
        confirmButton = { TextButton({ vm.clearStash(); confirmClear = false }) { Text("Empty it") } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
    )
}

/** One item: icon, name, slots and what the plan keeps, quantity on the right. Tap to edit. */
@Composable
private fun StashRow(d: GameData, id: String, q: Int, slots: Int, reserve: Int?, keep: Int?, showCategory: Boolean, onTap: () -> Unit) {
    val it = d.byId[id]
    Row(Modifier.fillMaxWidth().clickable(onClick = onTap).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ItemIcon(it, id, 44.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            val (name, perks) = Rarity.splitPerks(it?.n ?: id)
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            perks?.let { p -> Text(p, style = MaterialTheme.typography.bodySmall, color = rarityColor("Legendary"), maxLines = 2) }
            Text(listOfNotNull(
                if (showCategory) StashCategory.of(it).label else null,
                "$slots slot${if (slots == 1) "" else "s"}",
                reserve?.let { r -> "keeping ${fmt(r)}" } ?: keep?.let { k -> "Kept: ${fmt(k)}" },
            ).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("×" + fmt(q), style = MaterialTheme.typography.titleMedium)
    }
}

/** Change how many you have and how many to keep, see the item's details, or remove it. */
@Composable
private fun ItemEditSheet(vm: MainViewModel, d: GameData, s: AppState, id: String, opt: Optimizer, onDismiss: () -> Unit) {
    val it = d.byId[id]
    val q = s.inv[id] ?: 0
    var details by remember { mutableStateOf(false) }
    if (details) { ItemSheet(d, id) { details = false; onDismiss() }; return }
    var wishing by remember { mutableStateOf(false) }
    if (wishing) { WishCountSheet(vm, d, s, id) { wishing = false }; return }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ItemIcon(it, id, 64.dp)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(it?.n ?: id, style = MaterialTheme.typography.titleLarge)
                    Text("${StashCategory.of(it).label} · ${opt.slots(id, q)} slots · stacks to ${it?.s ?: 1}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconButton({ vm.delta(id, -1) }, Modifier.size(48.dp)) { Icon(Icons.Filled.Remove, "One less") }
                NumberField(q, { n -> vm.setQty(id, n) }, "How many", Modifier.weight(1f))
                FilledTonalIconButton({ vm.delta(id, 1) }, Modifier.size(48.dp)) { Icon(Icons.Filled.Add, "One more") }
            }
            NumberField(s.keep[id] ?: 0, { n -> vm.setKeep(id, n) }, "Keep at least", Modifier.fillMaxWidth().padding(top = 8.dp), blankZero = true)
            val kept = s.keep[id] ?: 0
            Text(if (kept > 0) "Always keeping ${fmt(kept)}. The plan never crafts, moves or sells below it." else "The plan never crafts, moves or sells below this amount.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            val keptFor = remember(s.goals, s.itemWishes, s.wishOrder) { Wishlist.keptFor(s, d, id) }
            if (keptFor.isNotEmpty()) Text("Kept for " + keptFor.take(3).joinToString(", ") + if (keptFor.size > 3) " and ${keptFor.size - 3} more" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
            (s.overflow[id] ?: 0).takeIf { it > 0 }?.let { o ->
                Text("+${fmt(o)} in overflow, usable once the game moves it into your stash", style = MaterialTheme.typography.bodySmall, color = Warn, modifier = Modifier.padding(top = 6.dp))
            }
            LearnedRow(vm, s, it, Modifier.padding(top = 12.dp))
            val wished = s.itemWishes[id] ?: 0
            InsetGroup(Modifier.padding(top = 12.dp)) {
                row { InsetRow(if (wished > 0) "On your Wishlist" else "Add to Wishlist", icon = if (wished > 0) Icons.Filled.Star else Icons.Filled.StarBorder,
                    value = if (wished > 0) "\u00d7" + fmt(wished) else null, chevron = true, onClick = { wishing = true }) }
                row { InsetRow("Recipe and recycling", chevron = true, onClick = { details = true }) }
                if (kept > 0) row { InsetRow("Stop keeping", onClick = { vm.stopKeeping(id) }) }
                row { InsetRow("Remove from stash", destructive = true, onClick = { vm.removeItem(id); onDismiss() }) }
            }
        }
    }
}

@Composable
private fun SortSheet(onDismiss: () -> Unit) {
    val prefs = UiPrefs.get(LocalContext.current)
    val sort by prefs.sort.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text("Sort by", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            InsetGroup(Modifier.padding(horizontal = 16.dp)) {
                for (o in StashSort.entries) row {
                    InsetRow(o.label, subtitle = sortNote(o), trailing = { if (o == sort) Icon(Icons.Filled.Check, "Chosen", tint = MaterialTheme.colorScheme.primary) },
                        onClick = { prefs.setSort(o); onDismiss() })
                }
            }
        }
    }
}

private fun sortNote(o: StashSort) = when (o) {
    StashSort.GAME -> "Grouped like the game's stash: weapons first, trinkets last"
    StashSort.BIGGEST -> "Grouped, the categories using the most slots first"
    StashSort.SLOTS -> "The items taking the most slots first"
    StashSort.RARITY -> "Legendary down to Common"
    StashSort.VALUE -> "Quantity × sell value, highest first"
    StashSort.PLAN -> "Items the plan crafts, moves or sells first"
    StashSort.NAME -> "Alphabetical"
    StashSort.QTY -> "The biggest piles first"
}

@Composable
private fun AddItemSheet(vm: MainViewModel, d: GameData, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).heightIn(min = 320.dp)) {
            Text("Add an item", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(q, { q = it.take(80) }, placeholder = { Text("Type its name") }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(search(d, q, 30), key = { it.id }) { it ->
                    ListItem(
                        leadingContent = { ItemIcon(it, it.id, 40.dp) },
                        headlineContent = { Text(it.n) }, supportingContent = { Text(itemFacts(it)) },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = Modifier.clickable { vm.addItem(it.id); q = "" },
                    )
                }
            }
        }
    }
}

/** "Synced 12 min ago · 5 changes": tap to see what the last pull to refresh changed. */
@Composable
private fun SyncedLine(vm: MainViewModel, d: GameData, s: AppState, modifier: Modifier = Modifier) {
    if (s.lastSync <= 0) return
    val changes by vm.syncChanges.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val n = changes?.size
    Row(modifier.heightIn(min = 32.dp).let { if (n != null) it.clickable { open = true } else it }, verticalAlignment = Alignment.CenterVertically) {
        Text(syncedAgo(s.lastSync) + when (n) { null -> ""; 0 -> " · no changes"; 1 -> " · 1 change"; else -> " · $n changes" },
            style = MaterialTheme.typography.labelMedium, color = if (n != null && n > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        if (n != null && n > 0) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
    }
    val ch = changes
    if (open && ch != null) ModalBottomSheet(onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Last sync", style = MaterialTheme.typography.titleLarge)
            Text("What ARC Tracker changed in your stash ${syncedAgo(s.lastSync).removePrefix("Synced ")}.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ch.isEmpty()) Text("Nothing changed.", Modifier.padding(vertical = 16.dp))
            else InsetSurface(Modifier.padding(top = 10.dp)) {
                LazyColumn(Modifier.heightIn(max = 520.dp)) {
                    val rows = ch.entries.sortedByDescending { kotlin.math.abs(it.value.second - it.value.first) }
                    items(rows.size, key = { rows[it].key }) { i ->
                        val (id, ba) = rows[i]
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 64.dp), thickness = 0.5.dp, color = LocalLook.current.hairline)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ItemIcon(d.byId[id], id, 36.dp)
                            Text(d.byId[id]?.n ?: id, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                            val diff = ba.second - ba.first
                            Text("${fmt(ba.first)} → ${fmt(ba.second)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text((if (diff > 0) "  +" else "  ") + fmt(diff), style = MaterialTheme.typography.labelLarge, color = if (diff > 0) Good else Warn)
                        }
                    }
                }
            }
        }
    }
}
