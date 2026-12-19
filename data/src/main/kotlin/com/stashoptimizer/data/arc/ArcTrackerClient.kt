package com.stashoptimizer.data.arc

import com.stashoptimizer.data.keys.ArcKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.io.IOException
import java.net.UnknownHostException
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/** ARC Tracker's REST API. Docs: https://arctracker.io/developers/docs */
interface ArcTrackerService {
    @GET("api/v2/user/stash")
    suspend fun stash(
        @Header("X-App-Key") appKey: String,
        @Header("Authorization") bearer: String,
        @Query("page") page: Int,
        @Query("per_page") perPage: Int = 500,
        @Query("sort") sort: String = "slot",
        @Query("locale") locale: String = "en",
    ): Response<ResponseBody>

    @GET("api/v2/user/hideout")
    suspend fun hideout(@Header("X-App-Key") appKey: String, @Header("Authorization") bearer: String, @Query("locale") locale: String = "en"): Response<ResponseBody>

    @GET("api/v2/user/quests")
    suspend fun quests(
        @Header("X-App-Key") appKey: String,
        @Header("Authorization") bearer: String,
        @Query("filter") filter: String? = null,
        @Query("locale") locale: String = "en",
    ): Response<ResponseBody>

    @GET("api/v2/user/projects")
    suspend fun projects(@Header("X-App-Key") appKey: String, @Header("Authorization") bearer: String, @Query("locale") locale: String = "en"): Response<ResponseBody>

    @GET("api/v2/user/blueprints")
    suspend fun blueprints(@Header("X-App-Key") appKey: String, @Header("Authorization") bearer: String, @Query("locale") locale: String = "en"): Response<ResponseBody>

    @GET("api/v2/user/profile")
    suspend fun profile(@Header("X-App-Key") appKey: String, @Header("Authorization") bearer: String): Response<ResponseBody>

    @GET("api/items")
    suspend fun publicItems(): Response<ResponseBody>
}

/** The parts of ARC Tracker the app reads, for error messages and the Debug screen. */
enum class ArcEndpoint(val label: String, val scope: String?, val thing: String) {
    STASH("Stash", "stash:read", "stash"),
    HIDEOUT("Workshop", "hideout:read", "workshop levels"),
    QUESTS("Quests", "quests:read", "quests"),
    PROJECTS("Projects", "projects:read", "projects"),
    BLUEPRINTS("Blueprints", "blueprints:read", "blueprints"),
    PROFILE("Profile", "profile:read", "profile"),
    ITEMS("Public items", null, "item list"),
}

/** Everything that can go wrong talking to ARC Tracker, each with a plain-English message. */
sealed class ArcError {
    abstract val message: String

    data object MissingKeys : ArcError() {
        override val message = "Add your ARC Tracker app key and personal key in Settings first."
    }
    data object BadKey : ArcError() {
        override val message = "ARC Tracker didn't accept your keys. Check both in Settings: the app key starts arc_k1_ and the personal key starts arc_u1_."
    }
    data class MissingScope(val endpoint: ArcEndpoint, val detail: String?) : ArcError() {
        override val message = if (detail?.contains("suspend", ignoreCase = true) == true) {
            "ARC Tracker says your app is suspended. Check the Developer Dashboard on arctracker.io."
        } else {
            "Your personal key isn't allowed to read your ${endpoint.thing}. On arctracker.io, open Settings > Developer Access, " +
                "make a new key with ${endpoint.scope} ticked, and paste it in Settings."
        }
    }
    data class NoData(val endpoint: ArcEndpoint) : ArcError() {
        override val message = if (endpoint == ArcEndpoint.STASH) {
            "ARC Tracker has no stash for you yet. Open the ARC Tracker app so it can read your stash from the game, then sync again."
        } else {
            "ARC Tracker has no ${endpoint.thing} for you yet."
        }
    }
    data class RateLimited(val resetAt: Long?) : ArcError() {
        override val message = "ARC Tracker allows 500 calls an hour and they're used up. " +
            (resetAt?.let { "Try again after ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))}." } ?: "Try again in a while.")
    }
    data class Unavailable(val retryAfterSeconds: Long?) : ArcError() {
        override val message = "ARC Tracker is briefly busy. Try again in ${retryAfterSeconds?.coerceAtLeast(1) ?: 30} seconds."
    }
    data object Offline : ArcError() {
        override val message = "No internet connection. Everything else works offline; sync when you're back online."
    }
    data class Server(val code: Int) : ArcError() {
        override val message = "ARC Tracker had a problem (error $code). Try again later."
    }
    data object Unreadable : ArcError() {
        override val message = "ARC Tracker sent a reply this app couldn't read. Settings > Debug shows the raw reply."
    }
}

