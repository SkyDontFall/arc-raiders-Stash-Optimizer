package com.stashoptimizer.core.gamedata

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Turns raw files from github.com/RaidTheory/arcraiders-data into [GameData].
 * Applies the same rules as tools/build_gamedata.py (and the prototype's script): keep them in step.
 */
object GameDataParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(
        itemFiles: List<String>,
        hideoutFiles: List<String>,
        questFiles: List<String>,
        projectsFile: String,
        builtAt: String,
    ): GameData {
        val items = itemFiles.mapNotNull { runCatching { parseItem(json.parseToJsonElement(it) as JsonObject) }.getOrNull() }
            .sortedBy { it.id }
        val ids = items.mapTo(HashSet()) { it.id }

        val benches = linkedMapOf<String, String>()
        val modules = hideoutFiles.mapNotNull { raw ->
            val d = runCatching { json.parseToJsonElement(raw) as JsonObject }.getOrNull() ?: return@mapNotNull null
            val id = d.str("id") ?: return@mapNotNull null
            val name = en(d["name"]) ?: id
            benches[id] = name
            val levels = (d["levels"] as? JsonArray).orEmpty().mapNotNull { l ->
                val lo = l as? JsonObject ?: return@mapNotNull null
                val level = lo.int("level") ?: return@mapNotNull null
                LevelDto(level, reqs(lo["requirementItemIds"], ids))
            }
            ModuleDto(id, name, d.int("maxLevel") ?: levels.size, levels)
        }.sortedBy { it.id }
        benches["in_raid"] = "In raid"

        val projects = runCatching { json.parseToJsonElement(projectsFile) as JsonArray }.getOrNull().orEmpty()
            .mapNotNull { p ->
                val po = p as? JsonObject ?: return@mapNotNull null
                if (po.bool("disabled") == true) return@mapNotNull null
                val id = po.str("id") ?: return@mapNotNull null
                val phases = (po["phases"] as? JsonArray).orEmpty().mapIndexedNotNull { i, ph ->
                    val pho = ph as? JsonObject ?: return@mapIndexedNotNull null
                    PhaseDto(i + 1, en(pho["name"]).orEmpty(), reqs(pho["requirementItemIds"], ids))
                }
                ProjectDto(id, en(po["name"]) ?: id, phases)
            }

        val quests = questFiles.mapNotNull { raw ->
            val q = runCatching { json.parseToJsonElement(raw) as JsonObject }.getOrNull() ?: return@mapNotNull null
            val id = q.str("id") ?: return@mapNotNull null
            QuestDto(id, en(q["name"]) ?: id, reqs(q["requiredItemIds"], ids))
        }.sortedBy { it.id }

        return GameData(builtAt = builtAt, items = items, benches = benches, modules = modules, quests = quests, projects = projects)
    }

    internal fun parseItem(d: JsonObject): ItemDto? {
        val id = d.str("id") ?: return null
        val recipe = intMap(d["recipe"])
        val cb = when (val b = d["craftBench"]) {
            is JsonArray -> b.mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe() }
            is JsonPrimitive -> listOfNotNull(b.contentOrNullSafe())
            else -> emptyList()
        }
        val hasRecipe = recipe.isNotEmpty()
        return ItemDto(
            id = id,
            name = en(d["name"]) ?: id,
            type = d.str("type") ?: "Misc",
            rarity = d.str("rarity"),
            value = d.int("value") ?: 0,
            stackSize = (d.int("stackSize") ?: 1).coerceAtLeast(1),
            recipe = recipe.takeIf { hasRecipe },
            benches = if (hasRecipe) cb.filter { it != "in_raid" } else null,
            benchLevel = if (hasRecipe) d.int("stationLevelRequired") ?: 1 else null,
            craftQuantity = if (hasRecipe) d.int("craftQuantity") ?: 1 else null,
            recyclesInto = intMap(d["recyclesInto"]).takeIf { it.isNotEmpty() },
            questItem = if (d.bool("questItem") == true) 1 else null,
        )
    }

    private fun reqs(el: JsonElement?, ids: Set<String>): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        for (r in (el as? JsonArray).orEmpty()) {
            val o = r as? JsonObject ?: continue
            val itemId = o.str("itemId") ?: continue
            val q = o.int("quantity") ?: 0
            if (itemId in ids && q > 0) out[itemId] = (out[itemId] ?: 0) + q
        }
        return out
    }

    private fun intMap(el: JsonElement?): Map<String, Int> {
        val o = el as? JsonObject ?: return emptyMap()
        return o.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.intOrNull?.let { k to it } }.toMap()
    }

    /** Multilingual fields are objects keyed by locale; take English. */
    private fun en(el: JsonElement?): String? = when (el) {
        is JsonObject -> (el["en"] as? JsonPrimitive)?.contentOrNullSafe()
        is JsonPrimitive -> el.contentOrNullSafe()
        else -> null
    }?.takeIf { it.isNotBlank() }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNullSafe()
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.let { it.intOrNull ?: it.content.toDoubleOrNull()?.toInt() }
    private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull
    private fun JsonPrimitive.contentOrNullSafe(): String? = if (this is kotlinx.serialization.json.JsonNull) null else content
    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}
