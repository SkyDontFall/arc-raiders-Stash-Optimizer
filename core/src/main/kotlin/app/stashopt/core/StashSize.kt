package app.stashopt.core

/**
 * Stash size rules from the game: 64 slots at expansion level 1, 24 more per level up to level 12
 * (328), and 12 more for each Expedition completed. Also where the size came from, and how the
 * app's own used-slot count lines up with ARC Tracker's.
 */
object StashSize {
    const val BASE = 64
    const val PER_LEVEL = 24
    const val MAX_LEVEL = 12
    const val PER_EXPEDITION = 12
    const val MAX_EXPEDITIONS = 50
    /** Ermal's Stash Expansion: +12 each. No source gives a cap, so the picker allows up to 10. */
    const val PER_ERMAL = 12
    const val MAX_ERMAL = 10
    const val FROM_ARC = "arc"
    const val FROM_YOU = "you"
    /** The Plan screen asks about the size when the stash is more than this much over. */
    const val WRONG_SIZE_RATIO = 1.10
    /** Settings shows both used counts when they differ by more than this. */
    const val COUNT_GAP = 5

    fun levelSlots(level: Int): Int = BASE + PER_LEVEL * (level.coerceIn(1, MAX_LEVEL) - 1)
    fun expeditionSlots(n: Int): Int = PER_EXPEDITION * n.coerceIn(0, MAX_EXPEDITIONS)
    fun ermalSlots(n: Int): Int = PER_ERMAL * n.coerceIn(0, MAX_ERMAL)
    fun total(level: Int, expeditions: Int, ermal: Int = 0): Int = levelSlots(level) + expeditionSlots(expeditions) + ermalSlots(ermal)

    /** "Level 12 (328) + 3 expeditions (36) + 2 from Ermal (24) = 388 slots" */
    fun describe(level: Int, expeditions: Int, ermal: Int = 0): String {
        val ex = expeditions.coerceIn(0, MAX_EXPEDITIONS)
        val er = ermal.coerceIn(0, MAX_ERMAL)
        val exText = if (ex == 0) "no expeditions" else "$ex expedition${if (ex == 1) "" else "s"} (${expeditionSlots(ex)})"
        val erText = if (er == 0) "" else " + $er from Ermal (${ermalSlots(er)})"
        return "Level ${level.coerceIn(1, MAX_LEVEL)} (${levelSlots(level)}) + $exText$erText = ${total(level, ex, er)} slots"
    }

    /**
     * A level and expedition count that add up to [slots], to start the picker from. Several can
     * fit (388 is level 10 + 9 or level 12 + 5); this picks the one with the fewest expeditions.
     * Null when no combination fits.
     */
    fun guess(slots: Int): Pair<Int, Int>? {
        for (level in MAX_LEVEL downTo 1) {
            val rest = slots - levelSlots(level)
            if (rest >= 0 && rest % PER_EXPEDITION == 0 && rest / PER_EXPEDITION <= MAX_EXPEDITIONS) return level to rest / PER_EXPEDITION
        }
        return null
    }

    /** The level and expeditions to show in the picker: what was picked, else a guess, else level 1. */
    fun pickerStart(s: AppState): Pair<Int, Int> =
        if (s.stashLevel in 1..MAX_LEVEL && total(s.stashLevel, s.expeditions, s.ermal) == s.slots) s.stashLevel to s.expeditions
        else guess(s.slots - ermalSlots(s.ermal)) ?: guess(s.slots) ?: (1 to 0)

    /** A size set by hand. It stays until the next sync that reports a size. */
    fun setByHand(s: AppState, slots: Int, level: Int?, expeditions: Int?, now: Long, ermal: Int = 0): AppState = s.copy(
        slots = Limits.slots(slots), slotsFrom = FROM_YOU, slotsAt = now,
        stashLevel = level ?: 0, expeditions = if (level == null) 0 else (expeditions ?: 0),
        ermal = if (level == null) 0 else ermal.coerceIn(0, MAX_ERMAL),
    )

    /** After a sync: a reported size always replaces the old one; no size leaves it alone. */
    fun afterSync(s: AppState, capacity: Int?, used: Int?, now: Long): AppState {
        val sized = if (capacity == null) s else s.copy(slots = Limits.slots(capacity), slotsFrom = FROM_ARC, slotsAt = now, stashLevel = 0, expeditions = 0, ermal = 0)
        return sized.copy(arcUsed = used?.coerceAtLeast(0) ?: 0)
    }

    /** ARC Tracker's used count only describes the stash as it was synced: drop it once the list changes by hand. */
    fun afterEdit(before: AppState, after: AppState): AppState =
        if (after.arcUsed > 0 && after.inv != before.inv) after.copy(arcUsed = 0) else after

    /** True when the stash is so far over that the size is more likely wrong than the stash. */
    fun looksWrong(used: Int, slots: Int): Boolean = slots > 0 && used > slots * WRONG_SIZE_RATIO

    /** ARC Tracker's count minus the app's own, or 0 when ARC Tracker's isn't known. */
    fun offset(s: AppState, appUsed: Int): Int = if (s.arcUsed > 0) s.arcUsed - appUsed else 0

    /** True when the two counts are far enough apart to show both. */
    fun countsDiffer(s: AppState, appUsed: Int): Boolean = s.arcUsed > 0 && kotlin.math.abs(s.arcUsed - appUsed) > COUNT_GAP
}
