package com.stashoptimizer.core.plan

import com.stashoptimizer.core.model.Category
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.core.model.Slots

enum class CellState { NORMAL, NEW, FREED, OVER, EMPTY }

data class GridCell(val category: Category?, val state: CellState)

/** The stash as coloured squares: one per slot, the slots the plan frees at the end. Ported from grid() in the prototype. */
object StashGrid {
    fun cells(
        items: Map<String, Item>,
        before: Map<String, Int>,
        after: Map<String, Int>,
        capacity: Int,
    ): List<GridCell> {
        val ids = (before.keys + after.keys).sortedWith(
            compareBy<String> { Category.ORDER.indexOf(Category.of(items[it])) }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { items[it]?.name ?: it },
        )
        val cells = ArrayList<GridCell>()
        var freed = 0
        for (id in ids) {
            val item = items[id]
            val b = Slots.of(item, before[id] ?: 0)
            val a = Slots.of(item, after[id] ?: 0)
            val c = Category.of(item)
            repeat(minOf(a, b)) { cells += GridCell(c, CellState.NORMAL) }
            repeat(maxOf(0, a - b)) { cells += GridCell(c, CellState.NEW) }
            freed += maxOf(0, b - a)
        }
        repeat(freed) { cells += GridCell(null, CellState.FREED) }
        val n = maxOf(capacity, cells.size)
        return List(n) { i ->
            when {
                i >= capacity -> GridCell(cells.getOrNull(i)?.category, CellState.OVER)
                i < cells.size -> cells[i]
                else -> GridCell(null, CellState.EMPTY)
            }
        }
    }
}
