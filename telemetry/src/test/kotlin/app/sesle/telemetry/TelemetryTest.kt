package app.sesle.telemetry

import app.sesle.speech.Model
import app.sesle.speech.Provider
import okhttp3.Request
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TelemetryTest {
    private val token = "phc_" + "a".repeat(25)
    private val dsn = "https://" + "d".repeat(32) + "@o123.ingest.de.sentry.io/456"
    private fun sample(outcome: Outcome = Outcome.SUCCESS) =
        Measurement(Model.OR_FULL, Mode.EDIT, Provider.GROQ, outcome, 910, 405)
    private fun Request.payload() = Buffer().also { body!!.writeTo(it) }.readUtf8()
    private fun Telemetry.collect(outcome: Outcome = Outcome.SUCCESS) = buildList {
        dispatch(sample(outcome)) { _, request -> add(request) }
    }

    @Test fun unavailableAndMalformedDestinationsDoNothing() {
        assertTrue(Telemetry("", "", "") { true }.collect().isEmpty())
        assertTrue(Telemetry("phx_" + "a".repeat(30), "eu", "$dsn?bad") { true }.collect().isEmpty())
        assertTrue(Telemetry(token, "evil", dsn.replace("sentry.io", "other.com")) { true }.available.isEmpty())
    }

    @Test fun switchesAreIndependentAndRechecked() {
        val active = Destination.entries.toMutableSet()
        val metrics = Telemetry(token, "us", dsn) { it in active }
        assertEquals(2, metrics.collect().size)
        active.remove(Destination.POSTHOG)
        assertEquals("o123.ingest.de.sentry.io", metrics.collect().single().url.host)
        active.clear()
        assertTrue(metrics.collect(Outcome.FAILURE).isEmpty())
        active.add(Destination.POSTHOG)
        assertEquals("us.i.posthog.com", metrics.collect().single().url.host)
    }

    @Test fun posthogUsesOnlySafeFieldsAndOneTimeIds() {
        val metrics = Telemetry(token, "eu", "") { true }
        fun event() = JSONObject(metrics.collect().single().payload())
        val row = event()
        assertNotEquals(row.getString("distinct_id"), event().getString("distinct_id"))
        assertEquals("voice_result", row.getString("event"))
        val properties = row.getJSONObject("properties")
        assertEquals(setOf("issue","platform","provider","speech_model","writer","mode","outcome","speech_ms",
            "writing_ms","stop_to_result_ms","\$process_person_profile","\$geoip_disable"), properties.keySet())
        assertFalse(properties.getBoolean("\$process_person_profile"))
        assertEquals(505, properties.getInt("speech_ms"))
    }

    @Test fun sentryProducesTraceAndOnlySanitizedFailures() {
        val metrics = Telemetry("", "", dsn) { true }
        assertEquals(1, metrics.collect().size)
        val requests = metrics.collect(Outcome.FALLBACK)
        assertEquals(2, requests.size)
        val parts = requests.first().payload().lines().take(3).map { JSONObject(it) }
        assertEquals("/api/456/envelope/", requests.first().url.encodedPath)
        assertEquals(parts.first().getString("event_id"), parts.last().getString("event_id"))
        assertEquals("transaction", parts[1].getString("type"))
        assertEquals(2, parts[2].getJSONArray("spans").length())
        assertEquals("Voice processing fallback", JSONObject(requests.last().payload().lines()[2]).getString("message"))
    }

    @Test fun optingOutDropsQueuedRequests() {
        val jobs = mutableListOf<Runnable>()
        var enabled = true
        val metrics = Telemetry(token, "eu", dsn) { enabled }
        var sent = 0
        metrics.dispatch(sample(Outcome.FAILURE), { jobs.add(it) }) { _, _ -> sent++ }
        assertEquals(2, jobs.size)
        enabled = false
        jobs.forEach { it.run() }
        assertEquals(0, sent)
    }

    @Test fun brokenDestinationDoesNotBlockAnother() {
        val metrics = Telemetry(token, "eu", dsn) { if (it == Destination.POSTHOG) error("disabled") else true }
        assertEquals(1, metrics.collect().size)
    }
}
