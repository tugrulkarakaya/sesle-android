package app.sesle.speech

import org.json.JSONObject

/** The private Worker chooses a fixed Workers AI editor. No upstream credentials or options. */
internal class Worker(
    private val transport: Transport,
    private val key: String,
    private val model: Model
) : SpeechProvider {
    init { require(model.worker) }

    override fun verify() {
        if (!key.matches(Regex("[!-~]{32,512}")) ||
            key.startsWith("AIza") || key.startsWith("AQ.") || key.startsWith("gsk_") ||
            key.startsWith("sk_") || key.startsWith("sk-")) {
            throw UserError(SpeechIssue.WORKER_KEY)
        }
        val response = transport.request("models", key, "", null)
        if (response.opt("sesle") != 2 || response.opt("editor") != model.editor) {
            throw UserError(SpeechIssue.WORKER_SETUP)
        }
        requireSpeechModel(response, model.id)
    }

    override fun transcribe(wav: ByteArray, language: SpokenLanguage) =
        transcribeMultipart(transport, key, model, wav, language)

    override fun revise(raw: String, instructions: String): String {
        val body = JSONObject().put("model", model.editor).put("messages", chatMessages(instructions, raw))
        return finalChatText(transport.request("chat/completions", key, "application/json",
            body.toString().toByteArray(Charsets.UTF_8)))
    }
}
