package app.sesle.speech

import org.json.JSONObject

internal class Groq(
    transport: Transport,
    key: String,
    private val model: Model = Model.TURBO
) : GroqWriter(transport, key, model.editor), SpeechProvider {
    init { require(model.provider == Provider.GROQ) }

    override fun verify() = verifyModel(model.id)

    override fun transcribe(wav: ByteArray, language: SpokenLanguage) =
        transcribeMultipart(transport, key, model, wav, language)
}

internal open class GroqWriter(
    protected val transport: Transport,
    protected val key: String,
    private val editor: String
) : Writer {
    override fun verifyWriting(): Set<String> {
        verifyModel(editor)
        return emptySet()
    }

    protected fun verifyModel(id: String) {
        Provider.GROQ.checkKey(key)
        requireSpeechModel(transport.request("models", key, "", null), id)
    }

    override fun revise(raw: String, instructions: String): String {
        val data = JSONObject().put("model", editor)
            .put("messages", chatMessages(instructions, raw)).put("reasoning_effort", "low")
            .put("include_reasoning", false).put("max_completion_tokens", editBudget(raw.length))
            .put("temperature", 0.1)
        return finalChatText(transport.request("chat/completions", key, "application/json",
            data.toString().toByteArray(Charsets.UTF_8)))
    }
}
