package com.stashoptimizer.core.model

import com.stashoptimizer.core.paste.ItemMatcher

/**
 * Brings saved data in line with the current game data's ids.
 *
 * Game data used to come from the community repository (`metal_parts`, `anvil_blueprint`); it now comes from
 * MetaForge (`metal-parts`, `anvil-recipe`). This moves every saved amount, choice and ticked goal over to the new
 * ids once, and again after a refresh in case MetaForge renames something. Ids it can't place are left alone, so
 * nothing is lost: an unknown stash item just shows as a placeholder.
 */
object IdMigration {
    fun remap(s: UserState, items: List<Item>, goalIds: Set<String>): UserState {
        val known = items.mapTo(HashSet()) { it.id }
        val matcher = ItemMatcher(items, s.idOverrides)
        val cache = HashMap<String, String>()
        fun canon(id: String): String = if (id in known) id else cache.getOrPut(id) {
            matcher.match(id, s.extraItems[id]?.name)?.takeIf { it in known } ?: id
        }
        fun sum(m: Map<String, Int>): Map<String, Int> {
            val out = LinkedHashMap<String, Int>()
            for ((id, q) in m) { val c = canon(id); out[c] = (out[c] ?: 0) + q }
            return out
        }
        fun max(m: Map<String, Int>): Map<String, Int> {
            val out = LinkedHashMap<String, Int>()
            for ((id, q) in m) { val c = canon(id); out[c] = maxOf(out[c] ?: 0, q) }
            return out
        }
        fun goal(g: String): String = when {
            g in goalIds -> g
            // Quest goals carry the quest id: q_a_bad_feeling becomes q_a-bad-feeling. Workshop and project
            // goals use the community's ids, which haven't changed.
            g.startsWith("q_") && ("q_" + g.drop(2).replace('_', '-')) in goalIds -> "q_" + g.drop(2).replace('_', '-')
            else -> g
        }
        return s.copy(
            inventory = sum(s.inventory),
            stored = sum(s.stored),
            keep = max(s.keep),
            never = s.never.mapTo(LinkedHashSet(), ::canon),
            goals = s.goals.mapTo(LinkedHashSet(), ::goal),
            doneGoals = s.doneGoals.mapTo(LinkedHashSet(), ::goal),
            // A placeholder whose item is now known isn't needed any more.
            extraItems = s.extraItems.filterKeys { canon(it) !in known },
            idOverrides = s.idOverrides.mapValues { (_, v) -> canon(v) },
        )
    }
}
