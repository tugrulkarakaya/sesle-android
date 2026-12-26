package app.sesle.speech

/** Conservative backstop for the text editor. Never sends audio or text to an extra service. */
internal object EditGuard {
    private val numbers = Regex("""[+−-]?\d+(?:[.,:/]\d+)*|[£€₺$%]""")
    private val clockSuffix = Regex("""(?<=\d)\h*([ap])\.?m\.?(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val tokens = Regex("""[\p{L}\p{M}\p{N}]+(?:'[\p{L}]+)?""")
    private val fillers = Regex("e{3,}|${dotlessI}{2,}|u+m{2,}|u+h+")
    private val examples = SpeechExamples.extra
    private val localized = examples?.run {
        (qualifiers + alternatives + hours + amounts).flatMap { it.split(' ') }.toSet()
    }.orEmpty()
    private val protected = Regex(
        "no|not|never|cannot|.*n't|maybe|perhaps|" +
            "pardon|or|possibly|very|really|" +
            "nicht|kein(?:e|en|em|er|es)?|niemals|non|pas|jamais|nunca|não|sin|senza|niet|geen|nooit|" +
            "не|нет|никогда|لا|لن|لم|ليس|नहीं|मत|안|못|.*(?:ない|ません)|" +
            "zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|" +
            "sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred|thousand|million|" +
            // Negative verb suffixes, including future forms with a softened final consonant.
            ".*m([iu${dotlessI}ü]yor|[ae]y[ae]c[ae]\\p{L}|ad${dotlessI}|edi|[ae][zm]).*"
    )

    private fun words(text: String) = tokens.findAll(text.lowercase().replace('’', '\'')
        .replace("i\u0307", "i")).map { it.value }.filterNot(fillers::matches).toList()
    private fun figures(text: String) = numbers.findAll(text).map { it.value }.toList()

    private fun meridiems(text: String) = clockSuffix.findAll(text).map { it.groupValues[1].lowercase() }.toList()

    private fun protectedWord(word: String) = word in localized || protected.matches(word) ||
        examples?.qualifiers?.firstOrNull()?.let { word.startsWith(it) } == true

    fun canDropRestart(fragment: String) = words(fragment).none(::protectedWord)

    fun accepts(raw: String, clean: String): Boolean {
        if (figures(raw) != figures(clean) || meridiems(raw) != meridiems(clean) ||
            StyleRules.literals(raw) != StyleRules.literals(clean)) return false
        val before = words(raw)
        val after = words(clean)
        if (before.filter(::protectedWord) != after.filter(::protectedWord)) return false
        val a = before.joinToString("")
        val b = after.joinToString("")
        if (a == b) return true
        // Compare letters after ignoring whitespace, punctuation and hesitation sounds.
        val limit = (a.length / 4).coerceIn(2, 64)
        if (a.length < 5 || b.isEmpty() || kotlin.math.abs(a.length - b.length) > limit) return false
        // Banded edit distance keeps long notes bounded even with one correction per sentence.
        var previous = IntArray(b.length + 1) { it }
        var next = IntArray(b.length + 1)
        for (i in 1..a.length) {
            val from = maxOf(1, i - limit)
            val to = minOf(b.length, i + limit)
            next[from - 1] = if (from == 1) i else limit + 1
            var best = next[from - 1]
            for (j in from..to) {
                next[j] = minOf(previous[j] + 1, next[j - 1] + 1,
                    previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                best = minOf(best, next[j])
            }
            if (best > limit) return false
            if (to < b.length) next[to + 1] = limit + 1
            val swap = previous
            previous = next
            next = swap
        }
        return previous.last() <= limit
    }
}
