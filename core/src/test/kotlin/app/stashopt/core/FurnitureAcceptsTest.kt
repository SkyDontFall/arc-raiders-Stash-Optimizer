package app.stashopt.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FurnitureAcceptsTest {
    private fun fits(uid: String, id: String, type: String) = Types.accepts(
        FurnitureCatalog.pieces.first { it.uid == uid },
        GameItem(id = id, n = id, t = type, r = "Common", v = 1, s = 1),
    )

    @Test fun onlyListedItemsFit() {
        assertEquals(false, fits("diner_cupboard", "queen-reactor", "Recyclable"))
        assertEquals(true, fits("sturdy_shelf", "rubber-duck", "Trinket"))
        assertEquals(false, fits("diner_sofa", "rubber-duck", "Trinket"))
        assertEquals(true, fits("diner_sofa", "very-comfortable-pillow", "Trinket"))
        assertEquals(true, fits("sturdy_weapon_rack", "any-gun", "Weapon"))
    }
}
