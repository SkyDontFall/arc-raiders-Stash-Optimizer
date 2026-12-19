package com.stashoptimizer.core

import com.stashoptimizer.core.gamedata.GameData
import com.stashoptimizer.core.model.Goal
import com.stashoptimizer.core.model.GoalGroup
import com.stashoptimizer.core.model.OwnedFurniture
import com.stashoptimizer.core.paste.ItemMatcher
import com.stashoptimizer.core.paste.PasteParser
import com.stashoptimizer.core.plan.Optimizer
import com.stashoptimizer.core.plan.PlanInput
import com.stashoptimizer.core.plan.Reserve
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Compares the Kotlin port with the prototype's own JavaScript. The expected values were produced by running
 * plan() and parsePaste() from prototype-index.html (tools/golden/make_golden.js) on the same inputs.
 */
class GoldenPrototypeTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    private val items = json.decodeFromString<GameData>(resource("prototype-items.json")).items.map { it.toItem() }
    private val golden = json.parseToJsonElement(resource("golden-plans.json")).jsonObject
    private val goals = golden["goals"]!!.jsonArray.map {
        val o = it.jsonObject
        Goal(o.s("id")!!, GoalGroup.QUESTS, o.s("n")!!, o["req"].intMap())
    }.associateBy { it.id }

    @Test
    fun plansMatchPrototype() {
        val scenarios = golden["scenarios"]!!.jsonArray
        for (sc in scenarios) {
            val name = sc.jsonObject.s("name")!!
            val s = sc.jsonObject["input"]!!.jsonObject
            val e = sc.jsonObject["expected"]!!.jsonObject
            val reserve = Reserve.compute(
                keep = s["keep"].intMap(),
                activeGoals = (s["goals"] as? JsonArray).orEmpty().mapNotNull { goals[it.jsonPrimitive.content] },
            ).toMutableMap()
            // The prototype also kept ARC Tracker's progress needs (the larger of the two). The app no longer reads
            // progress from ARC Tracker, but the optimizer must still match the prototype on the same reserve.
            if ((s["useAT"] as? JsonPrimitive)?.boolean != false) {
                for ((id, q) in s["atNeed"].intMap()) if (q > 0) reserve[id] = maxOf(reserve[id] ?: 0, q)
            }
            val input = PlanInput(
                items = items,
                inventory = s["inv"].intMap(),
                reserve = reserve,
                never = s["never"].intMap().keys,
                includeGear = (s["gear"] as? JsonPrimitive)?.boolean ?: false,
                benchLevels = s["bench"].intMap(),
                ownedFurniture = (s["furn"] as? JsonArray).orEmpty().mapIndexed { i, f -> OwnedFurniture(i.toLong(), f.jsonObject.s("k")!!) },
                stored = s["out"].intMap(),
                capacity = s["slots"]!!.jsonPrimitive.int,
            )
            val p = Optimizer.plan(input)
            assertEquals("$name reserve", e["reserve"].intMap(), p.reserve)
            assertEquals("$name before", e.i("before"), p.before)
            assertEquals("$name afterCraft", e.i("afterCraft"), p.afterCraft)
            assertEquals("$name afterMove", e.i("afterMove"), p.afterMove)
            assertEquals("$name furnFree", e.i("furnFree"), p.furnitureFree)
            assertEquals("$name inventory", e["inv"].intMap(), p.inventoryAfter)

            val ec = e["crafts"]!!.jsonArray.map { it.jsonObject }
            assertEquals("$name craft ids", ec.map { it.s("id") }, p.crafts.map { it.itemId })
            ec.zip(p.crafts).forEach { (x, c) ->
                assertEquals("$name ${c.itemId} k", x.i("k"), c.crafts)
                assertEquals("$name ${c.itemId} make", x.i("make"), c.makes)
                assertEquals("$name ${c.itemId} use", x["use"].intMap(), c.uses)
                assertEquals("$name ${c.itemId} vin", x.i("vin"), c.valueBefore)
                assertEquals("$name ${c.itemId} vout", x.i("vout"), c.valueAfter)
                assertEquals("$name ${c.itemId} sv", x.i("sv"), c.slotsSaved)
                assertEquals("$name ${c.itemId} back", x["back"].intMapOrNull(), c.recycleBack)
            }

            val caps = e["caps"]!!.jsonArray.map { it.jsonObject }
            assertEquals("$name furniture", caps.map { it.s("k") }, p.furniture.map { it.type.key })
            caps.zip(p.furniture).forEach { (x, f) ->
                assertEquals("$name ${f.type.key} filled", x.i("filled"), f.slotsFilled)
                assertEquals("$name ${f.type.key} items", x["items"].intMap(), f.items)
            }

            val sells = e["sells"]!!.jsonArray.map { it.jsonObject }
            assertEquals("$name sell ids", sells.map { it.s("id") }, p.sells.map { it.itemId })
            sells.zip(p.sells).forEach { (x, sv) ->
                assertEquals("$name ${sv.itemId} m", x.i("m"), sv.qty)
                assertEquals("$name ${sv.itemId} fs", x.i("fs"), sv.slotsFreed)
                assertEquals("$name ${sv.itemId} coins", x.i("coins"), sv.coins)
                assertEquals("$name ${sv.itemId} gets", x["gets"].intMapOrNull(), sv.recycleGets)
                assertEquals("$name ${sv.itemId} net", (x["net"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.int, sv.recycleNet)
            }
        }
        assertEquals(47, scenarios.size)
    }

    @Test
    fun pastedListsMatchPrototype() {
        val matcher = ItemMatcher(items)
        for (case in json.parseToJsonElement(resource("golden-paste.json")).jsonArray) {
            val text = case.jsonObject.s("text")!!
            val expected = case.jsonObject["rows"]!!.jsonArray.map { r ->
                val o = r.jsonObject
                Triple(o.s("raw"), o.s("id"), o.i("q"))
            }
            val actual = PasteParser.parse(text, matcher).map { Triple(it.raw, it.itemId, it.qty) }
            assertEquals(text, expected, actual)
        }
    }

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    private fun JsonObject.i(k: String): Int = this[k]!!.jsonPrimitive.int
    private fun JsonElement?.intMap(): Map<String, Int> =
        (this as? JsonObject)?.mapValues { it.value.jsonPrimitive.int } ?: emptyMap()
    private fun JsonElement?.intMapOrNull(): Map<String, Int>? = (this as? JsonObject)?.mapValues { it.value.jsonPrimitive.int }
    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}
