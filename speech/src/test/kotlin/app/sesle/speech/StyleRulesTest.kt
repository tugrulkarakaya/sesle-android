package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StyleRulesTest {
    private val sample = "Okay, see you tomorrow."

    private fun editor(style: Style, raw: String, candidate: String = raw) = Groq(Transport { path, _, _, body ->
        assertEquals("chat/completions", path)
        val messages = JSONObject(String(body!!)).getJSONArray("messages")
        val prompt = messages.getJSONObject(0).getString("content")
        assertTrue(prompt.endsWith(StyleRules.instructions(style)))
        assertEquals(raw, messages.getJSONObject(1).getString("content"))
        JSONObject().put("choices", JSONArray().put(JSONObject().put("finish_reason", "stop")
            .put("message", JSONObject().put("content", candidate))))
    }, "test").edit(raw, true, style) {}

    @Test fun allStylesMatchTheSameExampleWithoutRewriting() {
        assertEquals(sample, editor(Style.FORMAL, sample).text)
        assertEquals("Okay see you tomorrow", editor(Style.CASUAL, sample).text)
        assertEquals("Okay, see you tomorrow!", editor(Style.EXCITED, sample).text)
        assertEquals(Transcript("okay see you tomorrow", original = sample), editor(Style.VERY_CASUAL, sample))
    }

    @Test fun questionsStayQuestionsAndExcitementDoesNotChangeTheWords() {
        val question = "Can you check?"
        assertEquals(question, editor(Style.EXCITED, question).text)
        assertEquals(question, editor(Style.CASUAL, question).text)
        assertEquals("We arrived!", editor(Style.EXCITED, "We arrived!!!").text)
    }

    @Test fun veryCasualHandlesTwoLanguagesAndPreservesAddressesAndAmounts() {
        val raw = "Bien, I don't mind. At 13:45 £3,75! A.B+Test@Mail.com and https://a.io/Ab?Case=X."
        val expected = "bien i don't mind at 13:45 £3,75 A.B+Test@Mail.com and https://a.io/Ab?Case=X"
        assertEquals(expected, editor(Style.VERY_CASUAL, raw).text)
    }

    @Test fun rejectsCaseSensitiveUrlChangesAndWrongAmounts() {
        val raw = "Address https://ex.org/ABC and amount 15,99."
        for (style in Style.entries) {
            assertEquals(Transcript(raw), editor(style, raw, raw.replace("ABC", "abc")))
            assertEquals(Transcript(raw), editor(style, raw, raw.replace("15,99", "15,09")))
        }
    }

    @Test fun rawModeBypassesAllStyles() {
        val client = Groq(Transport { _, _, _, _ -> error("No remote editing") }, "test")
        for (style in Style.entries) {
            assertEquals(Transcript(sample), client.edit(sample, false, style) { fail() })
        }
    }

    @Test fun fileTranscriptionPassesStyleToTheSameEditorUsedInLiveMode() {
        val client = Groq(Transport { path, _, _, body ->
            if (path == "audio/transcriptions") {
                assertFalse(String(body!!).contains(StyleRules.instructions(Style.EXCITED)))
                JSONObject().put("text", sample)
            } else {
                val prompt = JSONObject(String(body!!)).getJSONArray("messages").getJSONObject(0).getString("content")
                assertTrue(prompt.contains(StyleRules.instructions(Style.EXCITED)))
                JSONObject().put("choices", JSONArray().put(JSONObject().put("finish_reason", "stop")
                    .put("message", JSONObject().put("content", sample))))
            }
        }, "test")
        assertEquals("Okay, see you tomorrow!", client.dictate(ByteArray(10), SpokenLanguage.AUTO, true, Style.EXCITED) {}.text)
    }
}
