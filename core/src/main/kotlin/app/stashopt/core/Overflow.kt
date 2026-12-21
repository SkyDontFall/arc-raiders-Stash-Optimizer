package app.stashopt.core

/**
 * The game's stash overflow (2.4). The player can't sell, recycle, move or craft with overflow items,
 * so they are never stash: no slots, no suggestions, never "Ready". They count only as a future step:
 * they lower what is still left to find, shown as waiting until a later sync finds them in the stash.
 */
object Overflow {
    /** One need of [need] for an item: [have] from the stash, [waiting] covered by overflow, [short] still to find. */
    data class Split(val have: Int, val waiting: Int, val short: Int) {
        val enough get() = short == 0 && waiting == 0
        val waitingOnly get() = short == 0 && waiting > 0
    }

    fun split(need: Int, stash: Int, overflow: Int): Split {
        val have = minOf(stash.coerceAtLeast(0), need.coerceAtLeast(0))
        val waiting = minOf(overflow.coerceAtLeast(0), need - have)
        return Split(have, waiting, need - have - waiting)
    }

    fun split(s: AppState, id: String, need: Int) = split(need, s.inv[id] ?: 0, s.overflow[id] ?: 0)

    /** For a goal's item list: how many items the stash covers, and how many more overflow would cover. */
    data class Count(val have: Int, val waiting: Int, val of: Int)

    fun count(s: AppState, req: Map<String, Int>): Count {
        var have = 0; var waiting = 0
        for ((id, q) in req) { val x = split(s, id, q); if (x.enough) have++ else if (x.waitingOnly) waiting++ }
        return Count(have, waiting, req.size)
    }

    /**
     * Room the stash needs before the game can move overflow in (R: it does so on its own once there
     * is room). [stacks] = slots the overflow takes, [needed] = overflow items a plan still needs.
     */
    data class Room(val stacks: Int, val needed: List<String>, val free: Int, val freeAfter: Int) {
        /** Slots to free now so all of the overflow fits. */
        val toFree get() = (stacks - free).coerceAtLeast(0)
        /** The plan's own steps (craft, move) leave enough room. */
        val planIsEnough get() = freeAfter >= stacks
    }

    /** The "free N slots for overflow" step: only when the overflow doesn't fit and holds something a plan needs. */
    fun room(s: AppState, p: Plan, opt: Optimizer): Room? {
        if (s.overflow.isEmpty()) return null
        val needed = s.overflow.keys.filter { (p.reserve[it] ?: 0) > (s.inv[it] ?: 0) }.sorted()
        if (needed.isEmpty()) return null
        val stacks = maxOf(s.arcOverflow, s.overflow.entries.sumOf { opt.slots(it.key, it.value) })
        val free = (s.slots - p.usedNow).coerceAtLeast(0)
        if (stacks <= free) return null
        return Room(stacks, needed, free, (s.slots - p.usedAfter).coerceAtLeast(0))
    }
}
