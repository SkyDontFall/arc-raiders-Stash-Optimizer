package com.stashoptimizer.ui.screens.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashoptimizer.core.plan.CraftStep
import com.stashoptimizer.core.plan.FurnitureLoad
import com.stashoptimizer.core.plan.SellStep
import com.stashoptimizer.data.plan.PlanSnapshot
import com.stashoptimizer.ui.common.Muted
import com.stashoptimizer.ui.common.Warning
import com.stashoptimizer.ui.common.ago
import com.stashoptimizer.ui.common.fmt
import com.stashoptimizer.ui.common.listQ
import com.stashoptimizer.ui.common.plural
import com.stashoptimizer.ui.components.ButtonKind
import com.stashoptimizer.ui.components.HudPanel
import com.stashoptimizer.ui.components.SectionHeader
import com.stashoptimizer.ui.components.SlotGrid
import com.stashoptimizer.ui.components.SlotLegend
import com.stashoptimizer.ui.components.SlotsHero
import com.stashoptimizer.ui.components.StashButton
import com.stashoptimizer.ui.components.StashIconButton
import com.stashoptimizer.ui.components.StashTopBar
import com.stashoptimizer.ui.components.Tag
import com.stashoptimizer.ui.components.enterStagger
import com.stashoptimizer.ui.navigation.TopLevelRoute
import com.stashoptimizer.ui.theme.Stash

private const val SELLS_SHOWN = 8

@Composable
fun PlanScreen(
    contentPadding: PaddingValues,
    onNavigate: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: PlanViewModel = hiltViewModel(),
) {
    val snap by viewModel.snapshot.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var showAllSells by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        StashTopBar(
            title = "Plan",
            eyebrow = settings.readFromGameAt?.let { "Read from your game ${ago(it)}" } ?: "Stash optimizer",
            scrolled = list.canScrollBackward,
            actions = { StashIconButton(Icons.Outlined.Settings, "Settings", onOpenSettings) },
        )
        val s = snap
        if (s == null) {
            Box48 { Muted("Working out your plan…") }
            return@Column
        }
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (s.state.inventory.isEmpty()) {
                item { EmptyPlan(onLoad = { onNavigate(TopLevelRoute.LOAD.route) }, onExample = viewModel::loadExample) }
                return@LazyColumn
            }
            val p = s.plan
            item { SlotsHero(now = p.before, afterPlan = p.afterMove, capacity = p.capacity) }
            item {
                HudPanel {
                    SlotGrid(s.grid, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    SlotLegend(showFreed = p.freed > 0, showOver = p.afterMove > p.capacity)
                }
            }
            item {
                Column {
                    Text(
                        if (p.freed > 0) "Free up ${plural(p.freed, "slot")}" else "Your stash is already tight",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Muted(
                        "Crafting saves ${plural(p.savedByCrafting, "slot")}, outpost furniture saves ${plural(p.savedByMoving, "slot")}. " +
                            "Materials for your goals and \"keep at least\" amounts are left alone.",
                    )
                    if (s.unknownInStash.isNotEmpty()) {
                        Warning("${plural(s.unknownInStash.size, "item")} in your stash aren't in the game data yet, so they count as 1 per slot. Refresh game data in Settings.")
                    }
                }
            }

            // 1. Craft
            item { SectionHeader("Craft these", index = 1, eyebrow = "Craft", count = p.crafts.size) }
            if (p.crafts.isEmpty()) item { Muted("Nothing to craft right now: no recipe frees space with what you can spare.") }
            itemsIndexed(p.crafts, key = { _, c -> "craft-${c.itemId}" }) { i, c ->
                CraftCard(s, c, onNever = { viewModel.never(s, c.itemId) }, modifier = Modifier.enterStagger(i))
            }
            if (p.crafts.isNotEmpty()) item {
                StashButton("I crafted these, update my stash", onClick = { viewModel.didCraft(s) }, modifier = Modifier.fillMaxWidth())
            }

            // 2. Move
            item { SectionHeader("Move to your outpost", index = 2, eyebrow = "Store", count = p.moves.size) }
            when {
                s.state.furniture.isEmpty() -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Muted("You haven't added any outpost furniture.")
                        StashButton("Add furniture", onClick = { onNavigate(TopLevelRoute.STORAGE.route) }, kind = ButtonKind.Tonal)
                    }
                }
                p.moves.isEmpty() -> item {
                    Muted("Nothing to move: no trinkets, weapons or recyclables left that your furniture takes" + if (p.furnitureFree == 0) ", or your furniture is full." else ".")
                }
            }
            itemsIndexed(p.moves, key = { _, f -> "move-${f.furniture.id}" }) { i, f -> MoveCard(s, f, Modifier.enterStagger(i)) }
            if (p.moves.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StashButton("I moved these, update my stash", onClick = { viewModel.didMove(s) }, modifier = Modifier.fillMaxWidth())
                    Muted("${plural(p.furnitureFree, "furniture slot")} left over.")
                }
            }

            // 3. Sell or recycle
            item {
                SectionHeader(
                    if (p.over > 0) "Still ${fmt(p.over)} over: sell or recycle" else "Sell or recycle for more room",
                    index = 3, eyebrow = "Sell", count = p.sells.size,
                    accent = if (p.over > 0) Stash.colors.negative else MaterialTheme.colorScheme.primary,
                )
            }
            item { Muted("Cheapest per slot first, so you lose the least.") }
            if (p.sells.isEmpty()) item { Muted("No trinkets or recyclables to sell.") }
            val shown = if (showAllSells) p.sells else p.sells.take(SELLS_SHOWN)
            itemsIndexed(shown, key = { _, x -> "sell-${x.itemId}" }) { i, x ->
                SellCard(
                    s, x,
                    onSold = { viewModel.sold(s, x.itemId, x.qty) },
                    onRecycled = { viewModel.recycled(s, x.itemId, x.qty) },
                    onKeep = { viewModel.keepAll(s, x.itemId) },
                    modifier = Modifier.enterStagger(i),
                )
            }
            if (!showAllSells && p.sells.size > SELLS_SHOWN) item {
                StashButton("Show all ${p.sells.size}", onClick = { showAllSells = true }, kind = ButtonKind.Ghost)
            }
        }
    }
}

