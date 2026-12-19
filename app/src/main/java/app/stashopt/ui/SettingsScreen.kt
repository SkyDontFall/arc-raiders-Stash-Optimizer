package app.stashopt.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.BuildConfig
import app.stashopt.security.KeyKind
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(vm: MainViewModel, openDebug: () -> Unit, fix: (Int) -> Unit, openHelp: () -> Unit) {
    val keys by vm.keys.collectAsStateWithLifecycle()
    val tests by vm.keyTest.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val reset by vm.keysWereReset.collectAsStateWithLifecycle()
    val preview by vm.restorePreview.collectAsStateWithLifecycle()

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportBackup) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::readBackup) }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (reset) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Please enter your keys again", fontWeight = FontWeight.Bold)
                Text("Your saved keys couldn't be unlocked on this phone (this happens after moving to a new phone or changing the screen lock), so they were removed.")
                TextButton(vm::ackKeysReset) { Text("OK") }
            }
        }
        Text("ARC Tracker", style = MaterialTheme.typography.titleLarge)
        ArcStatusCard(vm, onFix = fix)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ fix(1) }) { Text("Guided setup") }
            TextButton(openHelp) { Text("Where do I find my keys?") }
        }
        Text("Keys are encrypted with the phone's secure key storage, shown only as their last 4 characters, and never included in backups.", style = MaterialTheme.typography.bodySmall)
        KeyCard(vm, KeyKind.ARC_APP, "Made on arctracker.io: Settings → Developer access → \"Want to build an app?\" opens the DEVELOPER APPS page → Register app. Starts arc_k1_.", keys[KeyKind.ARC_APP], null)
        KeyCard(vm, KeyKind.ARC_USER, "Made on arctracker.io: Settings → Developer access → Create API key, with only Stash ticked. Starts arc_u1_.", keys[KeyKind.ARC_USER], null)
        SectionTitle("MetaForge (optional)")
        KeyCard(vm, KeyKind.METAFORGE, "Optional: metaforge.app → your profile page. Only raises the request limit.", keys[KeyKind.METAFORGE], tests[KeyKind.METAFORGE])

        SectionTitle("Game data")
        val d = data
        val fmtDate = { t: Long -> if (t > 0) DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t)) else "unknown" }
        Text("Items, recipes, recycling and quests: MetaForge, updated ${fmtDate(d?.metaforgeAt ?: 0)} (${d?.items?.size ?: 0} items).", style = MaterialTheme.typography.bodyMedium)
        Text("Workshop and project costs: community data file, fixed at version ${d?.communitySha?.take(7) ?: "?"}. It only changes when the app is updated, so nobody can change it remotely.", style = MaterialTheme.typography.bodySmall)
        Text("The app refreshes MetaForge data once a week by itself.", style = MaterialTheme.typography.bodySmall)
        Button(vm::refreshData, enabled = busy == null, modifier = Modifier.padding(top = 8.dp)) { Text("Refresh game data now") }
        MetaForgeCredit()

        SectionTitle("Background sync")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sync my stash from ARC Tracker every 6 hours", Modifier.weight(1f))
            Switch(s.bgSync, { vm.setBgSync(it, s.bgUnmetered) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Only on Wi-Fi (unmetered networks)", Modifier.weight(1f))
            Switch(s.bgUnmetered, { vm.setBgSync(s.bgSync, it) }, enabled = s.bgSync)
        }
        Text("Background sync replaces the stash list with what ARC Tracker has, leaving out items it can't match.", style = MaterialTheme.typography.bodySmall)

        SectionTitle("Backup")
        Text("Saves your stash, goals, furniture and choices to a file you pick. Keys are never included.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            Button({ exportLauncher.launch("stash-optimizer-backup.json") }) { Text("Back up") }
            OutlinedButton({ importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Restore") }
        }
        if (BuildConfig.DEBUG) TextButton(openDebug, Modifier.padding(top = 16.dp)) { Text("Debug: raw responses") }
        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 16.dp))
    }

    preview?.let { p ->
        AlertDialog(
            onDismissRequest = vm::cancelRestore,
            title = { Text("Restore this backup?") },
            text = {
                Text("Saved ${if (p.savedAt > 0) DateFormat.getDateTimeInstance().format(Date(p.savedAt)) else "at an unknown time"}.\n" +
                    "${p.state.inv.size} item types in the stash, ${p.state.goals.size} goals ticked, ${p.state.furn.size} furniture pieces, stash size ${p.state.slots}.\n\n" +
                    "This replaces what's in the app now. You can undo it right after.")
            },
            confirmButton = { TextButton(vm::confirmRestore) { Text("Restore") } },
            dismissButton = { TextButton(vm::cancelRestore) { Text("Cancel") } },
        )
    }
}

@Composable
private fun KeyCard(vm: MainViewModel, kind: KeyKind, help: String, info: app.stashopt.security.KeyInfo?, test: String?) {
    var text by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(kind.label, fontWeight = FontWeight.SemiBold)
            Text(if (info?.set == true) "Saved: ends in …${info.last4}" else "Not set", color = if (info?.set == true) Good else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Text(help, style = MaterialTheme.typography.bodySmall)
            // Password field: no suggestions, no autocorrect, hidden unless shown (security review finding 6).
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(300); err = null },
                label = { Text(if (info?.set == true) "Paste a new key to replace it" else "Paste the key") },
                singleLine = true,
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide key" else "Show key") } },
                isError = err != null,
                supportingText = err?.let { e -> { Text(e) } },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ if (text.isBlank()) text = vm.clipboardText() ?: ""; err = vm.saveKey(kind, text); if (err == null) { text = ""; show = false } }) { Text(if (text.isBlank()) "Paste" else "Save") }
                if (kind == KeyKind.METAFORGE) OutlinedButton({ vm.testKey(kind) }) { Text("Test") }
                if (info?.set == true) TextButton({ vm.clearKey(kind) }) { Text("Remove") }
            }
            test?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** Debug builds only: raw response bodies, never request headers. */
@Composable
fun DebugScreen(vm: MainViewModel) {
    val raw by vm.debugRaw.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadDebug() }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (raw.isEmpty()) CircularProgressIndicator()
        for ((k, v) in raw) {
            Text(k, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Text(v, style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
        }
    }
}
