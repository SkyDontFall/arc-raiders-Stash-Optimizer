package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class StashViewTest {
    private val items = listOf(
        GameItem("metal-parts", "Metal Parts", "Basic Material", r = "Common", v = 75, s = 50),
        GameItem("arc-alloy", "ARC Alloy", "Topside Material", r = "Uncommon", v = 200, s = 15),
        GameItem("rifle", "Rifle", "Weapon", r = "Rare", v = 5000, s = 1),
        GameItem("light-ammo", "Light Ammo", "Ammunition", r = "Common", v = 4, s = 100),
        GameItem("duck", "Rubber Duck", "Trinket", r = "Legendary", v = 9000, s = 1),
        GameItem("mystery", "Mystery", "Furniture"),
    )
    private val d = GameData(items, emptyList(), emptyMap())
    private val opt = Optimizer(d)
    private val inv = mapOf("metal-parts" to 120, "arc-alloy" to 15, "rifle" to 2, "light-ammo" to 50, "duck" to 5, "mystery" to 1)

    @Test fun categoriesFollowGameTypes() {
        assertEquals(StashCategory.MATERIALS, StashCategory.of(d.byId["arc-alloy"]))
        assertEquals(StashCategory.AMMO, StashCategory.of(d.byId["light-ammo"]))
        assertEquals(StashCategory.OTHER, StashCategory.of(d.byId["mystery"]))
        assertEquals(StashCategory.OTHER, StashCategory.of(null))
    }

    @Test fun gameOrderGroupsInGameOrderWithMaterialsByTier() {
        val s = StashView.arrange(d, inv, StashSort.GAME, opt::slots)
        assertEquals(listOf(StashCategory.WEAPONS, StashCategory.AMMO, StashCategory.MATERIALS, StashCategory.TRINKETS, StashCategory.OTHER), s.map { it.category })
        assertEquals(listOf("metal-parts", "arc-alloy"), s.first { it.category == StashCategory.MATERIALS }.ids)
        assertEquals(4, s.first { it.category == StashCategory.MATERIALS }.slots)
    }

    @Test fun biggestCategoryFirst() {
        val s = StashView.arrange(d, inv, StashSort.BIGGEST, opt::slots)
        assertEquals(StashCategory.TRINKETS, s[0].category) // 5 slots
        assertEquals(StashCategory.MATERIALS, s[1].category) // 4 slots
    }

    @Test fun flatSorts() {
        assertEquals("duck", StashView.arrange(d, inv, StashSort.RARITY, opt::slots).single().ids.first())
        assertEquals("duck", StashView.arrange(d, inv, StashSort.VALUE, opt::slots).single().ids.first())
        assertEquals("metal-parts", StashView.arrange(d, inv, StashSort.QTY, opt::slots).single().ids.first())
        assertEquals("arc-alloy", StashView.arrange(d, inv, StashSort.NAME, opt::slots).single().ids.first())
        assertEquals("rifle", StashView.arrange(d, inv, StashSort.PLAN, opt::slots, planned = setOf("rifle")).single().ids.first())
    }

    @Test fun filters() {
        val s = StashView.arrange(d, inv, StashSort.GAME, opt::slots, filter = "metal")
        assertEquals(listOf("metal-parts"), s.flatMap { it.ids })
        val only = StashView.arrange(d, inv, StashSort.SLOTS, opt::slots, only = setOf(StashCategory.WEAPONS, StashCategory.AMMO))
        assertEquals(setOf("rifle", "light-ammo"), only.single().ids.toSet())
        assertTrue(StashView.arrange(d, inv, StashSort.NAME, opt::slots, filter = "zzz").isEmpty())
    }

    @Test fun sortParsesSafely() {
        assertEquals(StashSort.GAME, StashSort.parse(null))
        assertEquals(StashSort.GAME, StashSort.parse("nope"))
        assertEquals(StashSort.BIGGEST, StashSort.parse("BIGGEST"))
    }

    @Test fun goalStateIsOneControl() {
        var s = AppState()
        s = GoalStates.set(s, "g", GoalState.SAVING)
        assertEquals(GoalState.SAVING, GoalStates.of(s, "g"))
        s = GoalStates.set(s, "g", GoalState.DONE)
        assertEquals(GoalState.DONE, GoalStates.of(s, "g")); assertFalse("g" in s.goals)
        s = GoalStates.syncDone(s, listOf("h"))
        assertTrue("h" in s.syncedDone)
        s = GoalStates.set(s, "h", GoalState.NONE)
        assertEquals(GoalState.NONE, GoalStates.of(s, "h")); assertFalse("h" in s.syncedDone)
    }

    @Test fun ermalExpansions() {
        assertEquals(388, StashSize.total(12, 3, 2))
        assertEquals("Level 12 (328) + 3 expeditions (36) + 2 from Ermal (24) = 388 slots", StashSize.describe(12, 3, 2))
        assertEquals(StashSize.total(12, 0, 10), StashSize.total(12, 0, 99))
        val s = StashSize.setByHand(AppState(), 388, 12, 3, 1L, ermal = 2)
        assertEquals(2, s.ermal)
        assertEquals(12 to 3, StashSize.pickerStart(s))
        assertEquals(0, StashSize.afterSync(s, 400, null, 2L).ermal)
    }
}
