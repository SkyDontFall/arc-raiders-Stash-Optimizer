package app.stashopt.net

import app.stashopt.core.ArcTrackerParser
import app.stashopt.core.StashEntry
import app.stashopt.security.KeyKind
import app.stashopt.security.KeyVault
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import okhttp3.HttpUrl
import okhttp3.Request

/** MetaForge game data. Called only from Refresh and the weekly job, never on screen loads. */
class MetaForgeClient(private val vault: KeyVault) {
    private val host = "metaforge.app"
    private val client = Http.clientFor(host) {
        vault.get(KeyKind.METAFORGE)?.let { mapOf("X-API-Key" to it) } ?: emptyMap()
    }

    private fun url(path: String, page: Int, limit: Int, components: Boolean) = HttpUrl.Builder()
        .scheme("https").host(host).addPathSegments("api/arc-raiders/$path")
        .addQueryParameter("page", page.toString())
        .addQueryParameter("limit", limit.toString())
        .apply { if (components) addQueryParameter("includeComponents", "true") }
        .build()

    /**
     * GET with retries. 429: waits Retry-After (at most 60 s). A dropped or slow connection
     * (common on mobile data and right after the phone wakes) is retried after 2 s, then 6 s.
     * Up to 3 tries. Returns the body.
     */
    private suspend fun get(u: HttpUrl): String {
        repeat(3) { attempt ->
            val last = attempt == 2
            try {
                client.newCall(Request.Builder().url(u).get().build()).execute().use { r ->
                    if (r.isSuccessful) return Http.readCapped(r)
                    val f = Http.failure(r)
                    if (r.code == 429 && !last) {
                        delay(((f.retryAfterSec ?: 30L).coerceIn(1, 60)) * 1000)
                    } else throw f
                }
            } catch (e: java.io.IOException) {
                if (last || !Errors.isTransient(e)) throw e
                delay(if (attempt == 0) 2000 else 6000)
            }
        }
        throw HttpFailure(429, null, null)
    }

    suspend fun fetchAll(path: String, components: Boolean, maxPages: Int, onPage: (Int) -> Unit): List<JsonObject> {
        val hasKey = vault.get(KeyKind.METAFORGE) != null
        val out = ArrayList<JsonObject>()
        var page = 1
        while (page <= maxPages) {
            onPage(page)
            val body = get(url(path, page, 100, components))
            val root = Json.parseToJsonElement(body) as? JsonObject ?: break
            (root["data"] as? JsonArray)?.forEach { (it as? JsonObject)?.let(out::add) }
            val more = ((root["pagination"] as? JsonObject)?.get("hasNextPage") as? JsonPrimitive)?.booleanOrNull ?: false
            if (!more) break
            page++
            // 20 requests a minute without a key.
            delay(if (hasKey) 400 else 3200)
        }
        return out
    }

    /** Raw first item / quest, for the debug screen (debug builds only). */
    suspend fun rawSample(path: String): String = get(url(path, 1, 1, path == "items"))

    /** Test button: one tiny request. */
    suspend fun test(): String = try {
        get(url("items", 1, 1, false)); if (vault.get(KeyKind.METAFORGE) != null) "MetaForge answered. Your key works." else "MetaForge answered (no key saved, which is fine)."
    } catch (e: HttpFailure) {
        when (e.code) {
            401, 403 -> "MetaForge didn't accept the key. Check it on your metaforge.app profile page."
            429 -> "MetaForge says too many requests. Try again in a minute."
            else -> "MetaForge had a problem (error ${e.code}). Try again later."
        }
    } catch (e: Exception) { Errors.plain(e) }
}

data class StashResult(val entries: List<StashEntry>, val capacity: Int?, val rawFirstPage: String, val used: Int? = null,
    val research: List<String> = emptyList(), val overflow: Int? = null, val overflowEntries: List<StashEntry>? = null)

/** ARC Tracker: GET /api/v2/user/stash and /api/v2/user/hideout with keys; public game data without keys. */
class ArcTrackerClient(private val vault: KeyVault) {
    private val host = "arctracker.io"
    /** One client per account, each sending the shared app key and that account's own API key. */
    private val clients = java.util.concurrent.ConcurrentHashMap<String, okhttp3.OkHttpClient>()
    private fun clientFor(profile: String) = clients.getOrPut(profile) {
        Http.clientFor(host) {
            val app = vault.get(KeyKind.ARC_APP); val user = vault.get(KeyKind.ARC_USER, profile)
            buildMap {
                if (app != null) put("X-App-Key", app)
                if (user != null) put("Authorization", "Bearer $user")
            }
        }
    }

