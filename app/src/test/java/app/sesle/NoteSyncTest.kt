package app.sesle

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator

class NoteSyncTest {
    private val note = JournalItem("Original", 1, id = "bb35cf13-747b-42bc-9bfa-839dca792599")
    private val base = listOf(note)

    @Test fun deletingAnUnchangedNoteWinsButDeletingAnEditedNoteKeepsTheEdit() {
        assertTrue(mergeNotes(base, emptyList(), base).isEmpty())
        assertTrue(mergeNotes(base, base, emptyList()).isEmpty())
        val edit = listOf(note.copy(text = "Revised", time = 2))
        assertEquals(edit, mergeNotes(base, emptyList(), edit))
        assertEquals(edit, mergeNotes(base, edit, emptyList()))
        assertEquals(edit, mergeNotes(emptyList(), edit, emptyList()))
    }

    @Test fun independentPinAndTextEditsCombine() {
        val text = note.copy(text = "Revised", time = 2)
        val pin = note.copy(pinned = true, time = 3)
        val merged = mergeNotes(base, listOf(text), listOf(pin))
        assertEquals(listOf(text.copy(pinned = true, time = 3)), merged)
        assertEquals(merged, mergeNotes(merged, merged, merged))
    }

    @Test fun conflictPreservesBothEditsAndReplayingAStaleFileNeverMultipliesCopies() {
        val left = listOf(note.copy(text = "Newer", time = 20))
        val right = listOf(note.copy(text = "Earlier", time = 15))
        val merged = mergeNotes(base, left, right)
        assertEquals(2, merged.map { it.id }.distinct().size)
        assertEquals(setOf("Earlier", "Newer"), merged.map { it.text }.toSet())
        assertTrue(left.single() in merged)
        assertEquals(merged, mergeNotes(base, right, left))
        assertEquals(merged, mergeNotes(base, merged, right))
        assertEquals(merged, mergeNotes(merged, merged, merged))
        val collision = merged.single { it.id != note.id }.copy(text = "Different")
        val withCollision = mergeNotes(base, left + collision, right)
        assertEquals(3, withCollision.size)
        assertTrue(collision in withCollision)
        val tie = listOf(right.single().copy(time = 20))
        assertEquals(mergeNotes(base, left, tie), mergeNotes(base, tie, left))
    }

    @Test fun dangerousOrOverfullMergesAreRejectedBeforeReplacement() {
        val json = JSONArray(base.map { it.encode() })
        assertEquals(base, decodeNotes(json.toString()))
        assertThrows(IllegalArgumentException::class.java) { decodeNotes(json.put(note.encode())) }
        assertThrows(IllegalArgumentException::class.java) {
            decodeNotes(JSONArray().put(note.encode().put("id", "invalid")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            decodeNotes(JSONArray().put(note.encode().put("time", "1")))
        }
        val full = List(MAX_NOTES) { JournalItem("Item $it", it.toLong()) }
        assertThrows(NotebookFull::class.java) { mergeNotes(emptyList(), full, base) }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JournalSyncStoreTest {
    @Test fun staleSyncFailsButConcurrentPrivateHistoryAndCounterUpdatesArePreserved() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val dir = RuntimeEnvironment.getApplication().noBackupFilesDir
        val store = SecretStore(dir, "journal_test") { key }
        val journal = Journal { store }
        val old = journal.notes()
        assertTrue(old.isEmpty())
        val privateData = JournalState(historyEnabled = true).record("Private dictation", 5, System.currentTimeMillis())
        store.write(privateData.encode())
        val added = listOf(JournalItem("Explicit note", 1))
        journal.replaceNotes(old, added)
        assertEquals(added, journal.notes())
        assertEquals(privateData.copy(notes = added), JournalState.decode(store.read()))
        assertThrows(ConcurrentModificationException::class.java) {
            Journal { store }.replaceNotes(old, emptyList())
        }
        assertEquals(added, journal.notes())
        journal.replaceNotes(added, emptyList())
        assertEquals(privateData, JournalState.decode(store.read()))
    }
}
