package com.stashoptimizer.core

import com.stashoptimizer.core.model.Accepts
import com.stashoptimizer.core.model.FurnitureType
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.core.model.OwnedFurniture
import com.stashoptimizer.core.model.Slots
import com.stashoptimizer.core.model.StashSize
import com.stashoptimizer.core.plan.Optimizer
import com.stashoptimizer.core.plan.PlanInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerTest {
    private val metal = Item("metal", "Metal Parts", "Basic Material", value = 75, stackSize = 50)
    private val chem = Item("chem", "Chemicals", "Basic Material", value = 50, stackSize = 50)
    private val ammo = Item(
        "ammo", "Light Ammo", "Ammunition", value = 4, stackSize = 100,
        recipe = mapOf("metal" to 3, "chem" to 2), benches = listOf("workbench"), benchLevel = 1, craftQuantity = 25,
    )
    private val gun = Item("gun", "Ferro I", "Battle Rifle", value = 500, stackSize = 1, recipe = mapOf("metal" to 5))
    private val duck = Item("duck", "Rubber Duck", "Trinket", value = 1000, stackSize = 15)
    private val vase = Item("vase", "Vase", "Trinket", value = 3000, stackSize = 3)
    private val junk = Item("junk", "Broken Flashlight", "Recyclable", value = 100, stackSize = 5, recyclesInto = mapOf("metal" to 2))
    private val lemon = Item("lemon", "Lemon", "Nature", value = 600, stackSize = 10)
    private val all = listOf(ammo, chem, duck, gun, junk, lemon, metal, vase)

    private fun input(inv: Map<String, Int>, cap: Int = 100, block: PlanInput.() -> PlanInput = { this }) =
        PlanInput(items = all, inventory = inv, capacity = cap).block()

    @Test
    fun slotsRoundUp() {
        assertEquals(0, Slots.of(50, 0))
        assertEquals(0, Slots.of(50, -3))
        assertEquals(1, Slots.of(50, 1))
        assertEquals(1, Slots.of(50, 50))
        assertEquals(2, Slots.of(50, 51))
        assertEquals(7, Slots.of(0, 7)) // a broken stack size counts as 1
    }

    @Test
    fun stashSizeLevels() {
        assertEquals(64, StashSize.forLevel(1))
        assertEquals(88, StashSize.forLevel(2))
        assertEquals(280, StashSize.forLevel(10))
        assertEquals(280, StashSize.forLevel(14))
        assertEquals(10, StashSize.levels.size)
        assertEquals(3, StashSize.levelOf(112))
        assertNull(StashSize.levelOf(100))
    }

    @Test
    fun craftsWhenItFreesSlots() {
        // 51 metal (2 slots) + 2 chem (1 slot) -> one craft uses 3 metal, 2 chem: metal 48 (1), chem 0, ammo 25 (1).
        val p = Optimizer.plan(input(mapOf("metal" to 51, "chem" to 2)))
        assertEquals(3, p.before)
        assertEquals(1, p.crafts.size)
        val c = p.crafts.single()
        assertEquals("ammo", c.itemId)
        assertEquals(1, c.crafts)
        assertEquals(25, c.makes)
        assertEquals(mapOf("metal" to 3, "chem" to 2), c.uses)
        assertEquals(1, c.slotsSaved)
        assertEquals(2, p.afterCraft)
        assertNull(c.recycleBack)
        assertEquals(3 * 75 + 2 * 50, c.valueBefore)
        assertEquals(100, c.valueAfter)
        assertTrue(c.bigValueDrop)
    }

    @Test
    fun neverCraftsBelowReserve() {
        val p = Optimizer.plan(input(mapOf("metal" to 51, "chem" to 2)) { copy(reserve = mapOf("chem" to 1)) })
        assertTrue(p.crafts.isEmpty())
        assertEquals(p.before, p.afterCraft)
    }

    @Test
    fun respectsNeverListAndBenchLevel() {
        val inv = mapOf("metal" to 51, "chem" to 2)
        assertTrue(Optimizer.plan(input(inv) { copy(never = setOf("ammo")) }).crafts.isEmpty())
        assertTrue(Optimizer.plan(input(inv) { copy(benchLevels = mapOf("workbench" to 0)) }).crafts.isEmpty())
        assertEquals(1, Optimizer.plan(input(inv) { copy(benchLevels = mapOf("workbench" to 1)) }).crafts.size)
        // Unknown bench level is allowed.
        assertEquals(1, Optimizer.plan(input(inv) { copy(benchLevels = mapOf("refiner" to 0)) }).crafts.size)
    }

    @Test
    fun weaponsOnlyWithGearSwitch() {
        val inv = mapOf("metal" to 5)
        assertTrue(Optimizer.plan(input(inv)).crafts.isEmpty())
        // 5 metal (1 slot) -> 1 gun (1 slot): no saving, so still nothing.
        assertTrue(Optimizer.plan(input(inv) { copy(includeGear = true) }).crafts.isEmpty())
        assertTrue(Optimizer.isCandidate(gun, input(inv) { copy(includeGear = true) }))
        assertFalse(Optimizer.isCandidate(gun, input(inv)))
    }

    @Test
    fun movesTrinketsToFurnitureAboveReserve() {
        val inv = mapOf("duck" to 31, "vase" to 4) // ducks: 3 slots, vases: 2 slots
        val owned = listOf(OwnedFurniture(1, "battered_den_shelf")) // 2 trinket slots
        val p = Optimizer.plan(input(inv) { copy(ownedFurniture = owned, reserve = mapOf("duck" to 16)) })
        // Duck reserve 16 needs 2 stacks, so 1 duck stack may move; vases may move both.
        assertEquals(5, p.before)
        val load = p.furniture.single()
        assertEquals(2, load.slotsFilled)
        assertEquals(0, p.furnitureFree)
        assertEquals(3, p.afterMove)
        assertTrue((p.inventoryAfter["duck"] ?: 0) >= 16)
    }

    @Test
    fun storedItemsUseFurnitureFirst() {
        val owned = listOf(OwnedFurniture(1, "battered_den_shelf"))
        val p = Optimizer.plan(input(mapOf("duck" to 15)) { copy(ownedFurniture = owned, stored = mapOf("vase" to 6)) })
        assertTrue(p.moves.isEmpty())
        assertEquals(2, p.furniture.single().slotsFilled)
        assertEquals(1, p.afterMove)
    }

    @Test
    fun picksTheMostSpecificFurniture() {
        val owned = listOf(OwnedFurniture(1, "diner_cupboard"), OwnedFurniture(2, "battered_stash"))
        val p = Optimizer.plan(input(mapOf("duck" to 15)) { copy(ownedFurniture = owned) })
        // Ducks go into the trinket-only Battered Stash, keeping the Diner Cupboard free for recyclables and food.
        assertEquals(mapOf("duck" to 15), p.furniture.first { it.type.key == "battered_stash" }.items)
        assertTrue(p.furniture.first { it.type.key == "diner_cupboard" }.items.isEmpty())
    }

    @Test
    fun customFurnitureTypeWorks() {
        val shed = FurnitureType("shed", "Shed", 3, setOf(Accepts.SCRAPPY_FOOD))
        val lemonItem = lemon.copy(id = "lemon")
        val p = Optimizer.plan(
            PlanInput(
                items = all - lemon + lemonItem, inventory = mapOf("lemon" to 25), capacity = 64,
                furnitureTypes = FurnitureType.DEFAULTS + shed, ownedFurniture = listOf(OwnedFurniture(1, "shed")),
            ),
        )
        assertEquals(mapOf("lemon" to 25), p.furniture.single().items)
        assertEquals(0, p.afterMove)
    }

    @Test
    fun sellsCheapestPerSlotFirstAndMarksWhatIsNeeded() {
        val inv = mapOf("duck" to 30, "vase" to 3, "junk" to 10, "metal" to 50)
        val p = Optimizer.plan(input(inv, cap = 3))
        assertEquals(listOf("junk", "vase", "duck"), p.sells.map { it.itemId }) // 100/slot, 3000/slot, 15000/slot
        assertEquals(6, p.afterMove)
        // 3 over: junk frees 2, vase frees 1, so the ducks aren't needed.
        assertEquals(listOf(true, true, false), p.sells.map { it.neededToFit })
        val j = p.sells.first()
        assertEquals(mapOf("metal" to 20), j.recycleGets)
        assertEquals(1, j.recycleNet) // 2 junk slots out, 1 metal slot in
        assertNull(p.sells.first { it.itemId == "vase" }.recycleNet)
    }

    @Test
    fun stopsMarkingOnceUnderCapacity() {
        val p = Optimizer.plan(input(mapOf("junk" to 10, "duck" to 30), cap = 3))
        assertEquals(listOf(true, false), p.sells.map { it.neededToFit })
    }

    @Test
    fun emptyStashIsEmptyPlan() {
        val p = Optimizer.plan(input(emptyMap()))
        assertEquals(0, p.before)
        assertEquals(0, p.afterMove)
        assertTrue(p.crafts.isEmpty() && p.sells.isEmpty())
    }
}