sealed class ArcResult<out T> {
    data class Ok<T>(val value: T) : ArcResult<T>()
    data class Failed(val error: ArcError) : ArcResult<Nothing>()
}

/** A raw reply, kept for the Debug screen. Contains no keys. */
data class RawReply(val endpoint: ArcEndpoint, val code: Int, val body: String, val at: Long)

/**
 * Calls ARC Tracker with both keys and maps every failure to an [ArcError]. Keys are passed per call and never
 * logged (the HTTP client has no logging interceptor).
 */
@Singleton
class ArcTrackerClient @Inject constructor(retrofit: Retrofit) {
    private val api = retrofit.create(ArcTrackerService::class.java)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile var lastReplies: Map<ArcEndpoint, RawReply> = emptyMap()
        private set

    suspend fun stashPage(keys: ArcKeys, page: Int, perPage: Int = 500) =
        call(ArcEndpoint.STASH) { api.stash(keys.appKey, keys.bearer, page, perPage) }

    suspend fun hideout(keys: ArcKeys) = call(ArcEndpoint.HIDEOUT) { api.hideout(keys.appKey, keys.bearer) }
    suspend fun incompleteQuests(keys: ArcKeys) = call(ArcEndpoint.QUESTS) { api.quests(keys.appKey, keys.bearer, "incomplete") }
    suspend fun quests(keys: ArcKeys) = call(ArcEndpoint.QUESTS) { api.quests(keys.appKey, keys.bearer) }
    suspend fun projects(keys: ArcKeys) = call(ArcEndpoint.PROJECTS) { api.projects(keys.appKey, keys.bearer) }
    suspend fun blueprints(keys: ArcKeys) = call(ArcEndpoint.BLUEPRINTS) { api.blueprints(keys.appKey, keys.bearer) }
    suspend fun profile(keys: ArcKeys) = call(ArcEndpoint.PROFILE) { api.profile(keys.appKey, keys.bearer) }
    suspend fun publicItems() = call(ArcEndpoint.ITEMS) { api.publicItems() }

    private suspend fun call(endpoint: ArcEndpoint, block: suspend () -> Response<ResponseBody>): ArcResult<JsonElement> {
        var attempt = 0
        while (true) {
            val r = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnknownHostException) {
                return ArcResult.Failed(ArcError.Offline)
            } catch (e: IOException) {
                return ArcResult.Failed(ArcError.Offline)
            }
            val body = (if (r.isSuccessful) r.body() else r.errorBody())?.use { it.string() }.orEmpty()
            lastReplies = lastReplies + (endpoint to RawReply(endpoint, r.code(), body, System.currentTimeMillis()))
            when (r.code()) {
                in 200..299 -> return runCatching { ArcResult.Ok(json.parseToJsonElement(body)) }
                    .getOrElse { ArcResult.Failed(ArcError.Unreadable) }
                401 -> return ArcResult.Failed(ArcError.BadKey)
                403 -> return ArcResult.Failed(ArcError.MissingScope(endpoint, errorMessage(body)))
                404 -> return ArcResult.Failed(ArcError.NoData(endpoint))
                429 -> {
                    val reset = r.headers()["X-RateLimit-Reset"]?.toLongOrNull()?.let { if (it < 100_000_000_000L) it * 1000 else it }
                    return ArcResult.Failed(ArcError.RateLimited(reset))
                }
                503 -> {
                    val wait = r.headers()["Retry-After"]?.toLongOrNull()
                    // One quick automatic retry when ARC Tracker asks for a short wait.
                    if (attempt == 0 && wait != null && wait <= 10) {
                        attempt++
                        delay(wait * 1000)
                        continue
                    }
                    return ArcResult.Failed(ArcError.Unavailable(wait))
                }
                else -> return ArcResult.Failed(ArcError.Server(r.code()))
            }
        }
    }

    private fun errorMessage(body: String): String? = runCatching {
        val err = (json.parseToJsonElement(body) as JsonObject)["error"] as? JsonObject
        (err?.get("message") as? JsonPrimitive)?.content
    }.getOrNull()
}

private val ArcKeys.bearer: String get() = "Bearer $personalKey"
