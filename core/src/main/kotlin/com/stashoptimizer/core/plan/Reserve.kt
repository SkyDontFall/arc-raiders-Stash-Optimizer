package com.stashoptimizer.core.plan

import com.stashoptimizer.core.model.Goal

/**
 * Needed materials (the reserve). The optimizer never crafts, moves or sells below these amounts.
 *
 * reserve[item] = your own "keep at least" + the materials for every goal you ticked and haven't marked done.
 * Progress is tracked in the app: ARC Tracker is only used to load the stash.
 */
object Reserve {
    fun compute(keep: Map<String, Int>, activeGoals: Collection<Goal>): Map<String, Int> {
        val r = LinkedHashMap<String, Int>()
        for ((id, q) in keep) if (q > 0) r[id] = (r[id] ?: 0) + q
        for (g in activeGoals) for ((id, q) in g.req) r[id] = (r[id] ?: 0) + q
        return r
    }
}
