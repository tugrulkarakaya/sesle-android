package app.sesle.speech

import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

/** Stable categories only. Do not forward exception text or provider messages to the UI. */
enum class SpeechIssue {
    TIMEOUT, NETWORK, INVALID_RESPONSE, UNKNOWN, REJECTED,
    CLOUDFLARE_KEY, WORKER_KEY, GROQ_KEY, OPENAI_KEY, OPENROUTER_KEY, ANTHROPIC_KEY, GEMINI_KEY, GEMINI_AUTH, CREDIT, NO_ACCESS,
    WORKER_ADDRESS, MODEL_UNAVAILABLE, TOO_LARGE, RATE_LIMIT, WORKER_SETUP,
    BUSY, REDIRECT, SERVER, NO_SPEECH, INCOMPLETE,
    LIVE_CONNECTION, LIVE_ACCESS, LIVE_QUOTA, LIVE_LIMIT, LIVE_SETTINGS, LIVE_EXPIRED
}

class UserError(
    val issue: SpeechIssue,
    val retrySeconds: Int? = null,
    val statusCode: Int? = null
) : Exception(issue.name)

fun safeError(error: Exception): UserError = when (error) {
    is UserError -> error
    is InterruptedIOException -> UserError(SpeechIssue.TIMEOUT)
    is JSONException -> UserError(SpeechIssue.INVALID_RESPONSE)
    is IOException -> UserError(SpeechIssue.NETWORK)
    else -> UserError(SpeechIssue.UNKNOWN)
}

internal fun serverError(code: Int, provider: Provider, retryAfter: String? = null): UserError {
    if (provider == Provider.CLOUDFLARE && code in listOf(401, 403, 404)) return UserError(SpeechIssue.CLOUDFLARE_KEY)
    val issue = when (code) {
        400, 422 -> SpeechIssue.REJECTED
        401 -> when (provider) {
            Provider.CLOUDFLARE -> SpeechIssue.CLOUDFLARE_KEY
            Provider.WORKER -> SpeechIssue.WORKER_KEY
            Provider.GROQ -> SpeechIssue.GROQ_KEY
            Provider.OPENAI -> SpeechIssue.OPENAI_KEY
            Provider.ANTHROPIC -> SpeechIssue.ANTHROPIC_KEY
            Provider.OPENROUTER -> SpeechIssue.OPENROUTER_KEY
            Provider.GEMINI -> SpeechIssue.GEMINI_AUTH
        }
        402 -> SpeechIssue.CREDIT
        403 -> SpeechIssue.NO_ACCESS
        404 -> if (provider == Provider.WORKER) SpeechIssue.WORKER_ADDRESS else SpeechIssue.MODEL_UNAVAILABLE
        413 -> SpeechIssue.TOO_LARGE
        429 -> return UserError(SpeechIssue.RATE_LIMIT, retrySeconds = retryAfter?.toIntOrNull()?.takeIf { it in 1..3600 })
        503 -> if (provider == Provider.WORKER) SpeechIssue.WORKER_SETUP else SpeechIssue.BUSY
        in 300..399 -> SpeechIssue.REDIRECT
        else -> return UserError(SpeechIssue.SERVER, statusCode = code)
    }
    return UserError(issue)
}

internal fun requireSpeechModel(response: JSONObject, id: String) {
    val available = response.optJSONArray("data") ?: throw UserError(SpeechIssue.INVALID_RESPONSE)
    if ((0 until available.length()).none { available.optJSONObject(it)?.opt("id") == id }) {
        throw UserError(SpeechIssue.MODEL_UNAVAILABLE)
    }
}

internal fun interface Transport {
    fun request(path: String, key: String, contentType: String, body: ByteArray?): JSONObject
}

// Build TLS and connection pools on the first background request, never on a microphone tap.
internal val speechClient by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS).build()
}

internal fun timeoutSeconds(path: String, bytes: Int): Long = when {
    bytes > 2_000_000 -> 120L
    path.endsWith("/ai/v1/responses") || path.contains("/ai/run/") -> 60L
    path == "audio/transcriptions" || path.endsWith(":generateContent") -> 60L
    path == "messages" || path == "chat/completions" && bytes > 5000 -> 60L
    else -> 15L
}

internal interface SessionTransport : Transport {
    fun cancel()
}

internal class HttpTransport(private val provider: Provider, host: String?) : SessionTransport {
    init { require((provider == Provider.WORKER) == (host != null) && (host == null || validWorker(host))) }

    private val base = when (provider) {
        Provider.GROQ -> "https://api.groq.com/openai/v1"
        Provider.OPENAI -> "https://api.openai.com/v1"
        Provider.ANTHROPIC -> "https://api.anthropic.com/v1"
        Provider.OPENROUTER -> "https://openrouter.ai/api/v1"
        Provider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
        Provider.CLOUDFLARE -> "https://api.cloudflare.com/client/v4/accounts"
        Provider.WORKER -> requireNotNull(host)
    }

    internal fun buildRequest(path: String, key: String, contentType: String, body: ByteArray?): Request {
        if (provider == Provider.CLOUDFLARE) {
            require(path.matches(Regex("[a-fA-F0-9]{32}/ai/(models/search[?]search=[a-z0-9-]+|run/@cf/openai/whisper-large-v3-turbo|v1/responses)")))
        } else require(path.matches(Regex("[A-Za-z0-9_.:/-]+")) && !path.contains("..") && !path.startsWith('/'))
        val builder = Request.Builder().url("$base/$path")
            .header("Accept", "application/json").header("Cache-Control", "no-store")
        when (provider) {
            Provider.GEMINI -> builder.header("x-goog-api-key", key)
            Provider.ANTHROPIC -> builder.header("x-api-key", key).header("anthropic-version", "2026-10-21")
            else -> builder.header("Authorization", "Bearer $key")
        }
        if (body != null) builder.post(body.toRequestBody(contentType.toMediaType()))
        return builder.build()
    }

    @Volatile private var cancelled = false
    @Volatile private var active: Call? = null

    override fun cancel() {
        cancelled = true
        active?.cancel()
    }

    override fun request(path: String, key: String, contentType: String, body: ByteArray?): JSONObject {
        if (cancelled) throw CancellationException()
        val request = buildRequest(path, key, contentType, body)
        val call = speechClient.newCall(request)
        // Include DNS and upload. Never leave the UI waiting on a stalled mobile connection.
        call.timeout().timeout(timeoutSeconds(path, body?.size ?: 0), TimeUnit.SECONDS)
        active = call
        try {
            if (cancelled) throw CancellationException()
            return call.execute().use { response ->
                if (cancelled) throw CancellationException()
                if (!response.isSuccessful) throw serverError(response.code, provider, response.header("Retry-After"))
                val result = response.body ?: throw UserError(SpeechIssue.INVALID_RESPONSE)
                if (result.source().request(1_048_577L)) throw UserError(SpeechIssue.INVALID_RESPONSE)
                JSONObject(result.string())
            }
        } catch (e: IOException) {
            if (cancelled) throw CancellationException()
            throw e
        } finally {
            active = null
        }
    }
}
