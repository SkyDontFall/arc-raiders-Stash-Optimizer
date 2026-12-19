package com.stashoptimizer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashoptimizer.core.model.Category
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashMotion
import com.stashoptimizer.ui.theme.StashShapes

/** One item and amount on a plan card. */
data class ActionLine(
    val name: String,
    val quantity: Int,
    val category: Category?,
    val rarity: String? = null,
)

enum class PlanAction(val label: String) { CRAFT("Craft"), MOVE("Move to outpost"), SELL("Sell or recycle") }

/**
 * A plan suggestion (craft, move or sell). Collapsed it shows the result, what goes in and the
 * slots it frees. Tap to expand details: warnings, notes and the action buttons. The expand
 * chevron rotates and the body unfolds with a spring.
 *
 * @param inputs what is used up (craft) or moved/sold; [output] is what a craft makes.
 * @param eyebrow small context line, such as "Workbench · level 2" or "Diner cupboard".
 * @param notes extra facts, such as "Coins 1,240 → 980".
 * @param warnings shown in amber, such as "Can't be broken back down".
 * @param highlight marks the card, such as "needed to get under capacity".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActionCard(
    action: PlanAction,
    title: String,
    slotsFreed: Int,
    modifier: Modifier = Modifier,
    inputs: List<ActionLine> = emptyList(),
    output: ActionLine? = null,
    eyebrow: String? = null,
    notes: List<String> = emptyList(),
    warnings: List<String> = emptyList(),
    highlight: String? = null,
    initiallyExpanded: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = Stash.colors
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, StashMotion.bouncy(), label = "chevron")
    val accent = when (action) {
        PlanAction.CRAFT -> MaterialTheme.colorScheme.primary
        PlanAction.MOVE -> c.materials
        PlanAction.SELL -> c.trinkets
    }
    val lead = output ?: inputs.firstOrNull()
    HudPanel(
        modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        accent = accent,
        onClick = { expanded = !expanded },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (lead != null) ItemMonogram(lead.name, lead.category, lead.rarity)
            Column(Modifier.weight(1f)) {
                Text(
                    (action.label + (eyebrow?.let { "  ·  $it" } ?: "")).uppercase(),
                    style = Stash.type.eyebrow,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            FreedBadge(slotsFreed)
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = c.textMuted,
                modifier = Modifier.graphicsLayer { rotationZ = chevron },
            )
        }
        if (highlight != null) {
            Spacer(Modifier.height(8.dp))
            Tag(highlight, color = c.negative)
        }
        if (inputs.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                inputs.forEach { LineChip(it) }
                if (output != null) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = c.textMuted, modifier = Modifier.size(16.dp))
                    LineChip(output, emphasized = true)
                }
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(StashMotion.snappy()) + fadeIn(StashMotion.fade(StashMotion.Medium)),
            exit = shrinkVertically(StashMotion.snappy()) + fadeOut(StashMotion.fade()),
        ) {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HudDivider()
                warnings.forEach { w ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.WarningAmber, null, tint = c.warning, modifier = Modifier.size(18.dp))
                        Text(w, style = MaterialTheme.typography.bodyMedium, color = c.warning)
                    }
                }
                notes.forEach { n -> Text(n, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
}

/** "+3 SLOTS" in green: what a suggestion frees. */
@Composable
fun FreedBadge(slots: Int, modifier: Modifier = Modifier) {
    val c = Stash.colors
    val color = if (slots > 0) c.positive else c.textMuted
    Column(
        modifier.background(color.copy(alpha = 0.12f), StashShapes.Chip).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedCounter(slots, style = Stash.type.number, color = color, prefix = if (slots > 0) "+" else "")
        Text("SLOTS", style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
private fun LineChip(line: ActionLine, emphasized: Boolean = false) {
    val c = Stash.colors
    val kc = c.kind(line.category)
    Row(
        Modifier
            .background(if (emphasized) kc.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh, StashShapes.Chip)
            .padding(start = 4.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(width = 3.dp, height = 14.dp).background(kc))
        Text("${line.quantity}×", style = MaterialTheme.typography.labelMedium, color = if (emphasized) kc else Color.Unspecified)
        Text(line.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
