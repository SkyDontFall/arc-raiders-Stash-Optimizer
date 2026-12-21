@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.stashopt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.core.*

private val SEGMENTS = listOf("Quests", "Projects", "Research", "Workshop")

/** The word the game uses for a finished goal of this kind. */
fun doneWord(g: Goal): String = when {
    g.k == "blueprint" -> "Learned"
    g.g == Groups.RESEARCH -> "Researched"
    g.st != null -> "Built"
    g.g == Groups.FURNITURE -> "Owned"
    else -> "Done"
}

@Composable
fun GoalsScreen(vm: MainViewModel, openHelp: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val c by vm.computed.collectAsStateWithLifecycle()
    val note by vm.progressNote.collectAsStateWithLifecycle()
    val d = data ?: return
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val res = c?.plan?.reserve ?: emptyMap()
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            TipBanner("goals", Modifier.padding(vertical = 6.dp), openHelp)
            // Four segments always fit on screen, so none hides off the edge.
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                SEGMENTS.forEachIndexed { i, l ->
                    SegmentedButton(tab == i, { tab = i }, SegmentedButtonDefaults.itemShape(i, SEGMENTS.size), icon = {}) {
                        Text(l, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Warn, modifier = Modifier.padding(bottom = 4.dp)) }
        }
        when (tab) {
            0 -> GoalList(vm, d, s, res, { it.g == Groups.QUESTS }, "Quests that need items, by trader. Starred ones come first. ARC Tracker marks the ones you finished.",
                groupKey = "goals.quests", groupOf = { g -> g.n.substringAfterLast(" (", "").removeSuffix(")").ifBlank { "Other" } })
            1 -> GoalList(vm, d, s, res, { it.g == Groups.PROJECTS }, "Project phases, by project. Starred ones come first. ARC Tracker marks the phases you finished.",
                groupKey = "goals.projects", groupOf = { g -> g.n.substringBefore(", phase") })
            2 -> ResearchTab(vm, d, s, res)
            else -> WorkshopTab(vm, d, s, res)
        }
    }
}

private fun levelText(l: Int?) = when (l) { null -> "Don't know"; 0 -> "Not built"; else -> "Level ${roman(l)}" }

@Composable
private fun WorkshopTab(vm: MainViewModel, d: GameData, s: AppState, res: Map<String, Int>) {
    val note by vm.hideoutNote.collectAsStateWithLifecycle()
    val keys by vm.keys.collectAsStateWithLifecycle()
    val hasArc = keys[app.stashopt.security.KeyKind.ARC_APP]?.set == true && keys[app.stashopt.security.KeyKind.ARC_USER]?.set == true
    val sx = rememberSections()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text("Set each station's level. The plan then only suggests crafts you can make, and shows what the next upgrade needs.", style = MaterialTheme.typography.bodySmall)
            if (d.stations.isEmpty()) DataMissingNote(vm, "Workshop stations aren't in your game data yet. Update game data to see your stations and levels.")
            else if (hasArc) OutlinedButton({ vm.readHideoutLevels() }, Modifier.padding(top = 6.dp)) { Text("Read my levels from ARC Tracker") }
            if (d.stations.isNotEmpty()) note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Warn, modifier = Modifier.padding(top = 4.dp)) }
        }
        items(d.stations.sortedBy { BENCH_ORDER.indexOf(it.id).let { i -> if (i < 0) 99 else i } }, key = { "st_" + it.id }) { st -> StationCard(vm, d, s, st) }
        if (d.workshopAt > 0) item {
            Text("Workshop costs: ${d.workshopSource}, ${java.text.DateFormat.getDateInstance().format(java.util.Date(d.workshopAt))}.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
        }
        materials(sx, d, s, res)
    }
}

