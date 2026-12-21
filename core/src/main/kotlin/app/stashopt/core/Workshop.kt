package app.stashopt.core

import kotlinx.serialization.json.*

/**
 * Workshop stations, Outpost rooms, projects and Research Station researches, with ARC Tracker ids.
 * The app bundles one copy (arctracker.json) and may update stations and projects from
 * ARC Tracker's public game data. Every value is checked before use.
 */
data class WsLevel(val l: Int, val req: Map<String, Int>, val pre: String?)
data class WsStation(val id: String, val n: String, val levels: List<WsLevel>, val note: String?)
data class WsGoal(val id: String, val n: String, val req: Map<String, Int>, val pre: String? = null, val x: List<String> = emptyList(), val rp: Int = 0, val k: String? = null, val l: Int = 0)
data class WsProject(val id: String, val n: String, val phases: List<WsGoal>)
/** One Outpost furniture piece: [how] letters S starter, P project, R research design, F found. */
data class WsFurniture(val id: String, val n: String, val kind: String, val how: String, val req: Map<String, Int>, val l: Int = 0, val rp: Int = 0)

data class WorkshopData(
    val stations: List<WsStation>,
    val outpost: List<WsGoal>,
    val projects: List<WsProject>,
    val research: List<WsGoal>,
    /** ARC Tracker item id to Research Points. */
    val rp: Map<String, Int>,
    /** ARC Tracker item id to English name, used to match ids to MetaForge items. */
    val names: Map<String, String>,
    val at: Long,
    val source: String,
    val furniture: List<WsFurniture> = emptyList(),
)

object Workshop {
    const val MAX_LEVELS = 10
    const val MAX_TEXT = 160

    private fun JsonElement?.o() = this as? JsonObject
    private fun JsonElement?.a() = this as? JsonArray
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.n(k: String) = (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }
    private fun text(s: String?) = s?.let { Limits.name(it).take(MAX_TEXT) }?.takeIf { it.isNotBlank() }

    /** English text from a plain string or a {en: …} object. */
    private fun en(e: JsonElement?): String? = when (e) {
        is JsonPrimitive -> if (e.isString) e.content else null
        is JsonObject -> e.s("en") ?: e.values.firstOrNull { it is JsonPrimitive && it.isString }?.let { (it as JsonPrimitive).content }
        else -> null
    }

    private fun qty(o: JsonObject?): Map<String, Int> {
        val m = LinkedHashMap<String, Int>()
        for ((k, v) in o ?: return m) {
            val q = (v as? JsonPrimitive)?.doubleOrNull ?: continue
            if (Limits.validId(k) && q.isFinite() && q > 0 && q <= Limits.MAX_QTY) m[k] = Limits.qty(q)
            if (m.size >= 50) break
        }
        return m
    }

    private fun strings(a: JsonArray?) = a?.mapNotNull { text((it as? JsonPrimitive)?.content) }?.take(10) ?: emptyList()

