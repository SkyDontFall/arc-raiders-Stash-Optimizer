package app.stashopt.core

import kotlinx.serialization.json.*

/**
 * Quest hand-ins from ARC Tracker (2.3). MetaForge's quest data has no items for many quests and
 * old items for some (The Trifecta asks for nothing to hand in now); ARC Tracker's public
 * /api/quests is current. A quest ARC Tracker knows takes its items from ARC Tracker, also when it
 * needs none; quests ARC Tracker doesn't list keep MetaForge's.
 */
object ArcQuests {
    /** One quest: ARC Tracker id and slug (the goal id is q_<slug>), English name, trader, ARC Tracker item id to count. */
    data class Quest(val id: String, val slug: String, val n: String, val t: String, val req: Map<String, Int>)

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun en(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it.isString }?.content ?: (e as? JsonObject)?.str("en")
    private fun slugOf(s: String) = s.lowercase().replace('_', '-').replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /** Reads either the live /api/quests answer ({quests: {id: {...}}}) or the app's trimmed copy ({quests: [...]}). */
    fun parse(text: String): List<Quest> = try {
        val root = Json.parseToJsonElement(text) as? JsonObject
        val qs = root?.get("quests")
        val list = (qs as? JsonObject)?.values?.toList() ?: (qs as? JsonArray)?.toList() ?: emptyList()
        list.take(2000).mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.str("id")?.lowercase()?.takeIf { Limits.validId(it) } ?: return@mapNotNull null
            val name = Limits.name(en(o["name"]) ?: o.str("n") ?: return@mapNotNull null).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val slug = (o.str("slug") ?: slugOf(name)).let(::slugOf).takeIf { Limits.validId(it) } ?: return@mapNotNull null
            val trader = Limits.name(o.str("trader") ?: o.str("t") ?: "")
            val req = LinkedHashMap<String, Int>()
            (o["requiredItemIds"] as? JsonArray)?.forEach { r ->
                val ro = r as? JsonObject ?: return@forEach
                val item = ro.str("itemId")?.lowercase()?.takeIf { Limits.validId(it) } ?: return@forEach
                val q = (ro["quantity"] as? JsonPrimitive)?.intOrNull ?: 1
                if (q in 1..Limits.MAX_QTY) req.merge(item, q, Int::plus)
            }
            (o["req"] as? JsonObject)?.forEach { (k, v) -> val q = (v as? JsonPrimitive)?.intOrNull ?: 0; if (Limits.validId(k) && q in 1..Limits.MAX_QTY) req[k] = q }
            Quest(id, slug, name, trader, req)
        }
    } catch (e: Exception) { emptyList() }

    /** The trimmed copy the app bundles: English names, traders and items only. */
    fun trim(quests: List<Quest>, at: String): String = buildJsonObject {
        put("source", "ARC Tracker /api/quests"); put("at", at)
        putJsonArray("quests") {
            for (q in quests) addJsonObject {
                put("id", q.id); put("slug", q.slug); put("n", q.n); put("t", q.t)
                putJsonObject("req") { for ((k, v) in q.req) put(k, v) }
            }
        }
    }.toString()

    data class Merged(val goals: List<Goal>, val fromArc: Int, val unmatchedItems: List<String>)

    /**
     * Quest goals with ARC Tracker's hand-ins. Every quest ARC Tracker lists replaces MetaForge's
     * goal of the same slug; it becomes a goal only when it needs items. Items are matched to the
     * app's (MetaForge) ids; an item that doesn't match is left out and reported.
     */
    fun merge(goals: List<Goal>, quests: List<Quest>, matcher: Matcher): Merged {
        if (quests.isEmpty()) return Merged(goals, 0, emptyList())
        val known = quests.map { "q_" + it.slug }.toSet()
        val unmatched = ArrayList<String>()
        val added = quests.mapNotNull { q ->
            val req = LinkedHashMap<String, Int>()
            for ((item, n) in q.req) {
                val id = matcher.match(item, null)
                if (id == null) unmatched += item else req.merge(id, n, Int::plus)
            }
            if (req.isEmpty()) null
            else Goal("q_" + q.slug, Groups.QUESTS, if (q.t.isNotEmpty()) "${q.n} (${q.t})" else q.n, req)
        }
        val kept = goals.filterNot { it.g == Groups.QUESTS && it.id in known }
        // Quests come first in the goal list, as before.
        val firstNonQuest = kept.indexOfFirst { it.g != Groups.QUESTS }.let { if (it < 0) kept.size else it }
        val out = kept.subList(0, firstNonQuest) + added + kept.subList(firstNonQuest, kept.size)
        return Merged(out.distinctBy { it.id }, added.size, unmatched.distinct())
    }

    /** Game data with ARC Tracker's quests merged in. */
    fun apply(d: GameData, quests: List<Quest>): GameData = d.copy(goals = merge(d.goals, quests, Matcher(d.items)).goals)
}
