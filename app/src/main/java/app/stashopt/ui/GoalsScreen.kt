@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.stashopt.ui

import androidx.compose.foundation.clickable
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

@Composable
fun GoalsScreen(vm: MainViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val c by vm.computed.collectAsStateWithLifecycle()
    val d = data ?: return
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val res = c?.plan?.reserve ?: emptyMap()
    Column(Modifier.fillMaxSize()) {
        TabRow(tab) {
            Tab(tab == 0, { tab = 0 }, text = { Text("Workshop") })
            Tab(tab == 1, { tab = 1 }, text = { Text("Goals") })
            Tab(tab == 2, { tab = 2 }, text = { Text("Research") })
        }
        when (tab) {
            0 -> WorkshopTab(vm, d, s, res)
            1 -> GoalList(vm, d, s, res, setOf(Groups.OUTPOST, Groups.PROJECTS, Groups.QUESTS),
                "Tick the Outpost rooms, projects and quests you're saving for. The plan keeps enough materials for them. Mark one Done when you finish it.",
                "Search rooms, projects, quests")
            else -> ResearchTab(vm, d, s, res)
        }
    }
}

private fun levelText(l: Int?) = when (l) { null -> "Don't know"; 0 -> "Not built"; else -> "Level $l" }

@Composable
private fun WorkshopTab(vm: MainViewModel, d: GameData, s: AppState, res: Map<String, Int>) {
    val note by vm.hideoutNote.collectAsStateWithLifecycle()
    val keys by vm.keys.collectAsStateWithLifecycle()
    val hasArc = keys[app.stashopt.security.KeyKind.ARC_APP]?.set == true && keys[app.stashopt.security.KeyKind.ARC_USER]?.set == true
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text("Set each station's level. The plan then only suggests crafts you can make, and shows what the next upgrade needs.", style = MaterialTheme.typography.bodySmall)
            if (d.stations.isEmpty()) DataMissingNote(vm, "Workshop stations aren't in your game data yet. Update game data to see your stations and levels.")
            else if (hasArc) OutlinedButton({ vm.readHideoutLevels() }, Modifier.padding(top = 6.dp)) { Text("Read my levels from ARC Tracker") }
            if (d.stations.isNotEmpty()) note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Warn, modifier = Modifier.padding(top = 4.dp)) }
        }
        items(d.stations, key = { "st_" + it.id }) { st -> StationCard(vm, d, s, st) }
        if (d.workshopAt > 0) item {
            Text("Workshop costs: ${d.workshopSource}, ${java.text.DateFormat.getDateInstance().format(java.util.Date(d.workshopAt))}.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
        }
        materials(d, s, res)
    }
}

