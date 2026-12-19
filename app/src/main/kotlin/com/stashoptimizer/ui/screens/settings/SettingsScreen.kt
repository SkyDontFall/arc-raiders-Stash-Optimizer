package com.stashoptimizer.ui.screens.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.stashoptimizer.data.arc.ArcSyncRepository
import com.stashoptimizer.data.backup.BackupManager
import com.stashoptimizer.data.gamedata.GameCatalog
import com.stashoptimizer.data.gamedata.GameDataRepository
import com.stashoptimizer.data.gamedata.RefreshResult
import com.stashoptimizer.data.keys.ArcKey
import com.stashoptimizer.data.keys.KeyStatus
import com.stashoptimizer.data.keys.SecureKeyStore
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.prefs.AppSettings
import com.stashoptimizer.data.prefs.SyncNetwork
import com.stashoptimizer.data.state.StateRepository
import com.stashoptimizer.data.work.WorkScheduler
import com.stashoptimizer.ui.common.Muted
import com.stashoptimizer.ui.common.SwitchRow
import com.stashoptimizer.ui.common.UiMessages
import com.stashoptimizer.ui.common.Warning
import com.stashoptimizer.ui.common.ago
import com.stashoptimizer.ui.common.fmt
import com.stashoptimizer.ui.components.ButtonKind
import com.stashoptimizer.ui.components.HudPanel
import com.stashoptimizer.ui.components.SectionHeader
import com.stashoptimizer.ui.components.StashButton
import com.stashoptimizer.ui.components.StashIconButton
import com.stashoptimizer.ui.components.StashTopBar
import com.stashoptimizer.ui.theme.Stash
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val keys: SecureKeyStore,
    private val sync: ArcSyncRepository,
    private val gameData: GameDataRepository,
    private val prefs: AppPrefs,
    private val scheduler: WorkScheduler,
    private val backup: BackupManager,
    private val state: StateRepository,
    private val messages: UiMessages,
) : ViewModel() {
    val keyStatus: StateFlow<KeyStatus> = keys.status.stateIn(viewModelScope, SharingStarted.Eagerly, KeyStatus(null, null))
    val settings: StateFlow<AppSettings> = prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val catalog: StateFlow<GameCatalog?> = gameData.catalogFlow
    val refreshProgress: StateFlow<String?> = gameData.progress

    private val _keyResult = MutableStateFlow<Map<ArcKey, String>>(emptyMap())
    /** Per-key plain-English result of the last Save or Test. */
    val keyResult: StateFlow<Map<ArcKey, String>> = _keyResult.asStateFlow()
    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()
    private val _refreshMessage = MutableStateFlow<String?>(null)
    val refreshMessage: StateFlow<String?> = _refreshMessage.asStateFlow()

    private fun result(k: ArcKey, msg: String) { _keyResult.value = _keyResult.value + (k to msg) }

    /** Returns true when saved. */
    fun saveKey(k: ArcKey, value: String, onSaved: () -> Unit) = viewModelScope.launch {
        val problem = keys.validate(k, value)
        if (problem != null) { result(k, problem); return@launch }
        runCatching { keys.save(k, value) }
            .onSuccess { result(k, "Saved and encrypted on this phone."); onSaved() }
            .onFailure { result(k, "The key couldn't be stored securely on this phone. Try again.") }
    }

    fun test(k: ArcKey) = viewModelScope.launch {
        _testing.value = true
        result(k, sync.testKeys())
        _testing.value = false
    }

    fun clearKey(k: ArcKey) = viewModelScope.launch {
        keys.clear(k)
        result(k, "Removed.")
    }

    fun refreshGameData() = viewModelScope.launch {
        _refreshMessage.value = null
        val s = state.current()
        _refreshMessage.value = when (val r = gameData.refresh(force = true, neededIds = s.inventory.keys + s.extraItems.keys)) {
            is RefreshResult.Updated -> "Game data updated: ${fmt(r.items)} items" + if (r.filledFromArcTracker > 0) ", ${r.filledFromArcTracker} filled in from ARC Tracker." else "."
            RefreshResult.AlreadyCurrent -> "You already have the latest game data."
            is RefreshResult.Failed -> r.message
        }
    }

    fun setBackgroundSync(on: Boolean) = viewModelScope.launch {
        prefs.setBackgroundSync(on)
        scheduler.setBackgroundSync(on, settings.value.syncNetwork)
    }

    fun setNetwork(n: SyncNetwork) = viewModelScope.launch {
        prefs.setSyncNetwork(n)
        scheduler.setBackgroundSync(settings.value.backgroundSync, n)
    }

    fun backupFileName() = backup.fileName()

    fun exportTo(uri: Uri) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openOutputStream(uri)?.use { backup.export(it) } != null }.getOrDefault(false)
        }
        messages.show(if (ok) "Backup saved. Your keys aren't in it." else "The backup couldn't be saved there.")
    }

    fun restoreFrom(uri: Uri) = viewModelScope.launch {
        val problem = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { backup.restore(it) } ?: "That file couldn't be opened." }
                .getOrElse { "That file couldn't be opened." }
        }
        messages.show(problem ?: "Restored from backup. Undo brings back what you had.", undoable = problem == null)
    }

    fun finishFirstLaunch(onDone: () -> Unit) = viewModelScope.launch {
        prefs.setFirstLaunchDone()
        onDone()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onOpenDebug: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val status by viewModel.keyStatus.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val progress by viewModel.refreshProgress.collectAsStateWithLifecycle()
    val refreshMessage by viewModel.refreshMessage.collectAsStateWithLifecycle()
    val keyResult by viewModel.keyResult.collectAsStateWithLifecycle()
    val testing by viewModel.testing.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::exportTo)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::restoreFrom)
    }
    val firstLaunch = !settings.firstLaunchDone

    Column(Modifier.fillMaxSize()) {
        StashTopBar(
            title = "Settings",
            eyebrow = if (firstLaunch) "Welcome" else null,
            scrolled = list.canScrollBackward,
            navigation = if (firstLaunch) null else ({ StashIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack) }),
        )
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (firstLaunch) item {
                HudPanel(accent = MaterialTheme.colorScheme.primary) {
                    Text("Welcome to Stash Optimizer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Muted(
                        "To load your stash from ARC Tracker, add two keys below. They're encrypted on this phone and never leave it except " +
                            "to talk to ARC Tracker. You can also skip this and paste or type your stash instead.",
                    )
                    StashButton("Continue to the app", onClick = { viewModel.finishFirstLaunch(onDone) }, kind = ButtonKind.Tonal, modifier = Modifier.fillMaxWidth())
                }
            }

            item { SectionHeader("ARC Tracker keys", eyebrow = "Keys") }
            item {
                KeyCard(
                    key = ArcKey.APP,
                    last4 = status.appKeyLast4,
                    help = "Get it on arctracker.io: open the Developer Dashboard and register an app. It starts arc_k1_.",
                    result = keyResult[ArcKey.APP],
                    testing = testing,
                    onSave = viewModel::saveKey,
                    onTest = { viewModel.test(ArcKey.APP) },
                    onClear = { viewModel.clearKey(ArcKey.APP) },
                )
            }
            item {
                KeyCard(
                    key = ArcKey.PERSONAL,
                    last4 = status.personalKeyLast4,
                    help = "Get it on arctracker.io: Settings > Developer Access. Tick stash:read, hideout:read, quests:read, projects:read and blueprints:read. It starts arc_u1_.",
                    result = keyResult[ArcKey.PERSONAL],
                    testing = testing,
                    onSave = viewModel::saveKey,
                    onTest = { viewModel.test(ArcKey.PERSONAL) },
                    onClear = { viewModel.clearKey(ArcKey.PERSONAL) },
                )
            }
            if (firstLaunch && status.complete) item {
                StashButton("Done, take me to the app", onClick = { viewModel.finishFirstLaunch(onDone) }, modifier = Modifier.fillMaxWidth())
            }

            item { SectionHeader("Background sync", eyebrow = "Sync") }
            item {
                HudPanel {
                    SwitchRow(
                        "Sync from ARC Tracker every 6 hours",
                        settings.backgroundSync,
                        viewModel::setBackgroundSync,
                        note = "Replaces your saved stash with what ARC Tracker last read from your game. Undo works until the app closes.",
                    )
                    if (settings.backgroundSync) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SyncNetwork.entries.forEach { n ->
                                FilterChip(selected = settings.syncNetwork == n, onClick = { viewModel.setNetwork(n) }, label = { Text(n.label) })
                            }
                        }
                    }
                    settings.lastSyncAt?.let { Muted("Last synced ${ago(it)}.") }
                    settings.lastSyncError?.let { Warning("Last sync problem: $it") }
                }
            }

            item { SectionHeader("Game data", eyebrow = "Data") }
            item {
                HudPanel {
                    catalog?.let { c ->
                        Text("${fmt(c.items.size)} items, ${c.goals.size} upgrades, projects and quests", style = MaterialTheme.typography.bodyLarge)
                        Muted("From ${c.source}" + (if (c.builtAt.isNotBlank()) ", built ${c.builtAt}" else "") + if (c.fromBundle) " (the copy that came with the app)." else ".")
                    }
                    settings.lastGameDataCheck?.let { Muted("Checked for updates ${ago(it)}. It checks weekly on Wi-Fi.") }
                    StashButton(
                        progress ?: "Refresh game data now",
                        onClick = viewModel::refreshGameData,
                        kind = ButtonKind.Tonal,
                        loading = progress != null,
                        enabled = progress == null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    refreshMessage?.let { Muted(it) }
                }
            }

            item { SectionHeader("Backup", eyebrow = "Backup") }
            item {
                HudPanel {
                    Muted("Saves your stash, goals, furniture and choices to a file. Your keys are never included.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StashButton("Back up", onClick = { exportLauncher.launch(viewModel.backupFileName()) }, kind = ButtonKind.Tonal)
                        StashButton("Restore", onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, kind = ButtonKind.Outline)
                    }
                }
            }

            item { SectionHeader("Help", eyebrow = "Debug") }
            item {
                HudPanel {
                    Muted("See exactly what ARC Tracker sends back. Useful if a sync looks wrong. Keys are never shown.")
                    StashButton("Open the debug screen", onClick = onOpenDebug, kind = ButtonKind.Ghost)
                }
            }
        }
    }
}

