package app.sesle

import app.sesle.speech.SpokenLanguage
import app.sesle.speech.Transcript
import org.json.JSONArray
import org.json.JSONObject

private val invisible = Regex("""[\p{Cf}\p{Cc}]""")
private const val DOTLESS = '\u0131'
private const val DOTTED_CAPITAL = '\u0130'
private const val DOT_ABOVE = '\u0307'

/**
 * Keep ASCII I undecided in mixed speech. JVM and ICU disagree on case-insensitive
 * regex matching for these letters. Normalize the spelling first and match literally.
 * offsets[n] is the source UTF-16 position after n normalized units.
 */
private fun String.fold(offsets: IntArray? = null): String = buildString(length) {
    var source = 0
    while (source < this@fold.length) {
        val c = this@fold[source++]
        when {
            c.isWhitespace() || c == '\u0085' -> if (lastOrNull() != ' ') append(' ')
            (c == 'I' || c == 'i' || c == DOTTED_CAPITAL) && this@fold.getOrNull(source) == DOT_ABOVE -> {
                append('i')
                source++
            }
            c == 'I' || c == DOTLESS -> append(c)
            c == DOTTED_CAPITAL -> append('i')
            else -> append(c.uppercaseChar().lowercaseChar())
        }
        if (offsets != null) offsets[length] = source
    }
}

private fun String.key() = fold().trim()
private fun String.bucket() = replace('I', 'i').replace(DOTLESS, 'i')

// Resolve ASCII I only after a following combining dot has had a chance to consume it.
private fun String.spoken(language: SpokenLanguage, offsets: IntArray? = null) =
    fold(offsets).let { if (language == SpokenLanguage.TURKISH) it.replace('I', DOTLESS) else it }

private fun String.matchesAt(index: Int, key: String): Boolean {
    for (i in key.indices) {
        val a = this[index + i]
        val b = key[i]
        if (a == b || (a == 'I' && (b == 'i' || b == DOTLESS)) ||
            (b == 'I' && (a == 'i' || a == DOTLESS))) continue
        return false
    }
    return true
}

private fun String.hasKey(key: String) = (0..length - key.length).any { matchesAt(it, key) }

// Quote every literal run. Only these three fixed classes can match more than one letter.
private fun String.literalPattern(): String = buildString {
    var start = 0
    for ((index, c) in this@literalPattern.withIndex()) {
        val letters = when (c) {
            'i' -> "[iI]"
            DOTLESS -> "[I$DOTLESS]"
            'I' -> "[iI$DOTLESS]"
            else -> continue
        }
        if (start < index) append(Regex.escape(this@literalPattern.substring(start, index)))
        append(letters)
        start = index + 1
    }
    if (start < this@literalPattern.length) append(Regex.escape(this@literalPattern.substring(start)))
}

private val protectedText = Regex("""(?:https?://|www\.)[^ ]+|(?<![^ ])[^ ]+@[^ ]+""")

/** A dictionary entry fixes its own case, and optionally one recurring misspelling. */
internal data class Phrase(val trigger: String, val value: String, val snippet: Boolean) {
    init {
        require(trigger.isNotBlank() && trigger.length <= 60 && !invisible.containsMatchIn(trigger))
        require(trigger.any(Char::isLetterOrDigit) && value.isNotBlank())
        require(if (snippet) value.length <= 4000 else
            value.length <= 60 && value.any(Char::isLetterOrDigit) && !invisible.containsMatchIn(value))
    }

    // Prefer an explicit spelling over the same word written in ambiguous capitals.
    // A mapping such as "pin" -> "PIN" must not claim the dotless spelling too.
    val forms = if (snippet) listOf(trigger.key()) else {
        val keys = listOf(trigger.key(), value.key()).distinct()
        keys.filterNot { key -> 'I' in key && keys.any { other ->
            'I' !in other && other.length == key.length && other.matchesAt(0, key)
        } }
    }
}

internal class DuplicatePhrase : Exception()
internal class LexiconFull : Exception()

// Older saves kept the combining dot as a separate unit. Preserve those distinct
// entries on read, but never accept a pair that already collided in that format.
private val oldSpacing = Regex("""[\s\p{Z}]+""")
private fun Phrase.oldKeys() = (if (snippet) listOf(trigger) else listOf(trigger, value)).map { raw ->
    oldSpacing.replace(raw.trim(), " ").map { it.uppercaseChar().lowercaseChar() }.joinToString("")
}

internal class Lexicon private constructor(val phrases: List<Phrase>, allowLegacy: Boolean) {
    constructor(phrases: List<Phrase> = emptyList()) : this(phrases, false)
    override fun equals(other: Any?) = other is Lexicon && phrases == other.phrases
    override fun hashCode() = phrases.hashCode()

    private data class Form(val key: String, val entry: Phrase)

    private fun Map<String, List<Form>>.conflicts(entry: Phrase, before: Phrase? = null) = entry.forms.any { key ->
        before?.forms?.contains(key) != true && get(key.bucket())?.any {
            it.entry != before && key.matchesAt(0, it.key)
        } == true
    }

