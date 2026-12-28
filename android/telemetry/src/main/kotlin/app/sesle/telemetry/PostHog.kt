package app.sesle.telemetry

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID

internal class PostHog private constructor(private val token: String, private val region: String) : Adapter {
    companion object {
        fun create(token: String, region: String): PostHog? {
            if (region !in setOf("eu", "us") || !Regex("phc_[a-zA-Z0-9_-]{12,128}").matches(token)) return null
            return PostHog(token, region)
        }
    }
    override fun requests(sample: Measurement): List<Request> {
        val properties = JSONObject(sample.tags)
            .put("\$process_person_profile", false).put("\$geoip_disable", true)
            .put("stop_to_result_ms", sample.total).put("writing_ms", sample.writing)
            .put("speech_ms", sample.total - sample.writing)
        val event = JSONObject().put("api_key", token).put("distinct_id", UUID.randomUUID().toString())
            .put("event", "voice_result").put("properties", properties)
        return listOf(Request.Builder().url("https://$region.i.posthog.com/i/v0/e/")
            .post(event.toString().toRequestBody("application/json".toMediaType())).build())
    }
}
