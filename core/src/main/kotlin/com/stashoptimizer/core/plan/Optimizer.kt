package com.stashoptimizer.core.plan

import com.stashoptimizer.core.model.FurnitureType
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.core.model.ItemTypes
import com.stashoptimizer.core.model.OwnedFurniture
import com.stashoptimizer.core.model.Category
import com.stashoptimizer.core.model.Slots
import kotlin.math.max
import kotlin.math.min

data class PlanInput(
    /** All known items, in a stable order (by id). Craft candidates are tried in this order. */
    val items: List<Item>,
    val inventory: Map<String, Int>,
    val reserve: Map<String, Int> = emptyMap(),
    val never: Set<String> = emptySet(),
    val includeGear: Boolean = false,
    /** Bench id to level. A bench missing from the map is "don't know", which allows everything. */
    val benchLevels: Map<String, Int> = emptyMap(),
    /** The furniture catalogue. Used to count how many furniture kinds take an item. */
    val furnitureTypes: List<FurnitureType> = FurnitureType.DEFAULTS,
    val ownedFurniture: List<OwnedFurniture> = emptyList(),
    /** Items already stored in outpost furniture. */
    val stored: Map<String, Int> = emptyMap(),
    val capacity: Int,
)

data class CraftStep(
    val itemId: String,
    /** How many times to craft. */
    val crafts: Int,
    /** How many items that makes. */
    val makes: Int,
    val uses: Map<String, Int>,
    val valueBefore: Int,
    val valueAfter: Int,
    val slotsSaved: Int,
    /** What recycling the products gives back; null when it can't be broken back down. */
    val recycleBack: Map<String, Int>?,
) {
    /** Coin value drops by more than 20%. */
    val bigValueDrop: Boolean get() = valueAfter < valueBefore * 0.8
}

data class FurnitureLoad(
    val furniture: OwnedFurniture,
    val type: FurnitureType,
    /** Slots in use after the plan, counting what was already stored there. */
    val slotsFilled: Int,
    /** What the plan moves into it. */
    val items: Map<String, Int>,
)

data class SellStep(
    val itemId: String,
    val qty: Int,
    val slotsFreed: Int,
    val coins: Int,
    val coinsPerSlot: Double,
    val recycleGets: Map<String, Int>?,
    /** Slots recycling frees (negative: needs more room). Null when it can't be recycled. */
    val recycleNet: Int?,
    /** Selling this is part of getting back under capacity. */
    val neededToFit: Boolean,
)

data class PlanResult(
    val before: Int,
    val afterCraft: Int,
    val afterMove: Int,
    val capacity: Int,
    val crafts: List<CraftStep>,
    /** Every owned piece of furniture, with what the plan moves into it. */
    val furniture: List<FurnitureLoad>,
    val furnitureFree: Int,
    val sells: List<SellStep>,
    /** The stash after crafting and moving. */
    val inventoryAfter: Map<String, Int>,
    val reserve: Map<String, Int>,
) {
    val over: Int get() = afterMove - capacity
    val freed: Int get() = before - afterMove
    val savedByCrafting: Int get() = before - afterCraft
    val savedByMoving: Int get() = afterCraft - afterMove
    val moves: List<FurnitureLoad> get() = furniture.filter { it.items.isNotEmpty() }
}

/**
 * The stash optimizer, ported from plan() in the prototype. Pure and deterministic: run it off the main thread.
 */
object Optimizer {
    const val MAX_ROUNDS = 120
    const val MAX_CRAFTS_PER_ROUND = 200

    fun benchOk(item: Item, benchLevels: Map<String, Int>): Boolean {
        if (item.benches.isEmpty()) return true
        return item.benches.any { b -> val l = benchLevels[b]; l == null || l >= item.benchLevel }
    }

    fun isCandidate(item: Item, input: PlanInput): Boolean =
        item.hasRecipe && item.id !in input.never &&
            (item.type in ItemTypes.CRAFTABLE || (input.includeGear && item.category == Category.GEAR)) &&
            benchOk(item, input.benchLevels)

