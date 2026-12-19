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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stashoptimizer.core.model.Category
import com.stashoptimizer.core.plan.CellState
import com.stashoptimizer.core.plan.GridCell
import com.stashoptimizer.ui.theme.Stash
import com.stashoptimizer.ui.theme.StashShapes
import kotlin.math.ceil

/**
 * The stash as coloured squares, one per slot, coloured by kind. Cells power on in a diagonal wave
 * when [cells] change; slots the plan frees pulse green with a dashed edge; slots over capacity
 * are red and hatched. A faint scan line sweeps down every few seconds.
 *
 * @param columns cells per row. 0 picks a size that keeps cells about 18dp wide.
 */
@Composable
fun SlotGrid(
    cells: List<GridCell>,
    modifier: Modifier = Modifier,
    columns: Int = 0,
    gap: androidx.compose.ui.unit.Dp = 3.dp,
) {
    val c = Stash.colors
    val reduced = Stash.reducedMotion
    val wave = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(cells) {
        if (!reduced) {
            wave.snapTo(0f)
            wave.animateTo(1f, tween(1100, easing = LinearEasing))
        }
    }
    val infinite = rememberInfiniteTransition(label = "grid")
    val pulse by infinite.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    val scan by infinite.animateFloat(-0.2f, 1.6f, infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart), label = "scan")
    val freed = cells.count { it.state == CellState.FREED }
    val over = cells.count { it.state == CellState.OVER }
    val used = cells.count { it.state != CellState.EMPTY && it.state != CellState.FREED }

    BoxWithConstraints(
        modifier.fillMaxWidth().semantics {
            contentDescription = "Stash grid: $used slots filled" +
                (if (freed > 0) ", $freed freed by the plan" else "") + (if (over > 0) ", $over over capacity" else "")
        },
    ) {
        val cols = if (columns > 0) columns else (maxWidth / 18.dp).toInt().coerceIn(8, 24)
        val rows = ceil(cells.size / cols.toFloat()).toInt().coerceAtLeast(1)
        val cellSize = (maxWidth - gap * (cols - 1)) / cols
        Canvas(Modifier.fillMaxWidth().height(cellSize * rows + gap * (rows - 1))) {
            val cs = cellSize.toPx()
            val g = gap.toPx()
            val radius = CornerRadius(2.dp.toPx())
            val diagonals = rows + cols
            val w = wave.value
            cells.forEachIndexed { i, cell ->
                val r = i / cols
                val col = i % cols
                // Local power-on progress for this cell along the diagonal wave.
                val local = ((w * (diagonals + 8) - (r + col)) / 8f).coerceIn(0f, 1f)
                if (local <= 0f) return@forEachIndexed
                val inset = (1f - local) * cs / 2f
                val tl = Offset(col * (cs + g) + inset, r * (cs + g) + inset)
                val sz = Size(cs - inset * 2, cs - inset * 2)
                val kind = c.kind(cell.category)
                when (cell.state) {
                    CellState.NORMAL -> drawRoundRect(kind.copy(alpha = 0.88f * local), tl, sz, radius)
                    CellState.NEW -> {
                        drawRoundRect(kind.copy(alpha = local), tl, sz, radius)
                        drawCircle(Color.White.copy(alpha = 0.85f * local), sz.minDimension * 0.16f, tl + Offset(sz.width / 2, sz.height / 2))
                    }
                    CellState.FREED -> {
                        val a = if (reduced) 1f else pulse
                        drawRoundRect(c.cellFreed.copy(alpha = 0.18f * local), tl, sz, radius)
                        drawRoundRect(
                            c.cellFreed.copy(alpha = a * local), tl, sz, radius,
                            style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))),
                        )
                    }
                    CellState.OVER -> {
                        drawRoundRect((if (cell.category != null) kind else c.cellOver).copy(alpha = 0.5f * local), tl, sz, radius)
                        clipRect(tl.x, tl.y, tl.x + sz.width, tl.y + sz.height) {
                            var x = tl.x - sz.height
                            while (x < tl.x + sz.width) {
                                drawLine(c.cellOver.copy(alpha = (if (reduced) 1f else pulse) * local), Offset(x, tl.y + sz.height), Offset(x + sz.height, tl.y), 1.5.dp.toPx())
                                x += 4.dp.toPx()
                            }
                        }
                    }
                    CellState.EMPTY -> drawRoundRect(c.cellEmpty.copy(alpha = local), tl, sz, radius)
                }
            }
            if (!reduced && w >= 1f) {
                val y = scan * size.height
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.07f), Color.Transparent),
                        startY = y - 24.dp.toPx(),
                        endY = y + 24.dp.toPx(),
                    ),
                    topLeft = Offset(0f, y - 24.dp.toPx()),
                    size = Size(size.width, 48.dp.toPx()),
                )
            }
        }
    }
}

/** The key for [SlotGrid]: a small swatch per kind, plus freed and over. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SlotLegend(modifier: Modifier = Modifier, showFreed: Boolean = true, showOver: Boolean = false) {
    val c = Stash.colors
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Category.ORDER.forEach { LegendSwatch(c.kind(it), it.label) }
        if (showFreed) LegendSwatch(c.cellFreed, "Freed", outlined = true)
        if (showOver) LegendSwatch(c.cellOver, "Over")
    }
}

@Composable
private fun LegendSwatch(color: Color, label: String, outlined: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(10.dp).then(
                if (outlined) Modifier.background(color.copy(alpha = 0.2f), StashShapes.Cell).border(1.dp, color, StashShapes.Cell)
                else Modifier.background(color, StashShapes.Cell),
            ),
        )
        Text(label, style = MaterialTheme.typography.labelMedium, color = Stash.colors.textMuted)
    }
}
