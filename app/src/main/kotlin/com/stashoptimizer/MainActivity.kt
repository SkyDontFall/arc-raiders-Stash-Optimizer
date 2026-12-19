package com.stashoptimizer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashoptimizer.ui.AppScaffold
import com.stashoptimizer.ui.MainViewModel
import com.stashoptimizer.ui.theme.StashTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    /** Bumped when the widget asks to open the Plan screen. */
    private val openPlan = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAN, false) == true) openPlan.intValue++
        setContent {
            StashTheme {
                val first by viewModel.firstLaunch.collectAsStateWithLifecycle()
                // Wait for preferences so the start screen doesn't jump.
                first?.let { AppScaffold(firstLaunch = it, openPlanRequest = openPlan.intValue, viewModel = viewModel) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAN, false)) openPlan.intValue++
    }

    companion object {
        const val EXTRA_OPEN_PLAN = "open_plan"
    }
}
