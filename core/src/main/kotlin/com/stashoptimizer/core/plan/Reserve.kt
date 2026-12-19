package com.stashoptimizer.core.plan

import com.stashoptimizer.core.gamedata.ModuleDto
import com.stashoptimizer.core.gamedata.ProjectDto
import com.stashoptimizer.core.gamedata.QuestDto
import com.stashoptimizer.core.model.Goal
import kotlin.math.max

/**
 * Needed materials (the reserve). The optimizer never crafts, moves or sells below these amounts.
 *
 * reserve[item] = max(
 *   what ARC Tracker progress says is still needed (if switched on),
 *   your own "keep at least" + materials for goals you ticked)
 */
object Reserve {
    fun compute(
        keep: Map<String, Int>,
        tickedGoals: Collection<Goal>,
        arcNeeds: Map<String, Int>,
        useArcNeeds: Boolean,
    ): Map<String, Int> {
        val r = LinkedHashMap<String, Int>()
        for ((id, q) in keep) if (q > 0) r[id] = (r[id] ?: 0) + q
        for (g in tickedGoals) for ((id, q) in g.req) r[id] = (r[id] ?: 0) + q
        if (useArcNeeds) for ((id, q) in arcNeeds) if (q > 0) r[id] = max(r[id] ?: 0, q)
        return r
    }
}

enum class QuestState { COMPLETED, OPEN, LOCKED }

/**
 * Progress read from ARC Tracker.
 *
 * @property moduleLevels workshop module id to its current level (0 = not built).
 * @property quests quest id to its state. Quests missing from the map are ignored.
 * @property projectPhasesDone project id to how many phases are finished.
 * @property projectContributed project id to items already handed in for its current phase.
 */
data class ArcProgress(
    val moduleLevels: Map<String, Int> = emptyMap(),
    val quests: Map<String, QuestState> = emptyMap(),
    val projectPhasesDone: Map<String, Int> = emptyMap(),
    val projectContributed: Map<String, Map<String, Int>> = emptyMap(),
)

/** Works out what ARC Tracker progress still needs: next workshop levels, open quests, current project phases. */
object Needs {
    fun compute(
        progress: ArcProgress,
        modules: List<ModuleDto>,
        quests: List<QuestDto>,
        projects: List<ProjectDto>,
    ): Map<String, Int> {
        val need = LinkedHashMap<String, Int>()
        fun add(req: Map<String, Int>, minus: Map<String, Int> = emptyMap()) {
            for ((id, q) in req) {
                val left = q - (minus[id] ?: 0)
                if (left > 0) need[id] = (need[id] ?: 0) + left
            }
        }
        for (m in modules) {
            val current = progress.moduleLevels[m.id] ?: continue
            m.levels.firstOrNull { it.level == current + 1 }?.let { add(it.req) }
        }
        for (q in quests) if (progress.quests[q.id] == QuestState.OPEN) add(q.req)
        for (p in projects) {
            val done = progress.projectPhasesDone[p.id] ?: continue
            p.phases.firstOrNull { it.phase == done + 1 }?.let { add(it.req, progress.projectContributed[p.id].orEmpty()) }
        }
        return need
    }
}
