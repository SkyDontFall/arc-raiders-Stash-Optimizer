package com.stashoptimizer.data.gamedata

import com.stashoptimizer.core.gamedata.GameData
import com.stashoptimizer.core.gamedata.ModuleDto
import com.stashoptimizer.core.gamedata.ProjectDto
import com.stashoptimizer.core.gamedata.QuestDto
import com.stashoptimizer.core.model.ExtraItem
import com.stashoptimizer.core.model.Goal
import com.stashoptimizer.core.model.Goals
import com.stashoptimizer.core.model.Item

/** Game data loaded into memory, ready for the optimizer and the screens. */
data class GameCatalog(
    val items: List<Item>,
    val benches: Map<String, String>,
    val modules: List<ModuleDto>,
    val quests: List<QuestDto>,
    val projects: List<ProjectDto>,
    val builtAt: String,
    val source: String,
    val fromBundle: Boolean,
    val importedAt: Long,
) {
    val byId: Map<String, Item> = items.associateBy { it.id }
    val goals: List<Goal> = Goals.build(modules, projects, quests)
    val goalsById: Map<String, Goal> = goals.associateBy { it.id }

    /** Benches that craft things, with their highest level, for the Storage screen. */
    val craftBenches: List<Pair<String, Int>> by lazy {
        val used = items.flatMap { it.benches }.toSet()
        val fromModules = modules.filter { it.id in used }.map { it.id to it.max.coerceAtLeast(MIN_BENCH_LEVELS) }
        val missing = (used - fromModules.map { it.first }.toSet()).sorted().map { it to MIN_BENCH_LEVELS }
        (fromModules + missing).sortedBy { benchName(it.first) }
    }

    fun benchName(id: String): String = benches[id] ?: id.replace('_', ' ').replaceFirstChar { it.uppercase() }

    /** True when [d] holds the same game data (ignoring when it was built), so a refresh changed nothing. */
    fun sameData(d: GameData): Boolean =
        items == d.items.map { it.toItem() }.sortedBy { it.id } && benches == d.benches && modules == d.modules &&
            quests == d.quests && projects == d.projects

    /** Game items plus placeholders for stash items game data doesn't know yet (game data wins). */
    fun withExtras(extra: Map<String, ExtraItem>): List<Item> {
        if (extra.isEmpty()) return items
        val add = extra.filterKeys { it !in byId }.map { (id, x) -> x.toItem(id) }
        return (items + add).sortedBy { it.id }
    }

    companion object {
        /** The prototype offers levels 0–3 for every bench. */
        const val MIN_BENCH_LEVELS = 3

        fun from(d: GameData, fromBundle: Boolean, importedAt: Long) = GameCatalog(
            items = d.items.map { it.toItem() }.sortedBy { it.id },
            benches = d.benches,
            modules = d.modules,
            quests = d.quests,
            projects = d.projects,
            builtAt = d.builtAt,
            source = d.source,
            fromBundle = fromBundle,
            importedAt = importedAt,
        )
    }
}
