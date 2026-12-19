package com.stashoptimizer.core

import com.stashoptimizer.core.gamedata.GameDataBuilder
import com.stashoptimizer.core.gamedata.GameDataSources
import com.stashoptimizer.core.model.IdMigration
import com.stashoptimizer.core.model.ItemTypes
import com.stashoptimizer.core.model.UserState
import com.stashoptimizer.core.paste.ItemMatcher
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Runs [GameDataBuilder] on the real snapshot the app ships (data/src/main/assets/gamedata-sources.json) and checks
 * that saved data from before MetaForge, and ARC Tracker's underscored ids, land on the right MetaForge items.
 */
class MetaForgeDataTest {
    private val sources = GameDataSources.parseBundle(File("../data/src/main/assets/gamedata-sources.json").readText())
    private val built = GameDataBuilder.build(sources)
    private val data = built.data
    private val items = data.items.map { it.toItem() }
    private val byId = items.associateBy { it.id }
    private val old = Json.parseToJsonElement(javaClass.classLoader!!.getResource("community-ids.json")!!.readText()).jsonObject
    private val oldItems: Map<String, String> = (old["items"] as JsonObject).mapValues { it.value.jsonPrimitive.content }

    @Test
    fun snapshotLooksComplete() {
        assertTrue("items: ${items.size}", items.size > 900)
        assertTrue("no cosmetics", items.none { it.type == "Cosmetic" || it.type == "Outfits" })
        assertTrue("quests with items: ${data.quests.count { it.req.isNotEmpty() }}", data.quests.count { it.req.isNotEmpty() } >= 15)
        assertEquals(
            listOf("equipment_bench", "explosives_bench", "med_station", "refiner", "scrappy", "stash", "utility_bench", "weapon_bench", "workbench"),
            data.modules.map { it.id },
        )
        assertTrue("projects", data.projects.isNotEmpty())
    }

    @Test
    fun itemsHaveStacksRecipesAndRecycling() {
        val metal = byId.getValue("metal-parts")
        assertEquals("Metal Parts", metal.name)
        assertTrue(metal.stackSize > 1)
        val ammo = byId.getValue("heavy-ammo")
        assertEquals(10, ammo.craftQuantity)
        assertEquals(listOf("workbench"), ammo.benches)
        assertTrue(ammo.recipe.containsKey("metal-parts"))
        assertTrue("some items recycle", items.count { it.recyclesInto.isNotEmpty() } > 200)
        assertTrue("every recipe input is a known item", items.all { i -> i.recipe.keys.all { it in byId } })
        assertTrue("every recycle output is a known item", items.all { i -> i.recyclesInto.keys.all { it in byId } })
        // MetaForge's free-text benches ("Gunsmith III", "Gear Bench 3") all land on workshop modules.
        val moduleIds = data.modules.map { it.id }.toSet() + "research_station"
        val benches = items.flatMap { it.benches }.toSet()
        assertTrue("unknown benches: ${benches - moduleIds}", (benches - moduleIds).isEmpty())
        assertTrue("weapons are typed Weapon", items.any { it.type in ItemTypes.WEAPONS })
    }

    @Test
    fun workshopAndProjectCostsAllMatchMetaForgeItems() {
        assertEquals(emptySet<String>(), built.unmatchedCommunityIds)
        val costs = data.modules.flatMap { m -> m.levels.flatMap { it.req.keys } } + data.projects.flatMap { p -> p.phases.flatMap { it.req.keys } }
        assertTrue(costs.isNotEmpty())
        assertTrue(costs.all { it in byId })
    }

    /**
     * Every item the old game data knew reaches the MetaForge item with the same name, or the same id written with
     * hyphens (MetaForge renamed a couple: anvil_splitter is now "Deprecated Anvil Splitter"), or a known alias.
     */
    @Test
    fun everyCommunityIdMatchesTheSameItem() {
        val m = ItemMatcher(items)
        fun compact(s: String) = ItemMatcher.norm(s).replace(" ", "")
        val wrong = oldItems.mapNotNull { (id, name) ->
            val hit = m.matchId(id)
            val ok = hit != null && (
                ItemMatcher.norm(byId.getValue(hit).name) == ItemMatcher.norm(name) || compact(hit) == compact(id) || id in ItemMatcher.ALIASES
            )
            if (ok) null else "$id ($name) -> $hit (${hit?.let { byId[it]?.name }})"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun arcTrackerIdsAndNamesMatch() {
        val m = ItemMatcher(items)
        assertEquals("metal-parts", m.match("metal_parts", "Metal Parts"))
        assertEquals("wires-recipe", m.match("wires", "Wires"))
        assertEquals("anvil-recipe", m.match("anvil_blueprint", "Anvil Blueprint"))
        assertEquals("aphelion-rifle", m.match("aphelion", "Aphelion"))
        assertEquals("colorful-shoes-epic", m.match("colorful_shoes_green", "Colorful Shoes (Green)"))
        assertEquals("rascal", m.match("rascal_i", "Rascal I"))
    }

    @Test
    fun savedDataMovesToMetaForgeIds() {
        val goals = com.stashoptimizer.core.model.Goals.build(data.modules, data.projects, data.quests).map { it.id }.toSet()
        val questGoal = goals.first { it.startsWith("q_") }
        val oldQuestGoal = "q_" + questGoal.drop(2).replace('-', '_')
        val s = UserState(
            inventory = mapOf("metal_parts" to 40, "metal-parts" to 2, "anvil_blueprint" to 1, "brand_new_thing" to 3),
            keep = mapOf("wires" to 20),
            never = setOf("rubber_parts"),
            goals = setOf("h_refiner_1", oldQuestGoal),
            extraItems = mapOf("brand_new_thing" to com.stashoptimizer.core.model.ExtraItem("Brand New Thing")),
        )
        val r = IdMigration.remap(s, items, goals)
        assertEquals(mapOf("metal-parts" to 42, "anvil-recipe" to 1, "brand_new_thing" to 3), r.inventory)
        assertEquals(mapOf("wires-recipe" to 20), r.keep)
        assertEquals(setOf("rubber-parts-recipe"), r.never)
        assertEquals(setOf("h_refiner_1", questGoal), r.goals)
        assertEquals(setOf("brand_new_thing"), r.extraItems.keys)
        assertEquals("running it again changes nothing", r, IdMigration.remap(r, items, goals))
    }
}
