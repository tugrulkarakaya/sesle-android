package app.sesle.speech

import org.json.JSONObject

internal class Worker(
    transport: Transport,
    key: String,
    private val model: Model
) : WorkerWriter(transport, key, model.editor), SpeechProvider {
    init { require(model.worker) }

    override fun verify() { verifySpeech() }

    fun verifySpeech(): Set<String> {
        val response = catalog()
        val editors = capabilities(response)
        requireSpeechModel(response, model.id)
        return editors
    }

    override fun transcribe(wav: ByteArray, language: SpokenLanguage) =
        transcribeMultipart(transport, key, model, wav, language)
}

internal open class WorkerWriter(
    protected val transport: Transport,
    protected val key: String,
    private val editor: String
) : Writer {
    protected fun catalog(): JSONObject {
        Provider.WORKER.checkKey(key)
        return transport.request("models", key, "", null)
    }

    protected fun capabilities(response: JSONObject): Set<String> {
        val default = Model.CF_TURBO.editor
        if (response.opt("sesle") != 2 || response.opt("editor") != default) {
            throw UserError(SpeechIssue.WORKER_SETUP)
        }
        if (!response.has("editors")) return setOf(default)
        val list = response.optJSONArray("editors") ?: throw UserError(SpeechIssue.WORKER_SETUP)
        val known = buildSet {
            for (i in 0 until list.length()) {
                val id = list.opt(i) as? String ?: throw UserError(SpeechIssue.WORKER_SETUP)
                if (validWritingRoute(Provider.WORKER, id)) add(id)
            }
        }
        if (default !in known) throw UserError(SpeechIssue.WORKER_SETUP)
        return known
    }

    override fun verifyWriting(): Set<String> {
        val supported = capabilities(catalog())
        if (editor !in supported) throw UserError(SpeechIssue.MODEL_UNAVAILABLE)
        return supported
    }

    override fun revise(raw: String, instructions: String): String {
        // A legacy v2 deployment ignores body.model. Detect a downgrade before sending any text.
        if (editor != Model.CF_TURBO.editor) verifyWriting()
        val body = JSONObject().put("model", editor).put("messages", chatMessages(instructions, raw))
        return finalChatText(transport.request("chat/completions", key, "application/json",
            body.toString().toByteArray(Charsets.UTF_8)))
    }
}
