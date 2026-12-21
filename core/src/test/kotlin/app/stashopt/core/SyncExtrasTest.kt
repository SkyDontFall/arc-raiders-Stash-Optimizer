package app.stashopt.core

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class SyncExtrasTest {
    private val items = listOf(
        GameItem("medium-ammo", "Medium Ammo", "Ammunition"),
        GameItem("bandage", "Bandage", "Quick Use"),
        GameItem("amplified-anvil-x-rounds", "Amplified Anvil (X-Rounds)", "Weapon", r = "Amplified"),
    )
    private val goals = listOf(Goal("r_compact-combustion-charges", Groups.RESEARCH, "Compact Combustion Charges", emptyMap(), k = "perk", lv = 4))
    private val d = GameData(items, goals, emptyMap())

    @Test fun researchEntriesBecomePerks() {
        val body = """{"data":{"items":[{"id":"compact_combustion_charges","type":"Research","quantity":1},{"id":"bandage","type":"Quick Use","quantity":5}],
            "totals":{"stacks":348,"capacity":388,"overflow":15}}}"""
        val p = ArcTrackerParser.parse(body, 1, 500)
        assertEquals(listOf("compact_combustion_charges"), p.research)
        assertEquals(1, p.entries.size)
        assertEquals(15, p.overflow)
        assertEquals(setOf("r_compact-combustion-charges"), ArcTrackerParser.perkGoals(p.research, d))
        assertEquals(emptySet<String>(), ArcTrackerParser.perkGoals(listOf("bandage"), d))
    }

    @Test fun loadoutSections() {
        val body = """{"data":{"equipment":[],"backpack":[{"id":"bandage","name":"Bandage","count":5},{"id":"medium_ammo","name":"Medium Ammo","count":80},{"id":"medium_ammo","name":"Medium Ammo","count":80}],
            "quick_use":[{"item":{"id":"bandage","name":"Bandage"},"quantity":3}]}}"""
        val l = UserSync.loadout(body, Matcher(items)).sections
        assertEquals(mapOf("bandage" to 5, "medium-ammo" to 160), l["Backpack"])
        assertEquals(mapOf("bandage" to 3), l["Quick use"])
        assertNull(l["Equipment"])
    }

    private val gear = items + listOf(
        GameItem("renegade-iv", "Renegade IV", "Weapon"),
        GameItem("extended-medium-mag-ii", "Extended Medium Mag II", "Modification"),
        GameItem("vertical-grip-ii", "Vertical Grip II", "Modification"),
        GameItem("looting-mk-3-survivor", "Looting Mk. 3 (Survivor)", "Augment"),
        GameItem("medium-shield", "Medium Shield", "Shield"),
        GameItem("vita-spray", "Vita Spray", "Quick Use"),
    )

    /** Shaped like R's report: equipped slots as single objects, the gun's attachments nested in it. */
    @Test fun loadoutSingleSlotsAndAttachments() {
        val body = """{"data":{
            "weapons":{"primary":{"item":{"id":"renegade_iv","name":"Renegade IV"},"attachments":[{"id":"extended_medium_mag_ii","name":"Extended Medium Mag II"},{"item":{"id":"vertical_grip_ii"}}]},"secondary":null},
            "augment":{"id":"looting_mk3_survivor","name":"Looting Mk. 3 (Survivor)"},
            "shield":{"id":"medium_shield","name":"Medium Shield"},
            "backpack":[{"id":"medium_ammo","quantity":80}],
            "quickItems":[{"id":"bandage","quantity":5}],
            "safePocket":[{"id":"vita_spray","quantity":1}]},"meta":{}}"""
        val l = UserSync.loadout(body, Matcher(gear)) { id -> gear.firstOrNull { it.id == id }?.t }
        assertEquals(listOf("Weapons", "Equipment", "Backpack", "Quick use", "Safe pocket"), l.sections.keys.toList())
        assertEquals(mapOf("renegade-iv" to 1), l.sections["Weapons"])
        assertEquals(mapOf("looting-mk-3-survivor" to 1, "medium-shield" to 1), l.sections["Equipment"])
        assertEquals(mapOf("extended-medium-mag-ii" to 1, "vertical-grip-ii" to 1), l.mods["renegade-iv"])
        assertNull(l.sections["attachments"])
    }

    /** As the ARC Tracker MCP shows it: flat arrays per section. */
    @Test fun loadoutFlatArrays() {
        val body = """{"data":{"equipment":[{"id":"looting_mk3_survivor","count":1},{"id":"medium_shield","count":1}],"weapons":[{"id":"renegade_iv","count":1}],"safe_pocket":[{"id":"vita_spray","count":1}]}}"""
        val l = UserSync.loadout(body, Matcher(gear)).sections
        assertEquals(listOf("Weapons", "Equipment", "Safe pocket"), l.keys.toList())
    }

    @Test fun profilePrefersGameLevel() {
        assertEquals("TestRaider" to 75, UserSync.profile("""{"data":{"username":"TestRaider","level":1,"playerLevel":75}}"""))
        assertEquals("TestRaider" to 75, UserSync.profile("""{"data":{"username":"TestRaider","level":1,"player":{"level":75}}}"""))
        assertEquals("TestRaider" to 12, UserSync.profile("""{"data":{"username":"TestRaider","level":12}}"""))
        assertEquals("TestRaider" to null, UserSync.profile("""{"data":{"username":"TestRaider","level":0}}"""))
    }

    @Test fun amplifiedIsLegendaryAndPerksSplit() {
        assertEquals("Legendary", Rarity.of("Amplified"))
        assertEquals(0, StashView.rarityRank(items[2]))
        assertEquals("Amplified Aphelion" to "Bigger Mag · Charged Burst", Rarity.splitPerks("Amplified Aphelion (Bigger Mag, Charged Burst)"))
        assertEquals("Looting Mk. 3 (Survivor)" to null, Rarity.splitPerks("Looting Mk. 3 (Survivor)"))
    }

    @Test fun hiddenSellIsNotSuggested() {
        val dd = GameData(listOf(GameItem("duck", "Rubber Duck", "Trinket", v = 100, s = 1)), emptyList(), emptyMap())
        val s = AppState(inv = mapOf("duck" to 3), slots = 64)
        assertEquals(1, Optimizer(dd).plan(s).sells.size)
        assertEquals(0, Optimizer(dd).plan(s.copy(never = setOf("duck"))).sells.size)
    }

    @Test fun ownedCountsSurviveSanitizing() {
        val s = StateSanitizer.clean(AppState(owned = setOf("f_sofa"), ownedQty = mapOf("f_sofa" to 3, "f_gone" to 2)), null)
        assertEquals(mapOf("f_sofa" to 3), s.ownedQty)
    }
}
