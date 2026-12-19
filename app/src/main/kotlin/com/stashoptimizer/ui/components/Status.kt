package com.stashoptimizer.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashMotion
import com.stashoptimizer.ui.theme.StashShapes

// ---------------------------------------------------------------------------------------------
// Sync

/** How fresh the synced stash is: decides the status dot's colour. */
enum class Freshness { FRESH, AGING, STALE, NEVER }

fun freshnessOf(minutesAgo: Long?): Freshness = when {
    minutesAgo == null -> Freshness.NEVER
    minutesAgo < 60 -> Freshness.FRESH
    minutesAgo < 24 * 60 -> Freshness.AGING
    else -> Freshness.STALE
}

/** "Read from your game 12 minutes ago" in plain words. */
fun syncAgeText(minutesAgo: Long?): String = when {
    minutesAgo == null -> "Not synced yet"
    minutesAgo < 1 -> "Read from your game just now"
    minutesAgo < 60 -> "Read from your game $minutesAgo min ago"
    minutesAgo < 24 * 60 -> "Read from your game ${minutesAgo / 60} h ago".let { if (minutesAgo / 60 == 1L) it.replace(" h ", " hour ") else it }
    else -> "Read from your game ${minutesAgo / (24 * 60)} days ago".let { if (minutesAgo / (24 * 60) == 1L) it.replace("days", "day") else it }
}

/** A breathing status dot: green fresh, amber aging, red stale, grey never. */
@Composable
fun StatusDot(freshness: Freshness, modifier: Modifier = Modifier, syncing: Boolean = false) {
    val c = Stash.colors
    val color = when {
        syncing -> MaterialTheme.colorScheme.primary
        freshness == Freshness.FRESH -> c.positive
        freshness == Freshness.AGING -> c.warning
        freshness == Freshness.STALE -> c.negative
        else -> c.other
    }
    val reduced = Stash.reducedMotion
    val t = rememberInfiniteTransition(label = "dot")
    val ring by t.animateFloat(0f, 1f, infiniteRepeatable(tween(if (syncing) 900 else 2200, easing = LinearEasing)), label = "ring")
    Canvas(modifier.size(16.dp)) {
        val r = size.minDimension / 2
        if (!reduced && freshness != Freshness.NEVER) {
            drawCircle(color.copy(alpha = (1f - ring) * 0.5f), radius = r * (0.4f + ring * 0.6f))
        }
        drawCircle(color, radius = r * 0.36f)
    }
}

/** Status line for the last sync, with a live dot. Announces changes to screen readers. */
@Composable
fun SyncStatus(minutesAgo: Long?, modifier: Modifier = Modifier, syncing: Boolean = false) {
    Row(
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StatusDot(freshnessOf(minutesAgo), syncing = syncing)
        AnimatedContent(
            targetState = if (syncing) "Syncing with ARC Tracker…" else syncAgeText(minutesAgo),
            transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
            label = "syncText",
        ) { text -> Text(text, style = Stash.type.mono, color = Stash.colors.textMuted) }
    }
}

/**
 * The sync panel: status, a big sync button and, while syncing, a moving stripe bar along the
 * bottom edge.
 */
@Composable
fun SyncPanel(
    minutesAgo: Long?,
    syncing: Boolean,
    onSync: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "ARC Tracker",
    enabled: Boolean = true,
) {
    Box(modifier.fillMaxWidth()) {
        HudPanel(Modifier.fillMaxWidth(), accent = if (syncing) MaterialTheme.colorScheme.primary else null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title.uppercase(), style = MaterialTheme.typography.titleLarge)
                    SyncStatus(minutesAgo, syncing = syncing)
                }
                StashButton("Sync", onSync, icon = Icons.Rounded.Sync, loading = syncing, enabled = enabled)
            }
        }
        AnimatedVisibility(
            visible = syncing,
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 18.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            ChargingStripes(Modifier.fillMaxWidth().height(3.dp))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Screen states

/** Full-area loading: the Expressive shape-morphing indicator and a mono caption. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingState(modifier: Modifier = Modifier, caption: String = "Working it out…") {
    Column(
        modifier.fillMaxWidth().padding(32.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ContainedLoadingIndicator(Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Text(caption.uppercase(), style = Stash.type.eyebrow, color = Stash.colors.textMuted)
    }
}

/** Small inline loader for rows and buttons. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InlineLoader(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    LoadingIndicator(modifier.size(28.dp), color = color)
}

/**
 * Nothing to show yet: an icon on a chamfered plate with the stripe, a title, one line of help
 * and an optional action. The icon floats gently.
 */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.CheckCircle,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val reduced = Stash.reducedMotion
    val t = rememberInfiniteTransition(label = "float")
    val bob by t.animateFloat(-3f, 3f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "bob")
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(88.dp)
                .graphicsLayer { translationY = if (reduced) 0f else bob * density }
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, StashShapes.PanelLarge)
                .border(1.dp, Stash.colors.hairlineStrong, StashShapes.PanelLarge),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
            StripeBand(Modifier.align(Alignment.BottomEnd).padding(8.dp), bandWidth = 4.dp, height = 8.dp, gap = 2.dp)
        }
        Spacer(Modifier.height(20.dp))
        Text(title.uppercase(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp))
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            StashButton(actionLabel, onAction)
        }
    }
}

