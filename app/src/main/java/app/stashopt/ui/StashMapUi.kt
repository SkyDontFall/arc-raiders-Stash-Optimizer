@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package app.stashopt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stashopt.core.*
import kotlinx.coroutines.launch

private val SellMark = Color(0xFFFF6B5E)
private val MoveMark = Color(0xFF6E9BD1)
private val NewMark = Color(0xFF5FC9A8)
private val Unmatched = Color(0xFF5A5D63)
private val OverRed = Color(0xFFB3261E)

private enum class MapFilter(val label: String) { ALL("All"), FREED("Freed by plan"), KEPT("Kept for goals"), DUPES("Duplicates") }

private fun catColor(c: StashCategory?) = c?.let { CategoryColors.getValue(it) } ?: Unmatched

/**
 * The stash map: a summary bar on top, then every slot as an icon tile in a dense grid with
 * sticky group headers. Tapping a tile opens a bottom sheet; the grid never scrolls away.
 */
@Composable
fun StashMapPage(vm: MainViewModel, d: GameData, s: AppState, comp: Computed, openHelp: () -> Unit) {
    val prefs = UiPrefs.get(LocalContext.current)
    val cols by prefs.mapCols.collectAsState()
    var after by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(MapFilter.ALL) }
    var picked by remember { mutableStateOf<Pair<String, Int>?>(null) } // group label + index
    val p = comp.plan
    val map = comp.mapNow
    val opt = remember(d) { Optimizer(d) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val pickedSlot = picked?.let { (g, i) -> map.groups.firstOrNull { it.label == g }?.slots?.getOrNull(i) }

    fun matches(c: MapSlot): Boolean = when (filter) {
        MapFilter.ALL -> true
        MapFilter.FREED -> c.mark == SlotMark.FREED || c.mark == SlotMark.MOVED
        MapFilter.KEPT -> c.id?.let { (p.reserve[it] ?: 0) > 0 } == true
        MapFilter.DUPES -> c.id?.let { opt.slots(it, s.inv[it] ?: 0) > 1 } == true
    }

    // Row index of each group's header in the list, for jumping from the summary bar.
    val rowsPer = map.groups.map { (it.slots.size + cols - 1) / cols }
    val headerIndex = map.groups.indices.associate { i -> map.groups[i].category to 1 + i + rowsPer.take(i).sum() }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().pinchColumns(cols) { prefs.setMapCols(it) },
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                TipBanner("map", Modifier.padding(vertical = 8.dp), openHelp)
                SummaryBar(map, p.usedAfter) { cat -> headerIndex[cat]?.let { scope.launch { list.animateScrollToItem(it) } } }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Switch(after, { after = it })
                    Text("After the plan", Modifier.padding(start = 8.dp).weight(1f))
                    IconButton({ prefs.setMapCols(when (cols) { 8 -> 10; 10 -> 14; else -> 8 }) }) { Icon(Icons.Filled.GridView, "Columns: $cols. Tap to change") }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (f in MapFilter.entries) FilterChip(filter == f, { filter = f }, { Text(f.label) })
            }
        }
        for (g in map.groups) {
            stickyHeader(key = "h_" + g.label) {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(catColor(g.category)))
                    Text(g.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp).weight(1f))
                    Text("${fmt(g.slots.size)} slots", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val rows = g.slots.withIndex().chunked(cols)
            items(rows.size, key = { "r_${g.label}_$it" }) { r ->
                Row(Modifier.padding(horizontal = 14.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((i, c) in rows[r]) {
                        val faded = (after && (c.mark == SlotMark.FREED || c.mark == SlotMark.MOVED)) || !matches(c)
                        SlotTile(d, s, c, g.category, selected = picked == g.label to i, faded = faded, modifier = Modifier.weight(1f)) { picked = g.label to i }
                    }
                    repeat(cols - rows[r].size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (map.free > 0) item {
            Text("${fmt(map.free)} free slots" + if (map.freed + map.moved > 0) ", ${fmt(map.free + map.freed + map.moved)} after the plan" else "",
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
        }
        item { Legend() }
    }
    pickedSlot?.let { SlotSheet(vm, d, s, p, it, opt) { picked = null } }
}

/** Two fingers pinching in or out switch between 8, 10 and 14 columns. One finger still scrolls. */
private fun Modifier.pinchColumns(cols: Int, set: (Int) -> Unit) = pointerInput(cols) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var zoom = 1f
        do {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.changes.count { it.pressed } >= 2) { zoom *= e.calculateZoom(); e.changes.forEach { it.consume() } }
        } while (e.changes.any { it.pressed })
        val order = listOf(14, 10, 8)
        val i = order.indexOf(cols).coerceAtLeast(0)
        if (zoom > 1.25f && i < order.size - 1) set(order[i + 1]) else if (zoom < 0.8f && i > 0) set(order[i - 1])
    }
}

/** "362 / 388", one segmented bar by category, and what the plan leaves free. Tap a segment to jump. */
@Composable
private fun SummaryBar(map: StashMap, usedAfter: Int, jump: (StashCategory?) -> Unit) {
    AppCard {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${fmt(map.used)} / ${fmt(map.capacity)}", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.weight(1f))
                val freeAfter = map.capacity - usedAfter
                Text(if (map.over > 0) "${fmt(map.over)} over" else "${fmt(map.free)} free" + if (freeAfter > map.free) ", ${fmt(freeAfter)} after the plan" else "",
                    style = MaterialTheme.typography.bodyMedium, color = if (map.over > 0) Warn else Good)
            }
            val total = maxOf(map.capacity, map.used, 1)
            Row(Modifier.fillMaxWidth().height(14.dp).padding(top = 2.dp).clip(RoundedCornerShape(7.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                for (g in map.groups) if (g.slots.isNotEmpty()) Box(
                    Modifier.weight(g.slots.size.toFloat() / total).fillMaxHeight().background(catColor(g.category)).clickable { jump(g.category) }
                        .semantics { contentDescription = "${g.label}: ${g.slots.size} slots" },
                )
                if (map.overflow > 0) Box(Modifier.weight(map.overflow.toFloat() / total).fillMaxHeight().background(OverRed).semantics { contentDescription = "Overflow: ${map.overflow} slots" })
                val free = total - map.overflow - map.groups.sumOf { it.slots.size }
                if (free > 0) Spacer(Modifier.weight(free.toFloat() / total))
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (g in map.groups) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { jump(g.category) }) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(catColor(g.category)))
                    Text(" ${g.label} ${g.slots.size}", style = MaterialTheme.typography.labelMedium)
                }
                if (map.overflow > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(OverRed))
                    Text(" Overflow ${map.overflow}", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** One slot: the item's icon and stack count, a coloured corner for the plan's action, a ring when tapped. */
@Composable
private fun SlotTile(d: GameData, s: AppState, c: MapSlot, cat: StashCategory?, selected: Boolean, faded: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val id = c.id
    val shape = RoundedCornerShape(6.dp)
    val stack = id?.let { (d.byId[it]?.s ?: 1).coerceAtLeast(1) } ?: 1
    val label = id?.let { d.byId[it]?.n ?: it } ?: "Not matched"
    Box(
        modifier.aspectRatio(1f).alpha(if (faded) 0.25f else 1f).clip(shape)
            .background(catColor(cat).copy(alpha = 0.22f).compositeOver(LocalLook.current.tileBack))
            .border(if (selected) 2.dp else if (c.over) 1.5.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else if (c.over) OverRed else Color.Transparent, shape)
            .clickable(onClick = onTap).semantics { contentDescription = label + markText(c.mark) },
        contentAlignment = Alignment.Center,
    ) {
        if (id != null) {
            val bmp = rememberIcon(id)
            if (bmp != null) androidx.compose.foundation.Image(bmp, null, Modifier.fillMaxSize().padding(3.dp))
            else Text(label.take(2).uppercase(), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
            val inStash = s.inv[id] ?: 0
            if (stack > 1 && inStash > 0) Text(fmtShort(minOf(stack, inStash)), fontSize = 8.sp, color = Color.White, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomEnd).background(Color(0x99000000), RoundedCornerShape(topStart = 4.dp)).padding(horizontal = 2.dp))
        }
        val mark = when (c.mark) { SlotMark.FREED -> SellMark; SlotMark.MOVED -> MoveMark; SlotMark.NEW -> NewMark; else -> null }
        if (mark != null) Canvas(Modifier.matchParentSize()) {
            val t = size.minDimension * 0.34f
            drawPath(Path().apply { moveTo(size.width - t, 0f); lineTo(size.width, 0f); lineTo(size.width, t); close() }, mark)
        }
    }
}

private fun markText(m: SlotMark) = when (m) { SlotMark.FREED -> ", sold or recycled by the plan"; SlotMark.MOVED -> ", moved to furniture by the plan"; SlotMark.NEW -> ", made by a craft"; else -> "" }


@Composable
private fun Legend() {
    Row(Modifier.padding(16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for ((c, t) in listOf(SellMark to "Sell or recycle", MoveMark to "Move to furniture", NewMark to "Made by a craft", OverRed to "Over your size"))
            Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(c)); Text(" $t", style = MaterialTheme.typography.labelMedium) }
    }
}

/** The tapped slot: icon, count, slots, why the plan keeps or frees it. */
@Composable
private fun SlotSheet(vm: MainViewModel, d: GameData, s: AppState, p: Plan, c: MapSlot, opt: Optimizer, onDismiss: () -> Unit) {
    var details by remember { mutableStateOf(false) }
    val id = c.id
    if (details && id != null) { ItemSheet(d, id) { details = false; onDismiss() }; return }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            if (id == null) {
                Text("Items the app couldn't match", style = MaterialTheme.typography.titleLarge)
                Text("ARC Tracker counts ${fmt(p.offset)} more slots than the app can place. Update game data, then sync again and match anything left on the review list.",
                    style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            val it = d.byId[id]
            val have = s.inv[id] ?: 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                ItemIcon(it, id, 64.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(it?.n ?: id, style = MaterialTheme.typography.titleLarge)
                    Text("${fmt(have)} in your stash · ${opt.slots(id, have)} slots · stacks of ${fmt((it?.s ?: 1).coerceAtLeast(1))}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val notes = buildList {
                p.moves[id]?.let { q -> add("The plan moves ${fmt(q)} to your Outpost furniture.") }
                p.crafts.firstOrNull { cs -> cs.id == id }?.let { cs -> add("The plan crafts ${fmt(cs.makes)} more.") }
                p.crafts.filter { cs -> id in cs.uses }.takeIf { l -> l.isNotEmpty() }?.let { l -> add("The plan uses ${fmt(l.sumOf { cs -> cs.uses.getValue(id) })} for crafting.") }
                p.reserve[id]?.let { q -> add("Keeping ${fmt(q)} for your goals.") }
                p.sells.firstOrNull { sl -> sl.id == id }?.let { sl -> add("Sell ${fmt(sl.qty)} for ${fmt(sl.coins)} coins" + if (sl.recycleGets != null) ", or recycle them." else ".") }
                p.handIn.firstOrNull { h -> h.id == id }?.let { h -> add("Hand in ${fmt(h.qty)} for ${fmt(h.points)} Research Points.") }
            }
            Spacer(Modifier.height(12.dp))
            if (notes.isEmpty()) Text("The plan leaves this as it is.", style = MaterialTheme.typography.bodyMedium)
            for (n in notes) Text("• $n", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
            LearnedRow(vm, s, it, Modifier.padding(top = 12.dp))
            OutlinedButton({ details = true }, Modifier.padding(top = 12.dp)) { Text("Recipe and recycling") }
        }
    }
}
