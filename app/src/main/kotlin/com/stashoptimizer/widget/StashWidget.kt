package com.stashoptimizer.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.stashoptimizer.MainActivity
import com.stashoptimizer.data.di.ApplicationScope
import com.stashoptimizer.data.plan.PlanEngine
import com.stashoptimizer.data.prefs.AppPrefs
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun planEngine(): PlanEngine
    fun prefs(): AppPrefs
}

private data class WidgetData(val used: Int, val capacity: Int, val frees: Int, val lastSyncAt: Long?)

/** Home-screen widget: slots used of capacity, what the plan would free, and when the stash was last synced. */
class StashWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        val snap = withTimeoutOrNull(10_000) { ep.planEngine().snapshot.filterNotNull().first() }
        val last = ep.prefs().current().lastSyncAt
        val data = snap?.let { WidgetData(it.plan.before, it.plan.capacity, it.plan.freed, last) }
        provideContent { GlanceTheme { Content(context, data) } }
    }

    @androidx.compose.runtime.Composable
    private fun Content(context: Context, d: WidgetData?) {
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_PLAN, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val ink = ColorProvider(Color(0xFFF1EFE8))
        val muted = ColorProvider(Color(0xFFA3A7AD))
        Column(
            GlanceModifier.fillMaxSize().background(Color(0xFF14171B)).cornerRadius(16.dp).padding(14.dp).clickable(actionStartActivity(open)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("STASH", style = TextStyle(color = muted, fontSize = 11.sp, fontWeight = FontWeight.Medium))
            if (d == null) {
                Text("Open the app to load your stash", style = TextStyle(color = ink, fontSize = 14.sp))
                return@Column
            }
            val over = d.used > d.capacity
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${d.used}", style = TextStyle(color = ColorProvider(if (over) Color(0xFFFF8A70) else Color(0xFFF1EFE8)), fontSize = 30.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(4.dp))
                Text("/ ${d.capacity} slots", style = TextStyle(color = muted, fontSize = 13.sp))
            }
            Spacer(GlanceModifier.height(2.dp))
            Text(
                if (d.frees > 0) "Plan frees ${d.frees}" else if (over) "${d.used - d.capacity} over" else "${d.capacity - d.used} free",
                style = TextStyle(color = ColorProvider(Color(0xFF7FE0C9)), fontSize = 14.sp, fontWeight = FontWeight.Medium),
            )
            Text(
                d.lastSyncAt?.let { "Synced ${com.stashoptimizer.ui.common.ago(it)}" } ?: "Not synced yet",
                style = TextStyle(color = muted, fontSize = 11.sp),
            )
        }
    }
}

class StashWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StashWidget()
}

/** Refreshes the widget when the numbers it shows change. */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: PlanEngine,
    private val prefs: AppPrefs,
    @ApplicationScope private val scope: CoroutineScope,
) {
    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            combine(engine.snapshot.filterNotNull(), prefs.settings) { s, p -> listOf(s.plan.before, s.plan.capacity, s.plan.freed, (p.lastSyncAt ?: 0L).toInt()) }
                .distinctUntilChanged()
                .debounce(1_000)
                .collect { runCatching { StashWidget().updateAll(context) } }
        }
    }
}
