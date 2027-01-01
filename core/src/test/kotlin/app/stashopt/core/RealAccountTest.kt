package app.stashopt.core

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * R's real account, read through ARC Tracker on 2026-12-21 (game read 00:37 UTC): the loadout as
 * ARC Tracker lists it, run through the app's parser and the bundled game data. Checks every item
 * matches and lands in the game's section.
 */
class RealAccountTest {
    private val d = GameDataBuilder.decode(File("../app/src/main/assets/gamedata.json").readText())
    private val body = javaClass.getResource("/r-loadout-2026-12-21.json")!!.readText()

    @Test fun loadoutMatchesEveryItem() {
        val l = UserSync.loadout(body, Matcher(d.items)) { id -> d.byId[id]?.t }
        assertEquals(listOf("Weapons", "Equipment", "Backpack", "Quick use", "Safe pocket"), l.sections.keys.toList())
        assertEquals(mapOf("renegade-iv" to 1), l.sections["Weapons"])
        assertEquals(mapOf("looting-mk-3-survivor" to 1, "medium-shield" to 1), l.sections["Equipment"])
        assertEquals(175, l.sections["Backpack"]!!["medium-ammo"])
        assertEquals(3, l.sections["Backpack"]!!["defibrillator"])
        assertEquals(4, l.sections["Quick use"]!!.size)
        assertEquals(mapOf("vita-spray" to 1), l.sections["Safe pocket"])
    }

    private val progress = javaClass.getResource("/r-progress-2026-12-21.json")!!.readText()

    /** R's workshop: every station level read, and the Stash module (level 12) for the stash size card. */
    @Test fun workshopAndStashLevel() {
        val data = Json.parseToJsonElement(progress).jsonObject.getValue("data").jsonObject
        val modules = JsonObject(mapOf("data" to data.getValue("modules"))).toString()
        val lv = Workshop.parseUserHideout(modules, d.stations)!!
        assertEquals(mapOf("equipment_bench" to 3, "explosives_bench" to 3, "med_station" to 3, "refiner" to 3, "research_station" to 4,
            "scrappy" to 5, "utility_bench" to 3, "weapon_bench" to 4, "workbench" to 1).filterKeys { k -> d.stations.any { it.id == k } }, lv)
        assertEquals(12, Workshop.userModuleLevel(modules, "stash"))
    }

    /** R's quests in progress: objective counts land on the app's quest goals that exist (those that need items). */
    @Test fun questProgress() {
        val p = UserSync.questProgress(progress, d.goals)
        val questGoals = d.goals.filter { it.g == Groups.QUESTS }
        for ((id, v) in p) { assertTrue(id in questGoals.map { it.id }); assertTrue(v[0] <= v[1]) }
        println("Real account: ${p.size} of 9 quests in progress are item quests in the app: $p")
    }

    /**
     * Wishlist vs ARC Tracker's Needed Items for the same account: every open quest that needs items
     * as a wish, the stash counts ARC Tracker read, and the app's quest data with ARC Tracker's quest
     * hand-ins merged in (2.3). All 21 quests must be known with the same items, and the merged
     * shopping list must come to ARC Tracker's 41 items across 18 kinds.
     */
    @Test fun wishlistShoppingMatchesArcTrackerNeeds() {
        val quests = ArcQuests.parse(File("../app/src/main/assets/arctracker-quests.json").readText())
        val merged = ArcQuests.merge(d.goals, quests, Matcher(d.items))
        assertEquals(emptyList<String>(), merged.unmatchedItems)
        val dq = d.copy(goals = merged.goals)
        val j = kotlinx.serialization.json.Json.parseToJsonElement(javaClass.getResource("/r-needs-2026-12-21.json")!!.readText()) as kotlinx.serialization.json.JsonObject
        val m = Matcher(dq.items)
        val inv = HashMap<String, Int>(); val wishes = ArrayList<String>(); val unmatched = ArrayList<String>()
        for (g in j["groups"] as kotlinx.serialization.json.JsonArray) {
            g as kotlinx.serialization.json.JsonObject
            val quest = (g["quest"] as kotlinx.serialization.json.JsonPrimitive).content
            val goal = dq.goals.firstOrNull { it.g == Groups.QUESTS && it.n.substringBefore(" (") == quest }
            if (goal == null) { unmatched += quest; continue }
            wishes += goal.id
            val items = g["items"] as kotlinx.serialization.json.JsonObject
            for ((name, v) in items) {
                val id = m.match(null, name) ?: run { unmatched += name; null } ?: continue
                val (need, owned) = (v as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content.toInt() }
                inv[id] = owned
                assertEquals("$quest needs $name", need, goal.req[id])
            }
            assertEquals("$quest item count", items.size, goal.req.size)
        }
        assertEquals(emptyList<String>(), unmatched)
        assertEquals(21, wishes.size)
        val s = AppState(inv = inv, goals = wishes.toSet(), wishOrder = wishes)
        val shop = Wishlist.shopping(Wishlist.allocate(s, dq))
        assertEquals(18, shop.size)
        assertEquals(41, shop.sumOf { it.missing })
        // Wires: 3 + 5 + 3 + 4, none owned.
        assertEquals(15, shop.first { dq.byId[it.itemId]?.n == "Wires" }.missing)
    }
}
