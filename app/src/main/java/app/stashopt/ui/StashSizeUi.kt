package app.stashopt.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stashopt.core.*
import java.text.DateFormat
import java.util.Date

/** "From ARC Tracker, 19 Dec" / "Set by you, 19 Dec" / "Not set yet: using the default". */
fun stashSizeSource(s: AppState): String {
    val day = if (s.slotsAt > 0) ", " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(s.slotsAt)) else ""
    return when (s.slotsFrom) {
        StashSize.FROM_ARC -> (if (s.arcStashLevel > 0) "Stash level ${s.arcStashLevel} · " else "") + "From ARC Tracker$day"
        StashSize.FROM_YOU -> "Set by you$day. The next ARC Tracker sync that reports a size replaces it."
        else -> if (s.slots == Limits.DEFAULT_SLOTS) "Not set yet: the app is guessing ${Limits.DEFAULT_SLOTS}. Sync with ARC Tracker or pick yours below." else "Set before the app kept track of where it came from."
    }
}

/** The stash size on the Storage screen: where it came from, a level and expeditions picker, and a number box. */
@Composable
fun StashSizeCard(vm: MainViewModel, s: AppState) {
    val start = remember(s.slots, s.stashLevel, s.expeditions, s.ermal) { StashSize.pickerStart(s) }
    var level by remember(start) { mutableIntStateOf(start.first) }
    var expeditions by remember(start) { mutableIntStateOf(start.second) }
    var ermal by remember(s.ermal) { mutableIntStateOf(s.ermal) }
    // A synced size is the default: the picker sits behind "Size looks wrong?".
    var open by remember { mutableStateOf(s.slotsFrom != StashSize.FROM_ARC) }
    val total = StashSize.total(level, expeditions, ermal)
    Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${fmt(s.slots)}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(" slots", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            }
            Text(stashSizeSource(s), style = MaterialTheme.typography.bodySmall,
                color = if (s.slotsFrom == StashSize.FROM_ARC) Good else MaterialTheme.colorScheme.onSurfaceVariant)
            if (!open) { TextButton({ open = true }, contentPadding = PaddingValues(0.dp)) { Text("Edit") }; return@Column }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Text("Work it out", fontWeight = FontWeight.SemiBold)
            Text("Your stash starts at 64 slots. Each expansion level adds 24, up to level 12. Each Expedition you complete adds 12, and so does each Stash Expansion bought from Ermal.", style = MaterialTheme.typography.bodySmall)
            Stepper("Expansion level", level, 1, StashSize.MAX_LEVEL, "${StashSize.levelSlots(level)} slots") { level = it }
            Stepper("Expeditions completed", expeditions, 0, StashSize.MAX_EXPEDITIONS, "+${StashSize.expeditionSlots(expeditions)}") { expeditions = it }
            Stepper("Stash Expansions from Ermal", ermal, 0, StashSize.MAX_ERMAL, "+${StashSize.ermalSlots(ermal)}") { ermal = it }
            Text(StashSize.describe(level, expeditions, ermal), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
            if (s.slotsFrom == StashSize.FROM_ARC && total != s.slots) Text("ARC Tracker says ${fmt(s.slots)}. Pick the one that matches the game.",
                style = MaterialTheme.typography.bodySmall, color = Warn)
            Button({ vm.setStashSize(total, level, expeditions, ermal) }, enabled = total != s.slots || s.slotsFrom != StashSize.FROM_YOU || s.stashLevel != level || s.ermal != ermal,
                modifier = Modifier.padding(top = 8.dp)) { Text("Use $total slots") }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Text("Or type the number", fontWeight = FontWeight.SemiBold)
            Text("For anything the game adds later.", style = MaterialTheme.typography.bodySmall)
            var typed by remember(s.slots) { mutableStateOf(s.slots.toString()) }
            val n = typed.toIntOrNull()?.takeIf { it in Limits.MIN_SLOTS..Limits.MAX_SLOTS }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                OutlinedTextField(typed, { typed = it.filter(Char::isDigit).take(3) }, label = { Text("Slots") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    modifier = Modifier.width(120.dp))
                OutlinedButton({ n?.let { vm.setStashSize(it, null, null) } }, enabled = n != null && n != s.slots) { Text("Set") }
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int, note: String, onValue: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalIconButton({ onValue((value - 1).coerceAtLeast(min)) }, enabled = value > min) { Icon(Icons.Filled.Remove, "Fewer") }
        Text("$value", style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 36.dp).padding(horizontal = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        FilledTonalIconButton({ onValue((value + 1).coerceAtMost(max)) }, enabled = value < max) { Icon(Icons.Filled.Add, "More") }
    }
}

/** On the Plan screen when the stash is far over: the size is more likely wrong than the stash. */
@Composable
fun WrongSizePrompt(s: AppState, used: Int, onCheck: () -> Unit) {
    // A size read from the game can't be wrong in this way; a gap there is a counting problem, shown in Settings.
    if (s.slotsFrom == StashSize.FROM_ARC || !StashSize.looksWrong(used, s.slots)) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text("Is your stash size right? It's set to ${fmt(s.slots)}.", fontWeight = FontWeight.Bold)
            Text("The plan shows you ${fmt(used - s.slots)} slots over, not counting overflow. The game keeps anything past your size in overflow. " +
                "Expedition slots and higher expansion levels are easy to miss.", style = MaterialTheme.typography.bodySmall)
            Button(onCheck, Modifier.padding(top = 8.dp)) { Text("Check stash size") }
        }
    }
}
