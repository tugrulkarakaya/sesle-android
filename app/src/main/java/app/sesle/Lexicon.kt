package app.sesle

import app.sesle.speech.Transcript
import org.json.JSONArray
import org.json.JSONObject

private val spacing = Regex("""[\s\p{Z}]+""")
private val invisible = Regex("""[\p{Cf}\p{Cc}]""")
private fun String.fold() = spacing.replace(trim(), " ").map { it.uppercaseChar().lowercaseChar() }.joinToString("")

/** A dictionary entry fixes its own case, and optionally one recurring misspelling. */
internal data class Phrase(val trigger: String, val value: String, val snippet: Boolean) {
    val forms = (if (snippet) listOf(trigger) else listOf(value, trigger)).distinctBy { it.fold() }

    init {
        require(trigger.isNotBlank() && trigger.length <= 60 && !invisible.containsMatchIn(trigger))
        require(trigger.any(Char::isLetterOrDigit) && value.isNotBlank())
        require(if (snippet) value.length <= 4000 else
            value.length <= 60 && value.any(Char::isLetterOrDigit) && !invisible.containsMatchIn(value))
    }
}

internal class DuplicatePhrase : Exception()
internal class LexiconFull : Exception()

internal data class Lexicon(val phrases: List<Phrase> = emptyList()) {
    private val forms = buildMap {
        for (entry in phrases) for (name in entry.forms) {
            if (put(name.fold(), entry) != null) throw DuplicatePhrase()
        }
    }

    init {
        val snippets = phrases.count { it.snippet }
        if (snippets > 200 || phrases.size - snippets > 200) throw LexiconFull()
    }

    fun update(before: Phrase?, after: Phrase?): Lexicon {
        if (before != null) check(before in phrases)
        return Lexicon(listOfNotNull(after) + phrases.filter { it != before })
    }

    fun merge(incoming: Lexicon): Pair<Lexicon, List<Phrase>> {
        val added = mutableListOf<Phrase>()
        var words = phrases.count { !it.snippet }
        var snippets = phrases.size - words
        for (item in incoming.phrases) {
            if (item.forms.any { it.fold() in forms }) continue
            if (item.snippet) { if (snippets >= 200) continue else snippets++ }
            else { if (words >= 200) continue else words++ }
            added.add(item)
        }
        return Lexicon(added + phrases) to added
    }

    fun search(snippets: Boolean, query: String) = phrases.filter {
        it.snippet == snippets && (it.trigger.contains(query.trim(), true) || it.value.contains(query.trim(), true))
    }

    fun encode(): String = JSONObject().put("sesle", 1).put("phrases", JSONArray(phrases.map {
        JSONObject().put("trigger", it.trigger).put("value", it.value).put("snippet", it.snippet)
    })).toString()

    // No user-provided regular expressions. Match whole phrases, longest first, without
    // allowing replacements to trigger more replacements. Links and email stay untouched.
    private val pattern by lazy {
        val alternatives = forms.keys.sortedByDescending { it.length }.joinToString("|") { key ->
            key.split(" ").joinToString("""[\s\p{Z}]+""") { Regex.escape(it) }
        }
        val word = """[\p{L}\p{M}\p{N}_]"""
        Regex("""(?:https?://|www\.)\S+|(?<!\S)\S+@\S+|(?<!$word)($alternatives)(?!$word|['’]t\b)""", RegexOption.IGNORE_CASE)
    }

    fun expand(text: String): String {
        if (phrases.isEmpty()) return text
        val spoken = text.trim().trimEnd('.', '!', '?', '。', '！', '？')
        forms[spoken.fold()]?.takeIf { it.snippet }?.let { return it.value }
        val result = StringBuilder()
        var offset = 0
        for (match in pattern.findAll(text)) {
            val trigger = match.groups[1]?.value ?: continue
            val phrase = forms[trigger.fold()] ?: continue
            val start = match.range.first
            var end = match.range.last + 1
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

    fun applyTo(result: Transcript): Transcript {
        if (phrases.isEmpty() || result.rawFallback) return result
        val raw = result.original ?: result.text
        val originalTrigger = raw.trim().trimEnd('.', '!', '?', '。', '！', '？').fold()
        val final = forms[originalTrigger]?.takeIf { it.snippet }?.value ?: expand(result.text)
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
            })
        }
    }
}
