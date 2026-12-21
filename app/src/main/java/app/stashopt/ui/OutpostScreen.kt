package app.stashopt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stashopt.core.*

private enum class FurnFilter(val label: String) { ALL("All"), OWN("Own it"), WANT("Wishlist"), STORAGE("Storage") }
private val STORAGE_KINDS = setOf("stash", "cabinet", "shelves", "wardrobe", "weapon-display")
private val KIND_LABEL = mapOf("stash" to "Stashes", "cabinet" to "Cabinets", "shelves" to "Shelves", "wardrobe" to "Wardrobes", "weapon-display" to "Weapon racks",
    "sofa" to "Sofas", "chair" to "Chairs", "stool" to "Stools", "table" to "Tables", "bed" to "Beds", "lamp" to "Lamps", "plant" to "Plants", "instrument" to "Instruments", "junk" to "Debris")

/** Outpost: stash size, rooms, the furniture catalogue with Own it / Want to craft, and storage. */
@Composable
fun OutpostScreen(vm: MainViewModel, openHelp: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val d = data ?: return
    var filter by rememberSaveable { mutableStateOf(FurnFilter.ALL) }
    val furniture = remember(d) { d.goals.filter { it.g == Groups.FURNITURE } }
    val rooms = remember(d) { d.goals.filter { it.g == Groups.OUTPOST } }
    val shown = furniture.filter { g ->
        when (filter) {
            FurnFilter.ALL -> true
            FurnFilter.OWN -> g.id in s.owned
            FurnFilter.WANT -> g.id in s.goals
            FurnFilter.STORAGE -> g.k in STORAGE_KINDS
        }
    }.groupBy { it.k ?: "other" }.toList().sortedBy { (k, _) -> if (k in STORAGE_KINDS) 0 else 1 }

    val outpostNote by vm.outpostNote.collectAsStateWithLifecycle()
    val needsCode by vm.outpostNeedsCode.collectAsStateWithLifecycle()
    val synced = s.outpostStats != null && s.outpostFrom.isNotEmpty()
    val sx = rememberSections()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        item {
            TipBanner("outpost", Modifier.padding(bottom = 8.dp), openHelp)
            if (synced) OutpostWorthCard(vm, s, Modifier.padding(bottom = 12.dp))
            if (outpostNote != null || s.outpostCode.isEmpty()) OutpostCodeCard(vm, outpostNote, Modifier.padding(bottom = 12.dp))
            CollapsibleSection("outpost.size", "Stash size", "${s.slots}") { StashSizeCard(vm, s) }
        }
        section(sx, "outpost.rooms", "Rooms", rooms, count = "${rooms.count { it.id in s.done } + 1} of ${rooms.size + 1}", itemKey = { it.id }) { g -> GoalRow(vm, d, s, g) }
        if (sx.open("outpost.rooms")) item(key = "rooms_note") {
            val rs = s.bench["research_station"]
            if (synced) Text("From your Outpost on ARC Tracker: ${s.outpostStats?.rooms ?: 0} of 4 rooms installed.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Text(if (rs != null) "Worked out from your Research Station level $rs: one room per level." else "Set your Research Station level on Goals → Workshop, or sync, and rooms fill in.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            SectionTitle("Furniture")
            Text(if (synced) "Counts come from your Outpost on ARC Tracker. Change one by hand and yours stays until that piece changes in the game. Star a piece to put it on your Wishlist: the plan keeps its materials."
                else "Count your furniture here: tap Own it, then + for each extra piece. Or sync it from ARC Tracker with your Outpost code above. Star a piece to put it on your Wishlist: the plan keeps its materials.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!synced && s.owned.isEmpty() && furniture.any { it.how?.contains('S') == true }) AppCard(Modifier.padding(top = 8.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Got the starter furniture?", style = MaterialTheme.typography.titleMedium)
                    Text("The Outpost Migration gives ${furniture.count { it.how?.contains('S') == true }} pieces. Mark them all as owned in one go.",
                        style = MaterialTheme.typography.bodySmall)
                    Button({ vm.ownStarters() }, Modifier.padding(top = 8.dp)) { Text("Mark starter pieces as owned") }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (f in FurnFilter.entries) {
                    val n = when (f) { FurnFilter.OWN -> s.owned.sumOf { s.ownedQty[it] ?: 1 }; FurnFilter.WANT -> furniture.count { it.id in s.goals }; else -> null }
                    FilterChip(filter == f, { filter = f }, { Text(if (n != null && n > 0) "${f.label} ($n)" else f.label) })
                }
            }
            if (furniture.isEmpty()) Text("The furniture catalogue isn't in your game data yet. Update game data in Settings.", Modifier.padding(vertical = 8.dp))
            else if (shown.isEmpty()) Text("Nothing here yet.", Modifier.padding(vertical = 8.dp))
        }
        for ((kind, list) in shown) {
            // The catalogue is 100+ pieces: each kind starts closed, except while a filter narrows it down.
            section(sx, "outpost.furn.$kind", KIND_LABEL[kind] ?: kind.replaceFirstChar { it.uppercase() }, list.sortedBy { it.n }, default = filter != FurnFilter.ALL,
                itemKey = { it.id }) { g -> FurnitureRow(vm, d, s, g) }
        }
        item { CollapsibleSection("outpost.storage", "Storage") { StorageSection(vm, d, s) }; Spacer(Modifier.height(24.dp)) }
    }
}

/** "Own ×3" with − and +: how many of a piece you own. Down to 0 means not owned. */
@Composable
private fun OwnedStepper(n: Int, set: (Int) -> Unit) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ set(n - 1) }, Modifier.size(36.dp)) { Icon(Icons.Filled.Remove, "One less", Modifier.size(18.dp)) }
            Text("Own ×$n", style = MaterialTheme.typography.labelLarge)
            IconButton({ set(n + 1) }, Modifier.size(36.dp), enabled = n < 50) { Icon(Icons.Filled.Add, "One more", Modifier.size(18.dp)) }
        }
    }
}