    private val legacy = mutableSetOf<Phrase>()
    private val forms = buildMap<String, MutableList<Form>> {
        val old = mutableMapOf<Phrase, List<String>>()
        fun keys(item: Phrase) = old.getOrPut(item) { item.oldKeys() }
        for (entry in phrases) {
            for (key in entry.forms) for (other in get(key.bucket()).orEmpty()) {
                if (!key.matchesAt(0, other.key)) continue
                if (!allowLegacy || keys(entry).any { it in keys(other.entry) })
                    throw DuplicatePhrase()
                legacy.add(entry)
                legacy.add(other.entry)
            }
            for (key in entry.forms) getOrPut(key.bucket()) { mutableListOf() }.add(Form(key, entry))
        }
    }

    private fun resolve(key: String): Phrase? {
        val possible = forms[key.bucket()] ?: return null
        var match: Phrase? = null
        for (form in possible) if (key.matchesAt(0, form.key)) {
            if (match != null && match !== form.entry) return null
            match = form.entry
        }
        return match
    }

    private fun snippet(text: String): String? {
        val key = text.trim().trimEnd('.', '!', '?', '。', '！', '？').trimEnd()
        if (key.length > 60 || protectedText.containsMatchIn(key)) return null
        return resolve(key)?.takeIf { it.snippet }?.value
    }

    init {
        val snippets = phrases.count { it.snippet }
        if (snippets > 200 || phrases.size - snippets > 200) throw LexiconFull()
    }

    fun update(before: Phrase?, after: Phrase?): Lexicon {
        if (before != null) check(before in phrases)
        if (after != null && forms.conflicts(after, before)) throw DuplicatePhrase()
        return Lexicon(listOfNotNull(after) + phrases.filter { it != before }, allowLegacy = true)
    }

    fun merge(incoming: Lexicon): Pair<Lexicon, List<Phrase>> {
        val added = mutableListOf<Phrase>()
        var words = phrases.count { !it.snippet }
        var snippets = phrases.size - words
        for (item in incoming.phrases) {
            if (forms.conflicts(item)) continue
            if (item.snippet) { if (snippets >= 200) continue else snippets++ }
            else { if (words >= 200) continue else words++ }
            added.add(item)
        }
        // If an import is partial, never turn an ambiguous legacy entry into a winner.
        if (!added.containsAll(incoming.legacy)) added.removeAll(incoming.legacy)
        return Lexicon(added + phrases, allowLegacy = true) to added
    }

    fun search(snippets: Boolean, query: String): List<Phrase> {
        val key = query.key()
        return phrases.filter { item ->
            item.snippet == snippets && (item.forms.any { it.hasKey(key) } ||
                (snippets && item.value.fold().hasKey(key)))
        }
    }

    fun encode(): String = JSONObject().put("sesle", 1).put("phrases", JSONArray(phrases.map {
        JSONObject().put("trigger", it.trigger).put("value", it.value).put("snippet", it.snippet)
    })).toString()

    // No user-provided regular expressions. Match whole phrases, longest first, without
    // allowing replacements to trigger more replacements. Links and email stay untouched.
    private val pattern by lazy {
        val alternatives = phrases.flatMap { it.forms }.sortedByDescending { it.length }
            .joinToString("|") { it.literalPattern() }
        val word = """[\p{L}\p{M}\p{N}_]"""
        Regex("""(?<!$word)(?:$alternatives)(?!$word|['’]t(?!$word))""")
    }

    fun expand(text: String, language: SpokenLanguage = SpokenLanguage.AUTO): String {
        if (phrases.isEmpty()) return text
        val offsets = IntArray(text.length + 1)
        val folded = text.spoken(language, offsets)
        snippet(folded)?.let { return it }
        val result = StringBuilder()
        var offset = 0
        // A multiword trigger can begin *before* an email or URL. Mask the entire span
        // with a character forbidden in triggers, keeping all normalized indices intact.
        val searchable = protectedText.replace(folded) { "\u0000".repeat(it.value.length) }
        for (match in pattern.findAll(searchable)) {
            val phrase = resolve(match.value) ?: continue
            val start = offsets[match.range.first]
            var end = offsets[match.range.last + 1]
            if (start < offset) continue
            if (phrase.value.last() in ".!?。！？" && text.getOrNull(end) == '.') end++
            result.append(text, offset, start).append(phrase.value)
            // Bound accidental repetitions of a large snippet. Never return a truncated message.
            if (result.length > MAX_OUTPUT) return text
            offset = end
        }
        if (offset == 0 || result.length + text.length - offset > MAX_OUTPUT) return text
        return result.append(text, offset, text.length).toString()
    }

    fun applyTo(result: Transcript, language: SpokenLanguage = SpokenLanguage.AUTO): Transcript {
        if (phrases.isEmpty() || result.rawFallback) return result
        val raw = result.original ?: result.text
        val final = snippet(raw.spoken(language)) ?: expand(result.text, language)
        return result.copy(text = final, original = raw.takeIf { it != final })
    }

    companion object {
        private const val MAX_OUTPUT = 32_768
        fun decode(text: String?): Lexicon {
            if (text == null) return Lexicon()
            val doc = JSONObject(text)
            require(doc.getInt("sesle") == 1)
            val entries = doc.getJSONArray("phrases")
            require(entries.length() <= 400)
            return Lexicon(List(entries.length()) {
                val entry = entries.getJSONObject(it)
                Phrase(entry.getString("trigger").trim(), entry.getString("value").trim(), entry.getBoolean("snippet"))
            }, allowLegacy = true)
        }
    }
}
