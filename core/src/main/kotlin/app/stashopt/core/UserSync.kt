package app.stashopt.core

import kotlinx.serialization.json.*

/**
 * Lenient readers for ARC Tracker's user endpoints beyond the stash: quests, projects, blueprints
 * and profile. The docs only give the { data, meta } envelope, so every field is optional and
 * several spellings are tried. Each reader returns goal ids to mark done, matched against the
 * app's own goals by id first and by name second. Nothing here ever un-does a goal.
 */
object UserSync {
    private const val MAX_OBJECTS = 5000
    private fun JsonObject.str(vararg ks: String): String? = ks.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() } }
    private fun JsonObject.num(vararg ks: String): Double? = ks.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() } }
    private fun JsonObject.flag(vararg ks: String): Boolean? = ks.firstNotNullOfOrNull { k ->
        when (val v = this[k]) {
            is JsonPrimitive -> v.booleanOrNull ?: v.content.lowercase().let { c ->
                when (c) { "completed", "complete", "done", "learned", "finished", "true", "unlocked" -> true; "incomplete", "locked", "missing", "false", "in_progress", "available" -> false; else -> null }
            }
            is JsonObject -> null
            else -> null
        }
    }

    private val ID_KEYS = arrayOf("id", "slug", "questId", "quest_id", "projectId", "project_id", "itemId", "item_id", "blueprintId", "blueprint_id", "key")
    private val NAME_KEYS = arrayOf("name", "title", "displayName", "display_name", "itemName", "label")
    private val DONE_KEYS = arrayOf("completed", "isCompleted", "is_completed", "complete", "done", "learned", "isLearned", "is_learned", "unlocked", "status", "state")

    /** Every JSON object below [e] that has an id or a name, depth-limited. */
    private fun objects(e: JsonElement?, depth: Int = 0, out: MutableList<JsonObject> = ArrayList()): List<JsonObject> {
        if (e == null || depth > 6 || out.size >= MAX_OBJECTS) return out
        when (e) {
            is JsonArray -> e.take(MAX_OBJECTS).forEach { objects(it, depth + 1, out) }
            is JsonObject -> {
                if (e.str(*ID_KEYS) != null || e.str(*NAME_KEYS) != null) out.add(e)
                for ((k, v) in e) if (k != "meta" && (v is JsonArray || v is JsonObject)) objects(v, depth + 1, out)
            }
            else -> {}
        }
        return out
    }

    /** id / name of an entry, also from a nested "quest", "item", "blueprint" or "project" object. */
    private fun ids(o: JsonObject): Pair<String?, String?> {
        val inner = listOf("quest", "item", "blueprint", "project").firstNotNullOfOrNull { o[it] as? JsonObject }
        return (o.str(*ID_KEYS) ?: inner?.str(*ID_KEYS))?.lowercase() to (o.str(*NAME_KEYS) ?: inner?.str(*NAME_KEYS))
    }

    private fun root(body: String): JsonElement? = try { Json.parseToJsonElement(body).let { (it as? JsonObject)?.get("data") ?: it } } catch (e: Exception) { null }

    private fun slug(s: String) = s.lowercase().replace('_', '-').replace(Regex("[^a-z0-9-]"), "")
    private fun plain(s: String) = Matcher.norm(s.substringBefore(" (")).replace(Regex("\\bblueprint\\b"), "").trim()

    /**
     * Quests ARC Tracker says are done. [assumeDone] is true when the request asked for completed
     * quests only, so entries without a done flag count as done.
     */
    fun doneQuests(body: String, goals: List<Goal>, assumeDone: Boolean): Set<String> {
        val quests = goals.filter { it.g == Groups.QUESTS }
        val byId = quests.associateBy { it.id.removePrefix("q_") }
        val byName = quests.associateBy { plain(it.n) }
        val out = HashSet<String>()
        for (o in objects(root(body))) {
            val done = o.flag(*DONE_KEYS) ?: assumeDone
            if (!done) continue
            val (id, name) = ids(o)
            val g = id?.let { byId[slug(it)] } ?: name?.let { byName[plain(it)] } ?: continue
            out += g.id
        }
        return out
    }

    /**
     * Project phases ARC Tracker says are done: for each project, the phases up to its completed
     * count, or the phases flagged done.
     */
    fun doneProjectPhases(body: String, goals: List<Goal>): Set<String> {
        val phases = goals.filter { it.g == Groups.PROJECTS }
        val projectIds = phases.map { it.id.removePrefix("p_").substringBeforeLast('_') }.toSet()
        val projectNames = phases.associate { Matcher.norm(it.n.substringBefore(", phase")) to it.id.removePrefix("p_").substringBeforeLast('_') }
        val out = HashSet<String>()
        fun add(project: String, upTo: Int) { for (i in 1..upTo.coerceIn(0, Workshop.MAX_LEVELS)) phases.firstOrNull { it.id == "p_${project}_$i" }?.let { out += it.id } }
        for (o in objects(root(body))) {
            val (id, name) = ids(o)
            val pid = id?.replace('-', '_')?.let { i -> listOf(i, i + "_project").firstOrNull { it in projectIds } }
                ?: name?.let { projectNames[Matcher.norm(it)] } ?: continue
            val count = o.num("completedPhases", "completed_phases", "phasesCompleted", "phases_completed", "completedPhaseCount")?.toInt()
            if (count != null) { add(pid, count); continue }
            val arr = (o["phases"] ?: o["stages"]) as? JsonArray
            if (arr != null) {
                arr.forEachIndexed { i, p -> if ((p as? JsonObject)?.flag(*DONE_KEYS) == true) phases.firstOrNull { it.id == "p_${pid}_${i + 1}" }?.let { out += it.id } }
                continue
            }
            val current = o.num("currentPhase", "current_phase", "phase")?.toInt()
            if (o.flag(*DONE_KEYS) == true) add(pid, Workshop.MAX_LEVELS)
            else if (current != null) add(pid, current - 1)
        }
        return out
    }

    /** Learned blueprints: the MetaForge ids of the items they make, and the blueprint research goals to mark done. */
    fun learnedBlueprints(body: String, d: GameData, matcher: Matcher, assumeLearned: Boolean): Pair<Set<String>, Set<String>> {
        val research = d.goals.filter { it.g == Groups.RESEARCH && it.k == "blueprint" }.associateBy { plain(it.n) }
        val items = HashSet<String>(); val goals = HashSet<String>()
        for (o in objects(root(body))) {
            val done = o.flag(*DONE_KEYS) ?: assumeLearned
            if (!done) continue
            val (id, name) = ids(o)
            val bare = name?.let { plain(it) } ?: id?.let { plain(it.replace('_', ' ').replace('-', ' ')) } ?: continue
            if (bare.isEmpty()) continue
            research[bare]?.let { goals += it.id }
            val nm = name?.replace(Regex("(?i)\\s*blueprint\\s*$"), "")
            val idm = id?.replace(Regex("[_-]?blueprint$"), "")
            matcher.match(idm, nm)?.let { items += it }
        }
        return items to goals
    }

    /** Player name and level from the profile, when present. */
    /**
     * GET /api/v2/user/loadout: section name (equipment, backpack, weapons, quick use...) to the items
     * in it, matched to game item ids. Every array of items under data is a section, named by its key.
     */
    fun loadout(body: String, matcher: Matcher, manual: Map<String, String> = emptyMap()): Map<String, Map<String, Int>> {
        val out = LinkedHashMap<String, MutableMap<String, Int>>()
        fun walk(e: JsonElement?, key: String, depth: Int) {
            if (e == null || depth > 4) return
            when (e) {
                is JsonArray -> for (x in e.take(200)) {
                    val o = x as? JsonObject ?: continue
                    val inner = o["item"] as? JsonObject
                    val (id, name) = ids(inner ?: o)
                    val m = matcher.match(id?.lowercase(), name, manual)
                    if (m == null) { walk(o, key, depth + 1); continue }
                    val q = (o.num("quantity", "count", "qty", "amount") ?: inner?.num("quantity", "count") ?: 1.0).toInt().coerceIn(1, Limits.MAX_QTY)
                    val sec = out.getOrPut(key) { LinkedHashMap() }
                    sec[m] = (sec[m] ?: 0) + q
                }
                is JsonObject -> for ((k, v) in e) if (k != "meta" && (v is JsonArray || v is JsonObject)) walk(v, k, depth + 1)
                else -> {}
            }
        }
        walk(root(body), "", 0)
        return out.filterValues { it.isNotEmpty() }
    }

    fun profile(body: String): Pair<String?, Int?> {
        val r = root(body) as? JsonObject ?: return null to null
        val o = (r["profile"] as? JsonObject) ?: (r["user"] as? JsonObject) ?: r
        val name = o.str("username", "name", "displayName", "display_name", "embarkName", "embark_name", "playerName")?.let { Limits.name(it).take(40) }
        val level = o.num("level", "playerLevel", "player_level")?.toInt()?.takeIf { it in 0..999 }
        return name to level
    }

    /** Outpost rooms installed, worked out from the Research Station level (one room per level). */
    fun outpostRoomsDone(researchLevel: Int, goals: List<Goal>): Set<String> =
        goals.filter { g -> g.g == Groups.OUTPOST && g.id.substringAfterLast('_').toIntOrNull()?.let { it <= researchLevel } == true }.map { it.id }.toSet()
}
