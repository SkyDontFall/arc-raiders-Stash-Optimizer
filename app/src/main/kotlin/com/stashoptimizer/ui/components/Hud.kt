package com.stashoptimizer.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashMotion
import com.stashoptimizer.ui.theme.StashShapes

/**
 * The screen backdrop: base surface, a faint dot grid like plotting paper, and a warm glow in
 * the top corner. Put it on the root of each screen (or once in the scaffold).
 */
@Composable
fun Modifier.hudBackground(): Modifier {
    val base = MaterialTheme.colorScheme.background
    val dot = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.075f)
    val dark = base.luminance() < 0.5f
    return this.background(base).then(hudBackdrop(dot, dark))
}

private fun hudBackdrop(dot: Color, dark: Boolean): Modifier =
    Modifier.drawWithCache {
        val step = 22.dp.toPx()
        val w = size.width
        val h = size.height
        val points = buildList {
            var y = step / 2
            while (y < h) {
                var x = step / 2
                while (x < w) { add(Offset(x, y)); x += step }
                y += step
            }
        }
        val glow = Brush.radialGradient(
            colors = if (dark) listOf(Color(0x24F39A1E), Color(0x0AE5432D), Color.Transparent)
            else listOf(Color(0x1FF39A1E), Color(0x08E5432D), Color.Transparent),
            center = Offset(size.width * 0.1f, 0f),
            radius = size.maxDimension * 0.7f,
        )
        val vignette = Brush.verticalGradient(
            0.6f to Color.Transparent,
            1f to if (dark) Color(0x66000000) else Color(0x14000000),
        )
        onDrawBehind {
            drawPoints(points, PointMode.Points, dot, strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
            drawRect(glow)
            drawRect(vignette)
        }
    }

/**
 * The signature signal stripe: four slanted bands (red, orange, yellow, teal). When [animate] is
 * true the bands slide in one after another the first time it is shown.
 */
@Composable
fun StripeBand(
    modifier: Modifier = Modifier,
    bandWidth: Dp = 10.dp,
    height: Dp = 16.dp,
    gap: Dp = 3.dp,
    animate: Boolean = true,
    colors: List<Color> = Stash.colors.stripe,
) {
    val reduced = Stash.reducedMotion
    val anims = remember(colors.size) { List(colors.size) { Animatable(if (animate && !reduced) 0f else 1f) } }
    if (animate && !reduced) {
        anims.forEachIndexed { i, a ->
            LaunchedEffect(Unit) { a.animateTo(1f, StashMotion.emphasized(StashMotion.Medium, delayMs = 80 + i * 70)) }
        }
    }
    Canvas(modifier.width((bandWidth + gap) * colors.size + height * 0.6f).height(height)) {
        val bw = bandWidth.toPx()
        val g = gap.toPx()
        val slant = size.height * 0.6f
        colors.forEachIndexed { i, c ->
            val p = anims[i].value
            val x = i * (bw + g)
            val path = Path().apply {
                moveTo(x + slant, 0f)
                lineTo(x + slant + bw, 0f)
                lineTo(x + bw, size.height)
                lineTo(x, size.height)
                close()
            }
            // Slide down from above while fading in.
            clipRect {
                translate(top = (1f - p) * -size.height) { drawPath(path, c.copy(alpha = p)) }
            }
        }
    }
}

/**
 * Hazard-style moving stripes for "working" states: syncing, running the plan. Fills its bounds.
 */
@Composable
fun ChargingStripes(modifier: Modifier = Modifier, colors: List<Color> = Stash.colors.stripe, alpha: Float = 1f) {
    val reduced = Stash.reducedMotion
    val shift = if (reduced) 0f else {
        val t = rememberInfiniteTransition(label = "charging")
        val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "shift")
        v
    }
    Canvas(modifier) {
        val bw = size.height * 0.9f
        val period = bw * colors.size
        val offset = shift * period
        var x = -period + offset - size.height
        var i = 0
        clipRect {
            while (x < size.width + size.height) {
                val path = Path().apply {
                    moveTo(x + size.height, 0f)
                    lineTo(x + size.height + bw, 0f)
                    lineTo(x + bw, size.height)
                    lineTo(x, size.height)
                    close()
                }
                drawPath(path, colors[i % colors.size].copy(alpha = alpha))
                x += bw; i++
            }
        }
    }
}

/**
 * The main container: a chamfered plate with a hairline edge and small corner brackets.
 * [accent] adds a coloured bar on the leading edge (kind or status colour).
 */
@Composable
fun HudPanel(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    shape: Shape = StashShapes.Panel,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    brackets: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Stash.colors
    val interaction = rememberInteraction()
    val clickable = if (onClick != null) {
        Modifier.pressScale(interaction, 0.98f).clip(shape).clickable(interaction, indication = androidx.compose.material3.ripple(), onClick = onClick)
    } else Modifier.clip(shape)
    Box(
        modifier
            .then(clickable)
            .background(container, shape)
            .border(1.dp, colors.hairline, shape)
            .drawBehind {
                if (accent != null) {
                    drawRect(accent, topLeft = Offset(0f, 14.dp.toPx()), size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height - 28.dp.toPx()))
                }
                if (brackets) {
                    val l = 10.dp.toPx()
                    val s = Stroke(width = 1.5.dp.toPx())
                    val c = colors.hairlineStrong
                    // Top-end bracket.
                    drawPath(Path().apply { moveTo(size.width - l, 0f); lineTo(size.width, 0f); lineTo(size.width, l) }, c, style = s)
                    // Bottom-start bracket.
                    drawPath(Path().apply { moveTo(0f, size.height - l); lineTo(0f, size.height); lineTo(l, size.height) }, c, style = s)
                }
            },
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

/**
 * Section title: a mono eyebrow ("01 · CRAFT") in the accent colour, a condensed upper-case
 * title, an optional count, and trailing actions.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    index: Int? = null,
    eyebrow: String? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    count: Int? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            val tag = listOfNotNull(index?.let { "%02d".format(it) }, eyebrow?.uppercase()).joinToString("  ·  ")
            if (tag.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(14.dp).height(2.dp).background(accent))
                    Text(tag, style = Stash.type.eyebrow, color = accent, modifier = Modifier.padding(start = 6.dp))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    title.uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                if (count != null) CountBadge(count, accent)
            }
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
    }
}

@Composable
fun CountBadge(count: Int, color: Color = MaterialTheme.colorScheme.primary) {
    Box(
        Modifier.background(color.copy(alpha = 0.16f), StashShapes.Chip).padding(horizontal = 7.dp, vertical = 1.dp),
    ) {
        AnimatedCounter(count, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** A thin divider with a stripe tick at the start, for separating groups inside a panel. */
@Composable
fun HudDivider(modifier: Modifier = Modifier) {
    val c = Stash.colors
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawRect(c.hairline)
        drawRect(c.stripe.first(), size = androidx.compose.ui.geometry.Size(18.dp.toPx(), size.height))
    }
}
