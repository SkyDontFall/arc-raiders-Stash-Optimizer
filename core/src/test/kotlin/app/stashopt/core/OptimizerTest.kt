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
            GameItem("vase", "Cheap Trinket", "Trinket", v = 10, s = 1),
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
        val s = AppState(inv = mapOf("rubber-duck" to 30), out = mapOf("vase" to 3), furn = listOf(shelf))
        val p = opt.plan(s)
        assertEquals(15, p.moves["rubber-duck"])
        assertEquals(0, p.furnitureFree)
    }

    @Test fun sellListCheapestPerSlotFirstAndMarksNeeded() {
        val s = AppState(inv = mapOf("rubber-duck" to 15, "vase" to 5, "metal-parts" to 50), slots = 2)
        val p = opt.plan(s)
        assertEquals("vase", p.sells.first().id)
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
            inv = mapOf("vase" to Limits.MAX_QTY, "rifle" to Limits.MAX_QTY, "metal-parts" to Limits.MAX_QTY, "chemicals" to Limits.MAX_QTY),
            furn = List(10) { shelf.copy(uid = "s$it", slots = 999) } + Furniture("r", "Rack", 999, setOf(Accepts.WEAPONS)),
            slots = Limits.MAX_SLOTS,
        )
        val p = opt.plan(s)
        assertTrue(opt.map(s, p, after = false).groups.sumOf { it.slots.size } <= s.slots + 200)
        assertTrue(p.before > 0)
    }

    /** A kit is made from boards: boards made in this plan are left for the next plan. */
    @Test fun madeItemsAreNotSpentInTheSamePlan() {
        val d = GameData(listOf(
            GameItem("wire", "Wire", "Basic Material", s = 10),
            GameItem("board", "Board", "Refined Material", s = 10, rc = mapOf("wire" to 5)),
            GameItem("kit", "Kit", "Quick Use", s = 10, rc = mapOf("board" to 1)),
        ), emptyList(), emptyMap())
        val s = AppState(inv = mapOf("wire" to 11, "board" to 1, "kit" to 1))
        val p = Optimizer(d).plan(s)
        assertEquals(listOf("board"), p.crafts.map { it.id })
        val next = Optimizer(d).plan(PlanSteps.craft(s, p.crafts))
        assertEquals(mapOf("board" to 2), next.crafts.single().uses)
    }

    /** Real game data, random stashes: craft steps done in any order end at the plan's stash. */
    @Test fun craftStepsWorkInAnyOrder() {
        val real = GameDataBuilder.decode(java.io.File("../app/src/main/assets/gamedata.json").readText())
        val o = Optimizer(real)
        val rnd = kotlin.random.Random(7)
        val ids = real.items.filter { it.t !in Types.HIDDEN }.map { it.id }
        var several = 0
        repeat(300) {
            val s = AppState(inv = ids.shuffled(rnd).take(120).associateWith { rnd.nextInt(1, 200) }, gear = it % 2 == 0)
            val p = o.plan(s)
            if (p.crafts.size > 1) several++
            for (order in listOf(p.crafts, p.crafts.reversed(), p.crafts.shuffled(rnd)))
                assertEquals(p.after, order.fold(s) { a, c -> PlanSteps.craft(a, listOf(c)) }.inv)
        }
        assertTrue("only $several plans with several crafts", several > 30)
    }

    @Test fun movingOnePieceLeavesTheOthers() {
        val s = AppState(inv = mapOf("rubber-duck" to 30, "rifle" to 2), furn = listOf(shelf, Furniture("r", "Rack", 4, setOf(Accepts.WEAPONS))))
        val p = opt.plan(s)
        val a = PlanSteps.move(s, p.furniture.first { it.furniture.uid == "s1" }.items)
        assertEquals(mapOf("rifle" to 2), a.inv); assertEquals(mapOf("rubber-duck" to 30), a.out)
        assertEquals(p.after, PlanSteps.move(s, p.moves).inv)
        // More than the stash has: only what is there moves.
        assertEquals(mapOf("rifle" to 2), PlanSteps.move(s, mapOf("rifle" to 9)).out)
    }

    @Test fun arcCountShiftsNowAndAfter() {
        val s = AppState(inv = mapOf("vase" to 4, "rifle" to 1), slots = 10, arcUsed = 9, furn = listOf(shelf))
        val p = opt.plan(s)
        assertEquals(5, p.before)
        assertEquals(4, p.offset)
        assertEquals(9, p.usedNow)
        assertEquals(p.afterMove + 4, p.usedAfter)
    }

    @Test fun stashMapGroupsAndMarks() {
        val s = AppState(inv = mapOf("vase" to 4, "rifle" to 1, "metal-parts" to 10), slots = 4, furn = listOf(shelf), arcUsed = 8)
        val p = opt.plan(s)
        val now = opt.map(s, p, after = false)
        assertEquals(listOf(StashCategory.WEAPONS, StashCategory.MATERIALS, StashCategory.TRINKETS, null), now.groups.map { it.category })
        assertEquals(4, now.groups.first { it.category == StashCategory.TRINKETS }.slots.count { it.mark == SlotMark.MOVED })
        assertEquals(2, now.groups.last().slots.size) // 8 counted by ARC Tracker, 6 by the app
        assertEquals(8, now.used); assertEquals(4, now.over)
        assertEquals(4, now.groups.flatMap { it.slots }.count { it.over })
        val after = opt.map(s, p, after = true)
        assertNull(after.groups.firstOrNull { it.category == StashCategory.TRINKETS })
        assertEquals(4, after.used); assertEquals(0, after.over)
    }

    @Test(timeout = 5000) fun stashMapIsCapped() {
        val s = AppState(inv = mapOf("vase" to 5000), slots = 10)
        val m = opt.map(s, opt.plan(s), after = false)
        assertEquals(210, m.groups.sumOf { it.slots.size })
    }

    /** Learned blueprints, designs and stencils are sold first; unlearned, researched or kept ones are not. */
    @Test fun sellsWhatIsAlreadyLearned() {
        val d = data.copy(items = data.items + GameItem("bp", "A Blueprint", "Blueprint", v = 5000) +
            GameItem("de", "B Design", "Design", v = 5000) + GameItem("st", "C Stencil", "Stencil", v = 5000) + GameItem("tri", "Cheap", "Trinket", v = 1),
            goals = data.goals + Goal("r_de", Groups.RESEARCH, "B Design", emptyMap(), k = "design"))
        val s = AppState(inv = mapOf("bp" to 2, "de" to 1, "st" to 1, "tri" to 1), done = setOf("r_de"))
        fun sells(s: AppState) = Optimizer(d).plan(s).sells.map { it.id to it.qty }
        assertEquals(listOf("tri" to 1), sells(s))
        val all = s.copy(learned = setOf("bp"), learnedByHand = setOf("de", "st"))
        assertEquals(setOf("bp" to 2, "de" to 1, "st" to 1), sells(all).take(3).toSet())
        assertEquals("tri" to 1, sells(all).last())
        assertEquals(1, Optimizer(d).plan(all.copy(keep = mapOf("bp" to 1))).sells.single { it.id == "bp" }.qty)
        // A learned id that isn't a blueprint, design or stencil (the item a blueprint makes) is never sold for it.
        assertTrue(Optimizer(d).plan(AppState(inv = mapOf("anvil-i" to 1), learned = setOf("anvil-i"))).sells.isEmpty())
    }

    @Test fun onlyCraftsWithLearnedBlueprints() {
        val d = data.copy(items = data.items + GameItem("heavy-ammo-bp", "Heavy Ammo Blueprint", "Blueprint") +
            GameItem("anvil-bp", "Anvil Blueprint", "Blueprint") + GameItem("anvil-i", "Anvil I", "Weapon") + GameItem("anvil-ii", "Anvil II", "Weapon"))
        val s = AppState(inv = mapOf("metal-parts" to 52, "chemicals" to 2))
        fun crafts(learned: Set<String>) = Optimizer(d).plan(s.copy(learned = learned)).crafts.map { it.id }
        assertEquals(listOf("heavy-ammo"), crafts(emptySet())) // nothing synced yet: nothing locked
        assertEquals(emptyList<String>(), crafts(setOf("other")))
        assertEquals(listOf("heavy-ammo"), crafts(setOf("heavy-ammo")))
        assertTrue(d.blueprintMissing(d.byId.getValue("anvil-i"), setOf("other")))
        assertFalse(d.blueprintMissing(d.byId.getValue("anvil-ii"), setOf("other")))
        assertFalse(d.blueprintMissing(d.byId.getValue("metal-parts"), setOf("other")))
    }

    @Test fun craftWithoutMaterialsMakesNothing() {
        val s = AppState(inv = mapOf("metal-parts" to 52, "chemicals" to 2))
        val once = PlanSteps.craft(s, opt.plan(s).crafts)
        assertTrue((once.inv["heavy-ammo"] ?: 0) > 0)
        assertEquals(once, PlanSteps.craft(once, opt.plan(s).crafts))
    }
}
