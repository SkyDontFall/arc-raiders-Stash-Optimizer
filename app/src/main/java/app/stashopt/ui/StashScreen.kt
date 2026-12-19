package app.stashopt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.core.*

@Composable
fun StashScreen(vm: MainViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val c by vm.computed.collectAsStateWithLifecycle()
    val d = data ?: return
    val opt = remember(d) { Optimizer(d) }
    var add by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("slots") }
    var sheet by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val res = c?.plan?.reserve ?: emptyMap()

    val ids = remember(s.inv, filter, sort, d) {
        val f = Matcher.norm(filter)
        val order = Kind.entries
        s.inv.keys.filter { f.isEmpty() || Matcher.norm(d.byId[it]?.n ?: it).contains(f) }.sortedWith(
            when (sort) {
                "name" -> compareBy { d.byId[it]?.n ?: it }
                "kind" -> compareBy<String>({ order.indexOf(Types.kind(d.byId[it])) }, { d.byId[it]?.n ?: it })
                else -> compareByDescending<String> { opt.slots(it, s.inv[it] ?: 0) }.thenBy { d.byId[it]?.n ?: it }
            }
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text("Change any number with + and −. \"Keep at least\" stops the plan from crafting, moving or selling below that amount.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(add, { add = it.take(80) }, label = { Text("Add an item: type its name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            for (it in search(d, add, 8)) ListItem(
                leadingContent = { ItemIcon(it, it.id, 40.dp) },
                headlineContent = { Text(it.n) }, supportingContent = { Text(itemFacts(it)) },
                modifier = Modifier.clickable { vm.addItem(it.id); add = "" },
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                OutlinedTextField(filter, { filter = it.take(80) }, label = { Text("Filter my items") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((k, l) in listOf("slots" to "Most slots", "name" to "A to Z", "kind" to "By kind"))
                    FilterChip(sort == k, { sort = k }, { Text(l) })
            }
        }
        if (ids.isEmpty()) item { Text(if (s.inv.isEmpty()) "No items yet. Add them above, or load your stash." else "Nothing matches.", Modifier.padding(vertical = 16.dp)) }
        items(ids, key = { it }) { id ->
            val it = d.byId[id]
            val q = s.inv[id] ?: 0
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.clickable { sheet = id }) { ItemIcon(it, id, 48.dp) }
                        Column(Modifier.weight(1f).padding(start = 10.dp).clickable { sheet = id }) {
                            Text(it?.n ?: id, fontWeight = FontWeight.SemiBold)
                            val sl = opt.slots(id, q)
                            Text("$sl slot${if (sl == 1) "" else "s"} · stacks to ${it?.s ?: 1}" + (res[id]?.let { r -> " · keeping ${fmt(r)}" } ?: ""), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilledTonalIconButton({ vm.delta(id, -1) }, Modifier.size(48.dp)) { Icon(Icons.Filled.Remove, "One less") }
                        NumberField(q, { n -> vm.setQty(id, n) }, "How many", Modifier.weight(1f))
                        FilledTonalIconButton({ vm.delta(id, 1) }, Modifier.size(48.dp)) { Icon(Icons.Filled.Add, "One more") }
                        NumberField(s.keep[id] ?: 0, { n -> vm.setKeep(id, n) }, "Keep", Modifier.weight(1f), blankZero = true)
                    }
                }
            }
        }
        item {
            if (s.inv.isNotEmpty()) OutlinedButton({ confirmClear = true }, Modifier.padding(top = 16.dp)) { Text("Empty my stash list") }
        }
    }
    sheet?.let { ItemSheet(d, it) { sheet = null } }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Empty your stash list?") },
        text = { Text("You can undo this right after.") },
        confirmButton = { TextButton({ vm.clearStash(); confirmClear = false }) { Text("Empty it") } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
    )
}
