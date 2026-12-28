package app.sesle.speech

import okhttp3.*
import okio.ByteString
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    @Test fun onlyHttpsOriginAllowed() {
        assertTrue(validWorker("https://sesle.example.workers.dev"))
        listOf("http://example.com","https://example.com/user","https://abc@host.com",
            "https://example.com?forward=1").forEach { assertFalse(validWorker(it)) }
    }

    @Test fun fullModelIsNotTurbo() {
        Groq(Transport { _, _, _, body ->
            val request = String(body!!)
            assertTrue(request.contains("whisper-large-v3\r\n"))
            assertFalse(request.contains("turbo"))
            JSONObject().put("text","Test")
        }, "example", Model.FULL).dictate(ByteArray(48), SpokenLanguage.AUTO, false) {}
    }

    @Test fun streamingKeepsAllFinalSegmentsAndNoPartials() {
        var commits = 0
        var bytes = 0
        val live = Live(WebSocket.Factory { request, listener ->
            assertEquals("sesle.example.org", request.url.host)
            assertEquals("/live", request.url.encodedPath)
            object : WebSocket {
                override fun request() = request
                override fun queueSize() = 0L
                override fun send(text: String): Boolean {
                    val frame = JSONObject(text)
                    bytes += java.util.Base64.getDecoder().decode(frame.getString("audio_base_64")).size
                    listener.onMessage(this, """{"message_type":"partial_transcript","text":"ignore"}""")
                    if (frame.getBoolean("commit")) {
                        commits++
                        listener.onMessage(this, """{"message_type":"committed_transcript","text":"word$commits"}""")
                    }
                    return true
                }
                override fun send(bytes: ByteString) = false
                override fun close(code: Int, reason: String?) = true
                override fun cancel() {}
            }
        })
        live.connect("https://sesle.example.org", "token", SpokenLanguage.AUTO)
        val samples = ShortArray(45 * 16000)
        live.feed(samples, samples.size)
        assertTrue(bytes > 0)
        assertEquals(2,commits)
        live.feed(samples,samples.size,true)
        assertEquals("word1 word2 word3",live.finish())
        assertEquals(samples.size * 2,bytes)
        live.close()
    }
}
