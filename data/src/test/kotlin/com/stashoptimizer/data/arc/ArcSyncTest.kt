package com.stashoptimizer.data.arc

import com.stashoptimizer.core.model.StashSize
import com.stashoptimizer.data.TestEnv
import com.stashoptimizer.data.keys.ArcKeys
import com.stashoptimizer.data.keys.SecureKeyStore
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The whole sync: ARC Tracker replies (from a fake server) to a review, then saved to Room. */
@RunWith(RobolectricTestRunner::class)
class ArcSyncTest {
    private val server = MockWebServer()
    private lateinit var env: TestEnv
    private lateinit var sync: ArcSyncRepository
    private val keys = ArcKeys("arc_k1_appkey12345", "arc_u1_personal12345")

    /** Path -> (status, body). */
    private val replies = mutableMapOf<String, Pair<Int, String>>()

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                val (code, body) = replies[path] ?: (404 to """{"error":{"code":"not_found","message":"none"}}""")
                return MockResponse().setResponseCode(code).setBody(body)
            }
        }
        server.start()
        env = TestEnv(server.url("/").toString())
        // SecureKeyStore is only touched for keys(); the keyed fetch below skips it (no Android Keystore here).
        sync = ArcSyncRepository(env.arc, SecureKeyStore(env.context), env.gameData, env.state, env.prefs, env.db)
    }

    @After fun tearDown() {
        env.close()
        server.shutdown()
    }

    @Test fun syncReadsStashWorkshopAndProgressThenSaves() = runBlocking {
        replies["/api/v2/user/stash"] = 200 to """
            {"data":{"items":[
                {"itemId":"wires","name":"Wires","quantity":30},
                {"itemId":"metal_parts","name":"Metal Parts","quantity":12},
                {"itemId":"wires","name":"Wires","quantity":5},
                {"itemId":"brand_new_thing","name":"Brand New Thing","type":"Trinket","quantity":2,"value":900},
                {"itemId":"some_research","name":"Notes","type":"Research","quantity":1},
                {"name":"Mystery Object","quantity":1}
            ],"updatedAt":"2026-12-18T10:00:00Z"},
            "meta":{"requestId":"r1","pagination":{"page":1,"hasMore":false}}}
        """.trimIndent()
        replies["/api/v2/user/hideout"] = 200 to """{"data":[{"id":"stash","level":3},{"id":"refiner","level":2},{"id":"workbench","level":1}]}"""
        replies["/api/v2/user/quests"] = 403 to """{"error":{"code":"forbidden","message":"Missing scope quests:read"}}"""
        // projects: 404 (no data) must not add a warning.

        env.state.ensureSeeded()
        env.gameData.ensureLoaded()
        val review = (sync.fetch(keys, env.gameData.catalog()) as ArcResult.Ok).value

        assertEquals(35, review.rows["wires"])
        assertEquals(12, review.rows["metal_parts"])
        assertEquals(2, review.rows["brand_new_thing"])
        assertTrue("research items are skipped", "some_research" !in review.rows)
        assertEquals(listOf("Mystery Object"), review.unmatched)
        assertEquals("Brand New Thing", review.placeholders.getValue("brand_new_thing").name)
        assertEquals(StashSize.forLevel(3), review.capacity)
        assertEquals(mapOf("refiner" to 2), review.benchLevels.filterKeys { it == "refiner" })
        assertEquals(1, review.warnings.size)
        assertTrue(review.warnings.single().contains("quests:read"))
        assertNotNull(review.readFromGameAt)
        assertTrue("next stash level needs something", review.needs.isNotEmpty())

        sync.apply(review, review.rows, replace = true)
        val s = env.awaitState { it.inventory["wires"] == 35 }
        assertEquals(StashSize.forLevel(3), s.capacity)
        assertEquals(2, s.benchLevels["refiner"])
        assertEquals(review.needs, s.arcNeeds)
        assertTrue("brand_new_thing" in s.extraItems)
        assertEquals(review.takenAt, env.db.snapshots().latest()?.takenAt)
        assertEquals(review.takenAt, env.prefs.current().lastSyncAt)
        assertEquals("ARC Tracker sync", env.state.undoInfo.value.lastLabel)
    }

    @Test fun badKeysStopTheSync() = runBlocking {
        replies["/api/v2/user/stash"] = 401 to """{"error":{"code":"unauthorized","message":"bad"}}"""
        env.gameData.ensureLoaded()
        val r = sync.fetch(keys, env.gameData.catalog())
        assertEquals(ArcError.BadKey, (r as ArcResult.Failed).error)
    }

    @Test fun pagesAreFollowedUntilTheLastOne() = runBlocking {
        env.gameData.ensureLoaded()
        // 500 entries on page 1 means "maybe more"; the fake server answers every page the same, so the
        // repository's page limit must stop it.
        val page = (1..500).joinToString(",", "{\"data\":[", "]}") { """{"itemId":"wires","quantity":1}""" }
        replies["/api/v2/user/stash"] = 200 to page
        val review = (sync.fetch(keys, env.gameData.catalog()) as ArcResult.Ok).value
        val stashCalls = server.requestCount - 3 // hideout, quests, projects
        assertTrue("stopped after $stashCalls pages", stashCalls in 2..50)
        assertEquals(500 * stashCalls, review.rows["wires"])
    }
}
