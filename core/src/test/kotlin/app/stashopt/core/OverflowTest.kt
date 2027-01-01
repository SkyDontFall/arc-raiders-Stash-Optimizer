package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

/** Plan 2.4: overflow items are read-only; they count only as waiting, never as stash or ready. */
class OverflowTest {
    private val d = GameData(
        items = listOf(
            GameItem("metal-parts", "Metal Parts", "Basic Material", s = 50),
            GameItem("magnetic-accelerator", "Magnetic Accelerator", "Refined Material", s = 3),
        ),
        goals = listOf(
            Goal("p_stash", Groups.PROJECTS, "Ornate Stash", mapOf("metal-parts" to 40, "magnetic-accelerator" to 2)),
            Goal("h_bench_2", Groups.WORKSHOP, "Bench level 2", mapOf("metal-parts" to 30)),
            Goal("r_compact-combustion-charges", Groups.RESEARCH, "Compact Combustion Charges", emptyMap(), k = "perk", lv = 4),
        ),
        benches = emptyMap(),
    )

    @Test fun splitOverflowKeepsRealItems() {
        val body = """{"data":{"items":[],"overflow":[
            {"itemId":"compact_combustion_charges","name":"Compact Combustion Charges","quantity":1},
            {"itemId":"magnetic_accelerator","name":"Magnetic Accelerator","quantity":2},
            {"itemId":"metal_parts","name":"Metal Parts","quantity":50}]}}"""
        val p = ArcTrackerParser.parse(body, 1, 500)
        val split = ArcTrackerParser.splitOverflow(p.overflowEntries!!, d)
        assertEquals(setOf("r_compact-combustion-charges"), split.perks)
        assertEquals(listOf("magnetic_accelerator" to 2, "metal_parts" to 50), split.real.map { it.id to it.qty })
    }

    @Test fun splitNeed() {
        assertEquals(Overflow.Split(have = 3, waiting = 2, short = 5), Overflow.split(10, 3, 2))
        assertTrue(Overflow.split(10, 4, 8).waitingOnly)
        assertTrue(Overflow.split(10, 12, 8).enough)
        assertEquals(Overflow.Split(0, 0, 0), Overflow.split(0, 5, 5))
    }

    @Test fun goalCountSeparatesWaiting() {
        val s = AppState(inv = mapOf("metal-parts" to 40), overflow = mapOf("magnetic-accelerator" to 2))
        assertEquals(Overflow.Count(have = 1, waiting = 1, of = 2), Overflow.count(s, d.goalById.getValue("p_stash").req))
    }

    @Test fun overflowIsWaitingNeverReady() {
        val s = AppState(goals = setOf("p_stash"), wishOrder = listOf("p_stash"),
            inv = mapOf("metal-parts" to 40), overflow = mapOf("magnetic-accelerator" to 2))
        val p = Wishlist.allocate(s, d).single()
        assertFalse(p.ready)
        assertTrue(p.waitingOnly)
        assertEquals(mapOf("magnetic-accelerator" to 2), p.waiting)
        assertTrue(p.missing.isEmpty())
        assertEquals(40f / 42f, p.fraction, 1e-4f)
        assertEquals(1f, p.withWaiting, 1e-4f)
        assertTrue(Wishlist.shopping(listOf(p)).isEmpty())
    }

    @Test fun overflowGoesTopDownAndLowersShopping() {
        val s = AppState(goals = setOf("p_stash", "h_bench_2"), wishOrder = listOf("h_bench_2", "p_stash"),
            inv = mapOf("metal-parts" to 20), overflow = mapOf("metal-parts" to 30))
        val (bench, stash) = Wishlist.allocate(s, d)
        assertEquals(mapOf("metal-parts" to 20), bench.got)
        assertEquals(mapOf("metal-parts" to 10), bench.waiting)
        assertTrue(bench.waitingOnly)
        assertEquals(mapOf("metal-parts" to 20), stash.waiting)
        assertEquals(mapOf("metal-parts" to 20, "magnetic-accelerator" to 2), stash.missing)
        val shop = Wishlist.shopping(listOf(bench, stash)).associateBy { it.itemId }
        assertEquals(20, shop.getValue("metal-parts").missing)
        assertEquals(30, shop.getValue("metal-parts").waiting)
    }

    @Test fun overflowCountsOverTheLimitButGetsNoSteps() {
        val scrap = GameData(d.items + GameItem("scrap", "Scrap", "Trinket", v = 10, s = 1), d.goals, d.benches)
        val opt = Optimizer(scrap)
        // Full at 4 of 4, as ARC Tracker reports it, with 2 more stacks in overflow (one of them scrap).
        val s = AppState(slots = 4, arcUsed = 4, inv = mapOf("metal-parts" to 50, "scrap" to 3))
        val fits = opt.plan(s)
        val over = s.copy(overflow = mapOf("metal-parts" to 50, "scrap" to 1), arcOverflow = 2)
        val p = opt.plan(over)
        assertEquals(4, fits.usedNow); assertEquals(6, p.usedNow); assertEquals(6, p.usedAfter)
        assertEquals(2, opt.map(over, p, after = false).over)
        // Only what is in the stash is offered for sale, and now it is needed to fit.
        assertEquals(listOf(3), p.sells.map { it.qty })
        assertFalse(fits.sells.single().neededToFit); assertTrue(p.sells.single().neededToFit)
        assertEquals(fits.after, p.after); assertEquals(fits.reserve, p.reserve)
    }

    @Test fun roomStepOnlyWhenNeededAndFull() {
        val opt = Optimizer(d)
        // 1 slot used of 1, overflow holds 2 accelerators the starred project needs: free 1 slot.
        val full = AppState(slots = 1, inv = mapOf("metal-parts" to 40), goals = setOf("p_stash"), overflow = mapOf("magnetic-accelerator" to 2), arcOverflow = 1)
        val r = Overflow.room(full, opt.plan(full))!!
        assertEquals(1, r.stacks); assertEquals(0, r.free); assertEquals(1, r.toFree)
        assertEquals(listOf("magnetic-accelerator"), r.needed)
        assertFalse(r.planIsEnough)
        // Room already free, nothing needed, or no overflow: no step.
        assertNull(Overflow.room(full.copy(slots = 5), opt.plan(full.copy(slots = 5))))
        assertNull(Overflow.room(full.copy(goals = emptySet()), opt.plan(full.copy(goals = emptySet()))))
        assertNull(Overflow.room(full.copy(overflow = emptyMap()), opt.plan(full.copy(overflow = emptyMap()))))
    }

    @Test fun sanitizeKeepsValidOverflow() {
        val s = StateSanitizer.clean(AppState(overflow = mapOf("metal-parts" to 3, "bad id!" to 2, "chemicals" to 0)), d)
        assertEquals(mapOf("metal-parts" to 3), s.overflow)
    }
}
