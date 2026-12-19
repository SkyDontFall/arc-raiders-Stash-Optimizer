package com.stashoptimizer.ui.screens.debug

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.stashoptimizer.ui.gallery.DesignGallery
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.stashoptimizer.data.arc.ArcEndpoint
import com.stashoptimizer.data.arc.ArcResult
import com.stashoptimizer.data.arc.ArcTrackerClient
import com.stashoptimizer.data.gamedata.MetaForgeClient
import com.stashoptimizer.data.keys.SecureKeyStore
import com.stashoptimizer.ui.common.Muted
import com.stashoptimizer.ui.common.Warning
import com.stashoptimizer.ui.components.ButtonKind
import com.stashoptimizer.ui.components.HudPanel
import com.stashoptimizer.ui.components.StashButton
import com.stashoptimizer.ui.components.StashIconButton
import com.stashoptimizer.ui.components.StashTopBar
import com.stashoptimizer.ui.theme.Stash
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import javax.inject.Inject

/** One raw reply on screen. Never contains a key. */
data class DebugReply(val title: String, val code: Int, val body: String)

data class DebugUi(val busy: Boolean = false, val reply: DebugReply? = null, val error: String? = null)

/** What the Debug screen can fetch: ARC Tracker's stash, and one MetaForge item and quest. */
enum class DebugSource(val label: String) {
    ARC_STASH("ARC Tracker stash"),
    MF_ITEM("MetaForge item"),
    MF_QUEST("MetaForge quest"),
}

/** Shows one raw reply, so the app's field names can be checked against the real thing. */
@HiltViewModel
class DebugViewModel @Inject constructor(
    private val client: ArcTrackerClient,
    private val metaForge: MetaForgeClient,
    private val keys: SecureKeyStore,
) : ViewModel() {
    private val _ui = MutableStateFlow(DebugUi(reply = client.lastReplies[ArcEndpoint.STASH]?.let { DebugReply("ARC Tracker stash", it.code, pretty(it.body)) }))
    val ui: StateFlow<DebugUi> = _ui.asStateFlow()

    fun fetch(source: DebugSource) = viewModelScope.launch {
        _ui.value = _ui.value.copy(busy = true, error = null)
        _ui.value = when (source) {
            DebugSource.ARC_STASH -> {
                val k = keys.keys()
                if (k == null) {
                    DebugUi(error = "Add both ARC Tracker keys in Settings first.")
                } else {
                    val r = client.stashPage(k, page = 1, perPage = 50)
                    val raw = client.lastReplies[ArcEndpoint.STASH]
                    DebugUi(
                        reply = raw?.let { DebugReply(source.label, it.code, pretty(it.body)) },
                        error = (r as? ArcResult.Failed)?.error?.message,
                    )
                }
            }
            DebugSource.MF_ITEM, DebugSource.MF_QUEST -> runCatching {
                val path = if (source == DebugSource.MF_ITEM) "/items?limit=1&includeComponents=true&search=heavy%20ammo" else "/quests?limit=1"
                val (code, body) = metaForge.raw(path)
                DebugUi(reply = DebugReply(source.label, code, pretty(body)))
            }.getOrElse { DebugUi(error = "MetaForge couldn't be reached. Check your connection.") }
        }
    }

    private fun pretty(body: String): String {
        val p = runCatching { PRETTY.encodeToString(JsonElement.serializer(), Json.parseToJsonElement(body)) }.getOrDefault(body)
        return if (p.length > MAX_CHARS) p.take(MAX_CHARS) + "\n… (cut off)" else p
    }

    companion object {
        private const val MAX_CHARS = 60_000
        private val PRETTY = Json { prettyPrint = true }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugScreen(contentPadding: PaddingValues, onBack: () -> Unit, viewModel: DebugViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var gallery by rememberSaveable { mutableStateOf(false) }
    if (gallery) {
        Column(Modifier.fillMaxSize()) {
            StashTopBar(
                title = "Design gallery",
                navigation = { StashIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", { gallery = false }) },
            )
            DesignGallery(Modifier.weight(1f))
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        StashTopBar(
            title = "Debug",
            eyebrow = "Raw replies",
            navigation = { StashIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack) },
        )
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Muted("Each button makes one request (ARC Tracker allows 500 an hour, MetaForge 20 a minute without a key). Your keys are sent but never shown here.") }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DebugSource.entries.forEach { e ->
                        StashButton(e.label, onClick = { viewModel.fetch(e) }, kind = ButtonKind.Tonal, enabled = !ui.busy)
                    }
                    StashButton("Design gallery", onClick = { gallery = true }, kind = ButtonKind.Ghost)
                }
            }
            ui.error?.let { item { Warning(it) } }
            ui.reply?.let { r ->
                item {
                    HudPanel(brackets = false) {
                        Text("${r.title}: HTTP ${r.code}", style = MaterialTheme.typography.titleSmall)
                        SelectionContainer {
                            Text(
                                r.body.ifBlank { "(empty reply)" },
                                style = Stash.type.mono,
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
            }
        }
    }
}
