package app.stashopt.core

import kotlin.math.ceil

data class CraftStep(
    val id: String,
    val crafts: Int,
    val makes: Int,
    val uses: Map<String, Int>,
    val valueIn: Long,
    val valueOut: Long,
    val slotsSaved: Int,
    /** What recycling the products gives back, or null if they can't be recycled. */
    val recycleBack: Map<String, Int>?,
) {
    val bigValueDrop get() = valueOut < valueIn * 0.8
}

data class FurnitureFill(val furniture: Furniture, val items: Map<String, Int>, val used: Int)

data class SellStep(
    val id: String,
    val qty: Int,
    val slotsFreed: Int,
    val coins: Long,
    val recycleGets: Map<String, Int>?,
    /** Slots freed by recycling instead (negative means it needs more room). */
    val recycleNet: Int?,
    val neededToFit: Boolean,
)

/** Research items to hand in at the Research Station for Research Points. */
data class HandIn(val id: String, val qty: Int, val points: Int, val slotsFreed: Int)

data class Plan(
    val before: Int,
    val afterCraft: Int,
    val afterMove: Int,
    val capacity: Int,
    val crafts: List<CraftStep>,
    val furniture: List<FurnitureFill>,
    /** Item id to quantity the plan moves into furniture. */
    val moves: Map<String, Int>,
    val furnitureFree: Int,
    val sells: List<SellStep>,
    /** Stash after crafting and moving. */
    val after: Map<String, Int>,
    val reserve: Map<String, Int>,
    val handIn: List<HandIn> = emptyList(),
    /** ARC Tracker's used-slot count minus the app's own (unmatched items, stack size changes). 0 when unknown. */
    val offset: Int = 0,
    /** Stacks in the game's overflow: on top of the stash, so they can put it over its size. */
    val overflow: Int = 0,
) {
    /** Slots needed now: ARC Tracker's count when it is known, else the app's, plus the overflow stacks. */
    val usedNow get() = (before + offset).coerceAtLeast(0) + overflow
    /** Slots in use after crafting and moving, shifted by the same difference. */
    val usedAfter get() = (afterMove + offset).coerceAtLeast(0) + overflow
}

/**
 * Port of plan() from the prototype. Pure, bounded: no loop runs once per unit or per slot
 * beyond the stash capacity or furniture capacity (security review finding 1).
 */
class Optimizer(private val data: GameData) {

    fun stackOf(id: String) = (data.byId[id]?.s ?: 1).coerceAtLeast(1)

    fun slots(id: String, qty: Int): Int = if (qty > 0) ceil(qty.toDouble() / stackOf(id)).toInt() else 0

    fun used(inv: Map<String, Int>): Int = inv.entries.sumOf { slots(it.key, it.value) }

    fun reserve(s: AppState): Map<String, Int> {
        val r = HashMap<String, Int>()
        for ((id, q) in s.keep) if (q > 0) r.merge(id, q, Int::plus)
        for (g in s.goals) {
            if (g in s.done) continue
            val goal = data.goalById[g] ?: continue
            for ((id, q) in goal.req) r.merge(id, q, Int::plus)
        }
        for ((id, n) in s.itemWishes) for ((i, q) in Wishlist.itemReq(data, id, n)) r.merge(i, q, Int::plus)
        return r.mapValues { it.value.coerceAtMost(Limits.MAX_QTY * 10) }
    }

    private fun benchOk(it: GameItem, s: AppState): Boolean {
        if (it.b.isEmpty()) return true
        return it.b.any { b -> val l = s.bench[b]; l == null || l >= it.bl }
    }

