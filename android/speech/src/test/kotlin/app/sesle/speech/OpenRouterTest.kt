package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class OpenRouterTest {
    private val credential = "sk-or-v1-" + "x".repeat(40)
    private val wav = pcmToWav(shortArrayOf(3, -12, 99, -321), 4)
    private val models = mapOf(
        Model.OR_TURBO to "openai/whisper-large-v3-turbo",
        Model.OR_FULL to "openai/whisper-large-v3"
    )

    @Test fun verificationChecksTheAccountAndTranscriptionCatalogWithoutPostingContent() {
        for ((model, id) in models) {
            val calls = mutableListOf<String>()
            val account = JSONObject().put("label", "mock")
            val endpoints = JSONArray()
            val catalog = JSONObject().put("id", id).put("endpoints", endpoints)
            val client = adapter(model, Transport { path, key, type, bytes ->
                assertNull(bytes)
                assertEquals(credential, key)
                assertEquals("", type)
                calls += path
                when (path) {
                    "key" -> JSONObject().put("data", account)
                    "audio/transcriptions/models/$id" -> catalog
                    else -> error("Verification must not post audio or chat")
                }
            }, credential)
            val missing = assertThrows(UserError::class.java) { client.verify() }
            assertEquals(SpeechIssue.MODEL_UNAVAILABLE, missing.issue)
            endpoints.put(JSONObject().put("provider_slug", "groq"))
            account.put("limit_remaining", JSONObject.NULL).put("is_free_tier", true)
            calls.clear()
            client.verify()
            assertEquals(listOf("key", "audio/transcriptions/models/$id"), calls)
            account.put("limit_remaining", 0)
            assertEquals(SpeechIssue.CREDIT, assertThrows(UserError::class.java) { client.verify() }.issue)
            account.put("limit_remaining", 5).put("effective_budget", JSONObject().put("remaining_usd", -0.01))
            assertEquals(SpeechIssue.CREDIT, assertThrows(UserError::class.java) { client.verify() }.issue)
            account.put("is_management_key", true)
            assertEquals(SpeechIssue.OPENROUTER_KEY, assertThrows(UserError::class.java) { client.verify() }.issue)
        }
    }

    @Test fun credentialsCannotCrossBetweenOpenAIAndOpenRouter() {
        val fake = Transport { _, _, _, _ -> error("Unexpected network request") }
        for (wrong in listOf("sk-proj-" + "x".repeat(40), "gsk_" + "x".repeat(40),
            "sk-or- short", "sk-or-v1-" + "a".repeat(40) + "\n")) {
            val error = assertThrows(UserError::class.java) { adapter(Model.OR_FULL, fake, wrong).verify() }
            assertEquals(SpeechIssue.OPENROUTER_KEY, error.issue)
        }
        val session = SpeechSession(Model.OPENAI_FULL)
        assertEquals(SpeechIssue.OPENAI_KEY, assertThrows(UserError::class.java) {
            session.begin(credential, SpokenLanguage.AUTO)
        }.issue)
        assertEquals(SpeechIssue.OPENROUTER_KEY, assertThrows(UserError::class.java) {
            SpeechSession(Model.OR_TURBO).begin("sk-proj-" + "x".repeat(40), SpokenLanguage.AUTO)
        }.issue)
    }

    @Test fun providerOrderIsOnlyASpeechPreferenceAndAutoOmitsRoutingAndLanguageHints() {
        val routes = mapOf(RouterRoute.AUTO to null, RouterRoute.CHEAPEST to "deepinfra/us", RouterRoute.FASTEST to "groq")
        for ((model, id) in models) for ((route, slug) in routes) for (language in SpokenLanguage.entries) {
            val client = adapter(model, Transport { path, key, type, bytes ->
                assertEquals("audio/transcriptions", path)
                assertEquals(credential, key)
                assertEquals("application/json", type)
                val text = String(requireNotNull(bytes))
                assertFalse(text.contains(credential))
                val body = JSONObject(text)
                assertEquals(id, body.getString("model"))
                assertEquals("json", body.getString("response_format"))
                val audio = body.getJSONObject("input_audio")
                assertEquals("wav", audio.getString("format"))
                assertArrayEquals(wav, Base64.getDecoder().decode(audio.getString("data")))
                if (language == SpokenLanguage.AUTO) assertFalse(body.has("language"))
                else assertEquals(language.code, body.getString("language"))
                if (slug == null) assertFalse(body.has("provider"))
                else {
                    val provider = body.getJSONObject("provider")
                    assertEquals(1, provider.length())
                    assertEquals(slug, provider.getJSONArray("order").getString(0))
                }
                JSONObject().put("text", "  Keep my words. ")
            }, credential, route)
            assertEquals("Keep my words.", client.transcribe(wav, language))
        }
    }

    @Test fun writingModelIsScopedToTheSessionAndReasoningOptionsAreModelSpecific() {
        for ((editor, effort) in mapOf("openai/gpt-oss-20b" to "low", "openai/gpt-oss-120b" to "low",
            "anthropic/claude-haiku-5.5" to "low", "anthropic/claude-sonnet-5.6" to "low",
            "openai/gpt-6-luna" to "none", "custom/model-3.5:free" to null)) {
            val client = adapter(Model.OR_FULL, Transport { path, _, _, bytes ->
                assertEquals("chat/completions", path)
                val body = JSONObject(String(requireNotNull(bytes)))
                assertEquals(editor, body.getString("model"))
                assertFalse(body.has("provider"))
                assertFalse(body.has("temperature"))
                if (effort == null) assertFalse(body.has("reasoning"))
                else {
                    val reasoning = body.getJSONObject("reasoning")
                    assertEquals(effort, reasoning.getString("effort"))
                    assertTrue(reasoning.getBoolean("exclude"))
                }
                val messages = body.getJSONArray("messages")
                assertEquals("Instruction", messages.getJSONObject(0).getString("content"))
                assertEquals("Input", messages.getJSONObject(1).getString("content"))
                JSONObject("""{"choices":[{"finish_reason":"stop","message":{"content":"Result"}}]}""")
            }, credential, RouterRoute.FASTEST, editor)
            assertEquals("Result", client.revise("Input", "Instruction"))
            assertEquals("Result", client.draft("Input", "Instruction"))
        }
    }

    @Test fun invalidEditorAndUnsafeResultsAreRejected() {
        for (id in listOf("", "missingVendor", "https://example.org", "../model", "a/b/c", "a/b\n", "a/" + "b".repeat(127))) {
            assertFalse(validRouterEditor(id))
            val client = adapter(Model.OR_TURBO, Transport { _, _, _, _ -> error("No request") },
                credential, routerEditor = id)
            assertThrows(UserError::class.java) { client.draft("private", "Instruction") }
        }
        for (reply in listOf(
            """{"choices":[{"finish_reason":"length","message":{"content":"partial"}}]}""",
            """{"choices":[{"finish_reason":"stop","message":{"refusal":"no","content":"partial"}}]}""",
            """{"choices":[{"finish_reason":"stop","message":{"reasoning":"hidden"}}]}"""
        )) {
            val client = adapter(Model.OR_TURBO, Transport { _, _, _, _ -> JSONObject(reply) }, credential)
            assertEquals(SpeechIssue.INCOMPLETE,
                assertThrows(UserError::class.java) { client.revise("raw", "Instruction") }.issue)
        }
    }

    @Test fun creditFailuresStaySanitizedEvenWhenReportedInsideSuccessResponses() {
        assertEquals(SpeechIssue.CREDIT, serverError(402, Provider.OPENROUTER).issue)
        assertEquals(SpeechIssue.OPENROUTER_KEY, serverError(401, Provider.OPENROUTER).issue)
        val client = adapter(Model.OR_TURBO, Transport { _, _, _, _ ->
            JSONObject("""{"error":{"code":402,"message":"private provider detail"}}""")
        }, credential)
        val error = assertThrows(UserError::class.java) { client.transcribe(wav, SpokenLanguage.AUTO) }
        assertEquals(SpeechIssue.CREDIT, error.issue)
        assertFalse(error.message!!.contains("private"))
        assertEquals(Transcript("raw", rawFallback = true), client.edit("raw", true) {})
    }
}
