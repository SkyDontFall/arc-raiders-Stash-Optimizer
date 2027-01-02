package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The bundled snapshot must load, validate and plan quickly. */
class SnapshotTest {
    private val file = File("../app/src/main/assets/gamedata.json")

    @Test fun bundledSnapshotLoadsAndPlans() {
        if (!file.exists()) return
        val d = GameDataBuilder.decode(file.readText())
        assertTrue(d.items.size > 500)
        assertTrue(d.goals.any { it.g == "Workshop upgrades" } && d.goals.any { it.g == "Projects" } && d.goals.any { it.g == "Quests" })
        assertEquals(10, d.byId["heavy-ammo"]?.q)
        val m = Matcher(d.items)
        for (id in listOf("metal_parts", "steel_spring", "duct_tape", "heavy_ammo", "rubber_duck", "arc_alloy"))
            assertNotNull("no match for $id", m.match(id, null))
        // Research books, as ARC Tracker names them in a stash sync.
        for (n in listOf("Battered Paperback", "Raider Logbook", "Exodus Technical Handbook", "ARC Data Module", "Frigate Diagnostic Node")) {
            val id = m.match(null, n)
            assertNotNull("no match for $n", id)
            assertTrue("$n has no Research Points", (d.byId[id]?.rp ?: 0) > 0)
        }
        assertEquals(GameData.CURRENT_VERSION, d.dv)
        assertTrue("bundled data is missing ${DataHealth.of(d).missing}", DataHealth.of(d).complete)
        val inv = d.items.filter { it.t !in Types.HIDDEN }.take(300).associate { it.id to Limits.MAX_QTY }
        val s = AppState(inv = inv, slots = 999, furn = FurnitureCatalog.pieces, goals = d.goals.take(20).map { it.id }.toSet())
        val t0 = System.nanoTime()
        val o = Optimizer(d); val p = o.plan(s); o.map(s, p, after = false)
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("plan over 300 maxed items took $ms ms, crafts=${p.crafts.size}")
        assertTrue("too slow: $ms ms", ms < 8000)
    }

    /** Values from ARC Tracker; MetaForge's older lists had these wrong or missing. */
    @Test fun recipesAndRecyclingAreCurrent() {
        val d = GameDataBuilder.decode(file.readText())
        fun it(id: String) = d.byId.getValue(id)
        assertEquals(mapOf("plastic-parts" to 9, "moss" to 1), it("defibrillator").rc)
        assertEquals(mapOf("simple-gun-parts" to 4), it("light-gun-parts").rc)
        assertEquals(mapOf("chemicals" to 8), it("epoxy-bucket").ry)
        assertEquals(mapOf("bettina-i" to 1, "advanced-mechanical-components" to 1, "heavy-gun-parts" to 2), it("bettina-ii").rc)
        assertTrue(d.items.none { i -> i.t in setOf("Blueprint", "Design") && !i.rc.isNullOrEmpty() })
        // Made only during a raid: the recipe is there, the plan never suggests it.
        assertEquals(listOf(Types.IN_RAID), it("fruit-mix").b)
        val s = AppState(inv = mapOf("lemon" to 50, "apricot" to 50, "prickly-pear" to 50))
        assertTrue(Optimizer(d).plan(s).crafts.none { c -> c.id == "fruit-mix" })
    }

    /** ARC Tracker calls them "Bulwark", MetaForge "Bulwark Stencil". */
    @Test fun stencilsMatchWithoutTheWord() {
        val d = GameDataBuilder.decode(file.readText())
        val m = Matcher(d.items)
        val stencils = d.items.filter { it.t == "Stencil" }
        assertEquals(21, stencils.size)
        for (it in stencils) assertEquals(it.id, m.match(it.id.removeSuffix("-stencil").replace('-', '_'), it.n.removeSuffix(" Stencil"), byWords = false))
        assertTrue(stencils.all { it.r in Types.STENCIL_COST })
        assertEquals("stencil-parts", m.match("stencil_parts", "Stencil Parts", byWords = false))
    }

    /** A design and the furniture it makes are different items, in a sync and in a pasted list. */
    @Test fun designsAreNotTheirFurniture() {
        val d = GameDataBuilder.decode(file.readText())
        val m = Matcher(d.items)
        val designs = d.items.filter { it.t == "Design" }
        assertTrue("only ${designs.size} designs", designs.size > 90)
        for (it in designs) for (words in listOf(false, true)) {
            assertEquals("Design", d.byId[m.match(it.id.replace('-', '_'), it.n, byWords = words)]?.t)
            assertEquals("Design", d.byId[m.match(null, it.n, byWords = words)]?.t)
        }
        assertEquals("sturdy-shelf-design", m.match("sturdy_shelf_design", "Sturdy Shelf Design", byWords = false))
        assertEquals("sturdy-shelf", m.match("sturdy_shelf", "Sturdy Shelf", byWords = false))
        // Three shoes share one name but not one price.
        assertEquals(3000L, d.byId[m.match("football_shoes_green", "Colorful Shoes (Red)", byWords = false)]?.v)
        assertEquals("Legendary", d.byId[m.match("study_armchair_design", "Study Armchair Design", byWords = false)]?.r)
    }
}