    fun plan(s: AppState): Plan {
        val res = reserve(s)
        val inv = HashMap(s.inv.filterValues { it > 0 })
        val before = used(inv)
        val crafts = LinkedHashMap<String, Int>()
        val cands = data.items.filter {
            it.rc != null && it.rc.isNotEmpty() && it.id !in s.never &&
                (it.t in Types.CRAFTABLE || (s.gear && Types.kind(it) == Kind.GEAR)) && benchOk(it, s)
        }

        // 1. Crafting, greedy: at most 120 rounds, k at most 200.
        for (round in 0 until 120) {
            var best: Triple<GameItem, Int, Int>? = null // item, k, saved
            for (p in cands) {
                val ins = p.rc!!.entries
                var maxK = 200
                for ((i, q) in ins) {
                    if (q <= 0) { maxK = 0; break }
                    val avail = (inv[i] ?: 0) - (res[i] ?: 0)
                    maxK = minOf(maxK, Math.floorDiv(avail, q))
                    if (maxK < 1) break
                }
                if (maxK < 1) continue
                val base = ins.sumOf { slots(it.key, inv[it.key] ?: 0) } + slots(p.id, inv[p.id] ?: 0)
                for (k in 1..maxK) {
                    val after = ins.sumOf { (i, q) -> slots(i, (inv[i] ?: 0) - k * q) } +
                        slots(p.id, safeAdd(inv[p.id] ?: 0, k * p.q))
                    val sv = base - after
                    val b = best
                    if (sv > 0 && (b == null || sv > b.third || (sv == b.third && k < b.second && p.id == b.first.id))) {
                        best = Triple(p, k, sv)
                    }
                }
            }
            val b = best ?: break
            val (p, k) = b
            for ((i, q) in p.rc!!) {
                val left = (inv[i] ?: 0) - k * q
                if (left <= 0) inv.remove(i) else inv[i] = left
            }
            inv[p.id] = safeAdd(inv[p.id] ?: 0, k * p.q)
            crafts.merge(p.id, k, Int::plus)
        }
        val afterCraft = used(inv)
        val craftSteps = crafts.map { (id, k) ->
            val p = data.byId.getValue(id)
            val use = p.rc!!.mapValues { it.value * k }
            val vin = use.entries.sumOf { (i, q) -> q.toLong() * (data.byId[i]?.v ?: 0) }
            val vout = k.toLong() * p.q * p.v
            val s0 = use.keys.sumOf { slots(it, s.inv[it] ?: 0) } + slots(id, s.inv[id] ?: 0)
            val s1 = use.entries.sumOf { (i, q) -> slots(i, (s.inv[i] ?: 0) - q) } + slots(id, safeAdd(s.inv[id] ?: 0, k * p.q))
            CraftStep(id, k, k * p.q, use, vin, vout, s0 - s1, p.ry?.takeIf { it.isNotEmpty() }?.mapValues { it.value * k * p.q })
        }.sortedByDescending { it.slotsSaved }

        // 2. Outpost furniture.
        class Cap(val f: Furniture) { var left = f.slots; val items = LinkedHashMap<String, Int>() }
        val caps = s.furn.map { Cap(it) }
        fun place(id: String): Cap? {
            val it = data.byId[id]
            val fit = caps.filter { c -> c.left > 0 && Types.accepts(c.f, it) }.minByOrNull { c -> c.f.accepts.size } ?: return null
            fit.left--
            return fit
        }
        for ((id, q) in s.out) {
            var n = slots(id, q)
            while (n > 0) { if (place(id) == null) break; n-- }
        }
        val furnLeft = caps.sumOf { it.left }
        data class Chunk(val id: String, val n: Int, val kinds: Int, val v: Long)
        val chunks = ArrayList<Chunk>()
        if (furnLeft > 0) for ((id, q) in inv) {
            val it = data.byId[id] ?: continue
            val kinds = s.furn.count { f -> Types.accepts(f, it) }
            if (kinds == 0) continue
            val movable = minOf(slots(id, q) - slots(id, res[id] ?: 0), furnLeft)
            for (n in 1..movable) chunks.add(Chunk(id, n, kinds, it.v))
        }
        chunks.sortWith(compareBy<Chunk> { it.kinds }.thenBy { it.n }.thenByDescending { it.v })
        val moved = HashMap<String, Pair<Int, Int>>() // id -> (stacks, qty)
        for (c in chunks) {
            if (c.n > (moved[c.id]?.first ?: 0) + 1) continue
            val cap = place(c.id) ?: continue
            val q = inv.getValue(c.id)
            val tot = slots(c.id, q)
            val qty = maxOf(0, q - (tot - c.n) * stackOf(c.id))
            val prev = moved[c.id]?.second ?: 0
            moved[c.id] = c.n to qty
            cap.items.merge(c.id, qty - prev, Int::plus)
        }
        val inv2 = HashMap(inv)
        for ((id, m) in moved) {
            val left = (inv2[id] ?: 0) - m.second
            if (left <= 0) inv2.remove(id) else inv2[id] = left
        }
        val afterMove = used(inv2)

        // 3. Sell or recycle: trinkets and recyclables above reserve, cheapest per freed slot first.
        val usedNow = used(inv2)
        data class Raw(val id: String, val m: Int, val fs: Int, val coins: Long, val per: Double, val gets: Map<String, Int>?, val net: Int?)
        val raws = ArrayList<Raw>()
        for ((id, q) in inv2) {
            val it = data.byId[id] ?: continue
            if (it.t != "Trinket" && it.t != "Recyclable") continue
            if (id in s.never) continue
            val r = res[id] ?: 0
            val m = q - r
            if (m <= 0) continue
            val fs = slots(id, q) - slots(id, r)
            if (fs <= 0) continue
            var gets: Map<String, Int>? = null
            var net: Int? = null
            val ry = it.ry
            if (!ry.isNullOrEmpty()) {
                gets = ry.mapValues { e -> safeMul(e.value, m) }
                val after = HashMap(inv2); after[id] = r
                for ((i, qq) in gets) after[i] = safeAdd(after[i] ?: 0, qq)
                net = usedNow - used(after)
            }
            raws.add(Raw(id, m, fs, m.toLong() * it.v, (m.toDouble() * it.v) / fs, gets, net))
        }
        raws.sortBy { it.per }
        val offset = StashSize.offset(s, before)
        val overflow = Overflow.stacks(s, this)
        var need = afterMove + offset + overflow - s.slots
        val sells = raws.map { r ->
            val mark = need > 0
            need -= r.fs
            SellStep(r.id, r.m, r.fs, r.coins, r.gets, r.net, mark)
        }
        // 4. Research items above what goals need: hand them in for Research Points,
        // unless the Research Station is marked as not built.
        val handIn = if (s.bench["research_station"] == 0) emptyList() else inv2.mapNotNull { (id, q) ->
            val it = data.byId[id] ?: return@mapNotNull null
            if (it.rp <= 0 || id in s.never) return@mapNotNull null
            val m = q - (res[id] ?: 0)
            if (m <= 0) null else HandIn(id, m, safeMul(m, it.rp), slots(id, q) - slots(id, res[id] ?: 0))
        }.sortedByDescending { it.points }
        return Plan(
            handIn = handIn,
            before = before, afterCraft = afterCraft, afterMove = afterMove, capacity = s.slots,
            crafts = craftSteps,
            furniture = caps.filter { it.items.isNotEmpty() }.map { FurnitureFill(it.f, it.items, it.f.slots - it.left) },
            moves = moved.mapValues { it.value.second }.filterValues { it > 0 },
            furnitureFree = caps.sumOf { it.left },
            sells = sells, after = inv2, reserve = res, offset = offset, overflow = overflow,
        )
    }

