package com.stashoptimizer.ui.screens.load

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.core.model.Slots
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.paste.ItemMatcher
import com.stashoptimizer.core.paste.PasteParser
import com.stashoptimizer.core.paste.ReviewList
import com.stashoptimizer.data.arc.ArcResult
import com.stashoptimizer.data.arc.ArcSyncRepository
import com.stashoptimizer.data.arc.SyncReview
import com.stashoptimizer.data.arc.UnmatchedLine
import com.stashoptimizer.data.keys.SecureKeyStore
import com.stashoptimizer.data.plan.PlanEngine
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.prefs.AppSettings
import com.stashoptimizer.data.state.StateRepository
import com.stashoptimizer.ui.common.Muted
import com.stashoptimizer.ui.common.NumberDialog
import com.stashoptimizer.ui.common.UiMessages
import com.stashoptimizer.ui.common.Warning
import com.stashoptimizer.ui.common.ago
import com.stashoptimizer.ui.common.fmt
import com.stashoptimizer.ui.common.plural
import com.stashoptimizer.ui.components.ButtonKind
import com.stashoptimizer.ui.components.HudPanel
import com.stashoptimizer.ui.components.SectionHeader
import com.stashoptimizer.ui.components.StashButton
import com.stashoptimizer.ui.components.StashDialog
import com.stashoptimizer.ui.components.StashIconButton
import com.stashoptimizer.ui.components.StashSearchField
import com.stashoptimizer.ui.components.StashTopBar
import com.stashoptimizer.ui.components.SyncPanel
import com.stashoptimizer.ui.navigation.TopLevelRoute
import com.stashoptimizer.ui.theme.Stash
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A list waiting for "check before saving". [sync] is set when it came from ARC Tracker. */
data class Review(
    val source: String,
    val rows: Map<String, Int>,
    val unmatched: List<String>,
    val sync: SyncReview? = null,
)

@HiltViewModel
class LoadViewModel @Inject constructor(
    private val engine: PlanEngine,
    private val sync: ArcSyncRepository,
    private val state: StateRepository,
    private val messages: UiMessages,
    keyStore: SecureKeyStore,
    prefs: AppPrefs,
) : ViewModel() {
    val paste = MutableStateFlow("")
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()
    private val _review = MutableStateFlow<Review?>(null)
    val review: StateFlow<Review?> = _review.asStateFlow()
    val hasKeys: StateFlow<Boolean> = keyStore.status.map { it.complete }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val settings: StateFlow<AppSettings> = prefs.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())
    val items: StateFlow<Map<String, Item>> = engine.snapshot.filterNotNull().map { it.itemsById }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun syncNow() = viewModelScope.launch {
        _busy.value = true
        _syncError.value = null
        when (val r = sync.fetch()) {
            is ArcResult.Ok -> {
                val v = r.value
                val label = "From ARC Tracker" + (v.readFromGameAt?.let { " (read from your game ${ago(it)})" } ?: "")
                _review.value = Review(label, v.rows, v.unmatched.filterNot { it.hasId }.map { it.name }, v)
            }
            is ArcResult.Failed -> _syncError.value = r.error.message
        }
        _busy.value = false
    }

    fun checkPaste() = viewModelScope.launch {
        val snap = engine.snapshot.filterNotNull().first()
        val rows = PasteParser.parse(paste.value, ItemMatcher(snap.items))
        if (rows.isEmpty()) {
            messages.show("Paste a list first")
            return@launch
        }
        val list = ReviewList.of(rows)
        _review.value = Review("From your list", list.rows, list.unmatched)
    }

    fun setQty(id: String, qty: Int) {
        val r = _review.value ?: return
        _review.value = r.copy(rows = if (qty > 0) r.rows + (id to qty) else r.rows - id)
    }

    /** "This is …": matches a stash line by hand and remembers it for every later sync. */
    fun match(line: UnmatchedLine, itemId: String) = viewModelScope.launch {
        val r = _review.value ?: return@launch
        val s = r.sync ?: return@launch
        val updated = sync.match(s.copy(rows = r.rows), line, itemId)
        _review.value = r.copy(rows = updated.rows, unmatched = updated.unmatched.filterNot { it.hasId }.map { it.name }, sync = updated)
        messages.show("Matched ${line.name}. Later syncs will remember it.")
    }

    fun cancel() { _review.value = null }

    fun save(replace: Boolean, onDone: () -> Unit) = viewModelScope.launch {
        val r = _review.value ?: return@launch
        if (r.sync != null) {
            sync.apply(r.sync, r.rows, replace)
        } else {
            state.update(if (replace) "Replaced stash" else "Added to stash") { StateOps.load(it, r.rows, replace) }
            paste.value = ""
        }
        messages.show(if (replace) "Stash replaced. Undo brings the old one back." else "Added to your stash", undoable = true)
        _review.value = null
        onDone()
    }
}

