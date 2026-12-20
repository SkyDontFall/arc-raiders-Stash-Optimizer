package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class DataChoiceTest {
    private fun data(at: Long, dv: Int = GameData.CURRENT_VERSION, complete: Boolean = true): GameData {
        val items = listOf(GameItem("metal-parts", "Metal Parts"), GameItem("battered-paperback", "Battered Paperback", t = Types.RESEARCH_ITEM, rp = if (complete) 50 else 0))
        val req = mapOf("metal-parts" to 5)
        val goals = mutableListOf(Goal("p_1", Groups.PROJECTS, "Project", req), Goal("q_1", Groups.QUESTS, "Quest", req))
        if (complete) goals += listOf(
            Goal("h_1", Groups.WORKSHOP, "Gear Bench 1", req, st = "equipment_bench", lv = 1),
            Goal("o_1", Groups.OUTPOST, "Room", req),
            Goal("r_1", Groups.RESEARCH, "Blueprint", req, rp = 500, k = "blueprint", lv = 1),
        )
        val stations = if (complete) listOf(Station("equipment_bench", "Gear Bench", 3)) else emptyList()
        return GameData(items, goals, emptyMap(), metaforgeAt = at, stations = stations, dv = dv)
    }

    @Test fun noSavedFileUsesBundled() {
        val b = data(100)
        val r = DataChoice.choose(null, b)
        assertSame(b, r.data); assertFalse(r.usedSaved); assertNull(r.note)
    }

    @Test fun newerCompleteSavedFileIsUsed() {
        val s = data(200)
        val r = DataChoice.choose(s, data(100))
        assertSame(s, r.data); assertTrue(r.usedSaved); assertNull(r.note)
    }

    @Test fun savedFileFromOlderAppVersionIsReplaced() {
        val b = data(100)
        val r = DataChoice.choose(data(200, dv = 0), b)
        assertSame(b, r.data); assertFalse(r.usedSaved)
        assertTrue(r.note!!.contains("older version of the app"))
    }

    @Test fun savedFileOlderThanBundledIsReplaced() {
        val b = data(300)
        val r = DataChoice.choose(data(200), b)
        assertSame(b, r.data); assertTrue(r.note!!.contains("older than the copy"))
    }

    @Test fun savedFileMissingWorkshopIsReplaced() {
        val b = data(100)
        val r = DataChoice.choose(data(200, complete = false), b)
        assertSame(b, r.data)
        assertTrue(r.note, r.note!!.contains("workshop stations") && r.note!!.contains("Outpost rooms") && r.note!!.contains("research"))
    }

    @Test fun healthListsWhatIsMissing() {
        assertTrue(DataHealth.of(data(1)).complete)
        val h = DataHealth.of(data(1, complete = false))
        assertFalse(h.complete)
        assertEquals(listOf("workshop stations", "Outpost rooms", "research"), h.missing)
    }

    @Test fun versionSurvivesSaveAndLoad() {
        val d = GameDataBuilder.decode(GameDataBuilder.encode(data(5)))
        assertEquals(GameData.CURRENT_VERSION, d.dv)
    }
}
