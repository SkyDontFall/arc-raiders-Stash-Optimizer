package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class ParsersTest {
    @Test fun pasteFormats() {
        val p = PasteParser.parse("Metal Parts 87\n87 x Fabric\nWires: 12\n12 × Rubber Parts\n\ngarbage")
        assertEquals(listOf("Metal Parts" to 87, "Fabric" to 87, "Wires" to 12, "Rubber Parts" to 12), p.map { it.name to it.qty })
    }

    @Test fun pasteClampsHuge() {
        assertEquals(99_999, PasteParser.parse("999999999 Rubber Duck").single().qty)
    }

    @Test(timeout = 2000) fun pasteManySpacesStaysFast() {
        val gap = " ".repeat(20_000)
        val p = PasteParser.parse("Metal${gap}Parts${gap}x\nMetal${gap}Parts${gap}87\n12${gap}Fabric")
        assertEquals(listOf("Metal Parts" to 87, "Fabric" to 12), p.map { it.name to it.qty })
    }

    @Test fun pasteJson() {
        val p = PasteParser.parse("[{\"itemId\":\"metal_parts\",\"quantity\":5},{\"name\":\"Fabric\",\"count\":-3},{\"id\":\"x\",\"qty\":2.7}]")
        assertEquals(3, p.size)
        assertEquals("metal_parts", p[0].id); assertEquals(5, p[0].qty)
        assertEquals(0, p[1].qty)
        assertEquals(2, p[2].qty)
    }

    @Test fun arcTrackerLenient() {
        val body = "{\"data\":{\"items\":[{\"id\":\"heavy_ammo\",\"name\":\"Heavy Ammo\",\"type\":\"Ammunition\",\"quantity\":120}," +
            "{\"id\":\"rp\",\"name\":\"Research thing\",\"type\":\"Research\",\"count\":1},{\"itemId\":\"x\",\"count\":1e12}],\"capacity\":5000}," +
            "\"meta\":{\"requestId\":\"r\"}}"
        val p = ArcTrackerParser.parse(body, 1, 500)
        assertEquals(2, p.entries.size)
        assertEquals(120, p.entries[0].qty)
        assertEquals(99_999, p.entries[1].qty)
        assertEquals(999, p.capacity)
        assertEquals(1, p.skippedResearch)
        assertFalse(p.hasMore)
    }

    /** An answer without an item list must fail: read as an empty stash, a sync would wipe the saved one. */
    @Test fun arcTrackerAnswerWithoutItemsFails() {
        for (body in listOf("{}", "[]", "<html>", "{\"data\":{\"stashItems\":[]}}", "{\"error\":\"maintenance\"}", "{\"data\":{\"items\":null}}", "{\"data\":{\"items\":[{\"foo\":1}]}}"))
            assertThrows(body, kotlinx.serialization.SerializationException::class.java) { ArcTrackerParser.parse(body, 1, 500) }
        assertEquals(0, ArcTrackerParser.parse("{\"data\":{\"items\":[]}}", 1, 500).entries.size)
        assertEquals(0, ArcTrackerParser.parse("{\"data\":[]}", 1, 500).entries.size)
    }

    @Test fun benchParsing() {
        assertEquals(listOf("med_station") to 1, GameDataBuilder.parseBench("Med Stations 1"))
        assertEquals(listOf("weapon_bench") to 3, GameDataBuilder.parseBench("Gunsmith III"))
        assertEquals(listOf("workbench", "med_station") to 1, GameDataBuilder.parseBench("Basic Bench or Med Station 1"))
    }
}
