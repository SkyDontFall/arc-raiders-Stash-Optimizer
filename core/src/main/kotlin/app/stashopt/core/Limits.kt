package app.stashopt.core

/**
 * Hard limits for every value that comes from outside the app (MetaForge, ARC Tracker,
 * the community data, pasted lists, backup files, number fields). See security review
 * findings 1, 4 and 5.
 */
object Limits {
    const val MAX_QTY = 99_999
    const val MAX_SLOTS = 999
    const val MIN_SLOTS = 1
    const val DEFAULT_SLOTS = 160
    const val MAX_STACK = 10_000
    const val MAX_VALUE = 10_000_000L
    const val MAX_NAME = 120
    const val MAX_BENCH_LEVEL = 9
    const val MAX_RESPONSE_BYTES = 20L * 1024 * 1024
    const val MAX_BACKUP_BYTES = 5L * 1024 * 1024
    const val MAX_FURNITURE = 200
    const val MAX_FURNITURE_SLOTS = 999
    private val ID = Regex("^[a-z0-9_-]{1,80}$")

    fun qty(n: Number?): Int = clampLong(n?.toDouble(), 0, MAX_QTY.toLong()).toInt()
    fun qty(s: String?): Int = qty(s?.trim()?.toDoubleOrNull())
    fun slots(n: Number?): Int {
        val d = n?.toDouble()
        if (d == null || !d.isFinite()) return DEFAULT_SLOTS
        return clampLong(d, MIN_SLOTS.toLong(), MAX_SLOTS.toLong()).toInt()
    }
    fun stack(n: Number?): Int = clampLong(n?.toDouble(), 1, MAX_STACK.toLong()).toInt().coerceAtLeast(1)
    fun value(n: Number?): Long = clampLong(n?.toDouble(), 0, MAX_VALUE)
    fun validId(id: String?): Boolean = id != null && ID.matches(id)
    fun name(s: String?): String = (s ?: "").replace(Regex("[\\p{Cc}\\p{Cf}]"), " ").trim().take(MAX_NAME)

    /** Whole number in [lo, hi]; NaN, infinity and null become lo. Fractions round down. */
    private fun clampLong(d: Double?, lo: Long, hi: Long): Long {
        if (d == null || !d.isFinite()) return lo
        val f = kotlin.math.floor(d)
        return when {
            f < lo -> lo
            f > hi -> hi
            else -> f.toLong()
        }
    }
}