@Composable
fun LoadScreen(
    contentPadding: PaddingValues,
    onNavigate: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: LoadViewModel = hiltViewModel(),
) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val syncError by viewModel.syncError.collectAsStateWithLifecycle()
    val review by viewModel.review.collectAsStateWithLifecycle()
    val paste by viewModel.paste.collectAsStateWithLifecycle()
    val hasKeys by viewModel.hasKeys.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var editing by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<UnmatchedLine?>(null) }

    Column(Modifier.fillMaxSize()) {
        StashTopBar(
            title = "Load my stash",
            eyebrow = settings.lastSyncAt?.let { "Last synced ${ago(it)}" },
            scrolled = list.canScrollBackward,
            actions = { StashIconButton(Icons.Outlined.Settings, "Settings", onOpenSettings) },
        )
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val r = review
            if (r != null) {
                item { SectionHeader("Check what was found", eyebrow = "Review", count = r.rows.size) }
                item {
                    HudPanel(accent = MaterialTheme.colorScheme.primary) {
                        Text("${r.source}: ${plural(r.rows.size, "item")} recognised.", style = MaterialTheme.typography.bodyLarge)
                        if (r.unmatched.isNotEmpty() && r.sync == null) {
                            Warning("${plural(r.unmatched.size, "name")} not recognised and left out: ${r.unmatched.take(6).joinToString(", ")}${if (r.unmatched.size > 6) "…" else ""}")
                        }
                        r.sync?.let { s ->
                            if (s.unmatched.isNotEmpty()) {
                                Warning(
                                    "${plural(s.unmatched.size, "item")} from ARC Tracker didn't match the game data. Match them below, " +
                                        "or they're saved as placeholders that count as 1 per slot (names without an id are left out).",
                                )
                            }
                            s.capacity?.let { Muted("Your stash size will be set to $it slots.") }
                        }
                        Muted("Tap a number to fix it before you save.")
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StashButton("Replace my stash with this", onClick = { viewModel.save(true) { onNavigate(TopLevelRoute.PLAN.route) } }, modifier = Modifier.fillMaxWidth())
                        StashButton("Add to my stash", onClick = { viewModel.save(false) { onNavigate(TopLevelRoute.PLAN.route) } }, kind = ButtonKind.Tonal, modifier = Modifier.fillMaxWidth())
                        StashButton("Cancel", onClick = viewModel::cancel, kind = ButtonKind.Ghost, modifier = Modifier.fillMaxWidth())
                    }
                }
                r.sync?.unmatched?.takeIf { it.isNotEmpty() }?.let { lines ->
                    item { SectionHeader("Not matched", eyebrow = "Pick the item", count = lines.size) }
                    items(lines, key = { "u-${it.key}" }) { line ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(line.name, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${fmt(line.qty)} " + if (line.hasId) "· saved as a placeholder for now" else "· left out for now",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Stash.colors.textMuted,
                                )
                            }
                            StashButton("Pick item", onClick = { picking = line }, kind = ButtonKind.Tonal)
                        }
                    }
                    item { SectionHeader("Recognised", eyebrow = "Review", count = r.rows.size) }
                }
                items(r.rows.entries.sortedBy { (items[it.key]?.name ?: it.key).lowercase() }, key = { "r-${it.key}" }) { (id, q) ->
                    val name = items[id]?.name ?: r.sync?.placeholders?.get(id)?.name ?: id
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { editing = id }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(fmt(q), style = Stash.type.number)
                        Text("  ${Slots.of(items[id], q)} slots", style = MaterialTheme.typography.bodySmall, color = Stash.colors.textMuted)
                    }
                }
                return@LazyColumn
            }

            item { Muted("ARC Tracker is the quickest if you use its app. You always get to check the list before anything changes.") }
            item {
                HudPanel(accent = Stash.colors.materials) {
                    Text("From ARC Tracker", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Muted("Loads the stash the ARC Tracker app last read from your game, and your stash size. Goals and progress are kept in this app.")
                    if (!hasKeys) {
                        Warning("Add your ARC Tracker keys in Settings first.")
                        StashButton("Open Settings", onClick = onOpenSettings, kind = ButtonKind.Tonal)
                    } else {
                        SyncPanel(
                            minutesAgo = settings.readFromGameAt?.let { (System.currentTimeMillis() - it) / 60_000 },
                            syncing = busy,
                            onSync = viewModel::syncNow,
                            enabled = !busy,
                        )
                    }
                    syncError?.let { Warning(it) }
                    settings.lastSyncError?.let { if (syncError == null) Muted("Last background sync: $it") }
                }
            }
            item {
                HudPanel {
                    Text("Paste a list", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Muted("One item per line, like \"Metal Parts 87\", \"87 x Metal Parts\" or \"Metal Parts: 87\". A JSON list works too.")
                    OutlinedTextField(
                        value = paste,
                        onValueChange = { viewModel.paste.value = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                        placeholder = { Text("Metal Parts 87\nFabric 40\n12 x Wires") },
                    )
                    StashButton("Check this list", onClick = viewModel::checkPaste, kind = ButtonKind.Tonal, enabled = paste.isNotBlank(), modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    picking?.let { line ->
        ItemPickerDialog(
            line = line,
            items = items.values.filter { !it.placeholder },
            onDismiss = { picking = null },
            onPick = { id -> viewModel.match(line, id); picking = null },
        )
    }

    editing?.let { id ->
        val current = review?.rows?.get(id) ?: 0
        NumberDialog("How many ${items[id]?.name ?: id}?", current, onDismiss = { editing = null }) {
            viewModel.setQty(id, it); editing = null
        }
    }
}

/** Search the game data for the item an unmatched stash line means. Starts with ARC Tracker's name typed in. */
@Composable
private fun ItemPickerDialog(line: UnmatchedLine, items: List<Item>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf(line.name) }
    var chosen by remember { mutableStateOf<Item?>(null) }
    val matches = remember(query, items) {
        val words = ItemMatcher.norm(query).split(' ').filter { it.isNotEmpty() }
        items.asSequence()
            .map { it to ItemMatcher.norm(it.name) }
            .filter { (_, n) -> words.isEmpty() || words.any { w -> n.contains(w) } }
            .sortedWith(compareByDescending<Pair<Item, String>> { (_, n) -> words.count { n.contains(it) } }.thenBy { it.second })
            .take(MAX_SUGGESTIONS)
            .map { it.first }
            .toList()
    }
    StashDialog(
        title = "Which item is this?",
        eyebrow = line.name,
        onDismiss = onDismiss,
        confirmLabel = "Use this item",
        onConfirm = { chosen?.let { onPick(it.id) } },
        confirmEnabled = chosen != null,
    ) {
        Muted("The app remembers your choice for every later sync.")
        StashSearchField(query, { query = it; chosen = null }, Modifier.fillMaxWidth())
        Column(Modifier.padding(top = 8.dp)) {
            if (matches.isEmpty()) Muted("No item by that name.")
            matches.forEach { item ->
                val selected = chosen?.id == item.id
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { chosen = item }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (selected) FontWeight.Bold else null,
                        )
                        Text(listOfNotNull(item.type, item.rarity).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Stash.colors.textMuted)
                    }
                    if (selected) Text("Chosen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private const val MAX_SUGGESTIONS = 8
