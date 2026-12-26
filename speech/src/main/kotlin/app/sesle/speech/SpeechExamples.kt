package app.sesle.speech

/** Extra localized UI examples and calendar words supplied by the Android host before first use. */
data class SpeechExamples(
    val time: String,
    val cues: List<String>,
    val alternatives: List<String>,
    val units: List<String>,
    val qualifiers: List<String>,
    val pronouns: List<String>,
    val ordinals: List<String>,
    val paragraph: String,
    val hours: List<String>,
    val amounts: List<String>,
    val weekdays: List<String>
) {
    companion object {
        // Defer locale work to the first editing request on the speech thread.
        var load: (() -> SpeechExamples)? = null
        internal val extra by lazy { load?.invoke() }
    }
}

internal fun variants(original: String, words: List<String>?): String =
    (words.orEmpty().filter(String::isNotBlank).sortedByDescending(String::length).map(Regex::escape) +
        original).joinToString("|")
