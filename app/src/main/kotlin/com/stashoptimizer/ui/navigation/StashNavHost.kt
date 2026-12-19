package com.stashoptimizer.ui.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.stashoptimizer.ui.components.StashTransitions
import com.stashoptimizer.ui.screens.debug.DebugScreen
import com.stashoptimizer.ui.screens.goals.GoalsScreen
import com.stashoptimizer.ui.screens.load.LoadScreen
import com.stashoptimizer.ui.screens.plan.PlanScreen
import com.stashoptimizer.ui.screens.settings.SettingsScreen
import com.stashoptimizer.ui.screens.stash.StashScreen
import com.stashoptimizer.ui.screens.storage.StorageScreen

object Routes {
    const val SETTINGS = "settings"
    const val DEBUG = "debug"
}

@Composable
fun StashNavHost(
    nav: NavHostController,
    startRoute: String,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val go: (String) -> Unit = { route -> nav.navigateTopLevel(route) }
    val openSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } }
    NavHost(
        nav,
        startDestination = startRoute,
        modifier = modifier,
        enterTransition = StashTransitions.enter,
        exitTransition = StashTransitions.exit,
        popEnterTransition = StashTransitions.popEnter,
        popExitTransition = StashTransitions.popExit,
    ) {
        composable(TopLevelRoute.PLAN.route) { PlanScreen(contentPadding, onNavigate = go, onOpenSettings = openSettings) }
        composable(TopLevelRoute.STASH.route) { StashScreen(contentPadding, onOpenSettings = openSettings) }
        composable(TopLevelRoute.GOALS.route) { GoalsScreen(contentPadding, onOpenSettings = openSettings) }
        composable(TopLevelRoute.STORAGE.route) { StorageScreen(contentPadding, onOpenSettings = openSettings) }
        composable(TopLevelRoute.LOAD.route) { LoadScreen(contentPadding, onNavigate = go, onOpenSettings = openSettings) }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                contentPadding,
                onBack = { if (!nav.popBackStack()) nav.navigateTopLevel(TopLevelRoute.PLAN.route) },
                onDone = { nav.navigateTopLevel(TopLevelRoute.PLAN.route) },
                onOpenDebug = { nav.navigate(Routes.DEBUG) },
            )
        }
        composable(Routes.DEBUG) { DebugScreen(contentPadding, onBack = { nav.popBackStack() }) }
    }
}

/** Bottom-bar navigation: one copy of each tab, state kept when switching. */
fun NavHostController.navigateTopLevel(route: String) = navigate(route) {
    popUpTo(graph.startDestinationId) { saveState = true; inclusive = graph.startDestinationRoute != TopLevelRoute.PLAN.route }
    launchSingleTop = true
    restoreState = true
}
