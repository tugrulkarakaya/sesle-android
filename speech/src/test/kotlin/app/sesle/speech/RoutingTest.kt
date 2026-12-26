package app.sesle.speech

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class RoutingTest {
    @Test fun providerAndHostCannotBeMixed() {
        for (provider in Provider.entries) {
            val worker = provider == Provider.WORKER
            val host = "https://example.workers.dev"
            assertThrows(IllegalArgumentException::class.java) {
                HttpTransport(provider, if (worker) null else host)
            }
            val transport = HttpTransport(provider, if (worker) host else null)
            val path = if (provider == Provider.CLOUDFLARE) "a".repeat(32) + "/ai/models/search?search=whisper-large-v3-turbo" else "models"
            val request = transport.buildRequest(path, "test-credential", "", null)
            val url = when (provider) {
                Provider.OPENAI -> "https://api.openai.com/v1/models"
                Provider.ANTHROPIC -> "https://api.anthropic.com/v1/models"
                Provider.OPENROUTER -> "https://openrouter.ai/api/v1/models"
                Provider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models"
                Provider.GROQ -> "https://api.groq.com/openai/v1/models"
                Provider.CLOUDFLARE -> "https://api.cloudflare.com/client/v4/accounts/$path"
                Provider.WORKER -> "$host/models"
            }
            assertEquals(url, request.url.toString())
            val google = provider == Provider.GEMINI
            val claude = provider == Provider.ANTHROPIC
            assertEquals(if (claude) "test-credential" else null, request.header("x-api-key"))
            assertEquals(if (claude) "2026-10-21" else null, request.header("anthropic-version"))
            assertEquals(if (google || claude) null else "Bearer test-credential", request.header("Authorization"))
            assertEquals(if (google) "test-credential" else null, request.header("x-goog-api-key"))
            transport.cancel()
            assertThrows(CancellationException::class.java) { transport.request("models","mock","",null) }
        }
    }

    @Test fun everyModelUsesOneAdapterForBothStages() {
        for (model in Model.entries) {
            val provider = adapter(model, Transport { _,_,_,_ -> error("Unexpected request") }, "fake")
            when (model.provider) {
                Provider.OPENAI -> assertTrue(provider is OpenAI)
                Provider.ANTHROPIC -> fail("Claude is text-only")
                Provider.OPENROUTER -> assertTrue(provider is OpenRouter)
                Provider.GEMINI -> assertTrue(provider is Gemini)
                Provider.GROQ -> assertTrue(provider is Groq)
                Provider.CLOUDFLARE -> assertTrue(provider is Cloudflare)
                Provider.WORKER -> assertTrue(provider is Worker)
            }
        }
    }
}
