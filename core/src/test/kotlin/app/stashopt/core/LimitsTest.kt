package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class LimitsTest {
    @Test fun qtyClamps() {
        assertEquals(0, Limits.qty(-5))
        assertEquals(3, Limits.qty(3.9))
        assertEquals(99_999, Limits.qty(999_999_999))
        assertEquals(0, Limits.qty(Double.NaN))
        assertEquals(0, Limits.qty(null as Number?))
        assertEquals(12, Limits.qty("12"))
    }

    @Test fun slotsClamp() {
        assertEquals(1, Limits.slots(0))
        assertEquals(999, Limits.slots(5000))
        assertEquals(160, Limits.slots(Double.POSITIVE_INFINITY))
    }

    @Test fun ids() {
        assertTrue(Limits.validId("heavy-ammo"))
        assertTrue(Limits.validId("heavy_ammo"))
        assertFalse(Limits.validId("../etc"))
        assertFalse(Limits.validId("Heavy Ammo"))
        assertFalse(Limits.validId("a".repeat(81)))
    }

    @Test fun sanitizerDropsBadValues() {
        val data = GameData(listOf(GameItem("a", "A")), emptyList(), emptyMap())
        val s = StateSanitizer.clean(AppState(inv = mapOf("a" to 5_000_000, "zzz" to 3, "BAD ID" to 1), slots = -3, keep = mapOf("a" to -1)), data)
        assertEquals(mapOf("a" to 99_999), s.inv)
        assertEquals(1, s.slots)
        assertTrue(s.keep.isEmpty())
    }

    @Test fun backupRoundTripAndRejects() {
        val data = GameData(listOf(GameItem("a", "A")), emptyList(), emptyMap())
        val txt = Backup.encode(AppState(inv = mapOf("a" to 4)), 1L)
        val r = Backup.decode(txt, data)
        assertTrue(r is Backup.Result.Ok)
        assertEquals(4, (r as Backup.Result.Ok).state.inv["a"])
        assertTrue(Backup.decode("not json", data) is Backup.Result.Bad)
        assertTrue(Backup.decode("{\"format\":\"x\",\"state\":{}}", data) is Backup.Result.Bad)
        val evil = "{\"format\":\"stash-optimizer-backup\",\"version\":1,\"state\":{\"inv\":{\"a\":999999999},\"slots\":100000}}"
        val e = Backup.decode(evil, data) as Backup.Result.Ok
        assertEquals(99_999, e.state.inv["a"])
        assertEquals(999, e.state.slots)
    }
}