@Composable
private fun KeyCard(
    key: ArcKey,
    last4: String?,
    help: String,
    result: String?,
    testing: Boolean,
    onSave: (ArcKey, String, () -> Unit) -> Unit,
    onTest: () -> Unit,
    onClear: () -> Unit,
) {
    var value by remember { mutableStateOf("") }
    HudPanel(accent = if (last4 != null) Stash.colors.positive else Stash.colors.warning) {
        Text(key.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            if (last4 != null) "Set: ending in $last4" else "Missing",
            style = Stash.type.mono,
            color = if (last4 != null) Stash.colors.positive else Stash.colors.warning,
        )
        Muted(help)
        OutlinedTextField(
            value = value,
            onValueChange = { value = it.trim() },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(if (last4 != null) "Paste a new key to replace it" else "Paste the key") },
            placeholder = { Text("${key.prefix}…") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        )
        FlowRowButtons {
            StashButton("Save", onClick = { onSave(key, value) { value = "" } }, enabled = value.isNotBlank())
            if (last4 != null) {
                StashButton("Test", onClick = onTest, kind = ButtonKind.Tonal, loading = testing, enabled = !testing)
                StashButton("Remove", onClick = onClear, kind = ButtonKind.Ghost)
            }
        }
        result?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowButtons(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}