    fun plan(input: PlanInput): PlanResult {
        val items = input.items.associateBy { it.id }
        fun slots(id: String, q: Int) = Slots.of(items[id], q)
        fun used(inv: Map<String, Int>) = inv.entries.sumOf { (id, q) -> slots(id, q) }
        val res = input.reserve
        val original = input.inventory.filterValues { it > 0 }

        // 1. Crafting, greedy.
        val inv = LinkedHashMap(original)
        val before = used(inv)
        val crafts = LinkedHashMap<String, Int>()
        val cands = input.items.filter { isCandidate(it, input) }
        for (round in 0 until MAX_ROUNDS) {
            var best: Triple<Item, Int, Int>? = null // product, k, saving
            for (p in cands) {
                var maxK = MAX_CRAFTS_PER_ROUND
                for ((i, q) in p.recipe) {
                    if (q <= 0) continue
                    val spare = (inv[i] ?: 0) - (res[i] ?: 0)
                    maxK = min(maxK, Math.floorDiv(spare, q))
                    if (maxK < 1) break
                }
                if (maxK < 1) continue
                val base = p.recipe.keys.sumOf { slots(it, inv[it] ?: 0) } + slots(p.id, inv[p.id] ?: 0)
                for (k in 1..maxK) {
                    val after = p.recipe.entries.sumOf { (i, q) -> slots(i, (inv[i] ?: 0) - k * q) } +
                        slots(p.id, (inv[p.id] ?: 0) + k * p.craftQuantity)
                    val sv = base - after
                    val b = best
                    if (sv > 0 && (b == null || sv > b.third || (sv == b.third && k < b.second && p.id == b.first.id))) {
                        best = Triple(p, k, sv)
                    }
                }
            }
            val (p, k) = best ?: break
            for ((i, q) in p.recipe) {
                val left = (inv[i] ?: 0) - k * q
                if (left <= 0) inv.remove(i) else inv[i] = left
            }
            inv[p.id] = (inv[p.id] ?: 0) + k * p.craftQuantity
            crafts[p.id] = (crafts[p.id] ?: 0) + k
        }
        val afterCraft = used(inv)

        val craftList = crafts.map { (id, k) ->
            val p = items.getValue(id)
            val makes = k * p.craftQuantity
            val use = p.recipe.mapValues { (_, q) -> q * k }
            val vin = use.entries.sumOf { (i, q) -> q * (items[i]?.value ?: 0) }
            val vout = makes * p.value
            val s0 = use.keys.sumOf { slots(it, original[it] ?: 0) } + slots(id, original[id] ?: 0)
            val s1 = use.entries.sumOf { (i, q) -> slots(i, (original[i] ?: 0) - q) } + slots(id, (original[id] ?: 0) + makes)
            val back = p.recyclesInto.takeIf { it.isNotEmpty() }?.mapValues { (_, q) -> q * makes }
            CraftStep(id, k, makes, use, vin, vout, s0 - s1, back)
        }.sortedByDescending { it.slotsSaved }

        // 2. Outpost furniture. Each furniture slot holds one stack.
        val typesByKey = input.furnitureTypes.associateBy { it.key }
        class Cap(val owned: OwnedFurniture, val type: FurnitureType) {
            var left = type.slots
            val items = LinkedHashMap<String, Int>()
        }
        val caps = input.ownedFurniture.mapNotNull { o -> typesByKey[o.typeKey]?.let { Cap(o, it) } }
        fun place(id: String): Cap? {
            val item = items[id]
            val fit = caps.filter { it.left > 0 && it.type.accepts(item) }.minByOrNull { it.type.accepts.size } ?: return null
            fit.left--
            return fit
        }
        // Count what is already stored first.
        for ((id, q) in input.stored) repeat(slots(id, q)) { place(id) }

        data class Chunk(val id: String, val n: Int, val kinds: Int, val value: Int)
        val chunks = ArrayList<Chunk>()
        for ((id, q) in inv) {
            val item = items[id] ?: continue
            val kinds = input.furnitureTypes.count { it.accepts(item) }
            if (kinds == 0) continue
            val tot = slots(id, q)
            val minKeep = slots(id, res[id] ?: 0)
            for (n in 1..(tot - minKeep)) chunks += Chunk(id, n, kinds, item.value)
        }
        chunks.sortWith(compareBy<Chunk> { it.kinds }.thenBy { it.n }.thenByDescending { it.value })
        val moved = LinkedHashMap<String, Pair<Int, Int>>() // id -> (stacks moved, qty moved)
        for (c in chunks) {
            if (c.n > (moved[c.id]?.first ?: 0) + 1) continue
            val cap = place(c.id) ?: continue
            val q = inv.getValue(c.id)
            val s = max(1, items.getValue(c.id).stackSize)
            val tot = slots(c.id, q)
            val qty = max(0, q - (tot - c.n) * s)
            val prevQ = moved[c.id]?.second ?: 0
            moved[c.id] = c.n to qty
            cap.items[c.id] = (cap.items[c.id] ?: 0) + (qty - prevQ)
        }
        val inv2 = LinkedHashMap(inv)
        for ((id, m) in moved) {
            val left = (inv2[id] ?: 0) - m.second
            if (left <= 0) inv2.remove(id) else inv2[id] = left
        }
        val afterMove = used(inv2)
        val furnitureFree = caps.sumOf { it.left }

        // 3. Sell or recycle: trinkets and recyclables above reserve, cheapest per freed slot first.
        val usedInv2 = used(inv2)
        val sells = ArrayList<SellStep>()
        for ((id, q) in inv2) {
            val item = items[id] ?: continue
            if (item.type != ItemTypes.TRINKET && item.type != ItemTypes.RECYCLABLE) continue
            val r = res[id] ?: 0
            val m = q - r
            if (m <= 0) continue
            val fs = slots(id, q) - slots(id, r)
            if (fs <= 0) continue
            var gets: Map<String, Int>? = null
            var net: Int? = null
            if (item.recyclesInto.isNotEmpty()) {
                val after = LinkedHashMap(inv2)
                after[id] = r
                for ((i, qq) in item.recyclesInto) after[i] = (after[i] ?: 0) + qq * m
                gets = item.recyclesInto.mapValues { (_, qq) -> qq * m }
                net = usedInv2 - used(after)
            }
            val coins = m * item.value
            sells += SellStep(id, m, fs, coins, coins.toDouble() / fs, gets, net, neededToFit = false)
        }
        sells.sortBy { it.coinsPerSlot }
        var need = afterMove - input.capacity
        val marked = sells.map { s -> val mark = need > 0; need -= s.slotsFreed; s.copy(neededToFit = mark) }

        return PlanResult(
            before = before,
            afterCraft = afterCraft,
            afterMove = afterMove,
            capacity = input.capacity,
            crafts = craftList,
            furniture = caps.map { FurnitureLoad(it.owned, it.type, it.type.slots - it.left, it.items.toMap()) },
            furnitureFree = furnitureFree,
            sells = marked,
            inventoryAfter = inv2,
            reserve = res,
        )
    }
}
