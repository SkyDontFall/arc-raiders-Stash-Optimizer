package com.stashoptimizer.core.gamedata

import com.stashoptimizer.core.paste.ItemMatcher
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * The raw game data, in each source's own shape:
 * - [items] and [quests] from MetaForge (`/items?includeComponents=true`, `/quests`);
 * - [hideout] (one object per workshop module) and [projects] from github.com/RaidTheory/arcraiders-data.
 *
 * The bundled assets/gamedata-sources.json (built by tools/build_gamedata.py) has this shape, and a refresh
 * downloads the same things, so [GameDataBuilder] is the only place the rules live.
 */
data class GameDataSources(
    val items: List<JsonObject>,
    val quests: List<JsonObject>,
    val hideout: List<JsonObject>,
    val projects: List<JsonObject>,
    val builtAt: String,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Reads the bundled file: { builtAt, metaforge: { items, quests }, community: { hideout, projects } }. */
        fun parseBundle(text: String): GameDataSources {
            val root = json.parseToJsonElement(text) as JsonObject
            val mf = root["metaforge"] as? JsonObject
            val community = root["community"] as? JsonObject
            return GameDataSources(
                items = mf?.get("items").objects(),
                quests = mf?.get("quests").objects(),
                hideout = community?.get("hideout").objects(),
                projects = community?.get("projects").objects(),
                builtAt = (root["builtAt"] as? JsonPrimitive)?.content.orEmpty(),
            )
        }

        private fun JsonElement?.objects(): List<JsonObject> = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
    }
}

/**
 * Turns [GameDataSources] into the app's [GameData].
 *
 * MetaForge is the master item list, so item ids are MetaForge's (hyphenated, like `metal-parts`). Workshop and
 * project costs come from the community repository, whose item ids are underscored (`metal_parts`), so those are
 * matched to MetaForge items with the same [ItemMatcher] that matches ARC Tracker's stash. Workshop module ids
 * stay as the community writes them (`weapon_bench`); MetaForge's free-text bench names are mapped to them.
 */
object GameDataBuilder {
    const val SOURCE = "MetaForge, with workshop and project costs from RaidTheory/arcraiders-data"

    /** MetaForge lists cosmetics too. They never take stash slots, so they're left out. */
    private val NOT_STASH_TYPES = setOf("Cosmetic", "Outfits", "Stencil")

    data class Result(
        val data: GameData,
        /** Community item ids (in workshop or project costs) that matched no MetaForge item, and were dropped. */
        val unmatchedCommunityIds: Set<String>,
    )

    fun build(src: GameDataSources): Result {
        val raw = src.items.mapNotNull { o -> o.str("id")?.let { it to o } }
            .filter { (_, o) -> o.str("item_type") !in NOT_STASH_TYPES }
            .distinctBy { it.first }
        val ids = raw.mapTo(HashSet()) { it.first }

        // Bench names: the community module names ("Gear Bench") plus known MetaForge spellings.
        val benches = linkedMapOf<String, String>()
        for (m in src.hideout) {
            val id = m.str("id") ?: continue
            benches[id] = name(m["name"]) ?: id
        }
        benches[IN_RAID] = "In raid"
        val benchParser = BenchNames(benches)

        val items = raw.map { (id, o) -> item(id, o, ids, benchParser) }.sortedBy { it.id }

        val quests = src.quests.mapNotNull { q ->
            val id = q.str("id") ?: return@mapNotNull null
            val req = linkedMapOf<String, Int>()
            for (r in q.arr("required_items")) {
                val ro = r as? JsonObject ?: continue
                val itemId = ro.str("item_id") ?: (ro["item"] as? JsonObject)?.str("id") ?: continue
                val n = ro.int("quantity") ?: 0
                if (itemId in ids && n > 0) req[itemId] = (req[itemId] ?: 0) + n
            }
            QuestDto(id, name(q["name"]) ?: id, req)
        }.distinctBy { it.id }.sortedBy { it.id }

        // Community item ids -> MetaForge ids.
        val matcher = ItemMatcher(items.map { it.toItem() })
        val unmatched = linkedSetOf<String>()
        val mapped = HashMap<String, String?>()
        fun mapId(communityId: String): String? = mapped.getOrPut(communityId) {
            matcher.matchId(communityId).also { if (it == null) unmatched += communityId }
        }
        fun reqs(el: JsonElement?): Map<String, Int> {
            val out = linkedMapOf<String, Int>()
            for (r in (el as? JsonArray).orEmpty()) {
                val o = r as? JsonObject ?: continue
                val itemId = o.str("itemId")?.let(::mapId) ?: continue
                val q = o.int("quantity") ?: 0
                if (q > 0) out[itemId] = (out[itemId] ?: 0) + q
            }
            return out
        }

        val modules = src.hideout.mapNotNull { m ->
            val id = m.str("id") ?: return@mapNotNull null
            val levels = m.arr("levels").mapNotNull { l ->
                val lo = l as? JsonObject ?: return@mapNotNull null
                val level = lo.int("level") ?: return@mapNotNull null
                LevelDto(level, reqs(lo["requirementItemIds"]))
            }
            ModuleDto(id, benches[id] ?: id, m.int("maxLevel") ?: levels.size, levels)
        }.sortedBy { it.id }

        val projects = src.projects.mapNotNull { p ->
            if (p.bool("disabled") == true) return@mapNotNull null
            val id = p.str("id") ?: return@mapNotNull null
            val phases = p.arr("phases").mapIndexedNotNull { i, ph ->
                val pho = ph as? JsonObject ?: return@mapIndexedNotNull null
                PhaseDto(i + 1, name(pho["name"]).orEmpty(), reqs(pho["requirementItemIds"]))
            }
            ProjectDto(id, name(p["name"]) ?: id, phases)
        }

        return Result(
            GameData(source = SOURCE, builtAt = src.builtAt, items = items, benches = benches, modules = modules, quests = quests, projects = projects),
            unmatched,
        )
    }

