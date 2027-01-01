package app.stashopt.core

/** The stash after the player did a plan step in the game. */
object PlanSteps {
    fun craft(s: AppState, crafts: List<CraftStep>): AppState {
        val inv = HashMap(s.inv)
        for (c in crafts) {
            for ((i, q) in c.uses) inv[i] = ((inv[i] ?: 0) - q).coerceAtLeast(0)
            inv[c.id] = Limits.qty((inv[c.id] ?: 0).toLong() + c.makes)
        }
        return s.copy(inv = inv.filterValues { it > 0 })
    }

    /** Moves [items] to the Outpost, never more than the stash has (a planned craft may not be done yet). */
    fun move(s: AppState, items: Map<String, Int>): AppState {
        val inv = HashMap(s.inv); val out = HashMap(s.out)
        for ((id, q) in items) {
            val n = minOf(q, inv[id] ?: 0)
            if (n <= 0) continue
            inv[id] = inv.getValue(id) - n
            out[id] = Limits.qty((out[id] ?: 0).toLong() + n)
        }
        return s.copy(inv = inv.filterValues { it > 0 }, out = out)
    }
}
