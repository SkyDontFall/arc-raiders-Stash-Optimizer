package app.stashopt.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.security.KeyKind

const val ARC_SETTINGS_URL = "https://arctracker.io/settings"

private val SiteBg = Color(0xFF16181D)
private val SiteCard = Color(0xFF1D2026)
private val SiteText = Color(0xFFE6E4DE)
private val SiteMuted = Color(0xFF9B9890)
private val SiteYellow = Color(0xFFF2B01E)
private val Mark = Color(0xFFFF3DCB)

/**
 * Guided ARC Tracker setup: intro, app key (DEVELOPER APPS → Register app), API key (Create API key, Stash only), done.
 * [startStep] lets the status card's Fix button jump straight to the step that needs work.
 */
@Composable
fun SetupScreen(vm: MainViewModel, startStep: Int, onSkip: () -> Unit, onFinish: (String) -> Unit, openHelp: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(startStep.coerceIn(0, 3)) }
    val keys by vm.keys.collectAsStateWithLifecycle()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (step in 1..2) Text("Step $step of 2", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        when (step) {
            0 -> {
                Text("Connect ARC Tracker", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text("The app reads your stash from your ARC Tracker account. ARC Tracker asks for two keys, both made on arctracker.io in about two minutes:")
                Spacer(Modifier.height(8.dp))
                Bullet("An app key, which tells ARC Tracker that Stash Optimizer is asking.")
                Bullet("An API key, which is your permission. You tick only what the app reads: Stash, Loadout, Hideout, Quests, Projects, Blueprints and Profile. It can read them and change nothing.")
                Spacer(Modifier.height(8.dp))
                Text("Each key is shown only once, so the app helps you paste it straight away.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(16.dp))
                Button({ step = 1 }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Set up ARC Tracker") }
                TextButton(onSkip, Modifier.fillMaxWidth()) { Text("Skip, I'll paste lists instead") }
            }
            1 -> KeyStep(
                vm, KeyKind.ARC_APP, keys[KeyKind.ARC_APP]?.set == true, keys[KeyKind.ARC_APP]?.last4,
                title = "Get your app key",
                steps = listOf(
                    "Tap the button below. It opens Settings on arctracker.io (sign in if asked).",
                    "Scroll down to the Developer access box. At its bottom, tap the yellow link \"Want to build an app?\".",
                    "That link takes you to a different page called DEVELOPER APPS. Tap the yellow Register app button.",
                    "Name it \"Stash Optimizer (personal)\" and finish. Copy the key it shows: it starts with arc_k1_.",
                ),
                pictures = { DeveloperAccessPicture(highlightApp = true); Spacer(Modifier.height(8.dp)); DeveloperAppsPicture() },
                onNext = { step = 2 }, onBack = { step = 0 }, openHelp = openHelp,
            )
            2 -> KeyStep(
                vm, KeyKind.ARC_USER, keys[KeyKind.ARC_USER]?.set == true, keys[KeyKind.ARC_USER]?.last4,
                title = "Get your API key",
                steps = listOf(
                    "Tap the button below to open Settings on arctracker.io again.",
                    "In the Developer access box, tap Create API key (top right of the box).",
                    "Name it \"Stash Optimizer\" and tick Stash, Loadout, Hideout, Quests, Projects, Blueprints and Profile. Leave everything else unticked.",
                    "Copy the key it shows: it starts with arc_u1_.",
                ),
                pictures = { DeveloperAccessPicture(highlightApp = false) },
                onNext = { step = 3; vm.testArc() }, onBack = { step = 1 }, openHelp = openHelp,
            )
            else -> DoneStep(vm, onFinish = onFinish, fix = { step = it })
        }
    }
}

@Composable
private fun Bullet(t: String) = Row(Modifier.padding(vertical = 2.dp)) { Text("•  "); Text(t) }

@Composable
private fun KeyStep(
    vm: MainViewModel, kind: KeyKind, isSet: Boolean, last4: String?, title: String, steps: List<String>,
    pictures: @Composable () -> Unit, onNext: () -> Unit, onBack: () -> Unit, openHelp: () -> Unit,
) {
    val ctx = LocalContext.current
    var text by remember(kind) { mutableStateOf("") }
    var show by remember(kind) { mutableStateOf(false) }
    var err by remember(kind) { mutableStateOf<String?>(null) }
    var note by remember(kind) { mutableStateOf<String?>(null) }

    fun save() {
        val r = vm.submitKey(kind, text)
        err = r.error
        if (r.error == null) {
            text = ""; show = false
            if (r.savedAs != kind) note = r.note else { note = null; onNext() }
        }
    }

    Text(title, style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(8.dp))
    steps.forEachIndexed { i, s -> Row(Modifier.padding(vertical = 3.dp)) { Text("${i + 1}.", Modifier.width(24.dp), fontWeight = FontWeight.Bold); Text(s) } }
    Spacer(Modifier.height(10.dp))
    pictures()
    Spacer(Modifier.height(10.dp))
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, null)
            Text("  Copy it now: arctracker.io shows each key only once. If you lose it, delete it there and make a new one.", style = MaterialTheme.typography.bodySmall)
        }
    }
    Spacer(Modifier.height(10.dp))
    OutlinedButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ARC_SETTINGS_URL))) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(Icons.Filled.OpenInBrowser, null); Text("  Open arctracker.io Settings")
    }
    Spacer(Modifier.height(10.dp))
    if (isSet) Text("Saved: ends in …$last4. Paste a new one below only if you want to replace it.", color = Good, style = MaterialTheme.typography.bodySmall)
    note?.let { Text(it, color = Good, style = MaterialTheme.typography.bodySmall) }
    Button({ text = vm.clipboardText() ?: ""; if (text.isBlank()) err = "Nothing to paste. Copy the key on arctracker.io first." else save() }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Icon(Icons.Filled.ContentPaste, null); Text("  Paste key", fontSize = 18.sp)
    }
    OutlinedTextField(
        value = text, onValueChange = { text = it.take(400); err = null },
        label = { Text("…or type it here") }, singleLine = true,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide key" else "Show key") } },
        isError = err != null, supportingText = err?.let { e -> { Text(e) } },
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onBack) { Text("Back") }
        Spacer(Modifier.weight(1f))
        if (text.isNotBlank()) Button(::save) { Text("Save and continue") }
        else if (isSet) Button(onNext) { Text("Next") }
    }
    TextButton(openHelp) { Text("Where do I find this?") }
}

