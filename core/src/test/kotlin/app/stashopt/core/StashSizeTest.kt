package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class StashSizeTest {
    @Test fun pickerMath() {
        assertEquals(64, StashSize.total(1, 0))
        assertEquals(280, StashSize.total(10, 0))
        assertEquals(328, StashSize.total(12, 0))
        assertEquals(388, StashSize.total(10, 9))
        assertEquals("Level 10 (280) + 9 expeditions (108) = 388 slots", StashSize.describe(10, 9))
        assertEquals("Level 1 (64) + no expeditions = 64 slots", StashSize.describe(1, 0))
        // Out of range values are clamped.
        assertEquals(328, StashSize.total(99, 0))
        assertEquals(64, StashSize.total(0, -3))
    }

    @Test fun guessFitsTheTotal() {
        val (l, e) = StashSize.guess(388)!!
        assertEquals(388, StashSize.total(l, e))
        assertEquals(1 to 0, StashSize.guess(64))
        assertNull(StashSize.guess(65))
        // A picked level and count win over a guess when they still add up.
        assertEquals(10 to 9, StashSize.pickerStart(AppState(slots = 388, stashLevel = 10, expeditions = 9)))
    }

    @Test fun syncWithSizeReplacesHandSize() {
        val byHand = StashSize.setByHand(AppState(), 200, 6, 0, now = 5)
        assertEquals(StashSize.FROM_YOU, byHand.slotsFrom)
        val synced = StashSize.afterSync(byHand, 388, 362, now = 9)
        assertEquals(388, synced.slots)
        assertEquals(StashSize.FROM_ARC, synced.slotsFrom)
        assertEquals(9L, synced.slotsAt)
        assertEquals(362, synced.arcUsed)
    }

    @Test fun syncWithoutSizeLeavesItAlone() {
        val byHand = StashSize.setByHand(AppState(), 200, null, null, now = 5)
        val synced = StashSize.afterSync(byHand, null, null, now = 9)
        assertEquals(200, synced.slots)
        assertEquals(StashSize.FROM_YOU, synced.slotsFrom)
        assertEquals(5L, synced.slotsAt)
        assertEquals(0, synced.arcUsed)
    }

    @Test fun editingTheListDropsArcCount() {
        val s = AppState(inv = mapOf("a" to 1), arcUsed = 50)
        assertEquals(0, StashSize.afterEdit(s, s.copy(inv = mapOf("a" to 2))).arcUsed)
        assertEquals(50, StashSize.afterEdit(s, s.copy(goals = setOf("g"))).arcUsed)
    }

    @Test fun wrongSizePromptThreshold() {
        assertFalse(StashSize.looksWrong(220, 200)) // exactly 10% over
        assertTrue(StashSize.looksWrong(221, 200))
        assertFalse(StashSize.looksWrong(150, 200))
    }

    @Test fun countGap() {
        assertFalse(StashSize.countsDiffer(AppState(arcUsed = 365), 362))
        assertTrue(StashSize.countsDiffer(AppState(arcUsed = 370), 362))
        assertFalse(StashSize.countsDiffer(AppState(arcUsed = 0), 100))
    }

    @Test fun parserReadsTotals() {
        val body = """{"data":{"items":[{"id":"heavy_ammo","name":"Heavy Ammo","quantity":120}],
            "totals":{"capacity":388,"stacks":362,"free":26}},"meta":{"pagination":{"hasNextPage":false}}}"""
        val p = ArcTrackerParser.parse(body, 1, 500)
        assertEquals(388, p.capacity)
        assertEquals(362, p.used)
        assertFalse(p.hasMore)
        val bare = ArcTrackerParser.parse("""{"data":{"items":[]}}""", 1, 500)
        assertNull(bare.used); assertNull(bare.capacity)
        val rootTotals = ArcTrackerParser.parse("""{"data":[{"id":"x","quantity":1}],"totals":{"capacity":"300","usedSlots":12}}""", 1, 500)
        assertEquals(300, rootTotals.capacity); assertEquals(12, rootTotals.used)
    }

    @Test fun sanitizerClampsNewFields() {
        val c = StateSanitizer.clean(AppState(slotsFrom = "evil", stashLevel = 40, expeditions = -2, arcUsed = -1, slotsAt = -5), null)
        assertEquals("", c.slotsFrom); assertEquals(12, c.stashLevel); assertEquals(0, c.expeditions)
        assertEquals(0, c.arcUsed); assertEquals(0L, c.slotsAt)
    }
}
