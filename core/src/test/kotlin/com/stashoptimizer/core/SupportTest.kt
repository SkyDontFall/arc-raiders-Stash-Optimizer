package com.stashoptimizer.core

import com.stashoptimizer.core.gamedata.BenchNames
import com.stashoptimizer.core.gamedata.GameDataBuilder
import com.stashoptimizer.core.gamedata.GameDataSources
import com.stashoptimizer.core.gamedata.LevelDto
import com.stashoptimizer.core.gamedata.ModuleDto
import com.stashoptimizer.core.gamedata.PhaseDto
import com.stashoptimizer.core.gamedata.ProjectDto
import com.stashoptimizer.core.gamedata.QuestDto
import com.stashoptimizer.core.model.Category
import com.stashoptimizer.core.model.Goal
import com.stashoptimizer.core.model.GoalGroup
import com.stashoptimizer.core.model.Goals
import com.stashoptimizer.core.model.Item
import com.stashoptimizer.core.model.OwnedFurniture
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.model.UserState
import com.stashoptimizer.core.paste.ItemMatcher
import com.stashoptimizer.core.paste.PasteParser
import com.stashoptimizer.core.paste.ReviewList
import com.stashoptimizer.core.plan.CellState
import com.stashoptimizer.core.plan.Optimizer
import com.stashoptimizer.core.plan.PlanInput
import com.stashoptimizer.core.plan.Reserve
import com.stashoptimizer.core.plan.StashGrid
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SupportTest {
    private val metal = Item("metal_parts", "Metal Parts", "Basic Material", value = 75, stackSize = 50)
    private val wires = Item("wires", "Wires", "Basic Material", value = 200, stackSize = 20)
    private val duck = Item("rubber_duck", "Rubber Duck", "Trinket", value = 1000, stackSize = 15)
    private val junk = Item("junk", "Broken Flashlight", "Recyclable", value = 100, stackSize = 5, recyclesInto = mapOf("metal_parts" to 2))

    @Test
    fun reserveSumsKeepAndActiveGoals() {
        val goal = Goal("q_x", GoalGroup.QUESTS, "X", mapOf("metal_parts" to 10, "wires" to 5))
        val r = Reserve.compute(keep = mapOf("metal_parts" to 20, "rope" to 0), activeGoals = listOf(goal))
        assertEquals(mapOf("metal_parts" to 30, "wires" to 5), r)
        assertEquals(mapOf("metal_parts" to 20), Reserve.compute(mapOf("metal_parts" to 20), emptyList()))
    }

    @Test
    fun doneGoalsAndRememberedMatches() {
        val s = StateOps.markDone(StateOps.tickGoal(UserState(), "h_refiner_1", true), "h_refiner_1", true)
        assertEquals(setOf("h_refiner_1"), s.goals)
        assertEquals(setOf("h_refiner_1"), s.doneGoals)
        assertEquals(emptySet<String>(), StateOps.markDone(s, "h_refiner_1", false).doneGoals)
        val m = StateOps.rememberMatch(s, ItemMatcher.nameKey("Shiny Metal"), "metal_parts")
        assertEquals("metal_parts", ItemMatcher(listOf(metal, wires), m.idOverrides).match(null, "shiny  metal"))
        assertEquals("wires", ItemMatcher(listOf(metal, wires), mapOf("odd_id" to "wires")).match("odd_id", "Something Else"))
        // A remembered choice for an item that no longer exists is ignored.
        assertNull(ItemMatcher(listOf(metal), mapOf("odd_id" to "gone")).match("odd_id", "Zzz"))
    }

    @Test
    fun goalsFollowPrototypeIds() {
        val g = Goals.build(
            listOf(ModuleDto("refiner", "Refiner", 1, listOf(LevelDto(1, mapOf("metal_parts" to 1)), LevelDto(2)))),
            listOf(ProjectDto("exp", "Expedition", listOf(PhaseDto(1, "Foundation", mapOf("wires" to 1))))),
            listOf(QuestDto("q1", "Quest One", mapOf("wires" to 2)), QuestDto("q2", "Nothing needed")),
        )
        assertEquals(listOf("h_refiner_1", "p_exp_1", "q_q1"), g.map { it.id })
        assertEquals("Expedition, phase 1: Foundation", g[1].name)
        assertEquals("Refiner level 1", g[0].name)
    }

    @Test
    fun matcherTiers() {
        val m = ItemMatcher(listOf(metal, wires, duck))
        assertEquals("wires", m.match("wires", null))
        assertEquals("metal_parts", m.match("metal-parts", null))
        val mf = ItemMatcher(listOf(Item("metal-parts", "Metal Parts", "Basic Material"), Item("rascal", "Rascal", "Weapon")))
        assertEquals("metal-parts", mf.match("metal_parts", null))
        assertEquals("rascal", mf.match("rascal_i", "Rascal I"))
        assertEquals("metal_parts", m.match(null, "Metal Parts"))
        assertEquals("metal_parts", m.match(null, "metal part"))
        assertEquals("rubber_duck", m.match(null, "Rubber Ducks"))
        assertEquals("rubber_duck", m.match(null, "Yellow Rubber Duck"))
        assertNull(m.match(null, "Duck Hunt Machine Gun"))
        assertNull(m.match(null, ""))
    }

    @Test
    fun pasteFormats() {
        val m = ItemMatcher(listOf(metal, wires, duck))
        val rows = PasteParser.parse("Metal Parts 87\n12 x Wires\nRubber Duck: 3\nMystery Box 2\nWires x4", m)
        val review = ReviewList.of(rows)
        assertEquals(mapOf("metal_parts" to 87, "wires" to 16, "rubber_duck" to 3), review.rows)
        assertEquals(listOf("Mystery Box"), review.unmatched)
        val j = ReviewList.of(PasteParser.parse("""[{"id":"wires","qty":2},{"name":"Wires","count":3},{"itemId":"metal_parts"}]""", m))
        assertEquals(mapOf("wires" to 5, "metal_parts" to 1), j.rows)
        assertEquals(emptyList<Any>(), PasteParser.parse("   ", m))
    }

    @Test
    fun stateOpsFollowPlan() {
        val items = listOf(junk, metal, duck)
        val s = UserState(inventory = mapOf("rubber_duck" to 20, "junk" to 5), furniture = listOf(OwnedFurniture(1, "battered_stash")))
        val p = Optimizer.plan(PlanInput(items, s.inventory, ownedFurniture = s.furniture, capacity = 64))
        val moved = StateOps.applyMoves(s, p)
        // Like the prototype: the partial stack moves, the full stack stays.
        assertEquals(mapOf("rubber_duck" to 5), moved.stored)
        assertEquals(15, moved.inventory["rubber_duck"])
        val back = StateOps.unstore(moved, "rubber_duck")
        assertEquals(20, back.inventory["rubber_duck"])
        assertEquals(emptyMap<String, Int>(), back.stored)
        val rec = StateOps.recycled(s, junk, 5)
        assertEquals(mapOf("rubber_duck" to 20, "metal_parts" to 10), rec.inventory)
        assertEquals(20, StateOps.keepAll(s, "rubber_duck").keep["rubber_duck"])
        assertEquals(mapOf("rubber_duck" to 21, "junk" to 5), StateOps.addQty(s, "rubber_duck", 1).inventory)
        assertEquals(mapOf("junk" to 5), StateOps.setQty(s, "rubber_duck", 0).inventory)
        assertEquals(mapOf("wires" to 1), StateOps.load(s, mapOf("wires" to 1), replace = true).inventory)
        assertEquals(3, StateOps.load(s, mapOf("wires" to 3), replace = false).inventory.size)
    }

    @Test
    fun gridShowsFreedAndOver() {
        val items = listOf(metal, duck).associateBy { it.id }
        val cells = StashGrid.cells(items, before = mapOf("metal_parts" to 100, "rubber_duck" to 15), after = mapOf("metal_parts" to 50), capacity = 2)
        assertEquals(3, cells.size)
        assertEquals(CellState.NORMAL, cells[0].state)
        assertEquals(Category.MATERIALS, cells[0].category)
        assertEquals(CellState.FREED, cells[1].state)
        assertEquals(CellState.OVER, cells[2].state)
        val empty = StashGrid.cells(items, emptyMap(), emptyMap(), 4)
        assertEquals(List(4) { CellState.EMPTY }, empty.map { it.state })
    }

    @Test
    fun buildsFromMetaForgeAndCommunityData() {
        fun o(t: String) = Json.parseToJsonElement(t) as JsonObject
        val ammo = o("""{"id":"light-ammo","name":"Light Ammo","item_type":"Ammunition","rarity":"Common","value":4,
            "workbench":"Workbench","stat_block":{"stackSize":100},"components":[{"quantity":3,"component":{"id":"metal-parts"}}],
            "relationships":{"recipes":[{"outputQuantity":25,"station":"Workbench"}]}}""")
        val gun = o("""{"id":"rascal","name":"Rascal","item_type":"Weapon","value":7000,"workbench":"Gunsmith III",
            "components":[{"quantity":2,"component":{"id":"metal-parts"}},{"quantity":1,"component":{"id":"unknown-thing"}}]}""")
        val duck = o("""{"id":"rubber-duck","name":"Rubber Duck","item_type":"Trinket","value":1000,"stat_block":{"stackSize":15},
            "recycle_components":[{"quantity":1,"component":{"id":"metal-parts"}}]}""")
        val metal = o("""{"id":"metal-parts","name":"Metal Parts","item_type":"Basic Material","value":75,"stat_block":{"stackSize":50}}""")
        val hat = o("""{"id":"hat","name":"Hat","item_type":"Cosmetic"}""")
        val quest = o("""{"id":"ducks","name":"Ducks","required_items":[{"item_id":"rubber-duck","quantity":3},{"item_id":"nope","quantity":1}]}""")
        val hideout = o("""{"id":"refiner","name":{"en":"Refiner"},"maxLevel":3,"levels":[{"level":1,"requirementItemIds":[{"itemId":"metal_parts","quantity":60},{"itemId":"unknown","quantity":2}]}]}""")
        val gunsmith = o("""{"id":"weapon_bench","name":"Gunsmith","maxLevel":3,"levels":[]}""")
        val p1 = o("""{"id":"p","name":{"en":"P"},"phases":[{"name":{"en":"One"},"requirementItemIds":[{"itemId":"rubber_duck","quantity":5}]}]}""")
        val off = o("""{"id":"off","disabled":true,"phases":[]}""")
        val r = GameDataBuilder.build(GameDataSources(listOf(ammo, gun, duck, metal, hat), listOf(quest), listOf(hideout, gunsmith), listOf(p1, off), "2026-12-19"))
        val gd = r.data
        assertEquals(listOf("light-ammo", "metal-parts", "rascal", "rubber-duck"), gd.items.map { it.id })
        val a = gd.items.first().toItem()
        assertEquals(listOf("workbench"), a.benches)
        assertEquals(25, a.craftQuantity)
        assertEquals(100, a.stackSize)
        val g = gd.items.first { it.id == "rascal" }.toItem()
        assertEquals(listOf("weapon_bench"), g.benches)
        assertEquals(3, g.benchLevel)
        assertEquals(mapOf("metal-parts" to 2), g.recipe)
        assertEquals(mapOf("metal-parts" to 1), gd.items.first { it.id == "rubber-duck" }.recyclesInto)
        assertEquals(mapOf("metal-parts" to 60), gd.modules.first { it.id == "refiner" }.levels.single().req)
        assertEquals(setOf("unknown"), r.unmatchedCommunityIds)
        assertEquals("Refiner", gd.benches["refiner"])
        assertEquals("In raid", gd.benches["in_raid"])
        assertEquals(listOf("p"), gd.projects.map { it.id })
        assertEquals(mapOf("rubber-duck" to 5), gd.projects.single().phases.single().req)
        assertEquals("One", gd.projects.single().phases.single().name)
        assertEquals(mapOf("rubber-duck" to 3), gd.quests.single().req)
        assertNull(gd.items.first { it.id == "metal-parts" }.recipe)
    }

    @Test
    fun readsMetaForgeBenchNames() {
        val b = BenchNames(mapOf("equipment_bench" to "Gear Bench", "med_station" to "Medical Lab"))
        assertEquals(BenchNames.Bench(listOf("weapon_bench"), 3), b.parse("Gunsmith III"))
        assertEquals(BenchNames.Bench(listOf("weapon_bench"), 2), b.parse("Weapon Bench 2"))
        assertEquals(BenchNames.Bench(listOf("med_station"), 1), b.parse("Med Stations 1"))
        assertEquals(BenchNames.Bench(listOf("workbench", "med_station"), 1), b.parse("Basic Bench or Med Station 1"))
        assertEquals(BenchNames.Bench(listOf("equipment_bench"), 3), b.parse("Gear Bench Level 3"))
        assertEquals(BenchNames.Bench(listOf("explosives_bench"), 1), b.parse("Explosive Bench 1"))
        assertNull(b.parse(""))
        assertNull(b.parse("Somewhere Else"))
    }
}
