package app.sesle.speech

/** High-confidence edits supported by the source itself, independent of the model's answer. */
internal object SpokenCleanup {
    private fun pattern(source: String) = Regex(source, RegexOption.IGNORE_CASE)
    private val examples = SpeechExamples.extra
    private val pronouns = variants("i|we|ich|wir|je|nous|yo|nosotros|eu|nós|io|noi|ik|я|мы|मैं|أنا", examples?.pronouns)
    private val filler = pattern(
        """(?<!\S)(?:e{3,}|${dotlessI}{2,}|uh+|uhm+|umm+|um(?=,)|erm+|ähm+|euh+|ehm+|嗯+|えーと)[,،，]?(?:\h+|$)"""
    )
    private val fragment = pattern("""(?<!\S)([\p{L}]{1,4})-\h*(?=\1[\p{L}-])""")
    private val restart = pattern(
        """(?<!\S)((?:$pronouns)(?:\h+[\p{L}]{2,16}){0,2})(?:,|…|\.{3}|\h*[-–—])?\h+(?=\1(?:\s|[,.!?]|$))"""
    )

    // Only a complete replacement is actionable. A lone "actually", "no" or "maybe" isn't.
    private val cue = variants("pardon|sorry|i mean|scratch that|correction|no wait|wait no|perdón|mejor dicho|je corrige|ich meine|scusa|anzi|desculpa|точнее", examples?.cues)
    private const val SEP = """(?:\h*[,،–—-]\h*|\h+)"""
    private val timePrefix = variants("at|a las|à|um|alle|às|om", examples?.let { listOf(it.time) })
    private val prefix = """(?:(?:$timePrefix)\h+)?"""
    private const val HOUR = """(?:[01]?\d|2[0-3])(?:[:.][0-5]\d)?(?:['’](?:te|ta|de|da)|\h*(?:am|pm))?"""
    private val spokenHour = variants("one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve", examples?.hours)
    private val weekdays = variants("monday|tuesday|wednesday|thursday|friday|saturday|sunday|lunes|martes|miércoles|jueves|viernes|sábado|domingo|lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche|montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag", examples?.weekdays)
    private val correction = pattern(
        """(?<!\S)($prefix)($HOUR|$spokenHour|$weekdays)$SEP(?:$cue)$SEP($prefix)($HOUR|$spokenHour|$weekdays)(?=[,.!?]?(?:\s|$))"""
    )
    private val weekday = pattern(weekdays)
    private val meridiem = pattern("""(?:am|pm)$""")
    private val alternative = pattern(variants(
        """or|and|to|oder|ou|o|maybe|perhaps|not|no|pardon|euros?|dollars?|pounds?|lira|tl|usd|eur|people|kg|percent|\d+""",
        examples?.run { alternatives + qualifiers + units }
    ))
    private val neighbor = variants("""[\p{L}\d]+""", examples?.alternatives?.filter { ' ' in it })
    private val previous = pattern("""(?:^|\s)($neighbor)[, ]*$""")
    private val following = pattern("""^[, ]*($neighbor)""")

    private fun correct(text: String): String = correction.replace(text) { match ->
        val (prefix, old, repeatedPrefix, replacement) = match.destructured
        val before = text.substring(maxOf(0, match.range.first - 32), match.range.first)
        val end = match.range.last + 1
        val after = text.substring(end, minOf(end + 32, text.length))
        val neighbors = listOfNotNull(previous.find(before), following.find(after))
        val safe = when {
            neighbors.any { alternative.matches(it.groupValues[1]) } -> false
            weekday.matches(old) || weekday.matches(replacement) ->
                weekday.matches(old) && weekday.matches(replacement)
            old.first().isDigit() != replacement.first().isDigit() -> false
            (old.contains('.') || replacement.contains('.')) && !prefix.trim().equals(examples?.time, true) -> false
            old.contains(':') != replacement.contains(':') || old.contains('.') != replacement.contains('.') -> false
            meridiem.containsMatchIn(old) != meridiem.containsMatchIn(replacement) -> false
            // Plain numbers can refer to prices, document numbers, dates or quantities.
            else -> prefix.isNotEmpty() || old.contains(':') || meridiem.containsMatchIn(old)
        }
        if (!safe) return@replace match.value
        val corrected = repeatedPrefix.ifEmpty { prefix } + replacement
        if (match.range.first == 0 && match.value.first().isUpperCase())
            corrected.replaceFirstChar { it.uppercaseChar() } else corrected
    }

    // Sequence and position matter. "My first job" and unordered numbers are ordinary prose.
    private val ordinals = listOf(
        "first second third fourth fifth",
        "firstly secondly thirdly fourthly fifthly",
        "primero segundo tercero cuarto quinto",
        "premièrement deuxièmement troisièmement quatrièmement cinquièmement",
        "erstens zweitens drittens viertens fünftens",
        "primo secondo terzo quarto quinto",
        "ten_eerste ten_tweede ten_derde",
        "во-первых во-вторых в-третьих",
        "أولاً ثانياً ثالثاً"
    ).map { line -> line.split(' ').map { it.replace('_', ' ') } } + listOfNotNull(examples?.ordinals)
    private val ordinal = pattern("""(?<!\S)(${ordinals.flatten().distinct().joinToString("|", transform = Regex::escape)})[,،.:]?\s+""")
    private val paragraphCue = variants(
        "new paragraph|nouveau paragraphe|neuer absatz|nuevo párrafo|novo parágrafo|nuovo paragrafo",
        examples?.let { listOf(it.paragraph) }
    )
    private val paragraph = pattern(
        """(?<=[.!?])\h+(?:$paragraphCue)\.\h+(?=\p{L})"""
    )

    private fun list(text: String): String {
        val markers = ordinal.findAll(text).take(6).toList()
        if (markers.size !in 2..5) return text
        val heading = text.substring(0, markers.first().range.first).trimEnd()
        if (heading.isNotEmpty() && !heading.endsWith(':')) return text
        val labels = markers.map { it.groupValues[1].lowercase().replace("i\u0307", "i") }
        if (ordinals.none { it.take(labels.size) == labels }) return text
        if (heading.isEmpty() && markers.size == 2 && markers.any { it.value.trimEnd().last().isLetter() }) return text
        val items = markers.mapIndexed { index, marker ->
            val until = markers.getOrNull(index + 1)?.range?.first ?: text.length
            if (until <= marker.range.last + 1) return text
            val item = text.substring(marker.range.last + 1, until).trim().trimEnd(',', ';', '،')
            if (item.isBlank()) return text
            "${index + 1}. $item"
        }
        return (if (heading.isEmpty()) "" else "$heading\n") + items.joinToString("\n")
    }

    fun prepare(raw: String): String {
        var text = filler.replace(raw, "")
        repeat(3) {
            text = fragment.replace(text) { if (EditGuard.canDropRestart(it.groupValues[1])) "" else it.value }
        }
        text = restart.replace(text) {
            if (EditGuard.canDropRestart(it.groupValues[1])) "" else it.value
        }.trim()
        text = list(paragraph.replace(correct(text), "\n\n"))
        return if (text.isBlank() || StyleRules.literals(raw) != StyleRules.literals(text)) raw else text
    }
}