    /** Reads the bundled arctracker.json (the app's own format). */
    fun parseBundled(text: String): WorkshopData {
        val r = Json.parseToJsonElement(text).o() ?: throw IllegalArgumentException("not an object")
        fun goal(o: JsonObject, idKey: String = "id"): WsGoal? {
            val id = o.s(idKey)?.lowercase()
            val n = text(o.s("n"))
            if (!Limits.validId(id) || n == null) return null
            return WsGoal(id!!, n, qty(o["req"].o()), text(o.s("pre")), strings(o["x"].a()),
                (o.n("rp") ?: 0.0).coerceIn(0.0, 1_000_000.0).toInt(), o.s("k")?.takeIf { it in setOf("blueprint", "design", "perk") },
                (o.n("l") ?: 0.0).coerceIn(0.0, MAX_LEVELS.toDouble()).toInt())
        }
        val stations = r["stations"].a()?.mapNotNull { e ->
            val o = e.o() ?: return@mapNotNull null
            val id = o.s("id")?.lowercase(); val n = text(o.s("n"))
            if (!Limits.validId(id) || n == null) return@mapNotNull null
            val lv = o["levels"].a()?.mapNotNull { le ->
                val lo = le.o() ?: return@mapNotNull null
                val l = lo.n("l")?.toInt() ?: return@mapNotNull null
                if (l !in 1..MAX_LEVELS) null else WsLevel(l, qty(lo["req"].o()), text(lo.s("pre")))
            }?.distinctBy { it.l }?.sortedBy { it.l } ?: emptyList()
            WsStation(id!!, n, lv, text(o.s("note")))
        }?.take(30) ?: emptyList()
        val projects = r["projects"].a()?.mapNotNull { e ->
            val o = e.o() ?: return@mapNotNull null
            val id = o.s("id")?.lowercase(); val n = text(o.s("n"))
            if (!Limits.validId(id) || n == null) return@mapNotNull null
            val ph = o["phases"].a()?.mapIndexedNotNull { i, pe ->
                val po = pe.o() ?: return@mapIndexedNotNull null
                val pn = text(po.s("n")) ?: "Phase ${i + 1}"
                WsGoal("${id}_${i + 1}", pn, qty(po["req"].o()), null, strings(po["x"].a()))
            }?.take(MAX_LEVELS) ?: emptyList()
            WsProject(id!!, n, ph)
        }?.take(60) ?: emptyList()
        val names = r["names"].o()?.mapNotNull { (k, v) -> text((v as? JsonPrimitive)?.content)?.let { if (Limits.validId(k)) k to it else null } }?.toMap() ?: emptyMap()
        return WorkshopData(
            stations = stations,
            outpost = r["outpost"].a()?.mapNotNull { it.o()?.let { o -> goal(o) } }?.take(10) ?: emptyList(),
            projects = projects,
            research = r["research"].a()?.mapNotNull { it.o()?.let { o -> goal(o) } }?.take(400) ?: emptyList(),
            rp = qty(r["rp"].o()),
            names = names,
            at = r.n("at")?.toLong()?.coerceAtLeast(0) ?: 0,
            source = text(r.s("source")) ?: "ARC Tracker",
            furniture = r["furniture"].a()?.mapNotNull { e ->
                val o = e.o() ?: return@mapNotNull null
                val id = o.s("id")?.lowercase(); val n = text(o.s("n"))
                if (!Limits.validId(id) || n == null) return@mapNotNull null
                WsFurniture(id!!, n, text(o.s("k"))?.take(20) ?: "other", (o.s("how") ?: "").filter { it in "SPRF" }.take(4), qty(o["req"].o()),
                    (o.n("l") ?: 0.0).coerceIn(0.0, MAX_LEVELS.toDouble()).toInt(), (o.n("rp") ?: 0.0).coerceIn(0.0, 1_000_000.0).toInt())
            }?.take(300) ?: emptyList(),
        )
    }

    // ---- ARC Tracker public game data (/api/hideout, /api/projects) ----
    // The response layout isn't documented, so this accepts the common shapes and returns null when
    // it can't read enough. The caller then keeps the bundled data.

    private fun list(root: JsonElement): List<JsonObject> {
        val arr = root.a() ?: root.o()?.let { o -> (o["data"] ?: o["modules"] ?: o["hideout"] ?: o["projects"] ?: o["items"]).let { d -> d.a() ?: d.o()?.let { (it["modules"] ?: it["projects"] ?: it["items"]).a() } } }
        return arr?.mapNotNull { it.o() }?.take(200) ?: emptyList()
    }

    private fun reqList(o: JsonObject): Map<String, Int>? {
        val arr = (o["requirementItemIds"] ?: o["requirements"] ?: o["requiredItems"] ?: o["items"] ?: o["cost"]).a() ?: return null
        val m = LinkedHashMap<String, Int>()
        for (e in arr.take(50)) {
            val r = e.o() ?: continue
            val id = (r.s("itemId") ?: r.s("item_id") ?: r.s("id") ?: r["item"].o()?.s("id"))?.lowercase() ?: continue
            val q = r.n("quantity") ?: r.n("amount") ?: r.n("count") ?: continue
            if (Limits.validId(id) && q.isFinite() && q > 0 && q <= Limits.MAX_QTY) m.merge(id, Limits.qty(q), Int::plus)
        }
        return m
    }

    /** Station levels from /api/hideout, or null if the answer can't be read. */
    fun parseHideout(text: String): List<WsStation>? = try {
        val out = list(Json.parseToJsonElement(text)).mapNotNull { o ->
            val id = o.s("id")?.lowercase() ?: return@mapNotNull null
            if (!Limits.validId(id)) return@mapNotNull null
            val n = text(en(o["name"])) ?: return@mapNotNull null
            val lv = o["levels"].a()?.mapIndexedNotNull { i, le ->
                val lo = le.o() ?: return@mapIndexedNotNull null
                val l = lo.n("level")?.toInt() ?: (i + 1)
                val req = reqList(lo) ?: return@mapIndexedNotNull null
                if (l !in 1..MAX_LEVELS) null else WsLevel(l, req, null)
            }?.distinctBy { it.l }?.sortedBy { it.l } ?: return@mapNotNull null
            WsStation(id, n, lv, null)
        }
        out.takeIf { it.size >= 5 && it.sumOf { s -> s.levels.size } >= 15 }
    } catch (e: Exception) { null }

