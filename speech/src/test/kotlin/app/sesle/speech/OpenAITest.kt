package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OpenAITest {
    private val key = "sk-proj-fixture-for-tests"

    @Test fun verificationChecksTheSelectedModelWithoutPostingContent() {
        val client = OpenAI(Transport { path, token, _, bytes ->
            assertEquals("models/gpt-transcribe", path)
            assertEquals(key, token)
            assertNull(bytes)
            JSONObject().put("id", "gpt-transcribe")
        }, key, Model.OPENAI_FULL)
        client.verify()
        val mismatch = OpenAI(Transport { _, _, _, _ -> JSONObject().put("id", "other") },
            key, Model.OPENAI_FULL)
        assertThrows(UserError::class.java) { mismatch.verify() }
    }

    @Test fun wrongProviderAndMalformedKeysStayLocal() {
        for (invalid in listOf("", "gsk_test_key_for_groq", "sk-proj-fixture\nfor-tests")) {
            val local = OpenAI(Transport { _, _, _, _ -> error("Unexpected request") },
                invalid, Model.OPENAI_MINI)
            assertThrows(UserError::class.java) { local.verify() }
        }
    }

    @Test fun languageHintsAndParameterNamesMatchEachTranscriptionModel() {
        for (model in listOf(Model.OPENAI_FULL, Model.OPENAI_MINI)) {
            for (language in listOf(SpokenLanguage.AUTO, SpokenLanguage.TURKISH)) {
                val client = OpenAI(Transport { path, token, contentType, bytes ->
                    assertEquals("audio/transcriptions", path)
                    assertEquals(key, token)
                    assertTrue(contentType.startsWith("multipart/form-data; boundary="))
                    val body = String(bytes!!, Charsets.UTF_8)
                    assertTrue(body.contains("name=\"file\""))
                    assertFalse(body.contains(key))
                    if (model == Model.OPENAI_FULL) {
                        assertTrue(body.contains("name=\"model\"\r\n\r\ngpt-transcribe\r\n"))
                        assertFalse(body.contains("name=\"language\""))
                        assertFalse(body.contains("name=\"temperature\""))
                        assertFalse(body.contains("name=\"response_format\""))
                        assertEquals(language == SpokenLanguage.TURKISH, body.contains("name=\"languages[]\"\r\n\r\ntr\r\n"))
                    } else {
                        assertTrue(body.contains("name=\"model\"\r\n\r\ngpt-4o-mini-transcribe\r\n"))
                        assertFalse(body.contains("name=\"languages[]\""))
                        assertEquals(language == SpokenLanguage.TURKISH, body.contains("name=\"language\"\r\n\r\ntr\r\n"))
                    }
                    if (language == SpokenLanguage.AUTO) assertFalse(body.contains("name=\"language"))
                    JSONObject().put("text", "Bonjour world")
                }, key, model)
                assertEquals("Bonjour world", client.transcribe(ByteArray(48), language))
            }
        }
    }

    private fun completion(message: JSONObject, reason: String) = JSONObject().put("choices",
        JSONArray().put(JSONObject().put("message", message).put("finish_reason", reason)))

    @Test fun cleanupKeepsDictatedWordsOutOfSystemInstructionsAndDisablesStorage() {
        val instructions = "Preserve the original language."
        val raw = "check those logs"
        val client = OpenAI(Transport { path, token, contentType, bytes ->
            assertEquals("chat/completions", path)
            assertEquals(key, token)
            assertEquals("application/json", contentType)
            val data = JSONObject(String(bytes!!, Charsets.UTF_8))
            assertEquals("gpt-6-luna", data.getString("model"))
            assertFalse(data.getBoolean("store"))
            assertEquals("none", data.getString("reasoning_effort"))
            val messages = data.getJSONArray("messages")
            assertEquals(2, messages.length())
            assertEquals("system", messages.getJSONObject(0).getString("role"))
            assertEquals(instructions, messages.getJSONObject(0).getString("content"))
            assertEquals("user", messages.getJSONObject(1).getString("role"))
            assertEquals(raw, messages.getJSONObject(1).getString("content"))
            completion(JSONObject().put("content", " Check those logs. ").put("refusal", JSONObject.NULL), "stop")
        }, key, Model.OPENAI_FULL)
        assertEquals("Check those logs.", client.revise(raw, instructions))
    }

    @Test fun neverUsesPartialOrRefusedEdits() {
        for (result in listOf(
            JSONObject(),
            completion(JSONObject().put("content", "Today"), "length"),
            completion(JSONObject().put("content", " "), "stop"),
            completion(JSONObject().put("content", "Today").put("refusal", "refusal"), "stop")
        )) {
            val client = OpenAI(Transport { _, _, _, _ -> result }, key, Model.OPENAI_FULL)
            val failure = assertThrows(UserError::class.java) { client.revise("Today I am free", "Edit.") }
            assertFalse(failure.message!!.contains("Today"))
        }
    }
}
