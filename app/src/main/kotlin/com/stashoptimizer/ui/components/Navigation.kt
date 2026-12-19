package com.stashoptimizer.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashoptimizer.ui.navigation.TopLevelRoute
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashMotion
import com.stashoptimizer.ui.theme.StashShapes
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/** The blur source shared by the content and the glass bars. Provided by [GlassHost]. */
val LocalGlassState = staticCompositionLocalOf<HazeState?> { null }

/**
 * Hosts frosted glass: everything inside can blur what [glassSource] content draws behind it.
 * Wrap the scaffold in it once.
 */
@Composable
fun GlassHost(content: @Composable () -> Unit) {
    val state = rememberHazeState()
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassState provides state, content = content)
}

/** Marks content that glass bars blur (usually the NavHost). */
@Composable
fun Modifier.glassSource(): Modifier {
    val state = LocalGlassState.current ?: return this
    return this.hazeSource(state)
}

/** Frosted glass behind a bar: blurs [glassSource] content, tinted with the surface colour. */
@Composable
fun Modifier.glass(tint: Color = Stash.colors.glass): Modifier {
    val state = LocalGlassState.current
    val style = remember(tint) {
        HazeBlurStyle {
            blurRadius(22.dp)
            noiseFactor(0.06f)
            backgroundColor(tint)
        }
    }
    return if (state == null) this.background(tint.copy(alpha = 0.96f))
    else this.hazeBlur(HazeInput.Sources(state), style).background(tint.copy(alpha = tint.alpha * 0.5f))
}

/**
 * Bottom navigation: a floating chamfered glass bar. The selected tab's plate slides over with
 * a spring, a four-colour stripe rides on top of it, and the icon pops. A haptic tick plays on
 * each change.
 */
@Composable
fun StashNavBar(
    selected: TopLevelRoute?,
    onSelect: (TopLevelRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    HudNavBar(
        items = TopLevelRoute.entries.map { NavItem(it.label, it.icon) },
        selectedIndex = selected?.ordinal ?: -1,
        onSelect = { onSelect(TopLevelRoute.entries[it]) },
        modifier = modifier,
    )
}

data class NavItem(val label: String, val icon: ImageVector)

/** The generic bar behind [StashNavBar]; usable with any list of destinations. */
@Composable
fun HudNavBar(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Stash.colors
    val scheme = MaterialTheme.colorScheme
    val reduced = Stash.reducedMotion
    val haptics = LocalHapticFeedback.current
    var widthPx by remember { mutableIntStateOf(0) }
    val indicator = remember { Animatable(selectedIndex.coerceAtLeast(0).toFloat()) }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex < 0) return@LaunchedEffect
        if (reduced) indicator.snapTo(selectedIndex.toFloat())
        else indicator.animateTo(selectedIndex.toFloat(), StashMotion.bouncy())
    }
    val showIndicator = selectedIndex >= 0
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(StashShapes.PanelLarge)
                .glass()
                .border(1.dp, c.hairlineStrong, StashShapes.PanelLarge)
                .onSizeChanged { widthPx = it.width }
                .drawBehind {
                    if (!showIndicator || items.isEmpty()) return@drawBehind
                    val itemW = size.width / items.size
                    val pad = 6.dp.toPx()
                    val x = indicator.value * itemW + pad
                    val w = itemW - pad * 2
                    val top = pad
                    val h = size.height - pad * 2
                    drawRect(scheme.primary.copy(alpha = 0.16f), Offset(x, top), Size(w, h))
                    // Stripe on top of the plate.
                    val seg = w / c.stripe.size
                    c.stripe.forEachIndexed { i, col -> drawRect(col, Offset(x + i * seg, top), Size(seg, 2.5.dp.toPx())) }
                }
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { i, item ->
                NavCell(
                    item = item,
                    selected = i == selectedIndex,
                    onClick = {
                        if (i != selectedIndex) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(i)
                    },
                )
            }
        }
    }
}

@Composable
private fun RowScope.NavCell(item: NavItem, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint by animateColorAsState(if (selected) scheme.primary else Stash.colors.textMuted, StashMotion.fade(StashMotion.Medium), label = "navTint")
    val scale by animateFloatAsState(if (selected) 1.12f else 1f, StashMotion.bouncy(), label = "navScale")
    val lift by animateFloatAsState(if (selected) -2f else 0f, StashMotion.bouncy(), label = "navLift")
    val interaction = rememberInteraction()
    Column(
        Modifier
            .weight(1f)
            .fillMaxSize()
            .selectable(selected, interaction, ripple(bounded = false, radius = 36.dp), role = Role.Tab, onClick = onClick)
            .pressScale(interaction, 0.9f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            item.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp).graphicsLayer { scaleX = scale; scaleY = scale; translationY = lift * density },
        )
        Spacer(Modifier.height(3.dp))
        Text(
            item.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}

/**
 * Screen top bar: an eyebrow line, a big condensed title and actions. When [scrolled] is true it
 * turns to glass with a hairline, so content passing underneath stays readable.
 */
@Composable
fun StashTopBar(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    scrolled: Boolean = false,
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = Stash.colors
    val lineAlpha by animateFloatAsState(if (scrolled) 1f else 0f, StashMotion.fade(StashMotion.Medium), label = "topLine")
    val titleScale by animateFloatAsState(if (scrolled) 0.82f else 1f, StashMotion.snappy(), label = "topTitle")
    Box(
        modifier
            .fillMaxWidth()
            .then(if (scrolled) Modifier.glass() else Modifier)
            .drawBehind { drawRect(c.hairline.copy(alpha = c.hairline.alpha * lineAlpha), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = if (navigation != null) 4.dp else 20.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigation?.invoke()
            Column(
                Modifier.weight(1f).graphicsLayer {
                    scaleX = titleScale; scaleY = titleScale
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                },
            ) {
                if (eyebrow != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StripeBand(bandWidth = 5.dp, height = 8.dp, gap = 2.dp)
                        Text(eyebrow.uppercase(), style = Stash.type.eyebrow, color = c.textMuted, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Text(title.uppercase(), style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}