    /** Projects from /api/projects, or null if the answer can't be read. Switched-off projects are left out. */
    fun parseProjects(text: String): List<WsProject>? = try {
        val out = list(Json.parseToJsonElement(text)).mapNotNull { o ->
            if ((o["disabled"] as? JsonPrimitive)?.booleanOrNull == true || (o["history"] as? JsonPrimitive)?.booleanOrNull == true) return@mapNotNull null
            val id = o.s("id")?.lowercase() ?: return@mapNotNull null
            if (!Limits.validId(id)) return@mapNotNull null
            val n = text(en(o["name"])) ?: return@mapNotNull null
            val ph = o["phases"].a()?.mapIndexedNotNull { i, pe ->
                val po = pe.o() ?: return@mapIndexedNotNull null
                WsGoal("${id}_${i + 1}", text(en(po["name"])) ?: "Phase ${i + 1}", reqList(po) ?: emptyMap())
            }?.take(MAX_LEVELS) ?: return@mapNotNull null
            WsProject(id, n, ph)
        }
        out.takeIf { it.size >= 3 }
    } catch (e: Exception) { null }

    /**
     * Newer costs from ARC Tracker over the bundled copy. A station or project keeps its bundled
     * text (prerequisites, non-item steps) where the update has none. Stations or projects
     * the update leaves out are kept.
     */
    fun merge(base: WorkshopData, hideout: List<WsStation>?, projects: List<WsProject>?, at: Long): WorkshopData {
        val st = if (hideout == null) base.stations else {
            val byId = hideout.associateBy { it.id }
            val merged = base.stations.map { b ->
                val u = byId[b.id] ?: return@map b
                val pre = b.levels.associate { it.l to it.pre }
                b.copy(levels = u.levels.map { it.copy(pre = pre[it.l]) })
            }
            merged + hideout.filter { h -> base.stations.none { it.id == h.id } && h.levels.isNotEmpty() }
        }
        val pr = if (projects == null) base.projects else {
            val bById = base.projects.associateBy { it.id }
            projects.map { u ->
                val b = bById[u.id]
                u.copy(phases = u.phases.mapIndexed { i, ph -> val bp = b?.phases?.getOrNull(i); ph.copy(x = bp?.x ?: emptyList(), n = ph.n) })
            }.filter { p -> p.phases.any { it.req.isNotEmpty() || it.x.isNotEmpty() } }
        }
        return base.copy(stations = st, projects = pr, at = if (hideout != null || projects != null) at else base.at)
    }

    /**
     * The player's station levels from ARC Tracker's /api/v2/user/hideout. Accepts a list of
     * {id|moduleId|module, level|currentLevel} or a map of id to level. Only known stations and
     * levels within range are kept; null if nothing could be read.
     */
    fun parseUserHideout(text: String, stations: List<Station>): Map<String, Int>? = try {
        val root = Json.parseToJsonElement(text)
        val known = stations.associateBy { it.id }
        val out = HashMap<String, Int>()
        fun put(id: String?, lv: Double?) {
            val st = known[id?.lowercase() ?: return] ?: return
            val l = lv?.takeIf { it.isFinite() }?.toInt() ?: return
            if (l in 0..maxOf(st.max, 1)) out[st.id] = l
        }
        val data = root.o()?.let { it["data"] ?: it["hideout"] ?: it["modules"] } ?: root
        val inner = data.o()?.let { it["modules"] ?: it["hideout"] } ?: data
        when (inner) {
            is JsonArray -> for (e in inner.take(100)) {
                val o = e.o() ?: continue
                val id = o.s("moduleId") ?: o.s("module_id") ?: o.s("id") ?: o["module"].o()?.s("id") ?: o.s("module")
                put(id, o.n("currentLevel") ?: o.n("current_level") ?: o.n("level"))
            }
            is JsonObject -> for ((k, v) in inner.entries.take(100)) {
                val lv = (v as? JsonPrimitive)?.doubleOrNull ?: v.o()?.let { it.n("currentLevel") ?: it.n("level") }
                put(k, lv)
            }
            else -> {}
        }
        out.takeIf { it.isNotEmpty() }
    } catch (e: Exception) { null }

