package app.stashopt.ui

import android.app.Activity
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import app.stashopt.core.PlayerLevel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.stashopt.BuildConfig
import app.stashopt.core.AppState

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val TABS = listOf(
    Tab("today", "Today", Icons.Filled.WbSunny),
    Tab("stash", "Stash", Icons.Filled.Inventory2),
    Tab("goals", "Goals", Icons.Filled.Star),
    Tab("outpost", "Outpost", Icons.Filled.Cottage),
)
private val TAB_ROUTES = TABS.map { it.route }.toSet()
/** Old links (widget, saved intents) still land on the right tab. */
private val OLD = mapOf("plan" to "today", "storage" to "outpost", "load" to "stash")

private val OVERLAYS = mapOf("settings" to "Settings", "debug" to "Raw responses", "keyhelp" to "Finding your keys", "load" to "Load your stash")

/**
 * Switches to a tab the way the bottom bar does, so a tab never ends up stacked on top of another
 * (the 1.5 Plan-tab bug). Tapping the tab you are on pops it back to its root.
 */
fun NavController.switchTab(route: String) {
    val r = OLD[route] ?: route
    if (currentDestination?.route == r) { popBackStack(r, inclusive = false); return }
    navigate(r) { popUpTo(graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }
}

/** In-screen links: tabs switch, everything else opens as an overlay with a back arrow. */
fun NavController.go(dest: String) = if ((OLD[dest] ?: dest) in TAB_ROUTES) switchTab(dest) else navigate(dest)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(firstLaunch: Boolean, requestedTab: MutableState<String?>, vm: MainViewModel = viewModel()) {
    val ctx = LocalContext.current
    val prefs = UiPrefs.get(ctx)
    val introDone by prefs.introDone.collectAsState()
    if (!introDone) { IntroScreen { prefs.finishIntro() }; return }

    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val snack = remember { SnackbarHostState() }
    val busy by vm.busy.collectAsStateWithLifecycle()
    var help by remember { mutableStateOf<String?>(null) }
    var avatar by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.msgs.collect { m ->
            val r = snack.showSnackbar(m.text, actionLabel = if (m.undo) "Undo" else null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.undo()
        }
    }
    LaunchedEffect(requestedTab.value) {
        val t = requestedTab.value ?: return@LaunchedEffect
        if ((OLD[t] ?: t) in TAB_ROUTES) nav.switchTab(t)
        requestedTab.value = null
    }
    ShakeToUndo { vm.undo() }

    // FLAG_SECURE on the Settings screen: no screenshots, blank in Recents (security review finding 6).
    val activity = ctx as? Activity
    DisposableEffect(route) {
        if (route == "settings" || route?.startsWith("setup") == true) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { }
    }
    val isTab = route in TAB_ROUTES
    val back: () -> Unit = { if (!nav.popBackStack()) nav.navigate("today") { popUpTo(nav.graph.id) { inclusive = true } } }

    Scaffold(
        topBar = {
            if (isTab) LargeTitleBar(TABS.first { it.route == route }.label, vm, onHelp = { help = route }, onAvatar = { vm.loadProfileSummaries(); avatar = true })
            else TopAppBar(
                title = { Text(OVERLAYS[route] ?: if (route?.startsWith("setup") == true) "Connect ARC Tracker" else "") },
                navigationIcon = { IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (isTab) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                for (t in TABS) NavigationBarItem(
                    selected = route == t.route,
                    onClick = { nav.switchTab(t.route) },
                    icon = { Icon(t.icon, null) },
                    label = { Text(t.label) },
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                )
            }
        },
        snackbarHost = { SnackbarHost(snack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            GameDataBanner(vm)
            if (busy != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(busy!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            val go: (String) -> Unit = { nav.go(it) }
            NavHost(nav, startDestination = if (firstLaunch) "setup?step=0" else "today", modifier = Modifier.weight(1f)) {
                composable("today") { TodayScreen(vm, go, openHelp = { help = "today" }) }
                composable("stash") { StashScreen(vm, go, openHelp = { help = it }) }
                composable("goals") { GoalsScreen(vm, openHelp = { help = "goals" }) }
                composable("outpost") { OutpostScreen(vm, openHelp = { help = "outpost" }) }
                val toSetup: (Int) -> Unit = { st -> nav.navigate("setup?step=$st") }
                composable("load") { LoadScreen(vm, go = go, fix = toSetup) }
                composable("settings") { SettingsScreen(vm, openDebug = { nav.navigate("debug") }, fix = toSetup, openHelp = { nav.navigate("keyhelp") }) }
                composable("keyhelp") { KeyHelpScreen() }
                composable(
                    "setup?step={step}",
                    arguments = listOf(androidx.navigation.navArgument("step") { type = androidx.navigation.NavType.IntType; defaultValue = 0 }),
                ) { e ->
                    val leave: (String) -> Unit = { dest -> nav.navigate(dest) { popUpTo(nav.graph.id) { inclusive = true } } }
                    SetupScreen(vm, e.arguments?.getInt("step") ?: 0, onSkip = { leave("today") },
                        onFinish = { if (it == "load") { leave("today"); nav.navigate("load") } else leave("today") }, openHelp = { nav.navigate("keyhelp") })
                }
                if (BuildConfig.DEBUG) composable("debug") { DebugScreen(vm) }
            }
        }
    }
    help?.let { HelpSheet(it) { help = null } }
    if (avatar) AvatarSheet(vm, onDismiss = { avatar = false }, openSettings = { avatar = false; nav.navigate("settings") },
        openHelp = { avatar = false; help = if (route in TAB_ROUTES) route else "today" })
}

/** Apple-style large title with the (i) help button and the account avatar on the right. */
@Composable
private fun LargeTitleBar(title: String, vm: MainViewModel, onHelp: () -> Unit, onAvatar: () -> Unit) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.displaySmall)
            if (profiles.many) Text(profiles.activeProfile.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        HelpButton(onHelp)
        val name = profiles.activeProfile.name.ifBlank { s.player }
        Box(
            Modifier.padding(start = 4.dp).size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClick = onAvatar),
            contentAlignment = Alignment.Center,
        ) {
            Text(name.take(1).uppercase().ifEmpty { "R" }, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
        }
    }
}


/** Avatar menu: who you are, the account switcher, Settings and help. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AvatarSheet(vm: MainViewModel, onDismiss: () -> Unit, openSettings: () -> Unit, openHelp: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    var accounts by remember { mutableStateOf(false) }
    if (accounts) { ProfileSheet(vm) { accounts = false; onDismiss() }; return }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(profiles.activeProfile.name, style = MaterialTheme.typography.titleLarge)
            val level = PlayerLevel.shown(s)
            var editLevel by remember { mutableStateOf(false) }
            Text(listOfNotNull(level?.let { "Level ${it.level}" }, s.player.takeIf { it.isNotBlank() && !it.equals(profiles.activeProfile.name, true) }?.let { "@$it" },
                syncedAgo(s.lastSync)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            InsetGroup(Modifier.padding(top = 8.dp), footer = "Undo: tap Undo on the message after a change, or shake the phone.") {
                row { InsetRow("Game level", subtitle = when { level == null -> "ARC Tracker doesn't share it. Tap to add yours."; level.fromSync -> "From ARC Tracker"; else -> "Set by you" },
                    icon = Icons.Filled.MilitaryTech, value = level?.level?.toString() ?: "Add", chevron = level?.fromSync != true,
                    onClick = if (level?.fromSync == true) null else ({ editLevel = true })) }
                row(IconInset) { InsetRow("Accounts", subtitle = if (profiles.many) "${profiles.profiles.size} accounts" else "Add another game account", icon = Icons.Filled.People, chevron = true, onClick = { accounts = true }) }
                row(IconInset) { InsetRow("Settings", icon = Icons.Filled.Settings, chevron = true, onClick = openSettings) }
                row(IconInset) { InsetRow("About this screen", icon = Icons.AutoMirrored.Filled.HelpOutline, chevron = true, onClick = openHelp) }
            }
            if (editLevel) LevelSheet(s.levelByHand, { vm.setLevelByHand(it) }) { editLevel = false }
        }
    }
}

/** Type in your game level; ARC Tracker's API doesn't have it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LevelSheet(current: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var n by rememberSaveable { mutableIntStateOf(current.takeIf { it > 0 } ?: 1) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Text("Game level", style = MaterialTheme.typography.titleLarge)
            Text("The level on your player card in game. ARC Tracker doesn't share it with apps, so it's yours to set.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            NumberField(n, { v -> n = v.coerceIn(1, PlayerLevel.MAX) }, "Level", Modifier.fillMaxWidth().padding(top = 12.dp), max = PlayerLevel.MAX)
            Button({ onSave(n); onDismiss() }, Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("Save") }
            if (current > 0) TextButton({ onSave(0); onDismiss() }, Modifier.fillMaxWidth()) { Text("Clear", color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** Shake the phone to undo the last change. */
@Composable
private fun ShakeToUndo(onShake: () -> Unit) {
    val ctx = LocalContext.current
    val latest by rememberUpdatedState(onShake)
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val acc = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var last = 0L
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val g = kotlin.math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / SensorManager.GRAVITY_EARTH
                val now = System.currentTimeMillis()
                if (g > 2.7f && now - last > 1500) { last = now; latest() }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (acc != null) sm.registerListener(l, acc, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(l) }
    }
}
