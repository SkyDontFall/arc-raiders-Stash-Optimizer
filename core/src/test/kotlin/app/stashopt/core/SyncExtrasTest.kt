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
        val l = UserSync.loadout(body, Matcher(items))
        assertEquals(mapOf("bandage" to 5, "medium-ammo" to 160), l["backpack"])
        assertEquals(mapOf("bandage" to 3), l["quick_use"])
        assertNull(l["equipment"])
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
