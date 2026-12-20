package app.stashopt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stashopt.core.*

private const val COLS = 12
private val OverRed = Color(0xFFB3261E)
private val Unmatched = Color(0xFF5A5D63)

private fun kindColor(k: Kind?) = if (k == null) Unmatched else KindColors.getValue(k)

/** The Stash map page: every slot, grouped by kind, now or after the plan. Tap a slot to see what's in it. */
@Composable
fun StashMapPage(d: GameData, s: AppState, p: Plan, comp: Computed, openSheet: (String) -> Unit) {
    var after by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf<MapSlot?>(null) }
    val map = if (after) comp.mapAfter else comp.mapNow
    LaunchedEffect(after) { picked = null }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(!after, { after = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Now") }
            SegmentedButton(after, { after = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("After the plan") }
        }
        Text(
            "${fmt(map.used)} of ${fmt(map.capacity)} slots" + when {
                map.over > 0 -> ", ${fmt(map.over)} over your limit"
                else -> ", ${fmt(map.free)} free"
            } + (if (!after && map.freed + map.moved > 0) ". The plan frees the ${fmt(map.freed + map.moved)} marked slots." else "."),
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp),
        )
        Text("Each square is one stash slot; a stack of an item takes one. Tap a square to see what's in it.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        picked?.let { SlotDetail(d, s, p, it, after, openSheet) { picked = null } }
        for (g in map.groups) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)) {
                Canvas(Modifier.size(10.dp)) { drawCircle(kindColor(g.kind)) }
                Text("  ${g.label}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("${g.slots.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SlotGrid(g, picked) { picked = if (picked === it) null else it }
        }
        if (map.free > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)) {
                Text("Free", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("${fmt(map.free)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FreeGrid(map.free)
        }
        MapLegend(after)
    }
}

@Composable
private fun SlotGrid(g: MapGroup, picked: MapSlot?, onTap: (MapSlot) -> Unit) {
    val rows = (g.slots.size + COLS - 1) / COLS
    val base = kindColor(g.kind)
    val measurer = rememberTextMeasurer()
    val glyph = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    val selC = MaterialTheme.colorScheme.onSurface
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = maxWidth / COLS
        Canvas(
            Modifier.fillMaxWidth().height(cell * rows)
                .semantics { contentDescription = "${g.label}: ${g.slots.size} slots" }
                .pointerInput(g) {
                    detectTapGestures { o ->
                        val w = size.width / COLS.toFloat()
                        val i = (o.y / w).toInt() * COLS + (o.x / w).toInt()
                        g.slots.getOrNull(i)?.let(onTap)
                    }
                },
        ) {
            val w = size.width / COLS
            val gap = w * 0.12f
            val r = CornerRadius(w * 0.18f)
            g.slots.forEachIndexed { i, c ->
                val tl = Offset((i % COLS) * w + gap / 2, (i / COLS) * w + gap / 2)
                val sz = Size(w - gap, w - gap)
                val fill = when (c.mark) {
                    SlotMark.FREED, SlotMark.MOVED -> base.copy(alpha = 0.28f)
                    else -> base
                }
                drawRoundRect(fill, tl, sz, r)
                if (c.over) {
                    // Hatched: past your limit.
                    clipRect(tl.x, tl.y, tl.x + sz.width, tl.y + sz.height) {
                        var k = -sz.height
                        while (k < sz.width) {
                            drawLine(OverRed.copy(alpha = 0.8f), Offset(tl.x + k, tl.y + sz.height), Offset(tl.x + k + sz.height, tl.y), strokeWidth = w * 0.07f)
                            k += w * 0.22f
                        }
                    }
                    drawRoundRect(OverRed, tl, sz, r, style = Stroke(w * 0.08f))
                }
                val mark = when (c.mark) { SlotMark.FREED -> "−"; SlotMark.MOVED -> "↗"; SlotMark.NEW -> "+"; else -> null }
                if (mark != null) {
                    val m = measurer.measure(mark, glyph)
                    drawText(m, topLeft = Offset(tl.x + (sz.width - m.size.width) / 2, tl.y + (sz.height - m.size.height) / 2))
                }
                if (c.mark == SlotMark.NEW) drawRoundRect(Color.White, tl, sz, r, style = Stroke(w * 0.06f))
                if (picked != null && c.id != null && c.id == picked.id) drawRoundRect(selC, tl, sz, r, style = Stroke(w * 0.1f))
            }
        }
    }
}

