package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class WritingRouteTest {
    private val host = "https://writer.example.org"
    private val workerSmall = "@cf/openai/gpt-oss-20b"
    private val workerLarge = "@cf/openai/gpt-oss-120b"
    private val haiku = "claude-haiku-5-5"
    private val token = "x".repeat(40)
    private val speechKey = "gsk_" + "s".repeat(40)
    private val wav = pcmToWav(shortArrayOf(1, 2, 3), 3)
    private val routes = mapOf(
        Provider.GROQ to listOf("openai/gpt-oss-20b", "openai/gpt-oss-120b"),
        Provider.OPENAI to listOf("gpt-6-luna"),
        Provider.OPENROUTER to listOf("openai/gpt-oss-120b", "custom/model:free", "anthropic/claude-sonnet-5.6"),
        Provider.ANTHROPIC to listOf(haiku, "claude-sonnet-5-6"),
        Provider.GEMINI to listOf(Model.GEMINI_LITE.id, Model.GEMINI_FLASH.id),
        Provider.CLOUDFLARE to listOf(workerSmall, workerLarge),
        Provider.WORKER to listOf(workerSmall, workerLarge)
    ).flatMap { (provider, ids) -> ids.map { WritingRoute(provider, it) } }

    private fun access(route: WritingRoute) = WritingAccess(route, when (route.provider) {
        Provider.GROQ -> "gsk_$token"
        Provider.OPENAI -> "sk-proj-$token"
        Provider.OPENROUTER -> "sk-or-v1-$token"
        Provider.ANTHROPIC -> "sk-ant-api03-$token"
        Provider.GEMINI -> "AQ.$token"
        Provider.CLOUDFLARE -> cloudflareKey
        Provider.WORKER -> token
    }, host.takeIf { route.provider == Provider.WORKER })

    private class Fake(val reply: (String, String, ByteArray?) -> JSONObject) : SessionTransport {
        var cancelled = false
        override fun cancel() { cancelled = true }
        override fun request(path: String, key: String, contentType: String, body: ByteArray?): JSONObject {
            if (cancelled) throw CancellationException()
            return reply(path, key, body)
        }
    }

    private fun models(vararg ids: String) = JSONObject().put("data",
        JSONArray().also { list -> ids.forEach { list.put(JSONObject().put("id", it)) } })

    private fun worker() = models(Model.CF_TURBO.id)
        .put("sesle", 2).put("editor", workerSmall)

    private fun claude(model: String, text: String) = JSONObject()
        .put("model", model).put("role", "assistant").put("stop_reason", "end_turn")
        .put("content", JSONArray().put(JSONObject().put("type", "thinking").put("thinking", "Hidden"))
            .put(JSONObject().put("type", "text").put("text", text)))

    private fun chat(text: String) = JSONObject().put("choices", JSONArray().put(JSONObject()
        .put("finish_reason", "stop").put("message", JSONObject().put("content", text))))

    private fun session(speech: Fake, target: (Provider, String?) -> SessionTransport): SpeechSession {
        var first = true
        return SpeechSession(Model.TURBO, null, RouterRoute.AUTO, Model.OR_TURBO.editor, { provider, url ->
            if (first) {
                first = false
                assertEquals(Provider.GROQ, provider)
                assertNull(url)
                speech
            } else target(provider, url)
        })
    }

    private fun recognition() = Fake { path, key, body ->
        assertEquals(speechKey, key)
        assertEquals("audio/transcriptions", path)
        assertTrue(String(body!!).contains("RIFF"))
        assertFalse(String(body).contains("Previous"))
        JSONObject().put("text", "Hello")
    }

    @Test fun clearingAnOverrideRestoresTheSavedRouterEditorWithoutASecondConnection() {
        val editor = "custom/selected:free"
        val router = access(WritingRoute(Provider.OPENROUTER, editor))
        var opens = 0
        val session = SpeechSession(Model.OR_FULL, null, RouterRoute.CHEAPEST, editor, { service, _ ->
            assertEquals(Provider.OPENROUTER, service)
            opens++
            Fake { path, key, bytes ->
                assertEquals(router.key, key)
                val body = JSONObject(String(bytes!!))
                if (path == "audio/transcriptions") {
                    assertEquals(Model.OR_FULL.id, body.getString("model"))
                    assertEquals("deepinfra/us", body.getJSONObject("provider").getJSONArray("order").getString(0))
                    JSONObject().put("text", "Hello")
                } else {
                    assertEquals("chat/completions", path)
                    assertFalse(body.has("provider"))
                    assertEquals(editor, body.getString("model"))
                    chat("Hello.")
                }
            }
        })
        session.begin(router.key, SpokenLanguage.AUTO, access(WritingRoute(Provider.ANTHROPIC, haiku)))
        session.selectWriter(null)
        assertEquals("Hello.", session.finish(wav, true, Style.FORMAL) {}.text)
        assertEquals(1, opens)
    }

    @Test fun independentKeysAreVerifiedByMetadataAlone() {
        for (route in routes) {
            assertTrue(route.valid)
            val access = access(route)
            val transport = Fake { path, key, bytes ->
                assertNull(bytes)
                assertEquals(access.key.substringAfter('\n'), key)
                when (route.provider) {
                    Provider.GROQ -> {
                        assertEquals("models", path)
                        models(route.id)
                    }
                    Provider.OPENAI, Provider.ANTHROPIC -> {
                        assertEquals("models/${route.id}", path)
                        JSONObject().put("id", route.id)
                    }
                    Provider.GEMINI -> {
                        assertEquals("models/${route.id}", path)
                        JSONObject().put("name", path).put("supportedGenerationMethods", JSONArray().put("generateContent"))
                    }
                    Provider.OPENROUTER -> {
                        assertEquals("key", path)
                        JSONObject().put("data", JSONObject().put("label", "test")
                            .put("limit_remaining", if (route.id.endsWith(":free")) 0 else 1))
                    }
                    Provider.CLOUDFLARE -> cloudflareCatalog(route.id)
                    Provider.WORKER -> {
                        assertEquals("models", path)
                        worker().put("editors", JSONArray().put(workerSmall).put(workerLarge))
                    }
                }
            }
            val verification = WritingVerification(route, transport)
            val editors = verification.verify(access.key)
            if (route.provider == Provider.WORKER) assertEquals(setOf(workerSmall, workerLarge), editors)
            else assertEquals(emptySet<String>(), editors)
            verification.cancel()
            assertTrue(transport.cancelled)
        }
    }

    @Test fun allWritersReceiveOnlyTextUsingTheirOwnCredentialModelAndEndpoint() {
        for (route in routes) {
            val access = access(route)
            var writes = 0
            val session = session(recognition()) { provider, url ->
                assertEquals(route.provider, provider)
                assertEquals(access.workerHost, url)
                Fake { path, key, bytes ->
                    assertEquals(access.key.substringAfter('\n'), key)
                    if (path == "models") {
                        assertEquals(workerLarge, route.id)
                        assertNull(bytes)
                        return@Fake worker().put("editors", JSONArray().put(workerSmall).put(workerLarge))
                    }
                    writes++
                    val text = String(bytes!!)
                    assertFalse(text.contains(speechKey))
                    assertFalse(text.contains(key))
                    assertFalse(text.contains("RIFF") || text.contains("inlineData") || text.contains("input_audio"))
                    val body = JSONObject(text)
                    if (route.provider != Provider.GEMINI) assertEquals(route.id, body.getString("model"))
                    when (route.provider) {
                        Provider.CLOUDFLARE -> {
                            assertTrue(path.endsWith("/ai/v1/responses"))
                            assertEquals("Hello", body.getString("input"))
                            cloudflareMessage("Hello.")
                        }
                        Provider.GEMINI -> {
                            assertEquals("models/${route.id}:generateContent", path)
                            val content = JSONObject().put("text", "Hello.").toString()
                            val parts = JSONArray().put(JSONObject().put("text", content))
                            JSONObject().put("candidates", JSONArray().put(JSONObject().put("finishReason", "STOP")
                                .put("content", JSONObject().put("parts", parts))))
                        }
                        Provider.ANTHROPIC -> {
                            assertEquals("messages", path)
                            assertTrue(body.has("system"))
                            assertFalse(body.has("temperature"))
                            assertEquals("low", body.getJSONObject("output_config").getString("effort"))
                            assertEquals(2048, body.getInt("max_tokens"))
                            assertEquals("Hello", body.getJSONArray("messages").getJSONObject(0).getString("content"))
                            claude(route.id, "Hello.")
                        }
                        else -> {
                            assertEquals("chat/completions", path)
                            assertEquals("Hello", body.getJSONArray("messages").getJSONObject(1).getString("content"))
                            chat("Hello.")
                        }
                    }
                }
            }
            session.begin(speechKey, SpokenLanguage.AUTO, access)
            assertEquals(Transcript("Hello.", original = "Hello"), session.finish(wav, true, Style.FORMAL) {})
            assertEquals(1, writes)
        }
    }

    @Test fun groqRevisionUsesOneLargeModelRequestWithTheSameKeyAfterTranscription() {
        val previous = DraftPair(Draft("en", "Previous"))
        var calls = 0
        val session = session(recognition()) { provider, host ->
            assertEquals(Provider.GROQ, provider)
            assertNull(host)
            Fake { path, key, bytes ->
                calls++
                assertEquals("chat/completions", path)
                assertEquals(speechKey, key)
                val body = JSONObject(String(bytes!!))
                assertEquals("openai/gpt-oss-120b", body.getString("model"))
                val data = JSONObject(body.getJSONArray("messages").getJSONObject(1).getString("content"))
                assertEquals("Previous", data.getJSONArray("previous").getJSONObject(0).getString("text"))
                assertEquals("Hello", data.getString("speech"))
                chat("""{"drafts":[{"language":"en","text":"Updated"}]}""")
            }
        }
        session.begin(speechKey, SpokenLanguage.AUTO)
        session.selectWriter(WritingAccess(WritingRoute(Provider.GROQ, "openai/gpt-oss-120b"), speechKey))
        assertEquals(DraftPair(Draft("en", "Updated")), session.compose(wav, previous) {})
        assertEquals(1, calls)
    }

    @Test fun modeSwitchLocksExactlyOneWriterAndOnlyItGetsPreviousDrafts() {
        val previous = DraftPair(Draft("en", "Previous"))
        val writer = access(WritingRoute(Provider.ANTHROPIC, haiku))
        val session = session(recognition()) { provider, _ ->
            assertEquals(Provider.ANTHROPIC, provider)
            Fake { path, key, bytes ->
                assertEquals("messages", path)
                assertEquals(writer.key, key)
                val user = JSONObject(String(bytes!!)).getJSONArray("messages").getJSONObject(0)
                val content = JSONObject(user.getString("content"))
                assertEquals("Hello", content.getString("speech"))
                assertEquals("Previous", content.getJSONArray("previous").getJSONObject(0).getString("text"))
                claude(haiku, """{"drafts":[{"language":"en","text":"Updated"}]}""")
            }
        }
        session.begin(speechKey, SpokenLanguage.AUTO, access(WritingRoute(Provider.OPENAI, "gpt-6-luna")))
        session.selectWriter(writer)
        val result = session.compose(wav, previous) {
            assertThrows(IllegalStateException::class.java) { session.selectWriter(null) }
        }
        assertEquals(DraftPair(Draft("en", "Updated")), result)
        assertThrows(IllegalStateException::class.java) { session.compose(wav, previous) {} }
    }

    @Test fun noEditingCreatesNoTextConnectionAndFailedEditingNeverTriesAnotherProvider() {
        val route = access(WritingRoute(Provider.ANTHROPIC, haiku))
        val raw = session(recognition()) { _, _ -> error("No writer should be opened") }
        raw.begin(speechKey, SpokenLanguage.AUTO, route)
        assertEquals(Transcript("Hello"), raw.finish(wav, false, Style.FORMAL) { fail() })
        var calls = 0
        fun failure() = session(recognition()) { _, _ -> Fake { _, _, _ ->
            calls++
            throw UserError(SpeechIssue.CREDIT)
        } }.apply { begin(speechKey, SpokenLanguage.AUTO, route) }
        assertEquals(Transcript("Hello", rawFallback = true), failure().finish(wav, true, Style.FORMAL) {})
        val error = assertThrows(UserError::class.java) { failure().compose(wav, null) {} }
        assertEquals(SpeechIssue.CREDIT, error.issue)
        assertEquals(2, calls)
    }

    @Test fun cancellationInterruptsBothConnectionsWithoutReturningFallbackText() {
        val speech = recognition()
        val text = Fake { _, _, _ -> error("Cancelled writer must not receive text") }
        val session = session(speech) { _, _ -> text }
        session.begin(speechKey, SpokenLanguage.AUTO, access(WritingRoute(Provider.ANTHROPIC, haiku)))
        assertThrows(CancellationException::class.java) { session.finish(wav, true, Style.CASUAL) { session.cancel() } }
        assertTrue(speech.cancelled && text.cancelled)
    }

    @Test fun legacyWorkerOnlyAdvertisesSmallEditorAndCannotSilentlyDowngrade() {
        val response = worker()
        val remote = Fake { path, _, body ->
            assertEquals("models", path)
            assertNull(body)
            response
        }
        val session = SpeechSession(Model.CF_TURBO, host, RouterRoute.AUTO, "", { _, _ -> remote })
        assertEquals(setOf(workerSmall), session.verify(token))
        val route = WritingRoute(Provider.WORKER, workerLarge)
        assertEquals(SpeechIssue.MODEL_UNAVAILABLE, assertThrows(UserError::class.java) {
            writer(route, remote, token).draft("Private instructions", "Draft")
        }.issue)
        response.put("editors", JSONArray().put(workerSmall).put(workerLarge).put("unknown"))
        assertEquals(setOf(workerSmall, workerLarge), session.verify(token))
        response.put("editors", JSONArray().put(workerLarge))
        assertEquals(SpeechIssue.WORKER_SETUP, assertThrows(UserError::class.java) { session.verify(token) }.issue)
    }

    @Test fun claudeNeverReturnsThinkingRefusalsOrPartialText() {
        val route = WritingRoute(Provider.ANTHROPIC, haiku)
        val reply = claude(haiku, "Partial")
        val client = writer(route, Fake { _, _, _ -> reply }, access(route).key)
        for (stop in listOf("refusal", "tool_use", "max_tokens", "pause_turn")) {
            reply.put("stop_reason", stop)
            assertEquals(SpeechIssue.INCOMPLETE, assertThrows(UserError::class.java) { client.draft("Text", "Draft") }.issue)
        }
        reply.put("stop_reason", "end_turn")
        reply.getJSONArray("content").remove(1)
        assertThrows(UserError::class.java) { client.draft("Text", "Draft") }
        assertEquals(SpeechIssue.ANTHROPIC_KEY, serverError(401, Provider.ANTHROPIC).issue)
    }

    @Test fun invalidRoutesHostsAndSwappedKeysStayLocal() {
        val never = Fake { _, _, _ -> error("No network calls") }
        val claude = WritingRoute(Provider.ANTHROPIC, haiku)
        val openAI = WritingRoute(Provider.OPENAI, "gpt-6-luna")
        assertThrows(UserError::class.java) { WritingVerification(openAI, never).verify(access(claude).key) }
        assertThrows(UserError::class.java) { WritingVerification(claude, never).verify(access(openAI).key) }
        assertThrows(UserError::class.java) { OpenAI(never, access(claude).key, Model.OPENAI_FULL).verify() }
        assertThrows(UserError::class.java) { SpeechSession(Model.OPENAI_FULL).begin(access(claude).key, SpokenLanguage.AUTO) }
        assertThrows(UserError::class.java) { WritingVerification(openAI, host) }
        assertThrows(UserError::class.java) { WritingVerification(WritingRoute(Provider.WORKER, workerSmall), "http://local") }
        for (bad in listOf(WritingRoute(Provider.GROQ, workerSmall), WritingRoute(Provider.ANTHROPIC, "unlisted"),
            WritingRoute(Provider.OPENROUTER, "provider/../escape"), WritingRoute(Provider.GEMINI, Model.TURBO.id))) {
            assertFalse(bad.valid)
            assertThrows(UserError::class.java) { WritingVerification(bad, never).verify(token) }
        }
        assertFalse(access(claude).toString().contains(token))
    }
}
