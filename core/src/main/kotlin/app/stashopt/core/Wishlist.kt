package app.stashopt.core

import kotlin.math.ceil

/**
 * The Wishlist (2.2): everything the user stars, in the order they want it. A wish is a goal
 * (quest, project, workshop level, research, furniture) or an item to craft or collect, with a
 * count. The stash is handed out to wishes from the top down, so the first wish is served first;
 * what is left short becomes the shopping list. Keep amounts are set aside before any wish.
 */
object Wishlist {
    const val ITEM = "i:"
    /** How long a done wish stays in the Done group. */
    const val DONE_DAYS = 7L
    private const val DAY_MS = 86_400_000L

    data class Wish(
        val key: String,
        val name: String,
        /** Item id to how many the wish needs. */
        val req: Map<String, Int>,
        val goal: Goal? = null,
        val item: GameItem? = null,
        /** Item wishes: how many the user wants. */
        val count: Int = 0,
    )

    data class Progress(
        val wish: Wish,
        /** Item id to how many of the stash this wish gets. */
        val got: Map<String, Int>,
        /** Item id to how many are still short. */
        val missing: Map<String, Int>,
        /** Item id to the wishes above this one that take some of the same item. */
        val sharedWith: Map<String, List<String>>,
        /** Item id to how many the stash overflow would cover (2.4): not usable yet, so never counts as ready. */
        val waiting: Map<String, Int> = emptyMap(),
    ) {
        val need get() = wish.req.values.sum()
        val have get() = got.values.sum()
        val fraction: Float get() = if (need <= 0) 1f else (have.toFloat() / need).coerceIn(0f, 1f)
        /** [fraction] plus what overflow would add, for the lighter part of the ring. */
        val withWaiting: Float get() = if (need <= 0) 1f else ((have + waiting.values.sum()).toFloat() / need).coerceIn(0f, 1f)
        val ready get() = missing.isEmpty() && waiting.isEmpty()
        /** Nothing left to find, but some of it is still in overflow. */
        val waitingOnly get() = missing.isEmpty() && waiting.isNotEmpty()
        val short get() = missing.values.sum()
    }

    /** [missing] is what is still to find after the stash and overflow; [waiting] is what overflow covers. */
    data class ShopLine(val itemId: String, val missing: Int, val forWishes: List<String>, val waiting: Int = 0)

    fun key(itemId: String) = ITEM + itemId
    fun isItem(key: String) = key.startsWith(ITEM)
    fun validKey(k: String) = Limits.validId(if (isItem(k)) k.removePrefix(ITEM) else k)

    /** What [n] of an item takes: its recipe times the crafts needed, or the item itself when it can't be crafted. */
    fun itemReq(d: GameData, id: String, n: Int): Map<String, Int> {
        if (n <= 0) return emptyMap()
        val it = d.byId[id] ?: return emptyMap()
        val rc = it.rc
        if (rc.isNullOrEmpty()) return mapOf(id to n)
        val crafts = ceil(n.toDouble() / it.q.coerceAtLeast(1)).toInt()
        return rc.mapValues { (_, q) -> (q.toLong() * crafts).coerceAtMost(Limits.MAX_QTY.toLong()).toInt() }
    }

    /** Wish keys in order: the saved order first, then starred goals and item wishes not in it yet. */
    fun order(s: AppState): List<String> {
        val live = s.goals.filter { it !in s.done }.toSet() + s.itemWishes.keys.map { key(it) }
        val out = s.wishOrder.filter { it in live }.toMutableList()
        val seen = out.toHashSet()
        for (g in s.goals.sorted()) if (g in live && seen.add(g)) out += g
        for (i in s.itemWishes.keys.sorted()) if (seen.add(key(i))) out += key(i)
        return out
    }

    fun wishes(s: AppState, d: GameData): List<Wish> = order(s).mapNotNull { k ->
        if (isItem(k)) {
            val id = k.removePrefix(ITEM); val it = d.byId[id] ?: return@mapNotNull null
            val n = s.itemWishes[id] ?: 0
            Wish(k, it.n, itemReq(d, id, n), item = it, count = n)
        } else {
            val g = d.goalById[k] ?: return@mapNotNull null
            Wish(k, g.n, g.req, goal = g)
        }
    }

    /**
     * Hands the stash (less keep amounts) to the wishes from the top down, then the overflow the same
     * way for what is still short (waiting, not usable yet: see [Overflow]).
     */
    fun allocate(s: AppState, d: GameData): List<Progress> {
        val avail = HashMap<String, Int>()
        for ((id, q) in s.inv) if (q > 0) avail[id] = (q - (s.keep[id] ?: 0)).coerceAtLeast(0)
        val over = HashMap<String, Int>()
        for ((id, q) in s.overflow) if (q > 0) over[id] = q
        val takers = HashMap<String, MutableList<String>>()
        return wishes(s, d).map { w ->
            val got = LinkedHashMap<String, Int>(); val miss = LinkedHashMap<String, Int>(); val shared = LinkedHashMap<String, List<String>>()
            val wait = LinkedHashMap<String, Int>()
            for ((id, need) in w.req) {
                if (need <= 0) continue
                val a = avail[id] ?: 0
                val take = minOf(a, need)
                if (take > 0) { got[id] = take; avail[id] = a - take }
                val o = over[id] ?: 0
                val pend = minOf(o, need - take)
                if (pend > 0) { wait[id] = pend; over[id] = o - pend }
                if (need > take + pend) miss[id] = need - take - pend
                if (need > take) takers[id]?.let { shared[id] = it.toList() }
                takers.getOrPut(id) { mutableListOf() } += w.name
            }
            Progress(w, got, miss, shared, wait)
        }
    }

