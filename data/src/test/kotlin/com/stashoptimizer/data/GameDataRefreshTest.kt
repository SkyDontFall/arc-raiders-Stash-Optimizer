package com.stashoptimizer.data

import com.stashoptimizer.data.gamedata.RefreshResult
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.atomic.AtomicInteger

/** A refresh against fake MetaForge and GitHub servers: paging, a rate limit, the result saved and saved ids moved. */
@RunWith(RobolectricTestRunner::class)
class GameDataRefreshTest {
    private val server = MockWebServer()
    private lateinit var env: TestEnv
    private val requests = mutableListOf<RecordedRequest>()
    private val rateLimitOnce = AtomicInteger(1)
    @Volatile private var itemsStatus = 200

    /** 320 filler items so the refresh passes its "looks complete" check, plus the ones the test looks at. */
    private val items: List<String> = listOf(
        """{"id":"metal-parts","name":"Metal Parts","item_type":"Basic Material","value":75,"stat_block":{"stackSize":50}}""",
        """{"id":"wires-recipe","name":"Wires","item_type":"Topside Material","value":200,"stat_block":{"stackSize":20}}""",
        """{"id":"heavy-ammo","name":"Heavy Ammo","item_type":"Ammunition","value":12,"workbench":"Workbench","stat_block":{"stackSize":80},
            "components":[{"quantity":3,"component":{"id":"metal-parts"}}],"relationships":{"recipes":[{"outputQuantity":10,"station":"Workbench"}]}}""",
    ) + (1..320).map { """{"id":"thing-$it","name":"Thing $it","item_type":"Trinket","value":$it}""" }

    private fun page(list: List<String>, page: Int, total: Int, pages: Int) =
        """{"data":[${list.joinToString(",")}],"pagination":{"page":$page,"limit":200,"total":$total,"totalPages":$pages,"hasNextPage":true}}"""

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val url = request.requestUrl!!
                val path = url.encodedPath
                return when {
                    path == "/api/arc-raiders/items" -> {
                        if (itemsStatus != 200) return MockResponse().setResponseCode(itemsStatus)
                        if (rateLimitOnce.getAndDecrement() > 0) return MockResponse().setResponseCode(429).setHeader("Retry-After", "1")
                        // Two pages; the last one still says hasNextPage (as MetaForge's does), so the client must count.
                        val p = url.queryParameter("page")!!.toInt()
                        val half = items.size / 2
                        MockResponse().setBody(if (p == 1) page(items.take(half), 1, items.size, 2) else page(items.drop(half), p, items.size, 2))
                    }
                    path == "/api/arc-raiders/quests" -> MockResponse().setBody(
                        """{"data":[{"id":"a-bad-feeling","name":"A Bad Feeling","required_items":[{"item_id":"wires-recipe","quantity":3}]}],
                            "pagination":{"page":1,"total":1,"totalPages":1,"hasNextPage":false}}""",
                    )
                    path.startsWith("/github-api/repos/RaidTheory/arcraiders-data/git/trees/") -> MockResponse().setBody(
                        """{"tree":[{"path":"hideout","type":"tree"},{"path":"hideout/refiner.json","type":"blob"},
                            {"path":"items/x.json","type":"blob"},{"path":"projects.json","type":"blob"}]}""",
                    )
                    path.endsWith("/hideout/refiner.json") -> MockResponse().setBody(
                        """{"id":"refiner","name":{"en":"Refiner"},"maxLevel":3,"levels":[{"level":1,"requirementItemIds":[{"itemId":"metal_parts","quantity":60}]}]}""",
                    )
                    path.endsWith("/projects.json") -> MockResponse().setBody(
                        """[{"id":"p","name":{"en":"P"},"phases":[{"name":{"en":"One"},"requirementItemIds":[{"itemId":"wires","quantity":5}]}]}]""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        env = TestEnv()
        env.useFakeServers(server.url("/").toString())
    }

    @After fun tearDown() {
        env.close()
        server.shutdown()
    }

    @Test fun refreshDownloadsSavesAndMovesSavedIds() = runBlocking {
        env.state.ensureSeeded()
        env.state.update("Stash") { it.copy(inventory = mapOf("metal_parts" to 9)) }

        val r = env.gameData.refresh()
        assertTrue("$r", r is RefreshResult.Updated)
        assertEquals(items.size, (r as RefreshResult.Updated).items)
        val c = env.gameData.catalog()
        assertEquals(items.size, c.items.size)
        assertEquals(10, c.byId.getValue("heavy-ammo").craftQuantity)
        assertEquals(listOf("workbench"), c.byId.getValue("heavy-ammo").benches)
        assertEquals(mapOf("metal-parts" to 60), c.modules.single().levels.single().req)
        assertEquals(mapOf("wires-recipe" to 5), c.projects.single().phases.single().req)
        assertEquals(mapOf("wires-recipe" to 3), c.quests.single().req)
        assertTrue(!c.fromBundle)
        assertEquals(mapOf("metal-parts" to 9), env.awaitState { "metal-parts" in it.inventory }.inventory)
        assertTrue(env.prefs.current().lastGameDataCheck != null)

        val itemCalls = requests.filter { it.requestUrl!!.encodedPath == "/api/arc-raiders/items" }
        assertEquals("one 429, then two pages", 3, itemCalls.size)
        assertTrue(itemCalls.all { it.getHeader("User-Agent")!!.startsWith("StashOptimizer/") })
        assertTrue("no key saved, so none sent", itemCalls.all { it.getHeader("X-API-Key") == null })
        assertTrue(itemCalls.drop(1).all { it.requestUrl!!.queryParameter("includeComponents") == "true" })

        // Nothing changed upstream.
        assertEquals(RefreshResult.AlreadyCurrent, env.gameData.refresh())
    }

    @Test fun aFailedRefreshKeepsTheCurrentData() = runBlocking {
        env.gameData.ensureLoaded()
        val before = env.gameData.catalog()
        itemsStatus = 503
        val r = env.gameData.refresh()
        assertTrue("$r", r is RefreshResult.Failed)
        assertTrue((r as RefreshResult.Failed).message, r.message.contains("MetaForge"))
        assertEquals(before, env.gameData.catalog())
        assertNull(env.gameData.progress.value)
    }
}
