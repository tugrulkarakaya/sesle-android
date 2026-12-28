package app.sesle.speech

import org.json.JSONObject

internal class OpenAI(
    transport: Transport,
    key: String,
    private val model: Model
) : OpenAIWriter(transport, key, model.editor), SpeechProvider {
    override fun verify() = verifyModel(model.id)

    override fun transcribe(wav: ByteArray, language: SpokenLanguage): String =
        transcribeMultipart(transport, key, model, wav, language)
}

internal open class OpenAIWriter(
    protected val transport: Transport,
    protected val key: String,
    private val editor: String
) : Writer {
    override fun verifyWriting(): Set<String> {
        verifyModel(editor)
        return emptySet()
    }

    protected fun verifyModel(id: String) {
        Provider.OPENAI.checkKey(key)
        val response = transport.request("models/$id", key, "", null)
        if (response.opt("id") != id) throw UserError(SpeechIssue.NO_ACCESS)
    }

    override fun revise(raw: String, instructions: String): String {
        val request = JSONObject()
            .put("model", editor)
            .put("messages", chatMessages(instructions, raw))
            .put("reasoning_effort", "none")
            .put("max_completion_tokens", editBudget(raw.length))
            .put("store", false)
        val result = transport.request("chat/completions", key, "application/json",
            request.toString().toByteArray(Charsets.UTF_8))
        return finalChatText(result)
    }
}
