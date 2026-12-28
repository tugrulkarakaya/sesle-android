package app.sesle.telemetry

import app.sesle.speech.Model
import app.sesle.speech.Provider
import app.sesle.speech.SpeechIssue
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class Destination { POSTHOG, SENTRY }
enum class Mode { DICTATE, EDIT, COMPOSE, REVISE }
enum class Outcome { SUCCESS, FALLBACK, FAILURE }

// Only finite categories and durations cross this boundary. Never accept a string or a Throwable.
class Measurement(
    internal val model: Model, internal val mode: Mode, internal val writer: Provider?,
    internal val outcome: Outcome, elapsedMs: Long, writingMs: Long, internal val issue: SpeechIssue? = null
) {
    internal val total = elapsedMs.coerceIn(0, 3_600_000)
    internal val writing = writingMs.coerceIn(0, total)
    internal val tags get() = mapOf(
        "issue" to (issue?.name?.lowercase() ?: "none"),
        "platform" to "android", "speech_model" to model.name.lowercase(),
        "provider" to model.provider.title, "mode" to mode.name.lowercase(),
        "writer" to (writer?.title ?: "none"), "outcome" to outcome.name.lowercase()
    )
}

internal interface Adapter {
    fun requests(sample: Measurement): List<Request>
}

class Telemetry(
    token: String, region: String, dsn: String,
    private val enabled: (Destination) -> Boolean
) {
    private val adapters = buildMap {
        PostHog.create(token, region)?.let { put(Destination.POSTHOG, it) }
        Sentry.create(dsn)?.let { put(Destination.SENTRY, it) }
    }
    val available: Set<Destination> get() = adapters.keys
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(5, TimeUnit.SECONDS).build()
    }
    private val queue by lazy {
        java.util.concurrent.ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            java.util.concurrent.ArrayBlockingQueue(12), java.util.concurrent.ThreadPoolExecutor.DiscardPolicy())
    }

    // No disk backlog. Check the switch again before each send, including queued work.
    fun record(sample: Measurement) {
        dispatch(sample, { job -> queue.execute(job) }) { _, request ->
            client.newCall(request).execute().close()
        }
    }

    internal fun dispatch(
        sample: Measurement, schedule: (Runnable) -> Unit = { it.run() },
        submit: (Destination, Request) -> Unit
    ) {
        adapters.forEach { (destination, adapter) ->
            runCatching {
                if (enabled(destination)) schedule(Runnable {
                    runCatching {
                        for (request in adapter.requests(sample)) {
                            if (enabled(destination)) submit(destination, request)
                        }
                    }
                })
            }
        }
    }
}
