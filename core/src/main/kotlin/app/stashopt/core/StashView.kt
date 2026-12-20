package app.stashopt.core

/** How the Stash list is ordered. Grouped sorts show one section per [StashCategory]. */
enum class StashSort(val label: String, val grouped: Boolean) {
    GAME("Game order", true),
    BIGGEST("Biggest category first", true),
    SLOTS("Most slots", false),
    RARITY("Rarity", false),
    VALUE("Value", false),
    PLAN("Plan first", false),
    NAME("Name A to Z", false),
    QTY("Quantity", false);

    companion object {
        fun parse(s: String?): StashSort = entries.firstOrNull { it.name == s } ?: GAME
    }
}

/** One section of the Stash list. [category] is null for a flat sort's single section. */
data class StashSection(val category: StashCategory?, val ids: List<String>, val slots: Int)

object StashView {
    private val RARITY = listOf("legendary", "epic", "rare", "uncommon", "common")
    fun rarityRank(it: GameItem?): Int = RARITY.indexOf(Rarity.of(it?.r)?.lowercase()).let { r -> if (r < 0) RARITY.size else r }

    /**
     * Arranges the stash for the list: filtered by name and by category ([only] empty = all),
     * then sorted. [planned] holds the items the plan crafts, moves, sells or hands in.
     */
    fun arrange(
        d: GameData, inv: Map<String, Int>, sort: StashSort, slotsOf: (String, Int) -> Int,
        filter: String = "", only: Set<StashCategory> = emptySet(), planned: Set<String> = emptySet(),
    ): List<StashSection> {
        val f = Matcher.norm(filter)
        val ids = inv.keys.filter { id ->
            (f.isEmpty() || Matcher.norm(d.byId[id]?.n ?: id).contains(f)) &&
                (only.isEmpty() || StashCategory.of(d.byId[id]) in only)
        }
        fun name(id: String) = d.byId[id]?.n ?: id
        fun slots(id: String) = slotsOf(id, inv[id] ?: 0)
        fun value(id: String) = (d.byId[id]?.v ?: 0L) * (inv[id] ?: 0)
        if (sort.grouped) {
            val inGroup = compareBy<String>({ StashCategory.tier(d.byId[it]) }, { rarityRank(d.byId[it]) }, { name(it) }, { it })
            val sections = ids.groupBy { StashCategory.of(d.byId[it]) }
                .map { (c, list) -> StashSection(c, list.sortedWith(inGroup), list.sumOf { slots(it) }) }
            return if (sort == StashSort.BIGGEST) sections.sortedWith(compareByDescending<StashSection> { it.slots }.thenBy { it.category!!.ordinal })
            else sections.sortedBy { it.category!!.ordinal }
        }
        val byName = compareBy<String>({ name(it) }, { it })
        val cmp: Comparator<String> = when (sort) {
            StashSort.SLOTS -> compareByDescending<String> { slots(it) }.then(byName)
            StashSort.RARITY -> compareBy<String> { rarityRank(d.byId[it]) }.then(byName)
            StashSort.VALUE -> compareByDescending<String> { value(it) }.then(byName)
            StashSort.PLAN -> compareBy<String> { if (it in planned) 0 else 1 }.thenByDescending { slots(it) }.then(byName)
            StashSort.QTY -> compareByDescending<String> { inv[it] ?: 0 }.then(byName)
            else -> byName
        }
        val sorted = ids.sortedWith(cmp)
        return if (sorted.isEmpty()) emptyList() else listOf(StashSection(null, sorted, sorted.sumOf { slots(it) }))
    }

    /** Slots used per category, biggest first: for the summary bar. */
    fun bySlots(d: GameData, inv: Map<String, Int>, slotsOf: (String, Int) -> Int): List<Pair<StashCategory, Int>> =
        inv.entries.groupBy { StashCategory.of(d.byId[it.key]) }
            .map { (c, es) -> c to es.sumOf { slotsOf(it.key, it.value) } }
            .filter { it.second > 0 }.sortedBy { it.first.ordinal }

    /** Items the plan touches: crafted from or into, moved, sold or handed in. */
    fun planned(p: Plan): Set<String> = buildSet {
        p.crafts.forEach { add(it.id); addAll(it.uses.keys) }
        addAll(p.moves.keys)
        p.sells.forEach { add(it.id) }
        p.handIn.forEach { add(it.id) }
    }
}
