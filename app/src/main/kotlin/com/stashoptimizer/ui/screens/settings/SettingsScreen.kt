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
import com.stashoptimizer.data.gamedata.MetaForgeClient
import com.stashoptimizer.data.gamedata.RefreshResult
import com.stashoptimizer.data.keys.ApiKey
import com.stashoptimizer.data.keys.KeyStatus
import com.stashoptimizer.data.keys.SecureKeyStore
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.prefs.AppSettings
import com.stashoptimizer.data.prefs.SyncNetwork
import com.stashoptimizer.data.work.WorkScheduler
import com.stashoptimizer.ui.common.MetaForgeCredit
import com.stashoptimizer.ui.common.Muted
import com.stashoptimizer.ui.common.SwitchRow
import com.stashoptimizer.ui.common.UiMessages
import com.stashoptimizer.ui.common.Warning
import com.stashoptimizer.ui.common.ago
import com.stashoptimizer.ui.common.fmt
import com.stashoptimizer.ui.components.ButtonKind
import com.stashoptimizer.ui.components.HudPanel
import com.stashoptimizer.ui.components.KeyCard
import com.stashoptimizer.ui.components.KeyCheck
import com.stashoptimizer.ui.components.StashDialog
import com.stashoptimizer.ui.components.StashTextField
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
    private val metaForge: MetaForgeClient,
    private val prefs: AppPrefs,
    private val scheduler: WorkScheduler,
    private val backup: BackupManager,
    private val messages: UiMessages,
) : ViewModel() {
    val keyStatus: StateFlow<KeyStatus> = keys.status.stateIn(viewModelScope, SharingStarted.Eagerly, KeyStatus(null, null))
    val settings: StateFlow<AppSettings> = prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val catalog: StateFlow<GameCatalog?> = gameData.catalogFlow
    val refreshProgress: StateFlow<String?> = gameData.progress

    private val _checks = MutableStateFlow<Map<ApiKey, KeyCheck>>(emptyMap())
    /** Per-key result of the last Save, Test or Remove, in plain English. */
    val checks: StateFlow<Map<ApiKey, KeyCheck>> = _checks.asStateFlow()
    private val _editError = MutableStateFlow<String?>(null)
    /** Why the key typed in the edit dialog can't be saved. */
    val editError: StateFlow<String?> = _editError.asStateFlow()
    private val _refreshMessage = MutableStateFlow<String?>(null)
    val refreshMessage: StateFlow<String?> = _refreshMessage.asStateFlow()

    private fun check(k: ApiKey, c: KeyCheck) { _checks.value = _checks.value + (k to c) }

    fun clearEditError() { _editError.value = null }

    /** Checks and saves a key; [onSaved] closes the dialog. */
    fun saveKey(k: ApiKey, value: String, onSaved: () -> Unit) = viewModelScope.launch {
        val problem = keys.validate(k, value)
        if (problem != null) { _editError.value = problem; return@launch }
        runCatching { keys.save(k, value) }
            .onSuccess {
                _editError.value = null
                check(k, KeyCheck.Untested)
                onSaved()
                // Test straight away: the MetaForge key alone, the ARC Tracker keys once both are there.
                if (k == ApiKey.METAFORGE || keyStatus.value.complete || keys.keys() != null) test(k)
            }
            .onFailure { _editError.value = "The key couldn't be stored securely on this phone. Try again." }
    }

    fun test(k: ApiKey) = viewModelScope.launch {
        if (k == ApiKey.METAFORGE) {
            check(k, KeyCheck.Testing)
            val key = keys.metaForgeKey()
            val problem = if (key == null) "Add the key first." else metaForge.test(key)
            check(k, if (problem == null) KeyCheck.Ok("Works. MetaForge accepted this key.") else KeyCheck.Failed(problem))
            return@launch
        }
        ARC_KEYS.forEach { check(it, KeyCheck.Testing) }
        val r = sync.testKeys()
        // ARC Tracker checks both keys together, so the result applies to both.
        ARC_KEYS.forEach { check(it, if (r.ok) KeyCheck.Ok(r.message) else KeyCheck.Failed(r.message)) }
    }

    fun clearKey(k: ApiKey, onDone: () -> Unit) = viewModelScope.launch {
        keys.clear(k)
        check(k, KeyCheck.Untested)
        onDone()
    }

    fun refreshGameData() = viewModelScope.launch {
        _refreshMessage.value = null
        _refreshMessage.value = when (val r = gameData.refresh()) {
            is RefreshResult.Updated -> "Game data updated: ${fmt(r.items)} items and ${fmt(r.quests)} quests."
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
        val problem: String? = withContext(Dispatchers.IO) {
            runCatching {
                val stream = context.contentResolver.openInputStream(uri) ?: return@runCatching "That file couldn't be opened."
                stream.use { backup.restore(it) } // null means it worked
            }.getOrElse { "That file couldn't be opened." }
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
    val checks by viewModel.checks.collectAsStateWithLifecycle()
    val editError by viewModel.editError.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ApiKey?>(null) }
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
                            "to talk to ARC Tracker. You can also skip this and paste or type your stash instead. Game data comes from MetaForge " +
                            "and needs no key.",
                    )
                    StashButton("Continue to the app", onClick = { viewModel.finishFirstLaunch(onDone) }, kind = ButtonKind.Tonal, modifier = Modifier.fillMaxWidth())
                }
            }

            item { SectionHeader("ARC Tracker keys", eyebrow = "Keys") }
            item { Muted("ARC Tracker is only used to load your stash. Keys are encrypted with Android's secure key storage and only the last 4 characters are ever shown. They're not included in backups.") }
            ARC_KEYS.forEach { k ->
                item(key = k.name) {
                    KeyCard(
                        label = k.label,
                        hint = KEY_HELP.getValue(k),
                        last4 = status.last4(k),
                        check = checks[k] ?: KeyCheck.Untested,
                        onEdit = { viewModel.clearEditError(); editing = k },
                        onTest = { viewModel.test(k) },
                    )
                }
            }
            if (firstLaunch && status.complete) item {
                StashButton("Done, take me to the app", onClick = { viewModel.finishFirstLaunch(onDone) }, modifier = Modifier.fillMaxWidth())
            }
            item { SectionHeader("MetaForge key", eyebrow = "Optional") }
            item(key = ApiKey.METAFORGE.name) {
                KeyCard(
                    label = ApiKey.METAFORGE.label,
                    hint = KEY_HELP.getValue(ApiKey.METAFORGE),
                    last4 = status.metaForgeLast4,
                    check = checks[ApiKey.METAFORGE] ?: KeyCheck.Untested,
                    onEdit = { viewModel.clearEditError(); editing = ApiKey.METAFORGE },
                    onTest = { viewModel.test(ApiKey.METAFORGE) },
                )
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
                        Muted(
                            "Items, recipes, recycling and quests from MetaForge; workshop and project costs from the community data on GitHub. " +
                                (if (c.builtAt.isNotBlank()) "Built ${c.builtAt}" else "Built") +
                                if (c.fromBundle) " (the copy that came with the app)." else ".",
                        )
                    }
                    settings.lastGameDataCheck?.let { Muted("Last downloaded ${ago(it)}. It refreshes weekly on Wi-Fi.") }
                    StashButton(
                        progress ?: "Refresh game data now",
                        onClick = viewModel::refreshGameData,
                        kind = ButtonKind.Tonal,
                        loading = progress != null,
                        enabled = progress == null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    refreshMessage?.let { Muted(it) }
                    MetaForgeCredit()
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
                    Muted("See exactly what ARC Tracker and MetaForge send back. Useful if a sync or an item looks wrong. Keys are never shown.")
                    StashButton("Open the debug screen", onClick = onOpenDebug, kind = ButtonKind.Ghost)
                }
            }
        }
    }
    editing?.let { k ->
        KeyEditDialog(
            key = k,
            isSet = status.last4(k) != null,
            error = editError,
            onDismiss = { editing = null },
            onSave = { v -> viewModel.saveKey(k, v) { editing = null } },
            onRemove = { viewModel.clearKey(k) { editing = null } },
        )
    }
}

