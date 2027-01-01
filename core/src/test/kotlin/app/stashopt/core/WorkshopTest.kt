package app.stashopt.core

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class WorkshopTest {
    private val bundled = Workshop.parseBundled(File("../app/src/main/assets/arctracker.json").readText())

    @Test fun bundledHasNewStationsAndResearch() {
        val rs = bundled.stations.first { it.id == "research_station" }
        assertEquals(4, rs.levels.size)
        assertEquals("Needs 4 Outpost rooms", bundled.stations.first { it.id == "weapon_bench" }.levels.first { it.l == 4 }.pre)
        assertEquals(124, bundled.research.size)
        assertEquals(1000, bundled.rp["frigate_diagnostic_node"])
        assertTrue(bundled.stations.any { it.id == "workbench" && it.levels.isEmpty() })
    }

    @Test fun hideoutRaidTheoryShape() {
        val mods = (1..6).joinToString(",") { i ->
            """{"id":"m$i","name":{"en":"Mod $i"},"levels":[{"level":1,"requirementItemIds":[{"itemId":"metal_parts","quantity":5}]},{"level":2,"requirementItemIds":[{"itemId":"wires","quantity":2}]},{"level":3,"requirementItemIds":[]}]}"""
        }
        val st = Workshop.parseHideout("[$mods]")
        assertNotNull(st); assertEquals(6, st!!.size); assertEquals(mapOf("metal_parts" to 5), st[0].levels[0].req)
    }

    @Test fun hideoutUnreadableGivesNull() {
        assertNull(Workshop.parseHideout("""{"data":"nope"}"""))
        assertNull(Workshop.parseHideout("not json"))
        // Too few stations to trust.
        assertNull(Workshop.parseHideout("""[{"id":"a","name":"A","levels":[{"level":1,"requirements":[{"id":"x","amount":1}]}]}]"""))
    }

    @Test fun hostileQuantitiesDropped() {
        val mods = (1..6).joinToString(",") { i ->
            """{"id":"m$i","name":"M","levels":[{"level":1,"items":[{"id":"a","quantity":1e12},{"id":"BAD ID","quantity":1},{"id":"b","quantity":3}]},{"level":2,"items":[]},{"level":3,"items":[]},{"level":99,"items":[]}]}"""
        }
        val st = Workshop.parseHideout("[$mods]")!!
        assertEquals(mapOf("b" to 3), st[0].levels[0].req)
        assertTrue(st[0].levels.none { it.l == 99 })
    }

    @Test fun mergeKeepsPrerequisites() {
        val upd = listOf(WsStation("weapon_bench", "Gunsmith", listOf(WsLevel(4, mapOf("radial_press" to 5), null)), null))
        val m = Workshop.merge(bundled, upd, null, 1)
        val l4 = m.stations.first { it.id == "weapon_bench" }.levels.single()
        assertEquals(5, l4.req["radial_press"]); assertEquals("Needs 4 Outpost rooms", l4.pre)
        assertEquals(bundled.projects, m.projects)
    }

    @Test fun userHideoutShapes() {
        val st = listOf(Station("weapon_bench", "Gunsmith", 4), Station("refiner", "Refiner", 3))
        assertEquals(mapOf("weapon_bench" to 3, "refiner" to 1),
            Workshop.parseUserHideout("""{"data":[{"moduleId":"weapon_bench","currentLevel":3},{"moduleId":"refiner","level":1},{"moduleId":"nope","level":2}]}""", st))
        assertEquals(mapOf("refiner" to 2), Workshop.parseUserHideout("""{"data":{"refiner":2,"weapon_bench":50}}""", st))
        assertNull(Workshop.parseUserHideout("""{"data":[]}""", st))
    }

    @Test fun handInSuggestedAboveReserve() {
        val items = listOf(GameItem("battered-paperback", "Battered Paperback", "Research Item", s = 5, rp = 50), GameItem("planks", "Planks", "Basic Material", s = 50))
        val goal = Goal("h_research_station_1", Groups.WORKSHOP, "Research Station level 1", mapOf("battered-paperback" to 5), st = "research_station", lv = 1)
        val d = GameData(items, listOf(goal), emptyMap())
        val s = AppState(inv = mapOf("battered-paperback" to 12), goals = setOf(goal.id))
        val p = Optimizer(d).plan(s)
        assertEquals(1, p.handIn.size); assertEquals(7, p.handIn[0].qty); assertEquals(350, p.handIn[0].points)
        assertTrue(Optimizer(d).plan(s.copy(bench = mapOf("research_station" to 0))).handIn.isEmpty())
        assertTrue(p.sells.none { it.id == "battered-paperback" })
    }

    @Test fun aLowerStationLevelReopensItsUpgrades() {
        val gs = (1..3).map { Goal("h_refiner_$it", Groups.WORKSHOP, "Refiner level $it", mapOf("a" to 1), st = "refiner", lv = it) } +
            Goal("h_med_2", Groups.WORKSHOP, "Med level 2", mapOf("a" to 1), st = "med", lv = 2)
        val s = AppState(bench = mapOf("refiner" to 3), done = gs.map { it.id }.toSet(), syncedDone = gs.map { it.id }.toSet())
        val a = GoalStates.stationLevels(s, mapOf("refiner" to 1), gs)
        assertEquals(1, a.bench["refiner"])
        assertEquals(setOf("h_refiner_1", "h_med_2"), a.done); assertEquals(a.done, a.syncedDone)
    }
}
