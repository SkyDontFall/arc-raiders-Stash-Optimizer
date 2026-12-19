package com.stashoptimizer.core

import com.stashoptimizer.core.arc.ArcParsing
import com.stashoptimizer.core.plan.QuestState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArcParsingTest {
    private fun j(s: String) = Json.parseToJsonElement(s)

    @Test
    fun stashWithCommonFieldNames() {
        val page = ArcParsing.stashPage(
            j(
                """{"data":{"items":[
                {"id":"metal_parts","name":"Metal Parts","type":"Basic Material","quantity":87},
                {"itemId":"wires","name":{"en":"Wires"},"count":"12"},
                {"id":"research_x","name":"Notes","type":"Research","quantity":1},
                {"item":{"id":"rope","name":"Rope","stackSize":10},"qty":3},
                {"foo":"bar"}
                ],"totals":{"capacity":184},"updatedAt":"2026-12-19T08:00:00Z"},
                "meta":{"requestId":"req_1","pagination":{"page":1,"totalPages":2}}}""",
            ),
        )
        assertEquals(listOf("metal_parts", "wires", "rope"), page.entries.map { it.id })
        assertEquals(listOf(87, 12, 3), page.entries.map { it.qty })
        assertEquals("Wires", page.entries[1].name)
        assertEquals(10, page.entries[2].stackSize)
        assertEquals(184, page.capacity)
        assertEquals(java.time.Instant.parse("2026-12-19T08:00:00Z").toEpochMilli(), page.readFromGameAt)
        assertEquals(true, page.hasMore)
    }

    @Test
    fun stashAsBareArray() {
        val page = ArcParsing.stashPage(j("""{"data":[{"slug":"oil","amount":4}],"meta":{}}"""))
        assertEquals("oil", page.entries.single().id)
        assertEquals(4, page.entries.single().qty)
        assertNull(page.capacity)
        assertNull(page.hasMore)
    }

    @Test
    fun hideoutListOrMap() {
        assertEquals(
            mapOf("refiner" to 2, "workbench" to 3),
            ArcParsing.hideoutLevels(j("""{"data":{"modules":[{"id":"refiner","level":2},{"moduleId":"workbench","currentLevel":3},{"id":"x"}]}}""")),
        )
        assertEquals(
            mapOf("refiner" to 1, "stash" to 4),
            ArcParsing.hideoutLevels(j("""{"data":{"refiner":1,"stash":{"level":4}}}""")),
        )
    }

    @Test
    fun questStates() {
        val q = ArcParsing.questStates(
            j("""{"data":[{"id":"a","completed":true},{"id":"b","status":"locked"},{"id":"c","status":"in_progress"},{"id":"d"}]}"""),
            assumeOpen = false,
        )
        assertEquals(mapOf("a" to QuestState.COMPLETED, "b" to QuestState.LOCKED, "c" to QuestState.OPEN), q)
        assertEquals(QuestState.OPEN, ArcParsing.questStates(j("""{"data":[{"id":"d"}]}"""), assumeOpen = true)["d"])
    }

    @Test
    fun projectPhases() {
        val p = ArcParsing.projects(
            j(
                """{"data":{"projects":[
                {"id":"exp","currentPhase":3,"contributed":{"metal_parts":20}},
                {"id":"trophy","phasesCompleted":1},
                {"id":"p3","phases":[{"completed":true},{"completed":true},{"completed":false}]},
                {"id":"none"}]}}""",
            ),
        )
        assertEquals(listOf("exp" to 2, "trophy" to 1, "p3" to 2), p.map { it.id to it.phasesDone })
        assertEquals(mapOf("metal_parts" to 20), p[0].contributed)
    }

    @Test
    fun times() {
        assertEquals(1_700_000_000_000L, ArcParsing.parseTime(j("1700000000")))
        assertEquals(1_700_000_000_000L, ArcParsing.parseTime(j("1700000000000")))
        assertNull(ArcParsing.parseTime(j("\"yesterday\"")))
    }
}
