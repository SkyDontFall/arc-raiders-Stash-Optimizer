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
}
