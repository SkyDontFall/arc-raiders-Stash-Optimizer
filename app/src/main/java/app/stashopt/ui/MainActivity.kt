package app.stashopt.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {
    private val startTab = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        startTab.value = intent?.getStringExtra(EXTRA_TAB)
        val onboarded = getSharedPreferences("ui", MODE_PRIVATE).getBoolean("onboarded", false)
        if (!onboarded) getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("onboarded", true).apply()
        setContent {
            StashTheme { AppRoot(firstLaunch = !onboarded, requestedTab = startTab) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startTab.value = intent.getStringExtra(EXTRA_TAB)
    }

    companion object { const val EXTRA_TAB = "tab" }
}
