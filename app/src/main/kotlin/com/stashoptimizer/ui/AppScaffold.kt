package com.stashoptimizer.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.stashoptimizer.ui.components.GlassHost
import com.stashoptimizer.ui.components.StashNavBar
import com.stashoptimizer.ui.components.StashSnackbar
import com.stashoptimizer.ui.components.glassSource
import com.stashoptimizer.ui.components.hudBackground
import com.stashoptimizer.ui.navigation.Routes
import com.stashoptimizer.ui.navigation.StashNavHost
import com.stashoptimizer.ui.navigation.TopLevelRoute
import com.stashoptimizer.ui.navigation.navigateTopLevel

/**
 * The app frame: glass bottom bar, snackbar (with Undo), and the screens. Each screen draws its own top bar so it
 * can react to its own scrolling.
 */
@Composable
fun AppScaffold(
    firstLaunch: Boolean,
    openPlanRequest: Int,
    viewModel: MainViewModel,
) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val entry by nav.currentBackStackEntryAsState()
    val selected = TopLevelRoute.fromRoute(entry?.destination?.route)

    LaunchedEffect(Unit) {
        viewModel.messages.flow.collect { m ->
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(m.text, actionLabel = if (m.undoable) "Undo" else null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) viewModel.undo()
        }
    }
    LaunchedEffect(openPlanRequest) {
        if (openPlanRequest > 0) nav.navigateTopLevel(TopLevelRoute.PLAN.route)
    }

    GlassHost {
        Scaffold(
            modifier = Modifier.fillMaxSize().hudBackground(),
            containerColor = Color.Transparent,
            bottomBar = {
                if (entry?.destination?.route != Routes.DEBUG) {
                    StashNavBar(selected = selected, onSelect = { nav.navigateTopLevel(it.route) })
                }
            },
            snackbarHost = { SnackbarHost(snackbar) { StashSnackbar(it) } },
        ) { padding ->
            StashNavHost(
                nav = nav,
                startRoute = if (firstLaunch) Routes.SETTINGS else TopLevelRoute.PLAN.route,
                contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
                modifier = Modifier.fillMaxSize().glassSource(),
            )
        }
    }
}
