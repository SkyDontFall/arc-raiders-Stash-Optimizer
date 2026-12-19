package com.stashoptimizer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashMotion
import com.stashoptimizer.ui.theme.StashShapes

/**
 * A dialog on a chamfered panel that springs up into place. Buttons sit bottom-end: an optional
 * dismiss (ghost) and the confirm (primary).
 */
@Composable
fun StashDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    confirmEnabled: Boolean = true,
    confirmKind: ButtonKind = ButtonKind.Primary,
    dismissLabel: String? = "Cancel",
    eyebrow: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        val shown = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = shown,
            enter = fadeIn(StashMotion.fade(StashMotion.Medium)) +
                scaleIn(StashMotion.bouncy(), initialScale = 0.9f) +
                slideInVertically(StashMotion.bouncy()) { it / 10 },
            exit = fadeOut() + scaleOut(targetScale = 0.95f),
        ) {
            HudPanel(
                modifier.widthIn(min = 280.dp, max = 420.dp).fillMaxWidth().semantics { paneTitle = title },
                shape = StashShapes.PanelLarge,
                container = MaterialTheme.colorScheme.surfaceContainer,
                contentPadding = PaddingValues(20.dp),
                accent = MaterialTheme.colorScheme.primary,
            ) {
                if (eyebrow != null) Text(eyebrow.uppercase(), style = Stash.type.eyebrow, color = MaterialTheme.colorScheme.primary)
                Text(title.uppercase(), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(14.dp))
                content()
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    if (dismissLabel != null) StashButton(dismissLabel, onDismiss, kind = ButtonKind.Ghost)
                    StashButton(confirmLabel, onConfirm, kind = confirmKind, enabled = confirmEnabled)
                }
            }
        }
    }
}

/**
 * Type an amount instead of tapping + and −. Shows quick-add chips ([quickAmounts], such as a
 * stack size) and refuses values over [max] with a plain message.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NumberEntryDialog(
    title: String,
    initial: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
    label: String = "How many",
    max: Int = 99_999,
    quickAmounts: List<Int> = emptyList(),
) {
    var text by remember { mutableStateOf(if (initial > 0) initial.toString() else "") }
    val value = text.toIntOrNull()
    val tooBig = value != null && value > max
    StashDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = "Save",
        onConfirm = { onConfirm((value ?: 0).coerceIn(0, max)) },
        confirmEnabled = !tooBig,
    ) {
        StashTextField(
            value = text,
            onValueChange = { t -> text = t.filter { it.isDigit() }.take(6) },
            label = label,
            placeholder = "0",
            mono = true,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
            onImeAction = { if (!tooBig) onConfirm((value ?: 0).coerceIn(0, max)) },
            error = if (tooBig) "At most %,d".format(max) else null,
        )
        if (quickAmounts.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                quickAmounts.forEach { n ->
                    StashButton(
                        "+$n",
                        { text = ((value ?: 0) + n).coerceAtMost(max).toString() },
                        kind = ButtonKind.Tonal,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/**
 * A full-width row with a label, an optional note and a switch. The whole row toggles (48dp
 * minimum), and the thumb shows a check when on.
 */
@Composable
fun StashSwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Stash.colors.textMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            thumbContent = if (checked) {
                { Icon(Icons.Rounded.Check, null, Modifier.padding(2.dp)) }
            } else null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary,
                checkedIconColor = scheme.primary,
                uncheckedThumbColor = scheme.outline,
                uncheckedTrackColor = scheme.surfaceContainerHighest,
                uncheckedBorderColor = scheme.outline,
            ),
        )
    }
}
