package app.stashopt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** One screen's help: its one-time tip, the parts its (i) sheet names, and the glossary terms it shows. */
data class ScreenHelp(val id: String, val title: String, val tip: String, val parts: List<Pair<String, String>>, val terms: List<String>)

val GLOSSARY = linkedMapOf(
    "Slot" to "One square of your stash. A stack of an item takes one slot, however many are in it.",
    "Stack size" to "How many of an item fit in one slot. 120 Metal Parts that stack to 50 take 3 slots.",
    "Keep at least" to "An amount the plan never crafts, moves or sells below.",
    "Reserve" to "Materials the plan holds back for the wishes on your Wishlist.",
    "Plan step" to "One thing to do in game: craft, move to Outpost furniture, sell, recycle or hand in.",
    "Synced or manual" to "Synced values come from ARC Tracker and carry a small badge. Manual ones you set, and the next sync can fill them in.",
)

val HELP = mapOf(
    "today" to ScreenHelp("today", "Today", "Your next steps. Swipe right when done, left to stop suggesting one.", listOf(
        "Ring" to "Slots used out of your stash size. The headline says how many the plan frees.",
        "Next steps" to "The five steps that free the most room. Swipe right when done in game, or long-press for options.",
        "Swipe left" to "Stop suggesting that step. Hidden steps and always-kept items show in a row below, where you can bring them back.",
        "Undo" to "A step you mark done stays as a one-line card with Undo until you leave Today.",
        "All steps" to "The full plan: craft, move to Outpost furniture, sell or recycle, hand in. Blueprints, designs and stencils you already learned are first on the sell list.",
        "Sync line" to "When ARC Tracker last read your stash. Pull down to sync again.",
    ), listOf("Slot", "Plan step", "Reserve")),
    "stash" to ScreenHelp("stash", "Stash", "Your items by category. Sort by Biggest category to see what eats space.", listOf(
        "List and Map" to "The same stash as rows or as slots. The map shows one tile per slot.",
        "Sort" to "Game order, Biggest category first, Most slots, Rarity, Value, Plan first, A to Z or Quantity.",
        "Category chips" to "Show only some categories. Tap a header to fold its group.",
        "Row" to "Tap an item to change how many you have or how many to keep.",
        "Sync and paste" to "Pull down to sync from ARC Tracker, or paste a list from the toolbar.",
        "Value" to "What your stash is worth, and how many stacks are in overflow, as ARC Tracker counts them. Tap overflow to see what is waiting.",
        "Loadout" to "What you're taking into a raid, from ARC Tracker. It isn't in your stash.",
    ), listOf("Slot", "Stack size", "Keep at least")),
    "map" to ScreenHelp("map", "Stash map", "Each tile is one slot; marked tiles change with the plan.", listOf(
        "Summary bar" to "How full your stash is, by category. Tap a part to jump to it.",
        "Tiles" to "Each tile is one slot with the item's icon and its stack count. Pinch or use the grid button for 8, 10 or 14 columns.",
        "Corner marks" to "Red: sold or recycled. Blue: moved to furniture. Green: made by a craft.",
        "After the plan" to "Fades the slots the plan frees, so you see what is left.",
        "Filters" to "Freed by the plan, kept for goals, or items spread over several stacks.",
    ), listOf("Slot", "Plan step", "Reserve")),
    "goals" to ScreenHelp("goals", "Goals", "Star a goal and the plan keeps materials for it.", listOf(
        "Segments" to "Wishlist, Quests, Projects, Research and Workshop. Wishlist holds everything you starred, in the order your stash serves it; starred goals also come first in each tab.",
        "Star" to "Puts it on your Wishlist: the plan keeps its materials.",
        "Swipe left" to "Mark it done (Learned, Researched or Built). Done goals fold into a section at the bottom.",
        "Research" to "Like the bench in game: pick a level, then Blueprints, Designs or Research (weapon perks).",
        "From ARC Tracker" to "ARC Tracker reported it, so it updates by itself on every sync.",
    ), listOf("Reserve", "Synced or manual")),
    "outpost" to ScreenHelp("outpost", "Outpost", "Your stash size and Outpost storage, synced when possible.", listOf(
        "Stash size" to "Synced from ARC Tracker. Size looks wrong? opens the picker with Ermal's expansions.",
        "Rooms" to "Rooms installed, worked out from your Research Station level.",
        "Furniture" to "Mark pieces you own, or want to craft. Want to craft keeps their materials like any goal.",
        "Storage" to "Owned shelves, cabinets and racks take trinkets, weapons and recyclables off your stash.",
    ), listOf("Synced or manual", "Reserve")),
)

