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
            // targetItemId names what it makes; weapons are crafted at tier I, which MetaForge names "Anvil I" (live check 2026-12-21).
            val target = o.str("targetItemId", "target_item_id", "targetId")
            val hit = matcher.match(idm, nm)?.takeIf { d.byId[it]?.t != "Blueprint" }
                ?: target?.let { t -> matcher.match(t, null) }?.takeIf { d.byId[it]?.t != "Blueprint" }
                ?: nm?.let { n -> matcher.match(null, "$n I") }
                ?: target?.let { t -> matcher.match(t + "_i", null) }
                // Untiered weapons carry a word more in MetaForge ("Aphelion" -> "Aphelion Rifle").
                ?: nm?.let { n -> val k = Matcher.norm(n) + " "; d.items.filter { it.t == "Weapon" && !it.rc.isNullOrEmpty() && Matcher.norm(it.n).startsWith(k) }.minByOrNull { it.n.length }?.id }
            hit?.let { items += it }
        }
        return items to goals
    }

    /** The loadout as the game shows it: sections in game order, and each weapon's attachments. */
    data class Loadout(val sections: Map<String, Map<String, Int>>, val mods: Map<String, Map<String, Int>>)

    /** Game section names, in the order the game's loadout screen shows them. */
    val LOADOUT_ORDER = listOf("Weapons", "Equipment", "Backpack", "Quick use", "Safe pocket")

    /** A raw loadout key as a game section, or null when the key names no section (a slot, "items"...). */
    fun loadoutSection(key: String): String? {
        val k = key.lowercase().replace(Regex("[^a-z]"), "")
        return when {
            k.startsWith("weapon") || k == "primary" || k == "secondary" || k == "guns" || k == "gun" -> "Weapons"
            k == "equipment" || k == "gear" || k.startsWith("augment") || k.startsWith("shield") -> "Equipment"
            k.startsWith("backpack") || k == "bag" || k == "inventory" -> "Backpack"
            k.startsWith("quick") -> "Quick use"
            k.startsWith("safe") || k == "pocket" || k == "safepockets" -> "Safe pocket"
            else -> null
        }
    }

    private val MOD_KEYS = setOf("attachments", "attachment", "mods", "modifications", "modification", "modslots")

    /**
     * GET /api/v2/user/loadout. Reads item arrays and single equipped objects alike (a weapon or
     * shield slot is often one object, not a list). A weapon's attachments (nested, or a sibling
     * array in the weapons section) become its children instead of a section of their own. Raw keys
     * map to the game's section names; items outside any named section go by their type.
     */
    fun loadout(body: String, matcher: Matcher, manual: Map<String, String> = emptyMap(), typeOf: (String) -> String? = { null }): Loadout {
        val secs = LinkedHashMap<String, MutableMap<String, Int>>()
        val mods = LinkedHashMap<String, MutableMap<String, Int>>()
        var lastWeapon: String? = null
        fun matchOf(o: JsonObject): Pair<String, Int>? {
            val inner = o["item"] as? JsonObject
            val (id, name) = ids(inner ?: o)
            val m = matcher.match(id?.lowercase(), name, manual) ?: return null
            val q = (o.num("quantity", "count", "qty", "amount") ?: inner?.num("quantity", "count") ?: 1.0).toInt().coerceIn(1, Limits.MAX_QTY)
            return m to q
        }
        fun sectionFor(sec: String?, id: String): String = sec ?: when (typeOf(id)) {
            "Weapon" -> "Weapons"; "Augment", "Shield" -> "Equipment"; "Quick Use" -> "Quick use"; else -> "Backpack"
        }
        fun addMods(weapon: String, e: JsonElement?, depth: Int) {
            if (e == null || depth > 3) return
            when (e) {
                is JsonArray -> e.take(20).forEach { addMods(weapon, it, depth + 1) }
                is JsonObject -> {
                    val m = matchOf(e)
                    if (m != null) { val w = mods.getOrPut(weapon) { LinkedHashMap() }; w[m.first] = (w[m.first] ?: 0) + 1 }
                    else for ((_, v) in e) if (v is JsonArray || v is JsonObject) addMods(weapon, v, depth + 1)
                }
                else -> {}
            }
        }
        fun walk(e: JsonElement?, sec: String?, depth: Int) {
            if (e == null || depth > 6) return
            when (e) {
                is JsonArray -> e.take(200).forEach { walk(it, sec, depth + 1) }
                is JsonObject -> {
                    val m = matchOf(e)
                    if (m == null) {
                        for ((k, v) in e) {
                            if (k == "meta" || (v !is JsonArray && v !is JsonObject)) continue
                            if (k.lowercase() in MOD_KEYS) { lastWeapon?.let { addMods(it, v, 0) }; continue }
                            walk(v, loadoutSection(k) ?: sec, depth + 1)
                        }
                        return
                    }
                    val (id, q) = m
                    val section = sectionFor(sec, id)
                    val map = secs.getOrPut(section) { LinkedHashMap() }
                    map[id] = (map[id] ?: 0) + q
                    if (section == "Weapons") {
                        lastWeapon = id
                        for ((k, v) in e) if (k.lowercase() in MOD_KEYS) addMods(id, v, 0)
                        (e["item"] as? JsonObject)?.let { inner -> for ((k, v) in inner) if (k.lowercase() in MOD_KEYS) addMods(id, v, 0) }
                    }
                }
                else -> {}
            }
        }
        walk(root(body), null, 0)
        val ordered = LinkedHashMap<String, Map<String, Int>>()
        for (k in LOADOUT_ORDER) secs[k]?.takeIf { it.isNotEmpty() }?.let { ordered[k] = it }
        for ((k, v) in secs) if (k !in ordered && v.isNotEmpty()) ordered[k] = v
        return Loadout(ordered, mods.filterValues { it.isNotEmpty() })
    }

    /**
     * Player name (the ARC Tracker username) and game level from the profile. The game level is
     * read first (playerLevel, player.level, game.level, stats.level); a plain top-level "level" is
     * often ARC Tracker's own site level, so it is used only when nothing else is there. A level of 1
     * is not trusted (ARC Tracker sends playerLevel 1 for a level-75 player) and comes back null.
     */
    fun profile(body: String): Pair<String?, Int?> {
        val r = root(body) as? JsonObject ?: return null to null
        val o = (r["profile"] as? JsonObject) ?: (r["user"] as? JsonObject) ?: r
        val name = o.str("username", "name", "displayName", "display_name", "embarkName", "embark_name", "playerName")?.let { Limits.name(it).take(40) }
        fun lvl(x: Double?) = x?.toInt()?.takeIf { it in 2..999 }
        val nested = listOf("player", "game", "gameProfile", "game_profile", "stats", "progress")
        val level = lvl(o.num("playerLevel", "player_level", "gameLevel", "game_level", "characterLevel"))
            ?: nested.firstNotNullOfOrNull { k -> (o[k] as? JsonObject ?: r[k] as? JsonObject)?.let { lvl(it.num("level", "playerLevel", "player_level")) } }
            ?: lvl(o.num("level"))
        return name to level
    }

    /**
     * Quests in progress: goal id to (objectives done, objectives total), from /user/quests?filter=incomplete.
     * Reads counts (completedObjectives / totalObjectives and spellings) or an objectives array with done flags.
     */
    fun questProgress(body: String, goals: List<Goal>): Map<String, List<Int>> {
        val quests = goals.filter { it.g == Groups.QUESTS }
        val byId = quests.associateBy { it.id.removePrefix("q_") }
        val byName = quests.associateBy { plain(it.n) }
        val out = LinkedHashMap<String, List<Int>>()
        for (o in objects(root(body))) {
            val (id, name) = ids(o)
            val g = id?.let { byId[slug(it)] } ?: name?.let { byName[plain(it)] } ?: continue
            val arr = (o["objectives"] ?: o["steps"] ?: o["tasks"]) as? JsonArray
            var done = o.num("completedObjectives", "completed_objectives", "objectivesCompleted", "objectives_completed", "completedSteps", "progress")?.toInt()
            var total = o.num("totalObjectives", "total_objectives", "objectivesTotal", "objectives_total", "objectiveCount", "totalSteps", "total")?.toInt()
            // "1/3 objectives", as ARC Tracker's own tools print it.
            o.str("steps", "progress", "objectiveProgress")?.let { t -> Regex("""(\d+)\s*/\s*(\d+)""").find(t)?.let { m -> done = done ?: m.groupValues[1].toInt(); total = total ?: m.groupValues[2].toInt() } }
            if (arr != null) {
                total = total ?: arr.size
                done = done ?: arr.count { (it as? JsonObject)?.flag(*DONE_KEYS) == true }
            }
            if (done != null && total != null && total in 1..50 && done in 0..total) out[g.id] = listOf(done, total)
        }
        return out
    }

    /**
     * The website's /api/me/progress (if it answers the app's key): the game level and the Outpost
     * designs researched (goal ids of research goals of kind "design"). Lenient; nulls when absent.
     */
    fun meProgress(body: String, goals: List<Goal>): Pair<Int?, Set<String>> {
        val r = root(body) as? JsonObject ?: return null to emptySet()
        val level = ((r["player"] as? JsonObject)?.num("level") ?: r.num("playerLevel", "level"))?.toInt()?.takeIf { it in 1..999 }
        val designs = goals.filter { it.g == Groups.RESEARCH && it.k == "design" }
        val byKey = designs.associateBy { plain(it.n) }
        val out = HashSet<String>()
        fun scan(e: JsonElement?, inDesigns: Boolean, depth: Int) {
            if (e == null || depth > 5) return
            when (e) {
                is JsonArray -> e.take(500).forEach { scan(it, inDesigns, depth + 1) }
                is JsonObject -> {
                    if (inDesigns) {
                        val (id, name) = ids(e)
                        val done = e.flag(*DONE_KEYS) ?: true
                        if (done) (name?.let { byKey[plain(it)] } ?: id?.let { byKey[plain(it.replace('_', ' ').replace('-', ' '))] })?.let { out += it.id }
                    }
                    for ((k, v) in e) if (v is JsonArray || v is JsonObject) scan(v, inDesigns || k.contains("design", true), depth + 1)
                }
                is JsonPrimitive -> if (inDesigns && e.isString) byKey[plain(e.content.replace('_', ' ').replace('-', ' '))]?.let { out += it.id }
            }
        }
        scan(r, false, 0)
        return level to out
    }

    /** Outpost rooms installed, worked out from the Research Station level (one room per level). */
    fun outpostRoomsDone(researchLevel: Int, goals: List<Goal>): Set<String> =
        goals.filter { g -> g.g == Groups.OUTPOST && g.id.substringAfterLast('_').toIntOrNull()?.let { it <= researchLevel } == true }.map { it.id }.toSet()
}
