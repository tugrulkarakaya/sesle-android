package app.sesle

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class SyncRevisionTest {
    private val note = JournalItem("Original", 10)
    private val term = Phrase("shortcut", "Example", true)
    private val empty = SyncLibrary()
    private val original = SyncLibrary(listOf(note), Lexicon(listOf(term)))
    private val base = SyncLibrary.merge(empty, original, empty)
    private val password = "encrypted test fixture"

    @Test fun unchangedLibraryDoesNotRewriteFileOrUseUpHistory() {
        val bytes = SyncCipher.encrypt(base.encode().toString(), password)
        val document = SyncDocument({ bytes }, { fail("Unexpected write") })
        val result = document.exchange(original, base, password, false) { fail("Unexpected pending state") }
        assertEquals(base, result)
    }

    @Test fun missingDeletionMarkersOrAnAlteredHeadStopSync() {
        val deleted = SyncLibrary.merge(base, empty, base)
        val revision = requireNotNull(deleted.revision)
        val head = revision.changes.last()
        assertEquals(2, head.removed.size)
        assertTrue(note.id in head.removed)
        val encoded = deleted.encode().toString()
        for (text in listOf(note.text, term.value, term.trigger)) assertFalse(encoded.contains(text))
        for (marker in head.removed) {
            val partial = head.copy(removed = head.removed - marker)
            val incomplete = deleted.copy(revision = revision.copy(changes = revision.changes.dropLast(1) + partial))
            assertThrows(StaleSnapshot::class.java) { SyncLibrary.merge(base, original, incomplete) }
        }
        assertThrows(StaleSnapshot::class.java) { SyncLibrary.merge(base, original, original) }
        val changed = base.copy(notes = listOf(note.copy(text = "Other text")))
        assertThrows(StaleSnapshot::class.java) { SyncLibrary.merge(base, original, changed) }
    }

    @Test fun oldMarkersCannotBeReusedAfterReaddingAnEntry() {
        val removed = SyncLibrary.merge(base, empty, base)
        val restored = SyncLibrary.merge(removed, original, removed)
        val advanced = SyncLibrary.merge(restored, original.copy(notes = listOf(note.copy(pinned = true))), restored)
        val missing = advanced.copy(words = Lexicon())
        assertThrows(StaleSnapshot::class.java) { SyncLibrary.merge(restored, original, missing) }
        assertEquals(advanced, SyncLibrary.merge(base, original, advanced))
    }

    @Test fun boundedHistoryKeepsVerifiableDeletionsAndRejectsExpiredBases() {
        val deleted = SyncLibrary.merge(base, empty, base)
        var latest = deleted
        val other = JournalItem("Other", 12)
        repeat(510) { i ->
            latest = SyncLibrary.merge(latest, SyncLibrary(listOf(other.copy(time = 12L + i))), latest)
        }
        assertEquals(512, latest.revision!!.changes.size)
        assertEquals(latest, SyncLibrary.merge(base, original, latest))
        val next = SyncLibrary.merge(latest, empty, latest)
        assertEquals(512, next.revision!!.changes.size)
        assertThrows(StaleSnapshot::class.java) { SyncLibrary.merge(base, original, next) }
        assertEquals(next, SyncLibrary.merge(deleted, empty, next))
    }

    @Test fun deletionLimitDoesNotLeavePartialHistory() {
        val full = SyncLibrary(List(100) { JournalItem("Note", it.toLong()) },
            Lexicon(List(400) { Phrase("trigger $it", "value $it", it < 200) }))
        val start = SyncLibrary.merge(empty, full, empty)
        var latest = start
        repeat(9) {
            latest = SyncLibrary.merge(latest, empty, latest)
            latest = SyncLibrary.merge(latest, full, latest)
        }
        val history = latest.revision!!.changes
        assertEquals(4000, history.sumOf { it.removed.size })
        assertTrue(history.all { it.removed.size == 0 || it.removed.size == 500 })
        assertThrows(StaleSnapshot::class.java) { SyncLibrary.merge(start, full, latest) }
    }

    @Test fun malformedRevisionMetadataCannotDowngradeToLegacy() {
        fun invalid(edit: (JSONObject) -> Unit) {
            val raw = base.encode().also(edit)
            assertThrows(IllegalArgumentException::class.java) { SyncLibrary.decode(raw) }
        }
        invalid { it.put("version", 1) }
        invalid { it.put("version", 3) }
        invalid { it.getJSONObject("revision").put("generation", 0) }
        invalid { it.getJSONObject("revision").put("generation", 1.5) }
        invalid { it.getJSONObject("revision").put("changes", JSONArray()) }
        invalid { it.getJSONObject("revision").getJSONArray("changes").getJSONObject(0).put("id", "bad") }
        invalid {
            val revision = it.getJSONObject("revision").put("generation", 2)
            val changes = revision.getJSONArray("changes")
            changes.put(changes.getJSONObject(0))
        }
    }

    @Test fun retryCannotOverwriteLocalReversionAfterInterruptedWrite() {
        var bytes = SyncCipher.encrypt(base.encode().toString(), password)
        val edit = original.copy(notes = listOf(note.copy(text = "Edited", time = 11)))
        var pending: String? = null
        val interrupted = SyncDocument({ bytes }, {
            check(pending != null)
            bytes = it
            throw IOException("Provider closed after writing")
        })
        assertThrows(IOException::class.java) {
            interrupted.exchange(edit, base, password, false) { pending = it }
        }
        val retry = SyncDocument({ bytes }, { fail("Unexpected write") })
        val reverted = original.copy(notes = listOf(note.copy(time = 12)))
        assertThrows(StaleSnapshot::class.java) { retry.exchange(reverted, base, password, false, pending) }
        assertThrows(StaleSnapshot::class.java) { retry.exchange(empty, base, password, false, pending) }
        assertTrue(retry.exchange(edit, base, password, false, pending).sameData(edit))
    }

    @Test fun aSharedHeaderPrefixDoesNotProveOwnershipOfAnInterruptedWrite() {
        val before = SyncCipher.encrypt(base.encode().toString(), password)
        var writes = 0
        var bytes = before
        val document = SyncDocument({ bytes }, { writes++; bytes = it.copyOf(9) })
        assertThrows(ChangedFile::class.java) { document.exchange(empty, base, password, false) }
        assertEquals(1, writes)
    }
}
