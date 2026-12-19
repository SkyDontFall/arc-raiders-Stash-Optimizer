package com.stashoptimizer.core.model

import com.stashoptimizer.core.gamedata.ModuleDto
import com.stashoptimizer.core.gamedata.ProjectDto
import com.stashoptimizer.core.gamedata.QuestDto

enum class GoalGroup(val label: String) {
    WORKSHOP("Workshop upgrades"),
    PROJECTS("Projects"),
    QUESTS("Quests"),
}

/**
 * Something you can tick on the Goals screen; its [req] materials are then always kept.
 * Ids follow the prototype: h_<module>_<level>, p_<project>_<phase>, q_<quest>.
 */
data class Goal(
    val id: String,
    val group: GoalGroup,
    val name: String,
    val req: Map<String, Int>,
)

object Goals {
    fun build(modules: List<ModuleDto>, projects: List<ProjectDto>, quests: List<QuestDto>): List<Goal> = buildList {
        for (m in modules) for (l in m.levels) if (l.req.isNotEmpty()) {
            add(Goal("h_${m.id}_${l.level}", GoalGroup.WORKSHOP, "${m.name} level ${l.level}", l.req))
        }
        for (p in projects) for (ph in p.phases) if (ph.req.isNotEmpty()) {
            val suffix = if (ph.name.isNotBlank()) ": ${ph.name}" else ""
            add(Goal("p_${p.id}_${ph.phase}", GoalGroup.PROJECTS, "${p.name}, phase ${ph.phase}$suffix", ph.req))
        }
        for (q in quests) if (q.req.isNotEmpty()) {
            add(Goal("q_${q.id}", GoalGroup.QUESTS, q.name, q.req))
        }
    }
}
