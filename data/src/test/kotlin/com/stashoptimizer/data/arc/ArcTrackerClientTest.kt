package com.stashoptimizer.data.arc

import com.stashoptimizer.data.keys.ArcKeys
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit

/** Plain JVM tests: every ARC Tracker reply maps to the right plain-English error. */
class ArcTrackerClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: ArcTrackerClient
    private val keys = ArcKeys("arc_k1_appkey12345", "arc_u1_personal12345")

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
        client = ArcTrackerClient(Retrofit.Builder().baseUrl(server.url("/")).client(OkHttpClient()).build())
    }

    @After fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun reply(code: Int, body: String = "", vararg headers: Pair<String, String>) {
        val r = MockResponse().setResponseCode(code).setBody(body)
        headers.forEach { (k, v) -> r.addHeader(k, v) }
        server.enqueue(r)
    }

    private fun error(r: ArcResult<*>): ArcError = (r as ArcResult.Failed).error

    @Test fun sendsBothKeysAsHeaders() = runBlocking {
        reply(200, """{"data":[],"meta":{"requestId":"x"}}""")
        val r = client.stashPage(keys, page = 2, perPage = 500)
        assertTrue(r is ArcResult.Ok)
        val req = server.takeRequest()
        assertEquals("arc_k1_appkey12345", req.getHeader("X-App-Key"))
        assertEquals("Bearer arc_u1_personal12345", req.getHeader("Authorization"))
        assertEquals("/api/v2/user/stash?page=2&per_page=500&sort=slot&locale=en", req.path)
    }

    @Test fun okParsesJson() = runBlocking {
        reply(200, """{"data":{"items":[{"id":"wires","quantity":3}]}}""")
        val r = client.stashPage(keys, 1) as ArcResult.Ok
        assertTrue(r.value.jsonObject.containsKey("data"))
    }

    @Test fun status401IsBadKey() = runBlocking {
        reply(401, """{"error":{"code":"unauthorized","message":"Invalid key"}}""")
        assertEquals(ArcError.BadKey, error(client.stashPage(keys, 1)))
    }

    @Test fun status403IsMissingScopeNamingTheScope() = runBlocking {
        reply(403, """{"error":{"code":"forbidden","message":"Missing scope hideout:read"}}""")
        val e = error(client.hideout(keys))
        assertTrue(e is ArcError.MissingScope)
        assertTrue(e.message, e.message.contains("hideout:read"))
    }

    @Test fun status403SuspendedSaysSo() = runBlocking {
        reply(403, """{"error":{"code":"forbidden","message":"This app is suspended"}}""")
        assertTrue(error(client.stashPage(keys, 1)).message.contains("suspended"))
    }

    @Test fun status404IsNoData() = runBlocking {
        reply(404, """{"error":{"code":"not_found","message":"No stash"}}""")
        assertEquals(ArcError.NoData(ArcEndpoint.STASH), error(client.stashPage(keys, 1)))
    }

    @Test fun status429ReadsResetSecondsAsMillis() = runBlocking {
        reply(429, "", "X-RateLimit-Reset" to "1800000000")
        assertEquals(ArcError.RateLimited(1_800_000_000_000L), error(client.stashPage(keys, 1)))
    }

    @Test fun status503WithShortWaitRetriesOnce() = runBlocking {
        reply(503, "", "Retry-After" to "1")
        reply(200, """{"data":[]}""")
        assertTrue(client.stashPage(keys, 1) is ArcResult.Ok)
        assertEquals(2, server.requestCount)
    }

    @Test fun status503WithLongWaitGivesUp() = runBlocking {
        reply(503, "", "Retry-After" to "120")
        assertEquals(ArcError.Unavailable(120), error(client.stashPage(keys, 1)))
        assertEquals(1, server.requestCount)
    }

    @Test fun otherStatusIsServerError() = runBlocking {
        reply(500, "oops")
        assertEquals(ArcError.Server(500), error(client.stashPage(keys, 1)))
    }

    @Test fun garbageBodyIsUnreadable() = runBlocking {
        reply(200, "<html>not json")
        assertEquals(ArcError.Unreadable, error(client.stashPage(keys, 1)))
    }

    @Test fun noServerIsOffline() = runBlocking {
        server.shutdown()
        assertEquals(ArcError.Offline, error(client.stashPage(keys, 1)))
    }

    @Test fun debugRepliesNeverContainKeys() = runBlocking {
        reply(401, """{"error":{"message":"bad"}}""")
        client.stashPage(keys, 1)
        val raw = client.lastReplies.getValue(ArcEndpoint.STASH)
        assertEquals(401, raw.code)
        assertFalse(raw.toString().contains("arc_u1_"))
        assertFalse(raw.toString().contains("arc_k1_"))
    }

    @Test fun messagesArePlainEnglish() {
        val all = listOf(
            ArcError.MissingKeys, ArcError.BadKey, ArcError.MissingScope(ArcEndpoint.QUESTS, null),
            ArcError.NoData(ArcEndpoint.STASH), ArcError.RateLimited(null), ArcError.Unavailable(null),
            ArcError.Offline, ArcError.Server(502), ArcError.Unreadable,
        )
        all.forEach { e ->
            assertTrue(e.message.isNotBlank())
            assertFalse(e.message, e.message.contains("Exception"))
        }
    }
}
