package app.stashopt.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

data class StashEntry(val id: String?, val name: String?, val type: String?, val qty: Int)
/** ARC Tracker's overflow list split up: perk goals it shows as researched, and real items (one stack each). */
data class OverflowSplit(val perks: Set<String>, val real: List<StashEntry>)
/** [used] is how many slots ARC Tracker says are in use (its own count), when it says. */
data class StashPage(
    val entries: List<StashEntry>, val capacity: Int?, val hasMore: Boolean, val skippedResearch: Int, val used: Int? = null,
    /** Ids of Research-type entries: perks the player has researched (they take no slot). */
    val research: List<String> = emptyList(),
    /** Stacks in overflow, when ARC Tracker gives a count. */
    val overflow: Int? = null,
    /** What ARC Tracker lists under overflow (2.3: researched weapon perks show up here), null when it sends no list. */
    val overflowEntries: List<StashEntry>? = null,
)

/**
 * Lenient reader for ARC Tracker's GET /api/v2/user/stash. The docs only say the envelope is
 * { data, meta } with data.items, so every field is optional and several spellings are tried.
 * Only the item list itself must be there: without one, a sync would empty the saved stash.
 */
object ArcTrackerParser {
    /** Perk research ids from the stash (compact_combustion_charges) -> their Research goal ids (r_compact-combustion-charges). */
    fun perkGoals(research: Collection<String>, d: GameData): Set<String> =
        research.map { "r_" + it.replace('_', '-') }.filter { d.goalById[it]?.k == "perk" }.toSet()

    /**
     * ARC Tracker's overflow list mixes researched perks (no slot, live check 2026-12-21: all 15 were
     * perks) with real items. Returns the perk goals it marks researched and the real items (2.4: kept,
     * not just counted; each entry is one stack). Real overflow items are read-only: see [Overflow].
     */
    fun splitOverflow(entries: List<StashEntry>, d: GameData): OverflowSplit {
        val perks = HashSet<String>(); val real = ArrayList<StashEntry>()
        for (e in entries) {
            val g = e.id?.let { perkGoals(listOf(it), d) }.orEmpty()
            if (g.isNotEmpty()) perks += g
            else if (e.type.equals("Research", ignoreCase = true)) Unit
            else real += e
        }
        return OverflowSplit(perks, real)
    }

    private fun JsonObject.str(vararg ks: String): String? = ks.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content }
    private fun JsonObject.num(vararg ks: String): Double? = ks.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: (if (it.isString) it.content.toDoubleOrNull() else null) } }
    private fun JsonObject.bool(vararg ks: String): Boolean? = ks.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.booleanOrNull }
    private fun JsonObject.obj(k: String) = this[k] as? JsonObject

    fun parse(body: String, page: Int, perPage: Int): StashPage {
        val root = Json.parseToJsonElement(body) as? JsonObject ?: throw SerializationException("No stash in the answer")
        val data = root["data"]
        val dataObj = data as? JsonObject
        val items: JsonArray = (data as? JsonArray) ?: (dataObj?.get("items") as? JsonArray) ?: (dataObj?.get("stash") as? JsonArray)
            ?: throw SerializationException("No item list in the answer")
        var skipped = 0
        val research = ArrayList<String>()
        val entries = items.take(5000).mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val inner = o.obj("item")
            val type = o.str("type", "item_type", "itemType") ?: inner?.str("type", "item_type")
            if (type.equals("Research", ignoreCase = true)) {
                skipped++
                (o.str("id", "itemId", "item_id") ?: inner?.str("id"))?.lowercase()?.takeIf { Limits.validId(it) }?.let { research += it }
                return@mapNotNull null
            }
            val id = (o.str("id", "itemId", "item_id") ?: inner?.str("id"))?.lowercase()?.takeIf { Limits.validId(it) }
            val name = (o.str("name", "itemName") ?: inner?.str("name"))?.let { Limits.name(it) }?.takeIf { it.isNotEmpty() }
            val q = o.num("quantity", "count", "qty", "amount", "total")
            if (id == null && name == null) null else StashEntry(id, name, type?.let { Limits.name(it) }, Limits.qty(q ?: 1.0))
        }
        if (items.isNotEmpty() && entries.isEmpty() && skipped == 0) throw SerializationException("No readable item in the answer")
        val meta = root["meta"] as? JsonObject
        val totals = dataObj?.obj("totals") ?: root.obj("totals") ?: meta?.obj("totals")
        val stashObj = dataObj?.obj("stash")
        // ARC Tracker (live, 2026-12-21): "slots": {"used": 372, "max": 388}.
        val slotsObj = dataObj?.obj("slots")
        val capRaw = slotsObj?.num("max", "capacity", "total") ?: dataObj?.num("capacity", "stashSize", "stash_size", "slots", "maxSlots")
            ?: totals?.num("capacity", "slots", "maxSlots", "max_slots") ?: stashObj?.num("capacity") ?: meta?.num("capacity")
        val capacity = capRaw?.takeIf { it.isFinite() && it >= 1 }?.let { Limits.slots(it) }
        val usedRaw = slotsObj?.num("used", "inUse") ?: totals?.num("stacks", "usedSlots", "used_slots", "used", "slotsUsed")
            ?: dataObj?.num("usedSlots", "used_slots", "slotsUsed") ?: stashObj?.num("used", "usedSlots", "stacks")
            ?: meta?.num("usedSlots", "used_slots")
        val used = usedRaw?.takeIf { it.isFinite() && it >= 0 }?.let { kotlin.math.floor(it).toInt().coerceAtMost(Limits.MAX_SLOTS * 3) }
        val overflow = (totals?.num("overflow", "overflowStacks", "overflow_stacks", "stacksInOverflow")
            ?: dataObj?.num("overflow", "overflowStacks", "overflow_stacks") ?: stashObj?.num("overflow", "overflowStacks"))
            ?.takeIf { it.isFinite() && it >= 0 }?.let { kotlin.math.floor(it).toInt().coerceAtMost(Limits.MAX_SLOTS) }
        val pag = dataObj?.obj("pagination") ?: meta?.obj("pagination") ?: meta
        val hasNext = pag?.bool("hasNextPage", "has_more", "hasMore")
            ?: pag?.num("totalPages", "total_pages", "last_page")?.let { page < it }
            ?: (items.size >= perPage)
        val overflowList = (dataObj?.get("overflow") as? JsonArray)?.take(500)?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.str("id", "itemId", "item_id")?.lowercase()?.takeIf { Limits.validId(it) }
            val name = o.str("name", "itemName")?.let { Limits.name(it) }?.takeIf { it.isNotEmpty() }
            if (id == null && name == null) null else StashEntry(id, name, o.str("type", "item_type", "itemType")?.let { Limits.name(it) }, Limits.qty(o.num("quantity", "count", "qty") ?: 1.0))
        }
        return StashPage(entries, capacity, hasNext && items.isNotEmpty(), skipped, used, research, overflow, overflowList)
    }
}
