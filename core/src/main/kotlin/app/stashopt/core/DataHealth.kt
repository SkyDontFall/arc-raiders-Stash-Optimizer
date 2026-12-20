package app.stashopt.core

/** What a game data file contains, counted, so the app can tell when something is missing. */
data class DataHealth(
    val items: Int,
    val stations: Int,
    val outpost: Int,
    val projects: Int,
    val quests: Int,
    val research: Int,
    /** Research items that give Research Points (the books and logs). */
    val researchItems: Int,
) {
    val noWorkshop get() = stations == 0
    val noOutpost get() = outpost == 0
    val noProjects get() = projects == 0
    val noResearch get() = research == 0 || researchItems == 0

    /** Plain names of the parts that are missing, empty when nothing is. */
    val missing: List<String> get() = listOfNotNull(
        "workshop stations".takeIf { noWorkshop },
        "Outpost rooms".takeIf { noOutpost },
        "projects".takeIf { noProjects },
        "quests".takeIf { quests == 0 },
        "research".takeIf { noResearch },
    )
    val complete get() = items > 0 && missing.isEmpty()

    /** True when this file has at least every part [other] has. */
    fun covers(other: DataHealth): Boolean =
        (stations > 0 || other.stations == 0) && (outpost > 0 || other.outpost == 0) &&
            (projects > 0 || other.projects == 0) && (quests > 0 || other.quests == 0) &&
            (research > 0 || other.research == 0) && (researchItems > 0 || other.researchItems == 0)

    companion object {
        fun of(d: GameData): DataHealth {
            fun count(g: String) = d.goals.count { it.g == g }
            return DataHealth(
                items = d.items.size,
                stations = d.stations.size,
                outpost = count(Groups.OUTPOST),
                projects = count(Groups.PROJECTS),
                quests = count(Groups.QUESTS),
                research = count(Groups.RESEARCH),
                researchItems = d.items.count { it.rp > 0 },
            )
        }
    }
}

/** Picks between the game data saved by a refresh and the copy that came with the app. */
object DataChoice {
    data class Result(val data: GameData, val usedSaved: Boolean, val note: String?)

    /**
     * Uses the saved copy only when it is in the current format, at least as new as the
     * bundled copy, and has every part the bundled copy has. Otherwise the bundled copy wins
     * and [Result.note] says why, in plain words.
     */
    fun choose(saved: GameData?, bundled: GameData): Result {
        if (saved == null) return Result(bundled, false, null)
        val why = when {
            saved.dv < GameData.CURRENT_VERSION -> "The game data saved on this phone was from an older version of the app"
            saved.metaforgeAt < bundled.metaforgeAt -> "The game data saved on this phone was older than the copy in this version of the app"
            !DataHealth.of(saved).covers(DataHealth.of(bundled)) -> "The game data saved on this phone was missing " +
                DataHealth.of(saved).missing.ifEmpty { listOf("some parts") }.joinToString(", ")
            else -> null
        }
        return if (why == null) Result(saved, true, null)
        else Result(bundled, false, "$why, so the app switched to the copy that came with it.")
    }
}
