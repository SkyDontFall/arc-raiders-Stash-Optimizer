package app.stashopt.core

import kotlinx.serialization.json.*

data class StashEntry(val id: String?, val name: String?, val type: String?, val qty: Int)
/** [used] is how many slots ARC Tracker says are in use (its own count), when it says. */
data class StashPage(val entries: List<StashEntry>, val capacity: Int?, val hasMore: Boolean, val skippedResearch: Int, val used: Int? = null)

/**
 * Lenient reader for ARC Tracker's GET /api/v2/user/stash. The docs only say the envelope is
 * { data, meta } with data.items, so every field is optional and several spellings are tried.
 */
object ArcTrackerParser {
    private fun JsonObject.str(vararg ks: String): String? = ks.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content }
    private fun JsonObject.num(vararg ks: String): Double? = ks.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: (if (it.isString) it.content.toDoubleOrNull() else null) } }
    private fun JsonObject.bool(vararg ks: String): Boolean? = ks.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.booleanOrNull }
    private fun JsonObject.obj(k: String) = this[k] as? JsonObject

    fun parse(body: String, page: Int, perPage: Int): StashPage {
        val root = Json.parseToJsonElement(body) as? JsonObject ?: return StashPage(emptyList(), null, false, 0)
        val data = root["data"]
        val dataObj = data as? JsonObject
        val items: JsonArray = (data as? JsonArray) ?: (dataObj?.get("items") as? JsonArray) ?: (dataObj?.get("stash") as? JsonArray) ?: JsonArray(emptyList())
        var skipped = 0
        val entries = items.take(5000).mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val inner = o.obj("item")
            val type = o.str("type", "item_type", "itemType") ?: inner?.str("type", "item_type")
            if (type.equals("Research", ignoreCase = true)) { skipped++; return@mapNotNull null }
            val id = (o.str("id", "itemId", "item_id") ?: inner?.str("id"))?.lowercase()?.takeIf { Limits.validId(it) }
            val name = (o.str("name", "itemName") ?: inner?.str("name"))?.let { Limits.name(it) }?.takeIf { it.isNotEmpty() }
            val q = o.num("quantity", "count", "qty", "amount", "total")
            if (id == null && name == null) null else StashEntry(id, name, type?.let { Limits.name(it) }, Limits.qty(q ?: 1.0))
        }
        val meta = root["meta"] as? JsonObject
        val totals = dataObj?.obj("totals") ?: root.obj("totals") ?: meta?.obj("totals")
        val stashObj = dataObj?.obj("stash")
        val capRaw = dataObj?.num("capacity", "stashSize", "stash_size", "slots", "maxSlots")
            ?: totals?.num("capacity", "slots", "maxSlots", "max_slots") ?: stashObj?.num("capacity") ?: meta?.num("capacity")
        val capacity = capRaw?.takeIf { it.isFinite() && it >= 1 }?.let { Limits.slots(it) }
        val usedRaw = totals?.num("stacks", "usedSlots", "used_slots", "used", "slotsUsed")
            ?: dataObj?.num("usedSlots", "used_slots", "slotsUsed") ?: stashObj?.num("used", "usedSlots", "stacks")
            ?: meta?.num("usedSlots", "used_slots")
        val used = usedRaw?.takeIf { it.isFinite() && it >= 0 }?.let { kotlin.math.floor(it).toInt().coerceAtMost(Limits.MAX_SLOTS * 3) }
        val pag = dataObj?.obj("pagination") ?: meta?.obj("pagination") ?: meta
        val hasNext = pag?.bool("hasNextPage", "has_more", "hasMore")
            ?: pag?.num("totalPages", "total_pages", "last_page")?.let { page < it }
            ?: (items.size >= perPage)
        return StashPage(entries, capacity, hasNext && items.isNotEmpty(), skipped, used)
    }
}
