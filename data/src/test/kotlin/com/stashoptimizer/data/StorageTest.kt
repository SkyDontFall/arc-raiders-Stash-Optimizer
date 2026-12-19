package com.stashoptimizer.data

import com.stashoptimizer.core.model.FurnitureType
import com.stashoptimizer.core.model.OwnedFurniture
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.model.UserState
import com.stashoptimizer.core.gamedata.GameDataBuilder
import com.stashoptimizer.core.gamedata.GameDataSources
import com.stashoptimizer.data.backup.BackupManager
import com.stashoptimizer.data.db.GameDataMetaEntity
import com.stashoptimizer.data.gamedata.GameDataRepository
import com.stashoptimizer.data.plan.PlanEngine
import com.stashoptimizer.data.state.StateRepository
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Room, the state repository, bundled game data, the plan engine and backups, on a real (Robolectric) Android. */
@RunWith(RobolectricTestRunner::class)
class StorageTest {
    private val env = TestEnv()

    @After fun tearDown() = env.close()

    @Test fun firstLaunchSeedsDefaultsOnce() = runBlocking {
        env.state.ensureSeeded()
        env.state.ensureSeeded()
        val s = env.awaitState { it.furnitureTypes.isNotEmpty() }
        assertEquals(UserState.DEFAULT_CAPACITY, s.capacity)
        assertEquals(FurnitureType.DEFAULTS.map { it.key }, s.furnitureTypes.map { it.key })
        assertTrue(s.inventory.isEmpty())
    }

    @Test fun changesAreSavedAndSurviveARestart() = runBlocking {
        env.state.ensureSeeded()
        val box = FurnitureType.DEFAULTS.first().key
        env.state.update("Edit") { s ->
            s.copy(
                inventory = mapOf("wires" to 12, "metal_parts" to 40),
                keep = mapOf("wires" to 5),
                never = linkedSetOf("rubber_duck"),
                goals = linkedSetOf("h_stash_2"),
                capacity = 88,
                benchLevels = mapOf("refiner" to 2),
                includeGear = true,
                furniture = listOf(OwnedFurniture(0, box)),
            )
        }
        // A new repository on the same database = the app after a restart.
        val reopened = StateRepository(env.db, env.scope).stateFlow.first()
        assertEquals(mapOf("wires" to 12, "metal_parts" to 40), reopened.inventory)
        assertEquals(mapOf("wires" to 5), reopened.keep)
        assertEquals(setOf("rubber_duck"), reopened.never)
        assertEquals(setOf("h_stash_2"), reopened.goals)
        assertEquals(88, reopened.capacity)
        assertEquals(mapOf("refiner" to 2), reopened.benchLevels)
        assertTrue(reopened.includeGear)
        assertEquals(listOf(box), reopened.furniture.map { it.typeKey })
    }

    @Test fun undoRestoresThePreviousState() = runBlocking {
        env.state.ensureSeeded()
        env.state.update("Add wires") { StateOps.setQty(it, "wires", 3) }
        env.state.update("Add more") { StateOps.setQty(it, "wires", 9) }
        assertFalse("no change means no undo step", env.state.update("Same") { it })
        assertEquals(2, env.state.undoInfo.value.depth)
        assertEquals("Add more", env.state.undo())
        assertEquals(3, env.awaitState { it.inventory["wires"] == 3 }.inventory["wires"])
        assertEquals("Add wires", env.state.undo())
        env.awaitState { "wires" !in it.inventory }
        assertNull(env.state.undo())
    }

    @Test fun undoKeepsTheLast40Changes() = runBlocking {
        env.state.ensureSeeded()
        repeat(StateRepository.MAX_UNDO + 5) { i -> env.state.update("Set $i") { StateOps.setQty(it, "wires", i + 1) } }
        assertEquals(StateRepository.MAX_UNDO, env.state.undoInfo.value.depth)
    }

    @Test fun bundledGameDataImportsAndReloadsFromTheDatabase() = runBlocking {
        env.gameData.ensureLoaded()
        val c = env.gameData.catalog()
        assertTrue(c.fromBundle)
        assertEquals(GameDataBuilder.SOURCE, c.source)
        assertTrue("items: ${c.items.size}", c.items.size > 900)
        assertEquals(9, c.modules.size)
        assertTrue(c.goals.isNotEmpty())
        assertNotNull(c.byId["wires-recipe"])
        assertEquals(10, c.byId.getValue("heavy-ammo").craftQuantity)

        // Second launch: the catalogue comes from Room, not the asset.
        val again = GameDataRepository(env.context, env.db, env.metaForge, env.community, env.state, env.prefs)
        again.ensureLoaded()
        val c2 = again.catalog()
        assertEquals(c.items.size, c2.items.size)
        assertEquals(c.goals.map { it.id }, c2.goals.map { it.id })
        assertEquals(c.byId.getValue("heavy-ammo"), c2.byId.getValue("heavy-ammo"))
        assertTrue(c.sameData(GameDataBuilder.build(GameDataSources.parseBundle(env.context.assets.open(GameDataRepository.BUNDLED).bufferedReader().readText())).data))
    }

