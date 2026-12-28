package app.sesle.speech

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class EditingTest {
    private fun revise(raw: String, candidate: String): String {
        val client = Groq(Transport { path, _, _, bytes ->
            if (path == "audio/transcriptions") {
                assertFalse(String(bytes!!).contains("name=\"language\""))
                JSONObject().put("text", raw)
            } else {
                val messages = JSONObject(String(bytes!!)).getJSONArray("messages")
                assertEquals(raw, messages.getJSONObject(1).getString("content"))
                assertTrue(messages.getJSONObject(0).getString("content").contains("phonetically close"))
                JSONObject().put("choices", JSONArray().put(JSONObject().put("finish_reason", "stop")
                    .put("message", JSONObject().put("content", candidate))))
            }
        }, "fixture")
        return client.dictate(byteArrayOf(), SpokenLanguage.AUTO, true) {}.text
    }

    @Test fun mixedLanguageCanKeepTechnicalWordsAndFixRecognition() {
        val raw = "umm on attend demain the backend de ploy can wait"
        val clean = "On attend demain. The backend deploy can wait."
        assertEquals(clean, revise(raw, clean))
    }

    @Test fun englishPunctuationIsKept() {
        assertEquals("Can you hear me?", revise("can you hear me", "Can you hear me?"))
    }

    @Test fun noTranslationOrParaphrase() {
        val raw = "can you check the logs on reprend demain"
        assertEquals(raw, revise(raw, "Please review the logs and get back to me tomorrow."))
    }

    @Test fun rejectChangedNumbersAndNegation() {
        for ((raw, edited) in listOf(
            "Meet tomorrow at 13:30" to "Meet tomorrow at 14:30.",
            "I paid £45 for delivery" to "I paid €45 for delivery.",
            "I cannot come tomorrow" to "I can come tomorrow.",
            "I don't want to deploy this" to "I want to deploy this.",
            "maybe we will go on Friday" to "We will go on Friday."
        )) assertEquals(raw, revise(raw, edited))
    }
}
