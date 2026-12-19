package com.stashoptimizer.ui.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import com.stashoptimizer.ui.navigation.TopLevelRoute
import com.stashoptimizer.ui.theme.StashMotion

/**
 * Screen transitions for the NavHost:
 * - between bottom-bar tabs: a "fade through" with a slight zoom, sliding toward the tab's side;
 * - into a pushed screen (Settings, Debug): slides in from the end edge, the screen below dims
 *   back; back reverses it.
 *
 * Use: `NavHost(..., enterTransition = StashTransitions.enter, exitTransition = StashTransitions.exit,
 * popEnterTransition = StashTransitions.popEnter, popExitTransition = StashTransitions.popExit)`.
 */
object StashTransitions {
    private const val DUR = StashMotion.Medium + 40

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabs(): Pair<TopLevelRoute, TopLevelRoute>? {
        val from = TopLevelRoute.fromRoute(initialState.destination.route) ?: return null
        val to = TopLevelRoute.fromRoute(targetState.destination.route) ?: return null
        return from to to
    }

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        val t = tabs()
        if (t != null) {
            val dir = if (t.second.ordinal > t.first.ordinal) 1 else -1
            fadeIn(tween(DUR, delayMillis = 70, easing = StashMotion.EaseOut)) +
                scaleIn(tween(DUR, delayMillis = 70, easing = StashMotion.EaseEmphasized), initialScale = 0.96f) +
                slideInHorizontally(tween(DUR, easing = StashMotion.EaseEmphasized)) { w -> dir * w / 12 }
        } else {
            slideInHorizontally(tween(DUR + 60, easing = StashMotion.EaseEmphasized)) { w -> w / 3 } +
                fadeIn(tween(DUR, easing = StashMotion.EaseOut))
        }
    }

    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        val t = tabs()
        if (t != null) {
            val dir = if (t.second.ordinal > t.first.ordinal) 1 else -1
            fadeOut(tween(90, easing = StashMotion.EaseIn)) +
                slideOutHorizontally(tween(DUR, easing = StashMotion.EaseEmphasized)) { w -> -dir * w / 12 }
        } else {
            fadeOut(tween(DUR, easing = StashMotion.EaseIn)) + scaleOut(tween(DUR), targetScale = 0.94f)
        }
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (tabs() != null) enter() else fadeIn(tween(DUR, easing = StashMotion.EaseOut)) + scaleIn(tween(DUR, easing = StashMotion.EaseEmphasized), initialScale = 0.94f)
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (tabs() != null) exit() else slideOutHorizontally(tween(DUR, easing = StashMotion.EaseEmphasized)) { w -> w / 3 } + fadeOut(tween(DUR - 60, easing = StashMotion.EaseIn))
    }
}
