package app.stashopt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.stashopt.core.AppState
import app.stashopt.core.GameData

const val HIDDEN = "hidden"
const val KEPT = "kept"

/** "2 hidden steps" and "3 items always kept": quiet rows that open the sheet to bring them back. Absent when there are none. */
@Composable
fun SuggestionRows(s: AppState, modifier: Modifier = Modifier, open: (String) -> Unit) {
    val hidden = s.never.size
    val kept = s.keep.count { it.value > 0 }
    if (hidden == 0 && kept == 0) return
    Column(modifier) {
        if (hidden > 0) QuietRow(Icons.Filled.VisibilityOff, "$hidden hidden step${if (hidden == 1) "" else "s"}") { open(HIDDEN) }
        if (kept > 0) QuietRow(Icons.Filled.Lock, "$kept item${if (kept == 1) "" else "s"} always kept") { open(KEPT) }
    }
}

@Composable
private fun QuietRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onClick).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 10.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Hidden steps or Always kept: each with its way back, and one button for all. Opened from Today, All steps and Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuggestionSheet(vm: MainViewModel, d: GameData, s: AppState, which: String, onDismiss: () -> Unit) {
    val hidden = which == HIDDEN
    val ids = if (hidden) s.never.sortedBy { d.byId[it]?.n ?: it } else s.keep.filterValues { it > 0 }.keys.sortedBy { d.byId[it]?.n ?: it }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (hidden) "Hidden steps" else "Always kept", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (ids.isNotEmpty()) TextButton({ if (hidden) vm.unneverAll() else vm.stopKeepingAll(); onDismiss() }) { Text(if (hidden) "Restore all" else "Stop keeping all") }
            }
            Text(
                if (hidden) "The plan doesn't suggest crafting, selling or handing in these. They stay hidden until you restore them."
                else "The plan never crafts, moves or sells these below the amount shown. They stay kept until you stop keeping them.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp),
            )
            if (ids.isEmpty()) Text(if (hidden) "No hidden steps." else "Nothing is always kept.", Modifier.padding(vertical = 16.dp))
            if (ids.isNotEmpty()) InsetSurface { LazyColumn(Modifier.heightIn(max = 480.dp)) {
                itemsIndexed(ids, key = { _, it -> it }) { i, id ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), thickness = 0.5.dp, color = LocalLook.current.hairline)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ItemIcon(d.byId[id], id, 40.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(d.byId[id]?.n ?: id, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                            Text(if (hidden) "Have ${fmt(s.inv[id] ?: 0)}" else "Keeping ${fmt(s.keep[id] ?: 0)} · have ${fmt(s.inv[id] ?: 0)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton({ if (hidden) vm.unnever(id) else vm.stopKeeping(id) }) { Text(if (hidden) "Restore" else "Stop keeping") }
                    }
                }
            } }
        }
    }
}