@Composable
private fun DoneStep(vm: MainViewModel, onFinish: (String) -> Unit, fix: (Int) -> Unit) {
    val c by vm.conn.collectAsStateWithLifecycle()
    Text("Checking your keys", style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(12.dp))
    when {
        c.testing -> Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp)); Text("  Asking ARC Tracker…") }
        c.ok == true -> {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.CheckCircle, null, tint = Good); Text("  All set", fontWeight = FontWeight.Bold) }
            Text(c.msg)
            Spacer(Modifier.height(12.dp))
            Button({ onFinish("load") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Load my stash now") }
            TextButton({ onFinish("plan") }, Modifier.fillMaxWidth()) { Text("Later") }
        }
        c.ok == false -> {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Warning, null, tint = Warn); Text("  Not working yet", fontWeight = FontWeight.Bold) }
            Text(c.msg)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ fix(1) }) { Text("Fix app key") }
                OutlinedButton({ fix(2) }) { Text("Fix API key") }
            }
            TextButton({ vm.testArc() }) { Text("Try again") }
            TextButton({ onFinish("plan") }) { Text("Finish later") }
        }
        else -> Button({ vm.testArc() }) { Text("Check now") }
    }
}

/** Simplified drawing of arctracker.io's Settings → Developer access box, with the place to tap marked. */
@Composable
fun DeveloperAccessPicture(highlightApp: Boolean) {
    SiteFrame("arctracker.io  ›  Settings") {
        Text("Developer access", color = SiteText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Column(Modifier.weight(1f)) {
                Text("API keys", color = SiteText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("Create API keys to allow third-party apps to access your data.", color = SiteMuted, fontSize = 11.sp)
            }
            Box(Modifier.border(if (!highlightApp) BorderStroke(3.dp, Mark) else BorderStroke(1.dp, SiteMuted), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text("+ Create API key", color = SiteText, fontSize = 11.sp)
            }
        }
        Text("Want to build an app?", color = SiteYellow, fontSize = 12.sp,
            modifier = Modifier.padding(top = 10.dp).then(if (highlightApp) Modifier.border(3.dp, Mark, RoundedCornerShape(4.dp)).padding(4.dp) else Modifier))
    }
    Text(if (highlightApp) "Tap the yellow \"Want to build an app?\" link at the bottom of the box." else "Tap \"Create API key\" at the top right of the box.",
        style = MaterialTheme.typography.labelSmall, color = Mark)
}

/** Simplified drawing of the DEVELOPER APPS page that "Want to build an app?" opens. */
@Composable
fun DeveloperAppsPicture() {
    SiteFrame("arctracker.io  ›  DEVELOPER APPS") {
        Text("DEVELOPER APPS", color = SiteText, fontWeight = FontWeight.Black, fontSize = 16.sp)
        Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(SiteCard, RoundedCornerShape(6.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No apps yet", color = SiteText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text("Register your first app to get an API key and start building.", color = SiteMuted, fontSize = 11.sp)
            Box(Modifier.padding(top = 8.dp).border(3.dp, Mark, RoundedCornerShape(8.dp)).padding(3.dp).background(SiteYellow, RoundedCornerShape(6.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text("+  Register app", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
        }
    }
    Text("\"Want to build an app?\" opens this separate page. Tap Register app.", style = MaterialTheme.typography.labelSmall, color = Mark)
}

@Composable
private fun SiteFrame(caption: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(SiteBg, RoundedCornerShape(10.dp)).border(1.dp, Color(0xFF2C3038), RoundedCornerShape(10.dp)).padding(12.dp)) {
        Text(caption, color = SiteMuted, fontSize = 10.sp)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

/** One-line ARC Tracker status with a Fix button, for Settings and the Load screen. */
@Composable
fun ArcStatusCard(vm: MainViewModel, onFix: (Int) -> Unit) {
    val keys by vm.keys.collectAsStateWithLifecycle()
    val c by vm.conn.collectAsStateWithLifecycle()
    val app = keys[KeyKind.ARC_APP]?.set == true
    val api = keys[KeyKind.ARC_USER]?.set == true
    val (good, line, fixStep) = when {
        !app && !api -> Triple(false, "ARC Tracker: not set up yet", 0)
        !app -> Triple(false, "ARC Tracker: app key missing", 1)
        !api -> Triple(false, "ARC Tracker: API key missing", 2)
        c.testing -> Triple(true, "ARC Tracker: checking…", -1)
        c.ok == true -> Triple(true, "ARC Tracker: both keys set, last check worked ${ago(c.at)}", -1)
        c.ok == false -> Triple(false, "ARC Tracker: last check failed. ${c.msg}", 3)
        else -> Triple(true, "ARC Tracker: both keys set, not checked yet", -2)
    }
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (good) Icons.Filled.CheckCircle else Icons.Filled.Warning, null, tint = if (good) Good else Warn)
            Text(line, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium)
            when {
                fixStep >= 0 -> Button({ onFix(fixStep) }) { Text(if (fixStep == 0) "Set up" else "Fix") }
                fixStep == -2 -> OutlinedButton({ vm.testArc() }) { Text("Check") }
            }
        }
    }
}

/** Help page: the same steps, both pictures and the link. */
@Composable
fun KeyHelpScreen() {
    val ctx = LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Where to find your ARC Tracker keys", style = MaterialTheme.typography.headlineSmall)
        Text("Both start from Settings on arctracker.io. There is no menu item for the developer pages, so follow these taps.", style = MaterialTheme.typography.bodyMedium)
        OutlinedButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ARC_SETTINGS_URL))) }, Modifier.padding(vertical = 8.dp)) { Text("Open arctracker.io Settings") }
        SectionTitle("App key (starts arc_k1_)")
        Text("Settings → scroll to Developer access → tap \"Want to build an app?\" at the bottom of the box. That opens a different page, DEVELOPER APPS. Tap Register app, name it, and copy the key.")
        Spacer(Modifier.height(8.dp)); DeveloperAccessPicture(true); Spacer(Modifier.height(8.dp)); DeveloperAppsPicture()
        SectionTitle("API key (starts arc_u1_)")
        Text("Settings → Developer access → Create API key. Tick Stash, Loadout, Hideout, Quests, Projects, Blueprints and Profile, then copy the key.")
        Spacer(Modifier.height(8.dp)); DeveloperAccessPicture(false)
        SectionTitle("Good to know")
        Bullet("Each key is shown only once. If you lose one, delete it on arctracker.io and make a new one.")
        Bullet("A key with only Stash ticked can show your stash and nothing else, even if it leaks.")
        Bullet("The app keeps both keys encrypted on this phone and never puts them in backups.")
    }
}
