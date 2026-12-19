package com.stashoptimizer.core.model

import kotlin.math.max

/** Stash slot arithmetic. Every stack of an item takes one slot, up to the item's stack size. */
object Slots {
    /** slots(item, qty) = ceil(qty / stackSize) when qty > 0, else 0. */
    fun of(stackSize: Int, qty: Int): Int {
        if (qty <= 0) return 0
        val s = max(1, stackSize)
        return (qty + s - 1) / s
    }

    fun of(item: Item?, qty: Int): Int = of(item?.stackSize ?: 1, qty)

    fun used(inventory: Map<String, Int>, items: Map<String, Item>): Int =
        inventory.entries.sumOf { (id, q) -> of(items[id], q) }
}

/** Stash size: 64 slots at level 1, +24 per level, up to 280 at level 10. */
object StashSize {
    const val BASE = 64
    const val PER_LEVEL = 24
    const val MAX_LEVEL = 10
    const val MAX_TYPED = 999

    fun forLevel(level: Int): Int = BASE + PER_LEVEL * (level.coerceIn(1, MAX_LEVEL) - 1)
    val levels: List<Int> get() = (1..MAX_LEVEL).map(::forLevel)
    fun levelOf(slots: Int): Int? = levels.indexOf(slots).takeIf { it >= 0 }?.plus(1)
}