@Composable
private fun Box48(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { content() }
}

@Composable
private fun EmptyPlan(onLoad: () -> Unit, onExample: () -> Unit) {
    HudPanel {
        Text("Your stash is empty here", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Muted("Load your stash first. Then this page shows what to craft, what to move into outpost furniture and what to sell.")
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StashButton("Load my stash", onClick = onLoad, modifier = Modifier.fillMaxWidth())
            StashButton("Try it with an example stash", onClick = onExample, kind = ButtonKind.Outline, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SavedSlots(n: Int) {
    Column(horizontalAlignment = Alignment.End) {
        Text("−$n", style = Stash.type.stat, color = Stash.colors.positive)
        Text(if (n == 1) "slot" else "slots", style = MaterialTheme.typography.labelSmall, color = Stash.colors.textMuted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CraftCard(s: PlanSnapshot, c: CraftStep, onNever: () -> Unit, modifier: Modifier = Modifier) {
    val item = s.itemsById[c.itemId]
    HudPanel(modifier, accent = Stash.colors.materials) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Craft ${fmt(c.crafts)} × ${s.name(c.itemId)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                if (c.makes != c.crafts) Tag("makes ${fmt(c.makes)}")
                Text("Uses ${listQ(c.uses, s::name)}", style = MaterialTheme.typography.bodyMedium)
                if (item != null && item.benches.isNotEmpty()) {
                    Muted("${item.benches.joinToString(" or ") { s.catalog.benchName(it) }} level ${item.benchLevel}")
                }
                Warning(
                    c.recycleBack?.let { "If you change your mind, recycling gives back only ${listQ(it, s::name)}." }
                        ?: "Can't be broken back down into parts.",
                )
                val value = if (c.valueAfter >= c.valueBefore) "Worth ${fmt(c.valueAfter)} coins, up from ${fmt(c.valueBefore)}."
                else "Worth ${fmt(c.valueAfter)} coins, down from ${fmt(c.valueBefore)}."
                if (c.bigValueDrop) Warning(value) else Muted(value)
            }
            SavedSlots(c.slotsSaved)
        }
        FlowRow(Modifier.padding(top = 8.dp)) {
            StashButton("Never suggest this", onClick = onNever, kind = ButtonKind.Ghost)
        }
    }
}

@Composable
private fun MoveCard(s: PlanSnapshot, f: FurnitureLoad, modifier: Modifier = Modifier) {
    HudPanel(modifier, accent = Stash.colors.trinkets) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(f.type.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(listQ(f.items, s::name), style = MaterialTheme.typography.bodyMedium)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${f.slotsFilled}/${f.type.slots}", style = Stash.type.stat)
                Text("slots filled", style = MaterialTheme.typography.labelSmall, color = Stash.colors.textMuted)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SellCard(
    s: PlanSnapshot,
    x: SellStep,
    onSold: () -> Unit,
    onRecycled: () -> Unit,
    onKeep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HudPanel(modifier, accent = if (x.neededToFit) Stash.colors.negative else null) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${s.name(x.itemId)} × ${fmt(x.qty)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                val recycle = x.recycleGets?.let { gets ->
                    val effect = when {
                        (x.recycleNet ?: 0) > 0 -> " (frees ${x.recycleNet})"
                        (x.recycleNet ?: 0) < 0 -> " (needs ${-(x.recycleNet ?: 0)} more slots)"
                        else -> ""
                    }
                    ", or recycle into ${listQ(gets, s::name)}$effect"
                } ?: ""
                Text("Sell for ${fmt(x.coins)} coins$recycle.", style = MaterialTheme.typography.bodyMedium)
                if (x.neededToFit) Tag("needed to fit", color = Stash.colors.negative)
            }
            SavedSlots(x.slotsFreed)
        }
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StashButton("Sold it", onClick = onSold, kind = ButtonKind.Tonal)
            if (x.recycleGets != null) StashButton("Recycled it", onClick = onRecycled, kind = ButtonKind.Tonal)
            StashButton("Always keep", onClick = onKeep, kind = ButtonKind.Ghost)
        }
    }
}