/** Empty slots, drawn faintly (at most a few rows' worth are worth showing, so all are drawn: the limit caps them). */
@Composable
private fun FreeGrid(n: Int) {
    val rows = (n + COLS - 1) / COLS
    val c = MaterialTheme.colorScheme.outlineVariant
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = maxWidth / COLS
        Canvas(Modifier.fillMaxWidth().height(cell * rows).semantics { contentDescription = "$n free slots" }) {
            val w = size.width / COLS
            val gap = w * 0.12f
            repeat(n) { i ->
                drawRoundRect(c, Offset((i % COLS) * w + gap / 2, (i / COLS) * w + gap / 2), Size(w - gap, w - gap), CornerRadius(w * 0.18f), style = Stroke(w * 0.05f))
            }
        }
    }
}

@Composable
private fun SlotDetail(d: GameData, s: AppState, p: Plan, c: MapSlot, after: Boolean, openSheet: (String) -> Unit, close: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val id = c.id
            if (id == null) {
                Column(Modifier.weight(1f)) {
                    Text("Items the app couldn't match", fontWeight = FontWeight.SemiBold)
                    Text("ARC Tracker counts ${fmt(p.offset)} more slots than the app can place. Update game data, then sync again and match anything left on the review list.",
                        style = MaterialTheme.typography.bodySmall)
                }
            } else {
                val it = d.byId[id]
                ItemIcon(it, id, 48.dp)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(it?.n ?: id, fontWeight = FontWeight.SemiBold)
                    val have = s.inv[id] ?: 0
                    val left = p.after[id] ?: 0
                    val stack = (it?.s ?: 1).coerceAtLeast(1)
                    Text(if (after) "${fmt(left)} left after the plan, stacks of ${fmt(stack)}" else "${fmt(have)} in your stash, stacks of ${fmt(stack)}", style = MaterialTheme.typography.bodySmall)
                    val notes = buildList {
                        p.moves[id]?.let { q -> add("Plan moves ${fmt(q)} to your outpost") }
                        p.crafts.firstOrNull { cs -> cs.id == id }?.let { cs -> add("Plan crafts ${fmt(cs.makes)} more") }
                        p.crafts.filter { cs -> id in cs.uses }.takeIf { l -> l.isNotEmpty() }?.let { l -> add("Plan uses ${fmt(l.sumOf { cs -> cs.uses.getValue(id) })} for crafting") }
                        p.reserve[id]?.let { q -> add("Keeping ${fmt(q)} for your goals") }
                        p.sells.firstOrNull { sl -> sl.id == id }?.let { sl -> add("Could sell ${fmt(sl.qty)} for ${fmt(sl.coins)} coins") }
                    }
                    if (notes.isNotEmpty()) Text(notes.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Good)
                }
                TextButton({ openSheet(id) }) { Text("Details") }
            }
            TextButton(close) { Text("✕") }
        }
    }
}

@Composable
private fun MapLegend(after: Boolean) {
    Column(Modifier.padding(top = 18.dp)) {
        Text("Key", style = MaterialTheme.typography.titleSmall)
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            for ((k, col) in KindColors) LegendDot(col, k.label)
            LegendDot(Unmatched, "Not matched")
            if (after) LegendGlyph("+", "Made by crafting")
            else { LegendGlyph("−", "Freed by crafting"); LegendGlyph("↗", "Moved to outpost") }
            LegendGlyph("▨", "Over your limit", OverRed)
        }
    }
}

@Composable
private fun LegendDot(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.size(12.dp)) { drawRoundRect(c, cornerRadius = CornerRadius(3.dp.toPx())) }
    Text(" $t", style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun LegendGlyph(g: String, t: String, color: Color = MaterialTheme.colorScheme.onSurface) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(g, style = MaterialTheme.typography.labelLarge, color = color, fontWeight = FontWeight.Bold)
    Text(" $t", style = MaterialTheme.typography.labelSmall)
}
