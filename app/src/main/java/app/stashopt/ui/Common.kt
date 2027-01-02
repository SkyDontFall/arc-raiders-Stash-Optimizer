package app.stashopt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stashopt.core.*

/** Search the item list and pick one. */
@Composable
fun ItemPickerDialog(data: GameData, title: String, initial: String = "", onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf(initial) }
    val results = remember(q, data) { search(data, q, 40) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(q, { q = it.take(80) }, label = { Text("Item name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(results, key = { it.id }) { it ->
                        ListItem(
                            leadingContent = { ItemIcon(it, it.id, 40.dp) },
                            headlineContent = { Text(it.n) },
                            supportingContent = { Text(it.t) },
                            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            modifier = Modifier.clickable { onPick(it.id) },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

fun search(data: GameData, q: String, limit: Int): List<GameItem> {
    val n = Matcher.norm(q)
    if (n.isEmpty()) return emptyList()
    return data.items.asSequence().filter { Matcher.norm(it.n).contains(n) }
        .sortedWith(compareBy({ !Matcher.norm(it.n).startsWith(n) }, { it.n.length }))
        .take(limit).toList()
}

fun listQ(data: GameData, m: Map<String, Int>): String = m.entries.joinToString(", ") { (id, q) -> "${fmt(q)} ${data.byId[id]?.n ?: id}" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemSheet(data: GameData, id: String, onDismiss: () -> Unit) {
    val it = data.byId[id] ?: return
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ItemIcon(it, it.id, 88.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(it.n, style = MaterialTheme.typography.headlineSmall)
                    Text(listOfNotNull(it.r, it.t).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = rarityColor(it.r))
                    Text("Stacks to ${fmt(it.s)} · ${fmt(it.v)} coins", style = MaterialTheme.typography.bodyMedium)
                }
            }
            it.rc?.let { rc ->
                Spacer(Modifier.height(14.dp))
                Text("Craft" + (if (it.q > 1) ", makes ${it.q}" else "") + if (it.b.isEmpty() || Types.IN_RAID in it.b) "" else " at", fontWeight = FontWeight.SemiBold)
                if (it.b.isNotEmpty()) Box(Modifier.padding(top = 4.dp)) { BenchLabel(data, it.b, it.bl, MaterialTheme.typography.bodyMedium, MaterialTheme.colorScheme.onSurface) }
                Box(Modifier.padding(top = 6.dp)) { TileRow(data, rc, width = 56.dp) }
            }
            if (it.t == "Stencil") Types.STENCIL_COST[it.r]?.let { n ->
                Spacer(Modifier.height(14.dp))
                Text("Painting one weapon takes", fontWeight = FontWeight.SemiBold)
                Box(Modifier.padding(top = 6.dp)) { TileRow(data, mapOf("stencil-parts" to n), width = 56.dp) }
            }
            if (it.id == "stencil-parts") {
                Spacer(Modifier.height(14.dp))
                Text("Needed to paint one weapon", fontWeight = FontWeight.SemiBold)
                Text(Types.STENCIL_COST.entries.joinToString(" · ") { (r, n) -> "$r $n" }, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(14.dp))
            Text(if (it.ry != null) "Recycles into" else "Can't be recycled", fontWeight = FontWeight.SemiBold)
            it.ry?.let { ry -> Box(Modifier.padding(top = 6.dp)) { TileRow(data, ry, width = 56.dp) } }
            MetaForgeCredit()
        }
    }
}

/** "Already learned" for a blueprint, design or stencil: then the plan suggests selling it. Nothing for other items. */
@Composable
fun LearnedRow(vm: MainViewModel, s: AppState, it: GameItem?, modifier: Modifier = Modifier) {
    if (it == null || it.t !in Types.LEARNABLE) return
    val on = Types.learned(s, it)
    InsetGroup(modifier) {
        row {
            if (it.id in s.learned) InsetRow("Already learned", subtitle = "From ARC Tracker. You can sell this one.")
            else InsetRow("Already learned", subtitle = if (on) "You can sell this one." else "Turn on if the game shows it as learned. Then the plan suggests selling it.",
                trailing = { Switch(on, { v -> vm.setLearned(it.id, v) }) }, onClick = { vm.setLearned(it.id, !on) })
        }
    }
}

/** One matcher per game data, shared by every row that needs a name lookup. */
private var cachedMatcher: Pair<GameData, Matcher>? = null
fun matcherFor(d: GameData): Matcher = cachedMatcher?.takeIf { it.first === d }?.second ?: Matcher(d.items).also { cachedMatcher = d to it }
