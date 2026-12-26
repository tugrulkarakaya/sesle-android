package app.sesle

import app.sesle.speech.SpokenLanguage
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

    @Test fun dottedSpellingsMatchInsideSentencesAndAsWholeSnippets() {
        val entry = Phrase("\u0130nfo card", "Alex\nSupport", true)
        val items = Lexicon.decode(Lexicon(listOf(entry)).encode())
        for (spelling in listOf("info", "INFO", "\u0130nfo", "I\u0307nfo", "i\u0307nfo")) {
            assertEquals(entry.value, items.expand("$spelling   card!"))
            assertEquals("Use Alex\nSupport now", items.expand("Use $spelling\u00a0card now"))
            assertEquals(listOf(entry), items.search(true, "$spelling card"))
            assertEquals(entry.value, items.applyTo(Transcript("edited", original = "$spelling card.")).text)
        }
        assertEquals("\u0131nfo card", items.expand("\u0131nfo card"))
    }

    @Test fun dotlessPairsStayDistinctAndAmbiguousUppercaseDoesNotGuess() {
        val dotted = Phrase("pin", "PIN", false)
        val dotless = Phrase("p\u0131n", "Code", true)
        for (order in listOf(listOf(dotted, dotless), listOf(dotless, dotted))) {
            val entries = Lexicon.decode(Lexicon(order).encode())
            assertEquals("PIN PIN Code", entries.expand("pin p\u0130n p\u0131n"))
            assertEquals("PIn.", entries.expand("PIn."))
            assertEquals("Try PIn here", entries.expand("Try PIn here"))
            assertEquals("Code", entries.expand("P\u0131N."))
            assertTrue(entries.search(true, "pin").isEmpty())
            assertTrue(entries.search(false, "p\u0131n").isEmpty())
        }
        val only = Lexicon(listOf(dotless))
        assertEquals("Code", only.expand("PIN!"))
        assertEquals("Use Code", only.expand("Use PIN"))
        assertEquals("Use pin", only.expand("Use pin"))
        assertEquals(listOf(dotless), only.search(true, "PIN"))
        assertEquals("p\u0131n", Lexicon(listOf(dotted)).expand("p\u0131n"))
    }

    @Test fun explicitTurkishResolvesCapitalIInTranscriptsAndLocalPreviews() {
        val language = SpokenLanguage.TURKISH
        val dotted = Phrase("pin", "Tag", true)
        val dotless = Phrase("p\u0131n", "Code", true)
        val entries = Lexicon(listOf(dotted, dotless))
        assertEquals("PIN.", entries.expand("PIN.", SpokenLanguage.AUTO))
        assertEquals("Code", entries.expand("PIN.", language))
        assertEquals("Tag", entries.expand("PI\u0307N.", language))
        assertEquals("Try Code and Tag", entries.expand("Try PIN and P\u0130N", language))
        assertEquals(Transcript("Code", original = "PIN!"),
            entries.applyTo(Transcript("Edited.", original = "PIN!"), language))
        assertEquals("Try Code.", entries.applyTo(Transcript("Try PIN."), language).text)
        assertEquals("PIN", Lexicon(listOf(dotted)).expand("PIN", language))
        assertEquals("Tag", Lexicon(listOf(dotted)).expand("PIN", SpokenLanguage.ENGLISH))
    }

    @Test fun oldDecomposedSpellingsRemainEditableWithoutPickingAWinner() {
        val plain = Phrase("sign", "First", true)
        val marked = Phrase("si\u0307gn", "Second", true)
        assertThrows(DuplicatePhrase::class.java) { Lexicon(listOf(plain, marked)) }
        fun encoded(second: String) = """{"sesle":1,"phrases":[
            {"trigger":"sign","value":"First","snippet":true},
            {"trigger":"$second","value":"Second","snippet":true}]}"""
        assertThrows(DuplicatePhrase::class.java) { Lexicon.decode(encoded("SIGN")) }
        val legacy = Lexicon.decode(encoded(marked.trigger))
        assertEquals(listOf(plain, marked), legacy.search(true, "sign"))
        assertEquals(legacy, Lexicon.decode(legacy.encode()))
        assertEquals(legacy, Lexicon().merge(legacy).first)
        val nearlyFull = Lexicon(List(199) { Phrase("entry $it", "Value", true) })
        assertEquals(nearlyFull, nearlyFull.merge(legacy).first)
        assertEquals("sign", legacy.expand("sign"))
        assertEquals("Use si\u0307gn or sign", legacy.expand("Use si\u0307gn or sign"))
        assertThrows(DuplicatePhrase::class.java) { legacy.update(null, Phrase("s\u0130gn", "Third", true)) }
        val changed = marked.copy(value = "Updated")
        val updated = legacy.update(marked, changed).update(null, short)
        assertEquals("sign Alex", updated.expand("sign my name"))
        assertEquals("Updated", updated.update(plain, null).expand("sign"))
        assertEquals("First Updated", updated.update(changed, changed.copy(trigger = "here")).expand("sign here"))
    }

    @Test fun importsUseTheSameCollisionRulesAsEditingAndSearch() {
        val sign = Phrase("sign here", "Name", true)
        val alternative = Phrase("s\u0131gn here", "Team", true)
        val entries = Lexicon(listOf(sign))
        for (trigger in listOf("SIGN HERE", "sI\u0307gn here", "S\u0130GN\u2003HERE")) {
            val clash = Phrase(trigger, "Other", true)
            assertThrows(DuplicatePhrase::class.java) { entries.update(null, clash) }
            assertEquals(emptyList<Phrase>(), entries.merge(Lexicon(listOf(clash))).second)
        }
        val (merged, added) = entries.merge(Lexicon(listOf(alternative)))
        assertEquals(listOf(alternative), added)
        assertEquals(listOf(sign), merged.search(true, "s\u0130gn  here"))
        assertEquals(listOf(alternative), merged.search(true, "s\u0131gn"))
        assertEquals("SIGN HERE", merged.expand("SIGN HERE"))
        assertEquals("Name", entries.expand("SIGN HERE"))
    }

    @Test fun multipleDotlessLettersAndEmbeddedMixedSpellings() {
        val item = Phrase("l\u0131m\u0131t", "Bound", true)
        val entries = Lexicon(listOf(item, Phrase("limit", "Cap", true)))
        assertEquals("Bound Cap LIMIT", entries.expand("l\u0131mIt limIt LIMIT"))
        assertEquals("Bound", Lexicon(listOf(item)).expand("LIMIT"))
        assertEquals("l\u0131mit", entries.expand("l\u0131mit"))
    }

    @Test fun sourceOffsetsAndProtectedSpansSurviveNormalization() {
        val entries = Lexicon(listOf(
            Phrase("sign here", "Alex", true), Phrase("pin", "Tag", true), Phrase("send pin", "Action", true)
        ))
        val lead = "\uD83D\uDE00  I\u0307tem:\n  "
        val protected = "HTTPS://P\u0130N.example/pin  www.pin.test \tsend pin@example.org"
        assertEquals("${lead}Alex\t $protected\nTag!",
            entries.expand("${lead}sI\u0307gn  \there\t $protected\npi\u0307n!"))
        assertEquals("Alex", entries.expand("sI\u0307gn\u2003 here."))
        assertEquals("sign here@example.org", entries.expand("sign here@example.org"))
        assertEquals("pin\u0301 pin_code", entries.expand("pin\u0301 pin_code"))
    }
}
