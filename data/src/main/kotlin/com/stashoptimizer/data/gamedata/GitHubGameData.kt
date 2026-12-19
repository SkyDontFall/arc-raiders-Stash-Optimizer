package com.stashoptimizer.data.gamedata

import com.stashoptimizer.core.gamedata.GameData
import com.stashoptimizer.core.gamedata.GameDataParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Downloads game data from github.com/RaidTheory/arcraiders-data.
 *
 * One GitHub API call lists the repository tree; the JSON files are then read from raw.githubusercontent.com.
 * The repository zip is ~185 MB of images, so it isn't used. Folder hashes from the tree let a refresh skip
 * the download when nothing changed.
 */
@Singleton
class GitHubGameData @Inject constructor(@Named("plain") private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    data class Tree(val files: List<String>, val hashes: Map<String, String>)

    suspend fun tree(): Tree = withContext(Dispatchers.IO) {
        val body = get("$API/repos/$REPO/git/trees/$BRANCH?recursive=1")
        val entries = (json.parseToJsonElement(body) as JsonObject)["tree"] as? JsonArray ?: throw IOException("No tree")
        val files = ArrayList<String>()
        val hashes = HashMap<String, String>()
        for (e in entries) {
            val o = e as? JsonObject ?: continue
            val path = (o["path"] as? JsonPrimitive)?.content ?: continue
            val sha = (o["sha"] as? JsonPrimitive)?.content ?: continue
            if (path in WATCHED) hashes[path] = sha
            if ((o["type"] as? JsonPrimitive)?.content != "blob") continue
            if (path == "projects.json" || DIRS.any { d -> path.startsWith("$d/") && path.endsWith(".json") && path.count { it == '/' } == 1 }) {
                files += path
            }
        }
        Tree(files, hashes)
    }

    suspend fun download(tree: Tree, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): GameData = coroutineScope {
        val gate = Semaphore(12)
        var done = 0
        val total = tree.files.size
        val contents = tree.files.map { path ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    val text = get("$RAW/$REPO/$BRANCH/$path")
                    synchronized(this@GitHubGameData) { done++; onProgress(done, total) }
                    path to text
                }
            }
        }.awaitAll().toMap()
        fun dir(d: String) = contents.filterKeys { it.startsWith("$d/") }.toSortedMap().values.toList()
        val projects = contents["projects.json"] ?: throw IOException("projects.json missing")
        GameDataParser.parse(dir("items"), dir("hideout"), dir("quests"), projects, LocalDate.now().toString())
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
        private val DIRS = listOf("items", "hideout", "quests")
        private val WATCHED = DIRS + "projects.json"
    }
}
