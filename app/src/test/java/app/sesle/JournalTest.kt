package app.sesle

import org.junit.Assert.*
import org.junit.Test

class JournalTest {
    @Test fun firstDictationIsKeptByDefaultAndSurvivesReload() {
        val first = JournalState.decode(null).record("Friday check-in at noon!", 2, 123)
        assertTrue(first.historyEnabled)
        assertEquals("Friday check-in at noon!", first.history.single().text)
        assertEquals(first, JournalState.decode(first.encode()))
        assertTrue(first.notes.isEmpty())
    }

    @Test fun noteSpeechOnlyCountsWhenEnabledAndNeverAddsDraftTextToHistory() {
        val previous = JournalState().record("From the home screen", 4, 100)
        val next = previous.record("Private draft", 5, 105, saveTranscript = false)
        assertEquals(previous.history, next.history)
        assertEquals(previous.words + 2, next.words)
        assertEquals(previous.seconds + 5, next.seconds)
        assertFalse(next.encode().contains("Private draft"))
        val paused = next.copy(countEnabled = false)
        assertEquals(paused, paused.record("One more sentence", 10, 115, saveTranscript = false))
    }

    @Test fun legacyOffSettingStaysOffEvenAfterRecordingAndRestart() {
        val saved = """{"version":1,"notes":[],"history":[],"keep":false,"count":true,"words":0,"seconds":0}"""
        val first = JournalState.decode(saved).record("Friday check-in at noon!", 2, 123)
        assertFalse(first.historyEnabled)
        assertTrue(first.history.isEmpty())
        assertFalse(first.encode().contains("Friday"))
        assertEquals(4L, first.words)
        assertEquals(120L, first.wpm)
        val paused = first.copy(countEnabled = false)
        assertEquals(paused, paused.record("Second text", 42, 165))
        assertEquals(paused, JournalState.decode(paused.encode()))
    }

    @Test fun historyCappedAndPurgedOnAccessWithoutLosingNotes() {
        val day = 86_400_000L
        var state = JournalState(historyEnabled = true, countEnabled = false)
        repeat(HISTORY_LIMIT + 2) { state = state.record("Item $it", 4, it.toLong()) }
        assertEquals(HISTORY_LIMIT, state.history.size)
        assertEquals("Item 2", state.history.last().text)
        assertEquals(0L, state.words)
        val note = state.save(state.history.first().text, null, true, 99)
        assertNotEquals(note.notes.first().id, note.history.first().id)
        assertEquals(note, JournalState.decode(note.encode()))
        assertEquals(note.history.size, note.prune(HISTORY_DAYS * day).history.size)
        assertEquals(HISTORY_LIMIT - 1, note.prune(HISTORY_DAYS * day + 2).history.size)
        assertTrue(note.prune(HISTORY_DAYS * day + 99).history.isEmpty())
        assertEquals(note.notes, note.prune(HISTORY_DAYS * day + 99).notes)
        assertTrue(note.copy(historyEnabled = false).prune(100).history.isEmpty())
    }

    @Test fun searchPinsAndEditsUseStableIdentities() {
        val notes = JournalState().save("CAFÉ notes", null, true, 2)
            .save("London", null, false, 9)
        val first = notes.entries(false, "").first()
        assertTrue(first.pinned)
        assertEquals(first, notes.entries(false, "  café ").single())
        val edited = notes.save("Text\nSecond line", first, false, 10)
        assertEquals(2, edited.notes.size)
        assertEquals(first.id, edited.notes.first().id)
        assertFalse(edited.notes.first().pinned)
        assertEquals(edited, JournalState.decode(edited.encode()))
        assertThrows(IllegalStateException::class.java) { edited.save("Old", first, true, 11) }
    }

    @Test fun aFullNotebookNeverEvictsExistingNotes() {
        val notes = JournalState(notes = List(MAX_NOTES) { JournalItem("$it", it.toLong()) })
        assertThrows(NotebookFull::class.java) { notes.save("Extra", null, false, 800) }
        assertEquals(MAX_NOTES, notes.save("Change", notes.notes.last(), false, 800).notes.size)
        assertThrows(IllegalArgumentException::class.java) { JournalItem("a".repeat(MAX_NOTE_LENGTH + 1), 1) }
        assertThrows(Exception::class.java) { JournalState.decode("{}") }
    }
}
