package app.stashopt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.stashopt.core.*

/**
 * ARC Tracker's item page, with the community drop rates by map. ARC Tracker ids are the item name in
 * snake case ("ARC Motion Core" -> arc_motion_core); MetaForge ids don't always follow the name (Wires is wires-recipe).
 */
fun arcTrackerItemUrl(item: GameItem?, id: String): String {
    val slug = item?.n?.lowercase()?.replace(Regex("[^a-z0-9]+"), "_")?.trim('_')?.takeIf { it.isNotEmpty() } ?: id.replace('-', '_')
    return "https://arctracker.io/items/$slug"
}

/**
 * The Wishlist (Goals, first segment): Ready to build, then the wishes in the order the stash
 * serves them (drag the handle to reorder), the merged shopping list with where to look, and
 * what was done this week.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WishlistTab(vm: MainViewModel, d: GameData, s: AppState) {
    val sx = rememberSections()
    val progress = remember(d, s.inv, s.overflow, s.keep, s.goals, s.done, s.wishOrder, s.itemWishes) { Wishlist.allocate(s, d) }
    val (ready, saving) = progress.partition { it.ready }
    val shop = remember(progress) { Wishlist.shopping(progress) }
    val doneNow = remember(s.wishDone, s.done) { Wishlist.recentDone(s, System.currentTimeMillis()) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    // Drag to reorder: a local copy of the order while a finger is down.
    val savingKeys = saving.map { it.wish.key }
    var local by remember(savingKeys) { mutableStateOf(savingKeys) }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragDy by remember { mutableFloatStateOf(0f) }
    // A list that changes mid-drag restarts the drag code without an end call: let the row go.
    LaunchedEffect(savingKeys) { dragKey = null; dragDy = 0f }
    var rowH by remember { mutableFloatStateOf(1f) }
    val byKey = saving.associateBy { it.wish.key }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        item(key = "intro") {
            Text(
                if (progress.isEmpty()) "Nothing on your Wishlist yet. Star a quest, project, research, workshop level or piece of furniture, or add an item to craft."
                else "Your stash goes to the top wish first. Drag \u2261 to change the order. The plan keeps what these need.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        if (ready.isNotEmpty()) section(sx, "wish.ready", "Ready to build", ready, itemKey = { "r_" + it.wish.key }) { p ->
            SwipeWish(vm, p, ready = true) { WishRow(d, p, s, onEdit = { editing = p.wish.key }) { TextButton({ vm.wishDone(p.wish.key) }) { Text("Done") } } }
        }
        val open = sx.open("wish.saving")
        stickyHeader(key = "h_wish.saving") {
            CollapsibleHeader("Saving for", saving.size.toString(), open, { sx.toggle("wish.saving") }, Modifier.background(MaterialTheme.colorScheme.background))
        }
        if (open) {
            items(local, key = { "w_$it" }) { k ->
                val p = byKey[k] ?: return@items
                val dragging = k == dragKey
                val m = Modifier.zIndex(if (dragging) 1f else 0f).graphicsLayer { translationY = if (dragging) dragDy else 0f }
                    .onSizeChanged { if (it.height > 0) rowH = it.height.toFloat() }
                Box(if (dragging) m else m.animateItem()) {
                    SwipeWish(vm, p, ready = false) {
                        WishRow(d, p, s, lifted = dragging, onEdit = { editing = k }) {
                            Icon(Icons.Filled.DragHandle, "Drag to reorder", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp).padding(12.dp).pointerInput(k, savingKeys) {
                                    detectDragGestures(
                                        onDragStart = { dragKey = k; dragDy = 0f },
                                        onDragEnd = { vm.reorderWishes(local); dragKey = null; dragDy = 0f },
                                        onDragCancel = { dragKey = null; dragDy = 0f; local = savingKeys },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragDy += amount.y
                                            val i = local.indexOf(k)
                                            if (dragDy > rowH / 2 && i in 0 until local.lastIndex) {
                                                local = local.toMutableList().apply { add(i + 1, removeAt(i)) }; dragDy -= rowH
                                            } else if (dragDy < -rowH / 2 && i > 0) {
                                                local = local.toMutableList().apply { add(i - 1, removeAt(i)) }; dragDy += rowH
                                            }
                                        },
                                    )
                                })
                        }
                    }
                }
            }
            item(key = "add_wish") {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { adding = true }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AddCircle, null, tint = MaterialTheme.colorScheme.primary)
                    Text("Add an item to craft or collect", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
        if (shop.isNotEmpty()) shopping(sx, d, s, shop)
        if (doneNow.isNotEmpty()) section(sx, "wish.done", "Done this week", doneNow.entries.toList(), default = false, itemKey = { "d_" + it.key }) { (k, at) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, tint = Good, modifier = Modifier.size(24.dp))
                Text(Wishlist.name(d, k), Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text(daysAgo(at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (adding) AddWishSheet(vm, d, s) { adding = false }
    editing?.let { k ->
        if (Wishlist.isItem(k)) WishCountSheet(vm, d, s, k.removePrefix(Wishlist.ITEM)) { editing = null }
        else { d.goalById[k]?.let { g -> GoalWishSheet(vm, d, s, g) { editing = null } } ?: run { editing = null } }
    }
}

private fun daysAgo(at: Long): String {
    val days = ((System.currentTimeMillis() - at) / 86_400_000L).toInt()
    return when (days) { 0 -> "Today"; 1 -> "Yesterday"; else -> "$days days ago" }
}

/** Swipe right on a ready wish to mark it done; swipe left on any wish to take it off the list (Undo in the toast). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeWish(vm: MainViewModel, p: Wishlist.Progress, ready: Boolean, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> if (ready) vm.wishDone(p.wish.key)
            SwipeToDismissBoxValue.EndToStart -> vm.removeWish(p.wish.key)
            else -> {}
        }
        false
    })
    SwipeToDismissBox(state, enableDismissFromStartToEnd = ready, backgroundContent = {
        val toDone = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
        Box(Modifier.fillMaxSize().background(if (toDone) Good else MaterialTheme.colorScheme.error), contentAlignment = if (toDone) Alignment.CenterStart else Alignment.CenterEnd) {
            Text(if (toDone) "Done" else "Remove", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp),
                color = if (toDone) Color(0xFF00201A) else MaterialTheme.colorScheme.onError)
        }
    }) { content() }
}

/** The wish's icon inside its progress ring; [waiting] (2.4) = with overflow, drawn lighter after the solid part. */
@Composable
fun WishIcon(d: GameData, w: Wishlist.Wish, fraction: Float, size: Dp = 48.dp, waiting: Float = fraction) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val solid = if (fraction >= 1f) Good else MaterialTheme.colorScheme.primary
        if (waiting > fraction) CircularProgressIndicator(progress = { waiting }, Modifier.fillMaxSize(), strokeWidth = 3.dp,
            color = solid.copy(alpha = 0.35f), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
        CircularProgressIndicator(progress = { fraction }, Modifier.fillMaxSize(), strokeWidth = 3.dp, color = solid,
            trackColor = if (waiting > fraction) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHighest)
        val inner = size - 12.dp
        val g = w.goal; val it = w.item
        when {
            g != null -> GoalIcon(d, g, inner)
            it != null -> ItemIcon(it, it.id, inner)
        }
    }
}