    private fun item(id: String, o: JsonObject, ids: Set<String>, benchParser: BenchNames): ItemDto {
        val recipe = refs(o["components"], "component", ids)
        val recycles = refs(o["recycle_components"], "component", ids)
        val recipes = ((o["relationships"] as? JsonObject)?.get("recipes") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        val hasRecipe = recipe.isNotEmpty()
        // The bench: MetaForge's "workbench" text ("Gunsmith III", "Basic Bench or Med Station 1"), else the recipe's station.
        val bench = benchParser.parse(o.str("workbench"))
            ?: recipes.firstNotNullOfOrNull { benchParser.parse(it.str("station")) }
        // How many one craft makes (ammo makes 5 to 25). Research Station recipes are a different kind of thing.
        val makes = recipes.filter { it.str("station")?.contains("research", ignoreCase = true) != true }
            .firstNotNullOfOrNull { it.int("outputQuantity")?.takeIf { q -> q > 0 } }
        val stack = ((o["stat_block"] as? JsonObject)?.int("stackSize") ?: 1).coerceAtLeast(1)
        return ItemDto(
            id = id,
            name = name(o["name"]) ?: id,
            type = o.str("item_type")?.takeIf { it.isNotBlank() } ?: "Misc",
            rarity = o.str("rarity")?.takeIf { it.isNotBlank() },
            value = (o.int("value") ?: 0).coerceAtLeast(0),
            stackSize = stack,
            recipe = recipe.takeIf { hasRecipe },
            benches = if (hasRecipe) bench?.benches?.filter { it != IN_RAID } ?: emptyList() else null,
            benchLevel = if (hasRecipe) bench?.level ?: 1 else null,
            craftQuantity = if (hasRecipe) makes ?: 1 else null,
            recyclesInto = recycles.takeIf { it.isNotEmpty() },
            questItem = if (o.str("item_type").equals("Quest Item", ignoreCase = true)) 1 else null,
        )
    }

    /** [{quantity, component: {id}}] -> id to quantity, keeping only known items. */
    private fun refs(el: JsonElement?, inner: String, ids: Set<String>): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        for (c in (el as? JsonArray).orEmpty()) {
            val o = c as? JsonObject ?: continue
            val id = (o[inner] as? JsonObject)?.str("id") ?: continue
            val q = o.int("quantity") ?: 0
            if (id in ids && q > 0) out[id] = (out[id] ?: 0) + q
        }
        return out
    }

    /** Names are plain strings in MetaForge and the trimmed community files; the raw community files use { en: … }. */
    private fun name(el: JsonElement?): String? = when (el) {
        is JsonObject -> (el["en"] as? JsonPrimitive)?.text()
        is JsonPrimitive -> el.text()
        else -> null
    }?.takeIf { it.isNotBlank() }

    const val IN_RAID = "in_raid"

    private fun JsonPrimitive.text(): String? = if (this is JsonNull) null else content
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.text()
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull?.toInt()
    private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray).orEmpty()
    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}

/**
 * Reads MetaForge's free-text bench names ("Gunsmith III", "Weapon Bench 2", "Med Stations 1",
 * "Basic Bench or Med Station 1", "Gear Bench Level 3") into workshop module ids and a level.
 */
class BenchNames(moduleNames: Map<String, String>) {
    data class Bench(val benches: List<String>, val level: Int)

    private val byName: Map<String, String> = buildMap {
        putAll(ALIASES)
        for ((id, n) in moduleNames) {
            putIfAbsent(key(n), id)
            putIfAbsent(key(id), id)
        }
    }

    fun parse(text: String?): Bench? {
        if (text.isNullOrBlank()) return null
        val ids = ArrayList<String>()
        val levels = ArrayList<Int>()
        for (part in text.split(OR)) {
            var words = ItemMatcher.norm(part).split(' ').filter { it.isNotEmpty() && it != "level" && it != "lvl" }
            val lvl = words.lastOrNull()?.let(::level)
            if (lvl != null) words = words.dropLast(1)
            val id = byName[words.joinToString(" ")] ?: byName[words.joinToString(" ").removeSuffix("s")] ?: continue
            if (id !in ids) ids += id
            if (lvl != null) levels += lvl
        }
        if (ids.isEmpty()) return null
        return Bench(ids, levels.minOrNull() ?: 1)
    }

    companion object {
        private val OR = Regex("\\s+or\\s+|/|,", RegexOption.IGNORE_CASE)
        private val ROMAN = mapOf("i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6)
        private fun level(w: String): Int? = w.toIntOrNull()?.takeIf { it in 0..20 } ?: ROMAN[w]
        private fun key(s: String) = ItemMatcher.norm(s.replace('_', ' '))

        /** MetaForge spellings -> the community's workshop module ids. */
        private val ALIASES = mapOf(
            "workbench" to "workbench", "work bench" to "workbench", "basic bench" to "workbench",
            "weapon bench" to "weapon_bench", "gunsmith" to "weapon_bench",
            "equipment bench" to "equipment_bench", "gear bench" to "equipment_bench",
            "explosives bench" to "explosives_bench", "explosive bench" to "explosives_bench",
            "explosives station" to "explosives_bench", "explosive station" to "explosives_bench",
            "med station" to "med_station", "medical lab" to "med_station", "medical station" to "med_station",
            "utility bench" to "utility_bench", "utility station" to "utility_bench",
            "refiner" to "refiner",
            "research station" to "research_station",
        )
    }
}
