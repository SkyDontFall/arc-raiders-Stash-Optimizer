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
}