    /** One module's level from /api/v2/user/hideout (e.g. "stash", which isn't a crafting station), or null. */
    fun userModuleLevel(text: String, module: String): Int? = try {
        val root = Json.parseToJsonElement(text)
        val data = root.o()?.let { it["data"] ?: it["hideout"] ?: it["modules"] } ?: root
        val inner = data.o()?.let { it["modules"] ?: it["hideout"] } ?: data
        when (inner) {
            is JsonArray -> inner.take(100).firstNotNullOfOrNull { e ->
                val o = e.o() ?: return@firstNotNullOfOrNull null
                val id = o.s("moduleId") ?: o.s("module_id") ?: o.s("id") ?: o["module"].o()?.s("id") ?: o.s("module")
                if (id?.lowercase() == module) (o.n("currentLevel") ?: o.n("current_level") ?: o.n("level"))?.toInt() else null
            }
            is JsonObject -> inner[module]?.let { v -> ((v as? JsonPrimitive)?.doubleOrNull ?: v.o()?.let { it.n("currentLevel") ?: it.n("level") })?.toInt() }
            else -> null
        }?.takeIf { it in 0..StashSize.MAX_LEVEL }
    } catch (e: Exception) { null }

    /** Turns workshop data into goals and stations with MetaForge item ids. */
    fun toGoals(w: WorkshopData, matcher: Matcher, drop: () -> Unit): Pair<List<Goal>, List<Station>> {
        fun map(req: Map<String, Int>): Map<String, Int> {
            val m = LinkedHashMap<String, Int>()
            for ((id, q) in req) {
                val mf = matcher.match(id, w.names[id])
                if (mf == null) drop() else m.merge(mf, q, Int::plus)
            }
            return m
        }
        val goals = ArrayList<Goal>()
        val stations = ArrayList<Station>()
        for (s in w.stations) {
            stations.add(Station(s.id, s.n, s.levels.maxOfOrNull { it.l } ?: 0, s.note))
            for (l in s.levels) {
                val req = map(l.req)
                if (req.isEmpty()) continue
                goals.add(Goal("h_${s.id}_${l.l}".take(80), Groups.WORKSHOP, "${s.n} level ${l.l}", req, l.pre, st = s.id, lv = l.l))
            }
        }
        for (o in w.outpost) goals.add(Goal("o_${o.id}".take(80), Groups.OUTPOST, o.n, map(o.req), o.pre, o.x))
        for (p in w.projects) p.phases.forEachIndexed { i, ph ->
            goals.add(Goal("p_${p.id}_${i + 1}".take(80), Groups.PROJECTS, "${p.n}, phase ${i + 1}: ${ph.n}", map(ph.req), null, ph.x))
        }
        for (r in w.research) goals.add(Goal("r_${r.id}".take(80), Groups.RESEARCH, r.n, map(r.req), "Research Station level ${r.l}", r.x, rp = r.rp, k = r.k, lv = r.l))
        goals += furnitureGoals(w, matcher, drop)
        return goals to stations
    }

    /** Outpost furniture as goals (f_<id>): crafting materials, how it is unlocked, and its MetaForge item for the icon. */
    fun furnitureGoals(w: WorkshopData, matcher: Matcher, drop: () -> Unit = {}): List<Goal> = w.furniture.map { f ->
        val req = LinkedHashMap<String, Int>()
        for ((id, q) in f.req) { val mf = matcher.match(id, w.names[id]); if (mf == null) drop() else req.merge(mf, q, Int::plus) }
        val item = matcher.match(f.id, f.n)
        Goal("f_${f.id}".take(80), Groups.FURNITURE, matcher.nameOf(item) ?: f.n, req, unlockText(f), k = f.kind, how = f.how, rp = f.rp, lv = f.l, item = item)
    }

    fun unlockText(f: WsFurniture): String = listOfNotNull(
        "Starter piece".takeIf { 'S' in f.how },
        "Outpost project".takeIf { 'P' in f.how },
        "Design: Research Station level ${f.l}, ${f.rp} points".takeIf { 'R' in f.how },
        "Design found in raids".takeIf { 'F' in f.how },
    ).joinToString(" · ")
}
