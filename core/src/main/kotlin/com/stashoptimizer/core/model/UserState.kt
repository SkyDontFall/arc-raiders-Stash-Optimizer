package com.stashoptimizer.core.model

import com.stashoptimizer.core.plan.PlanResult
import kotlinx.serialization.Serializable

/** An item from ARC Tracker's stash that game data doesn't know yet. */
@Serializable
data class ExtraItem(
    val name: String,
    val type: String = "Misc",
    val value: Int = 0,
    val stackSize: Int = 1,
) {
    fun toItem(id: String) = Item.placeholder(id, name, type, value, stackSize)
}

/**
 * Everything you change in the app (no keys). Used for undo snapshots and for Backup and Restore.
 */
@Serializable
data class UserState(
    val inventory: Map<String, Int> = emptyMap(),
    val stored: Map<String, Int> = emptyMap(),
    val keep: Map<String, Int> = emptyMap(),
    val never: Set<String> = emptySet(),
    val goals: Set<String> = emptySet(),
    val capacity: Int = DEFAULT_CAPACITY,
    val furniture: List<OwnedFurniture> = emptyList(),
    val furnitureTypes: List<FurnitureType> = FurnitureType.DEFAULTS,
    val benchLevels: Map<String, Int> = emptyMap(),
    val includeGear: Boolean = false,
    val extraItems: Map<String, ExtraItem> = emptyMap(),
    /** Goals you marked done. Their materials are no longer kept, even if still ticked. */
    val doneGoals: Set<String> = emptySet(),
    /**
     * Stash items you matched by hand: an ARC Tracker id (or [com.stashoptimizer.core.paste.ItemMatcher.nameKey]
     * of a name) to the item it means. Remembered for every later sync.
     */
    val idOverrides: Map<String, String> = emptyMap(),
) {
    companion object {
        const val DEFAULT_CAPACITY = 160
    }
}

/** Pure state changes behind the app's buttons. */
object StateOps {
    private fun MutableMap<String, Int>.addQty(id: String, delta: Int) {
        val v = (this[id] ?: 0) + delta
        if (v <= 0) remove(id) else this[id] = v
    }

    fun setQty(s: UserState, id: String, qty: Int): UserState =
        s.copy(inventory = s.inventory.toMutableMap().apply { if (qty > 0) put(id, qty) else remove(id) })

    fun addQty(s: UserState, id: String, delta: Int): UserState =
        s.copy(inventory = s.inventory.toMutableMap().apply { addQty(id, delta) })

    fun setKeep(s: UserState, id: String, qty: Int): UserState =
        s.copy(keep = s.keep.toMutableMap().apply { if (qty > 0) put(id, qty) else remove(id) })

    /** "I crafted these": take the inputs out, put the products in. */
    fun applyCrafts(s: UserState, plan: PlanResult): UserState {
        val inv = s.inventory.toMutableMap()
        for (c in plan.crafts) {
            for ((i, q) in c.uses) inv.addQty(i, -q)
            inv.addQty(c.itemId, c.makes)
        }
        return s.copy(inventory = inv)
    }

    /** "I moved these": move what the plan put in furniture from the stash to the outpost. */
    fun applyMoves(s: UserState, plan: PlanResult): UserState {
        val inv = s.inventory.toMutableMap()
        val out = s.stored.toMutableMap()
        for (f in plan.furniture) for ((i, q) in f.items) {
            inv.addQty(i, -q)
            out.addQty(i, q)
        }
        return s.copy(inventory = inv, stored = out)
    }

    fun sold(s: UserState, id: String, qty: Int): UserState = addQty(s, id, -qty)

    fun recycled(s: UserState, item: Item, qty: Int): UserState {
        val inv = s.inventory.toMutableMap()
        inv.addQty(item.id, -qty)
        for ((i, n) in item.recyclesInto) inv.addQty(i, n * qty)
        return s.copy(inventory = inv)
    }

    /** "Always keep": keep at least what you have now. */
    fun keepAll(s: UserState, id: String): UserState = setKeep(s, id, s.inventory[id] ?: 0)

    fun never(s: UserState, id: String, on: Boolean): UserState =
        s.copy(never = if (on) s.never + id else s.never - id)

    /** "Back to stash" for something stored in the outpost. */
    fun unstore(s: UserState, id: String): UserState {
        val q = s.stored[id] ?: return s
        return s.copy(
            inventory = s.inventory.toMutableMap().apply { addQty(id, q) },
            stored = s.stored - id,
        )
    }

    fun tickGoal(s: UserState, goalId: String, on: Boolean): UserState =
        s.copy(goals = if (on) s.goals + goalId else s.goals - goalId)

    /** "Done": the goal stays listed but its materials stop being kept. */
    fun markDone(s: UserState, goalId: String, done: Boolean): UserState =
        s.copy(doneGoals = if (done) s.doneGoals + goalId else s.doneGoals - goalId)

    /** Remembers which item a stash entry means, chosen by hand. */
    fun rememberMatch(s: UserState, foreignKey: String, itemId: String): UserState =
        s.copy(idOverrides = s.idOverrides + (foreignKey to itemId))

    /** Replace or add a reviewed list (from a paste or ARC Tracker's stash). */
    fun load(s: UserState, rows: Map<String, Int>, replace: Boolean): UserState {
        if (replace) return s.copy(inventory = rows.filterValues { it > 0 })
        val inv = s.inventory.toMutableMap()
        for ((id, q) in rows) inv.addQty(id, q)
        return s.copy(inventory = inv)
    }
}
