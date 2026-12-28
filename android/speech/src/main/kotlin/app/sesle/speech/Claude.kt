package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject

/** Direct Messages API. Both supported models use pinned IDs and adaptive thinking. */
internal class Claude(
    private val transport: Transport,
    private val key: String,
    private val id: String
) : Writer {
    override fun verifyWriting(): Set<String> {
        val model = transport.request("models/$id", key, "", null)
        if (model.opt("id") != id) throw UserError(SpeechIssue.MODEL_UNAVAILABLE)
        return emptySet()
    }

    override fun revise(raw: String, instructions: String): String {
        val user = JSONObject().put("role", "user").put("content", raw)
        val body = JSONObject().put("model", id).put("system", instructions)
            .put("max_tokens", editBudget(raw.length))
            .put("output_config", JSONObject().put("effort", "low"))
            .put("messages", JSONArray().put(user))
        val reply = transport.request("messages", key, "application/json", body.toString().toByteArray(Charsets.UTF_8))
        if (reply.opt("stop_reason") != "end_turn" || reply.opt("role") != "assistant" ||
            reply.opt("model") != id || !reply.isNull("error")) incomplete()
        val content = reply.optJSONArray("content") ?: incomplete()
        val result = StringBuilder()
        for (i in 0 until content.length()) {
            val block = content.optJSONObject(i) ?: incomplete()
            when (block.opt("type")) {
                "thinking", "redacted_thinking" -> continue
                "text" -> result.append(block.opt("text") as? String ?: incomplete())
                else -> incomplete()
            }
        }
        return result.toString().trim().ifEmpty { incomplete() }
    }

    private fun incomplete(): Nothing = throw UserError(SpeechIssue.INCOMPLETE)
}
