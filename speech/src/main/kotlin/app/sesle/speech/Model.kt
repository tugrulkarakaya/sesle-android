package app.sesle.speech

enum class Provider(val title: String, val keyUrl: String?) {
    GROQ("Groq", "https://console.groq.com/keys"),
    OPENAI("OpenAI", "https://platform.openai.com/api-keys"),
    GEMINI("Gemini", "https://aistudio.google.com/apikey"),
    WORKER("Cloudflare", null)
}

/** Names are persisted by the Android client. Never reassign an existing name to a new provider. */
enum class Model(val provider: Provider, val title: String, val id: String) {
    TURBO(Provider.GROQ, "Groq · Whisper Turbo", "whisper-large-v3-turbo"),
    FULL(Provider.GROQ, "Groq · Whisper V3", "whisper-large-v3"),
    OPENAI_FULL(Provider.OPENAI, "OpenAI · GPT Transcribe", "gpt-transcribe"),
    OPENAI_MINI(Provider.OPENAI, "OpenAI · GPT-4o Mini Transcribe", "gpt-4o-mini-transcribe"),
    GEMINI_LITE(Provider.GEMINI, "Gemini 3.5 Flash-Lite", "gemini-3.5-flash-lite"),
    GEMINI_FLASH(Provider.GEMINI, "Gemini 3.8 Flash", "gemini-3.8-flash"),
    EDGE_TURBO(Provider.WORKER, "Groq · Whisper Turbo", "whisper-large-v3-turbo"),
    EDGE_FULL(Provider.WORKER, "Groq · Whisper V3", "whisper-large-v3"),
    CF_TURBO(Provider.WORKER, "Workers AI · Whisper Turbo", "@cf/openai/whisper-large-v3-turbo"),
    SCRIBE(Provider.WORKER, "ElevenLabs · Scribe V3", "elevenlabs/scribe-v3"),
    LIVE(Provider.WORKER, "ElevenLabs · Scribe V3 Live", "scribe_v3_live");

    val worker get() = provider == Provider.WORKER
    val editor get() = when (provider) {
        Provider.OPENAI -> "gpt-6-luna"
        Provider.GEMINI -> id
        else -> "openai/gpt-oss-20b"
    }
}

enum class Style {
    FORMAL, CASUAL, EXCITED, VERY_CASUAL;
    companion object
}

fun validWorker(url: String) = Regex("""https://[a-z0-9-]+(?:\.[a-z0-9-]+)+""").matches(url)
