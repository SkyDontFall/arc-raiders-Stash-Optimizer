package com.stashoptimizer.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.stashoptimizer.ui.components.NumberEntryDialog
import com.stashoptimizer.ui.components.StashSwitchRow
import com.stashoptimizer.ui.theme.Stash

/** A number field in a dialog, for typing a quantity instead of tapping + and −. */
@Composable
fun NumberDialog(
    title: String,
    initial: Int,
    onDismiss: () -> Unit,
    label: String = "How many",
    max: Int = 99_999,
    quickAmounts: List<Int> = emptyList(),
    onConfirm: (Int) -> Unit,
) = NumberEntryDialog(title, initial, onDismiss, onConfirm, label = label, max = max, quickAmounts = quickAmounts)

/** A full-width row with a label, an optional explanation and a switch; the whole row toggles. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, note: String? = null) =
    StashSwitchRow(label, checked, onChange, modifier, note = note)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = Stash.colors.textMuted)
}

@Composable
fun Warning(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = Stash.colors.warning)
}
