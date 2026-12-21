package app.stashopt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.core.*

fun syncedAgo(at: Long): String {
    if (at <= 0) return "Not synced yet"
    val mins = ((System.currentTimeMillis() - at) / 60000).coerceAtLeast(0)
    return when { mins < 60 -> "Synced $mins min ago"; mins < 2880 -> "Synced ${mins / 60} h ago"; else -> "Synced ${mins / 1440} days ago" }
}

/** The account name under the screen title ("Main ▾"). Hidden until there is a second account. */
@Composable
fun ProfileTitle(vm: MainViewModel, title: String) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Column {
        Text(title)
        if (profiles.many) Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { vm.loadProfileSummaries(); open = true },
        ) {
            Text(profiles.activeProfile.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.Filled.ArrowDropDown, "Switch account", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
    if (open) ProfileSheet(vm) { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val list by vm.profileSummaries.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Accounts", style = MaterialTheme.typography.titleLarge)
            Text("Each account has its own stash, goals and API key. Game data is shared.", style = MaterialTheme.typography.bodySmall)
            val rows = list.ifEmpty { profiles.profiles.map { ProfileSummary(it.id, it.name, 0, 0, 0, it.id == profiles.active) } }
            InsetGroup(Modifier.padding(top = 4.dp)) {
                for (p in rows) row {
                    InsetRow(p.name, subtitle = if (p.slots > 0) "${fmt(p.used)} of ${fmt(p.slots)} slots · ${syncedAgo(p.lastSync)}" else syncedAgo(p.lastSync),
                        trailing = { if (p.active) Icon(Icons.Filled.Check, "Open now", tint = MaterialTheme.colorScheme.primary) },
                        onClick = { vm.switchProfile(p.id); onDismiss() })
                }
                if (profiles.profiles.size < Profiles.MAX) row { InsetRow("Add account", icon = Icons.Filled.PersonAdd, onClick = { adding = true }) }
            }
        }
    }
    if (adding) AddProfileDialog(vm) { adding = false; onDismiss() }
}

/** Add account: a name and that account's ARC Tracker API key, then a first sync. */
@Composable
fun AddProfileDialog(vm: MainViewModel, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Add a game account") },
        text = {
            Column {
                Text("Make an API key for the other account on arctracker.io while signed in to it (Settings, Developer access, Create API key, with Stash ticked). The app key you already saved is shared.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it.take(Profiles.MAX_NAME); err = null }, label = { Text("Name, such as Alt") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(key, { key = it.take(300); err = null }, label = { Text("API key (optional, starts arc_u1_)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton({ err = vm.addProfile(name, key); if (err == null) onDone() }) { Text(if (key.isBlank()) "Add" else "Add and sync") } },
        dismissButton = { TextButton(onDone) { Text("Cancel") } },
    )
}

/** Settings → Accounts: add, rename, remove, switch. */
@Composable
fun AccountsSection(vm: MainViewModel) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val list by vm.profileSummaries.collectAsStateWithLifecycle()
    LaunchedEffect(profiles) { vm.loadProfileSummaries() }
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Profile?>(null) }
    var removing by remember { mutableStateOf<Profile?>(null) }
    InsetGroup(header = "Accounts", footer = if (profiles.many) "Switch accounts from the name under the title on any screen." else "Have more than one game account? Add each one to keep its stash apart.") {
        for (p in profiles.profiles) row {
            val sum = list.firstOrNull { it.id == p.id }
            val active = p.id == profiles.active
            var menu by remember { mutableStateOf(false) }
            InsetRow(p.name, subtitle = listOfNotNull(if (active) "Open now" else null, sum?.let { "${fmt(it.used)} of ${fmt(it.slots)} slots · ${syncedAgo(it.lastSync)}" }).joinToString(" · "),
                trailing = {
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Filled.MoreHoriz, "More for ${p.name}") }
                        DropdownMenu(menu, { menu = false }) {
                            if (!active) DropdownMenuItem({ Text("Open") }, { menu = false; vm.switchProfile(p.id) })
                            DropdownMenuItem({ Text("Rename") }, { menu = false; renaming = p })
                            if (profiles.many) DropdownMenuItem({ Text("Remove", color = MaterialTheme.colorScheme.error) }, { menu = false; removing = p })
                        }
                    }
                },
                onClick = if (active) null else ({ vm.switchProfile(p.id) }))
        }
        if (profiles.profiles.size < Profiles.MAX) row { InsetRow("Add account", icon = Icons.Filled.PersonAdd, onClick = { adding = true }) }
    }
    if (adding) AddProfileDialog(vm) { adding = false }
    renaming?.let { p ->
        var name by remember(p.id) { mutableStateOf(p.name) }
        var err by remember(p.id) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename account") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it.take(Profiles.MAX_NAME); err = null }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton({ err = vm.renameProfile(p.id, name); if (err == null) renaming = null }) { Text("Save") } },
            dismissButton = { TextButton({ renaming = null }) { Text("Cancel") } },
        )
    }
    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${p.name}?") },
            text = { Text("This deletes its stash list, goals and choices from this phone, and its ARC Tracker API key. It can't be undone, though a backup can bring it back (without the key).") },
            confirmButton = { TextButton({ vm.removeProfile(p.id); removing = null }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
        )
    }
}
