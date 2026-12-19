package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class OptimizerTest {
    private val data = GameData(
        items = listOf(
            GameItem("metal-parts", "Metal Parts", "Basic Material", v = 75, s = 50),
            GameItem("chemicals", "Chemicals", "Basic Material", v = 50, s = 50),
            GameItem("heavy-ammo", "Heavy Ammo", "Ammunition", v = 12, s = 60, rc = mapOf("metal-parts" to 3, "chemicals" to 2), b = listOf("workbench"), q = 10),
            GameItem("rubber-duck", "Rubber Duck", "Trinket", v = 1000, s = 15),
            GameItem("cheap-trinket", "Cheap Trinket", "Trinket", v = 10, s = 1),
            GameItem("rifle", "Rifle", "Weapon", v = 5000, s = 1),
            GameItem("toaster", "Toaster", "Recyclable", v = 300, s = 3, ry = mapOf("metal-parts" to 4)),
        ),
        goals = listOf(Goal("h_bench_2", "Workshop upgrades", "Bench level 2", mapOf("metal-parts" to 40))),
        benches = mapOf("workbench" to "Workbench"),
    )
    private val opt = Optimizer(data)
    private val shelf = Furniture("s1", "Shelf", 4, setOf(Accepts.TRINKETS))

    @Test fun slotsRoundUp() {
        assertEquals(0, opt.slots("metal-parts", 0))
        assertEquals(1, opt.slots("metal-parts", 1))
        assertEquals(1, opt.slots("metal-parts", 50))
        assertEquals(2, opt.slots("metal-parts", 51))
        assertEquals(0, opt.slots("metal-parts", -5))
    }

    @Test fun craftsWhenItSavesSlots() {
        // 51 metal (2 slots) + 51 chemicals (2 slots): crafting 1 ammo frees both partial stacks.
        val s = AppState(inv = mapOf("metal-parts" to 53, "chemicals" to 52), slots = 64)
        val p = opt.plan(s)
        assertTrue(p.crafts.isNotEmpty())
        assertTrue(p.afterCraft < p.before)
        val c = p.crafts.first()
        assertEquals("heavy-ammo", c.id)
        assertEquals(c.crafts * 10, c.makes)
    }

    @Test fun neverCraftsBelowReserve() {
        val s = AppState(inv = mapOf("metal-parts" to 53, "chemicals" to 52), goals = setOf("h_bench_2"), keep = mapOf("chemicals" to 52), slots = 64)
        val p = opt.plan(s)
        assertTrue(p.crafts.isEmpty())
        assertEquals(40 + 0, p.reserve["metal-parts"])
    }

    @Test fun doneGoalsDoNotReserve() {
        val s = AppState(goals = setOf("h_bench_2"), done = setOf("h_bench_2"))
        assertNull(opt.reserve(s)["metal-parts"])
    }

    @Test fun benchLevelBlocksCraft() {
        val s = AppState(inv = mapOf("metal-parts" to 53, "chemicals" to 52), bench = mapOf("workbench" to 0))
        assertTrue(opt.plan(s).crafts.isEmpty())
    }

    @Test fun neverSuggestIsRespected() {
        val s = AppState(inv = mapOf("metal-parts" to 53, "chemicals" to 52), never = setOf("heavy-ammo"))
        assertTrue(opt.plan(s).crafts.isEmpty())
    }

    @Test fun movesTrinketsToFurniture() {
        val s = AppState(inv = mapOf("rubber-duck" to 30, "rifle" to 2), furn = listOf(shelf), slots = 64)
        val p = opt.plan(s)
        assertEquals(30, p.moves["rubber-duck"])
        assertEquals(p.before - 2, p.afterMove)
        assertEquals(2, p.furnitureFree)
    }

    @Test fun alreadyStoredFurnitureCountsFirst() {
        val s = AppState(inv = mapOf("rubber-duck" to 30), out = mapOf("cheap-trinket" to 3), furn = listOf(shelf))
        val p = opt.plan(s)
        assertEquals(15, p.moves["rubber-duck"])
        assertEquals(0, p.furnitureFree)
    }

    @Test fun sellListCheapestPerSlotFirstAndMarksNeeded() {
        val s = AppState(inv = mapOf("rubber-duck" to 15, "cheap-trinket" to 5, "metal-parts" to 50), slots = 2)
        val p = opt.plan(s)
        assertEquals("cheap-trinket", p.sells.first().id)
        assertTrue(p.sells.first().neededToFit)
    }

    @Test fun recyclingEffectIsShown() {
        val s = AppState(inv = mapOf("toaster" to 3, "metal-parts" to 48))
        val sell = opt.plan(s).sells.single()
        assertEquals(mapOf("metal-parts" to 12), sell.recycleGets)
        assertEquals(0, sell.recycleNet) // frees 1, but metal goes from 1 to 2 slots
    }

    /** Security review finding 1: huge quantities must stay fast and bounded. */
    @Test(timeout = 5000) fun hugeQuantitiesStayFast() {
        val s = AppState(
            inv = mapOf("cheap-trinket" to Limits.MAX_QTY, "rifle" to Limits.MAX_QTY, "metal-parts" to Limits.MAX_QTY, "chemicals" to Limits.MAX_QTY),
            furn = List(10) { shelf.copy(uid = "s$it", slots = 999) } + Furniture("r", "Rack", 999, setOf(Accepts.WEAPONS)),
            slots = Limits.MAX_SLOTS,
        )
        val p = opt.plan(s)
        val grid = opt.grid(s, p)
        assertTrue(grid.size <= s.slots + 200)
        assertTrue(p.before > 0)
    }

    @Test fun gridIsCappedAndMarksOverflow() {
        val s = AppState(inv = mapOf("cheap-trinket" to 500), slots = 10)
        val g = opt.grid(s, opt.plan(s))
        assertEquals(210, g.size)
        assertTrue(g[10].over)
        assertFalse(g[9].over)
    }
}
