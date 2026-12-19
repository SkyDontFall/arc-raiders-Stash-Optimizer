@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.stashopt.ui

import androidx.compose.foundation.Canvas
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

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (s.inv.isEmpty()) {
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
            return@Column
        }
        val over = p.afterMove - s.slots
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Fig("${p.before}", "slots used now, of ${s.slots}", Modifier.weight(1f))
            Fig("${p.afterMove}", "after the plan", Modifier.weight(1f), Good)
            Fig(if (over > 0) "$over" else "${s.slots - p.afterMove}", if (over > 0) "over your limit" else "free after the plan", Modifier.weight(1f), if (over > 0) Warn else Good)
        }
        Text("Synced from ARC Tracker ${ago(s.lastSync)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        StashGrid(comp.grid, Modifier.padding(vertical = 12.dp))

        val freed = p.before - p.afterMove
        Text(if (freed > 0) "Free up $freed slots" else "Your stash is already tight", style = MaterialTheme.typography.titleLarge)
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
                val bench = it.b.joinToString(" or ") { b -> d.benches[b] ?: b }
                val pct = if (cs.valueIn > 0) ((cs.valueOut - cs.valueIn) * 100 / cs.valueIn) else 0
                Text(listOfNotNull(
                    bench.takeIf { b -> b.isNotEmpty() }?.let { b -> "$b ${it.bl}" },
                    "value ${if (pct >= 0) "+" else ""}$pct%",
                    if (cs.recycleBack == null) "can't be recycled back" else "recycles back to less",
                ).joinToString(" · "), color = if (cs.bigValueDrop || cs.recycleBack == null) Warn else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row { TextButton({ vm.never(cs.id) }) { Text("Never suggest this") }; TextButton({ sheet = cs.id }) { Text("Details") } }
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
    sheet?.let { ItemSheet(d, it) { sheet = null } }
}

@Composable
private fun Fig(big: String, small: String, modifier: Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(big, style = MaterialTheme.typography.headlineMedium, color = color, fontWeight = FontWeight.Bold)
            Text(small, style = MaterialTheme.typography.bodySmall)
        }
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

/** One square per slot, drawn on a Canvas. At most capacity + 200 cells. */
@Composable
fun StashGrid(cells: List<Optimizer.Cell>, modifier: Modifier = Modifier) {
    val cols = 20
    val rows = (cells.size + cols - 1) / cols
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val overC = Color(0xFFB3261E)
    BoxWithConstraints(modifier.fillMaxWidth().semantics { contentDescription = "Stash grid with ${cells.size} slots" }) {
        val cell = maxWidth / cols
        Canvas(Modifier.fillMaxWidth().height(cell * rows)) {
            val w = size.width / cols
            val gap = w * 0.12f
            cells.forEachIndexed { i, c ->
                val x = (i % cols) * w; val y = (i / cols) * w
                val tl = Offset(x + gap / 2, y + gap / 2); val sz = Size(w - gap, w - gap)
                val color = when {
                    c.freed -> Good.copy(alpha = 0.35f)
                    c.kind != null -> KindColors.getValue(c.kind!!)
                    else -> empty
                }
                drawRoundRect(color, tl, sz, CornerRadius(w * 0.15f))
                if (c.freed) drawRoundRect(Good, tl, sz, CornerRadius(w * 0.15f), style = Stroke(w * 0.08f))
                if (c.isNew) drawRoundRect(Color.White, tl, sz, CornerRadius(w * 0.15f), style = Stroke(w * 0.08f))
                if (c.over) drawRoundRect(overC, tl, sz, CornerRadius(w * 0.15f), style = Stroke(w * 0.1f))
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((k, col) in KindColors) Legend(col, k.label)
        Legend(Good.copy(alpha = 0.5f), "Freed by the plan")
    }
}

@Composable
private fun Legend(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.size(10.dp)) { drawRect(c) }
    Text(" $t", style = MaterialTheme.typography.labelSmall)
}