    suspend fun hasKeys(profile: String = vault.active) = vault.get(KeyKind.ARC_APP) != null && vault.get(KeyKind.ARC_USER, profile) != null

    suspend fun fetchStash(profile: String = vault.active): StashResult {
        if (!hasKeys(profile)) throw MissingKeys()
        val client = clientFor(profile)
        val per = 500
        val all = ArrayList<StashEntry>()
        var cap: Int? = null
        var used: Int? = null
        var raw = ""
        val research = ArrayList<String>()
        var overflow: Int? = null
        var overflowEntries: List<StashEntry>? = null
        for (page in 1..20) {
            val u = HttpUrl.Builder().scheme("https").host(host).addPathSegments("api/v2/user/stash")
                .addQueryParameter("locale", "en").addQueryParameter("page", page.toString())
                .addQueryParameter("per_page", per.toString()).addQueryParameter("sort", "name").build()
            val body = client.newCall(Request.Builder().url(u).get().build()).execute().use { r ->
                if (!r.isSuccessful) throw Http.failure(r)
                Http.readCapped(r)
            }
            if (page == 1) raw = body
            val p = ArcTrackerParser.parse(body, page, per)
            all += p.entries
            cap = cap ?: p.capacity
            used = used ?: p.used
            research += p.research
            overflow = overflow ?: p.overflow
            overflowEntries = overflowEntries ?: p.overflowEntries
            if (!p.hasMore) break
        }
        return StashResult(all, cap, raw, used, research, overflow, overflowEntries)
    }

    class MissingKeys : Exception()

    /** Public game data: no keys are sent. */
    private val publicClient = Http.clientFor(host) { emptyMap() }

    /** GET /api/<path> (hideout or projects). Returns the body. */
    fun fetchPublic(path: String): String {
        require(path == "hideout" || path == "projects")
        val u = HttpUrl.Builder().scheme("https").host(host).addPathSegments("api/$path").build()
        return publicClient.newCall(Request.Builder().url(u).get().build()).execute().use { r ->
            if (!r.isSuccessful) throw Http.failure(r)
            Http.readCapped(r)
        }
    }

    /** The player's workshop levels. Needs an API key with Hideout ticked. */
    suspend fun fetchUserHideout(profile: String = vault.active): String {
        if (!hasKeys(profile)) throw MissingKeys()
        val client = clientFor(profile)
        val u = HttpUrl.Builder().scheme("https").host(host).addPathSegments("api/v2/user/hideout").addQueryParameter("locale", "en").build()
        return client.newCall(Request.Builder().url(u).get().build()).execute().use { r ->
            if (!r.isSuccessful) throw Http.failure(r)
            Http.readCapped(r)
        }
    }

    /**
     * Another user endpoint: quests, projects, blueprints or profile (GET /api/v2/user/<path>).
     * Needs its scope ticked on the API key; a 403 means it isn't.
     */
    suspend fun fetchUser(path: String, params: Map<String, String> = emptyMap(), profile: String = vault.active): String {
        require(path in setOf("quests", "projects", "blueprints", "profile", "loadout"))
        if (!hasKeys(profile)) throw MissingKeys()
        val b = HttpUrl.Builder().scheme("https").host(host).addPathSegments("api/v2/user/$path").addQueryParameter("locale", "en")
        for ((k, v) in params) b.addQueryParameter(k, v)
        return clientFor(profile).newCall(Request.Builder().url(b.build()).get().build()).execute().use { r ->
            if (!r.isSuccessful) throw Http.failure(r)
            Http.readCapped(r)
        }
    }

    /**
     * The player's own Outpost layout: GET /api/me/outpost, an undocumented endpoint the website
     * uses (user auth, progress:read). May refuse the app's API key (401/403/404).
     */
    suspend fun fetchMyOutpost(profile: String = vault.active): String = fetchMe("outpost", profile)

