package app.stashopt.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.stashopt.BuildConfig

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val TABS = listOf(
    Tab("plan", "Plan", Icons.Filled.Dashboard),
    Tab("stash", "Stash", Icons.Filled.Inventory2),
    Tab("goals", "Goals", Icons.Filled.Checklist),
    Tab("storage", "Storage", Icons.Filled.Warehouse),
    Tab("load", "Load", Icons.Filled.Download),
)

private val OVERLAYS = setOf("settings", "debug", "keyhelp")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(firstLaunch: Boolean, requestedTab: MutableState<String?>, vm: MainViewModel = viewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val snack = remember { SnackbarHostState() }
    val busy by vm.busy.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        vm.msgs.collect { m ->
            val r = snack.showSnackbar(m.text, actionLabel = if (m.undo) "Undo" else null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.undo()
        }
    }
    LaunchedEffect(requestedTab.value) {
        val t = requestedTab.value ?: return@LaunchedEffect
        if (TABS.any { it.route == t }) nav.navigate(t) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true }
        requestedTab.value = null
    }

    // FLAG_SECURE on the Settings screen: no screenshots, blank in Recents (security review finding 6).
    val activity = LocalContext.current as? Activity
    DisposableEffect(route) {
        if (route == "settings" || route?.startsWith("setup") == true) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val t = when { route == "settings" -> "Settings"; route == "debug" -> "Raw responses"; route == "keyhelp" -> "Finding your keys"; route?.startsWith("setup") == true -> "Connect ARC Tracker"; else -> "Stash Optimizer" }
                    if (route in OVERLAYS || route?.startsWith("setup") == true) Text(t) else ProfileTitle(vm, t)
                },
                navigationIcon = {
                    if (route in OVERLAYS || route?.startsWith("setup") == true) IconButton(onClick = { if (!nav.popBackStack()) nav.navigate("plan") { popUpTo(nav.graph.id) { inclusive = true } } }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = { vm.undo() }) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
                    if (route != "settings") IconButton(onClick = { nav.navigate("settings") }) { Icon(Icons.Filled.Settings, "Settings") }
                },
            )
        },
        bottomBar = {
            if (route !in OVERLAYS && route?.startsWith("setup") != true) NavigationBar {
                for (t in TABS) NavigationBarItem(
                    selected = route == t.route,
                    onClick = { nav.navigate(t.route) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true } },
                    icon = { Icon(t.icon, null) },
                    label = { Text(t.label) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            GameDataBanner(vm)
            if (busy != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(busy!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            NavHost(nav, startDestination = if (firstLaunch) "setup?step=0" else "plan", modifier = Modifier.weight(1f)) {
                composable("plan") { PlanScreen(vm, go = { nav.navigate(it) }) }
                composable("stash") { StashScreen(vm) }
                composable("goals") { GoalsScreen(vm) }
                composable("storage") { StorageScreen(vm) }
                val toSetup: (Int) -> Unit = { st -> nav.navigate("setup?step=$st") }
                composable("load") { LoadScreen(vm, go = { nav.navigate(it) }, fix = toSetup) }
                composable("settings") { SettingsScreen(vm, openDebug = { nav.navigate("debug") }, fix = toSetup, openHelp = { nav.navigate("keyhelp") }) }
                composable("keyhelp") { KeyHelpScreen() }
                composable(
                    "setup?step={step}",
                    arguments = listOf(androidx.navigation.navArgument("step") { type = androidx.navigation.NavType.IntType; defaultValue = 0 }),
                ) { e ->
                    val leave: (String) -> Unit = { dest -> nav.navigate(dest) { popUpTo(nav.graph.id) { inclusive = true } } }
                    SetupScreen(vm, e.arguments?.getInt("step") ?: 0, onSkip = { leave("plan") }, onFinish = { if (it == "load") { leave("plan"); nav.navigate("load") } else leave("plan") }, openHelp = { nav.navigate("keyhelp") })
                }
                if (BuildConfig.DEBUG) composable("debug") { DebugScreen(vm) }
            }
        }
    }
}

