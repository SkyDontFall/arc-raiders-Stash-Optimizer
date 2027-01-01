package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class WishlistTest {
    private val data = GameData(
        items = listOf(
            GameItem("metal-parts", "Metal Parts", "Basic Material", s = 50),
            GameItem("chemicals", "Chemicals", "Basic Material", s = 50, la = "Industrial, ARC"),
            GameItem("magnetic-accelerator", "Magnetic Accelerator", "Refined Material", s = 3, la = "Exodus"),
            GameItem("heavy-ammo", "Heavy Ammo", "Ammunition", s = 60, rc = mapOf("metal-parts" to 3, "chemicals" to 2), q = 10),
        ),
        goals = listOf(
            Goal("p_stash", Groups.PROJECTS, "Ornate Stash", mapOf("metal-parts" to 40, "magnetic-accelerator" to 2)),
            Goal("h_bench_2", Groups.WORKSHOP, "Bench level 2", mapOf("metal-parts" to 30)),
        ),
        benches = emptyMap(),
    )

    @Test fun starredGoalsCarryOverAndNewStarsGoLast() {
        val old = AppState(goals = setOf("p_stash", "h_bench_2"))
        assertEquals(listOf("h_bench_2", "p_stash"), Wishlist.order(old))
        val s = Wishlist.setItem(AppState(goals = setOf("h_bench_2")), "heavy-ammo", 25)
        val t = Wishlist.setGoal(s, "p_stash", true)
        assertEquals(listOf("h_bench_2", "i:heavy-ammo", "p_stash"), Wishlist.order(t))
        assertEquals(listOf("i:heavy-ammo", "h_bench_2", "p_stash"), Wishlist.order(Wishlist.reorder(t, listOf("i:heavy-ammo", "h_bench_2"))))
        assertEquals(listOf("i:heavy-ammo", "p_stash"), Wishlist.order(Wishlist.setGoal(t, "h_bench_2", false)))
    }

    @Test fun reorderOneSectionKeepsTheOthers() {
        val s = AppState(goals = setOf("a", "b", "c", "d"), wishOrder = listOf("a", "b", "c", "d"))
        assertEquals(listOf("d", "b", "c", "a"), Wishlist.order(Wishlist.reorder(s, listOf("d", "a"))))
        assertEquals(s, Wishlist.reorder(s, listOf("x")))
    }

    @Test fun itemWishNeedsWholeCrafts() {
        // 25 ammo at 10 a craft = 3 crafts.
        assertEquals(mapOf("metal-parts" to 9, "chemicals" to 6), Wishlist.itemReq(data, "heavy-ammo", 25))
        assertEquals(mapOf("magnetic-accelerator" to 4), Wishlist.itemReq(data, "magnetic-accelerator", 4))
        assertTrue(Wishlist.itemReq(data, "nope", 3).isEmpty())
    }

    @Test fun stashGoesToTheTopWishFirstAfterKeep() {
        val s = AppState(
            inv = mapOf("metal-parts" to 50, "magnetic-accelerator" to 1),
            keep = mapOf("metal-parts" to 5),
            goals = setOf("p_stash", "h_bench_2"),
            wishOrder = listOf("p_stash", "h_bench_2"),
        )
        val p = Wishlist.allocate(s, data)
        assertEquals(40, p[0].got["metal-parts"]); assertEquals(1, p[0].missing["magnetic-accelerator"])
        assertFalse(p[0].ready)
        assertEquals(5, p[1].got["metal-parts"]); assertEquals(25, p[1].missing["metal-parts"])
        assertEquals(listOf("Ornate Stash"), p[1].sharedWith["metal-parts"])
        assertEquals(5f / 30, p[1].fraction, 0.001f)
        val shop = Wishlist.shopping(p)
        assertEquals(listOf("magnetic-accelerator", "metal-parts"), shop.map { it.itemId })
        assertEquals(listOf("Bench level 2"), shop[1].forWishes)
        assertEquals(listOf("Ornate Stash", "Bench level 2"), Wishlist.keptFor(s, data, "metal-parts"))
        // Swap: the bench is now served first and is ready.
        val q = Wishlist.allocate(Wishlist.reorder(s, listOf("h_bench_2", "p_stash")), data)
        assertTrue(q[0].ready)
    }

    @Test fun doneWishesShowForAWeek() {
        val day = 86_400_000L
        val s = Wishlist.setItem(AppState(goals = setOf("p_stash")), "heavy-ammo", 10)
        val a = Wishlist.done(s, "p_stash", 10 * day)
        assertTrue("p_stash" in a.done); assertFalse("p_stash" in Wishlist.order(a))
        val b = Wishlist.done(a, "i:heavy-ammo", 12 * day)
        assertTrue(b.itemWishes.isEmpty())
        assertEquals(listOf("i:heavy-ammo", "p_stash"), Wishlist.recentDone(b, 13 * day).keys.toList())
        assertEquals(listOf("i:heavy-ammo"), Wishlist.recentDone(b, 18 * day).keys.toList())
    }

    @Test fun optimizerKeepsWhatItemWishesNeed() {
        val s = Wishlist.setItem(AppState(), "heavy-ammo", 25)
        assertEquals(mapOf("metal-parts" to 9, "chemicals" to 6), Optimizer(data).reserve(s))
    }

    @Test fun lootHints() {
        assertEquals("Look in Exodus areas", Wishlist.lootHint(data.byId["magnetic-accelerator"]))
        assertEquals("Look in Industrial areas, or loot ARC", Wishlist.lootHint(data.byId["chemicals"]))
        assertEquals("Look in Commercial or Residential areas", Wishlist.lootHint(GameItem("x", "X", la = "Commercial, Residential")))
        assertEquals("Dropped by ARC machines", Wishlist.lootHint(GameItem("x", "X", la = "ARC")))
        assertNull(Wishlist.lootHint(data.byId["metal-parts"]))
    }

    @Test fun sanitizerCleansWishes() {
        val s = StateSanitizer.clean(AppState(wishOrder = listOf("p_stash", "p_stash", "i:../x", "i:heavy-ammo"), itemWishes = mapOf("heavy-ammo" to 0, "metal-parts" to 4)), null)
        assertEquals(listOf("p_stash", "i:heavy-ammo"), s.wishOrder)
        assertEquals(mapOf("metal-parts" to 4), s.itemWishes)
    }
}