fun wishTitle(p: Wishlist.Progress) = p.wish.name + if (p.wish.item != null) " \u00d7" + fmt(p.wish.count) else ""

fun wishSubtitle(d: GameData, p: Wishlist.Progress): String = when {
    p.ready -> listOfNotNull("Ready", p.wish.goal?.pre).joinToString(" · ")
    p.waitingOnly -> listOfNotNull("Waiting on overflow", p.wish.goal?.pre).joinToString(" · ")
    else -> listOfNotNull(
        "Needs ${fmt(p.short)} more",
        p.waiting.values.sum().takeIf { it > 0 }?.let { "${fmt(it)} in overflow" },
        p.sharedWith.entries.firstOrNull()?.let { (id, who) -> "${d.byId[id]?.n ?: id} goes to ${who.first()} first" },
        p.wish.goal?.pre,
    ).joinToString(" · ")
}

@Composable
private fun WishRow(d: GameData, p: Wishlist.Progress, s: AppState, lifted: Boolean = false, onEdit: () -> Unit, trailing: @Composable () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(if (lifted) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background)
        .clickable { expanded = !expanded }.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WishIcon(d, p.wish, p.fraction, waiting = p.withWaiting)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(wishTitle(p), style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                Text(wishSubtitle(d, p), style = MaterialTheme.typography.bodySmall, maxLines = 2,
                    color = if (p.ready) Good else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing()
        }
        if (expanded) {
            val show = if (p.ready) p.wish.req else p.missing
            if (show.isNotEmpty()) {
                Text(if (p.ready) "Uses" else "Still to find", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 60.dp, top = 6.dp))
                Box(Modifier.padding(start = 60.dp, top = 4.dp)) { TileRow(d, show, width = 44.dp, showNames = false) }
            }
            if (p.waiting.isNotEmpty()) {
                Text("In overflow, usable once it reaches your stash", style = MaterialTheme.typography.labelMedium, color = Warn,
                    modifier = Modifier.padding(start = 60.dp, top = 6.dp))
                Box(Modifier.padding(start = 60.dp, top = 4.dp)) { TileRow(d, p.waiting, width = 44.dp, showNames = false) }
            }
            p.wish.goal?.x?.forEach { x -> Text("• $x", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 60.dp)) }
            TextButton(onEdit, Modifier.padding(start = 48.dp)) { Text(if (p.wish.item != null) "Change how many" else "Details") }
        }
    }
}

