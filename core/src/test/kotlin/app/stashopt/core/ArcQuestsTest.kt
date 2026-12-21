package app.stashopt.core

import org.junit.Assert.*
import org.junit.Test

class ArcQuestsTest {
    private val d = GameData(
        items = listOf(GameItem("wires-recipe", "Wires", "Topside Material"), GameItem("battery", "Battery", "Topside Material"),
            GameItem("equatorial-sundial", "Equatorial Sundial", "Trinket"), GameItem("snitch-scanner", "Snitch Scanner", "Recyclable")),
        goals = listOf(
            Goal("q_clamoring-for-attention", Groups.QUESTS, "Clamoring for Attention (Shani)", mapOf("wires-recipe" to 3)),
            Goal("q_the-trifecta", Groups.QUESTS, "The Trifecta (Shani)", mapOf("snitch-scanner" to 2)),
            Goal("q_metaforge-only", Groups.QUESTS, "MetaForge Only (Lance)", mapOf("battery" to 1)),
            Goal("h_x", Groups.WORKSHOP, "Bench", mapOf("battery" to 1)),
        ),
        benches = emptyMap(),
    )
    private val live = """{"quests":{
        "clamoring_for_attention":{"id":"clamoring_for_attention","slug":"clamoring-for-attention","name":{"en":"Clamoring for Attention","de":"x"},"trader":"Shani",
          "requiredItemIds":[{"itemId":"wires","quantity":3},{"itemId":"battery","quantity":1}]},
        "clean_hands":{"id":"clean_hands","slug":"clean-hands","name":{"en":"Clean Hands"},"trader":"Ermal","requiredItemIds":[{"itemId":"equatorial_sundial","quantity":1}]},
        "the_trifecta":{"id":"the_trifecta","slug":"the-trifecta","name":{"en":"The Trifecta"},"trader":"Shani","requiredItemIds":null},
        "bad":{"id":"bad","slug":"bad","name":{"en":"Bad"},"trader":"Shani","requiredItemIds":[{"itemId":"nothing_like_it","quantity":1}]}}}"""

    @Test fun arcTrackerWinsForQuestsItKnows() {
        val m = ArcQuests.merge(d.goals, ArcQuests.parse(live), Matcher(d.items))
        val by = m.goals.associateBy { it.id }
        assertEquals(mapOf("wires-recipe" to 3, "battery" to 1), by["q_clamoring-for-attention"]!!.req)
        assertEquals("Clean Hands (Ermal)", by["q_clean-hands"]!!.n)
        assertEquals(mapOf("equatorial-sundial" to 1), by["q_clean-hands"]!!.req)
        assertNull("ARC Tracker says The Trifecta needs no hand-in", by["q_the-trifecta"])
        assertNotNull("quests ARC Tracker doesn't list stay", by["q_metaforge-only"])
        assertNotNull(by["h_x"])
        assertEquals(listOf("nothing_like_it"), m.unmatchedItems)
        assertEquals(Groups.QUESTS, m.goals.first().g)
    }

    @Test fun trimmedCopyRoundTrips() {
        val q = ArcQuests.parse(live)
        val again = ArcQuests.parse(ArcQuests.trim(q, "2026-12-08"))
        assertEquals(q, again)
    }

    @Test fun junkIsEmpty() {
        assertTrue(ArcQuests.parse("nope").isEmpty())
        assertEquals(d.goals, ArcQuests.merge(d.goals, emptyList(), Matcher(d.items)).goals)
    }
}
