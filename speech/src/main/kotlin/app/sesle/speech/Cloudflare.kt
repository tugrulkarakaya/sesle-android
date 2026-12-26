package app.sesle.speech

import org.json.JSONObject

/** Store both fields as one encrypted credential. Only the token becomes a bearer header. */
object CloudflareCredential {
    private val account = Regex("[a-fA-F0-9]{32}")
    private val token = Regex("[a-zA-Z0-9_.~-]{20,512}")

    fun pack(accountId: String, apiToken: String): String {
        if (!account.matches(accountId) || !token.matches(apiToken) ||
            listOf("gsk_", "sk-", "sk_", "AIza", "AQ.").any { apiToken.startsWith(it) }) {
            throw UserError(SpeechIssue.CLOUDFLARE_KEY)
        }
        return accountId.lowercase() + "\n" + apiToken
    }

    internal fun validate(value: String) {
        pack(value.substringBefore('\n'), value.substringAfter('\n', ""))
    }
}

private fun invalidCloudflare(): Nothing = throw UserError(SpeechIssue.INVALID_RESPONSE)

private fun JSONObject.checkedCloudflare(): JSONObject {
    if (has("success") && opt("success") != true || !isNull("error") ||
        !isNull("errors") && optJSONArray("errors")?.length() != 0 ||
        !isNull("incomplete_details") || !isNull("status") && opt("status") != "completed") invalidCloudflare()
    return this
}

/** Responses API can include reasoning items. Return only a completed assistant message. */
internal fun cloudflareOutput(reply: JSONObject): String {
    val result = reply.checkedCloudflare().let {
        if (it.has("result")) it.getJSONObject("result").checkedCloudflare() else it
    }
    val output = result.optJSONArray("output") ?: invalidCloudflare()
    var final: String? = null
    for (index in 0 until output.length()) {
        val item = output.getJSONObject(index).checkedCloudflare()
        if (item.opt("type") == "reasoning") continue
        if (final != null || item.opt("type") != "message" || item.opt("role") != "assistant" ||
            item.opt("status") != "completed") invalidCloudflare()
        val parts = item.getJSONArray("content")
        final = buildString {
            for (part in 0 until parts.length()) {
                val value = parts.getJSONObject(part)
                if (value.opt("type") != "output_text") invalidCloudflare()
                append(value.opt("text") as? String ?: invalidCloudflare())
            }
        }.trim()
    }
    return final?.takeIf { it.isNotEmpty() && it.length <= MAX_TRANSCRIPT_LENGTH &&
        !Regex("</?(think|thinking|analysis|reasoning)\\b|<\\|", RegexOption.IGNORE_CASE).containsMatchIn(it)
    } ?: invalidCloudflare()
}

internal open class CloudflareWriter(private val http: Transport, private val credential: String,
                                     private val editor: String) : Writer {
    protected fun call(path: String, body: ByteArray? = null): JSONObject {
        CloudflareCredential.validate(credential)
        val account = credential.substringBefore('\n')
        return http.request("$account/ai/$path", credential.substringAfter('\n'), "application/json", body)
            .checkedCloudflare()
    }

    protected fun verifyModel(id: String) {
        val name = id.substringAfterLast('/')
        val models = call("models/search?search=$name").getJSONArray("result")
        if ((0 until models.length()).none { index ->
            val row = models.optJSONObject(index)
            row?.opt("name") == id || row?.opt("id") == id || row?.opt("name") == name
        }) throw UserError(SpeechIssue.MODEL_UNAVAILABLE)
    }

    override fun verifyWriting(): Set<String> {
        verifyModel(editor)
        return emptySet()
    }

    override fun revise(raw: String, instructions: String): String {
        val body = JSONObject().put("model", editor).put("instructions", instructions).put("input", raw)
            .put("stream", false).put("temperature", 0.1).put("reasoning", JSONObject().put("effort", "low"))
            .put("max_output_tokens", editBudget(raw.length))
        return cloudflareOutput(call("v1/responses", body.toString().toByteArray()))
    }
}

internal class Cloudflare(http: Transport, key: String) :
    CloudflareWriter(http, key, Model.CF_DIRECT.editor), SpeechProvider {
    override fun verify() = verifyModel(Model.CF_DIRECT.id)

    override fun transcribe(wav: ByteArray, language: SpokenLanguage): String {
        val body = JSONObject().put("audio", AUDIO_SLOT).put("task", "transcribe")
        language.code?.let { body.put("language", it) }
        val reply = call("run/${Model.CF_DIRECT.id}", inlineAudio(body.toString(), wav))
        return reply.getJSONObject("result").checkedCloudflare().opt("text") as? String ?: invalidCloudflare()
    }
}