private fun LazyListScope.shopping(sx: Sections, d: GameData, s: AppState, shop: List<Wishlist.ShopLine>) {
    section(sx, "wish.shop", "Shopping list", shop, itemKey = { "s_" + it.itemId }) { line ->
        val it = d.byId[line.itemId]
        val uri = LocalUriHandler.current
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ItemIcon(it, line.itemId, 40.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(it?.n ?: line.itemId, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text("${fmt(line.missing)} short" + (if (line.waiting > 0) " · ${fmt(line.waiting)} in overflow" else "") + " · for " + line.forWishes.distinct().joinToString(", "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                Wishlist.lootHint(it)?.let { h -> Text(h, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1) }
            }
            IconButton({ runCatching { uri.openUri(arcTrackerItemUrl(it, line.itemId)) } }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, "Drop rates by map on ARC Tracker", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (sx.open("wish.shop")) item(key = "shop_note") {
        Text("Where to look comes from the game data. Tap \u2197 for ARC Tracker's drop rates by map.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
    }
}

/** Search any item, then pick how many to wish for. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddWishSheet(vm: MainViewModel, d: GameData, s: AppState, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<String?>(null) }
    picked?.let { WishCountSheet(vm, d, s, it, onDismiss); return }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).heightIn(min = 320.dp)) {
            Text("Add to Wishlist", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(q, { q = it.take(80) }, placeholder = { Text("Type its name") }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(search(d, q, 30), key = { it.id }) { it ->
                    ListItem(
                        leadingContent = { ItemIcon(it, it.id, 40.dp) },
                        headlineContent = { Text(it.n) }, supportingContent = { Text(if (it.rc.isNullOrEmpty()) "Collect" else "Craft") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { picked = it.id },
                    )
                }
            }
        }
    }
}

/** How many of an item to wish for, and what that takes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WishCountSheet(vm: MainViewModel, d: GameData, s: AppState, id: String, onDismiss: () -> Unit) {
    val it = d.byId[id] ?: run { onDismiss(); return }
    val had = s.itemWishes[id] ?: 0
    var n by rememberSaveable(id) { mutableIntStateOf(if (had > 0) had else it.q.coerceAtLeast(1)) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ItemIcon(it, id, 56.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(it.n, style = MaterialTheme.typography.titleLarge)
                    Text(if (it.rc.isNullOrEmpty()) "Collect it" else "Craft it" + if (it.q > 1) ", ${it.q} a craft" else "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconButton({ n = (n - 1).coerceAtLeast(1) }, Modifier.size(48.dp)) { Icon(Icons.Filled.Remove, "One less") }
                NumberField(n, { v -> n = v.coerceAtLeast(1) }, "How many you want", Modifier.weight(1f))
                FilledTonalIconButton({ n += 1 }, Modifier.size(48.dp)) { Icon(Icons.Filled.Add, "One more") }
            }
            val req = Wishlist.itemReq(d, id, n)
            if (req.isNotEmpty() && !(req.size == 1 && req.containsKey(id))) {
                Text("Takes", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                Box(Modifier.padding(top = 4.dp)) { TileRow(d, req, width = 52.dp) }
            }
            Button({ vm.setItemWish(id, n); onDismiss() }, Modifier.fillMaxWidth().padding(top = 16.dp)) { Text(if (had > 0) "Save" else "Add to Wishlist") }
            if (had > 0) TextButton({ vm.setItemWish(id, 0); onDismiss() }, Modifier.fillMaxWidth()) { Text("Remove from Wishlist", color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** A goal wish: what it takes, and the actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalWishSheet(vm: MainViewModel, d: GameData, s: AppState, g: Goal, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalIcon(d, g, 56.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(g.n, style = MaterialTheme.typography.titleLarge)
                    Text(g.g, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (g.req.isNotEmpty()) Box(Modifier.padding(top = 12.dp)) { TileRow(d, g.req, width = 52.dp) }
            g.pre?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
            InsetGroup(Modifier.padding(top = 16.dp)) {
                row { InsetRow("Mark as ${doneWord(g).lowercase()}", icon = Icons.Filled.CheckCircle, onClick = { vm.wishDone(g.id); onDismiss() }) }
                row { InsetRow("Remove from Wishlist", destructive = true, onClick = { vm.removeWish(g.id); onDismiss() }) }
            }
        }
    }
}

/** Today: the top three wishes with their rings, and a way into the whole list. */
@Composable
fun WishlistCard(d: GameData, s: AppState, modifier: Modifier = Modifier, open: () -> Unit) {
    val progress = remember(d, s.inv, s.overflow, s.keep, s.goals, s.done, s.wishOrder, s.itemWishes) { Wishlist.allocate(s, d) }
    if (progress.isEmpty()) return
    val ready = progress.count { it.ready }
    AppCard(modifier.clickable(onClick = open)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Wishlist", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${progress.size} wish${if (progress.size == 1) "" else "es"}" + if (ready > 0) " · $ready ready to build" else "",
                        style = MaterialTheme.typography.bodySmall, color = if (ready > 0) Good else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("See all", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
            }
            for (p in progress.take(3)) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                WishIcon(d, p.wish, p.fraction, 40.dp, waiting = p.withWaiting)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(wishTitle(p), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text(if (p.ready) "Ready to build" else if (p.waitingOnly) "Waiting on overflow" else "Needs ${fmt(p.short)} more", style = MaterialTheme.typography.bodySmall,
                        color = if (p.ready) Good else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

/** The whole Wishlist in a sheet, opened from Today. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WishlistSheet(vm: MainViewModel, d: GameData, s: AppState, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        Text("Wishlist", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
        Box(Modifier.heightIn(max = 680.dp)) { WishlistTab(vm, d, s) }
    }
}