@Composable
private fun StationCard(vm: MainViewModel, d: GameData, s: AppState, st: Station) {
    val level = s.bench[st.id]
    val ups = remember(d, st.id) { d.goals.filter { it.st == st.id }.sortedBy { it.lv } }
    val crafts = remember(d, st.id) { d.items.filter { st.id in it.b }.groupBy { it.bl }.toSortedMap() }
    var showAll by remember { mutableStateOf(false) }
    var showCrafts by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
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
                    Box {
                        OutlinedButton({ open = true }) { Text(levelText(level)) }
                        DropdownMenu(open, { open = false }) {
                            DropdownMenuItem({ Text("Don't know") }, { vm.setStationLevel(st.id, null); open = false })
                            DropdownMenuItem({ Text("Not built") }, { vm.setStationLevel(st.id, 0); open = false })
                            for (i in 1..st.max) DropdownMenuItem({ Text("Level $i") }, { vm.setStationLevel(st.id, i); open = false })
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
            Checkbox(on, { vm.toggleGoal(g.id) })
            Text("Keep these materials for it", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ResearchTab(vm: MainViewModel, d: GameData, s: AppState, res: Map<String, Int>) {
    var kind by rememberSaveable { mutableStateOf("blueprint") }
    val pts = s.inv.entries.sumOf { (id, q) -> (d.byId[id]?.rp ?: 0).toLong() * q }
    val need = d.goals.filter { it.g == Groups.RESEARCH && it.id in s.goals && it.id !in s.done }.sumOf { it.rp.toLong() }
    val all = remember(d) { d.goals.filter { it.g == Groups.RESEARCH } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text("Each research costs Research Points and materials. Tick what you want and the plan keeps the materials.", style = MaterialTheme.typography.bodySmall)
            if (all.isEmpty() || d.items.none { it.rp > 0 }) DataMissingNote(vm, "Research isn't fully in your game data yet, so research books may show as unknown. Update game data to add it.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                Card(Modifier.weight(1f)) { Column(Modifier.padding(10.dp)) { Text(fmt(pts), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Text("points in your research items", style = MaterialTheme.typography.labelSmall) } }
                Card(Modifier.weight(1f)) { Column(Modifier.padding(10.dp)) { Text(fmt(need), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (need > pts) Warn else Good); Text("points for what you ticked", style = MaterialTheme.typography.labelSmall) } }
            }
            val rpItems = d.items.filter { it.rp > 0 }.sortedBy { it.rp }
            if (rpItems.isNotEmpty()) {
                Text("Hand these in at the Research Station for points:", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    for (it in rpItems) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(56.dp)) {
                        ItemIcon(it, it.id, 44.dp)
                        Text("${it.rp} pts", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        val have = s.inv[it.id] ?: 0
                        if (have > 0) Text("have $have", style = MaterialTheme.typography.labelSmall, color = Good)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((k, label) in listOf("blueprint" to "Blueprints", "perk" to "Perks", "design" to "Designs")) {
                    FilterChip(kind == k, { kind = k }, { Text("$label (${all.count { it.k == k }})") })
                }
            }
        }
        val list = all.filter { it.k == kind }.groupBy { it.lv }.toSortedMap()
        for ((lv, gs) in list) {
            item(key = "rl_$kind$lv") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)) {
                    BenchIcon("research_station", 28.dp, Modifier.padding(end = 8.dp))
                    Text("Research Station level $lv", style = MaterialTheme.typography.titleMedium)
                }
            }
            items(gs, key = { it.id }) { g -> GoalRow(vm, d, s, g, extra = "${fmt(g.rp.toLong())} points") }
        }
    }
}

@Composable
private fun GoalRow(vm: MainViewModel, d: GameData, s: AppState, goal: Goal, extra: String? = null) {
    val on = goal.id in s.goals
    val done = goal.id in s.done
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { vm.toggleGoal(goal.id) }.padding(vertical = 4.dp)) {
        Checkbox(on, { vm.toggleGoal(goal.id) }, enabled = goal.req.isNotEmpty() || on)
        Column(Modifier.weight(1f)) {
            Text(goal.n)
            val sub = listOfNotNull(extra, goal.pre?.takeIf { goal.g != Groups.RESEARCH }).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall)
            if (goal.req.isNotEmpty()) Box(Modifier.padding(top = 4.dp)) { TileRow(d, goal.req, width = 40.dp, showNames = false) }
            for (x in goal.x) Text("• $x", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilterChip(done, { vm.toggleDone(goal.id) }, { Text("Done") }, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun GoalList(vm: MainViewModel, d: GameData, s: AppState, res: Map<String, Int>, groupsShown: Set<String>, intro: String, hint: String) {
    var q by remember { mutableStateOf("") }
    val open = remember { mutableStateMapOf<String, Boolean>() }
    val groups = remember(d, q) {
        val f = Matcher.norm(q)
        d.goals.filter { it.g in groupsShown }
            .filter { g -> f.isEmpty() || Matcher.norm(g.n).contains(f) || g.req.keys.any { Matcher.norm(d.byId[it]?.n ?: it).contains(f) } }.groupBy { it.g }
            .toList().sortedBy { (g, _) -> listOf(Groups.OUTPOST, Groups.PROJECTS, Groups.QUESTS).indexOf(g) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text(intro, style = MaterialTheme.typography.bodySmall)
            val missing = listOfNotNull(
                "Outpost rooms".takeIf { Groups.OUTPOST in groupsShown && d.goals.none { it.g == Groups.OUTPOST } },
                "projects".takeIf { Groups.PROJECTS in groupsShown && d.goals.none { it.g == Groups.PROJECTS } },
                "quests".takeIf { Groups.QUESTS in groupsShown && d.goals.none { it.g == Groups.QUESTS } },
            )
            if (missing.isNotEmpty()) DataMissingNote(vm, "${missing.joinToString(" and ").replaceFirstChar { it.uppercase() }} aren't in your game data yet. Update game data to add them.")
            OutlinedTextField(q, { q = it.take(80) }, label = { Text(hint) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        }
        for ((g, gs) in groups) {
            val ticked = gs.count { it.id in s.goals }
            val isOpen = open[g] ?: (q.isNotEmpty() || ticked > 0)
            item(key = "h_$g") {
                ListItem(
                    headlineContent = { Text(g, fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text("$ticked ticked of ${gs.size}") },
                    trailingContent = { Text(if (isOpen) "Hide" else "Show") },
                    modifier = Modifier.clickable { open[g] = !isOpen },
                )
            }
            if (isOpen) items(gs, key = { it.id }) { goal -> GoalRow(vm, d, s, goal) }
        }
        materials(d, s, res)
    }
}

private fun LazyListScope.materials(d: GameData, s: AppState, res: Map<String, Int>) {
    item { SectionTitle("Materials you need to keep") }
    item { Text("Totals across everything you ticked that isn't done, plus your \"keep\" amounts.", style = MaterialTheme.typography.bodySmall) }
    if (res.isEmpty()) item { Text("Nothing yet. Tick an upgrade, project, quest or research.", Modifier.padding(vertical = 8.dp)) }
    else {
        item {
            Row(Modifier.padding(vertical = 4.dp)) {
                Text("Item", Modifier.weight(2f), fontWeight = FontWeight.SemiBold)
                Text("Need", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("Have", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("Short", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            }
        }
        items(res.entries.sortedBy { d.byId[it.key]?.n ?: it.key }, key = { "r_" + it.key }) { (id, need) ->
            val have = s.inv[id] ?: 0
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(2f), verticalAlignment = Alignment.CenterVertically) { ItemIcon(d.byId[id], id, 28.dp); Text("  " + (d.byId[id]?.n ?: id)) }
                Text(fmt(need), Modifier.weight(1f))
                Text(fmt(have), Modifier.weight(1f))
                Text(if (have >= need) "Enough" else fmt(need - have), Modifier.weight(1f), color = if (have >= need) Good else Warn)
            }
        }
    }
}
