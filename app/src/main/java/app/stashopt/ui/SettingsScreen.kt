package app.stashopt.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FileDownload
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
    val bg = vm.bgSync.collectAsStateWithLifecycle().value ?: UiPrefs.BgSync()
    val locked by vm.keysUnreadable.collectAsStateWithLifecycle()
    val preview by vm.restorePreview.collectAsStateWithLifecycle()

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportBackup) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::readBackup) }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (locked) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("A saved key can't be unlocked", fontWeight = FontWeight.Bold)
                Text("This can pass: close the app and open it again. If this message comes back (after moving to a new phone or changing the screen lock it can), enter the key again below. If the phone's key storage has to start over then, you need to enter your other keys again too.")
                TextButton(vm::hideKeyWarning) { Text("OK") }
            }
        }
        AppearanceSection()
        SuggestionsSection(vm)
        HelpSection(openKeys = openHelp)
        GroupHeader("ARC Tracker")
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

        GroupHeader("MetaForge (optional)")
        KeyCard(vm, KeyKind.METAFORGE, "Optional: metaforge.app → your profile page. Only raises the request limit.", keys[KeyKind.METAFORGE], tests[KeyKind.METAFORGE])

        GroupHeader("Game data")
        GameDataStatusCard(vm)
        MetaForgeCredit()
        val uri = androidx.compose.ui.platform.LocalUriHandler.current
        TextButton({ uri.openUri("https://raider-tools.app/outpost/storage/") }) { Text("Furniture item lists: raider-tools.app") }

        UsedCountGap(vm)

        InsetGroup(header = "Background sync", footer = "Background sync replaces the stash list with what ARC Tracker has, leaving out items it can't match." +
            (if (profiles.many) " It syncs every account that has an API key." else "")) {
            row { InsetRow("Sync every 6 hours", subtitle = "Your stash from ARC Tracker", trailing = { Switch(bg.on, { vm.setBgSync(it, bg.unmetered) }) }, onClick = { vm.setBgSync(!bg.on, bg.unmetered) }) }
            row { InsetRow("Only on Wi-Fi", subtitle = "Unmetered networks", trailing = { Switch(bg.unmetered, { vm.setBgSync(bg.on, it) }, enabled = bg.on) },
                onClick = if (bg.on) ({ vm.setBgSync(bg.on, !bg.unmetered) }) else null) }
        }

        InsetGroup(header = "Backup", footer = "Saves every account's stash, goals, furniture and choices to a file you pick. Keys are never included.") {
            row { InsetRow("Back up", icon = androidx.compose.material.icons.Icons.Filled.FileUpload, onClick = { exportLauncher.launch("stash-optimizer-backup.json") }) }
            row(IconInset) { InsetRow("Restore from a file", icon = androidx.compose.material.icons.Icons.Filled.FileDownload, onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) }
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
                    "\n\nThis replaces every account in the app now, and can't be undone. An API key is kept only when its account has the same name in the backup; you'll need to add keys for the others.")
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
            Text(if (info?.set == true) "Saved: ends in …${info.last4}" else if (info?.unreadable == true) "Saved, but can't be unlocked" else "Not set", color = if (info?.set == true) Good else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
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
                if (info?.set == true || info?.unreadable == true) TextButton({ vm.clearKey(kind) }) { Text("Remove") }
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

/**
 * Settings → Appearance. Folded, one row shows the theme in use. Open: a Light | Dark | Automatic
 * segmented control; Light or Dark show that mode's theme swatches; Automatic shows a Day theme and
 * a Night theme row, each opening a sheet of swatches, and says which one is showing now.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceSection() {
    val prefs = UiPrefs.get(androidx.compose.ui.platform.LocalContext.current)
    val a by prefs.appearance.collectAsState()
    val (open, toggle) = rememberSectionOpen("settings.appearance", default = false)
    val now = currentTheme(a)
    val night = isNight(a)
    var picking by remember { mutableStateOf<Boolean?>(null) } // true = night theme sheet, false = day theme sheet
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "appearance")
    InsetGroup(header = "Appearance", footer = if (open && a.mode == UiPrefs.Mode.AUTO) "Showing the ${if (night) "night" else "day"} theme now, ${now.label}, because your phone is in ${if (night) "dark" else "light"} mode." else null) {
        row {
            InsetRow("Theme", subtitle = if (a.mode == UiPrefs.Mode.AUTO) "Automatic · ${a.lightTheme.label} by day, ${a.darkTheme.label} at night" else "${a.mode.label} · ${now.label}",
                trailing = { Icon(androidx.compose.material.icons.Icons.Filled.ExpandMore, if (open) "Hide themes" else "Show themes", Modifier.rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                onClick = toggle)
        }
        if (open) {
            row {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    UiPrefs.Mode.entries.forEachIndexed { i, m ->
                        SegmentedButton(a.mode == m, { prefs.setAppearance(a.copy(mode = m)) }, SegmentedButtonDefaults.itemShape(i, UiPrefs.Mode.entries.size), icon = {}) { Text(m.label) }
                    }
                }
            }
            when (a.mode) {
                UiPrefs.Mode.LIGHT -> row { SwatchRow(themesFor(night = false), a.lightTheme, night = false) { prefs.setAppearance(a.copy(lightTheme = it)) } }
                UiPrefs.Mode.DARK -> row { SwatchRow(themesFor(night = true), a.darkTheme, night = true) { prefs.setAppearance(a.copy(darkTheme = it)) } }
                UiPrefs.Mode.AUTO -> {
                    row { InsetRow("Day theme", value = a.lightTheme.label, chevron = true, onClick = { picking = false }) }
                    row { InsetRow("Night theme", value = a.darkTheme.label, chevron = true, onClick = { picking = true }) }
                }
            }
        }
    }
    picking?.let { forNight ->
        ModalBottomSheet(onDismissRequest = { picking = null }) {
            Column(Modifier.padding(bottom = 24.dp)) {
                Text(if (forNight) "Night theme" else "Day theme", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
                Text(if (forNight) "Used when your phone is in dark mode." else "Used when your phone is in light mode.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                SwatchRow(themesFor(forNight), if (forNight) a.darkTheme else a.lightTheme, forNight) {
                    prefs.setAppearance(if (forNight) a.copy(darkTheme = it) else a.copy(lightTheme = it)); picking = null
                }
            }
        }
    }
}

/** A mode's themes, Material You once, and only on Android 12 and later. */
private fun themesFor(night: Boolean): List<AppTheme> = (if (night) AppTheme.darkOnes else AppTheme.lightOnes).filter { it != AppTheme.MATERIAL_YOU || hasMaterialYou }

/** Round theme swatches with names under them; the chosen one has a ring. Scrolls sideways. */
@Composable
private fun SwatchRow(themes: List<AppTheme>, chosen: AppTheme, night: Boolean, pick: (AppTheme) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (t in themes) {
            val sc = if (t == AppTheme.MATERIAL_YOU && hasMaterialYou) (if (night) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)) else schemeFor(t)
            val sel = t == chosen
            Column(Modifier.width(72.dp).clip(MaterialTheme.shapes.small).clickable { pick(t) }.padding(vertical = 4.dp)
                .semantics { selected = sel; contentDescription = t.label + ", " + t.note }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(52.dp).border(2.dp, if (sel) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent, CircleShape).padding(4.dp)
                    .clip(CircleShape).background(sc.background).border(0.5.dp, LocalLook.current.hairline, CircleShape), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(sc.primary))
                }
                Text(t.label, style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** Settings → Suggestions: hidden steps and always-kept items, each opening its sheet. */
@Composable
private fun SuggestionsSection(vm: MainViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val d = data ?: return
    var open by remember { mutableStateOf<String?>(null) }
    InsetGroup(header = "Suggestions", footer = "Steps you hid and items you always keep. Open one to bring them back.") {
        row { InsetRow("Hidden steps", value = "${s.never.size}", chevron = true, onClick = { open = HIDDEN }) }
        row { InsetRow("Always kept", value = "${s.keep.count { it.value > 0 }}", chevron = true, onClick = { open = KEPT }) }
    }
    open?.let { SuggestionSheet(vm, d, s, it) { open = null } }
}

/** Settings → Help: replay the intro, show the tips again, find your keys. */
@Composable
private fun HelpSection(openKeys: () -> Unit) {
    val prefs = UiPrefs.get(androidx.compose.ui.platform.LocalContext.current)
    InsetGroup(header = "Help", footer = "Every screen has an (i) button at the top with what each part does.") {
        row { InsetRow("Replay the intro", onClick = { prefs.replayIntro() }) }
        row { InsetRow("Show the screen tips again", onClick = { prefs.resetTips() }) }
        row { InsetRow("Where do I find my ARC Tracker keys?", chevron = true, onClick = openKeys) }
    }
}
