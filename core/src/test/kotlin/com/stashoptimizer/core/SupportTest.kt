package com.stashoptimizer.core

import com.stashoptimizer.core.gamedata.GameDataParser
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
import com.stashoptimizer.core.plan.ArcProgress
import com.stashoptimizer.core.plan.CellState
import com.stashoptimizer.core.plan.Needs
import com.stashoptimizer.core.plan.Optimizer
import com.stashoptimizer.core.plan.PlanInput
import com.stashoptimizer.core.plan.QuestState
import com.stashoptimizer.core.plan.Reserve
import com.stashoptimizer.core.plan.StashGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SupportTest {
    private val metal = Item("metal_parts", "Metal Parts", "Basic Material", value = 75, stackSize = 50)
    private val wires = Item("wires", "Wires", "Basic Material", value = 200, stackSize = 20)
    private val duck = Item("rubber_duck", "Rubber Duck", "Trinket", value = 1000, stackSize = 15)
    private val junk = Item("junk", "Broken Flashlight", "Recyclable", value = 100, stackSize = 5, recyclesInto = mapOf("metal_parts" to 2))

    @Test
    fun reserveTakesMaxOfArcAndOwnNeeds() {
        val goal = Goal("q_x", GoalGroup.QUESTS, "X", mapOf("metal_parts" to 10, "wires" to 5))
        val r = Reserve.compute(
            keep = mapOf("metal_parts" to 20, "rope" to 0),
            tickedGoals = listOf(goal),
            arcNeeds = mapOf("metal_parts" to 25, "wires" to 50),
            useArcNeeds = true,
        )
        assertEquals(mapOf("metal_parts" to 30, "wires" to 50), r)
        val off = Reserve.compute(mapOf("metal_parts" to 20), listOf(goal), mapOf("wires" to 50), useArcNeeds = false)
        assertEquals(mapOf("metal_parts" to 30, "wires" to 5), off)
    }

    @Test
    fun needsFromArcProgress() {
        val modules = listOf(
            ModuleDto("refiner", "Refiner", 3, listOf(LevelDto(1, mapOf("metal_parts" to 10)), LevelDto(2, mapOf("wires" to 4)))),
            ModuleDto("med_station", "Medical Lab", 3, listOf(LevelDto(1, mapOf("metal_parts" to 7)))),
        )
        val quests = listOf(QuestDto("a", "A", mapOf("wires" to 1)), QuestDto("b", "B", mapOf("wires" to 2)), QuestDto("c", "C", mapOf("wires" to 8)))
        val projects = listOf(ProjectDto("p", "P", listOf(PhaseDto(1, "", mapOf("metal_parts" to 100)), PhaseDto(2, "", mapOf("metal_parts" to 50, "wires" to 3)))))
        val need = Needs.compute(
            ArcProgress(
                moduleLevels = mapOf("refiner" to 1, "med_station" to 1),
                quests = mapOf("a" to QuestState.OPEN, "b" to QuestState.COMPLETED, "c" to QuestState.LOCKED),
                projectPhasesDone = mapOf("p" to 1),
                projectContributed = mapOf("p" to mapOf("metal_parts" to 20)),
            ),
            modules, quests, projects,
        )
        // refiner L2 (wires 4) + quest a (wires 1) + project phase 2 (metal 50-20, wires 3); med station is maxed in data.
        assertEquals(mapOf("wires" to 8, "metal_parts" to 30), need)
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
    fun parsesRaidTheoryFiles() {
        val item = """{"id":"light_ammo","name":{"en":"Light Ammo","de":"x"},"type":"Ammunition","rarity":"Common","value":4,
            "stackSize":100,"recipe":{"metal_parts":3},"craftBench":["workbench","in_raid"],"stationLevelRequired":1,"craftQuantity":25}"""
        val duckFile = """{"id":"rubber_duck","name":{"en":"Rubber Duck"},"type":"Trinket","value":1000,"stackSize":15,"recyclesInto":{"metal_parts":1}}"""
        val metalFile = """{"id":"metal_parts","name":{"en":"Metal Parts"},"type":"Basic Material","value":75,"stackSize":50}"""
        val hideout = """{"id":"refiner","name":{"en":"Refiner"},"maxLevel":3,"levels":[{"level":1,"requirementItemIds":[{"itemId":"metal_parts","quantity":60},{"itemId":"unknown","quantity":2}]}]}"""
        val quest = """{"id":"q","name":{"en":"Ducks"},"requiredItemIds":[{"itemId":"rubber_duck","quantity":3}]}"""
        val projects = """[{"id":"p","name":{"en":"P"},"phases":[{"name":{"en":"One"},"requirementItemIds":[{"itemId":"metal_parts","quantity":5}]}]},{"id":"off","disabled":true,"phases":[]}]"""
        val gd = GameDataParser.parse(listOf(item, duckFile, metalFile, "not json"), listOf(hideout), listOf(quest), projects, "2026-12-19")
        assertEquals(listOf("light_ammo", "metal_parts", "rubber_duck"), gd.items.map { it.id })
        val ammo = gd.items.first().toItem()
        assertEquals(listOf("workbench"), ammo.benches)
        assertEquals(25, ammo.craftQuantity)
        assertEquals(mapOf("metal_parts" to 60), gd.modules.single().levels.single().req)
        assertEquals("Refiner", gd.benches["refiner"])
        assertEquals("In raid", gd.benches["in_raid"])
        assertEquals(listOf("p"), gd.projects.map { it.id })
        assertEquals("One", gd.projects.single().phases.single().name)
        assertEquals(mapOf("rubber_duck" to 3), gd.quests.single().req)
        assertNull(gd.items.first { it.id == "metal_parts" }.recipe)
    }
}
