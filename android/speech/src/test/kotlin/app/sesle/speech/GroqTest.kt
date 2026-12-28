package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class GroqTest {
    private val key = "gsk_" + "testing".repeat(2)
    private val wav = pcmToWav(shortArrayOf(-1024, 1, 4096), 2)

    @Test fun transcriptionAndEditingAreSeparateRequests() {
        val calls = mutableListOf<String>()
        val client = Groq(Transport { path, token, type, body ->
            calls += path
            assertEquals(key, token)
            assertFalse(String(body!!).contains(key))
            if (path == "audio/transcriptions") {
                assertTrue(type.startsWith("multipart/form-data; boundary="))
                assertTrue(String(body).contains("name=\"language\"\r\n\r\ntr"))
                assertTrue(String(body).contains("whisper-large-v3-turbo"))
                assertTrue(String(body).contains("RIFF"))
                JSONObject().put("text", "At three, sorry, four.")
            } else {
                val req = JSONObject(String(body))
                assertEquals("openai/gpt-oss-20b", req.getString("model"))
                assertFalse(req.getBoolean("include_reasoning"))
                assertFalse(req.has("reasoning_format"))
                assertEquals("At three, sorry, four.", req.getJSONArray("messages")
                    .getJSONObject(1).getString("content"))
                JSONObject().put("choices", JSONArray().put(JSONObject().put("finish_reason", "stop")
                    .put("message", JSONObject().put("content", "At four."))))
            }
        }, key)
        assertEquals(Transcript("At four.", original = "At three, sorry, four."), client.dictate(wav, SpokenLanguage.TURKISH, true) { calls += "formatting" })
        assertEquals(listOf("audio/transcriptions", "formatting", "chat/completions"), calls)
    }

    @Test fun autoLanguageAndRawModeOmitSecondRequest() {
        var count = 0
        val raw = Groq(Transport { path, _, _, body ->
            count++
            assertEquals("audio/transcriptions", path)
            assertFalse(String(body!!).contains("name=\"language\""))
            JSONObject().put("text", "Hello!")
        }, key).dictate(wav, SpokenLanguage.AUTO, false) { fail("Editing disabled") }
        assertEquals(Transcript("Hello!"), raw)
        assertEquals(1, count)
    }

    @Test fun formattingFailureOffersRawText() {
        val output = Groq(Transport { path, _, _, _ ->
            if (path == "chat/completions") throw UserError(SpeechIssue.RATE_LIMIT)
            JSONObject().put("text", "Hello world!")
        }, key).dictate(wav, SpokenLanguage.TURKISH, true) {}
        assertEquals(Transcript("Hello world!", true), output)
    }

    @Test fun cancelledRequestCannotBecomeFallbackText() {
        assertThrows(CancellationException::class.java) {
            Groq(Transport { path, _, _, _ ->
                if (path == "chat/completions") throw CancellationException()
                JSONObject().put("text", "Hello!")
            }, key).dictate(wav, SpokenLanguage.TURKISH, true) {}
        }
    }

    @Test fun blankSpeechNeverTriggersEditing() {
        assertThrows(UserError::class.java) {
            Groq(Transport { _, _, _, _ -> JSONObject().put("text", " ") }, key)
                .dictate(wav, SpokenLanguage.TURKISH, true) { fail() }
        }
    }

    @Test fun verifiesKeyWithoutAudioOrChat() {
        val transport = Transport { path, _, _, body ->
            assertEquals("models", path)
            assertNull(body)
            JSONObject().put("data", JSONArray().put(JSONObject().put("id", Model.TURBO.id)))
        }
        Groq(transport, key).verify()
        assertEquals(SpeechIssue.MODEL_UNAVAILABLE, assertThrows(UserError::class.java) {
            Groq(transport, key, Model.FULL).verify()
        }.issue)
        assertThrows(UserError::class.java) { Groq(transport, "invalid\nheader").verify() }
    }
}
