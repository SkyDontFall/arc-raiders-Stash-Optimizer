package com.stashoptimizer.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashMotion
import com.stashoptimizer.ui.theme.StashShapes

enum class ButtonKind { Primary, Tonal, Outline, Danger, Ghost }

/**
 * The app's button: chamfered, presses in with a spring, ticks the haptics, and can show a
 * shape-morphing loading indicator in place of its label. Primary buttons carry a small stripe
 * notch on the trailing edge. Minimum height 48dp.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StashButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
) {
    val scheme = MaterialTheme.colorScheme
    val c = Stash.colors
    val (bg, fg) = when (kind) {
        ButtonKind.Primary -> scheme.primary to scheme.onPrimary
        ButtonKind.Tonal -> scheme.surfaceContainerHighest to scheme.onSurface
        ButtonKind.Outline -> Color.Transparent to scheme.onSurface
        ButtonKind.Danger -> scheme.error to scheme.onError
        ButtonKind.Ghost -> Color.Transparent to scheme.primary
    }
    val active = enabled && !loading
    val bgA by animateColorAsState(if (enabled) bg else bg.copy(alpha = if (bg == Color.Transparent) 0f else 0.35f), StashMotion.fade(), label = "btnBg")
    val fgA by animateColorAsState(if (enabled) fg else fg.copy(alpha = 0.5f), StashMotion.fade(), label = "btnFg")
    val haptics = LocalHapticFeedback.current
    val interaction = rememberInteraction()
    Box(
        modifier
            .defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
            .pressScale(interaction)
            .clip(StashShapes.Button)
            .background(bgA)
            .then(if (kind == ButtonKind.Outline) Modifier.border(1.dp, c.hairlineStrong, StashShapes.Button) else Modifier)
            .clickable(interaction, ripple(color = fg), enabled = active, role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .drawWithContent {
                drawContent()
                if (kind == ButtonKind.Primary && enabled) {
                    // Three slanted stripe slivers tucked into the bottom-end corner.
                    val h = 10.dp.toPx()
                    val w = 3.dp.toPx()
                    repeat(3) { i ->
                        val x = size.width - 26.dp.toPx() + i * (w + 2.dp.toPx())
                        val y = size.height - h - 5.dp.toPx()
                        drawPath(
                            Path().apply { moveTo(x + h * 0.4f, y); lineTo(x + h * 0.4f + w, y); lineTo(x + w, y + h); lineTo(x, y + h); close() },
                            fgA.copy(alpha = 0.4f - i * 0.12f),
                        )
                    }
                }
            }
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = loading,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.8f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.8f)) },
            label = "btnLoading",
        ) { isLoading ->
            if (isLoading) {
                LoadingIndicator(Modifier.size(24.dp), color = fgA)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (icon != null) Icon(icon, contentDescription = null, tint = fgA, modifier = Modifier.size(20.dp))
                    Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = fgA)
                }
            }
        }
    }
}

/** A square 48dp icon button in the same chamfered style. */
@Composable
fun StashIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    container: Color = Color.Transparent,
    enabled: Boolean = true,
) {
    val interaction = rememberInteraction()
    Box(
        modifier
            .size(48.dp)
            .pressScale(interaction, 0.88f)
            .clip(StashShapes.Button)
            .background(container)
            .clickable(interaction, ripple(), enabled = enabled, role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}
