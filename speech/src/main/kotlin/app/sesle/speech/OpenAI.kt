package app.sesle.speech

import org.json.JSONObject

internal class OpenAI(
    private val transport: Transport,
    private val key: String,
    private val model: Model
) : SpeechProvider {
    override fun verify() {
        if (key.startsWith("sk-or-") || !key.matches(Regex("sk-[A-Za-z0-9_.-]{12,509}"))) {
            throw UserError(SpeechIssue.OPENAI_KEY)
        }
        val response = transport.request("models/${model.id}", key, "", null)
        if (response.opt("id") != model.id) {
            throw UserError(SpeechIssue.NO_ACCESS)
        }
    }

    override fun transcribe(wav: ByteArray, language: SpokenLanguage): String =
        transcribeMultipart(transport, key, model, wav, language)

    override fun revise(raw: String, instructions: String): String {
        val request = JSONObject()
            .put("model", model.editor)
            .put("messages", chatMessages(instructions, raw))
            .put("reasoning_effort", "none")
            .put("max_completion_tokens", editBudget(raw.length))
            .put("store", false)
        val result = transport.request("chat/completions", key, "application/json",
            request.toString().toByteArray(Charsets.UTF_8))
        return finalChatText(result)
    }
}
