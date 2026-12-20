package app.stashopt.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.stashopt.core.Optimizer
import app.stashopt.repo
import app.stashopt.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class StashWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = context.repo
        repo.ensureLoaded()
        val s = repo.state.value
        val d = repo.data.value
        val (used, frees) = withContext(Dispatchers.Default) {
            if (d == null) 0 to 0 else Optimizer(d).plan(s).let { it.usedNow to (it.before - it.afterMove) }
        }
        val profiles = repo.profiles.value
        val who = if (profiles.many) profiles.activeProfile.name else null
        val synced = if (s.lastSync > 0) {
            val mins = ((System.currentTimeMillis() - s.lastSync) / 60000).coerceAtLeast(0)
            when { mins < 60 -> "Synced $mins min ago"; mins < 2880 -> "Synced ${mins / 60} h ago"; else -> "Synced ${mins / 1440} days ago" }
        } else "Not synced yet"
        // Explicit intent to our own activity; Glance builds an immutable PendingIntent.
        val open = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "plan")
        provideContent {
            val fg = ColorProvider(Color(0xFFECEAE4))
            Column(
                modifier = GlanceModifier.fillMaxSize().background(Color(0xFF1E2128)).cornerRadius(16.dp).padding(12.dp)
                    .clickable(actionStartActivity(open)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (who != null) Text(who, style = TextStyle(color = ColorProvider(Color(0xFFA9A6A0)), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                Text("$used / ${s.slots} slots", style = TextStyle(color = fg, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                Text(if (frees > 0) "Plan frees $frees" else "Nothing to free", style = TextStyle(color = ColorProvider(Color(0xFF5FC9A8)), fontSize = 14.sp))
                Text(synced, style = TextStyle(color = ColorProvider(Color(0xFFA9A6A0)), fontSize = 12.sp))
            }
        }
    }
}

class StashWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StashWidget()
}