@Composable
private fun StationCard(vm: MainViewModel, d: GameData, s: AppState, st: Station) {
    val level = s.bench[st.id]
    val ups = remember(d, st.id) { d.goals.filter { it.st == st.id }.sortedBy { it.lv } }
    val crafts = remember(d, st.id) { d.items.filter { st.id in it.b }.groupBy { it.bl }.toSortedMap() }
    var showAll by remember { mutableStateOf(false) }
    var showCrafts by remember { mutableStateOf(false) }
    AppCard(Modifier.padding(vertical = 5.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BenchIcon(st.id, 44.dp, Modifier.padding(end = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(st.n, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val sub = when {
                        st.max == 0 -> st.note ?: "Built from the start"
                        level != null && level >= st.max -> "Max level"
                        else -> "Up to level ${st.max}"
                    }
                    Text(sub, style = MaterialTheme.typography.bodySmall)
                }
                if (st.max > 0) {
                    var open by remember { mutableStateOf(false) }
                    val fromArc = level != null && s.benchSynced[st.id] == level
                    Box {
                        // A synced level reads as plain text; tapping it still lets you set your own.
                        if (fromArc) TextButton({ open = true }) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(levelText(level), color = MaterialTheme.colorScheme.onSurface)
                                Text("from ARC Tracker", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else Column(horizontalAlignment = Alignment.End) {
                            OutlinedButton({ open = true }) { Text(levelText(level)) }
                            if (s.benchSynced.containsKey(st.id)) Text("set by you", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DropdownMenu(open, { open = false }) {
                            DropdownMenuItem({ Text("Don't know") }, { vm.setStationLevel(st.id, null); open = false })
                            DropdownMenuItem({ Text("Not built") }, { vm.setStationLevel(st.id, 0); open = false })
                            for (i in 1..st.max) DropdownMenuItem({ Text("Level ${roman(i)}") }, { vm.setStationLevel(st.id, i); open = false })
                        }
                    }
                }
            }
            if (st.max > 0) st.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (st.id == "research_station") {
                val pts = s.inv.entries.sumOf { (id, q) -> (d.byId[id]?.rp ?: 0).toLong() * q }
                Text("Research items in your stash are worth ${fmt(pts)} Research Points.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
            val next = ups.firstOrNull { it.lv == (level ?: 0) + 1 }
            val shown = if (showAll || level == null) ups else listOfNotNull(next)
            for (g in shown) UpgradeRow(vm, d, s, g, isNext = g == next && level != null)
            if (level != null && ups.size > shown.size) TextButton({ showAll = !showAll }) { Text(if (showAll) "Show only the next upgrade" else "Show all ${ups.size} upgrades") }
            if (crafts.isNotEmpty()) {
                TextButton({ showCrafts = !showCrafts }) { Text(if (showCrafts) "Hide what it crafts" else "What it crafts (${crafts.values.sumOf { it.size }})") }
                if (showCrafts) for ((l, its) in crafts) {
                    val locked = level != null && level < l
                    Text((if (st.max == 0) "Recipes" else "Level $l") + if (locked) " (not built yet)" else "", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                    Box(Modifier.padding(top = 2.dp)) { TileRow(d, its.associate { it.id to it.q }, width = 44.dp, showNames = false) }
                    // Learned blueprints come from ARC Tracker; until a sync reports some, nothing is shown as locked.
                    val notLearned = if (s.learned.isEmpty()) emptyList() else its.filter { it.id !in s.learned && d.items.any { b -> b.t == "Blueprint" && Matcher.norm(b.n) == Matcher.norm(it.n + " blueprint") } }
                    if (notLearned.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                        Icon(Icons.Filled.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(" Blueprint not learned: " + notLearned.joinToString(", ") { it.n }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun UpgradeRow(vm: MainViewModel, d: GameData, s: AppState, g: Goal, isNext: Boolean) {
    val on = g.id in s.goals
    val done = g.id in s.done
    val have = g.req.count { (id, q) -> (s.inv[id] ?: 0) >= q }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((if (isNext) "Next: " else "") + "Level ${g.lv}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (done) Text("Built", color = Good, style = MaterialTheme.typography.labelLarge)
            else Text("You have $have of ${g.req.size}", style = MaterialTheme.typography.labelMedium, color = if (have == g.req.size) Good else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        g.pre?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Warn) }
        Box(Modifier.padding(top = 4.dp)) { TileRow(d, g.req, width = 48.dp, showNames = false) }
        if (!done) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.toggleGoal(g.id) }) {
            Icon(if (on) Icons.Filled.Star else Icons.Filled.StarBorder, null, tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp))
            Text(if (on) "Saving for it" else "Save for it", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The Research Station as in game: a level picker, then Blueprints, Designs and Research (weapon perks). */
@Composable
private fun ResearchTab(vm: MainViewModel, d: GameData, s: AppState, res: Map<String, Int>) {
    var kind by rememberSaveable { mutableStateOf("blueprint") }
    val stationLv = (s.bench["research_station"] ?: 1).coerceIn(1, 4)
    var level by rememberSaveable { mutableIntStateOf(stationLv) }
    val pts = s.inv.entries.sumOf { (id, q) -> (d.byId[id]?.rp ?: 0).toLong() * q }
    val need = d.goals.filter { it.g == Groups.RESEARCH && it.id in s.goals && it.id !in s.done }.sumOf { it.rp.toLong() }
    val all = remember(d) { d.goals.filter { it.g == Groups.RESEARCH } }
    val levels = remember(all) { all.map { it.lv }.filter { it > 0 }.distinct().sorted().ifEmpty { listOf(1) } }
    val tabs = listOf("blueprint" to "Blueprints", "design" to "Designs", "perk" to "Research")
    val sx = rememberSections()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            if (all.isEmpty() || d.items.none { it.rp > 0 }) DataMissingNote(vm, "Research isn't fully in your game data yet, so research books may show as unknown. Update game data to add it.")
            // Level picker, like the bench's LEVEL 01 to 04.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                BenchIcon("research_station", 32.dp, Modifier.padding(end = 10.dp))
                Text("LEVEL", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    levels.forEachIndexed { i, l ->
                        SegmentedButton(level == l, { level = l }, SegmentedButtonDefaults.itemShape(i, levels.size), icon = {}) { Text("%02d".format(l)) }
                    }
                }
            }
            if (s.bench["research_station"] != null) Text(
                if (level <= stationLv) "Your Research Station is level $stationLv." else "Needs Research Station level $level. Yours is level $stationLv.",
                style = MaterialTheme.typography.bodySmall, color = if (level <= stationLv) MaterialTheme.colorScheme.onSurfaceVariant else Warn,
            )
            // The bench's three tabs, with the game's names.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                for ((k, label) in tabs) {
                    val n = all.count { it.k == k && it.lv == level }
                    val on = kind == k
                    Surface(onClick = { kind = k }, shape = CircleShape,
                        color = if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (on) MaterialTheme.colorScheme.onSurface else LocalLook.current.hairline)) {
                        Text("${label.uppercase()}  $n", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                            color = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                Card(Modifier.weight(1f)) { Column(Modifier.padding(10.dp)) { Text(fmt(pts), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Text("Research Points in your research items", style = MaterialTheme.typography.labelSmall) } }
                Card(Modifier.weight(1f)) { Column(Modifier.padding(10.dp)) { Text(fmt(need), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (need > pts) Warn else Good); Text("points for what you starred", style = MaterialTheme.typography.labelSmall) } }
            }
            Text(when (kind) {
                "perk" -> "Weapon perks for Amplified weapons. Each needs its task done in raids first. Researched perks sync from ARC Tracker."
                "design" -> "Outpost furniture designs. Researched designs can then be crafted."
                else -> "Blueprints you research here. Learned blueprints sync from ARC Tracker."
            }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val list = all.filter { it.k == kind && it.lv == level }.sortedWith(compareBy({ it.id in s.done }, { it.id !in s.goals }, { it.n }))
        if (list.isEmpty()) item { Text("Nothing at this level.", Modifier.padding(vertical = 16.dp)) }
        else section(sx, "goals.research.$kind", "${tabs.first { it.first == kind }.second}, level $level", list, itemKey = { it.id }) { g -> GoalRow(vm, d, s, g, extra = "${fmt(g.rp.toLong())} points") }
        item {
            val rpItems = d.items.filter { it.rp > 0 }.sortedBy { it.rp }
            if (rpItems.isNotEmpty()) CollapsibleSection("goals.research.handin", "Hand in for Research Points", "${rpItems.size}") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    for (it in rpItems) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(56.dp)) {
                        ItemIcon(it, it.id, 44.dp)
                        Text("${it.rp} pts", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        val have = s.inv[it.id] ?: 0
                        if (have > 0) Text("have $have", style = MaterialTheme.typography.labelSmall, color = Good)
                    }
                }
            }
        }
    }
}

/** A goal's icon: the furniture piece, the blueprint's product, the first material, or a glyph for quests and projects. */
@Composable
fun GoalIcon(d: GameData, g: Goal, size: androidx.compose.ui.unit.Dp = 40.dp) {
    val product = when {
        g.item != null -> g.item
        g.k == "blueprint" -> matcherFor(d).match(null, g.n.replace(Regex("(?i)\\s*blueprint\\s*$"), ""))
        g.st != null -> null
        else -> null
    }
    Box {
        when {
            g.st != null -> BenchIcon(g.st!!, size)
            product != null -> ItemIcon(d.byId[product], product, size)
            g.g == Groups.QUESTS || g.g == Groups.PROJECTS -> Box(Modifier.size(size).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                Icon(if (g.g == Groups.QUESTS) Icons.Filled.Person else Icons.Filled.Construction, null, tint = MaterialTheme.colorScheme.primary)
            }
            else -> g.req.keys.firstOrNull()?.let { ItemIcon(d.byId[it], it, size) } ?: Box(Modifier.size(size))
        }
        if (g.k == "blueprint") Icon(Icons.Filled.Description, "Blueprint", tint = Color(0xFF7AA2FF),
            modifier = Modifier.align(Alignment.BottomEnd).size(size / 2.6f).background(Color(0xCC000000), CircleShape).padding(1.dp))
    }
}

/**
 * One goal, one control: the star means "saving for it"; swipe left (or the menu) marks it done.
 * Goals ARC Tracker reported done carry a sync badge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalRow(vm: MainViewModel, d: GameData, s: AppState, goal: Goal, extra: String? = null) {
    val st = GoalStates.of(s, goal.id)
    val synced = goal.id in s.syncedDone
    val have = goal.req.count { (id, q) -> (s.inv[id] ?: 0) >= q }
    var expanded by remember { mutableStateOf(false) }
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        if (v == SwipeToDismissBoxValue.EndToStart) vm.setGoalState(goal.id, if (st == GoalState.DONE) GoalState.NONE else GoalState.DONE)
        false
    })
    SwipeToDismissBox(state, enableDismissFromStartToEnd = false, gesturesEnabled = !synced, backgroundContent = {
        Box(Modifier.fillMaxSize().background(if (st == GoalState.DONE) MaterialTheme.colorScheme.surfaceContainerHigh else Good), contentAlignment = Alignment.CenterEnd) {
            Text(if (st == GoalState.DONE) "Not ${doneWord(goal).lowercase()}" else doneWord(goal), fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 20.dp),
                color = if (st == GoalState.DONE) MaterialTheme.colorScheme.onSurface else Color(0xFF00201A))
        }
    }) {
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).clickable { expanded = !expanded }.padding(vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalIcon(d, goal)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(goal.n, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                    val sub = listOfNotNull(
                        if (st == GoalState.DONE) (if (synced) "${doneWord(goal)} · from ARC Tracker" else doneWord(goal)) else if (goal.req.isNotEmpty()) "Have $have of ${goal.req.size}" else null,
                        s.questProgress[goal.id]?.takeIf { st != GoalState.DONE }?.let { (a, b) -> "$a/$b objectives" },
                        extra, goal.pre?.takeIf { goal.g != Groups.RESEARCH && goal.g != Groups.FURNITURE },
                    ).joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall,
                        color = if (st != GoalState.DONE && goal.req.isNotEmpty() && have == goal.req.size) Good else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (st == GoalState.DONE) Icon(Icons.Filled.CheckCircle, doneWord(goal), tint = Good, modifier = Modifier.padding(12.dp).size(20.dp))
                else IconButton({ vm.setGoalState(goal.id, if (st == GoalState.SAVING) GoalState.NONE else GoalState.SAVING) }, enabled = goal.req.isNotEmpty() || st == GoalState.SAVING) {
                    Icon(if (st == GoalState.SAVING) Icons.Filled.Star else Icons.Filled.StarBorder, if (st == GoalState.SAVING) "Saving for it" else "Save for it",
                        tint = if (st == GoalState.SAVING) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (expanded) {
                if (goal.req.isNotEmpty()) Box(Modifier.padding(start = 52.dp, top = 6.dp)) { TileRow(d, goal.req, width = 40.dp, showNames = false) }
                for (x in goal.x) Text("• $x", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 52.dp))
                if (synced) Text("ARC Tracker says this is ${doneWord(goal).lowercase()}, so it updates by itself on every sync.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 52.dp, top = 6.dp))
                else TextButton({ vm.setGoalState(goal.id, if (st == GoalState.DONE) GoalState.NONE else GoalState.DONE) }, Modifier.padding(start = 40.dp)) {
                    Text(if (st == GoalState.DONE) "Mark as not ${doneWord(goal).lowercase()}" else "Mark as ${doneWord(goal).lowercase()}")
                }
            }
        }
    }
}

/** Everything starred, across every kind, with the materials the plan keeps for them. Opened from Today. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingForSheet(vm: MainViewModel, d: GameData, s: AppState, res: Map<String, Int>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Saving for", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
        Box(Modifier.heightIn(max = 640.dp)) {
            GoalList(vm, d, s, res, { it.id in s.goals }, "Everything you starred: quests, projects, research, the workshop and Outpost furniture. The plan keeps their materials.",
                showDone = false, showMaterials = true)
        }
    }
}

@Composable
private fun GoalList(vm: MainViewModel, d: GameData, s: AppState, res: Map<String, Int>, pick: (Goal) -> Boolean, intro: String, showDone: Boolean = true, showMaterials: Boolean = false,
                     groupKey: String? = null, groupOf: ((Goal) -> String)? = null) {
    var q by rememberSaveable { mutableStateOf("") }
    val sx = rememberSections()
    val (open, done) = remember(d, q, s.done, s.goals) {
        val f = Matcher.norm(q)
        d.goals.filter(pick).filter { g -> f.isEmpty() || Matcher.norm(g.n).contains(f) || g.req.keys.any { Matcher.norm(d.byId[it]?.n ?: it).contains(f) } }
            .partition { it.id !in s.done }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        item {
            Text(intro, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(q, { q = it.take(80) }, placeholder = { Text("Search goals or materials") }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            if (open.isEmpty()) Text(if (showMaterials) "Nothing starred yet. Star a quest, project, research, upgrade or piece of furniture." else "Nothing here.",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 12.dp))
        }
        val sorted = open.sortedWith(compareBy({ it.id !in s.goals }, { it.g }, { it.n }))
        if (groupOf != null && groupKey != null && q.isBlank()) {
            // Starred first as their own group, then one collapsible section per trader or project.
            val starred = sorted.filter { it.id in s.goals }
            if (starred.isNotEmpty()) section(sx, "$groupKey.starred", "Saving for", starred, itemKey = { it.id }) { g -> GoalRow(vm, d, s, g) }
            for ((name, list) in sorted.filter { it.id !in s.goals }.groupBy(groupOf).toSortedMap()) {
                section(sx, "$groupKey.$name", name, list, itemKey = { it.id }) { g -> GoalRow(vm, d, s, g) }
            }
        } else items(sorted, key = { it.id }) { g -> GoalRow(vm, d, s, g) }
        if (showDone && done.isNotEmpty()) {
            section(sx, (groupKey ?: "goals") + ".done", done.firstOrNull()?.let(::doneWord) ?: "Done", done, default = false, itemKey = { it.id }) { g -> GoalRow(vm, d, s, g) }
        }
        if (showMaterials) materials(sx, d, s, res)
    }
}

private fun LazyListScope.materials(sx: Sections, d: GameData, s: AppState, res: Map<String, Int>) {
    val list = res.entries.sortedBy { d.byId[it.key]?.n ?: it.key }
    section(sx, "goals.materials", "Materials you need to keep", list, itemKey = { "r_" + it.key }) { (id, need) ->
        val have = s.inv[id] ?: 0
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ItemIcon(d.byId[id], id, 32.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(d.byId[id]?.n ?: id, style = MaterialTheme.typography.bodyMedium)
                Text("Need ${fmt(need)} · have ${fmt(have)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(if (have >= need) "Enough" else "${fmt(need - have)} short", style = MaterialTheme.typography.labelLarge, color = if (have >= need) Good else Warn)
        }
    }
    if (sx.open("goals.materials")) item(key = "materials_note") {
        Text(if (res.isEmpty()) "Nothing yet. Star an upgrade, project, quest or research." else "Totals across everything you starred that isn't done, plus your \"keep\" amounts.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
    }
}