    /**
     * Cells for the stash grid, at most capacity + 200 (never one per unit).
     * Each cell is a kind, with flags for slots the plan adds or frees.
     */
    data class Cell(val kind: Kind?, val isNew: Boolean = false, val freed: Boolean = false, val over: Boolean = false)

    fun grid(s: AppState, p: Plan): List<Cell> {
        val cap = s.slots
        val limit = cap + 200
        val order = Kind.entries
        val ids = (s.inv.keys + p.after.keys).toSortedSet(compareBy<String>({ order.indexOf(Types.kind(data.byId[it])) }, { data.byId[it]?.n ?: it }, { it }))
        val cells = ArrayList<Cell>()
        var freed = 0
        for (id in ids) {
            val b = slots(id, s.inv[id] ?: 0)
            val a = slots(id, p.after[id] ?: 0)
            val k = Types.kind(data.byId[id])
            repeat(minOf(minOf(a, b), limit - cells.size).coerceAtLeast(0)) { cells.add(Cell(k)) }
            repeat(minOf(a - b, limit - cells.size).coerceAtLeast(0)) { cells.add(Cell(k, isNew = true)) }
            if (b > a) freed += b - a
            if (cells.size >= limit) break
        }
        repeat(minOf(freed, limit - cells.size).coerceAtLeast(0)) { cells.add(Cell(null, freed = true)) }
        val n = minOf(maxOf(cap, cells.size), limit)
        return List(n) { i ->
            val c = cells.getOrNull(i) ?: Cell(null)
            if (i >= cap) c.copy(over = true) else c
        }
    }

