package app.sesle.telemetry

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal class Sentry private constructor(private val dsn: String, private val url: String) : Adapter {
    companion object {
        fun create(dsn: String): Sentry? {
            val parts = Regex("""https://[a-fA-F0-9]{32}@(o[0-9]+\.ingest(?:\.[a-z]{2})?\.sentry\.io)/([0-9]+)""")
                .matchEntire(dsn)?.groupValues ?: return null
            return Sentry(dsn, "https://${parts[1]}/api/${parts[2]}/envelope/")
        }
    }
    private fun id() = UUID.randomUUID().toString().replace("-", "")

    private fun envelope(type: String, data: JSONObject): Request {
        val event = id()
        val header = JSONObject().put("dsn", dsn).put("event_id", event)
        val item = JSONObject().put("type", type)
        data.put("event_id", event).put("platform", "java")
        val body = "$header\n$item\n$data\n".toRequestBody("application/x-sentry-envelope".toMediaType())
        return Request.Builder().url(url).post(body).build()
    }

    override fun requests(sample: Measurement): List<Request> {
        val end = System.currentTimeMillis() / 1000.0
        val start = end - sample.total / 1000.0
        val split = end - sample.writing / 1000.0
        val trace = id()
        val root = id().take(16)
        val failed = sample.outcome != Outcome.SUCCESS
        val context = JSONObject().put("trace_id", trace).put("span_id", root).put("op", "voice")
            .put("status", if (failed) "internal_error" else "ok")
        fun span(op: String, from: Double, to: Double) = JSONObject()
            .put("trace_id", trace).put("span_id", id().take(16)).put("parent_span_id", root)
            .put("op", op).put("start_timestamp", from).put("timestamp", to)
        val spans = JSONArray().put(span("voice.speech", start, split))
        if (sample.writing > 0) spans.put(span("voice.writing", split, end))
        fun base() = JSONObject().put("transaction", "voice.result").put("timestamp", end)
            .put("contexts", JSONObject().put("trace", context)).put("tags", JSONObject(sample.tags))
        val transaction = base().put("type", "transaction").put("start_timestamp", start).put("spans", spans)
        return buildList {
            add(envelope("transaction", transaction))
            if (failed) add(envelope("event", base().put("level", "error")
                .put("message", "Voice processing " + sample.outcome.name.lowercase())))
        }
    }
}
