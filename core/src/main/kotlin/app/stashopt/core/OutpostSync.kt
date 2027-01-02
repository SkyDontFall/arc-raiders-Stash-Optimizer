package app.stashopt.core

import kotlinx.serialization.json.*

/** What an ARC Tracker Outpost layout says: furniture counts, station levels, rooms and worth. */
data class OutpostLayout(
    /** Furniture goal id (f_<itemId>) to how many stand in the Outpost. */
    val furniture: Map<String, Int>,
    /** Station id (as in GameData.stations) to its level. */
    val stations: Map<String, Int>,
    /** Room ids installed, base room included (base_room, timeless_room...). */
    val rooms: List<String>,
    val worth: Long?,
    val tier: String?,
    /** Furniture pieces placed, all kinds (also ones the app's catalogue doesn't list). */
    val pieces: Int,
    /** Items on display in furniture (decorations), counted by item. */
    val displayed: Int,
    /** ARC Tracker item id to how many stand on display in the Outpost (shelves, cabinets, racks). */
    val decorations: Map<String, Int> = emptyMap(),
)

/** Header numbers for the Outpost tab, kept from the last Outpost sync. */
@kotlinx.serialization.Serializable
data class OutpostStats(val rooms: Int = 0, val furniture: Int = 0, val stations: Int = 0, val worth: Long = 0, val tier: String = "", val at: Long = 0)

/**
 * Reads ARC Tracker Outpost layouts. Two undocumented sources share one shape: the website's own
 * `GET /api/me/outpost` (user auth) and public `GET /api/v1/outposts/{code}`:
 * data.layout.rooms[].placements[] with kind room|station|furniture, itemId, level, decorations[];
 * data.roomIds, data.stats, data.worth, data.tier. Everything is optional and read leniently.
 */
object OutpostSync {
    /** An Outpost share code: 8 letters and digits. Lowercase and spaces are forgiven. */
    fun code(text: String): String? = text.trim().substringAfterLast('/').uppercase().filter { it.isLetterOrDigit() }.takeIf { it.length in 6..12 }

    private fun JsonElement?.o() = this as? JsonObject
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
    private fun JsonObject.n(k: String) = (this[k] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }

    /** The object holding "layout" (or the layout itself), searched a few levels down. */
    private fun findOutpost(e: JsonElement?, depth: Int = 0): JsonObject? {
        val o = e.o() ?: return null
        if (o["layout"] is JsonObject || o["rooms"] is JsonArray) return o
        if (depth > 3) return null
        for (k in listOf("data", "outpost", "share", "result")) findOutpost(o[k], depth + 1)?.let { return it }
        return null
    }

