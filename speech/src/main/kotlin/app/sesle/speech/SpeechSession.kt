package app.sesle.speech

/** One recording or verification. The provider and host are fixed for the entire session. */
class SpeechSession(private val model: Model, private val workerHost: String? = null) {
    private val http = HttpTransport(model.provider, workerHost)
    private val live = if (model == Model.LIVE) Live() else null
    private lateinit var provider: SpeechProvider
    private lateinit var language: SpokenLanguage

    val streaming get() = live != null

    fun verify(key: String) = adapter(model, http, key).verify()

    fun begin(key: String, language: SpokenLanguage) {
        check(!::provider.isInitialized)
        this.language = language
        provider = adapter(model, http, key)
        live?.connect(requireNotNull(workerHost), key, language)
    }

    fun feed(samples: ShortArray, count: Int, last: Boolean = false) {
        live?.feed(samples, count, last)
    }

    fun finish(wav: ByteArray, cleanup: Boolean, style: Style, formatting: () -> Unit): Transcript {
        if (live == null) return provider.dictate(wav, language, cleanup, style, formatting)
        val raw = try { live.finish() } finally { live.close() }
        return provider.edit(raw, cleanup, style, formatting)
    }

    /** Explicit drafting only. The caller owns the previous pair and decides whether to keep the result. */
    fun compose(wav: ByteArray, previous: DraftPair?, formatting: () -> Unit): DraftPair =
        provider.compose(wav, language, live, previous, formatting)

    fun cancel() {
        http.cancel()
        live?.close()
    }
}

internal fun adapter(model: Model, transport: Transport, key: String): SpeechProvider =
    when (model.provider) {
        Provider.OPENAI -> OpenAI(transport, key, model)
        Provider.GEMINI -> Gemini(transport, key, model)
        Provider.GROQ, Provider.WORKER -> Groq(transport, key, model)
    }