/** A plain-English problem with an optional retry. Never shows stack traces. */
@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    title: String = "Something went wrong",
    onRetry: (() -> Unit)? = null,
) {
    val c = Stash.colors
    HudPanel(modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive }, accent = c.negative) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = c.negative)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onRetry != null) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                StashButton("Try again", onRetry, kind = ButtonKind.Ghost, icon = Icons.Rounded.Refresh)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Keys (Settings)

/** Where a key's check stands. */
sealed interface KeyCheck {
    data object Untested : KeyCheck
    data object Testing : KeyCheck
    data class Ok(val message: String) : KeyCheck
    data class Failed(val message: String) : KeyCheck
}

/**
 * One API key in Settings: name, where to get it, "set ····ABCD" or "missing", a Test button and
 * the plain-English result, which slides in under it.
 */
@Composable
fun KeyCard(
    label: String,
    hint: String,
    last4: String?,
    check: KeyCheck,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Stash.colors
    val accent = when {
        last4 == null -> c.warning
        check is KeyCheck.Ok -> c.positive
        check is KeyCheck.Failed -> c.negative
        else -> MaterialTheme.colorScheme.primary
    }
    HudPanel(modifier.fillMaxWidth(), accent = accent) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(40.dp).clip(StashShapes.Tile).background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Key, null, tint = accent) }
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (last4 != null) "••••$last4" else "Missing",
                    style = Stash.type.mono,
                    color = if (last4 != null) MaterialTheme.colorScheme.onSurfaceVariant else c.warning,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(hint, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StashButton(if (last4 == null) "Add key" else "Replace", onEdit, kind = if (last4 == null) ButtonKind.Primary else ButtonKind.Outline)
            StashButton("Test", onTest, kind = ButtonKind.Tonal, enabled = last4 != null, loading = check is KeyCheck.Testing)
        }
        AnimatedContent(
            targetState = check,
            transitionSpec = { (fadeIn() + slideInVertically { -it / 2 }) togetherWith fadeOut() },
            label = "keyCheck",
        ) { k ->
            when (k) {
                is KeyCheck.Ok -> ResultLine(Icons.Rounded.CheckCircle, k.message, c.positive)
                is KeyCheck.Failed -> ResultLine(Icons.Rounded.ErrorOutline, k.message, c.negative)
                else -> Spacer(Modifier.height(0.dp))
            }
        }
    }
}

@Composable
private fun ResultLine(icon: ImageVector, text: String, color: Color) {
    Row(Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

// ---------------------------------------------------------------------------------------------
// Feedback

/**
 * A rubber-stamp confirmation ("CRAFTED", "MOVED", "SOLD") that slams onto the screen with a
 * heavy haptic and fades after a moment. Place it in a Box over the content; change [trigger]
 * (for example a counter) to fire it again.
 */
@Composable
fun ConfirmStamp(
    text: String?,
    trigger: Any?,
    modifier: Modifier = Modifier,
    color: Color = Stash.colors.positive,
) {
    if (text == null) return
    val haptics = LocalHapticFeedback.current
    val reduced = Stash.reducedMotion
    val scale = remember(trigger) { Animatable(if (reduced) 1f else 1.8f) }
    val alpha = remember(trigger) { Animatable(0f) }
    LaunchedEffect(trigger) {
        alpha.snapTo(1f)
        if (!reduced) scale.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 900f))
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        kotlinx.coroutines.delay(900)
        alpha.animateTo(0f, tween(StashMotion.Long))
    }
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale.value; scaleY = scale.value
                this.alpha = alpha.value
                rotationZ = -8f
            }
            .border(3.dp, color, StashShapes.Button)
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(text.uppercase(), style = MaterialTheme.typography.displaySmall, color = color)
    }
}

/**
 * Snackbar in the app's style: a chamfered dark plate with a stripe on the leading edge. Use as
 * `SnackbarHost(hostState) { StashSnackbar(it) }`. The action (usually "Undo") is a ghost button.
 */
@Composable
fun StashSnackbar(data: SnackbarData, modifier: Modifier = Modifier) {
    val c = Stash.colors
    Row(
        modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .clip(StashShapes.Panel)
            .background(MaterialTheme.colorScheme.inverseSurface)
            .padding(start = 0.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.padding(vertical = 10.dp)) {
            c.stripe.forEach { Box(Modifier.size(width = 4.dp, height = 7.dp).background(it)) }
        }
        Text(
            data.visuals.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 14.dp),
        )
        data.visuals.actionLabel?.let { label ->
            val scheme = MaterialTheme.colorScheme
            MaterialTheme(colorScheme = scheme.copy(primary = scheme.inversePrimary)) {
                StashButton(label, { data.performAction() }, kind = ButtonKind.Ghost, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp))
            }
        }
    }
}
