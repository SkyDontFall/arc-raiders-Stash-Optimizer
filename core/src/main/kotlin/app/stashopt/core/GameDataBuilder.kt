package app.stashopt.core

import kotlinx.serialization.json.*

data class BuildReport(val items: Int, val goals: Int, val dropped: Int, val unmatchedCommunity: Int)

/**
 * Turns raw MetaForge items and quests plus the bundled community extract into GameData.
 * Every value is validated here, before anything is saved (security review finding 4).
 * Parsing is lenient: unknown fields are ignored and every field is optional.
 */
object GameDataBuilder {
    val json = Json { ignoreUnknownKeys = true; isLenient = false; explicitNulls = false }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.num(k: String): Double? = (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }
    private fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
    private fun JsonObject.arr(k: String): JsonArray? = this[k] as? JsonArray

    private val ROMAN = mapOf("i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5)
    private val BENCH_ALIASES = listOf(
        "gunsmith" to "weapon_bench", "weapon bench" to "weapon_bench",
        "medical lab" to "med_station", "med station" to "med_station",
        "gear bench" to "equipment_bench", "equipment bench" to "equipment_bench",
        "explosive" to "explosives_bench", "utility" to "utility_bench",
        "refiner" to "refiner", "basic bench" to "workbench", "workbench" to "workbench",
    )

    /** "Med Stations 1", "Gunsmith III", "Basic Bench or Med Station 1" -> (benches, level). */
    fun parseBench(s: String?): Pair<List<String>, Int> {
        if (s.isNullOrBlank()) return emptyList<String>() to 1
        val benches = LinkedHashSet<String>()
        var level = 1
        for (part in s.lowercase().split(" or ")) {
            val p = part.trim()
            BENCH_ALIASES.firstOrNull { p.contains(it.first) }?.let { benches.add(it.second) }
            val last = p.split(' ').last()
            val l = last.toIntOrNull() ?: ROMAN[last]
            if (l != null && l in 1..Limits.MAX_BENCH_LEVEL) level = maxOf(level, l)
        }
        // "Basic Bench or X n": the basic bench is level 1, so allow the lowest requirement.
        if (benches.contains("workbench") && benches.size > 1) level = 1
        return benches.toList() to level
    }

    private fun qtyMap(arr: JsonArray?, idOf: (JsonObject) -> String?, known: Set<String>, drop: () -> Unit): Map<String, Int>? {
        if (arr == null || arr.isEmpty()) return null
        val m = LinkedHashMap<String, Int>()
        for (e in arr.take(100)) {
            val o = e as? JsonObject ?: continue
            val id = idOf(o)
            val q = o.num("quantity")
            if (id == null || id !in known || q == null || !q.isFinite() || q < 0 || q > Limits.MAX_QTY) { drop(); continue }
            val qi = Limits.qty(q)
            if (qi > 0) m.merge(id, qi, Int::plus)
        }
        return m.takeIf { it.isNotEmpty() }
    }

    fun build(
        mfItems: List<JsonObject>,
        mfQuests: List<JsonObject>,
        community: JsonObject,
        metaforgeAt: Long,
        workshop: WorkshopData? = null,
    ): Pair<GameData, BuildReport> {
        var dropped = 0
        val drop: () -> Unit = { dropped++ }

        // Pass 1: base items.
        data class Raw(val o: JsonObject, val item: GameItem)
        val raws = ArrayList<Raw>()
        val seen = HashSet<String>()
        for (o in mfItems) {
            val id = o.str("id")?.lowercase()
            val type = o.str("item_type")?.let { Limits.name(it) } ?: "Misc"
            if (type in Types.HIDDEN) continue
            val name = o.str("name")?.let { Limits.name(it) }
            if (!Limits.validId(id) || name.isNullOrEmpty() || !seen.add(id!!)) { drop(); continue }
            val stackRaw = o.obj("stat_block")?.num("stackSize")
            if (stackRaw != null && (!stackRaw.isFinite() || stackRaw > Limits.MAX_STACK)) { drop(); continue }
            val value = o.num("value")
            if (value != null && (!value.isFinite() || value < 0 || value > Limits.MAX_VALUE)) { drop(); continue }
            raws.add(Raw(o, GameItem(
                id = id, n = name, t = type,
                r = o.str("rarity")?.let { Limits.name(it) }?.takeIf { it.isNotEmpty() },
                v = Limits.value(value), s = Limits.stack(stackRaw ?: 1.0),
                la = o.str("loot_area")?.let { Limits.name(it) }?.takeIf { it.isNotEmpty() },
            )))
        }
        val known = raws.map { it.item.id }.toSet()
        val matcher = Matcher(raws.map { it.item })

        // Community extract, keyed by community id; map to MetaForge ids.
        val cItems = community.obj("items") ?: JsonObject(emptyMap())
        val cByMf = HashMap<String, JsonObject>()
        var unmatched = 0
        for ((cid, v) in cItems) {
            val o = v as? JsonObject ?: continue
            val mf = matcher.match(cid, o.str("n"))
            if (mf == null) unmatched++ else cByMf.putIfAbsent(mf, o)
        }

        val compId: (JsonObject) -> String? = { it.obj("component")?.str("id")?.lowercase() ?: it.str("item_id")?.lowercase() }
        // MetaForge keeps current recipes and recycling under "relationships"; the older lists beside it are out of
        // date for hundreds of items (checked against ARC Tracker, 2027-01-02). Those are used only without it.
        fun JsonObject.rel(k: String) = (obj("relationships")?.arr(k) ?: JsonArray(emptyList())).mapNotNull { it as? JsonObject }
        val itemId: (JsonObject) -> String? = { it.obj("item")?.str("id")?.lowercase() }
        // An upgrade is listed on the weapon it starts from, which its cost leaves out. Amplified weapons are left
        // out: they have several ways in and need a researched perk.
        val upgrades = HashMap<String, Map<String, Int>>()
        for ((o, from) in raws) if (from.t == "Weapon") for (u in o.rel("operations")) {
            if (u.str("kind") != "upgrade") continue
            val to = (u.arr("outputs")?.singleOrNull() as? JsonObject)?.let(itemId) ?: continue
            if (to == from.id || to.startsWith("amplified-")) continue
            qtyMap(u.arr("inputs"), itemId, known, drop)?.let { upgrades[to] = mapOf(from.id to 1) + it }
        }
        val items = raws.map { (o, base) ->
            val recipes = o.rel("recipes")
            // Research is a goal, not a craft. The same recipe at two benches is listed twice.
            val crafts = recipes.filter { it.str("station")?.contains("research", ignoreCase = true) != true }
            val rc = crafts.firstOrNull()?.let { qtyMap(it.arr("ingredients"), itemId, known, drop) } ?: upgrades[base.id]
                ?: if (recipes.isEmpty()) qtyMap(o.arr("components"), compId, known, drop) else null
            val ry = if (o.obj("relationships")?.arr("recycling") != null) qtyMap(o.obj("relationships")!!.arr("recycling"), itemId, known, drop)
                else qtyMap(o.arr("recycle_components"), compId, known, drop)
            val c = cByMf[base.id]
            if (rc == null) base.copy(ry = ry) else {
                val mfQ = (crafts.firstOrNull()?.num("outputQuantity") ?: o.num("craft_quantity") ?: o.num("craftQuantity") ?: o.num("yield"))
                val cq = c?.num("q")
                val q = Limits.qty(mfQ ?: cq ?: 1.0).coerceAtLeast(1)
                val cb = (c?.get("b") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { s -> Limits.validId(s) } }
                val inRaid = recipes.isEmpty() && o.rel("operations").any { it.str("kind") == "field-crafting" }
                val (b, bl) = if (inRaid) listOf(Types.IN_RAID) to 1 else if (cb != null) cb to (c.num("bl")?.toInt()?.coerceIn(1, Limits.MAX_BENCH_LEVEL) ?: 1)
                else parseBench(crafts.mapNotNull { it.str("station") }.joinToString(" or ").ifEmpty { o.str("workbench") })
                base.copy(rc = rc, ry = ry, q = q, b = b, bl = bl)
            }
        }

        // Goals.
        val goals = ArrayList<Goal>()
        fun communityGoals(key: String, group: String) {
            for (e in community.arr(key) ?: JsonArray(emptyList())) {
                val o = e as? JsonObject ?: continue
                val gid = o.str("id")?.lowercase()
                val n = o.str("n")?.let { Limits.name(it) }
                if (!Limits.validId(gid) || n.isNullOrEmpty()) { drop(); continue }
                val req = LinkedHashMap<String, Int>()
                for ((cid, q) in o.obj("req") ?: JsonObject(emptyMap())) {
                    val mf = matcher.match(cid, (cItems[cid] as? JsonObject)?.str("n"))
                    val qq = (q as? JsonPrimitive)?.doubleOrNull
                    if (mf == null || qq == null || qq < 0 || qq > Limits.MAX_QTY) { drop(); continue }
                    req.merge(mf, Limits.qty(qq), Int::plus)
                }
                if (req.isNotEmpty()) goals.add(Goal(gid!!, group, n, req))
            }
        }
        var stations: List<Station> = emptyList()
        var researchGoals: List<Goal> = emptyList()
        if (workshop != null) {
            val (wg, ws) = Workshop.toGoals(workshop, matcher, drop)
            goals += wg.filter { it.g != Groups.RESEARCH && it.g != Groups.OUTPOST }
            researchGoals = wg.filter { it.g == Groups.OUTPOST } + wg.filter { it.g == Groups.RESEARCH }
            stations = ws
        } else {
            communityGoals("hideout", Groups.WORKSHOP)
            communityGoals("projects", Groups.PROJECTS)
        }
        for (o in mfQuests) {
            val qid = o.str("id")?.lowercase()
            val n = o.str("name")?.let { Limits.name(it) }
            if (!Limits.validId(qid) || n.isNullOrEmpty()) { drop(); continue }
            val req = qtyMap(o.arr("required_items"), { it.str("item_id")?.lowercase() ?: it.obj("item")?.str("id")?.lowercase() }, known, drop) ?: continue
            val trader = o.str("trader_name")?.let { Limits.name(it) }?.takeIf { it.isNotEmpty() }
            goals.add(Goal("q_" + qid!!.take(78), Groups.QUESTS, if (trader != null) "$n ($trader)" else n, req))
        }
        goals += researchGoals

        val benches = LinkedHashMap<String, String>()
        for ((k, v) in community.obj("benches") ?: JsonObject(emptyMap())) {
            val nm = (v as? JsonPrimitive)?.content?.let { Limits.name(it) }
            if (Limits.validId(k) && !nm.isNullOrEmpty()) benches[k] = nm
        }
        for (st in stations) benches[st.id] = st.n
        val sha = community.str("sha")?.takeIf { Regex("^[0-9a-f]{40}$").matches(it) } ?: ""
        val rpById = HashMap<String, Int>()
        workshop?.rp?.forEach { (id, v) -> matcher.match(id, workshop.names[id])?.let { rpById[it] = v.coerceIn(0, 1_000_000) } }
        val withRp = items.map { if (rpById[it.id] != null) it.copy(rp = rpById.getValue(it.id)) else it }
        val data = GameData(withRp.sortedBy { it.n.lowercase() }, goals, benches, metaforgeAt, sha,
            stations = stations, workshopAt = workshop?.at ?: 0, workshopSource = workshop?.source ?: "", dv = GameData.CURRENT_VERSION)
        return data to BuildReport(items.size, goals.size, dropped, unmatched)
    }

    /** Re-validate a stored GameData file (bundled or cached) before use. */
    fun validate(d: GameData): GameData {
        val items = d.items.filter { Limits.validId(it.id) && it.n.isNotBlank() }.distinctBy { it.id }.map {
            it.copy(
                n = Limits.name(it.n), t = Limits.name(it.t), s = Limits.stack(it.s), v = Limits.value(it.v),
                q = it.q.coerceIn(1, Limits.MAX_QTY), bl = it.bl.coerceIn(1, Limits.MAX_BENCH_LEVEL),
                rc = it.rc?.filter { (k, v) -> Limits.validId(k) && v in 1..Limits.MAX_QTY }?.takeIf { m -> m.isNotEmpty() },
                ry = it.ry?.filter { (k, v) -> Limits.validId(k) && v in 1..Limits.MAX_QTY }?.takeIf { m -> m.isNotEmpty() },
                b = it.b.filter { b -> Limits.validId(b) },
                rp = it.rp.coerceIn(0, 1_000_000),
            )
        }
        val ids = items.map { it.id }.toSet()
        val clean = items.map { it.copy(rc = it.rc?.filterKeys { k -> k in ids }?.takeIf { m -> m.isNotEmpty() }, ry = it.ry?.filterKeys { k -> k in ids }?.takeIf { m -> m.isNotEmpty() }) }
        val goals = d.goals.filter { Limits.validId(it.id) }.map { g ->
            g.copy(
                n = Limits.name(g.n), g = Limits.name(g.g), req = g.req.filter { (k, v) -> k in ids && v in 1..Limits.MAX_QTY },
                pre = g.pre?.let { Limits.name(it).take(Workshop.MAX_TEXT) }?.takeIf { it.isNotBlank() },
                x = g.x.map { Limits.name(it).take(Workshop.MAX_TEXT) }.filter { it.isNotBlank() }.take(10),
                st = g.st?.takeIf { Limits.validId(it) }, lv = g.lv.coerceIn(0, Workshop.MAX_LEVELS),
                rp = g.rp.coerceIn(0, 1_000_000),
                k = if (g.g == Groups.FURNITURE) g.k?.let { Limits.name(it).take(20) } else g.k?.takeIf { it in setOf("blueprint", "design", "perk") },
                how = g.how?.filter { it in "SPRF" }?.take(4), item = g.item?.takeIf { it in ids },
            )
        }.filter { it.req.isNotEmpty() || it.x.isNotEmpty() }.distinctBy { it.id }
        val stations = d.stations.filter { Limits.validId(it.id) }.distinctBy { it.id }.map {
            it.copy(n = Limits.name(it.n), max = it.max.coerceIn(0, Workshop.MAX_LEVELS), note = it.note?.let { n -> Limits.name(n).take(Workshop.MAX_TEXT) })
        }
        return GameData(clean, goals, d.benches.filter { Limits.validId(it.key) }.mapValues { Limits.name(it.value) }, d.metaforgeAt, d.communitySha,
            stations, d.workshopAt.coerceAtLeast(0), Limits.name(d.workshopSource), d.dv.coerceAtLeast(0))
    }

    fun encode(d: GameData): String = json.encodeToString(GameData.serializer(), d)
    fun decode(s: String): GameData = validate(json.decodeFromString(GameData.serializer(), s))
}
