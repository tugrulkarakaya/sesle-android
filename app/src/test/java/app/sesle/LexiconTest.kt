package app.sesle

import app.sesle.speech.Transcript
import org.junit.Assert.*
import org.junit.Test

class LexiconTest {
    private val groq = Phrase("grok", "Groq", false)
    private val short = Phrase("my name", "Alex", true)
    private val long = Phrase("my name and role", "Alex\nAndroid developer", true)
    private val book = Lexicon(listOf(short, long, groq))

    @Test fun longestWholePhraseKeepsSpellingAndWhitespace() {
        assertEquals("Groq for Groq, not grokland.", book.expand("grok for GROQ, not grokland."))
        assertEquals("Alex\nAndroid developer", book.expand("My name and role."))
        assertEquals("Hi Alex\nAndroid developer, Alex!", book.expand("Hi my name   and role, MY NAME!"))
        assertEquals("Renée’s name", Lexicon(listOf(Phrase("renée", "Renée", false))).expand("RENÉE’s name"))
        assertEquals("東京", Lexicon(listOf(Phrase("とうきょう", "東京", false))).expand("とうきょう"))
    }

    @Test fun literalContentNoRecursionOrLinkDamage() {
        val snippet = Phrase("sign here", "my name · $1 \\grok!", true)
        val extra = book.update(null, snippet).update(null, Phrase("don", "Dawn", false))
        assertEquals("my name · $1 \\grok!", extra.expand("Sign here."))
        assertEquals("Don’t call Dawn.", extra.expand("Don’t call don."))
        val protectedText = "https://grok.example/grok grok@example.org hello_grok"
        assertEquals(protectedText, extra.expand(protectedText))
        val repeat = Phrase("fill", "a".repeat(4000), true)
        val speech = "fill ".repeat(10)
        assertEquals(speech, Lexicon(listOf(repeat)).expand(speech))
    }

    @Test fun preservesOriginalAndDoesNotAlterARejectedResult() {
        val current = Transcript("Grok.", original = "grok")
        assertEquals(Transcript("Groq.", original = "grok"), book.applyTo(current))
        val fallback = Transcript("Grok.", rawFallback = true)
        assertSame(fallback, book.applyTo(fallback))
        assertEquals(Transcript("Alex", original = "my name"), book.applyTo(Transcript("my name")))
    }

    @Test fun transferRejectsInvalidEntriesAndSkipsConflicts() {
        assertEquals(book, Lexicon.decode(book.encode()))
        assertThrows(IllegalArgumentException::class.java) { Lexicon.decode("""{"sesle":2,"phrases":[]}""") }
        assertThrows(IllegalArgumentException::class.java) { Phrase("  ", "text", true) }
        assertThrows(IllegalArgumentException::class.java) { Phrase("test", "a".repeat(4001), true) }
        assertThrows(DuplicatePhrase::class.java) { book.update(null, Phrase("GROQ", "test", true)) }
        assertThrows(DuplicatePhrase::class.java) { book.update(null, Phrase("my   NAME", "test", true)) }
        val other = Phrase("my work", "here", true)
        val (merged, added) = book.merge(Lexicon(listOf(other, groq, Phrase("MY NAME", "wrong", true))))
        assertEquals(listOf(other), added)
        assertEquals(book, merged.update(other, null))
        assertEquals(listOf(long), merged.search(true, "developer"))
        assertEquals(listOf(groq), merged.search(false, "GROQ"))
        assertEquals("Alex", merged.expand("My name."))
    }

    @Test fun dictionaryAndSnippetLimitsAreIndependent() {
        val max = Lexicon(List(200) { Phrase("word $it", "Term $it", false) } +
            List(200) { Phrase("snippet $it", "word $it", true) })
        assertEquals("Term 177 word 199", max.expand("WORD 177 snippet 199"))
        assertThrows(LexiconFull::class.java) { max.update(null, short) }
        assertEquals(emptyList<Phrase>(), max.merge(book).second)
    }
}
