package com.stashoptimizer.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stashoptimizer.core.model.Category
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.core.plan.CellState
import com.stashoptimizer.core.plan.GridCell
import com.stashoptimizer.ui.components.ActionCard
import com.stashoptimizer.ui.components.ActionLine
import com.stashoptimizer.ui.components.ButtonKind
import com.stashoptimizer.ui.components.EmptyState
import com.stashoptimizer.ui.components.ErrorState
import com.stashoptimizer.ui.components.GlassHost
import com.stashoptimizer.ui.components.HudPanel
import com.stashoptimizer.ui.components.HudSegmented
import com.stashoptimizer.ui.components.ItemRow
import com.stashoptimizer.ui.components.KeyCard
import com.stashoptimizer.ui.components.KeyCheck
import com.stashoptimizer.ui.components.KindChip
import com.stashoptimizer.ui.components.LoadingState
import com.stashoptimizer.ui.components.PlanAction
import com.stashoptimizer.ui.components.QuantityStepper
import com.stashoptimizer.ui.components.RarityBadge
import com.stashoptimizer.ui.components.SectionHeader
import com.stashoptimizer.ui.components.SlotGrid
import com.stashoptimizer.ui.components.SlotLegend
import com.stashoptimizer.ui.components.SlotsHero
import com.stashoptimizer.ui.components.StashButton
import com.stashoptimizer.ui.components.StashIconButton
import com.stashoptimizer.ui.components.StashNavBar
import com.stashoptimizer.ui.components.StashSearchField
import com.stashoptimizer.ui.components.StashTopBar
import com.stashoptimizer.ui.components.SyncPanel
import com.stashoptimizer.ui.components.Tag
import com.stashoptimizer.ui.components.enterStagger
import com.stashoptimizer.ui.components.glassSource
import com.stashoptimizer.ui.components.hudBackground
import com.stashoptimizer.ui.navigation.TopLevelRoute
import com.stashoptimizer.ui.theme.Stash

/**
 * A live reference of the design system: sample Plan, Stash and Settings screens built only from
 * ui.components, plus a sheet of every component. Reach it from the Debug screen. It is also
 * the pattern to copy when building real screens.
 */
@Composable
fun DesignGallery(modifier: Modifier = Modifier) {
    var tab by remember { mutableStateOf(TopLevelRoute.PLAN) }
    GlassHost {
        Scaffold(
            modifier = modifier.hudBackground(),
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            bottomBar = { StashNavBar(selected = tab, onSelect = { tab = it }) },
        ) { padding ->
            Box(Modifier.fillMaxSize().glassSource()) {
                when (tab) {
                    TopLevelRoute.PLAN -> SamplePlan(padding)
                    TopLevelRoute.STASH -> SampleStash(padding)
                    TopLevelRoute.LOAD -> SampleSettings(padding)
                    else -> SampleComponents(padding)
                }
            }
        }
    }
}

// --- Sample data ---------------------------------------------------------------------------------

internal object Samples {
    val metal = Item("metal_parts", "Metal Parts", "Basic Material", "Common", 75, 100)
    val rubber = Item("rubber_parts", "Rubber Parts", "Basic Material", "Common", 50, 100)
    val mech = Item("mechanical_components", "Mechanical Components", "Refined Material", "Uncommon", 640, 10)
    val wires = Item("wires", "Wires", "Topside Material", "Uncommon", 200, 25)
    val battery = Item("battery", "Battery", "Topside Material", "Uncommon", 250, 15)
    val bandage = Item("bandage", "Bandage", "Quick Use", "Common", 120, 5)
    val ammo = Item("medium_ammo", "Medium Ammo", "Ammunition", "Common", 6, 80)
    val rifle = Item("ferro", "Ferro I", "Battle Rifle", "Common", 480, 1)
    val vase = Item("painted_vase", "Painted Vase", "Trinket", "Rare", 2_000, 3)
    val lens = Item("magnetron", "Magnetron", "Recyclable", "Epic", 3_500, 3)
    val key = Item("dam_key", "Dam Control Room Key", "Key", "Legendary", 0, 1)
    val unknown = Item.placeholder("prism_core", "Prism Core", null)

