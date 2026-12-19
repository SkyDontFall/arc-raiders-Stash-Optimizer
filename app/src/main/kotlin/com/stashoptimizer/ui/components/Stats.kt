package com.stashoptimizer.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashMotion

/**
 * The stash capacity bar. Paper fill = slots used after the plan; green hatching = slots the plan
 * frees; red = slots over capacity (pulses). A tick every 8 slots, a tall tick every 24 (one
 * stash level). Values spring to their new size.
 */
@Composable
fun CapacityGauge(
    used: Int,
    capacity: Int,
    modifier: Modifier = Modifier,
    afterPlan: Int = used,
    height: Dp = 14.dp,
) {
    val c = Stash.colors
    val scheme = MaterialTheme.colorScheme
    val reduced = Stash.reducedMotion
    val max = maxOf(capacity, used, afterPlan, 1).toFloat()
    val usedA = remember { Animatable(0f) }
    val afterA = remember { Animatable(0f) }
    LaunchedEffect(used, max) { usedA.animateTo(used / max, if (reduced) tween(0) else StashMotion.gentle()) }
    LaunchedEffect(afterPlan, max) { afterA.animateTo(afterPlan / max, if (reduced) tween(0) else StashMotion.bouncy()) }
    val pulse = if (used > capacity && !reduced) {
        val t = rememberInfiniteTransition(label = "over")
        val v by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "overPulse")
        v
    } else 1f
    val fill = scheme.onSurface
    Canvas(
        modifier.fillMaxWidth().height(height + 6.dp).semantics {
            contentDescription = "$used of $capacity slots used" + if (afterPlan < used) ", $afterPlan after the plan" else ""
        },
    ) {
        val barH = height.toPx()
        val top = size.height - barH
        val capX = size.width * (capacity / max)
        // Track.
        drawRect(c.cellEmpty, Offset(0f, top), Size(capX, barH))
        if (capX < size.width) drawRect(c.negative.copy(alpha = 0.12f), Offset(capX, top), Size(size.width - capX, barH))
        // After-plan fill.
        val afterX = size.width * afterA.value
        val usedX = size.width * usedA.value
        drawRect(fill.copy(alpha = 0.92f), Offset(0f, top), Size(minOf(afterX, capX), barH))
        // Freed: hatched band between after and used.
        if (usedX > afterX) {
            clipRect(afterX, top, usedX, top + barH) {
                drawRect(c.positive.copy(alpha = 0.25f), Offset(afterX, top), Size(usedX - afterX, barH))
                val step = 6.dp.toPx()
                var x = afterX - barH
                while (x < usedX) {
                    drawLine(c.positive, Offset(x, top + barH), Offset(x + barH, top), strokeWidth = 2.dp.toPx())
                    x += step
                }
            }
        }
        // Over capacity.
        val overEnd = maxOf(afterX, usedX)
        if (overEnd > capX) drawRect(c.negative.copy(alpha = pulse), Offset(capX, top), Size(overEnd - capX, barH))
        // Ticks.
        val per = size.width / max
        var s = 8
        while (s < max) {
            val x = s * per
            val tall = s % 24 == 0
            drawLine(
                scheme.surface.copy(alpha = 0.7f),
                Offset(x, if (tall) top - 3.dp.toPx() else top),
                Offset(x, top + barH),
                strokeWidth = if (tall) 1.5.dp.toPx() else 1.dp.toPx(),
            )
            s += 8
        }
        // Capacity marker.
        drawLine(scheme.primary, Offset(capX, 0f), Offset(capX, size.height), strokeWidth = 2.dp.toPx())
    }
}

/** One labelled number: an eyebrow label, a rolling number and an optional unit or note. */
@Composable
fun StatReadout(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = Stash.type.stat,
    unit: String? = null,
    note: String? = null,
    noteColor: Color = Stash.colors.textMuted,
) {
    val animated by animateColorAsState(color, StashMotion.fade(StashMotion.Medium), label = "statColor")
    Column(modifier) {
        Text(label.uppercase(), style = Stash.type.eyebrow, color = Stash.colors.textMuted)
        Row(verticalAlignment = Alignment.Bottom) {
            AnimatedCounter(value, style = style, color = animated)
            if (unit != null) {
                Text(
                    unit,
                    style = MaterialTheme.typography.labelLarge,
                    color = Stash.colors.textMuted,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                )
            }
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = noteColor)
    }
}

/**
 * The Plan screen's headline: slots used now (hero size), what the plan leaves, and free or over,
 * with the capacity gauge underneath.
 */
@Composable
fun SlotsHero(
    now: Int,
    afterPlan: Int,
    capacity: Int,
    modifier: Modifier = Modifier,
) {
    val c = Stash.colors
    val freeAfter = capacity - afterPlan
    val overNow = now > capacity
    HudPanel(modifier.fillMaxWidth(), accent = if (overNow) c.negative else MaterialTheme.colorScheme.primary) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("SLOTS IN USE", style = Stash.type.eyebrow, color = c.textMuted)
                Row(verticalAlignment = Alignment.Bottom) {
                    AnimatedCounter(now, style = Stash.type.hero, color = if (overNow) c.negative else MaterialTheme.colorScheme.onSurface)
                    Text(
                        "/$capacity",
                        style = MaterialTheme.typography.headlineMedium,
                        color = c.textMuted,
                        modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                    )
                }
            }
            StripeBand(Modifier.padding(bottom = 16.dp))
        }
        Spacer(Modifier.height(8.dp))
        CapacityGauge(used = now, capacity = capacity, afterPlan = afterPlan)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatReadout("After plan", afterPlan, Modifier.weight(1f), unit = "slots")
            VerticalHairline()
            StatReadout(
                label = if (freeAfter >= 0) "Free after" else "Still over",
                value = kotlin.math.abs(freeAfter),
                modifier = Modifier.weight(1f),
                color = if (freeAfter >= 0) c.positive else c.negative,
                unit = "slots",
            )
            VerticalHairline()
            StatReadout("Plan frees", maxOf(0, now - afterPlan), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, unit = "slots")
        }
    }
}

@Composable
private fun VerticalHairline() {
    val c = Stash.colors.hairline
    Canvas(Modifier.width(1.dp).fillMaxHeight()) { drawRect(c) }
}