/** Cleans a whole AppState: used after restore, after load, and before every save. */
object StateSanitizer {
    fun clean(s: AppState, data: GameData?): AppState {
        fun known(id: String) = Limits.validId(id) && (data == null || data.byId.containsKey(id))
        fun qmap(m: Map<String, Int>) = m.entries.asSequence()
            .filter { known(it.key) }
            .mapNotNull { (k, v) -> Limits.qty(v).takeIf { it > 0 }?.let { k to it } }
            .take(5000).toMap()
        return s.copy(
            inv = qmap(s.inv),
            out = qmap(s.out),
            keep = qmap(s.keep),
            never = s.never.filter { known(it) }.take(5000).toSet(),
            goals = s.goals.filter { Limits.validId(it) }.take(5000).toSet(),
            done = s.done.filter { Limits.validId(it) }.take(5000).toSet(),
            slots = Limits.slots(s.slots),
            furn = s.furn.take(Limits.MAX_FURNITURE).map {
                it.copy(
                    uid = Limits.name(it.uid).ifEmpty { "f" }.take(40),
                    name = Limits.name(it.name).ifEmpty { "Furniture" },
                    slots = it.slots.coerceIn(1, Limits.MAX_FURNITURE_SLOTS),
                )
            },
            bench = s.bench.filter { Limits.validId(it.key) && it.value in 0..Limits.MAX_BENCH_LEVEL },
            manualMatches = s.manualMatches.entries.filter { Limits.validId(it.value) && it.key.length <= 200 }
                .take(2000).associate { it.key to it.value },
            lastSync = s.lastSync.coerceAtLeast(0),
            slotsFrom = s.slotsFrom.takeIf { it == StashSize.FROM_ARC || it == StashSize.FROM_YOU } ?: "",
            slotsAt = s.slotsAt.coerceAtLeast(0),
            stashLevel = s.stashLevel.coerceIn(0, StashSize.MAX_LEVEL),
            expeditions = s.expeditions.coerceIn(0, StashSize.MAX_EXPEDITIONS),
            arcUsed = s.arcUsed.coerceIn(0, Limits.MAX_SLOTS * 3),
            ermal = s.ermal.coerceIn(0, StashSize.MAX_ERMAL),
            syncedDone = s.syncedDone.filter { Limits.validId(it) && it in s.done }.take(5000).toSet(),
            owned = s.owned.filter { Limits.validId(it) }.take(500).toSet(),
            ownedQty = s.ownedQty.filter { (k, v) -> Limits.validId(k) && k in s.owned && v in 2..50 }.entries.take(500).associate { it.key to it.value },
            loadout = s.loadout.entries.take(12).associate { (k, v) -> k.take(40) to v.filter { (id, q) -> Limits.validId(id) && q > 0 }.entries.take(60).associate { it.key to it.value.coerceAtMost(Limits.MAX_QTY) } },
            arcOverflow = s.arcOverflow.coerceIn(0, Limits.MAX_SLOTS),
            overflowUnmatched = s.overflowUnmatched.coerceIn(0, Limits.MAX_SLOTS),
            overflow = qmap(s.overflow),
            loadoutMods = s.loadoutMods.entries.filter { Limits.validId(it.key) }.take(12).associate { (k, v) -> k to v.filter { (id, q) -> Limits.validId(id) && q > 0 }.entries.take(12).associate { it.key to it.value.coerceAtMost(Limits.MAX_QTY) } },
            furnSynced = s.furnSynced.filter { (k, v) -> Limits.validId(k) && v in 0..50 }.entries.take(500).associate { it.key to it.value },
            outpostCode = OutpostSync.code(s.outpostCode) ?: "",
            benchSynced = s.benchSynced.filter { (k, v) -> Limits.validId(k) && v in 0..Limits.MAX_BENCH_LEVEL },
            arcStashLevel = s.arcStashLevel.coerceIn(0, StashSize.MAX_LEVEL),
            wishOrder = s.wishOrder.filter { Wishlist.validKey(it) }.distinct().take(500),
            itemWishes = s.itemWishes.filter { (k, v) -> Limits.validId(k) && v in 1..Limits.MAX_QTY }.entries.take(500).associate { it.key to it.value },
            wishDone = s.wishDone.filter { (k, v) -> Wishlist.validKey(k) && v > 0 }.entries.take(500).associate { it.key to it.value },
            questProgress = s.questProgress.filter { (k, v) -> Limits.validId(k) && v.size == 2 && v[1] in 1..50 && v[0] in 0..v[1] }.entries.take(500).associate { it.key to it.value },
            outpostFrom = s.outpostFrom.takeIf { it == "me" || it == "code" } ?: "",
            outpostStats = s.outpostStats?.let { o -> o.copy(rooms = o.rooms.coerceIn(0, 10), furniture = o.furniture.coerceIn(0, 5000), stations = o.stations.coerceIn(0, 20), worth = o.worth.coerceIn(0, 10_000_000_000), tier = o.tier.take(30)) },
            player = Limits.name(s.player).take(40),
            playerLevel = s.playerLevel.coerceIn(0, 999),
            levelByHand = s.levelByHand.coerceIn(0, PlayerLevel.MAX),
            learned = s.learned.filter { Limits.validId(it) }.take(2000).toSet(),
            learnedByHand = s.learnedByHand.filter { Limits.validId(it) }.take(2000).toSet(),
        )
    }
}
