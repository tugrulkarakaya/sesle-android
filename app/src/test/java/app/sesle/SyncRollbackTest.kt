package app.sesle

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SyncRollbackTest {
    private val password = "snapshot regression fixture"
    private val plan = JournalItem("Meet on Monday", 10)
    private val reminder = JournalItem("Send the agenda", 11)
    private val term = Phrase("acme", "Acme", false)
    private val signature = Phrase("my signature", "Alex", true)
    private val initial = SyncLibrary(listOf(plan, reminder), Lexicon(listOf(term, signature)))
    private val edited = SyncLibrary(
        listOf(plan.copy(text = "Meet on Friday", time = 20),
            reminder.copy(pinned = true, time = 21), JournalItem("Book a room", 22)),
        Lexicon(listOf(term.copy(value = "ACME"), signature.copy(value = "Alex Taylor")))
    )

    private inner class Document(var bytes: ByteArray = byteArrayOf()) {
        private var writes = 0
        private val file = SyncDocument({ bytes.copyOf() }, { writes++; bytes = it.copyOf() })

        fun sync(local: SyncLibrary, base: SyncLibrary = SyncLibrary(), create: Boolean = false): SyncLibrary {
            // Match DocumentSync. Only the saved base retains ancestry across restarts.
            val current = SyncLibrary(local.notes, local.words)
            val next = file.exchange(current, base, password, create)
            return SyncLibrary.decode(JSONObject(next.encode().toString()))
        }

        fun reject(base: SyncLibrary, local: SyncLibrary = base) {
            val original = bytes.copyOf()
            val count = writes
            assertThrows(StaleSnapshot::class.java) { sync(local, base) }
            assertEquals(count, writes)
            assertArrayEquals(original, bytes)
        }
    }

    private fun assertContents(expected: SyncLibrary, actual: SyncLibrary) {
        assertEquals(expected.notes.toSet(), actual.notes.toSet())
        assertEquals(expected.words.phrases.toSet(), actual.words.phrases.toSet())
    }

    // Keep the fixture independent of the current writer and its ancestry fields.
    private fun legacy(library: SyncLibrary) = JSONObject().put("version", 1)
        .put("notes", JSONArray(library.notes.map { it.encode() }))
        .put("phrases", JSONObject(library.words.encode()).getJSONArray("phrases"))

    @Test fun restoringEarlierBytesCannotRevertTextPinsTermsOrSnippetsOrRemoveANewNote() {
        val document = Document()
        val first = document.sync(initial, create = true)
        val saved = document.bytes.copyOf()
        val advanced = document.sync(edited, first)
        assertContents(edited, advanced)
        document.bytes = saved
        document.reject(advanced)
    }

    @Test fun neitherASiblingNorItsLongerBranchCanReplaceTheCurrentSnapshot() {
        val left = Document()
        val root = left.sync(initial, create = true)
        val right = Document(left.bytes.copyOf())
        fun branch(day: String, time: Long) =
            SyncLibrary(listOf(plan.copy(text = day, time = time), reminder), initial.words)
        val mine = left.sync(branch("Friday", 20), root)
        val other = right.sync(branch("Saturday", 30), root)
        right.reject(mine)
        right.sync(SyncLibrary(other.notes + JournalItem("Another edit", 40), other.words), other)
        right.reject(mine)
    }

    @Test fun aVerifiedDescendantCanDeleteNotesDictionaryEntriesAndSnippets() {
        val document = Document()
        val original = document.sync(initial, create = true)
        val secondDevice = document.sync(SyncLibrary())
        assertContents(initial, secondDevice)
        val remaining = SyncLibrary(listOf(reminder))
        val deleted = document.sync(remaining, secondDevice)
        assertContents(remaining, deleted)
        assertContents(remaining, document.sync(initial, original))
    }

    @Test fun legacyChangesAndMissingItemsStopBeforeAnyWrite() {
        val base = SyncLibrary.decode(legacy(initial))
        val local = SyncLibrary(initial.notes + JournalItem("Local addition", 30), initial.words)
        val ambiguous = listOf(
            SyncLibrary(listOf(plan), initial.words),
            SyncLibrary(initial.notes),
            SyncLibrary(listOf(plan.copy(text = "Earlier plan", time = 9), reminder), initial.words)
        )
        for (snapshot in ambiguous) {
            val document = Document(SyncCipher.encrypt(legacy(snapshot).toString(), password))
            document.reject(base, local)
        }
    }

    @Test fun matchingLegacyFileCanUpgradeAndAcceptNewLocalEdits() {
        val base = SyncLibrary.decode(legacy(initial))
        val document = Document(SyncCipher.encrypt(legacy(initial).toString(), password))
        val upgraded = document.sync(initial, base)
        assertContents(initial, upgraded)
        val saved = JSONObject(SyncCipher.decrypt(document.bytes, password))
        assertEquals(2, saved.getInt("version"))
        assertContents(initial, SyncLibrary.decode(saved))
        val advanced = document.sync(edited, upgraded)
        assertContents(edited, advanced)
        assertContents(edited, document.sync(edited, advanced))
    }
}
