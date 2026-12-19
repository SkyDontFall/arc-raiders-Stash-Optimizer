package com.stashoptimizer.core.arc

import com.stashoptimizer.core.plan.QuestState
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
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

data class ArcProject(val id: String, val phasesDone: Int, val contributed: Map<String, Int>)

/**
 * Lenient readers for ARC Tracker's v2 REST responses. The docs only fix the { data, meta } envelope, so every
 * field is looked up under several likely names; anything unrecognised is skipped rather than failing.
 * The Debug screen shows the raw replies so these names can be checked against the real thing.
 */
object ArcParsing {
    private val LIST_KEYS = listOf("items", "stash", "data", "inventory", "results", "entries", "modules", "hideout", "quests", "projects", "list")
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

    /** Workshop module id to current level. Accepts a list of modules or an object of id -> level. */
    fun hideoutLevels(root: JsonElement): Map<String, Int> {
        val d = data(root)
        val list = findList(d)
        if (list != null) {
            return list.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val id = o.firstString(listOf("id", "moduleId", "module_id", "module", "slug", "hideoutId", "key")) ?: return@mapNotNull null
                val level = o.firstInt(listOf("level", "currentLevel", "current_level", "upgradeLevel", "upgrade_level")) ?: return@mapNotNull null
                id to level
            }.toMap()
        }
        val o = d as? JsonObject ?: return emptyMap()
        return o.mapNotNull { (k, v) ->
            when (v) {
                is JsonPrimitive -> v.doubleOrNull?.toInt()?.let { k to it }
                is JsonObject -> v.firstInt(listOf("level", "currentLevel", "current_level"))?.let { k to it }
                else -> null
            }
        }.toMap()
    }

    /**
     * Quest id to state. [assumeOpen] treats quests without a recognisable state as open: used for the
     * filter=incomplete request, where everything returned is still to do.
     */
    fun questStates(root: JsonElement, assumeOpen: Boolean): Map<String, QuestState> =
        findList(data(root)).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.firstString(listOf("id", "questId", "quest_id", "slug", "key")) ?: return@mapNotNull null
            val completed = o.firstBool(listOf("completed", "isCompleted", "is_completed", "done"))
            val status = o.firstString(listOf("status", "state", "progress"))?.lowercase()
            val locked = o.firstBool(listOf("locked", "isLocked"))
            val state = when {
                completed == true || status in setOf("completed", "complete", "done", "finished") -> QuestState.COMPLETED
                locked == true || status == "locked" -> QuestState.LOCKED
                completed == false || status != null || assumeOpen -> QuestState.OPEN
                else -> return@mapNotNull null
            }
            id to state
        }.toMap()

    fun projects(root: JsonElement): List<ArcProject> = findList(data(root)).orEmpty().mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val id = o.firstString(listOf("id", "projectId", "project_id", "slug", "key")) ?: return@mapNotNull null
        val phases = o["phases"] as? JsonArray
        val done = o.firstInt(listOf("phasesCompleted", "completedPhases", "phases_completed", "completed_phases"))
            ?: o.firstInt(listOf("currentPhase", "current_phase", "phase"))?.let { it - 1 }
            ?: phases?.count { p -> (p as? JsonObject)?.firstBool(listOf("completed", "isCompleted", "done")) == true }
            ?: return@mapNotNull null
        val contributed = itemCounts(o["contributed"] ?: o["contributions"] ?: o["progressItems"])
        ArcProject(id, done.coerceAtLeast(0), contributed)
    }

    /** Username or similar, for a friendly "Signed in as" line. */
    fun username(root: JsonElement): String? = (data(root) as? JsonObject)?.firstString(listOf("username", "name", "displayName"))

    private fun itemCounts(el: JsonElement?): Map<String, Int> = when (el) {
        is JsonObject -> el.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.doubleOrNull?.toInt()?.let { k to it } }.toMap()
        is JsonArray -> el.mapNotNull { x ->
            val o = x as? JsonObject ?: return@mapNotNull null
            val id = o.firstString(listOf("itemId", "item_id", "id")) ?: return@mapNotNull null
            o.firstInt(QTY_KEYS)?.let { id to it }
        }.toMap()
        else -> emptyMap()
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
