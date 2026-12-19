package com.stashoptimizer.data.arc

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

/** The whole sync: ARC Tracker's stash (from a fake server) to a review, matched to MetaForge items, then saved. */
@RunWith(RobolectricTestRunner::class)
class ArcSyncTest {
    private val server = MockWebServer()
    private lateinit var env: TestEnv
    private lateinit var sync: ArcSyncRepository
    private val keys = ArcKeys("arc_k1_appkey12345", "arc_u1_personal12345")

    /** Path -> (status, body). */
    private val replies = mutableMapOf<String, Pair<Int, String>>()
    private val paths = mutableListOf<String>()

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                synchronized(paths) { paths += path }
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

    private val stash = """
        {"data":{"items":[
            {"itemId":"wires","name":"Wires","quantity":30},
            {"itemId":"metal_parts","name":"Metal Parts","quantity":12},
            {"itemId":"wires","name":"Wires","quantity":5},
            {"itemId":"anvil_blueprint","name":"Anvil Blueprint","quantity":1},
            {"itemId":"brand_new_thing","name":"Brand New Thing","type":"Trinket","quantity":2,"value":900},
            {"itemId":"some_research","name":"Notes","type":"Research","quantity":1},
            {"name":"Mystery Object","quantity":1}
        ],"capacity":136,"updatedAt":"2026-12-18T10:00:00Z"},
        "meta":{"requestId":"r1","pagination":{"page":1,"hasMore":false}}}
    """.trimIndent()

    @Test fun syncReadsOnlyTheStashAndMatchesMetaForgeIds() = runBlocking {
        replies["/api/v2/user/stash"] = 200 to stash
        env.state.ensureSeeded()
        env.gameData.ensureLoaded()
        val review = (sync.fetch(keys, env.gameData.catalog()) as ArcResult.Ok).value

        assertEquals("only the stash endpoint is called", listOf("/api/v2/user/stash"), paths.distinct())
        assertEquals(35, review.rows["wires-recipe"])
        assertEquals(12, review.rows["metal-parts"])
        assertEquals(1, review.rows["anvil-recipe"])
        assertEquals(2, review.rows["brand_new_thing"])
        assertTrue("research items are skipped", "some_research" !in review.rows)
        assertEquals(listOf("brand_new_thing", "name:mystery object"), review.unmatched.map { it.key })
        assertEquals(listOf(true, false), review.unmatched.map { it.hasId })
        assertEquals("Brand New Thing", review.placeholders.getValue("brand_new_thing").name)
        assertEquals(136, review.capacity)
        assertNotNull(review.readFromGameAt)

        sync.apply(review, review.rows, replace = true)
        val s = env.awaitState { it.inventory["wires-recipe"] == 35 }
        assertEquals(136, s.capacity)
        assertTrue("brand_new_thing" in s.extraItems)
        assertEquals(review.takenAt, env.db.snapshots().latest()?.takenAt)
        assertEquals(review.takenAt, env.prefs.current().lastSyncAt)
        assertEquals("ARC Tracker sync", env.state.undoInfo.value.lastLabel)
    }

    @Test fun handMadeMatchesAreRememberedForTheNextSync() = runBlocking {
        replies["/api/v2/user/stash"] = 200 to stash
        env.state.ensureSeeded()
        env.gameData.ensureLoaded()
        val first = (sync.fetch(keys, env.gameData.catalog()) as ArcResult.Ok).value
        val placeholder = first.unmatched.first { it.hasId }
        val nameOnly = first.unmatched.first { !it.hasId }

        val matched = sync.match(sync.match(first, placeholder, "rubber-duck"), nameOnly, "metal-parts")
        assertEquals(2, matched.rows["rubber-duck"])
        assertEquals(13, matched.rows["metal-parts"])
        assertTrue("brand_new_thing" !in matched.rows)
        assertTrue(matched.unmatched.isEmpty())
        assertTrue(matched.placeholders.isEmpty())

        val overrides = env.awaitState { it.idOverrides.size == 2 }.idOverrides
        val again = (sync.fetch(keys, env.gameData.catalog(), overrides) as ArcResult.Ok).value
        assertEquals(2, again.rows["rubber-duck"])
        assertEquals(13, again.rows["metal-parts"])
        assertTrue(again.unmatched.isEmpty())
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
        val stashCalls = server.requestCount
        assertTrue("stopped after $stashCalls pages", stashCalls in 2..50)
        assertEquals(500 * stashCalls, review.rows["wires-recipe"])
    }
}
