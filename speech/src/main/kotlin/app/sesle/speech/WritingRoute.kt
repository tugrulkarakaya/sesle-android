package app.sesle.speech

/** A model identifier is meaningful only in the namespace of its provider. */
data class WritingRoute(val provider: Provider, val id: String) {
    val valid: Boolean get() = validWritingRoute(provider, id)
}

fun validWritingRoute(provider: Provider, id: String): Boolean = when (provider) {
    Provider.GROQ -> id == Model.TURBO.editor || id == "openai/gpt-oss-120b"
    Provider.OPENROUTER -> validRouterEditor(id)
    Provider.OPENAI -> id == Model.OPENAI_FULL.editor
    Provider.ANTHROPIC -> id == "claude-haiku-5-5" || id == "claude-sonnet-5-6"
    Provider.GEMINI -> id == Model.GEMINI_FLASH.id || id == Model.GEMINI_LITE.id
    Provider.CLOUDFLARE, Provider.WORKER -> id == Model.CF_TURBO.editor || id == "@cf/openai/gpt-oss-120b"
}

/** Pass credentials only for the chosen route. Avoid generated toString/copy methods on secrets. */
class WritingAccess(
    val route: WritingRoute,
    internal val key: String,
    internal val workerHost: String? = null
)

internal fun WritingRoute.checkHost(host: String?) {
    if (!valid) throw UserError(SpeechIssue.MODEL_UNAVAILABLE)
    val matches = if (provider == Provider.WORKER) host != null && validWorker(host) else host == null
    if (!matches) throw UserError(SpeechIssue.WORKER_ADDRESS)
}

/** A cancellable metadata check. Never tests the key with a recording or a paid generation. */
class WritingVerification internal constructor(
    private val route: WritingRoute,
    private val http: SessionTransport
) {
    constructor(route: WritingRoute, workerHost: String? = null) : this(
        route, HttpTransport(route.provider, workerHost.also { route.checkHost(it) })
    )

    /** Worker editor IDs, or an empty set for direct connections. */
    fun verify(key: String): Set<String> = writer(route, http, key).verifyWriting()

    fun cancel() = http.cancel()
}

internal interface WritingProvider {
    fun revise(raw: String, instructions: String): String
    fun draft(input: String, instructions: String): String = revise(input, instructions)
}

internal interface Writer : WritingProvider {
    fun verifyWriting(): Set<String>
}

/** The writing stage only receives text. It has neither a transcription method nor a fallback route. */
internal fun writer(route: WritingRoute, transport: Transport, key: String): Writer {
    if (!route.valid) throw UserError(SpeechIssue.MODEL_UNAVAILABLE)
    route.provider.checkKey(key)
    return when (route.provider) {
        Provider.GROQ -> GroqWriter(transport, key, route.id)
        Provider.OPENROUTER -> RouterWriter(transport, key, route.id)
        Provider.ANTHROPIC -> Claude(transport, key, route.id)
        Provider.OPENAI -> OpenAIWriter(transport, key, route.id)
        Provider.GEMINI -> Gemini(transport, key, Model.entries.single {
            it.provider == Provider.GEMINI && it.id == route.id
        })
        Provider.CLOUDFLARE -> CloudflareWriter(transport, key, route.id)
        Provider.WORKER -> WorkerWriter(transport, key, route.id)
    }
}
