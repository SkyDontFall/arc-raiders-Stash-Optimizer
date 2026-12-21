package app.stashopt.core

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
        val modules = """{"data":""" + progress.substringAfter("\"modules\":").substringBefore(",\n\"player\"") + "}"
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
        assertEquals(75, UserSync.meProgress(progress, d.goals).first)
    }
}
