package com.stashoptimizer.data.gamedata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Workshop upgrade costs (hideout/\*.json) and project phase costs (projects.json) from
 * github.com/RaidTheory/arcraiders-data (MIT), because MetaForge doesn't publish them.
 *
 * One GitHub API call lists the repository tree; the ten or so files are then read from raw.githubusercontent.com.
 */
@Singleton
class CommunityGameData @Inject constructor(@Named("plain") private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Where requests go. Tests point them at a fake server. */
    internal var apiBase = API
    internal var rawBase = RAW

    data class Workshop(val hideout: List<JsonObject>, val projects: List<JsonObject>)

    suspend fun download(): Workshop = coroutineScope {
        val tree = withContext(Dispatchers.IO) { get("$apiBase/repos/$REPO/git/trees/$BRANCH?recursive=1") }
        val entries = (json.parseToJsonElement(tree) as? JsonObject)?.get("tree") as? JsonArray ?: throw IOException("No tree")
        val files = entries.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val path = (o["path"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            path.takeIf { (o["type"] as? JsonPrimitive)?.content == "blob" && it.startsWith("hideout/") && it.endsWith(".json") && it.count { c -> c == '/' } == 1 }
        }.sorted()
        val hideout = files.map { path -> async(Dispatchers.IO) { json.parseToJsonElement(get("$rawBase/$REPO/$BRANCH/$path")) as? JsonObject } }
        val projects = async(Dispatchers.IO) { json.parseToJsonElement(get("$rawBase/$REPO/$BRANCH/projects.json")) as? JsonArray }
        Workshop(
            hideout = hideout.awaitAll().filterNotNull(),
            projects = projects.await()?.filterIsInstance<JsonObject>() ?: throw IOException("projects.json missing"),
        )
    }

    private fun get(url: String): String {
        val req = Request.Builder().url(url).header("Accept", "application/json").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw HttpStatusException(r.code)
            return r.body.string()
        }
    }

    class HttpStatusException(val code: Int) : IOException("HTTP $code")

    companion object {
        const val REPO = "RaidTheory/arcraiders-data"
        const val BRANCH = "main"
        private const val API = "https://api.github.com"
        private const val RAW = "https://raw.githubusercontent.com"
    }
}
