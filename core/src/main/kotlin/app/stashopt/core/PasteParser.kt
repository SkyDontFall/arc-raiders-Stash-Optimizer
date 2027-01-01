package app.stashopt.core

import kotlinx.serialization.json.*

data class ParsedLine(val raw: String, val name: String?, val id: String?, val qty: Int)

/** Reads lines like "Metal Parts 87", "87 x Metal Parts", "Metal Parts: 87", or a JSON array. */
object PasteParser {
    private const val MAX_LINES = 2000
    private val spaces = Regex("\\s+")
    private val lead = Regex("^(\\d[\\d,.]*)\\s*[x×*]?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val trail = Regex("^(.+?)\\s*(?:[:=x×*-]|\\s)\\s*(\\d[\\d,.]*)$", RegexOption.IGNORE_CASE)

    fun parse(text: String): List<ParsedLine> {
        val t = text.trim().take(1_000_000)
        if (t.startsWith("[") || t.startsWith("{")) parseJson(t)?.let { return it }
        // One space at most: the patterns below take far too long on a long run of spaces.
        return t.lineSequence().map { it.replace(spaces, " ").trim() }.filter { it.isNotEmpty() }.take(MAX_LINES).mapNotNull { line ->
            lead.matchEntire(line)?.let { m -> return@mapNotNull ParsedLine(line, clean(m.groupValues[2]), null, num(m.groupValues[1])) }
            trail.matchEntire(line)?.let { m -> return@mapNotNull ParsedLine(line, clean(m.groupValues[1]), null, num(m.groupValues[2])) }
            null
        }.filter { !it.name.isNullOrEmpty() }.toList()
    }

    private fun clean(s: String) = Limits.name(s.trim().trimEnd(':', '-', '=').trim())
    private fun num(s: String) = Limits.qty(s.replace(",", "").replace(".", "").toLongOrNull())

    private fun parseJson(t: String): List<ParsedLine>? {
        val el = try { Json.parseToJsonElement(t) } catch (e: Exception) { return null }
        val arr = when (el) {
            is JsonArray -> el
            is JsonObject -> (el["items"] ?: el["data"]) as? JsonArray ?: return null
            else -> return null
        }
        return arr.take(MAX_LINES).mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = (o.str("itemId") ?: o.str("id"))?.lowercase()?.takeIf { Limits.validId(it) }
            val name = o.str("name")?.let { Limits.name(it) }
            val q = (o.num("quantity") ?: o.num("count") ?: o.num("qty"))
            if (id == null && name.isNullOrEmpty()) null else ParsedLine(o.toString().take(200), name, id, Limits.qty(q))
        }
    }

    internal fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    internal fun JsonObject.num(k: String): Double? = (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }
}