private val ARC_KEYS = listOf(ApiKey.APP, ApiKey.PERSONAL)

private val KEY_HELP = mapOf(
    ApiKey.APP to "On arctracker.io, open the Developer Dashboard and register an app. It starts arc_k1_.",
    ApiKey.PERSONAL to "On arctracker.io, open Settings > Developer Access and make a key with only stash:read ticked: " +
        "that's all the app reads. It starts arc_u1_.",
    ApiKey.METAFORGE to "Not needed. Without it MetaForge allows 20 requests a minute, which a refresh fits in. " +
        "To add one, create it on your profile page at metaforge.app.",
)

@Composable
private fun KeyEditDialog(
    key: ApiKey,
    isSet: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
) {
    var value by remember { mutableStateOf("") }
    StashDialog(
        title = key.label,
        eyebrow = if (isSet) "Replace key" else "Add key",
        onDismiss = onDismiss,
        confirmLabel = "Save",
        onConfirm = { onSave(value) },
        confirmEnabled = value.isNotBlank(),
    ) {
        Muted(KEY_HELP.getValue(key))
        StashTextField(
            value = value,
            onValueChange = { value = it.trim() },
            label = "Paste the key",
            placeholder = if (key.prefix.isNotEmpty()) "${key.prefix}…" else "Your key",
            secret = true,
            mono = true,
            error = error,
            keyboardType = KeyboardType.Password,
            onImeAction = { if (value.isNotBlank()) onSave(value) },
        )
        if (isSet) StashButton("Remove this key", onClick = onRemove, kind = ButtonKind.Danger)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowButtons(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}
