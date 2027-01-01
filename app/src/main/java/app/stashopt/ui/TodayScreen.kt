@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.stashopt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.core.*

/** One step on Today: swiping right does it ([done]); swiping left hides it ([hide], null when it can't be hidden). */
private data class NextStep(val key: String, val id: String, val title: String, val sub: String, val saved: Int, val hide: (() -> Unit)?, val done: () -> Unit)

@Composable
fun TodayScreen(vm: MainViewModel, go: (String) -> Unit, openHelp: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val c by vm.computed.collectAsStateWithLifecycle()
    val d = data ?: return
    val comp = c ?: run { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val p = comp.plan
    var sheet by remember { mutableStateOf<String?>(null) }
    var all by rememberSaveable { mutableStateOf(false) }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    var sugg by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { vm.clearRecent() } }

    if (s.inv.isEmpty()) Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        TipBanner("today", Modifier.padding(bottom = 12.dp), openHelp)
        EmptyCard("Your stash is empty here", "Load your stash first, then this screen shows what to craft, move and sell.") {
            Button({ go("load") }, Modifier.fillMaxWidth()) { Text("Load my stash") }
            OutlinedButton({ vm.example() }, Modifier.fillMaxWidth()) { Text("Try it with an example stash") }
        }
        MetaForgeCredit()
    } else PullToRefreshBox(isRefreshing = busy != null, onRefresh = { vm.refreshAll() }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            TipBanner("today", Modifier.padding(bottom = 12.dp), openHelp)
            TodayHeader(s, p)
            WrongSizePrompt(s, p.usedNow - p.overflow) { go("outpost") }
            WishlistCard(d, s, Modifier.padding(top = 12.dp)) { saving = true }
            val room = remember(d, s, p) { Overflow.room(s, p) }
            room?.let { OverflowRoomCard(d, it, Modifier.padding(top = 12.dp)) { overflowOpen = true } }
            val steps = nextSteps(vm, d, p)
            Spacer(Modifier.height(8.dp))
            CollapsibleSection("today.steps", "Next steps", count = steps.size.takeIf { it > 0 }?.toString()) {
                if (steps.isEmpty()) Text("Nothing to do: the plan has no step that frees room right now.", style = MaterialTheme.typography.bodyMedium)
                for (r in recent) key("r_" + r.key) { RecentRow(r) { vm.undoRecent(r) } }
                for (st in steps.take(5)) key(st.key) { SwipeStep(d, st) { sheet = st.id } }
                if (steps.isNotEmpty()) Text("Swipe right when done in game. Swipe left to stop suggesting it.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                SuggestionRows(s, Modifier.padding(top = 4.dp)) { sugg = it }
            }
            if (steps.size > 5 || all) FilledTonalButton({ all = !all }, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) {
                Text(if (all) "Show only the top 5" else "See all ${steps.size} steps", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(if (all) Icons.Filled.ExpandLess else Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
            if (all) StepsPage(vm, d, s, p, go, openSheet = { sheet = it }, openSuggestions = { sugg = it })
            else MetaForgeCredit()
        }
    }
    sheet?.let { ItemSheet(d, it) { sheet = null } }
    sugg?.let { SuggestionSheet(vm, d, s, it) { sugg = null } }
    if (saving) WishlistSheet(vm, d, s) { saving = false }
    if (overflowOpen) OverflowSheet(d, s) { overflowOpen = false }
}

/**
 * Plan 2.4 item 4: the overflow holds something a plan needs and doesn't fit. The game moves it into
 * the stash on its own once there is room, so the step is to free slots; the steps below do that.
 */
@Composable
private fun OverflowRoomCard(d: GameData, r: Overflow.Room, modifier: Modifier = Modifier, open: () -> Unit) {
    AppCard(modifier.clickable(onClick = open)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Free ${fmt(r.toFree)} slot${if (r.toFree == 1) "" else "s"} for overflow", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val names = r.needed.map { d.byId[it]?.n ?: it }
                Text("Your plans need ${names.take(2).joinToString(", ")}${if (names.size > 2) " and ${names.size - 2} more" else ""} from overflow. " +
                    "The game moves it into your stash once there is room.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (r.planIsEnough) "The next steps free enough." else "The next steps aren't enough: sell or recycle a little more.",
                    style = MaterialTheme.typography.bodySmall, color = if (r.planIsEnough) Good else Warn, modifier = Modifier.padding(top = 2.dp))
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Show overflow", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A step done a moment ago: one line with its own Undo, until Today is left. */
@Composable
private fun RecentRow(r: Recent, undo: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow)
        .padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.CheckCircle, null, tint = Good, modifier = Modifier.size(20.dp))
        Text(r.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1)
        TextButton(undo) { Text("Undo") }
    }
}

private fun nextSteps(vm: MainViewModel, d: GameData, p: Plan): List<NextStep> = buildList {
    for (c in p.crafts) d.byId[c.id]?.let { add(NextStep("c_" + c.id, c.id, "Craft ${fmt(c.crafts)} × ${it.n}", "Uses " + listQ(d, c.uses), c.slotsSaved, { vm.never(c.id) }) { vm.craftedOne(c.id) }) }
    for (f in p.furniture) f.items.entries.firstOrNull()?.let { (id, _) ->
        add(NextStep("m_" + f.furniture.uid, id, "Move to ${f.furniture.name}", listQ(d, f.items), f.used, null) { vm.didMove() })
    }
    for (sl in p.sells) d.byId[sl.id]?.let { add(NextStep("s_" + sl.id, sl.id, "Sell ${fmt(sl.qty)} × ${it.n}", "${fmt(sl.coins)} coins" + if (sl.recycleGets != null) ", or recycle" else "", sl.slotsFreed, { vm.never(sl.id) }) { vm.sold(sl.id, sl.qty) }) }
    for (h in p.handIn) d.byId[h.id]?.let { add(NextStep("h_" + h.id, h.id, "Hand in ${fmt(h.qty)} × ${it.n}", "${fmt(h.points)} Research Points", h.slotsFreed, { vm.never(h.id) }) { vm.handedIn(h.id, h.qty) }) }
}.sortedByDescending { it.saved }

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SwipeStep(d: GameData, st: NextStep, open: () -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> { st.done(); true }
            SwipeToDismissBoxValue.EndToStart -> { st.hide?.invoke(); st.hide != null }
            else -> false
        }
    })
    var menu by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.medium
    SwipeToDismissBox(state, enableDismissFromEndToStart = st.hide != null, modifier = Modifier.padding(vertical = 4.dp), backgroundContent = {
        // Drawn only while swiping, so no colour shows around the card's rounded corners at rest.
        when (state.dismissDirection) {
            SwipeToDismissBoxValue.StartToEnd -> Box(Modifier.fillMaxSize().clip(shape).background(Good), contentAlignment = Alignment.CenterStart) {
                Text("Done", color = Color(0xFF00201A), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp))
            }
            SwipeToDismissBoxValue.EndToStart -> Box(Modifier.fillMaxSize().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 24.dp)) {
                    Icon(Icons.Filled.VisibilityOff, null, Modifier.size(18.dp))
                    Text("  Hide", fontWeight = FontWeight.Bold)
                }
            }
            else -> {}
        }
    }) {
        Box {
            AppCard(Modifier.combinedClickable(onClick = open, onLongClick = { menu = true })) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ItemIcon(d.byId[st.id], st.id, 44.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(st.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2)
                        Text(st.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("−${st.saved}", style = MaterialTheme.typography.titleLarge, color = Good, fontWeight = FontWeight.Bold)
                        Text("slots", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Done") }, { menu = false; st.done() }, leadingIcon = { Icon(Icons.Filled.Check, null) })
                st.hide?.let { h -> DropdownMenuItem({ Text("Don't suggest this") }, { menu = false; h() }, leadingIcon = { Icon(Icons.Filled.VisibilityOff, null) }) }
            }
        }
    }
}

/** Ring gauge of slots used, the headline, and the sync line. */
@Composable
private fun TodayHeader(s: AppState, p: Plan) {
    val now = p.usedNow; val after = p.usedAfter; val cap = s.slots
    val freed = (now - after).coerceAtLeast(0)
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val nowC = if (now > cap) Warn else MaterialTheme.colorScheme.primary
    AppCard {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().semantics { contentDescription = "$now of $cap slots used, $after after the plan" }) {
                    val w = 12.dp.toPx(); val inset = w / 2
                    val sz = Size(size.width - w, size.height - w)
                    drawArc(track, -90f, 360f, false, Offset(inset, inset), sz, style = Stroke(w, cap = StrokeCap.Round))
                    drawArc(nowC.copy(alpha = 0.35f), -90f, 360f * (now.toFloat() / cap.coerceAtLeast(1)).coerceAtMost(1f), false, Offset(inset, inset), sz, style = Stroke(w, cap = StrokeCap.Round))
                    drawArc(if (after > cap) Warn else nowC, -90f, 360f * (after.toFloat() / cap.coerceAtLeast(1)).coerceAtMost(1f), false, Offset(inset, inset), sz, style = Stroke(w, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(fmt(now), style = MaterialTheme.typography.headlineMedium)
                    Text("of ${fmt(cap)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.padding(start = 16.dp)) {
                Text(if (freed > 0) "Free ${fmt(freed)} slots" else if (now <= cap) "${fmt(cap - now)} slots free" else "${fmt(now - cap)} over",
                    style = MaterialTheme.typography.titleLarge, color = if (now > cap && freed == 0) Warn else MaterialTheme.colorScheme.onSurface)
                if (p.overflow > 0) Text("${fmt(now - p.overflow)} in your stash + ${fmt(p.overflow)} in overflow", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                val left = cap - after
                Text("After the plan: " + if (left >= 0) "${fmt(left)} free" else "still ${fmt(-left)} over", style = MaterialTheme.typography.bodyMedium,
                    color = if (left >= 0) Good else Warn)
                SyncLine(s, Modifier.padding(top = 6.dp))
            }
        }
    }
}

/** "ARC Tracker · 25 h ago", with a gentle note when the read is over a day old. */
@Composable
fun SyncLine(s: AppState, modifier: Modifier = Modifier) {
    val stale = s.lastSync > 0 && System.currentTimeMillis() - s.lastSync > 24 * 3600_000L
    Column(modifier) {
        Text(if (s.lastSync > 0) "ARC Tracker · ${ago(s.lastSync)}" else "Not synced with ARC Tracker", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (stale) Text("Open ARC Tracker to refresh, then pull down here.", style = MaterialTheme.typography.labelSmall, color = Warn)
    }
}

/** A grouped card: raised fill, or a hairline border on OLED and high-contrast themes. */
@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val look = LocalLook.current
    Card(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = if (look.cardBorder) androidx.compose.foundation.BorderStroke(1.dp, look.hairline) else null,
        content = content,
    )
}

/** Empty, loading and error states: a sentence and one button, never a blank screen. */
@Composable
fun EmptyCard(title: String, body: String, actions: @Composable ColumnScope.() -> Unit) {
    AppCard {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            actions()
        }
    }
}

/** Used now (solid), after the plan (bright), and a line at the limit. Shows up to the limit plus 25%. */
@Composable
fun CapacityBar(now: Int, after: Int, cap: Int, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val limitC = MaterialTheme.colorScheme.onSurface
    val nowC = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    Canvas(modifier.fillMaxWidth().height(12.dp).semantics { contentDescription = "$now of $cap slots used, $after after the plan" }) {
        val scale = maxOf(cap, now, after, 1) * 1f
        val w = size.width; val h = size.height
        fun x(v: Int) = w * (v / scale)
        drawRoundRect(track, Offset.Zero, Size(x(cap), h), CornerRadius(h / 2))
        drawRoundRect(nowC, Offset.Zero, Size(x(now), h), CornerRadius(h / 2))
        drawRoundRect(if (after > cap) Warn else Good, Offset.Zero, Size(x(after), h), CornerRadius(h / 2))
        if (now > cap) drawRoundRect(Color(0xFFB3261E), Offset(x(cap), 0f), Size(x(now) - x(cap), h), CornerRadius(h / 2))
        drawRect(limitC, Offset(x(cap) - 1.5f, -3f), Size(3f, h + 6f))
    }
}

@Composable
private fun StepsPage(vm: MainViewModel, d: GameData, s: AppState, p: Plan, go: (String) -> Unit, openSheet: (String) -> Unit, openSuggestions: (String) -> Unit) {
    val over = p.usedAfter - s.slots
    Column(Modifier.fillMaxWidth()) {
        Text("Crafting saves ${p.before - p.afterCraft} slots, outpost furniture saves ${p.afterCraft - p.afterMove}. Materials for your goals and \"keep at least\" amounts are left alone.", style = MaterialTheme.typography.bodySmall)

        SectionTitle("1. Craft these")
        if (p.crafts.isEmpty()) Text("Nothing to craft right now: no recipe frees space with what you can spare.")
        for (cs in p.crafts) {
            val it = d.byId[cs.id] ?: continue
            StepCard(saved = cs.slotsSaved) {
                Text("Craft ${fmt(cs.crafts)} × ${it.n}", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                    Box(Modifier.weight(1f)) { TileRow(d, cs.uses, width = 54.dp) }
                    Text("→", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 6.dp))
                    ItemTile(d, cs.id, cs.makes, width = 64.dp)
                }
                val pct = if (cs.valueIn > 0) ((cs.valueOut - cs.valueIn) * 100 / cs.valueIn) else 0
                BenchLabel(d, it.b, it.bl, prefix = "Craft at ")
                Text(listOfNotNull(
                    "value ${if (pct >= 0) "+" else ""}$pct%",
                    if (cs.recycleBack == null) "can't be recycled back" else "recycles back to less",
                ).joinToString(" · "), color = if (cs.bigValueDrop || cs.recycleBack == null) Warn else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row { TextButton({ vm.craftedOne(cs.id) }) { Text("Crafted it") }; TextButton({ vm.never(cs.id) }) { Text("Don't suggest") }; TextButton({ openSheet(cs.id) }) { Text("Details") } }
            }
        }
        if (p.crafts.isNotEmpty()) Button({ vm.didCraft() }, Modifier.fillMaxWidth()) { Text("I crafted these, update my stash") }

        SectionTitle("2. Move these to your outpost")
        when {
            s.furn.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) { Text("You haven't added any outpost furniture.", Modifier.weight(1f)); TextButton({ go("outpost") }) { Text("Add furniture") } }
            p.furniture.isEmpty() -> Text("Nothing to move: no trinkets, weapons or recyclables left that your furniture takes" + if (p.furnitureFree == 0) ", or your furniture is full." else ".")
        }
        for (f in p.furniture) StepCard(label = "${f.used}/${f.furniture.slots}", sub = "slots filled") {
            Text(f.furniture.name, fontWeight = FontWeight.SemiBold)
            Box(Modifier.padding(top = 6.dp)) { TileRow(d, f.items, width = 54.dp) }
        }
        if (p.furniture.isNotEmpty()) {
            Button({ vm.didMove() }, Modifier.fillMaxWidth()) { Text("I moved these, update my stash") }
            Text("${p.furnitureFree} furniture slots left over.", style = MaterialTheme.typography.bodySmall)
        }

        SectionTitle(if (over > 0) "3. Still $over over: sell or recycle" else "3. If you want more room: sell or recycle")
        Text("Cheapest per slot first, so you lose the least.", style = MaterialTheme.typography.bodySmall)
        if (p.sells.isEmpty()) Text("No trinkets or recyclables to sell.")
        for (sl in p.sells.take(10)) {
            val it = d.byId[sl.id] ?: continue
            StepCard(saved = sl.slotsFreed) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ItemTile(d, sl.id, sl.qty, width = 60.dp, showName = false)
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(it.n, fontWeight = FontWeight.SemiBold)
                        Text("Sell: ${fmt(sl.coins)} coins", style = MaterialTheme.typography.bodySmall)
                        sl.recycleGets?.let { g ->
                            val eff = when { (sl.recycleNet ?: 0) > 0 -> " · frees ${sl.recycleNet}"; (sl.recycleNet ?: 0) < 0 -> " · needs ${-sl.recycleNet!!} slots"; else -> "" }
                            Text("Or recycle into$eff:", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                sl.recycleGets?.let { g -> Box(Modifier.padding(top = 4.dp)) { TileRow(d, g, width = 44.dp, showNames = false) } }
                if (sl.neededToFit) AssistChip({}, { Text("Needed to fit") })
                FlowRow {
                    TextButton({ vm.sold(sl.id, sl.qty) }) { Text("Sold it") }
                    if (sl.recycleGets != null) TextButton({ vm.recycled(sl.id, sl.qty) }) { Text("Recycled it") }
                    TextButton({ vm.keepAll(sl.id) }) { Text("Always keep") }
                    TextButton({ vm.never(sl.id) }) { Text("Don't suggest") }
                }
            }
        }
        if (p.handIn.isNotEmpty()) {
            SectionTitle("Hand in for Research Points")
            Text("Research items you don't need for an upgrade. Hand them in at the Research Station.", style = MaterialTheme.typography.bodySmall)
            for (h in p.handIn) {
                val it = d.byId[h.id] ?: continue
                StepCard(saved = h.slotsFreed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ItemTile(d, h.id, h.qty, width = 60.dp, showName = false)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(it.n, fontWeight = FontWeight.SemiBold)
                            Text("Gives ${fmt(h.points)} Research Points (${it.rp} each)", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row { TextButton({ vm.handedIn(h.id, h.qty) }) { Text("Handed it in") }; TextButton({ vm.never(h.id) }) { Text("Don't suggest") } }
                }
            }
        }
        SuggestionRows(s, Modifier.padding(top = 12.dp), openSuggestions)
        MetaForgeCredit()
    }
}

@Composable
private fun StepCard(saved: Int? = null, label: String? = null, sub: String = "slots", content: @Composable ColumnScope.() -> Unit) {
    AppCard(Modifier.padding(vertical = 4.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), content = content)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 8.dp)) {
                Text(label ?: "−$saved", style = MaterialTheme.typography.titleLarge, color = Good, fontWeight = FontWeight.Bold)
                Text(sub, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
