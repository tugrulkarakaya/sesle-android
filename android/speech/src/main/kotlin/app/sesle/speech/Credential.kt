package app.sesle.speech

private val groqKey = Regex("gsk_[A-Za-z0-9_.-]{8,508}")
private val openAIKey = Regex("sk-[A-Za-z0-9_.-]{12,509}")
private val anthropicKey = Regex("sk-ant-[A-Za-z0-9_.-]{12,505}")
private val googleKey = Regex("[!-~]{12,1024}")
private val workerKey = Regex("[!-~]{32,512}")

/** Check new and previously stored keys locally before connecting to either service. */
internal fun Provider.checkKey(key: String) {
    val other = key.startsWith("gsk_") || key.startsWith("sk_") || key.startsWith("sk-")
    when (this) {
        Provider.GROQ -> if (!groqKey.matches(key)) throw UserError(SpeechIssue.GROQ_KEY)
        Provider.OPENROUTER -> if (!validRouterKey(key)) throw UserError(SpeechIssue.OPENROUTER_KEY)
        Provider.OPENAI -> if (!openAIKey.matches(key) || key.startsWith("sk-or-") || key.startsWith("sk-ant-")) {
            throw UserError(SpeechIssue.OPENAI_KEY)
        }
        Provider.ANTHROPIC -> if (!anthropicKey.matches(key)) throw UserError(SpeechIssue.ANTHROPIC_KEY)
        // Google auth keys may include dots and may lack the legacy AIza prefix.
        Provider.GEMINI -> if (other || !googleKey.matches(key)) throw UserError(SpeechIssue.GEMINI_KEY)
        Provider.CLOUDFLARE -> CloudflareCredential.validate(key)
        Provider.WORKER -> if (other || key.startsWith("AIza") || key.startsWith("AQ.") || !workerKey.matches(key)) {
            throw UserError(SpeechIssue.WORKER_KEY)
        }
    }
}
