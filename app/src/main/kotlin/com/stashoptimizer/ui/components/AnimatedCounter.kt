package com.stashoptimizer.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashMotion

/**
 * A number whose digits roll like an odometer when it changes: up when it grows, down when it
 * shrinks. Each digit animates on its own, so 119 → 124 only rolls the last two.
 */
@Composable
fun AnimatedCounter(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = LocalContentColor.current,
    prefix: String = "",
    suffix: String = "",
) {
    var previous by remember { mutableIntStateOf(value) }
    val goingUp = value >= previous
    if (value != previous) {
        // Read the direction for this change, then remember the new value.
        previous = value
    }
    val text = value.toString()
    val reduced = Stash.reducedMotion
    Row(modifier.clearAndSetSemantics { contentDescription = "$prefix$value$suffix" }) {
        if (prefix.isNotEmpty()) Text(prefix, style = style, color = color)
        // Key digits by their position from the right so units stay units.
        text.forEachIndexed { i, ch ->
            val posFromRight = text.length - 1 - i
            androidx.compose.runtime.key(posFromRight) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = { rollSpec(goingUp, posFromRight, reduced) },
                    label = "digit",
                ) { c -> Text(c.toString(), style = style, color = color) }
            }
        }
        if (suffix.isNotEmpty()) Text(suffix, style = style, color = color)
    }
}

private fun rollSpec(up: Boolean, pos: Int, reduced: Boolean): ContentTransform {
    if (reduced) return fadeIn(tween(0)) togetherWith fadeOut(tween(0))
    val delay = pos * 40
    val dur = StashMotion.Medium
    val dir = if (up) 1 else -1
    return ContentTransform(
        targetContentEnter = slideInVertically(tween(dur, delay, StashMotion.EaseEmphasized)) { h -> dir * h } + fadeIn(tween(dur, delay)),
        initialContentExit = slideOutVertically(tween(dur, delay, StashMotion.EaseEmphasized)) { h -> -dir * h } + fadeOut(tween(dur / 2, delay)),
        sizeTransform = SizeTransform(clip = true),
    )
}
