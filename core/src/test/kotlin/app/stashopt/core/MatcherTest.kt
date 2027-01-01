package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class MatcherTest {
    private val m = Matcher(listOf(
        GameItem("heavy-ammo", "Heavy Ammo"),
        GameItem("spring", "Steel Spring"),
        GameItem("duct-tape-recipe", "Duct Tape"),
        GameItem("battery", "Battery"),
        GameItem("great-mullein", "Great Mullein"),
        GameItem("advanced-electrical-components", "Advanced Electrical Components"),
    ))

    @Test fun underscoreToHyphen() = assertEquals("heavy-ammo", m.match("heavy_ammo", null))
    @Test fun byName() = assertEquals("spring", m.match("steel_spring", "Steel Spring"))
    @Test fun byIdWords() = assertEquals("duct-tape-recipe", m.match("duct_tape", null))
    @Test fun pluralInsensitive() = assertEquals("battery", m.match(null, "Batteries"))
    @Test fun wordOverlap() = assertEquals("advanced-electrical-components", m.match(null, "Adv Electrical Components"))
    @Test fun wordOverlapCanBeLeftOut() {
        assertNull(m.match("adv_electrical_components", "Adv Electrical Components", byWords = false))
        assertEquals("spring", m.match("steel_springs", null, byWords = false))
        assertEquals("battery", m.match("weird_cell", null, mapOf(Matcher.manualKey("weird_cell") to "battery"), byWords = false))
    }
    @Test fun noMatch() = assertNull(m.match("unknown_thing", "Totally Unknown"))
    @Test fun manualWins() = assertEquals("battery", m.match("weird_cell", "Weird Cell", mapOf(Matcher.manualKey("weird_cell") to "battery")))
}
