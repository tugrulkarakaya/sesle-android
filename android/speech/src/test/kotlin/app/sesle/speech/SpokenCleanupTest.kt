package app.sesle.speech

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SpokenCleanupTest {
    private fun edit(raw: String, answer: String = raw, style: Style = Style.FORMAL): Transcript =
        object : SpeechProvider {
            override fun verify() {}
            override fun transcribe(wav: ByteArray, language: SpokenLanguage) = raw
            override fun revise(raw: String, instructions: String) = answer
        }.edit(raw, true, style) {}

    @Test fun onlyTheSourceCanAuthorizeTimeCorrections() {
        for ((raw, expected) in listOf(
            "Tomorrow at 13:00, sorry 14:30 we meet." to "Tomorrow at 14:30 we meet.",
            "At 13:00 pardon 14:30." to "At 14:30.",
            "At 3, correction 4." to "At 4.",
            "Meet at 3 pm, sorry, 4 pm." to "Meet at 4 pm.",
            "At 8:15, I mean at 8:45." to "At 8:45.",
            "Let's meet Monday, scratch that, Tuesday." to "Let's meet Tuesday.",
            "Lunes, perdón, martes." to "Martes.",
            "À 10:00, je corrige, 10:30." to "À 10:30."
        )) {
            assertEquals(raw, Transcript(expected, original = raw), edit(raw))
            assertEquals(raw, Transcript(expected, original = raw), edit(raw, expected))
        }
        val raw = "Meet at 3 pm, sorry, 4 pm."
        assertEquals(Transcript(raw), edit(raw, "Meet at 5 pm."))
        assertEquals(Transcript("Meet at 3 pm."), edit("Meet at 3 pm.", raw))
    }

    @Test fun ambiguousCorrectionsAndDeliberateRepetitionArePreserved() {
        for (raw in listOf(
            "Maybe at 13:00 or 14:00.", "At 13:00 sorry 14:00 or 15:00.",
            "10:00, pardon.", "10:00, pardon 10:30 or 11:00.", "At 13.00 sorry 14.30.",
            "£20, sorry £25.", "Invoice 12, correction 13.", "I mean, I don't know.",
            "Sehr wichtig um 10 Uhr.", "Very very good.", "No, no, no.", "I need…"
        )) assertEquals(raw, Transcript(raw), edit(raw))
        assertEquals("Meet at 4 PM.", edit("Meet at 4 PM.", "Meet at 4 AM.").text)
        assertEquals("Je ne peux pas venir.", edit("Je ne peux pas venir.", "Je ne peux venir.").text)
        assertEquals("Buy me three apples.", edit("Buy me three apples.", "Buy me two apples.").text)
        assertEquals("Das geht nicht.", edit("Das geht nicht.", "Das geht.").text)
    }

    @Test fun falseStartsAndFillerWithoutTranslation() {
        assertEquals("I need this.", edit("Um, I need, I need this.").text)
        assertEquals("I arrive tomorrow.", edit("Uh I arrive to- tomorrow.").text)
        assertEquals("Wir testen.", edit("Ähm, Wir testen.").text)
        assertEquals("I want 予算 غدًا.", edit("I w-w-want 予算 غدًا.").text)
    }

    @Test fun numberedListsRequireClearOrderedCuesAndKeepNumbers() {
        val raw = "Plan: first 3 apples, second 5 pears."
        val list = "Plan:\n1. 3 apples\n2. 5 pears."
        assertEquals(list, edit(raw).text)
        assertEquals(list, edit(raw, list).text)
        assertEquals(raw, edit(raw, list.replace("5 pears","6 pears")).text)
        assertEquals("1. tea\n2. milk", edit("First, Tea. Second, Milk.", style = Style.VERY_CASUAL).text)
        assertEquals("1. Café\n2. Thé", edit("Premièrement, Café, deuxièmement, Thé").text)
        for (plain in listOf("My first job.", "First place and second place.", "Buy apples and pears."))
            assertEquals(plain, edit(plain, "1. Apples\n2. Pears").text)
    }

    @Test fun explicitParagraphsAndLongNotesRetainContent() {
        assertEquals("Introduction.\n\nConclusion.", edit("Introduction. New paragraph. Conclusion.").text)
        val first = "The first topic is long. ".repeat(500)
        val rest = "The next topic needs attention. ".repeat(220)
        val raw = first + rest + "done"
        val revised = first.trimEnd() + "\n\n" + rest + "Done."
        assertEquals(revised, edit(raw, revised).text)
        assertTrue(EditGuard.accepts(raw, raw.replaceFirst("topic", "topicc")))
        assertFalse(EditGuard.accepts(raw, raw.replace("topic", "topics")))
    }

    @Test fun fiveMinuteFileFitsBudgetsAndIsNotTruncated() {
        val samples = ShortArray(300 * SAMPLE_RATE)
        val wav = pcmToWav(samples, samples.size)
        assertEquals(9_600_044, wav.size)
        assertEquals(120L, timeoutSeconds("audio/transcriptions", wav.size))
        assertEquals(8192, editBudget(10_000))
        assertEquals(2048, editBudget(50))
        val client = Groq(Transport { _, _, _, bytes ->
            assertTrue(bytes!!.size in wav.size + 1..wav.size + 8192)
            JSONObject().put("text", "Five minutes.")
        }, "fixture")
        assertEquals("Five minutes.", client.transcribe(wav, SpokenLanguage.AUTO))
    }
}
