package app.stashopt.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.core.DataHealth
import app.stashopt.core.GameData
import app.stashopt.data.Repository
import app.stashopt.data.RefreshStatus
import java.text.DateFormat
import java.util.Date

/** Shown at the top of every screen while game data downloads, and after, with the outcome. */
@Composable
fun GameDataBanner(vm: MainViewModel) {
    val b by vm.banner.collectAsStateWithLifecycle()
    val banner = b ?: return
    val (bg, fg) = when (banner.state) {
        DataBanner.State.FAILED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(color = bg, contentColor = fg, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (banner.state == DataBanner.State.RUNNING) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 6.dp))
            Text(banner.text, style = MaterialTheme.typography.bodySmall)
            if (banner.state == DataBanner.State.RUNNING) Text("You can keep using the app meanwhile.", style = MaterialTheme.typography.labelSmall)
            if (banner.state != DataBanner.State.RUNNING) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (banner.state == DataBanner.State.FAILED) TextButton(vm::refreshData) { Text("Try again") }
                TextButton(vm::dismissBanner) { Text(if (banner.state == DataBanner.State.FAILED) "Not now" else "OK") }
            }
        }
    }
}

/** A short note that something is missing from the game data, with a button that fetches it. */
@Composable
fun DataMissingNote(vm: MainViewModel, text: String, modifier: Modifier = Modifier) {
    val updating by vm.updatingData.collectAsStateWithLifecycle()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer), modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = Warn)
                Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
            Button(vm::refreshData, enabled = !updating, modifier = Modifier.padding(top = 8.dp)) {
                Text(if (updating) "Updating game data…" else "Update game data")
            }
        }
    }
}

/** Overall state of the game data: good, old, or missing parts. */
private data class DataState(val icon: ImageVector, val color: Color, val line: String)

@Composable
private fun dataState(d: GameData?, h: DataHealth?, st: RefreshStatus): DataState {
    val newest = maxOf(d?.metaforgeAt ?: 0, st.lastOkAt)
    return when {
        d == null || h == null -> DataState(Icons.Filled.Warning, Warn, "Game data: loading…")
        !h.complete -> DataState(Icons.Filled.Error, MaterialTheme.colorScheme.error, "Game data: missing ${h.missing.joinToString(", ")}")
        System.currentTimeMillis() - newest > Repository.STALE_MS -> DataState(Icons.Filled.Warning, Warn, "Game data: older than 7 days (from ${date(newest)})")
        else -> DataState(Icons.Filled.CheckCircle, Good, "Game data: up to date (${date(newest)})")
    }
}

private fun date(t: Long) = if (t > 0) DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t)) else "unknown date"
private fun dateTime(t: Long) = if (t > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t)) else "never"

/** One-line status with an Update button, for the Load screen. */
@Composable
fun GameDataStatusLine(vm: MainViewModel) {
    val d by vm.data.collectAsStateWithLifecycle()
    val h by vm.health.collectAsStateWithLifecycle()
    val st by vm.refreshStatus.collectAsStateWithLifecycle()
    val updating by vm.updatingData.collectAsStateWithLifecycle()
    val s = dataState(d, h, st)
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(s.icon, null, tint = s.color)
            Text(s.line, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium)
            if (s.color != Good) OutlinedButton(vm::refreshData, enabled = !updating) { Text("Update") }
        }
    }
}

/** The full status card for Settings, for troubleshooting. */
@Composable
fun GameDataStatusCard(vm: MainViewModel) {
    val d by vm.data.collectAsStateWithLifecycle()
    val h by vm.health.collectAsStateWithLifecycle()
    val st by vm.refreshStatus.collectAsStateWithLifecycle()
    val updating by vm.updatingData.collectAsStateWithLifecycle()
    val s = dataState(d, h, st)
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(s.icon, null, tint = s.color)
                Text(s.line, Modifier.padding(start = 8.dp), fontWeight = FontWeight.SemiBold)
            }
            h?.let { h ->
                Text("What the app has", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
                for ((label, n) in listOf(
                    "Items" to h.items, "Workshop stations" to h.stations, "Outpost rooms" to h.outpost,
                    "Projects (phases)" to h.projects, "Quests" to h.quests, "Researches" to h.research, "Research items with points" to h.researchItems,
                )) Row {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(if (n == 0) "missing" else fmt(n), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                        color = if (n == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
            }
            Text("Where it comes from", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
            Text("Items, recipes, recycling and quests: MetaForge, ${date(d?.metaforgeAt ?: 0)}.", style = MaterialTheme.typography.bodySmall)
            val ws = d?.let { if (it.workshopAt > 0) "${it.workshopSource.ifEmpty { "ARC Tracker" }}, ${date(it.workshopAt)}" else "the copy that came with the app" } ?: "unknown"
            Text("Workshop, Outpost, project and research costs: $ws.", style = MaterialTheme.typography.bodySmall)

            Text("Last update", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
            val last = when {
                st.lastTryAt == 0L -> "Not updated from the internet yet. The app is using the copy that came with it."
                st.lastError == null -> "Worked, ${dateTime(st.lastOkAt)}."
                else -> "Failed, ${dateTime(st.lastTryAt)}: ${st.lastError}" + if (st.lastOkAt > 0) " Last good update: ${dateTime(st.lastOkAt)}." else ""
            }
            Text(last, style = MaterialTheme.typography.bodySmall, color = if (st.lastError != null) Warn else MaterialTheme.colorScheme.onSurface)
            st.switchNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Warn, modifier = Modifier.padding(top = 4.dp)) }
            Text("The app updates game data by itself when it is first opened after an install or update, and once a week after that.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            Button(vm::refreshData, enabled = !updating, modifier = Modifier.padding(top = 8.dp)) { Text(if (updating) "Updating game data…" else "Refresh game data now") }
        }
    }
}
