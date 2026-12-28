package app.sesle

import android.content.Context
import app.sesle.speech.SpeechIssue
import app.sesle.speech.safeError

internal class RecordingError(val label: Int) : Exception()

/** Only local resources and bounded numeric hints reach the user. */
internal fun Context.errorLabel(error: Exception): String {
    if (error is RecordingError) return getString(error.label)
    val failure = safeError(error)
    failure.retrySeconds?.takeIf { it in 1..3600 }?.let { return getString(R.string.err_retry, it) }
    failure.statusCode?.takeIf { it in 100..599 }?.let { return getString(R.string.err_http, it) }
    return getString(when (failure.issue) {
        SpeechIssue.TIMEOUT -> R.string.err_timeout
        SpeechIssue.NETWORK -> R.string.err_network
        SpeechIssue.INVALID_RESPONSE -> R.string.err_invalid_response
        SpeechIssue.UNKNOWN -> R.string.err_unknown
        SpeechIssue.REJECTED -> R.string.err_rejected
        SpeechIssue.CLOUDFLARE_KEY -> R.string.cf_error
        SpeechIssue.WORKER_KEY -> R.string.err_worker_key
        SpeechIssue.ANTHROPIC_KEY -> R.string.err_anthropic_key
        SpeechIssue.GROQ_KEY -> R.string.err_groq_key
        SpeechIssue.OPENROUTER_KEY -> R.string.err_openrouter_key
        SpeechIssue.OPENAI_KEY -> R.string.err_openai_key
        SpeechIssue.GEMINI_KEY -> R.string.err_gemini_key
        SpeechIssue.GEMINI_AUTH -> R.string.err_gemini_auth
        SpeechIssue.CREDIT -> R.string.err_credit
        SpeechIssue.NO_ACCESS -> R.string.err_no_access
        SpeechIssue.WORKER_ADDRESS -> R.string.err_worker_address
        SpeechIssue.MODEL_UNAVAILABLE -> R.string.err_model_unavailable
        SpeechIssue.TOO_LARGE -> R.string.err_too_large
        SpeechIssue.RATE_LIMIT -> R.string.err_rate_limit
        SpeechIssue.WORKER_SETUP -> R.string.err_worker_setup
        SpeechIssue.BUSY -> R.string.err_busy
        SpeechIssue.REDIRECT -> R.string.err_redirect
        SpeechIssue.SERVER -> R.string.err_server
        SpeechIssue.NO_SPEECH -> R.string.err_no_speech
        SpeechIssue.INCOMPLETE -> R.string.err_incomplete
        SpeechIssue.LIVE_CONNECTION -> R.string.err_live_connection
        SpeechIssue.LIVE_ACCESS -> R.string.err_live_access
        SpeechIssue.LIVE_QUOTA -> R.string.err_live_quota
        SpeechIssue.LIVE_LIMIT -> R.string.err_live_limit
        SpeechIssue.LIVE_SETTINGS -> R.string.err_live_settings
        SpeechIssue.LIVE_EXPIRED -> R.string.err_live_expired
    })
}
