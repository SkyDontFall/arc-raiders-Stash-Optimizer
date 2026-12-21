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

    /** Names of the wishes an overflow item would go to. */
    fun neededBy(s: AppState, d: GameData, id: String): List<String> = Wishlist.keptFor(s, d, id)
}
