package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class OutpostSyncTest {
    private val req = mapOf("metal-parts" to 1)
    private val goals = listOf(
        Goal("f_diner_cupboard", Groups.FURNITURE, "Diner Cupboard", req, k = "cabinet"),
        Goal("f_study_piano", Groups.FURNITURE, "Study Piano", req, k = "instrument"),
        Goal("o_outpost_room_2", Groups.OUTPOST, "Outpost: 2nd room", req),
        Goal("o_outpost_room_3", Groups.OUTPOST, "Outpost: 3rd room", req),
        Goal("o_outpost_room_4", Groups.OUTPOST, "Outpost: 4th room", req),
    )
    private val stations = listOf(Station("refiner", "Refiner", 3), Station("weapon_bench", "Gunsmith", 4), Station("research_station", "Research Station", 4))

    /** Shaped like a public /api/v1/outposts/{code} answer (trimmed, made up). */
    private val body = """{"data":{"code":"ABCD2345","roomIds":["base_room","timeless_room","chalet_room"],
        "stats":{"rooms":3,"furniture":5,"stations":2},"worth":22062573,"tier":"citadel",
        "layout":{"v":1,"rooms":[
          {"key":"r0","roomId":"base_room","placements":[
            {"index":0,"kind":"room","itemId":"timeless_room"},
            {"index":1,"kind":"station","itemId":"refiner","level":3},
            {"index":2,"kind":"station","itemId":"weapon_bench","level":4},
            {"index":3,"kind":"furniture","itemId":"diner_cupboard","decorations":[{"itemId":"potted_plant","amount":2}]},
            {"index":4,"kind":"furniture","itemId":"diner_cupboard"},
            {"index":5,"kind":"furniture","itemId":"lab_ceiling_light"}]},
          {"key":"r1","roomId":"timeless_room","placements":[{"index":0,"kind":"furniture","itemId":"study_piano"},{"index":1,"kind":"station","itemId":"nonsense","level":9}]}]}},"meta":{}}"""

    @Test fun parsesLayout() {
        val l = OutpostSync.parse(body, goals, stations)!!
        assertEquals(mapOf("f_diner_cupboard" to 2, "f_study_piano" to 1), l.furniture)
        assertEquals(mapOf("refiner" to 3, "weapon_bench" to 4), l.stations)
        assertEquals(listOf("base_room", "timeless_room", "chalet_room"), l.rooms)
        assertEquals(22062573L, l.worth); assertEquals("citadel", l.tier); assertEquals(5, l.pieces); assertEquals(2, l.displayed)
        assertEquals(mapOf("potted_plant" to 2), l.decorations)
        assertEquals(setOf("o_outpost_room_2", "o_outpost_room_3"), OutpostSync.roomsDone(l.rooms.size, goals))
    }

    @Test fun meEndpointWrapperAndJunk() {
        assertNotNull(OutpostSync.parse("""{"data":{"outpost":${body.removePrefix("{\"data\":").substringBeforeLast(",\"meta\"")}}}""", goals, stations))
        assertNull(OutpostSync.parse("<html>", goals, stations))
        assertNull(OutpostSync.parse("""{"data":{"layout":{"rooms":[]}}}""", goals, stations))
    }

    @Test fun codes() {
        assertEquals("XFCUESZG", OutpostSync.code(" xfcu eszg "))
        assertEquals("XFCUESZG", OutpostSync.code("https://arctracker.io/outposts/XFCUESZG"))
        assertNull(OutpostSync.code("abc"))
    }

    @Test fun startersGoIntoTheStoragePlan() {
        fun g(id: String, how: String) = Goal("f_$id", Groups.FURNITURE, id, emptyMap(), how = how)
        val gs = listOf(g("chambers_shelf", "S"), g("ornate_den_shelf", "SR"), g("diner_sofa", "R"))
        val s = OutpostSync.withStarters(OutpostSync.withOwnedQty(AppState(), "f_chambers_shelf", 3, null), gs)
        assertEquals(setOf("f_chambers_shelf", "f_ornate_den_shelf"), s.owned)
        assertEquals(3, s.ownedQty["f_chambers_shelf"])
        assertEquals(3 * 12 + 7, s.furn.sumOf { it.slots })
    }

    /** A hand edit stays until the synced count for that piece changes. */
    @Test fun handEditsWinUntilThePieceChanges() {
        var s = OutpostSync.owned(AppState(), mapOf("f_diner_cupboard" to 2))
        assertEquals(setOf("f_diner_cupboard"), s.owned); assertEquals(2, s.ownedQty["f_diner_cupboard"])
        s = OutpostSync.withOwnedQty(s, "f_diner_cupboard", 5, null)
        s = OutpostSync.owned(s, mapOf("f_diner_cupboard" to 2))
        assertEquals(5, s.ownedQty["f_diner_cupboard"])
        s = OutpostSync.owned(s, mapOf("f_diner_cupboard" to 3, "f_study_piano" to 1))
        assertEquals(3, s.ownedQty["f_diner_cupboard"]); assertTrue("f_study_piano" in s.owned)
        s = OutpostSync.owned(s, mapOf("f_diner_cupboard" to 3))
        assertFalse("f_study_piano" in s.owned)
        assertEquals(3, s.furn.count { it.uid.startsWith("diner_cupboard_own") })
    }

    @Test fun emptiedShelvesCountAsEmpty() {
        val m = Matcher(listOf(GameItem("potted-plant", "Potted Plant", "Trinket")))
        val full = OutpostSync.parse(body, goals, stations)!!
        val s = OutpostSync.withDisplayed(AppState(), full, m)
        assertEquals(mapOf("potted-plant" to 2), s.out)
        assertEquals(emptyMap<String, Int>(), OutpostSync.withDisplayed(s, full.copy(decorations = emptyMap()), m).out)
        // No furniture in the answer says nothing about the shelves.
        assertEquals(s, OutpostSync.withDisplayed(s, full.copy(decorations = emptyMap(), furniture = emptyMap()), m))
    }
}
