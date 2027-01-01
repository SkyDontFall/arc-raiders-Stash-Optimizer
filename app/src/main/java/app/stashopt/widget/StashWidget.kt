package app.stashopt.widget

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import app.stashopt.core.AppState
import app.stashopt.core.GameData
import app.stashopt.core.Optimizer
import app.stashopt.core.ProfileList
import app.stashopt.repo
import app.stashopt.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn

private data class Shown(val who: String?, val used: Int, val slots: Int, val frees: Int, val synced: String)

private fun content(ctx: Context, d: GameData?, s: AppState, profiles: ProfileList): Shown {
    val p = d?.let { Optimizer(it).plan(s) }
    return Shown(
        who = if (profiles.many) profiles.activeProfile.name else null,
        used = p?.usedNow ?: 0, slots = s.slots, frees = p?.let { it.before - it.afterMove } ?: 0,
        // Always with the date: nothing redraws the widget at midnight, so a time alone would look like today's.
        synced = if (s.lastSync > 0) "Synced " + DateUtils.formatDateTime(ctx, s.lastSync,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR) else "Not synced yet",
    )
}

class StashWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = context.repo
        repo.ensureLoaded()
        // Collected inside the widget: a running session follows changes instead of keeping its first values.
        val shown = combine(repo.data, repo.state, repo.profiles) { d, s, p -> content(context, d, s, p) }.flowOn(Dispatchers.Default)
        val first = shown.first()
        // Explicit intent to our own activity; Glance builds an immutable PendingIntent.
        val open = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "plan")
        provideContent {
            val w by shown.collectAsState(first)
            val fg = ColorProvider(Color(0xFFECEAE4))
            Column(
                modifier = GlanceModifier.fillMaxSize().background(Color(0xFF1E2128)).cornerRadius(16.dp).padding(12.dp)
                    .clickable(actionStartActivity(open)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                w.who?.let { Text(it, style = TextStyle(color = ColorProvider(Color(0xFFA9A6A0)), fontSize = 12.sp, fontWeight = FontWeight.Medium)) }
                Text("${w.used} / ${w.slots} slots", style = TextStyle(color = fg, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                Text(if (w.frees > 0) "Plan frees ${w.frees}" else "Nothing to free", style = TextStyle(color = ColorProvider(Color(0xFF5FC9A8)), fontSize = 14.sp))
                Text(w.synced, style = TextStyle(color = ColorProvider(Color(0xFFA9A6A0)), fontSize = 12.sp))
            }
        }
    }
}

class StashWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StashWidget()
}
