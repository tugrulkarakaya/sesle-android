package app.sesle

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SyncLibraryTest {
    private val word = Phrase("grok","Groq",false)
    private val sign = Phrase("my card","Alex\nDeveloper",true)
    private val a = JournalItem("Plan for Monday", 1000)
    private val b = JournalItem("List", 1100, true)
    private val first = SyncLibrary(listOf(a), Lexicon(listOf(word)))
    private val empty = SyncLibrary()
    private val password = "local fixture for testing"

    @Test fun twoDevicesShareOnlyNotesAndPhrasesAndRespectDeletions() {
        var file = byteArrayOf()
        val doc = SyncDocument({ file }, { file = it })
        val base = doc.exchange(first, empty, password, true)
        val firstBytes = file
        assertFalse(String(file).contains(a.text))
        val raw = JSONObject(SyncCipher.decrypt(file, password))
        assertEquals(setOf("version","notes","phrases","revision"), raw.keys().asSequence().toSet())
        assertEquals(2, raw.getInt("version"))
        assertTrue(first.sameData(base))
        assertEquals(base, SyncLibrary.decode(raw))
        assertThrows(Exception::class.java) { doc.exchange(empty, empty, "wrong fixture", false) }
        assertThrows(IllegalArgumentException::class.java) { doc.exchange(empty, empty, password, true) }
        assertArrayEquals(firstBytes, file)
        val other = SyncLibrary(listOf(b), Lexicon(listOf(sign)))
        val remote = doc.exchange(other, empty, password, false)
        assertEquals(setOf(a,b), remote.notes.toSet())
        assertEquals(setOf(sign,word), remote.words.phrases.toSet())
        val changed = doc.exchange(empty, base, password, false)
        assertTrue(other.sameData(changed))
        assertEquals(changed, doc.exchange(remote, remote, password, false))
    }

    @Test fun concurrentPhraseEditsAreNotSilentlyOverwritten() {
        val left = SyncLibrary(words = Lexicon(listOf(Phrase("grok","Groque",false))))
        val right = SyncLibrary(words = Lexicon(listOf(Phrase("grok","Grokk",false))))
        val base = SyncLibrary.merge(empty, first, empty)
        val updated = SyncLibrary.merge(base, right, base)
        assertThrows(DuplicatePhrase::class.java) { SyncLibrary.merge(base, left, updated) }
    }

    @Test fun externalChangesAndIncompleteWritesPreventSuccess() {
        val bytes = SyncCipher.encrypt(first.encode().toString(), password)
        var count = 0
        val race = SyncDocument({ if (count++ == 0) bytes else byteArrayOf(1) }, { fail() })
        assertThrows(ChangedFile::class.java) { race.exchange(empty,first,password,false) }
        var saved = bytes
        val partial = SyncDocument({ saved }, { saved = if (it.contentEquals(bytes)) it else it.copyOf(64) })
        assertThrows(ChangedFile::class.java) { partial.exchange(empty, first, password, false) }
        assertArrayEquals(bytes,saved)
    }
}
