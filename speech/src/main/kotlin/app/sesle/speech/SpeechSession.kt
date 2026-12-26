package app.sesle.speech

import java.util.concurrent.CancellationException

/** One recording or verification. Audio always goes to the speech provider fixed at construction. */
class SpeechSession internal constructor(
    private val model: Model,
    private val workerHost: String?,
    private val routerRoute: RouterRoute,
    private val routerEditor: String,
    private val transport: (Provider, String?) -> SessionTransport,
    private val live: Live? = if (model == Model.LIVE) Live() else null
) {
    constructor(
        model: Model,
        workerHost: String? = null,
        routerRoute: RouterRoute = RouterRoute.AUTO,
        routerEditor: String = Model.OR_TURBO.editor
    ) : this(model, workerHost, routerRoute, routerEditor, ::HttpTransport)

    private val http = transport(model.provider, workerHost)
    private var writingHttp: SessionTransport? = null
    private var selection: WritingAccess? = null
    private lateinit var provider: SpeechProvider
    private lateinit var language: SpokenLanguage
    private var submitted = false
    @Volatile private var cancelled = false

    val streaming get() = live != null

    /** Return supported writing IDs for Worker connections, or an empty set for direct services. */
    fun verify(key: String): Set<String> {
        val client = adapter(model, http, key, routerRoute, routerEditor)
        if (client is Worker) return client.verifySpeech()
        client.verify()
        return emptySet()
    }

    @Synchronized
    fun begin(key: String, language: SpokenLanguage, writing: WritingAccess? = null) {
        ensureActive()
        check(!::provider.isInitialized)
        model.provider.checkKey(key)
        this.language = language
        provider = adapter(model, http, key, routerRoute, routerEditor)
        selection = writing
        live?.connect(requireNotNull(workerHost), key, language)
    }

    /** A mode change during capture may select a different writer. Null restores the speech default. */
    @Synchronized
    fun selectWriter(writing: WritingAccess?) {
        ensureActive()
        check(::provider.isInitialized && !submitted)
        selection = writing
    }

    fun feed(samples: ShortArray, count: Int, last: Boolean = false) {
        live?.feed(samples, count, last)
    }

    // Seal first, so neither a late settings change nor a second submission can reroute a draft.
    @Synchronized
    private fun seal(needsWriter: Boolean): WritingProvider {
        ensureActive()
        check(::provider.isInitialized && !submitted)
        submitted = true
        val selected = selection
        selection = null
        if (!needsWriter || selected == null) return provider
        selected.route.checkHost(selected.workerHost)
        val client = transport(selected.route.provider, selected.workerHost)
        writingHttp = client
        return writer(selected.route, client, selected.key)
    }

    private fun recognize(wav: ByteArray): String {
        val raw = if (live == null) provider.transcribe(wav, language).trim()
            else try { live.finish() } finally { live.close() }
        ensureActive()
        return raw
    }

    fun finish(wav: ByteArray, cleanup: Boolean, style: Style, formatting: () -> Unit): Transcript {
        val writer = seal(cleanup)
        return writer.edit(recognize(wav), cleanup, style, formatting).also { ensureActive() }
    }

    /** Only the selected writer receives the previous pair. The speech service receives the new audio. */
    fun compose(wav: ByteArray, previous: DraftPair?, formatting: () -> Unit): DraftPair {
        val writer = seal(true)
        return writer.compose(recognize(wav), previous, formatting).also { ensureActive() }
    }

    private fun ensureActive() {
        if (cancelled) throw CancellationException()
    }

    @Synchronized
    fun cancel() {
        cancelled = true
        selection = null
        http.cancel()
        writingHttp?.cancel()
        live?.close()
    }
}

@JvmOverloads
internal fun adapter(
    model: Model, transport: Transport, key: String,
    routerRoute: RouterRoute = RouterRoute.AUTO, routerEditor: String = Model.OR_TURBO.editor
): SpeechProvider =
    when (model.provider) {
        Provider.OPENAI -> OpenAI(transport, key, model)
        Provider.OPENROUTER -> OpenRouter(transport, key, model, routerRoute, routerEditor)
        Provider.ANTHROPIC -> error("Claude is text-only")
        Provider.GEMINI -> Gemini(transport, key, model)
        Provider.GROQ -> Groq(transport, key, model)
        Provider.CLOUDFLARE -> Cloudflare(transport, key)
        Provider.WORKER -> Worker(transport, key, model)
    }
