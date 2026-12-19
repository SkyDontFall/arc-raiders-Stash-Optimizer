package com.stashoptimizer.data

import com.stashoptimizer.core.model.FurnitureType
import com.stashoptimizer.core.model.OwnedFurniture
import com.stashoptimizer.core.model.StateOps
import com.stashoptimizer.core.model.UserState
import com.stashoptimizer.data.backup.BackupManager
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
        assertEquals(581, c.items.size)
        assertEquals(9, c.modules.size)
        assertTrue(c.goals.isNotEmpty())
        assertNotNull(c.byId["wires"])

        // Second launch: the catalogue comes from Room, not the asset.
        val again = com.stashoptimizer.data.gamedata.GameDataRepository(
            env.context, env.db, com.stashoptimizer.data.gamedata.GitHubGameData(env.http), env.arc, env.prefs,
        )
        again.ensureLoaded()
        val c2 = again.catalog()
        assertEquals(c.items.size, c2.items.size)
        assertEquals(c.goals.map { it.id }, c2.goals.map { it.id })
        assertEquals(c.byId.getValue("equalizer"), c2.byId.getValue("equalizer"))
    }

    @Test fun planEngineProducesAPlanForTheSavedStash() = runBlocking {
        env.state.ensureSeeded()
        env.gameData.ensureLoaded()
        env.state.update("Load") { s ->
            s.copy(capacity = 4, inventory = mapOf("metal_parts" to 200, "wires" to 50, "assorted_seeds" to 300))
        }
        val engine = PlanEngine(env.gameData, env.state, env.scope)
        val snap = withTimeout(10_000) { engine.snapshot.filterNotNull().first { it.state.capacity == 4 } }
        assertEquals(4, snap.state.capacity)
        assertTrue("an over-full stash needs work", snap.plan.over > 0 || snap.plan.sells.isNotEmpty())
        assertEquals("Metal Parts", snap.name("metal_parts"))
        assertTrue(snap.grid.size >= 4)
    }

    @Test fun backupRoundTripsEverything() = runBlocking {
        env.state.ensureSeeded()
        env.state.update("Edit") { s -> s.copy(inventory = mapOf("wires" to 7), keep = mapOf("wires" to 2), capacity = 112) }
        val saved = env.awaitState { it.capacity == 112 }
        val backup = BackupManager(env.state)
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
    }

    @Test fun badBackupFilesAreRefusedPolitely() = runBlocking {
        env.state.ensureSeeded()
        val backup = BackupManager(env.state)
        listOf("", "hello", """{"app":"something-else","version":1}""").forEach { text ->
            val msg = backup.restore(ByteArrayInputStream(text.toByteArray()))
            assertNotNull("'$text' should be refused", msg)
            assertFalse(msg!!, msg.contains("Exception"))
        }
    }
}
