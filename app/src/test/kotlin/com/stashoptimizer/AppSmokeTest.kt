package com.stashoptimizer

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performScrollToNode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Starts the real app (Hilt graph, Room, bundled game data, WorkManager) on Robolectric and walks through every
 * screen. Stands in for an emulator run.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class AppSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    /**
     * Waits until [text] shows (titles and buttons are drawn in capitals, so case is ignored). [atLeast] = 2 for
     * screens whose title is also their bottom-bar label.
     */
    private fun waitForText(text: String, atLeast: Int = 1, timeoutMs: Long = 10_000) {
        try {
            compose.waitForAtLeast(hasText(text, ignoreCase = true), atLeast, timeoutMs)
        } catch (e: Throwable) {
            throw AssertionError("'$text' didn't show. Screen:\n" + compose.onRoot().printToString(maxDepth = 40), e)
        }
    }

    private fun waitForAtLeastText(part: String) =
        compose.waitForAtLeast(hasText(part, substring = true), 1, 10_000)

    private fun ComposeContentTestRule.waitForAtLeast(m: SemanticsMatcher, atLeast: Int, timeoutMs: Long) =
        waitUntil(timeoutMs) { onAllNodes(m).fetchSemanticsNodes().size >= atLeast }

    /** Buttons show their labels in capitals, so match them ignoring case. */
    private fun button(text: String) = compose.onNode(hasText(text, ignoreCase = true) and hasClickAction())

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, ignoreCase = true))
    }

    @Test fun firstLaunchThenEveryScreen() {
        // First launch opens Settings with a welcome.
        waitForText("Welcome to Stash Optimizer")
        scrollTo("Continue to the app")
        button("Continue to the app").performClick()

        // Empty plan, then the example stash.
        waitForText("Your stash is empty here")
        scrollTo("Try it with an example stash")
        button("Try it with an example stash").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Your stash is empty here", ignoreCase = true)).fetchSemanticsNodes().isEmpty() }
        // The example stash is matched to MetaForge items, and the plan credits MetaForge (its terms require it).
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Game data from MetaForge", substring = true))
        waitForAtLeastText("Game data from MetaForge")

        compose.onNodeWithText("STASH").performClick()
        waitForText("My stash")
        compose.onNodeWithText("GOALS").performClick()
        waitForText("Goals", atLeast = 2)
        compose.onNodeWithText("STORAGE").performClick()
        waitForText("Storage", atLeast = 2)
        compose.onNodeWithText("LOAD").performClick()
        waitForText("Load my stash")

        // Plan -> Settings -> Debug -> Design gallery.
        compose.onNodeWithText("PLAN").performClick()
        waitForText("Plan", atLeast = 2)
        compose.onNodeWithContentDescription("Settings").performClick()
        waitForText("Settings")
        scrollTo("MetaForge API key")
        waitForText("MetaForge API key")
        scrollTo("Open the debug screen")
        button("Open the debug screen").performClick()
        waitForText("Debug")
        button("Design gallery").performClick()
        waitForText("Slots in use")
    }
}