    /** Everything still short, merged: wishes higher on the list first, then the bigger gaps. */
    fun shopping(progress: List<Progress>): List<ShopLine> {
        val first = LinkedHashMap<String, Int>(); val total = HashMap<String, Int>(); val who = HashMap<String, MutableList<String>>()
        progress.forEachIndexed { i, p ->
            for ((id, m) in p.missing) {
                first.putIfAbsent(id, i)
                total.merge(id, m, Int::plus)
                who.getOrPut(id) { mutableListOf() } += p.wish.name
            }
        }
        val wait = HashMap<String, Int>()
        for (p in progress) for ((id, w) in p.waiting) if (id in first) wait.merge(id, w, Int::plus)
        return first.keys.sortedWith(compareBy<String>({ first[it] }, { -(total[it] ?: 0) }))
            .map { ShopLine(it, total[it] ?: 0, who[it] ?: emptyList(), wait[it] ?: 0) }
    }

    /** Names of the wishes that need this item, for "Kept for ..." on an item. */
    fun keptFor(s: AppState, d: GameData, itemId: String): List<String> =
        wishes(s, d).filter { (it.req[itemId] ?: 0) > 0 }.map { it.name }

    /** Stars or unstars a goal. A new wish goes to the bottom of the list. */
    fun setGoal(s: AppState, id: String, on: Boolean): AppState =
        GoalStates.set(s, id, if (on) GoalState.SAVING else GoalState.NONE)

    /** Wants [n] of an item (0 removes the wish). */
    fun setItem(s: AppState, id: String, n: Int): AppState {
        val k = key(id)
        return if (n <= 0) s.copy(itemWishes = s.itemWishes - id, wishOrder = s.wishOrder - k)
        else {
            val st = s.copy(itemWishes = s.itemWishes + (id to n.coerceAtMost(Limits.MAX_QTY)))
            st.copy(wishOrder = order(s).let { o -> if (k in o) o else o + k })
        }
    }

    /** Moves a wish to [to] (0 = top). */
    fun move(s: AppState, k: String, to: Int): AppState {
        val o = order(s).toMutableList()
        if (!o.remove(k)) return s
        o.add(to.coerceIn(0, o.size), k)
        return s.copy(wishOrder = o)
    }

    /** Applies a new order to some of the wishes (one section after a drag); the others keep their places. */
    fun reorder(s: AppState, subset: List<String>): AppState {
        val o = order(s); val set = subset.toSet()
        if (!o.containsAll(set)) return s
        val it = subset.iterator()
        return s.copy(wishOrder = o.map { k -> if (k in set) it.next() else k })
    }

    /** Marks a wish done: a goal becomes done, an item wish ends. It shows in Done for [DONE_DAYS]. */
    fun done(s: AppState, k: String, now: Long): AppState {
        val st = if (isItem(k)) s.copy(itemWishes = s.itemWishes - k.removePrefix(ITEM)) else GoalStates.set(s, k, GoalState.DONE)
        return st.copy(wishOrder = st.wishOrder - k, wishDone = recentDone(st, now) + (k to now))
    }

    /** Done wishes from the last [DONE_DAYS] days, newest first; older ones are dropped. */
    fun recentDone(s: AppState, now: Long): Map<String, Long> =
        s.wishDone.filter { now - it.value in 0 until DONE_DAYS * DAY_MS }.entries.sortedByDescending { it.value }.associate { it.key to it.value }

    fun name(d: GameData, k: String): String =
        if (isItem(k)) d.byId[k.removePrefix(ITEM)]?.n ?: k.removePrefix(ITEM) else d.goalById[k]?.n ?: k

    /** "Look in Exodus areas", "Dropped by ARC", or null when the game data doesn't say. */
    fun lootHint(it: GameItem?): String? {
        val areas = it?.la?.split(",")?.map { a -> a.trim() }?.filter { a -> a.isNotEmpty() } ?: return null
        if (areas.isEmpty()) return null
        val arc = areas.any { a -> a.equals("ARC", true) }
        val places = areas.filterNot { a -> a.equals("ARC", true) }
        val p = when (places.size) { 0 -> null; 1 -> places[0]; else -> places.dropLast(1).joinToString(", ") + " or " + places.last() }
        return when {
            p != null && arc -> "Look in $p areas, or loot ARC"
            p != null -> "Look in $p areas"
            else -> "Dropped by ARC machines"
        }
    }
}
