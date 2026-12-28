package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

private val account = "ab".repeat(16)
private val apiToken = "r".repeat(40)
internal val cloudflareKey = CloudflareCredential.pack(account, apiToken)
internal fun cloudflareCatalog(id: String) = JSONObject().put("success", true)
    .put("result", JSONArray().put(JSONObject().put("name", id)))
internal fun cloudflareMessage(text: String) = JSONObject().put("status", "completed")
    .put("output", JSONArray().put(JSONObject().put("type", "reasoning").put("text", "hidden"))
        .put(JSONObject().put("type", "message").put("role", "assistant").put("status", "completed")
            .put("content", JSONArray().put(JSONObject().put("type", "output_text").put("text", text)))))

class CloudflareTest {
    @Test fun directRequestsKeepCredentialsAndWorkerOriginsSeparate() {
        val service = Provider.CLOUDFLARE
        assertThrows(IllegalArgumentException::class.java) { HttpTransport(service, "https://worker.invalid") }
        for (value in listOf(apiToken, "bad\n$apiToken", "$account\nsk-$apiToken", "$account\n$apiToken\n")) {
            assertThrows(UserError::class.java) { service.checkKey(value) }
        }
        assertThrows(UserError::class.java) { Provider.WORKER.checkKey(cloudflareKey) }
        assertEquals(SpeechIssue.CLOUDFLARE_KEY, serverError(403, service).issue)
        assertEquals(SpeechIssue.RATE_LIMIT, serverError(429, service).issue)
        val http = HttpTransport(service, null)
        val provider = Cloudflare(Transport { path, key, type, bytes ->
            assertNull(bytes)
            val req = http.buildRequest(path, key, type, bytes)
            assertEquals("https://api.cloudflare.com/client/v4/accounts/$account/ai/models/search?search=whisper-large-v3-turbo", req.url.toString())
            assertEquals("Bearer $apiToken", req.header("Authorization"))
            cloudflareCatalog(Model.CF_DIRECT.id)
        }, cloudflareKey)
        provider.verify()
    }

    @Test fun whisperEncodesWaveAndOmitsAutoHint() {
        val wav = pcmToWav(shortArrayOf(1,2), 2)
        for (language in SpokenLanguage.entries) {
            val provider = Cloudflare(Transport { path, key, type, bytes ->
                assertEquals("$account/ai/run/@cf/openai/whisper-large-v3-turbo", path)
                assertEquals(apiToken, key)
                assertEquals("application/json", type)
                val body = JSONObject(String(bytes!!))
                assertEquals("transcribe", body.getString("task"))
                assertArrayEquals(wav, Base64.getDecoder().decode(body.getString("audio")))
                assertEquals(language.code, body.opt("language"))
                JSONObject().put("success", true).put("result", JSONObject().put("text", "hello"))
            }, cloudflareKey)
            assertEquals("hello", provider.transcribe(wav, language))
        }
    }

    @Test fun textOnlySupportsBothEditorsWithoutAnyWorkerRequests() {
        for (id in listOf(Model.CF_DIRECT.editor, "@cf/openai/gpt-oss-120b")) {
            val route = WritingRoute(Provider.CLOUDFLARE, id)
            val client = writer(route, Transport { path, key, type, body ->
                assertEquals(apiToken, key)
                if (body == null) {
                    assertEquals("$account/ai/models/search?search=" + id.substringAfterLast('/'), path)
                    return@Transport cloudflareCatalog(id)
                }
                HttpTransport(route.provider, null).buildRequest(path, key, type, body)
                assertEquals("$account/ai/v1/responses", path)
                val json = JSONObject(String(body))
                assertEquals(id, json.getString("model"))
                assertFalse(json.getBoolean("stream"))
                assertEquals("hello", json.getString("input"))
                assertEquals("fix", json.getString("instructions"))
                cloudflareMessage("Hello.")
            }, cloudflareKey)
            client.verifyWriting()
            assertEquals("Hello.", client.revise("hello", "fix"))
        }
    }

    @Test fun rejectsPartialResponsesAndFailedEnvelopes() {
        for (value in listOf(cloudflareMessage("partial").put("status", "incomplete"),
                cloudflareMessage("oops").put("success", false), cloudflareMessage("<think>"),
                cloudflareMessage("").put("output", JSONArray()))) {
            assertThrows(UserError::class.java) { cloudflareOutput(value) }
        }
    }
}
