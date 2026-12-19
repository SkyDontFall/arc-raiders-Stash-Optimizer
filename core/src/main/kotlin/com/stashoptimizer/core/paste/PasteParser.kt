package com.stashoptimizer.core.paste

import com.stashoptimizer.core.model.Item
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.max

/**
 * Matches ids and names from elsewhere (ARC Tracker's stash, the community data, pasted lists, older saved data)
 * to item ids, like matchId() in the prototype.
 *
 * Item ids are MetaForge's (`metal-parts`); ARC Tracker and the community data write `metal_parts`, and about a
 * hundred items have different ids altogether (`anvil_blueprint` is `anvil-recipe`), which the name steps catch.
 *
 * @param overrides choices made by hand: a foreign id, or [nameKey] of a name, to the item id it means.
 */
class ItemMatcher(private val items: List<Item>, private val overrides: Map<String, String> = emptyMap()) {
    private val ids = items.mapTo(HashSet()) { it.id }
    private val byName = LinkedHashMap<String, String>().apply {
        for (it in items) {
            put(norm(it.name), it.id)
            putIfAbsent(norm(it.id.replace('_', ' ')), it.id)
        }
    }
    /** Ids and names with every space and punctuation mark taken out: `combat_mk1` and `combat-mk-1` both read combatmk1. */
    private val byCompactId = HashMap<String, String>().apply { for (it in items) putIfAbsent(compact(it.id), it.id) }
    private val byCompactName = HashMap<String, String>().apply { for (it in items) putIfAbsent(compact(it.name), it.id) }

    /**
     * Your own choice first, then the exact id (also with `_` and `-` swapped, and known renames), then exact
     * name, then plural-insensitive name, then at least 60% word overlap.
     */
    fun match(id: String?, name: String?): String? {
        overrideFor(id, name)?.let { return it }
        if (!id.isNullOrBlank()) exactId(id)?.let { return it }
        if (!id.isNullOrBlank()) byName[norm(id.replace('_', ' '))]?.let { return it }
        val n = norm(name ?: id)
        if (n.isEmpty()) return null
        byName[n]?.let { return it }
        val s = depluralize(n)
        for ((k, v) in byName) if (depluralize(k) == s) return v
        byCompactName[compact(n)]?.let { return it }
        var best: String? = null
        var bestScore = 0.0
        val tw = n.split(' ').toSet()
        for (it in items) {
            val w = norm(it.name).split(' ')
            val hit = w.count { x -> x in tw }
            val sc = hit.toDouble() / max(w.size, tw.size)
            if (sc > bestScore) { bestScore = sc; best = it.id }
        }
        return if (bestScore >= 0.6) best else null
    }

    /** For a foreign id with no name, such as a community cost list or older saved data. */
    fun matchId(id: String): String? = match(id, null)

    private fun overrideFor(id: String?, name: String?): String? {
        val byId = id?.takeIf { it.isNotBlank() }?.let { overrides[it] }
        val byName = name?.takeIf { it.isNotBlank() }?.let { overrides[nameKey(it)] }
        return (byId ?: byName)?.takeIf { it in ids }
    }

    private fun exactId(id: String): String? = when {
        id in ids -> id
        ALIASES[id]?.let { it in ids } == true -> ALIASES.getValue(id)
        id.replace('_', '-') in ids -> id.replace('_', '-')
        id.replace('-', '_') in ids -> id.replace('-', '_')
        else -> byCompactId[compact(id)]
    }

    companion object {
        private val NON_ALNUM = Regex("[^a-z0-9]+")
        private val PLURAL_S = Regex("s\\b")
        fun norm(s: String?): String =
            (s ?: "").lowercase().replace("&", "and").replace(NON_ALNUM, " ").trim()
        private fun depluralize(s: String) = s.replace(PLURAL_S, "")
        private fun compact(s: String) = norm(s).replace(" ", "")

        /** The [overrides] key for a choice made for a name that came without an id. */
        fun nameKey(name: String) = "name:" + norm(name)

        /**
         * ARC Tracker and community ids whose MetaForge item has neither the same id nor the same name. The
         * three Colorful Shoes share one name in MetaForge and differ only by rarity.
         */
        val ALIASES = mapOf(
            "aphelion" to "aphelion-rifle",
            "rascal_i" to "rascal",
            "colorful_shoes_red" to "colorful-shoes-rare",
            "colorful_shoes_green" to "colorful-shoes-epic",
            "colorful_shoes_silver" to "colorful-shoes",
        )
    }
}