/** The one-time tip at the top of a screen: one line, Got it and Learn more. Never again once dismissed. */
@Composable
fun TipBanner(id: String, modifier: Modifier = Modifier, onLearnMore: () -> Unit) {
    val prefs = UiPrefs.get(LocalContext.current)
    val seen by prefs.tipsSeen.collectAsState()
    val help = HELP[id] ?: return
    if (id in seen) return
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp), modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lightbulb, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(help.tip, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
            Column(horizontalAlignment = Alignment.End) {
                TextButton({ prefs.seeTip(id) }) { Text("Got it") }
                TextButton({ prefs.seeTip(id); onLearnMore() }) { Text("Learn more") }
            }
        }
    }
}

/** The (i) button in a screen's title bar. */
@Composable
fun HelpButton(onClick: () -> Unit) = IconButton(onClick) { Icon(Icons.Outlined.Info, "About this screen") }

/** The (i) sheet: each part of the screen with the icon it shows, what it does, and a short glossary. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(id: String, onDismiss: () -> Unit) {
    val h = HELP[id] ?: return
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(h.title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            h.parts.forEach { (name, what) ->
                Row(Modifier.padding(vertical = 8.dp)) {
                    PartIcon(name)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        Text(what, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = LocalLook.current.hairline)
            Text("Words you'll see", style = MaterialTheme.typography.titleMedium)
            for (t in h.terms) GLOSSARY[t]?.let {
                Text(t, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val PART_ICONS = mapOf(
    "Ring" to Icons.Filled.DonutLarge, "Next steps" to Icons.Filled.Checklist, "Swipe left" to Icons.Filled.SwipeLeft, "Undo" to Icons.AutoMirrored.Filled.Undo,
    "All steps" to Icons.AutoMirrored.Filled.List, "Sync line" to Icons.Filled.Sync, "List and Map" to Icons.Filled.GridView, "Sort" to Icons.AutoMirrored.Filled.Sort,
    "Category chips" to Icons.Filled.FilterList, "Row" to Icons.Filled.TouchApp, "Sync and paste" to Icons.Filled.ContentPaste, "Summary bar" to Icons.Filled.BarChart,
    "Tiles" to Icons.Filled.Apps, "Corner marks" to Icons.Filled.Bookmark, "After the plan" to Icons.Filled.Opacity, "Filters" to Icons.Filled.FilterAlt,
    "Segments" to Icons.Filled.ViewWeek, "Star" to Icons.Filled.Star, "Research" to Icons.Filled.Science, "From ARC Tracker" to Icons.Filled.Sync,
    "Stash size" to Icons.Filled.Inventory2, "Rooms" to Icons.Filled.MeetingRoom, "Furniture" to Icons.Filled.Chair, "Storage" to Icons.Filled.Inventory,
    "Loadout" to Icons.Filled.Backpack, "Value" to Icons.Filled.Paid,
)

/** The control a help entry is about, as the icon it shows in the app. */
@Composable
private fun PartIcon(name: String) = Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
    Icon(PART_ICONS[name] ?: Icons.Filled.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
}

private data class IntroCard(val icon: ImageVector, val title: String, val body: String)
private val INTRO = listOf(
    IntroCard(Icons.Filled.Inventory2, "Make room in your stash", "Stash Optimizer tells you what to keep, craft, move to your Outpost or sell, so everything fits."),
    IntroCard(Icons.Filled.Sync, "Bring your stash in", "Connect ARC Tracker and the app fills in your stash, workshop, quests and projects by itself. Or type your items in."),
    IntroCard(Icons.Filled.Star, "Star what you're working toward", "Star an upgrade, quest, project or piece of furniture and the plan keeps its materials for it."),
)

/** First launch: three cards, each with Skip. The last leads into setup. */
@Composable
fun IntroScreen(onDone: () -> Unit) {
    val pager = rememberPagerState(pageCount = { INTRO.size })
    val scope = rememberCoroutineScope()
    // The intro is shown before AppRoot's Scaffold, so it needs its own Surface: without it, text with no
    // colour of its own (the card titles) falls back to black, unreadable on the dark themes (2.4.1 fix).
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onDone) { Text("Skip") } }
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            val c = INTRO[i]
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(112.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(c.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
                }
                Spacer(Modifier.height(28.dp))
                Text(c.title, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(c.body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
            repeat(INTRO.size) { i ->
                Box(Modifier.padding(4.dp).size(if (pager.currentPage == i) 10.dp else 8.dp).clip(CircleShape)
                    .background(if (pager.currentPage == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
            }
        }
        val last = pager.currentPage == INTRO.size - 1
        Button({ if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.fillMaxWidth().height(52.dp)) {
            Text(if (last) "Get started" else "Next")
        }
    }
    }
}
