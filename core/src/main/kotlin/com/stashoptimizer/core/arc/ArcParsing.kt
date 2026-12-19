package com.stashoptimizer.core.arc

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.OffsetDateTime

/** One stack line from ARC Tracker's stash. */
data class ArcStashEntry(
    val id: String?,
    val name: String?,
    val type: String?,
    val qty: Int,
    val value: Int?,
    val stackSize: Int?,
)

data class ArcStashPage(
    val entries: List<ArcStashEntry>,
    val capacity: Int?,
    /** When the ARC Tracker app last read the stash from the game, epoch millis. */
    val readFromGameAt: Long?,
    val hasMore: Boolean?,
)

/**
 * Lenient reader for ARC Tracker's v2 stash response (the only ARC Tracker endpoint the app calls). The docs only fix the { data, meta } envelope, so every
 * field is looked up under several likely names; anything unrecognised is skipped rather than failing.
 * The Debug screen shows the raw replies so these names can be checked against the real thing.
 */
object ArcParsing {
    private val LIST_KEYS = listOf("items", "stash", "data", "inventory", "results", "entries", "list")
    private val ID_KEYS = listOf("id", "itemId", "item_id", "slug", "gameId", "game_id", "key")
    private val QTY_KEYS = listOf("quantity", "count", "qty", "amount", "stackCount", "stack_count", "total")
    private val CAPACITY_KEYS = listOf("capacity", "stashSize", "stash_size", "maxSlots", "max_slots", "totalSlots", "total_slots", "slotCount", "slot_count", "slots")
    private val TIME_KEYS = listOf("readFromGameAt", "readAt", "read_at", "lastReadAt", "updatedAt", "updated_at", "lastUpdated", "last_updated", "syncedAt", "synced_at", "lastSyncedAt", "lastSync", "capturedAt", "scannedAt", "timestamp")

    fun data(root: JsonElement): JsonElement = (root as? JsonObject)?.get("data")?.takeIf { it !is JsonNull } ?: root

    /** The first list of objects in a reply: the data itself or under a common key, searched a few levels deep. */
    fun findList(el: JsonElement?, depth: Int = 0): JsonArray? {
        if (el is JsonArray) return el
        val o = el as? JsonObject ?: return null
        if (depth > 3) return null
        for (k in LIST_KEYS) findList(o[k], depth + 1)?.let { return it }
        for ((_, v) in o) if (v is JsonArray && v.firstOrNull() is JsonObject) return v
        return null
    }

    fun stashPage(root: JsonElement): ArcStashPage {
        val d = data(root)
        val entries = findList(d).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val inner = (o["item"] as? JsonObject) // some APIs nest the item
            val id = o.firstString(ID_KEYS.filter { it != "id" || inner == null }) ?: inner?.firstString(ID_KEYS)
            val name = name(o["name"]) ?: name(o["itemName"]) ?: inner?.let { name(it["name"]) }
            val type = o.firstString(listOf("type", "itemType", "item_type", "category")) ?: inner?.firstString(listOf("type", "category"))
            if (type.equals("Research", ignoreCase = true)) return@mapNotNull null
            if (id == null && name == null) return@mapNotNull null
            val qty = o.firstInt(QTY_KEYS) ?: 1
            ArcStashEntry(
                id = id,
                name = name,
                type = type,
                qty = qty,
                value = o.firstInt(listOf("value", "price", "sellPrice")) ?: inner?.firstInt(listOf("value")),
                stackSize = o.firstInt(listOf("stackSize", "stack_size", "maxStack")) ?: inner?.firstInt(listOf("stackSize", "stack_size")),
            )
        }
        val root2 = root as? JsonObject
        val meta = root2?.get("meta") as? JsonObject
        val capacity = deepInt(d, CAPACITY_KEYS)
        val time = deepTime(d) ?: meta?.let { deepTime(it) }
        val hasMore = listOfNotNull(d as? JsonObject, meta).firstNotNullOfOrNull { pagination(it) }
        return ArcStashPage(entries, capacity, time, hasMore)
    }

    private fun pagination(o: JsonObject): Boolean? {
        val p = (o["pagination"] as? JsonObject) ?: o
        p.firstBool(listOf("hasMore", "has_more", "hasNext", "has_next"))?.let { return it }
        val page = p.firstInt(listOf("page", "currentPage", "current_page"))
        val total = p.firstInt(listOf("totalPages", "total_pages", "pages", "lastPage", "last_page"))
        if (page != null && total != null) return page < total
        return null
    }

    private fun deepInt(el: JsonElement?, keys: List<String>, depth: Int = 0): Int? {
        val o = el as? JsonObject ?: return null
        o.firstInt(keys)?.let { return it }
        if (depth >= 2) return null
        for ((_, v) in o) if (v is JsonObject) deepInt(v, keys, depth + 1)?.let { return it }
        return null
    }

    private fun deepTime(el: JsonElement?, depth: Int = 0): Long? {
        val o = el as? JsonObject ?: return null
        for (k in TIME_KEYS) parseTime(o[k])?.let { return it }
        if (depth >= 2) return null
        for ((_, v) in o) if (v is JsonObject) deepTime(v, depth + 1)?.let { return it }
        return null
    }

    fun parseTime(el: JsonElement?): Long? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        p.longOrNull?.let { n -> return if (n < 100_000_000_000L) n * 1000 else n } // seconds or millis
        val s = p.content
        return runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
    }

    private fun name(el: JsonElement?): String? = when (el) {
        is JsonObject -> (el["en"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
        is JsonPrimitive -> el.takeIf { it !is JsonNull }?.content
        else -> null
    }?.takeIf { it.isNotBlank() }

    private fun JsonObject.firstString(keys: List<String>): String? = keys.firstNotNullOfOrNull { k ->
        (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.firstInt(keys: List<String>): Int? = keys.firstNotNullOfOrNull { k ->
        (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString || (it.isString && it.content.toDoubleOrNull() != null) }
            ?.content?.toDoubleOrNull()?.toInt()
    }

    private fun JsonObject.firstBool(keys: List<String>): Boolean? = keys.firstNotNullOfOrNull { k ->
        (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.booleanOrNull
    }

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}