    val stash = listOf(metal to 287, rubber to 140, mech to 23, wires to 51, battery to 9, bandage to 14, ammo to 230, rifle to 2, vase to 5, lens to 4, key to 1, unknown to 2)

    fun grid(capacity: Int = 160, used: Int = 172, freed: Int = 21): List<GridCell> {
        val kinds = listOf(Category.MATERIALS to 70, Category.USE to 32, Category.GEAR to 24, Category.TRINKETS to 18, Category.OTHER to 7)
        val cells = ArrayList<GridCell>()
        kinds.forEach { (k, n) -> repeat(n) { cells += GridCell(k, CellState.NORMAL) } }
        repeat(3) { cells.add(20, GridCell(Category.MATERIALS, CellState.NEW)) }
        val kept = cells.take(used - freed)
        val out = ArrayList(kept)
        repeat(freed) { out += GridCell(null, CellState.FREED) }
        while (out.size < capacity) out += GridCell(null, CellState.EMPTY)
        return out.mapIndexed { i, c -> if (i >= capacity) GridCell(c.category ?: Category.OTHER, CellState.OVER) else c }
    }
}

// --- Sample screens ------------------------------------------------------------------------------

@Composable
internal fun SamplePlan(padding: PaddingValues) {
    val list = rememberLazyListState()
    Column(Modifier.fillMaxSize()) {
        StashTopBar(
            "Plan",
            eyebrow = "Stash optimizer",
            scrolled = list.canScrollBackward,
            actions = {
                StashIconButton(Icons.Rounded.Sync, "Sync", {})
                StashIconButton(Icons.Rounded.Settings, "Settings", {})
            },
        )
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SlotsHero(now = 172, afterPlan = 151, capacity = 160, modifier = Modifier.enterStagger(0)) }
            item {
                HudPanel(Modifier.enterStagger(1)) {
                    SectionHeader("Stash map", eyebrow = "Live", accent = Stash.colors.materials)
                    SlotGrid(Samples.grid())
                    Spacer(Modifier.height(10.dp))
                    SlotLegend(showOver = true)
                }
            }
            item { SectionHeader("Craft", index = 1, eyebrow = "Combine stacks", count = 2, modifier = Modifier.enterStagger(2)) }
            item {
                ActionCard(
                    action = PlanAction.CRAFT,
                    title = "Craft 4× Mechanical Components",
                    eyebrow = "Workbench · L2",
                    slotsFreed = 3,
                    inputs = listOf(ActionLine("Metal Parts", 80, Category.MATERIALS), ActionLine("Rubber Parts", 40, Category.MATERIALS)),
                    output = ActionLine("Mechanical Components", 4, Category.MATERIALS, "Uncommon"),
                    notes = listOf("Coins 9,500 → 2,560"),
                    warnings = listOf("Coin value drops 73%"),
                    initiallyExpanded = true,
                    modifier = Modifier.enterStagger(3),
                ) {
                    StashButton("Never", {}, kind = ButtonKind.Ghost)
                    StashButton("I crafted these", {}, icon = Icons.Rounded.Check)
                }
            }
            item {
                ActionCard(
                    action = PlanAction.CRAFT,
                    title = "Craft 2× Battery",
                    eyebrow = "Refiner · L1",
                    slotsFreed = 1,
                    inputs = listOf(ActionLine("Wires", 6, Category.MATERIALS, "Uncommon")),
                    output = ActionLine("Battery", 2, Category.MATERIALS, "Uncommon"),
                    modifier = Modifier.enterStagger(4),
                )
            }
            item { SectionHeader("Move to outpost", index = 2, eyebrow = "Furniture", accent = Stash.colors.materials, count = 1, modifier = Modifier.enterStagger(5)) }
            item {
                ActionCard(
                    action = PlanAction.MOVE,
                    title = "Painted Vase ×5 → Display shelf",
                    eyebrow = "2 slots free there",
                    slotsFreed = 2,
                    inputs = listOf(ActionLine("Painted Vase", 5, Category.TRINKETS, "Rare")),
                    modifier = Modifier.enterStagger(6),
                )
            }
            item { SectionHeader("Sell or recycle", index = 3, eyebrow = "Cheapest first", accent = Stash.colors.trinkets, count = 1, modifier = Modifier.enterStagger(7)) }
            item {
                ActionCard(
                    action = PlanAction.SELL,
                    title = "Sell 4× Magnetron",
                    eyebrow = "875 coins per slot",
                    slotsFreed = 2,
                    inputs = listOf(ActionLine("Magnetron", 4, Category.MATERIALS, "Epic")),
                    highlight = "Needed to get under capacity",
                    modifier = Modifier.enterStagger(8),
                )
            }
        }
    }
}

