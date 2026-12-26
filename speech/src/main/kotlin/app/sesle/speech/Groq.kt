package app.sesle.speech

import org.json.JSONObject

internal class Groq(
    private val transport: Transport,
    private val key: String,
    private val model: Model = Model.TURBO
) : SpeechProvider {
    init { require(model.provider == Provider.GROQ) }

    override fun verify() {
        if (!key.matches(Regex("gsk_[A-Za-z0-9_.-]{8,508}"))) throw UserError(SpeechIssue.GROQ_KEY)
        requireSpeechModel(transport.request("models", key, "", null), model.id)
    }

    override fun transcribe(wav: ByteArray, language: SpokenLanguage) =
        transcribeMultipart(transport, key, model, wav, language)

    override fun revise(raw: String, instructions: String): String {
        val data = JSONObject().put("model", model.editor)
            .put("messages", chatMessages(instructions, raw)).put("reasoning_effort", "low")
            .put("include_reasoning", false).put("max_completion_tokens", editBudget(raw.length))
            .put("temperature", 0.1)
        return finalChatText(transport.request("chat/completions", key, "application/json",
            data.toString().toByteArray(Charsets.UTF_8)))
    }
}
