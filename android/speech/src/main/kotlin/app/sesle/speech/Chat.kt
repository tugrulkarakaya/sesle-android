package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject

internal fun chatMessages(instructions: String, raw: String): JSONArray = JSONArray()
    .put(JSONObject().put("role", "system").put("content", instructions))
    .put(JSONObject().put("role", "user").put("content", raw))

internal fun finalChatText(result: JSONObject): String {
    val choice = result.optJSONArray("choices")?.optJSONObject(0)
    val message = choice?.optJSONObject("message")
    val text = (message?.opt("content") as? String)?.trim()
    if (choice?.opt("finish_reason") != "stop" || message == null || !choice.isNull("error") ||
        !message.isNull("refusal") || text.isNullOrBlank()) {
        throw UserError(SpeechIssue.INCOMPLETE)
    }
    return text
}
