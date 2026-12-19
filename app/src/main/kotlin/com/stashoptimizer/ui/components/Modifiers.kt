package com.stashoptimizer.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.stashoptimizer.ui.theme.LocalReducedMotion
import com.stashoptimizer.ui.theme.StashMotion

/** Shrinks slightly while pressed and springs back: tactile feedback for anything clickable. */
fun Modifier.pressScale(interaction: MutableInteractionSource, pressedScale: Float = 0.96f): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) pressedScale else 1f,
        animationSpec = StashMotion.bouncy(),
        label = "pressScale",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Fades and slides content up when it first appears, delayed by [index] so lists cascade in.
 * Runs once per composition; with reduced motion the content just appears.
 */
fun Modifier.enterStagger(index: Int, key: Any? = Unit, maxDelayItems: Int = 12): Modifier = composed {
    val reduced = LocalReducedMotion.current
    val progress = remember(key) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key) {
        if (!reduced) {
            progress.animateTo(
                1f,
                StashMotion.emphasized(StashMotion.Long, delayMs = index.coerceAtMost(maxDelayItems) * StashMotion.StaggerMs * 2),
            )
        }
    }
    graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 18.dp.toPx()
    }
}

/** A light sweep across the content: for loading skeletons and "fresh data" highlights. */
fun Modifier.shimmer(enabled: Boolean = true, highlight: Color = Color.White.copy(alpha = 0.08f)): Modifier =
    if (!enabled) this else composed {
        if (LocalReducedMotion.current) return@composed this
        val t = rememberInfiniteTransition(label = "shimmer")
        val x by t.animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
            label = "shimmerX",
        )
        drawWithContent {
            drawContent()
            val w = size.width
            drawRect(
                Brush.linearGradient(
                    colors = listOf(Color.Transparent, highlight, Color.Transparent),
                    start = Offset(w * x - w * 0.4f, 0f),
                    end = Offset(w * x, size.height),
                ),
            )
        }
    }

/** Remembers an interaction source; saves a line at call sites. */
@Composable
fun rememberInteraction(): MutableInteractionSource = remember { MutableInteractionSource() }
