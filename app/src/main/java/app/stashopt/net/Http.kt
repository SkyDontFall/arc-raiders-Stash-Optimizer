package app.stashopt.net

import app.stashopt.BuildConfig
import app.stashopt.core.Limits
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

class HttpFailure(val code: Int, val retryAfterSec: Long?, val resetEpochSec: Long?) : IOException("HTTP $code")
class WrongHostException : IOException("Refused to send a request to an unexpected host")

/**
 * One OkHttp client per host (security review finding 2). Each client:
 *  - refuses any request whose host isn't exactly its own,
 *  - adds its own key headers only for that host,
 *  - never follows redirects, so no header can follow a redirect elsewhere,
 *  - has no logging interceptor (nothing writes headers or keys to Logcat).
 */
object Http {
    val userAgent = "StashOptimizer/${BuildConfig.VERSION_NAME} (Android)"

    fun clientFor(host: String, headers: suspend () -> Map<String, String>): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .addInterceptor(HostGuard(host, headers))
            .build()

    private class HostGuard(private val host: String, private val headers: suspend () -> Map<String, String>) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            if (req.url.host != host || !req.isHttps) throw WrongHostException()
            val b: Request.Builder = req.newBuilder().header("User-Agent", userAgent)
            val h = kotlinx.coroutines.runBlocking { headers() }
            for ((k, v) in h) b.header(k, v)
            return chain.proceed(b.build())
        }
    }

    /** Reads a body as text, at most 20 MB (security review finding 4). */
    fun readCapped(resp: Response): String {
        val body = resp.body ?: return ""
        val len = body.contentLength()
        if (len > Limits.MAX_RESPONSE_BYTES) throw IOException("Response too large")
        val src = body.source()
        if (src.request(Limits.MAX_RESPONSE_BYTES + 1)) throw IOException("Response too large")
        return src.buffer.readUtf8()
    }

    fun failure(resp: Response): HttpFailure = HttpFailure(
        resp.code,
        resp.header("Retry-After")?.trim()?.toLongOrNull()?.coerceIn(0, 3600),
        resp.header("X-RateLimit-Reset")?.trim()?.toLongOrNull(),
    )
}
