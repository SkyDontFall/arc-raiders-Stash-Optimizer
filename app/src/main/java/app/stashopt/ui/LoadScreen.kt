package app.stashopt.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.security.KeyKind

@Composable
fun LoadScreen(vm: MainViewModel, go: (String) -> Unit, fix: (Int) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()
    val keys by vm.keys.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val d = data ?: return
    var paste by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf<String?>(null) }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        val r = review
        if (r != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Check what was found", style = MaterialTheme.typography.titleLarge)
                    Text("${r.rows.size} items from ${r.source}" + (r.capacity?.let { ", stash size $it" } ?: "") + (r.used?.let { ", $it slots in use" } ?: "") +
                        if (r.unmatched > 0) ". ${r.unmatched} couldn't be matched: pick the right item, or they'll be left out." else ".",
                        style = MaterialTheme.typography.bodySmall)
                    if (r.source == "ARC Tracker" && r.capacity == null) Text("ARC Tracker didn't say how big your stash is, so the size you set on the Storage screen is kept.", style = MaterialTheme.typography.bodySmall, color = Warn)
                    if (r.unmatched > 0) DataMissingNote(vm, "New items may be missing from your game data. Update game data and the app will try to match these again.")
                    for (row in r.rows.sortedBy { it.matched != null }) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        ItemIcon(row.matched?.let { d.byId[it] }, row.matched ?: row.label, 36.dp)
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(row.label, fontWeight = if (row.matched == null) FontWeight.Bold else FontWeight.Normal, color = if (row.matched == null) Warn else MaterialTheme.colorScheme.onSurface)
                            if (row.matched == null) Text("Not matched", style = MaterialTheme.typography.bodySmall, color = Warn)
                            else if (d.byId[row.matched]?.n?.equals(row.label, true) == false) Text("→ ${d.byId[row.matched]?.n}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(fmt(row.qty), Modifier.padding(horizontal = 8.dp))
                        TextButton({ picking = row.key }) { Text(if (row.matched == null) "Pick" else "Change") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button({ vm.applyReview(true) }, Modifier.fillMaxWidth()) { Text("Replace my stash with this") }
                    OutlinedButton({ vm.applyReview(false) }, Modifier.fillMaxWidth()) { Text("Add to my stash") }
                    TextButton({ vm.cancelReview() }, Modifier.fillMaxWidth()) { Text("Cancel") }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        Text("From ARC Tracker", style = MaterialTheme.typography.titleLarge)
        Text("Loads the stash the ARC Tracker app last read from your game, and your stash size. You check the list before anything changes.", style = MaterialTheme.typography.bodySmall)
        val ready = keys[KeyKind.ARC_APP]?.set == true && keys[KeyKind.ARC_USER]?.set == true
        if (ready) Button({ vm.sync() }, enabled = busy == null, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Sync from ARC Tracker") }
        ArcStatusCard(vm, onFix = fix)
        GameDataStatusLine(vm)
        Text("Last synced ${ago(s.lastSync)}.", style = MaterialTheme.typography.bodySmall)

        SectionTitle("Paste a list")
        Text("One item per line, like \"Metal Parts 87\", \"87 x Metal Parts\" or \"Metal Parts: 87\". A JSON list works too.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(paste, { paste = it.take(200_000) }, label = { Text("Your list") }, minLines = 5, modifier = Modifier.fillMaxWidth())
        Button({ vm.checkPaste(paste) }, enabled = paste.isNotBlank(), modifier = Modifier.padding(top = 8.dp)) { Text("Check this list") }
    }
    picking?.let { key ->
        val label = review?.rows?.firstOrNull { it.key == key }?.label ?: ""
        ItemPickerDialog(d, "Which item is \"$label\"?", initial = label.split(' ').firstOrNull() ?: "", onPick = { vm.pickMatch(key, it); picking = null }, onDismiss = { picking = null })
    }
}
