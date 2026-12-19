package com.stashoptimizer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashMotion
import com.stashoptimizer.ui.theme.StashShapes

/**
 * Chamfered text field. The edge lights up in the primary colour while focused. [secret] hides
 * the text (for API keys) and turns off suggestions.
 */
@Composable
fun StashTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    secret: Boolean = false,
    mono: Boolean = false,
    singleLine: Boolean = true,
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    trailing: @Composable (() -> Unit)? = null,
) {
    val c = Stash.colors
    val scheme = MaterialTheme.colorScheme
    val interaction = rememberInteraction()
    val focused by interaction.collectIsFocusedAsState()
    val edge by animateColorAsState(
        when {
            error != null -> c.negative
            focused -> scheme.primary
            else -> c.hairlineStrong
        },
        StashMotion.fade(),
        label = "fieldEdge",
    )
    val textStyle: TextStyle = (if (mono || secret) Stash.type.mono.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize) else MaterialTheme.typography.bodyLarge)
        .copy(color = scheme.onSurface)
    Column(modifier) {
        if (label != null) {
            Text(label.uppercase(), style = Stash.type.eyebrow, color = if (focused) scheme.primary else c.textMuted, modifier = Modifier.padding(bottom = 6.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = textStyle,
            cursorBrush = SolidColor(scheme.primary),
            interactionSource = interaction,
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (secret) KeyboardType.Password else keyboardType,
                imeAction = imeAction,
                autoCorrectEnabled = !secret && !mono,
            ),
            keyboardActions = KeyboardActions(onAny = { onImeAction() }),
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .background(scheme.surfaceContainerHigh, StashShapes.Button)
                        .border(if (focused) 1.5.dp else 1.dp, edge, StashShapes.Button)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (leadingIcon != null) Icon(leadingIcon, null, tint = if (focused) scheme.primary else c.textMuted)
                    Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                        if (value.isEmpty()) Text(placeholder, style = textStyle.copy(color = c.textMuted))
                        inner()
                    }
                    trailing?.invoke()
                }
            },
        )
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = c.negative, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Search box with a clear button that pops in once there is text. */
@Composable
fun StashSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search items",
) {
    StashTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier,
        placeholder = placeholder,
        leadingIcon = Icons.Rounded.Search,
        imeAction = ImeAction.Search,
        trailing = {
            AnimatedVisibility(query.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                StashIconButton(Icons.Rounded.Close, "Clear search", { onQueryChange("") }, tint = Stash.colors.textMuted)
            }
        },
    )
}

/**
 * Segmented choice (sort by Slots / Name / Kind, and so on). The selected plate slides between
 * options with a spring. Each option is at least 48dp tall.
 */
@Composable
fun HudSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Stash.colors
    val scheme = MaterialTheme.colorScheme
    val reduced = Stash.reducedMotion
    val haptics = LocalHapticFeedback.current
    val pos = remember { Animatable(selectedIndex.toFloat()) }
    LaunchedEffect(selectedIndex) {
        if (reduced) pos.snapTo(selectedIndex.toFloat()) else pos.animateTo(selectedIndex.toFloat(), StashMotion.bouncy())
    }
    val plate = scheme.primary
    Row(
        modifier
            .heightIn(min = 48.dp)
            .background(scheme.surfaceContainerHigh, StashShapes.Button)
            .border(1.dp, c.hairline, StashShapes.Button)
            .drawBehind {
                if (options.isEmpty()) return@drawBehind
                val w = size.width / options.size
                val inset = 4.dp.toPx()
                drawRect(plate, Offset(pos.value * w + inset, inset), Size(w - inset * 2, size.height - inset * 2))
            }
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            val tint by animateColorAsState(if (selected) scheme.onPrimary else scheme.onSurfaceVariant, StashMotion.fade(), label = "segTint")
            val interaction = rememberInteraction()
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .pressScale(interaction, 0.94f)
                    .selectable(selected, interaction, indication = null, role = Role.Tab) {
                        if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(i)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
            }
        }
    }
}