/** One parsed line: the text as written, the matched item (or null) and the quantity. */
data class PastedRow(val raw: String, val itemId: String?, val qty: Int)

/** Rows ready for "check before saving": recognised items summed by id, plus names that weren't recognised. */
data class ReviewList(val rows: Map<String, Int>, val unmatched: List<String>) {
    companion object {
        fun of(parsed: List<PastedRow>): ReviewList {
            val agg = LinkedHashMap<String, Int>()
            val bad = ArrayList<String>()
            for (r in parsed) {
                if (r.itemId != null) agg[r.itemId] = (agg[r.itemId] ?: 0) + r.qty else bad += r.raw
            }
            return ReviewList(agg, bad)
        }
    }
}

/**
 * Reads pasted lists: lines like "Metal Parts 87", "87 x Metal Parts", "Metal Parts: 87",
 * or a JSON array of {itemId|id|name, quantity|count|qty}. Ported from parsePaste() in the prototype.
 */
object PasteParser {
    private val json = Json { isLenient = true }
    private val QTY_FIRST = Regex("^(\\d+)\\s*[x×*]?\\s+(.+)$", RegexOption.IGNORE_CASE)
    // The prototype used [\s:=,x×*-]+ here, which cut the last letter off names ending in "x"
    // ("Mystery Box 2" became "Mystery Bo"). An "x" separator now needs a space before it.
    private val QTY_LAST = Regex("^(.+?)(?:\\s*[:=,×*-]+\\s*|\\s+[x×]\\s*|\\s+)(\\d+)$", RegexOption.IGNORE_CASE)

    fun parse(text: String, matcher: ItemMatcher): List<PastedRow> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        if (t.startsWith("[") || t.startsWith("{")) {
            val arr = runCatching { findArray(json.parseToJsonElement(t)) }.getOrNull()
            if (arr != null) return arr.mapNotNull { parseJsonRow(it, matcher) }
        }
        return t.split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val m1 = QTY_FIRST.find(line)
            val (name, q) = if (m1 != null) {
                m1.groupValues[2] to m1.groupValues[1].toIntOrNull()
            } else {
                val m2 = QTY_LAST.find(line)
                if (m2 != null) m2.groupValues[1] to m2.groupValues[2].toIntOrNull() else line to 1
            }
            PastedRow(name, matcher.match(null, name), (q ?: 1).coerceAtLeast(0))
        }
    }

    private fun parseJsonRow(x: JsonElement, matcher: ItemMatcher): PastedRow? {
        val o = x as? JsonObject ?: return null
        val name = when (val n = o["name"]) {
            is JsonObject -> n.str("en")
            is JsonPrimitive -> n.text()
            else -> null
        }
        val id = o.str("itemId") ?: o.str("item_id") ?: o.str("id")
        val raw = name ?: o.str("itemId") ?: o.str("id") ?: ""
        val q = listOf("quantity", "amount", "count", "qty").firstNotNullOfOrNull { k -> o[k]?.takeIf { it !is JsonNull } }
            ?.let { (it as? JsonPrimitive)?.doubleOrNull?.toInt() }
        return PastedRow(raw, matcher.match(id, name), q?.takeIf { it != 0 } ?: 1)
    }

    /** Finds the list in a JSON document: the document itself or under items, stash, data, inventory or results. */
    fun findArray(el: JsonElement?): JsonArray? {
        if (el is JsonArray) return el
        val o = el as? JsonObject ?: return null
        for (k in listOf("items", "stash", "data", "inventory", "results")) {
            val v = o[k] ?: continue
            if (v is JsonNull) continue
            findArray(v)?.let { return it }
        }
        return null
    }

    private fun JsonPrimitive.text(): String? = if (this is JsonNull) null else content.takeIf { it.isNotEmpty() }
    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.text()
}
