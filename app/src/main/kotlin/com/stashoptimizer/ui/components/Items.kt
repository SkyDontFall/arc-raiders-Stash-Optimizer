package com.stashoptimizer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stashoptimizer.core.model.Category
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.ui.theme.Rarity
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The item's picture stand-in: a chamfered tile tinted by rarity, the item's initials, and a
 * kind-coloured base strip. Unknown (placeholder) items get a dashed edge and a "?".
 */
@Composable
fun ItemMonogram(
    name: String,
    category: Category?,
    rarity: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    placeholder: Boolean = false,
) {
    val c = Stash.colors
    val rc = c.rarity(rarity)
    val kc = c.kind(category)
    val initials = remember(name) { initialsOf(name) }
    Box(modifier.size(size).clip(StashShapes.Tile), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(Brush.linearGradient(listOf(rc.copy(alpha = 0.34f), rc.copy(alpha = 0.06f)), Offset.Zero, Offset(size.toPx(), size.toPx())))
            drawRect(kc, Offset(0f, this.size.height - 3.dp.toPx()), Size(this.size.width, 3.dp.toPx()))
            val stroke = if (placeholder) {
                Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
            } else Stroke(1.dp.toPx())
            drawRect(rc.copy(alpha = if (placeholder) 0.9f else 0.55f), style = stroke)
        }
        Text(
            if (placeholder) "?" else initials,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = MaterialTheme.typography.titleLarge.fontSize * (size / 44.dp)),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 2.dp),
        )
    }
}

private fun initialsOf(name: String): String {
    val words = name.split(' ', '-', '_').filter { it.isNotBlank() && it.first().isLetterOrDigit() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

/** Kind tag: a coloured pip and the kind's name. */
@Composable
fun KindChip(category: Category, modifier: Modifier = Modifier, short: Boolean = false) {
    val color = Stash.colors.kind(category)
    Tag(
        text = if (short) shortLabel(category) else category.label,
        color = color,
        modifier = modifier,
        leading = { Box(Modifier.size(6.dp).background(color, StashShapes.Cell)) },
    )
}

private fun shortLabel(c: Category) = when (c) {
    Category.MATERIALS -> "Material"
    Category.USE -> "Ammo · Use"
    Category.GEAR -> "Gear"
    Category.TRINKETS -> "Trinket"
    Category.OTHER -> "Other"
}

/** Rarity tag: the rarity's name in its colour, with 1–5 pips. */
@Composable
fun RarityBadge(rarity: String?, modifier: Modifier = Modifier) {
    val r = Rarity.of(rarity)
    val color = Stash.colors.rarity(r)
    Tag(
        text = r.label,
        color = color,
        modifier = modifier,
        leading = {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(r.ordinal + 1) { Box(Modifier.size(width = 3.dp, height = 8.dp).background(color)) }
            }
        },
    )
}

/** A small chamfered label. */
@Composable
fun Tag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    filled: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .background(if (filled) color else color.copy(alpha = 0.12f), StashShapes.Chip)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        leading?.invoke()
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (filled) MaterialTheme.colorScheme.surface else color,
            maxLines = 1,
        )
    }
}

/**
 * − value + with 48dp targets. Holding a button repeats, faster the longer it is held, with a
 * haptic tick per step. The number rolls as it changes.
 */
@Composable
fun QuantityStepper(
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    min: Int = 0,
    max: Int = 99_999,
    step: Int = 1,
    onValueClick: (() -> Unit)? = null,
    label: String = "Quantity",
) {
    val current by rememberUpdatedState(value)
    val haptics = LocalHapticFeedback.current
    fun bump(dir: Int) {
        val next = (current + dir * step).coerceIn(min, max)
        if (next != current) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onChange(next)
        }
    }
    Row(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, StashShapes.Button)
            .border(1.dp, Stash.colors.hairline, StashShapes.Button),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RepeatButton(Icons.Rounded.Remove, "Decrease $label", enabled = value > min) { bump(-1) }
        Box(
            Modifier
                .widthIn(min = 44.dp)
                .height(48.dp)
                .then(if (onValueClick != null) Modifier.clickable(onClickLabel = "Type $label", onClick = onValueClick) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedCounter(value, style = Stash.type.number)
        }
        RepeatButton(Icons.Rounded.Add, "Increase $label", enabled = value < max) { bump(1) }
    }
}

@Composable
private fun RepeatButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onStep: () -> Unit,
) {
    val step by rememberUpdatedState(onStep)
    val interaction = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .size(48.dp)
            .pressScale(interaction, 0.85f)
            .clip(StashShapes.Button)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
                onClick { step(); true }
            }
            .then(if (enabled) Modifier.indication(interaction, ripple()) else Modifier)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val press = PressInteraction.Press(down.position)
                    scope.launch { interaction.emit(press) }
                    step()
                    val repeat = scope.launch {
                        delay(380)
                        var wait = 110L
                        while (true) { step(); delay(wait); wait = (wait * 0.88).toLong().coerceAtLeast(30) }
                    }
                    val up = waitForUpOrCancellation()
                    repeat.cancel()
                    scope.launch { interaction.emit(if (up != null) PressInteraction.Release(press) else PressInteraction.Cancel(press)) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
        )
    }
}

/**
 * One stash row: picture, name, kind, slots used and an optional "keep at least" note, with
 * trailing controls (usually a [QuantityStepper]).
 */
@Composable
fun ItemRow(
    item: Item,
    modifier: Modifier = Modifier,
    slots: Int? = null,
    keepAtLeast: Int? = null,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = Stash.colors
    val interaction = rememberInteraction()
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.pressScale(interaction, 0.985f).clip(StashShapes.Panel)
                        .clickable(interaction, ripple(), onClick = onClick)
                } else Modifier,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ItemMonogram(item.name, item.category, item.rarity, placeholder = item.placeholder)
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(6.dp).background(c.kind(item.category), StashShapes.Cell))
                val meta = buildList {
                    add(subtitle ?: item.type)
                    if (slots != null) add(if (slots == 1) "1 slot" else "$slots slots")
                    if (keepAtLeast != null && keepAtLeast > 0) add("keep ≥ $keepAtLeast")
                }.joinToString("  ·  ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (item.placeholder) {
                Text("Not in game data yet · stack size 1", style = MaterialTheme.typography.bodySmall, color = c.warning)
            }
        }
        trailing()
    }
}