    /**
     * The stash map: slots grouped by kind, for now or for after the plan. Every slot names the
     * item in it, so a tap can say what it is. At most capacity + 200 slots (never one per unit).
     */
    fun map(s: AppState, p: Plan, after: Boolean): StashMap {
        val cap = s.slots
        val limit = cap + 200
        val byKind = LinkedHashMap<StashCategory?, MutableList<MapSlot>>()
        for (k in StashCategory.entries) byKind[k] = ArrayList()
        val ids = (s.inv.keys + p.after.keys).sortedWith(compareBy<String>({ StashCategory.tier(data.byId[it]) }, { StashView.rarityRank(data.byId[it]) }, { data.byId[it]?.n ?: it }, { it }))
        var n = 0
        var freed = 0
        var moved = 0
        var made = 0
        for (id in ids) {
            val b = slots(id, s.inv[id] ?: 0)
            val a = slots(id, p.after[id] ?: 0)
            val list = byKind.getValue(StashCategory.of(data.byId[id]))
            fun add(c: Int, mark: SlotMark) { val m = minOf(c, limit - n).coerceAtLeast(0); repeat(m) { list.add(MapSlot(id, mark)) }; n += m }
            if (after) {
                add(minOf(a, b), SlotMark.NONE)
                add(a - b, SlotMark.NEW)
                made += (a - b).coerceAtLeast(0)
            } else {
                add(minOf(a, b), SlotMark.NONE)
                val gone = (b - a).coerceAtLeast(0)
                val mv = minOf(gone, slots(id, p.moves[id] ?: 0))
                add(gone - mv, SlotMark.FREED)
                add(mv, SlotMark.MOVED)
                freed += gone - mv; moved += mv
            }
        }
        if (p.offset > 0) {
            val m = minOf(p.offset, limit - n).coerceAtLeast(0)
            byKind[null] = MutableList(m) { MapSlot(null, SlotMark.NONE) }
            n += m
        }
        // Mark the slots past the limit, counting through the groups in order.
        var i = 0
        val groups = byKind.mapNotNull { (k, list) ->
            if (list.isEmpty()) null else MapGroup(k, list.map { c -> (if (i++ >= cap) c.copy(over = true) else c) })
        }
        val used = if (after) p.usedAfter else p.usedNow
        return StashMap(cap, used, groups, freed = freed, moved = moved, made = made, overflow = p.overflow)
    }

    companion object {
        fun safeAdd(a: Int, b: Int): Int = (a.toLong() + b).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        fun safeMul(a: Int, b: Int): Int = (a.toLong() * b).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
    }
}

enum class SlotMark { NONE, NEW, FREED, MOVED }

/** One stash slot on the map. [id] is null for slots ARC Tracker counts that the app couldn't match. */
data class MapSlot(val id: String?, val mark: SlotMark, val over: Boolean = false)

/** A run of slots of one stash category. [category] null is "Not matched". */
data class MapGroup(val category: StashCategory?, val slots: List<MapSlot>) {
    val label get() = category?.label ?: "Not matched by the app"
}

data class StashMap(val capacity: Int, val used: Int, val groups: List<MapGroup>, val freed: Int = 0, val moved: Int = 0, val made: Int = 0, val overflow: Int = 0) {
    val over get() = (used - capacity).coerceAtLeast(0)
    val free get() = (capacity - used).coerceAtLeast(0)
}
