package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject

/** STT supports ordered preferences with provider fallback. There is no price or speed guarantee. */
enum class RouterRoute(internal val preferred: String?) {
    AUTO(null), CHEAPEST("deepinfra/us"), FASTEST("groq")
}

private val routerKey = Regex("sk-or-[A-Za-z0-9_.-]{12,506}")
private val editorID = Regex("[A-Za-z0-9][A-Za-z0-9_.-]*/[A-Za-z0-9][A-Za-z0-9_.-]*(?::free)?")

internal fun validRouterKey(key: String) = routerKey.matches(key)

fun validRouterEditor(id: String): Boolean = id.length <= 128 && ".." !in id && editorID.matches(id)

/** Two independent choices. STT routing never overrides the user's selected writing model. */
internal class OpenRouter(
    transport: Transport,
    key: String,
    private val model: Model,
    private val route: RouterRoute,
    editor: String
) : RouterWriter(transport, key, editor), SpeechProvider {
    override fun verify() {
        verifyAccount(free = false)
        val reply = request("audio/transcriptions/models/${model.id}")
        val details = reply.optJSONObject("data") ?: reply
        val endpoints = details.optJSONArray("endpoints")
        if (details.opt("id") != model.id || endpoints == null || (0 until endpoints.length()).none {
            !(endpoints.optJSONObject(it)?.opt("provider_slug") as? String).isNullOrBlank()
        }) {
            throw UserError(SpeechIssue.MODEL_UNAVAILABLE)
        }
    }

    override fun transcribe(wav: ByteArray, language: SpokenLanguage): String {
        // The documented provider.order field is available in the JSON STT API.
        val audio = JSONObject().put("data", AUDIO_SLOT).put("format", "wav")
        val body = JSONObject().put("model", model.id).put("input_audio", audio).put("response_format", "json")
        language.code?.let { body.put("language", it) }
        route.preferred?.let { slug ->
            body.put("provider", JSONObject().put("order", JSONArray().put(slug)))
        }
        val response = request("audio/transcriptions", inlineAudio(body.toString(), wav))
        return (response.opt("text") as? String)?.trim() ?: invalid()
    }
}

internal open class RouterWriter(
    private val transport: Transport,
    private val key: String,
    private val editor: String
) : Writer {
    override fun verifyWriting(): Set<String> {
        // Editor IDs may be custom, private or :free. Check the user key without enumerating models.
        verifyAccount(free = editor.endsWith(":free"))
        return emptySet()
    }

    protected fun verifyAccount(free: Boolean) {
        Provider.OPENROUTER.checkKey(key)
        val account = request("key").optJSONObject("data") ?: invalid()
        if (account.optBoolean("is_management_key") || account.optBoolean("is_provisioning_key")) {
            throw UserError(SpeechIssue.OPENROUTER_KEY)
        }
        if (account.opt("label") !is String) invalid()
        if (free) return
        // A missing or null limit means uncapped. Free-tier status alone says nothing about a key's budget.
        if (account.optDouble("limit_remaining", Double.NaN) <= 0.0 ||
            account.optJSONObject("effective_budget")?.optDouble("remaining_usd", Double.NaN)?.let { it <= 0.0 } == true) {
            throw UserError(SpeechIssue.CREDIT)
        }
    }

    override fun revise(raw: String, instructions: String): String {
        if (!validRouterEditor(editor)) throw UserError(SpeechIssue.MODEL_UNAVAILABLE)
        val body = JSONObject().put("model", editor)
            .put("messages", chatMessages(instructions, raw))
            .put("max_tokens", editBudget(raw.length))
        // Avoid provider-specific parameter assumptions for custom editor IDs.
        val effort = when (editor.substringBefore(':')) {
            "openai/gpt-6-luna" -> "none"
            "openai/gpt-oss-20b", "openai/gpt-oss-120b",
            "anthropic/claude-haiku-5.5", "anthropic/claude-sonnet-5.6" -> "low"
            else -> null
        }
        if (effort != null) {
            body.put("reasoning", JSONObject().put("effort", effort).put("exclude", true))
        }
        return finalChatText(request("chat/completions", body.toString().toByteArray(Charsets.UTF_8)))
    }

    protected fun request(path: String, body: ByteArray? = null): JSONObject {
        val result = transport.request(path, key, if (body == null) "" else "application/json", body)
        // An upstream can fail after the router has already sent its HTTP success headers.
        if (!result.isNull("error")) {
            val code = result.optJSONObject("error")?.optInt("code")
            if (code != null && code in 400..599) throw serverError(code, Provider.OPENROUTER)
            invalid()
        }
        return result
    }

    protected fun invalid(): Nothing = throw UserError(SpeechIssue.INVALID_RESPONSE)
}