@Composable
internal fun SampleStash(padding: PaddingValues) {
    val list = rememberLazyListState()
    val qty = remember { mutableStateMapOf<String, Int>().apply { Samples.stash.forEach { (i, q) -> put(i.id, q) } } }
    var sort by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        StashTopBar("Stash", eyebrow = "172 / 160 slots", scrolled = list.canScrollBackward)
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StashSearchField(query, { query = it })
                    HudSegmented(listOf("Slots", "Name", "Kind"), sort, { sort = it }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(2.dp))
                }
            }
            itemsIndexed(Samples.stash, key = { _, p -> p.first.id }) { i, (item, _) ->
                val q = qty[item.id] ?: 0
                ItemRow(
                    item = item,
                    slots = com.stashoptimizer.core.model.Slots.of(item, q),
                    keepAtLeast = if (item == Samples.mech) 10 else null,
                    onClick = {},
                    modifier = Modifier.enterStagger(i).animateItem(),
                ) {
                    QuantityStepper(q, { qty[item.id] = it }, label = item.name)
                }
            }
        }
    }
}

@Composable
internal fun SampleSettings(padding: PaddingValues) {
    Column(Modifier.fillMaxSize()) {
        StashTopBar("Settings", eyebrow = "Keys and data")
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SyncPanel(minutesAgo = 12, syncing = true, onSync = {}) }
            item { SectionHeader("ARC Tracker keys", index = 1, eyebrow = "Stored encrypted") }
            item {
                KeyCard(
                    label = "App key",
                    hint = "arctracker.io → Developer Dashboard → register an app. Starts arc_k1_.",
                    last4 = "9F2C",
                    check = KeyCheck.Ok("Works. ARC Tracker accepted this key."),
                    onEdit = {}, onTest = {},
                )
            }
            item {
                KeyCard(
                    label = "Personal key",
                    hint = "arctracker.io → Settings → Developer Access. Tick stash, hideout, quests, projects and blueprints.",
                    last4 = null,
                    check = KeyCheck.Untested,
                    onEdit = {}, onTest = {},
                )
            }
            item { ErrorState("ARC Tracker has no stash for you yet. Open the ARC Tracker app so it can read your stash, then sync again.", title = "No stash data yet", onRetry = {}) }
        }
    }
}

@Composable
internal fun SampleComponents(padding: PaddingValues) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 48.dp, bottom = padding.calculateBottomPadding() + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionHeader("Buttons", index = 1, eyebrow = "Components") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StashButton("Primary", {})
                StashButton("Tonal", {}, kind = ButtonKind.Tonal)
                StashButton("Outline", {}, kind = ButtonKind.Outline)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StashButton("Danger", {}, kind = ButtonKind.Danger)
                StashButton("Ghost", {}, kind = ButtonKind.Ghost)
                StashButton("Load", {}, loading = true)
            }
        }
        item { SectionHeader("Tags", index = 2) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Category.ORDER.take(3).forEach { KindChip(it, short = true) } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Common", "Rare", "Epic", "Legendary").forEach { RarityBadge(it) } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Tag("Always keep", color = Stash.colors.positive); Tag("Over", color = Stash.colors.negative, filled = true) }
            }
        }
        item { SectionHeader("States", index = 3) }
        item { HudPanel { LoadingState(caption = "Running the plan") } }
        item { HudPanel { EmptyState("Nothing to craft", "Your stacks are already as tight as they go.", icon = Icons.Outlined.Inventory2, actionLabel = "Sync again", onAction = {}) } }
        item { Text("Type scale", style = MaterialTheme.typography.labelLarge) }
        item { Text("172", style = Stash.type.hero) }
    }
}