    /** An app updated from the community game data: it re-imports MetaForge's and moves the saved stash over. */
    @Test fun upgradeFromCommunityGameDataMovesSavedIds() = runBlocking {
        env.state.ensureSeeded()
        env.db.gameData().setMeta(GameDataMetaEntity(0, "RaidTheory/arcraiders-data", "2026-12-19", 1L, fromBundle = true))
        env.state.update("Old stash") { s ->
            s.copy(
                inventory = mapOf("metal_parts" to 40, "anvil_blueprint" to 1, "rascal_i" to 1),
                keep = mapOf("wires" to 10),
                goals = linkedSetOf("h_refiner_1"),
            )
        }
        env.gameData.ensureLoaded()
        assertEquals(GameDataBuilder.SOURCE, env.gameData.catalog().source)
        val s = env.awaitState { "metal-parts" in it.inventory }
        assertEquals(mapOf("metal-parts" to 40, "anvil-recipe" to 1, "rascal" to 1), s.inventory)
        assertEquals(mapOf("wires-recipe" to 10), s.keep)
        assertEquals(setOf("h_refiner_1"), s.goals)
        assertEquals("the move isn't an undo step", "Old stash", env.state.undoInfo.value.lastLabel)
    }

    @Test fun planEngineProducesAPlanForTheSavedStash() = runBlocking {
        env.state.ensureSeeded()
        env.gameData.ensureLoaded()
        env.state.update("Load") { s ->
            s.copy(capacity = 4, inventory = mapOf("metal-parts" to 200, "wires-recipe" to 50, "assorted-seeds" to 300))
        }
        val engine = PlanEngine(env.gameData, env.state, env.scope)
        val snap = withTimeout(10_000) { engine.snapshot.filterNotNull().first { it.state.capacity == 4 } }
        assertEquals(4, snap.state.capacity)
        assertTrue("an over-full stash needs work", snap.plan.over > 0 || snap.plan.sells.isNotEmpty())
        assertEquals("Metal Parts", snap.name("metal-parts"))
        assertTrue(snap.grid.size >= 4)
    }

    @Test fun backupRoundTripsEverything() = runBlocking {
        env.state.ensureSeeded()
        env.state.update("Edit") { s ->
            s.copy(inventory = mapOf("wires-recipe" to 7), keep = mapOf("wires-recipe" to 2), capacity = 112, doneGoals = setOf("h_refiner_1"))
        }
        val saved = env.awaitState { it.capacity == 112 }
        val backup = BackupManager(env.state, env.gameData)
        val out = ByteArrayOutputStream()
        backup.export(out)
        val text = out.toString(Charsets.UTF_8)
        assertTrue(text.contains("\"stash-optimizer\""))

        env.state.update("Wipe") { it.copy(inventory = emptyMap(), keep = emptyMap(), capacity = 64) }
        env.awaitState { it.capacity == 64 }
        assertNull(backup.restore(ByteArrayInputStream(out.toByteArray())))
        val restored = env.awaitState { it.capacity == 112 }
        assertEquals(saved.inventory, restored.inventory)
        assertEquals(saved.keep, restored.keep)
        assertEquals(setOf("h_refiner_1"), restored.doneGoals)
    }

    /** A backup from before MetaForge: old ids, and ARC Tracker needs the app no longer has. */
    @Test fun oldBackupsAreMovedToMetaForgeIds() = runBlocking {
        env.state.ensureSeeded()
        val old = """{"app":"stash-optimizer","version":1,"exportedAt":1,"state":{"inventory":{"metal_parts":30,"wires":4},
            "keep":{"wires":2},"capacity":100,"arcNeeds":{"wires":50},"useArcNeeds":true}}"""
        assertNull(BackupManager(env.state, env.gameData).restore(ByteArrayInputStream(old.toByteArray())))
        val s = env.awaitState { "metal-parts" in it.inventory }
        assertEquals(mapOf("metal-parts" to 30, "wires-recipe" to 4), s.inventory)
        assertEquals(mapOf("wires-recipe" to 2), s.keep)
        assertEquals(100, s.capacity)
    }

    @Test fun badBackupFilesAreRefusedPolitely() = runBlocking {
        env.state.ensureSeeded()
        val backup = BackupManager(env.state, env.gameData)
        listOf("", "hello", """{"app":"something-else","version":1}""").forEach { text ->
            val msg = backup.restore(ByteArrayInputStream(text.toByteArray()))
            assertNotNull("'$text' should be refused", msg)
            assertFalse(msg!!, msg.contains("Exception"))
        }
    }
}
