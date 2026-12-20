@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.stashopt.ui

import androidx.compose.foundation.Canvas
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

@Composable
fun PlanScreen(vm: MainViewModel, go: (String) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val c by vm.computed.collectAsStateWithLifecycle()
    val d = data ?: return
    val comp = c ?: run { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val p = comp.plan
    var sheet by remember { mutableStateOf<String?>(null) }

    if (s.inv.isEmpty()) Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        run {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("Your stash is empty here", style = MaterialTheme.typography.titleLarge)
                    Text("Load your stash first, then this screen shows what to craft, move and sell.")
                    Spacer(Modifier.height(12.dp))
                    Button({ go("load") }, Modifier.fillMaxWidth()) { Text("Load my stash") }
                    OutlinedButton({ vm.example() }, Modifier.fillMaxWidth()) { Text("Try it with an example stash") }
                }
            }
            MetaForgeCredit()
        }
    } else {
        // Steps and the stash map side by side: swipe or tap to move between them.
        val pager = rememberPagerState(pageCount = { 2 })
        val scope = rememberCoroutineScope()
        Column(Modifier.fillMaxSize()) {
            PlanHeader(s, p, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                SegmentedButton(pager.currentPage == 0, { scope.launch { pager.animateScrollToPage(0) } }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Steps") }
                SegmentedButton(pager.currentPage == 1, { scope.launch { pager.animateScrollToPage(1) } }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Stash map") }
            }
            HorizontalPager(pager, Modifier.weight(1f), beyondViewportPageCount = 1, verticalAlignment = Alignment.Top) { page ->
                if (page == 0) StepsPage(vm, d, s, p, go, openMap = { scope.launch { pager.animateScrollToPage(1) } }, openSheet = { sheet = it })
                else StashMapPage(d, s, p, comp, openSheet = { sheet = it })
            }
        }
    }
    sheet?.let { ItemSheet(d, it) { sheet = null } }
}

/** "362 of 388 slots", a bar with the limit marked, and what the plan leaves. */
@Composable
private fun PlanHeader(s: AppState, p: Plan, modifier: Modifier = Modifier) {
    val now = p.usedNow
    val after = p.usedAfter
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmt(now), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = if (now > s.slots) Warn else MaterialTheme.colorScheme.onSurface)
            Text(" of ${fmt(s.slots)} slots", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp).weight(1f))
            Text(if (now > s.slots) "${fmt(now - s.slots)} over" else "${fmt(s.slots - now)} free", style = MaterialTheme.typography.titleSmall,
                color = if (now > s.slots) Warn else Good, modifier = Modifier.padding(bottom = 6.dp))
        }
        CapacityBar(now, after, s.slots, Modifier.padding(vertical = 6.dp))
        val left = s.slots - after
        Text("After the plan: ${fmt(after)} of ${fmt(s.slots)}, " + if (left >= 0) "${fmt(left)} free." else "still ${fmt(-left)} over.",
            style = MaterialTheme.typography.bodySmall)
        Text(listOfNotNull(
            "Synced from ARC Tracker ${ago(s.lastSync)}",
            if (p.offset != 0) "used slots as ARC Tracker counts them" else null,
        ).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun StepsPage(vm: MainViewModel, d: GameData, s: AppState, p: Plan, go: (String) -> Unit, openMap: () -> Unit, openSheet: (String) -> Unit) {
    val over = p.usedAfter - s.slots
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        WrongSizePrompt(s, p.usedNow) { go("storage") }
        val freed = p.before - p.afterMove
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (freed > 0) "Free up $freed slots" else "Your stash is already tight", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(openMap) { Text("See the map ›") }
        }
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
                Row { TextButton({ vm.never(cs.id) }) { Text("Never suggest this") }; TextButton({ openSheet(cs.id) }) { Text("Details") } }
            }
        }
        if (p.crafts.isNotEmpty()) Button({ vm.didCraft() }, Modifier.fillMaxWidth()) { Text("I crafted these, update my stash") }

        SectionTitle("2. Move these to your outpost")
        when {
            s.furn.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) { Text("You haven't added any outpost furniture.", Modifier.weight(1f)); TextButton({ go("storage") }) { Text("Add furniture") } }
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
                    TextButton({ vm.handedIn(h.id, h.qty) }) { Text("Handed it in") }
                }
            }
        }
        MetaForgeCredit()
    }
}

@Composable
private fun StepCard(saved: Int? = null, label: String? = null, sub: String = "slots", content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), content = content)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 8.dp)) {
                Text(label ?: "−$saved", style = MaterialTheme.typography.titleLarge, color = Good, fontWeight = FontWeight.Bold)
                Text(sub, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
