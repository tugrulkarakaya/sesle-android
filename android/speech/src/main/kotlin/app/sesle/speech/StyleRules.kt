package app.sesle.speech

import java.util.Locale

internal val dotlessI = "I".lowercase(Locale.forLanguageTag("tr"))

/** Each style changes presentation only. Package names stay on the device. */
internal object StyleRules {
    fun instructions(style: Style) = when (style) {
        Style.FORMAL -> "Capitalize sentences and use complete, natural punctuation."
        Style.CASUAL -> "Capitalize sentences and use light punctuation. Skip the final period, keeping question marks."
        Style.EXCITED -> "Capitalize sentences. End statements with one exclamation mark. Keep question marks."
        Style.VERY_CASUAL -> "Use lowercase and remove sentence punctuation. Keep apostrophes inside words."
    }

    private val listNumber = Regex("""\d{1,2}\.""")
    private val chunks = Regex("""`[^`\n]+`|\S+""")
    private val domain = Regex("""[\p{L}\d-][\p{L}\d.-]*\.[\p{L}]{2,}(?:[/?#].*)?""")
    private const val PUNCTUATION = ".,;:!?…‘’“”«»\"'()[]{}"
    private const val END = ".!…"

    // Preserve case-sensitive addresses, paths, mentions and code, including inside quotes.
    private fun literal(value: String): String? {
        val core = value.trim { it in PUNCTUATION }
        return core.takeIf {
            it.contains("://") || it.contains('@') || it.startsWith('#') ||
                it.startsWith('`') || it.endsWith("++") || it.endsWith('#') || domain.matches(it)
        }
    }

    fun literals(text: String) = chunks.findAll(text).mapNotNull { literal(it.value) }.toList()

    fun render(text: String, style: Style): String {
        if (style == Style.FORMAL) return text
        if (style == Style.VERY_CASUAL) return chunks.replace(text) {
            if (listNumber.matches(it.value) && (it.range.first == 0 || text[it.range.first - 1] == '\n')) it.value
            else literal(it.value) ?: relaxed(it.value)
        }.trim()
        val first = chunks.find(text)?.value ?: return text
        val initial = if (literal(first) == null) text.replaceFirstChar { it.uppercaseChar() } else text
        if (style == Style.CASUAL) return chunks.replace(initial) {
            if (literal(it.value) == null) it.value.removeSuffix(",") else it.value
        }.trimEnd { it in END }
        val last = chunks.findAll(initial).last().value
        val base = initial.trimEnd { it in END }
        // A question must not turn into an assertion. Don't append punctuation to a link.
        if (literal(last) != null || base.lastOrNull()?.isLetterOrDigit() != true) return initial
        return "$base!"
    }

    private val accents by lazy {
        val words = SpeechExamples.extra?.run { weekdays + qualifiers + hours + amounts + cues }.orEmpty()
        words.joinToString("").filter { it.code > 127 && it.isLetter() }.toSet()
    }

    private fun relaxed(word: String) = buildString {
        val turkish = word.any { it.lowercaseChar() in accents }
        for ((index, ch) in word.withIndex()) {
            val left = word.getOrNull(index - 1)
            val right = word.getOrNull(index + 1)
            when {
                ch == 'I' && turkish -> append(dotlessI)
                ch !in PUNCTUATION -> append(ch.lowercaseChar())
                ch in ".,:" && left?.isDigit() == true && right?.isDigit() == true -> append(ch)
                ch in "'’" && left?.isLetterOrDigit() == true && right?.isLetter() == true -> append(ch)
                // Never join two words that were separated by punctuation alone.
                isNotEmpty() && last() != ' ' && right?.isLetterOrDigit() == true -> append(' ')
            }
        }
    }
}