    fun parse(body: String, goals: List<Goal>, stations: List<Station>): OutpostLayout? = try {
        val root = findOutpost(Json.parseToJsonElement(body)) ?: return null
        val layout = root["layout"].o() ?: root
        val furnIds = goals.filter { it.g == Groups.FURNITURE }.map { it.id }.toSet()
        val stationIds = stations.associateBy { it.id }
        val stationNames = stations.associateBy { Matcher.norm(it.n) }
        val furn = LinkedHashMap<String, Int>()
        val st = LinkedHashMap<String, Int>()
        val rooms = ArrayList<String>()
        var pieces = 0; var displayed = 0
        val decos = LinkedHashMap<String, Int>()
        for (r in (layout["rooms"] as? JsonArray).orEmpty().take(20)) {
            val ro = r.o() ?: continue
            ro.s("roomId")?.let { rooms += it }
            for (p in (ro["placements"] as? JsonArray).orEmpty().take(1000)) {
                val po = p.o() ?: continue
                val id = po.s("itemId")?.lowercase() ?: continue
                when (po.s("kind")?.lowercase()) {
                    "furniture" -> {
                        pieces++
                        val g = "f_$id"
                        if (g in furnIds) furn[g] = (furn[g] ?: 0) + 1
                        for (dct in (po["decorations"] as? JsonArray).orEmpty().take(200)) {
                            val n = (dct.o()?.n("amount") ?: 1L).toInt().coerceIn(0, 10_000)
                            displayed += n
                            dct.o()?.s("itemId")?.lowercase()?.let { decos[it] = (decos[it] ?: 0) + n }
                        }
                    }
                    "station" -> {
                        val s = stationIds[id] ?: stationNames[Matcher.norm(id.replace('_', ' '))] ?: continue
                        val lv = po.n("level")?.toInt() ?: continue
                        if (lv in 0..maxOf(s.max, 1)) st[s.id] = maxOf(st[s.id] ?: 0, lv)
                    }
                    "room" -> if (id !in rooms) rooms += id
                }
            }
        }
        (root["roomIds"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.let { ids -> for (i in ids) if (i !in rooms) rooms += i }
        if (rooms.isEmpty() && furn.isEmpty() && st.isEmpty()) null
        else OutpostLayout(furn.mapValues { it.value.coerceAtMost(50) }, st, rooms.distinct().take(10),
            root.n("worth") ?: root["worthParts"].o()?.n("total"), root.s("tier"),
            root["stats"].o()?.n("furniture")?.toInt() ?: pieces, displayed, decos)
    } catch (e: Exception) { null }

    /** Items on display, matched to game item ids: what the Outpost holds outside the stash. */
    fun displayed(l: OutpostLayout, matcher: Matcher): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for ((id, n) in l.decorations) matcher.match(id, null, byWords = false)?.let { out[it] = Limits.qty((out[it] ?: 0).toLong() + n) }
        return out
    }

    /** Takes over what is on display. Nothing on display counts too, as long as the layout lists furniture. */
    fun withDisplayed(s: AppState, l: OutpostLayout, matcher: Matcher): AppState =
        if (l.decorations.isEmpty() && l.furniture.isEmpty()) s else s.copy(out = displayed(l, matcher))

    /** Outpost room goals (o_outpost_room_N) done for [rooms] installed, the base room counting as the first. */
    fun roomsDone(rooms: Int, goals: List<Goal>): Set<String> =
        goals.filter { g -> g.g == Groups.OUTPOST && g.id.substringAfterLast('_').toIntOrNull()?.let { it <= rooms } == true }.map { it.id }.toSet()

    /**
     * Owned furniture after a sync. A piece's count follows the layout only when it differs from
     * what the previous sync said, so a count set by hand stays until the Outpost itself changes.
     */
    fun owned(s: AppState, synced: Map<String, Int>): AppState {
        var out = s
        for (id in (synced.keys + s.furnSynced.keys)) {
            val now = synced[id] ?: 0
            if (now == (s.furnSynced[id] ?: -1)) continue
            out = withOwnedQty(out, id, now, null)
        }
        return out.copy(furnSynced = synced)
    }

    /** Marks the starter pieces as owned (one each). A piece the user already has keeps its count. */
    fun withStarters(s: AppState, goals: List<Goal>): AppState =
        goals.filter { it.g == Groups.FURNITURE && it.how?.contains('S') == true && it.id !in s.owned }
            .fold(s) { a, g -> withOwnedQty(a, g.id, 1, g.item) }

    /**
     * Sets how many of furniture goal [id] the user owns. Owned storage pieces with a known size go
     * into the storage plan, one entry per piece. [item] is the goal's item id, when known.
     */
    fun withOwnedQty(s: AppState, id: String, n: Int, item: String?): AppState {
        val q = n.coerceIn(0, 50)
        val uid = (item ?: id.removePrefix("f_")).replace('-', '_')
        val known = FurnitureCatalog.pieces.firstOrNull { it.uid == uid }
        val furn = if (known == null) s.furn else {
            val base = known.uid + "_own"
            s.furn.filterNot { it.uid == base || it.uid.startsWith(base + "_") } + (0 until q).map { i -> known.copy(uid = if (i == 0) base else base + "_" + (i + 1)) }
        }
        val st = if (q > 0) GoalStates.set(s, id, GoalState.NONE) else s
        return st.copy(owned = if (q > 0) s.owned + id else s.owned - id, ownedQty = if (q > 1) s.ownedQty + (id to q) else s.ownedQty - id, furn = furn)
    }
}
