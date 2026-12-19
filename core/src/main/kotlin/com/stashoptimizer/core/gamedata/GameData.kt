package com.stashoptimizer.core.gamedata

import com.stashoptimizer.core.model.Item
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Game data in the app's compact form, produced by [GameDataBuilder] from MetaForge and the community workshop and
 * project costs. Short field names match the prototype (its items file still uses this shape in the tests).
 */
@Serializable
data class GameData(
    val source: String = GameDataBuilder.SOURCE,
    val builtAt: String = "",
    val items: List<ItemDto> = emptyList(),
    val benches: Map<String, String> = emptyMap(),
    val modules: List<ModuleDto> = emptyList(),
    val quests: List<QuestDto> = emptyList(),
    val projects: List<ProjectDto> = emptyList(),
)

@Serializable
data class ItemDto(
    val id: String,
    @SerialName("n") val name: String,
    @SerialName("t") val type: String = "Misc",
    @SerialName("r") val rarity: String? = null,
    @SerialName("v") val value: Int = 0,
    @SerialName("s") val stackSize: Int = 1,
    @SerialName("rc") val recipe: Map<String, Int>? = null,
    @SerialName("b") val benches: List<String>? = null,
    @SerialName("bl") val benchLevel: Int? = null,
    @SerialName("q") val craftQuantity: Int? = null,
    @SerialName("ry") val recyclesInto: Map<String, Int>? = null,
    @SerialName("qi") val questItem: Int? = null,
) {
    fun toItem() = Item(
        id = id,
        name = name,
        type = type,
        rarity = rarity,
        value = value,
        stackSize = stackSize.coerceAtLeast(1),
        recipe = recipe.orEmpty(),
        benches = benches.orEmpty(),
        benchLevel = benchLevel ?: 1,
        craftQuantity = (craftQuantity ?: 1).coerceAtLeast(1),
        recyclesInto = recyclesInto.orEmpty(),
        questItem = questItem == 1,
    )
}

@Serializable
data class ModuleDto(
    val id: String,
    @SerialName("n") val name: String,
    val max: Int = 0,
    val levels: List<LevelDto> = emptyList(),
)

@Serializable
data class LevelDto(val level: Int, val req: Map<String, Int> = emptyMap())

@Serializable
data class QuestDto(val id: String, @SerialName("n") val name: String, val req: Map<String, Int> = emptyMap())

@Serializable
data class ProjectDto(val id: String, @SerialName("n") val name: String, val phases: List<PhaseDto> = emptyList())

@Serializable
data class PhaseDto(val phase: Int, @SerialName("n") val name: String = "", val req: Map<String, Int> = emptyMap())
