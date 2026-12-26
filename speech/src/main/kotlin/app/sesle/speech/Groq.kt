package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject

internal class Groq(private val transport: Transport, private val key: String, private val model: Model = Model.TURBO) : SpeechProvider {
    override fun verify() {
        val worker = model.worker
        if (worker) {
            if (!key.matches(Regex("[!-~]{32,512}")) ||
                key.startsWith("AIza") || key.startsWith("AQ.") || key.startsWith("gsk_") || key.startsWith("sk_") || key.startsWith("sk-")) {
                throw UserError(SpeechIssue.WORKER_KEY)
            }
        } else if (!key.matches(Regex("gsk_[A-Za-z0-9_.-]{8,508}"))) {
            throw UserError(SpeechIssue.GROQ_KEY)
        }
        val response = transport.request("models", key, "", null)
        if (worker && response.opt("sesle") != 1) throw UserError(SpeechIssue.WORKER_ADDRESS)
        response.getJSONArray("data")
    }

    override fun transcribe(wav: ByteArray, language: SpokenLanguage) =
        transcribeMultipart(transport, key, model, wav, language)

    override fun revise(raw: String, instructions: String) = chat(raw, instructions, drafting = false)

    override fun draft(input: String, instructions: String) = chat(input, instructions, drafting = true)

    private fun chat(raw: String, instructions: String, drafting: Boolean): String {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", instructions))
            .put(JSONObject().put("role", "user").put("content", raw))
        val data = JSONObject().put("model", model.editor)
            .put("messages", messages).put("reasoning_effort", "low")
            .put("include_reasoning", false).put("max_completion_tokens", editBudget(raw.length))
            .put("temperature", 0.1)
        val choice = transport.request("chat/completions", key, "application/json",
            data.toString().toByteArray()).getJSONArray("choices").getJSONObject(0)
        val message = choice.getJSONObject("message")
        if (drafting && !message.isNull("refusal")) throw UserError(SpeechIssue.INCOMPLETE)
        val clean = (message.opt("content") as? String)?.trim().orEmpty()
        if (choice.optString("finish_reason") != "stop") throw UserError(SpeechIssue.INVALID_RESPONSE)
        return clean
    }
}