    /** The website's own /api/me/<path> (outpost or progress): undocumented, user auth; may refuse the app's key. */
    suspend fun fetchMe(path: String, profile: String = vault.active): String {
        require(path == "outpost" || path == "progress")
        if (!hasKeys(profile)) throw MissingKeys()
        val u = HttpUrl.Builder().scheme("https").host(host).addPathSegments("api/me/$path").addQueryParameter("locale", "en").build()
        return clientFor(profile).newCall(Request.Builder().url(u).get().build()).execute().use { r ->
            if (!r.isSuccessful) throw Http.failure(r)
            Http.readCapped(r)
        }
    }

    /** A published Outpost by its share code: public GET /api/v1/outposts/{code}, no keys sent. */
    fun fetchOutpost(code: String): String {
        require(code.all { it.isLetterOrDigit() } && code.length in 6..12)
        val u = HttpUrl.Builder().scheme("https").host(host).addPathSegments("api/v1/outposts").addPathSegment(code).addQueryParameter("locale", "en").build()
        return publicClient.newCall(Request.Builder().url(u).get().build()).execute().use { r ->
            if (!r.isSuccessful) throw Http.failure(r)
            Http.readCapped(r)
        }
    }

    /** (keys work, plain message). A 404 means the keys work but there is no stash yet. */
    suspend fun test(): Pair<Boolean, String> = try {
        fetchStash().let { true to "Connected: ${it.entries.size} item types found in your stash." }
    } catch (e: Exception) { (e is HttpFailure && e.code == 404) to Errors.arcTracker(e) }
}

object Errors {
    /** Plain-English message. Never includes a request, URL with keys, headers or stack trace. */
    fun plain(e: Throwable): String = when (e) {
        is java.net.UnknownHostException ->
            "The phone couldn't look up the site. Check your internet connection. If you're online, a Private DNS or ad blocker setting may be blocking it."
        is java.net.SocketTimeoutException, is java.io.InterruptedIOException ->
            "The site took too long to answer. Try again in a few minutes."
        is java.net.ConnectException, is java.net.NoRouteToHostException ->
            "The phone couldn't connect to the site. Check your internet connection."
        is javax.net.ssl.SSLException ->
            "The secure connection to the site failed. If you're on public Wi-Fi, sign in to it first, or try mobile data."
        is WrongHostException -> "The app refused to send your keys to an unexpected site."
        is HttpFailure -> "The site had a problem (error ${e.code}). Try again later."
        is kotlinx.serialization.SerializationException, is IllegalArgumentException -> "The site sent data the app couldn't read."
        else -> if (e.message == "Response too large") "The site sent far more data than expected, so it was ignored." else "Something went wrong. Try again later."
    }

    /** A network hiccup worth retrying: no HTTP answer, not a refusal by the app itself. */
    fun isTransient(e: java.io.IOException): Boolean =
        e !is HttpFailure && e !is WrongHostException && e.message != "Response too large" && e !is java.net.UnknownHostException

    fun metaForge(e: Throwable): String = when {
        e is HttpFailure && e.code == 429 -> "MetaForge limited requests for now. Try again in an hour, or add a MetaForge key in Settings to raise the limit."
        e is HttpFailure && e.code in 500..599 -> "MetaForge is having problems (error ${e.code}). Try again later."
        e is HttpFailure -> "MetaForge refused the request (error ${e.code}). Try again later."
        else -> plain(e)
    }

    fun arcTracker(e: Throwable): String = when (e) {
        is ArcTrackerClient.MissingKeys -> "Add both ARC Tracker keys first: the app key and the API key."
        is HttpFailure -> when (e.code) {
            401 -> "ARC Tracker refused the keys. Check the app key first (from the DEVELOPER APPS page), then the API key. Keys are shown only once, so if one was copied wrong, make a new one on arctracker.io."
            403 -> "Your API key doesn't allow reading your stash. On arctracker.io, Settings, Developer access, tap Create API key and tick Stash."
            404 -> "The keys work, but ARC Tracker has no stash for you yet. Open the ARC Tracker app once so it can read your stash from the game."
            429 -> {
                val at = e.resetEpochSec?.let { java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(it * 1000)) }
                "Too many requests to ARC Tracker (500 an hour). " + (at?.let { "Try again after $it." } ?: "Try again later.")
            }
            503 -> "ARC Tracker is busy. Try again in ${e.retryAfterSec ?: 60} seconds."
            in 300..399 -> "ARC Tracker tried to send the app somewhere else, so the app stopped."
            else -> "ARC Tracker had a problem (error ${e.code}). Try again later."
        }
        else -> plain(e)
    }
}
