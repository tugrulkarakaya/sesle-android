package app.sesle.speech

import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.SocketTimeoutException
import java.util.concurrent.CancellationException

class ReliabilityTest {
    @Test fun originalIsAvailableOnlyForAcceptedChanges() {
        val raw = "Meeting 12:00"
        fun revise(candidate: String) = Groq(Transport { _, _, _, _ ->
            JSONObject().put("choices", JSONArray().put(JSONObject().put("finish_reason", "stop")
                .put("message", JSONObject().put("content", candidate))))
        }, "test").edit(raw, true) {}
        assertEquals(Transcript(raw), revise(raw))
        assertEquals(Transcript(raw), revise("Meeting 13:00."))
        assertEquals(Transcript("Meeting 12:00.", original = raw), revise("Meeting 12:00."))
    }

    @Test fun rejectsMalformedTranscriptsBeforeEditing() {
        for (invalid in listOf(JSONObject.NULL, false, JSONArray(), "x".repeat(MAX_TRANSCRIPT_LENGTH + 1))) {
            assertThrows(UserError::class.java) {
                Groq(Transport { _, _, _, _ -> JSONObject().put("text", invalid) }, "test")
                    .dictate(ByteArray(50), SpokenLanguage.AUTO, true) { fail("No text to edit") }
            }
        }
    }

    @Test fun workerMustIdentifyItselfBeforeSaving() {
        val reply = JSONObject().put("data", JSONArray())
        val worker = Groq(Transport { _, _, _, _ -> reply }, "x".repeat(32), Model.SCRIBE)
        assertThrows(UserError::class.java) { worker.verify() }
        reply.put("sesle", 1)
        worker.verify()
    }

    @Test fun providerSecretsDoNotReachWorker() {
        for (prefix in listOf("gsk_", "sk_", "sk-", "bad\n")) {
            assertThrows(UserError::class.java) {
                Groq(Transport { _, _, _, _ -> error("Should not send") }, prefix + "x".repeat(32), Model.LIVE)
                    .verify()
            }
        }
    }

    @Test fun onlySafeRetryHintsAreRendered() {
        val valid = serverError(429, Provider.GROQ, "23")
        assertEquals(SpeechIssue.RATE_LIMIT, valid.issue)
        assertEquals(23, valid.retrySeconds)
        for (invalid in listOf("secret", "0", "-1", "3601", "9999999999999999999")) {
            val result = serverError(429, Provider.WORKER, invalid)
            assertNull(result.retrySeconds)
            assertFalse(result.message!!.contains(invalid))
        }
        val timeout = safeError(SocketTimeoutException("secret"))
        assertEquals(SpeechIssue.TIMEOUT, timeout.issue)
        assertFalse(timeout.message!!.contains("secret"))
        assertEquals(SpeechIssue.WORKER_KEY, serverError(401, Provider.WORKER).issue)
        assertEquals(SpeechIssue.GROQ_KEY, serverError(401, Provider.GROQ).issue)
        assertEquals(SpeechIssue.OPENAI_KEY, serverError(401, Provider.OPENAI).issue)
        assertEquals(SpeechIssue.GEMINI_AUTH, serverError(401, Provider.GEMINI).issue)
    }

    private class FakeSocket : WebSocket {
        var onChunk: (JSONObject) -> Unit = {}
        override fun request() = Request.Builder().url("https://example.org/live").build()
        override fun queueSize() = 0L
        override fun send(text: String): Boolean {
            onChunk(JSONObject(text))
            return true
        }
        override fun send(bytes: ByteString) = false
        override fun close(code: Int, reason: String?) = true
        override fun cancel() {}
    }

    private fun connect(socket: WebSocket) = Live(WebSocket.Factory { _, _ -> socket })
        .apply { connect("https://example.org", "test", SpokenLanguage.AUTO) }

    @Test fun liveSendsOneSelectedLanguageCodeAndNoQueryForAuto() {
        for (language in SpokenLanguage.entries) {
            var connected = false
            val live = Live(WebSocket.Factory { request, _ ->
                assertEquals("/live", request.url.encodedPath)
                assertEquals(language.code?.let { "language=$it" }, request.url.encodedQuery)
                connected = true
                FakeSocket()
            })
            live.connect("https://example.org", "test", language)
            assertTrue(connected)
            live.close()
        }
    }

    @Test fun liveStopJustAfterBoundaryCreatesOneCommit() {
        val socket = FakeSocket()
        val live = connect(socket)
        var commits = 0
        socket.onChunk = {
            if (it.getBoolean("commit")) {
                commits++
                live.onMessage(socket, """{"message_type":"committed_transcript","text":"Done."}""")
            }
        }
        val samples = ShortArray(16000 * 20 + 1)
        live.feed(samples, samples.size)
        live.feed(samples, samples.size, true)
        assertEquals("Done.", live.finish())
        assertEquals(1, commits)
    }

    @Test fun liveCancelNeverReturnsPartialResult() {
        val socket = FakeSocket()
        val live = connect(socket)
        live.onMessage(socket, """{"message_type":"committed_transcript","text":"still speaking"}""")
        live.close()
        assertThrows(CancellationException::class.java) { live.finish() }
    }

    @Test fun liveFailureKeepsFirstCauseAndHidesRawDetails() {
        val socket = FakeSocket()
        val live = connect(socket)
        live.onMessage(socket, """{"message_type":"quota_exceeded","error":"secret"}""")
        live.onClosing(socket, 1011, "secret")
        val failure = assertThrows(UserError::class.java) { live.finish() }
        assertEquals(SpeechIssue.LIVE_QUOTA, failure.issue)
        assertFalse(failure.message!!.contains("secret"))
    }
}
