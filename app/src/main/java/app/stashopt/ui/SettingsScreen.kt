package app.stashopt.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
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
    val s by vm.state.collectAsStateWithLifecycle()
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
        AppearanceSection()
        SuggestionsSection(vm)
        HelpSection(openKeys = openHelp)
        SectionTitle("ARC Tracker")
        val profiles by vm.profiles.collectAsStateWithLifecycle()
        if (profiles.many) Text("Showing the keys for ${profiles.activeProfile.name}. The app key is shared; each account has its own API key.", style = MaterialTheme.typography.bodySmall)
        ArcStatusCard(vm, onFix = fix)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ fix(1) }) { Text("Guided setup") }
            TextButton(openHelp) { Text("Where do I find my keys?") }
        }
        Text("Keys are encrypted with the phone's secure key storage, shown only as their last 4 characters, and never included in backups.", style = MaterialTheme.typography.bodySmall)
        KeyCard(vm, KeyKind.ARC_APP, "Made on arctracker.io: Settings → Developer access → \"Want to build an app?\" opens the DEVELOPER APPS page → Register app. Starts arc_k1_.", keys[KeyKind.ARC_APP], null)
        KeyCard(vm, KeyKind.ARC_USER, "Made on arctracker.io: Settings → Developer access → Create API key, with only Stash ticked. Starts arc_u1_.", keys[KeyKind.ARC_USER], null)
        AccountsSection(vm)

        SectionTitle("MetaForge (optional)")
        KeyCard(vm, KeyKind.METAFORGE, "Optional: metaforge.app → your profile page. Only raises the request limit.", keys[KeyKind.METAFORGE], tests[KeyKind.METAFORGE])

        SectionTitle("Game data")
        GameDataStatusCard(vm)
        MetaForgeCredit()

        UsedCountGap(vm)

        SectionTitle("Background sync")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sync my stash from ARC Tracker every 6 hours", Modifier.weight(1f))
            Switch(s.bgSync, { vm.setBgSync(it, s.bgUnmetered) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Only on Wi-Fi (unmetered networks)", Modifier.weight(1f))
            Switch(s.bgUnmetered, { vm.setBgSync(s.bgSync, it) }, enabled = s.bgSync)
        }
        Text("Background sync replaces the stash list with what ARC Tracker has, leaving out items it can't match." +
            (if (profiles.many) " It syncs every account that has an API key." else ""), style = MaterialTheme.typography.bodySmall)

        SectionTitle("Backup")
        Text("Saves every account's stash, goals, furniture and choices to a file you pick. Keys are never included.", style = MaterialTheme.typography.bodySmall)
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
                val saved = "Saved ${if (p.savedAt > 0) DateFormat.getDateTimeInstance().format(Date(p.savedAt)) else "at an unknown time"}.\n"
                Text(if (p.profiles.isEmpty()) saved +
                    "${p.state.inv.size} item types in the stash, ${p.state.goals.size} goals ticked, ${p.state.furn.size} furniture pieces, stash size ${p.state.slots}.\n\n" +
                    "This replaces what's in the open account now. You can undo it right after."
                else saved + p.profiles.joinToString("\n") { "${it.name}: ${it.state.inv.size} item types, stash size ${it.state.slots}" } +
                    "\n\nThis replaces every account in the app now, and can't be undone. API keys of accounts in the backup are kept; you'll need to add keys for any new ones.")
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

/** When the app's own used-slot count and ARC Tracker's are far apart, show both. */
@Composable
private fun UsedCountGap(vm: MainViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val c by vm.computed.collectAsStateWithLifecycle()
    val p = c?.plan ?: return
    if (!app.stashopt.core.StashSize.countsDiffer(s, p.before)) return
    SectionTitle("Used slots")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("ARC Tracker counts ${fmt(s.arcUsed)} slots in use; the app counts ${fmt(p.before)}.", fontWeight = FontWeight.SemiBold)
            Text(if (s.arcUsed > p.before) "Usually some items weren't matched to game data, so the app left them out. The Plan uses ARC Tracker's number. Updating game data and syncing again often closes the gap."
                else "Usually a stack size changed in a patch. The Plan uses ARC Tracker's number. Updating game data often closes the gap.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Settings → Appearance: the theme, applied at once, with Follow system pairing a light and a dark theme. */
@Composable
private fun AppearanceSection() {
    val prefs = UiPrefs.get(androidx.compose.ui.platform.LocalContext.current)
    val a by prefs.appearance.collectAsState()
    SectionTitle("Appearance")
    AppCard {
        Column(Modifier.padding(vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Follow system")
                    Text("Light theme by day, dark theme at night", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(a.followSystem, { prefs.setAppearance(a.copy(followSystem = it)) })
            }
            HorizontalDivider(color = LocalLook.current.hairline)
            if (!a.followSystem) for (t in AppTheme.entries) ThemeRow(t, t == a.theme) { prefs.setAppearance(a.copy(theme = t)) }
            else {
                Text("Light", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                for (t in AppTheme.lightOnes) ThemeRow(t, t == a.lightTheme) { prefs.setAppearance(a.copy(lightTheme = t)) }
                Text("Dark", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                for (t in AppTheme.darkOnes) ThemeRow(t, t == a.darkTheme) { prefs.setAppearance(a.copy(darkTheme = t)) }
            }
        }
    }
}

@Composable
private fun ThemeRow(t: AppTheme, chosen: Boolean, pick: () -> Unit) {
    val sc = schemeFor(t)
    Row(Modifier.fillMaxWidth().clickable(onClick = pick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape).background(sc.background)
            .border(1.dp, LocalLook.current.hairline, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(14.dp).clip(androidx.compose.foundation.shape.CircleShape).background(sc.primary))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(t.label)
            Text(t.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RadioButton(chosen, pick)
    }
}

/** Settings → Suggestions: hidden steps and always-kept items, each opening its sheet. */
@Composable
private fun SuggestionsSection(vm: MainViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val d = data ?: return
    var open by remember { mutableStateOf<String?>(null) }
    SectionTitle("Suggestions")
    AppCard {
        Column {
            ListItem(headlineContent = { Text("Hidden steps") }, trailingContent = { Text("${s.never.size}") }, modifier = Modifier.clickable { open = HIDDEN })
            ListItem(headlineContent = { Text("Always kept") }, trailingContent = { Text("${s.keep.count { it.value > 0 }}") }, modifier = Modifier.clickable { open = KEPT })
        }
    }
    open?.let { SuggestionSheet(vm, d, s, it) { open = null } }
}

/** Settings → Help: replay the intro, show the tips again, find your keys. */
@Composable
private fun HelpSection(openKeys: () -> Unit) {
    val prefs = UiPrefs.get(androidx.compose.ui.platform.LocalContext.current)
    SectionTitle("Help")
    AppCard {
        Column {
            ListItem(headlineContent = { Text("Replay the intro") }, modifier = Modifier.clickable { prefs.replayIntro() })
            ListItem(headlineContent = { Text("Show the screen tips again") }, modifier = Modifier.clickable { prefs.resetTips() })
            ListItem(headlineContent = { Text("Where do I find my ARC Tracker keys?") }, modifier = Modifier.clickable(onClick = openKeys))
        }
    }
    Text("Every screen has an (i) button at the top with what each part does.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}
