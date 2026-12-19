package com.stashoptimizer.ui.screens.goals

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.stashoptimizer.core.model.Goal
import com.stashoptimizer.core.model.GoalGroup
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.paste.ItemMatcher
import com.stashoptimizer.data.plan.PlanEngine
import com.stashoptimizer.data.plan.PlanSnapshot
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.prefs.AppSettings
import com.stashoptimizer.data.state.StateRepository
import com.stashoptimizer.ui.common.Muted
import com.stashoptimizer.ui.common.SwitchRow
import com.stashoptimizer.ui.common.ago
import com.stashoptimizer.ui.common.fmt
import com.stashoptimizer.ui.common.listQ
import com.stashoptimizer.ui.components.CountBadge
import com.stashoptimizer.ui.components.HudPanel
import com.stashoptimizer.ui.components.SectionHeader
import com.stashoptimizer.ui.components.StashIconButton
import com.stashoptimizer.ui.components.StashTopBar
import com.stashoptimizer.ui.theme.Stash
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GoalsViewModel @Inject constructor(
    engine: PlanEngine,
    prefs: AppPrefs,
    private val state: StateRepository,
) : ViewModel() {
    val snapshot: StateFlow<PlanSnapshot?> = engine.snapshot
    val settings: StateFlow<AppSettings> = prefs.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())
    val filter = MutableStateFlow("")

    fun tick(goal: Goal, on: Boolean) = viewModelScope.launch {
        state.update("${if (on) "Ticked" else "Unticked"} ${goal.name}") { StateOps.tickGoal(it, goal.id, on) }
    }

    fun useArcNeeds(on: Boolean) = viewModelScope.launch {
        state.update(if (on) "Keep ARC Tracker needs" else "Ignore ARC Tracker needs") { it.copy(useArcNeeds = on) }
    }
}

@Composable
fun GoalsScreen(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    viewModel: GoalsViewModel = hiltViewModel(),
) {
    val snap by viewModel.snapshot.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var open by rememberSaveable { mutableStateOf(setOf<String>()) }
    val s = snap

    Column(Modifier.fillMaxSize()) {
        StashTopBar(
            title = "Goals",
            eyebrow = s?.let { "${it.state.goals.size} ticked" },
            scrolled = list.canScrollBackward,
            actions = { StashIconButton(Icons.Outlined.Settings, "Settings", onOpenSettings) },
        )
        if (s == null) return@Column
        val f = ItemMatcher.norm(filter)
        val goals = s.catalog.goals.filter { g ->
            f.isEmpty() || ItemMatcher.norm(g.name).contains(f) || g.req.keys.any { ItemMatcher.norm(s.name(it)).contains(f) }
        }
        val groups = GoalGroup.entries.associateWith { gr -> goals.filter { it.group == gr } }.filterValues { it.isNotEmpty() }

        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Muted("Tick the upgrades, projects and quests you're saving for. The plan always keeps enough materials for them.") }
            if (s.state.arcNeeds.isNotEmpty()) item {
                HudPanel {
                    SwitchRow(
                        label = "Also keep what ARC Tracker says you still need",
                        note = "For your next workshop levels, open quests and current project phases: ${s.state.arcNeeds.size} items" +
                            (settings.lastSyncAt?.let { ", from your sync ${ago(it)}" } ?: "") + ".",
                        checked = s.state.useArcNeeds,
                        onChange = viewModel::useArcNeeds,
                    )
                }
            }
            item {
                OutlinedTextField(
                    value = filter, onValueChange = { viewModel.filter.value = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search upgrades, projects, quests") }, singleLine = true,
                )
            }
            if (groups.isEmpty()) item { Muted("Nothing matches.") }
            for ((group, gs) in groups) {
                val ticked = gs.count { it.id in s.state.goals }
                // Groups with ticked goals start open; tapping the header flips that.
                val expanded = f.isNotEmpty() || ((ticked > 0) xor (group.name in open))
                item(key = "group-${group.name}") {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                            open = if (group.name in open) open - group.name else open + group.name
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(group.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (ticked > 0) CountBadge(ticked)
                        Text("${gs.size}", color = Stash.colors.textMuted)
                        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = if (expanded) "Close" else "Open")
                    }
                }
                if (expanded) items(gs, key = { it.id }) { g ->
                    val on = g.id in s.state.goals
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { viewModel.tick(g, !on) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = { viewModel.tick(g, it) })
                        Column(Modifier.weight(1f)) {
                            Text(g.name, style = MaterialTheme.typography.bodyLarge)
                            Text(listQ(g.req, s::name), style = MaterialTheme.typography.bodySmall, color = Stash.colors.textMuted)
                        }
                    }
                }
            }

            item { SectionHeader("Materials to keep", eyebrow = "Reserve", count = s.reserve.size) }
            item { Muted("Totals across everything you ticked, your own \"keep at least\" amounts and, if switched on, ARC Tracker's needs.") }
            if (s.reserve.isEmpty()) item { Muted("Nothing yet. Tick a goal above.") }
            else item {
                HudPanel(brackets = false) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        Text("Item", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Stash.colors.textMuted)
                        listOf("Need", "Have", "Short").forEach {
                            Text(it, Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium, color = Stash.colors.textMuted, textAlign = TextAlign.End)
                        }
                    }
                    s.reserve.entries.sortedBy { s.name(it.key).lowercase() }.forEach { (id, need) ->
                        val have = s.state.inventory[id] ?: 0
                        val short = (need - have).coerceAtLeast(0)
                        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s.name(id), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(fmt(need), Modifier.width(64.dp), textAlign = TextAlign.End, style = Stash.type.mono)
                            Text(fmt(have), Modifier.width(64.dp), textAlign = TextAlign.End, style = Stash.type.mono)
                            Text(
                                if (short == 0) "OK" else fmt(short), Modifier.width(64.dp), textAlign = TextAlign.End, style = Stash.type.mono,
                                color = if (short == 0) Stash.colors.positive else Stash.colors.negative,
                            )
                        }
                    }
                }
            }
        }
    }
}