/** A furniture piece: icon, how it is unlocked, its materials, and Own it / Want to craft. */
@Composable
private fun FurnitureRow(vm: MainViewModel, d: GameData, s: AppState, g: Goal) {
    val own = g.id in s.owned
    val want = g.id in s.goals
    var open by remember { mutableStateOf(false) }
    val designNeeded = g.how == "R"
    val rs = s.bench["research_station"] ?: 0
    Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoalIcon(d, g, 44.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(g.n, style = MaterialTheme.typography.bodyLarge)
                val fromArc = s.furnSynced[g.id]?.let { it > 0 && it == (if (own) s.ownedQty[g.id] ?: 1 else 0) } == true
                val setByYou = s.furnSynced.isNotEmpty() && !fromArc && own
                val tag = when { fromArc -> "From ARC Tracker"; setByYou -> "Set by you"; else -> null }
                Text(listOfNotNull(tag, g.pre).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            if (designNeeded && !own && rs < g.lv) Icon(Icons.Filled.Lock, "Design needs Research Station level ${g.lv}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        // Synced from the Outpost: the count is read-only until the row is opened (Edit).
        val synced = s.outpostFrom.isNotEmpty()
        Row(Modifier.padding(start = 56.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (synced && !open) Text(if (own) "Own ×${s.ownedQty[g.id] ?: 1}" else "Not owned", style = MaterialTheme.typography.labelLarge,
                color = if (own) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            else if (!own) FilterChip(false, { vm.setOwned(g.id, true) }, { Text("Own it") })
            else OwnedStepper(s.ownedQty[g.id] ?: 1) { n -> vm.setOwnedQty(g.id, n) }
            FilterChip(want, { vm.setGoalState(g.id, if (want) GoalState.NONE else GoalState.SAVING) }, { Text("Wishlist") }, leadingIcon = { Icon(if (want) Icons.Filled.Star else Icons.Filled.StarBorder, null, Modifier.size(18.dp)) }, enabled = !own)
        }
        if (open || want) {
            if (g.req.isNotEmpty()) Box(Modifier.padding(start = 56.dp, top = 6.dp)) { TileRow(d, g.req, width = 40.dp, showNames = false) }
            if (designNeeded && !own) Text(
                if (rs >= g.lv) "Research its design at the Research Station (${fmt(g.rp)} points), then craft it."
                else "Its design needs Research Station level ${g.lv} and ${fmt(g.rp)} points. Find it under Goals → Research.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 56.dp, top = 4.dp),
            )
        }
    }
}

private val TIER_NAMES = mapOf("citadel" to "Citadel")

/** Outpost at a glance, from the last Outpost sync: rooms, furniture, stations and worth, like the header on arctracker.io. */
@Composable
private fun OutpostWorthCard(vm: MainViewModel, s: AppState, modifier: Modifier = Modifier) {
    val o = s.outpostStats ?: return
    AppCard(modifier) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your Outpost", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (o.tier.isNotEmpty()) Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(TIER_NAMES[o.tier] ?: o.tier.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                for ((label, v) in listOf("Rooms" to fmt(o.rooms), "Furniture" to fmt(o.furniture), "Stations" to fmt(o.stations), "Worth" to fmtShortL(o.worth))) {
                    Column(Modifier.weight(1f)) {
                        Text(v, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            val how = if (s.outpostCode.isNotEmpty()) "public Outpost ${s.outpostCode}" else "ARC Tracker"
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("From $how · ${syncedAgo(o.at)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (s.outpostFrom == "code") TextButton({ vm.setOutpostCode("") }) { Text("Stop syncing") }
            }
        }
    }
}

/** 22,062,573 -> "22.1M" for the worth tile. */
private fun fmtShortL(n: Long): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.getDefault(), "%.1fM", n / 1_000_000.0)
    n >= 10_000 -> "${n / 1000}k"
    else -> fmt(n)
}

/**
 * The one way to sync the Outpost: ARC Tracker shares an Outpost with apps only once it is public,
 * through its 8-letter code. Three numbered steps, a field with Paste, and plain words that anyone
 * with the code can look around.
 */
@Composable
private fun OutpostCodeCard(vm: MainViewModel, note: String?, modifier: Modifier = Modifier) {
    var code by rememberSaveable { mutableStateOf("") }
    @Suppress("DEPRECATION") val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    var hidden by rememberSaveable { mutableStateOf(false) }
    if (hidden && note == null) return
    AppCard(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text("Sync your furniture", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Warn, modifier = Modifier.padding(top = 4.dp))
            for ((i, step) in listOf("On arctracker.io, open Outposts.", "Tap Make your Outpost public.", "Copy its 8-letter code and paste it here.").withIndex()) {
                Row(Modifier.padding(top = 6.dp)) {
                    Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(20.dp))
                    Text(step, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text("Anyone with the code can look around your Outpost. Furniture, rooms and station levels then update on every sync.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            OutlinedTextField(code, { code = it.take(40) }, Modifier.fillMaxWidth().padding(top = 10.dp), singleLine = true,
                label = { Text("Outpost code") }, placeholder = { Text("XFCUESZG") },
                trailingIcon = { TextButton({ clip.getText()?.text?.let { t -> code = t.trim().take(40) } }) { Text("Paste") } })
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ vm.setOutpostCode(code) }, enabled = OutpostSync.code(code) != null) { Text("Sync Outpost") }
                if (note == null) TextButton({ hidden = true }) { Text("Not now") }
            }
        }
    }
}
