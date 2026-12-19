package com.stashoptimizer.data.gamedata

import com.stashoptimizer.data.keys.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * MetaForge's public ARC Raiders API: https://metaforge.app/arc-raiders/api (terms: https://metaforge.app/api-access).
 *
 * Free with a visible credit to metaforge.app, which the app shows on the Plan screen and in Settings. Without a key
 * MetaForge allows 20 requests a minute; a refresh needs about 18 (16 pages of items, 2 of quests), so on a 429 this
 * waits as long as MetaForge asks and carries on. The optional API key is sent in X-API-Key and never logged.
 *
 * Only called from the Refresh button and the weekly job, never when a screen opens.
 */
@Singleton
class MetaForgeClient @Inject constructor(
    @Named("plain") private val http: OkHttpClient,
    private val keys: SecureKeyStore,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Where requests go. Tests point it at a fake server. */
    internal var baseUrl = BASE

    /** Something MetaForge refused or got wrong, with a plain-English message. */
    class MetaForgeException(val code: Int, override val message: String) : IOException(message)

    /** Every item, with crafting components, recycling and recipes. */
    suspend fun items(onProgress: (done: Int, total: Int?) -> Unit = { _, _ -> }): List<JsonObject> =
        pages("/items?includeComponents=true", ITEM_PAGE, onProgress)

    suspend fun quests(onProgress: (done: Int, total: Int?) -> Unit = { _, _ -> }): List<JsonObject> =
        pages("/quests", QUEST_PAGE, onProgress)

    /** One raw reply, pretty-printed later by the Debug screen. Contains no key. */
    suspend fun raw(path: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        val req = request(path, keys.metaForgeKey())
        http.newCall(req).execute().use { r -> r.code to r.body.string() }
    }

    /** The Test button: one tiny request with [key]. Returns null when it works, or what's wrong. */
    suspend fun test(key: String): String? = try {
        get("/items?limit=1&minimal=true", key, waitOn429 = false)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: MetaForgeException) {
        e.message
    } catch (e: UnknownHostException) {
        "No internet connection. Try again when you're online."
    } catch (e: IOException) {
        "MetaForge couldn't be reached. Try again in a moment."
    }

    /**
     * Reads every page. MetaForge's last page can still say hasNextPage, so this stops once it has the total,
     * reaches totalPages, or gets an empty page.
     */
    private suspend fun pages(path: String, limit: Int, onProgress: (Int, Int?) -> Unit): List<JsonObject> {
        val key = keys.metaForgeKey()
        val out = ArrayList<JsonObject>()
        var page = 1
        while (page <= MAX_PAGES) {
            val root = get("$path${if ('?' in path) '&' else '?'}page=$page&limit=$limit", key)
            val data = (root["data"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            out += data
            val p = root["pagination"] as? JsonObject
            val total = (p?.get("total") as? JsonPrimitive)?.intOrNull
            val pages = (p?.get("totalPages") as? JsonPrimitive)?.intOrNull
            onProgress(out.size, total)
            if (data.isEmpty() || (total != null && out.size >= total) || (pages != null && page >= pages)) break
            page++
        }
        return out
    }

    private suspend fun get(path: String, key: String?, waitOn429: Boolean = true): JsonObject {
        var waits = 0
        while (true) {
            val (code, retryAfter, body) = withContext(Dispatchers.IO) {
                http.newCall(request(path, key)).execute().use { r ->
                    Triple(r.code, r.header("Retry-After")?.trim()?.toLongOrNull(), r.body.string())
                }
            }
            when {
                code in 200..299 -> return runCatching { json.parseToJsonElement(body) as JsonObject }
                    .getOrElse { throw MetaForgeException(code, "MetaForge sent a reply this app couldn't read. Try again later.") }
                code == 429 && waitOn429 && waits < MAX_WAITS -> {
                    waits++
                    delay((retryAfter ?: DEFAULT_WAIT_S).coerceIn(1, MAX_WAIT_S) * 1000)
                }
                code == 429 -> throw MetaForgeException(
                    code,
                    "MetaForge is limiting requests right now. Try again in a minute" +
                        (if (key == null) ", or add a MetaForge API key in Settings for a limit of your own." else "."),
                )
                (code == 401 || code == 403) && key != null -> throw MetaForgeException(
                    code, "MetaForge didn't accept your API key. Check it in Settings, or remove it: the key is optional.",
                )
                code >= 500 -> throw MetaForgeException(code, "MetaForge had a problem (error $code). Try again later.")
                else -> throw MetaForgeException(code, "MetaForge refused the request (error $code). Try again later.")
            }
        }
    }

    private fun request(path: String, key: String?): Request = Request.Builder()
        .url(baseUrl + path)
        .header("Accept", "application/json")
        .header("User-Agent", USER_AGENT)
        .apply { if (key != null) header("X-API-Key", key) }
        .build()

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()

    companion object {
        const val BASE = "https://metaforge.app/api/arc-raiders"
        const val CREDIT_URL = "https://metaforge.app"
        /** MetaForge asks for a User-Agent naming the project. */
        const val USER_AGENT = "StashOptimizer/1.0 (personal Android app for ARC Raiders)"
        /** The most MetaForge allows per page when components are included. */
        private const val ITEM_PAGE = 100
        private const val QUEST_PAGE = 100
        private const val MAX_PAGES = 60
        private const val MAX_WAITS = 6
        private const val DEFAULT_WAIT_S = 30L
        private const val MAX_WAIT_S = 70L
    }
}
