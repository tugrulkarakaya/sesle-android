package app.sesle

import android.content.Intent
import app.sesle.speech.Provider
import app.sesle.speech.Model
import android.net.Uri
import java.io.File
import java.io.FileNotFoundException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryShareTest {
    private val bytes = File("../../fixtures/library-share.json").readBytes()
    private val sample = LibraryShare.parse(bytes).library

    @Test fun allSevenSelectionsRoundTripAndOmitUnselectedData() {

        for (mask in 1..7) {
            val parts = SharePart.entries.filter { mask and (1 shl it.ordinal) != 0 }.toSet()
            val selected = LibraryShare.select(sample, parts)
            val copy = selected.encode().toString().toByteArray()
            val text = String(copy)
            assertEquals(SharePart.NOTES in parts, "Sample note" in text)
            assertEquals(SharePart.DICTIONARY in parts, "sample brand" in text)
            assertEquals(SharePart.SNIPPETS in parts, "my signoff" in text)
            val doc = JSONObject(text)
            assertEquals(setOf("notes", "version", "phrases"), doc.keys().asSequence().toSet())
            assertEquals(selected, SyncLibrary.decode(doc))
        }
    }

    @Test fun importsPreserveLocalItemsAndRejectConflictingIds() {
        val local = SyncLibrary(notes = listOf(JournalItem("Only here", 33)))
        val result = LibraryShare.adding(local, sample)
        assertEquals(2, result.notes.size)
        assertEquals(result, LibraryShare.adding(result, sample))
        val changed = sample.copy(notes = listOf(sample.notes.first().copy(text = "changed")))
        assertThrows(IllegalArgumentException::class.java) { LibraryShare.adding(result, changed) }
        assertThrows(IllegalArgumentException::class.java) { LibraryShare.parse(bytes + ByteArray(LibraryShare.MAX)) }
        assertThrows(IllegalArgumentException::class.java) {
            LibraryShare.parse(String(bytes).replace("sesle-library-share-1", "unknown").toByteArray())
        }
    }

    @Test fun codeAndSettingsStaySeparateFromTheLibraryAndFromSync() {
        val copy = LibraryShare.parse(File("../../fixtures/settings-share.json").readBytes())
        val settings = requireNotNull(copy.settings)
        val bytes = LibraryShare.seal(copy, "0102")
        assertEquals(4, LibraryShare.codeLength(bytes))
        assertFalse(String(bytes).contains("OR_TURBO"))
        assertThrows(Exception::class.java) { LibraryShare.open(bytes, "9999") }
        val prefs = Preferences(RuntimeEnvironment.getApplication())
        prefs.importTransfer(LibraryShare.open(bytes, "0102").settings, emptyList())
        assertEquals(settings, TransferSettings.from(prefs))
        assertEquals(Model.OR_TURBO, prefs.model)
        assertFalse(prefs.hasKey)
        assertFalse(prefs.consent)
    }

    @Test fun credentialsRequireLongCodeAndCannotAppearInShortCopies() {
        val token = "gsk_" + "x".repeat(20)
        val key = TransferKey(Provider.GROQ, token, null, false)
        val copy = LibraryShare.Contents(SyncLibrary(), null, listOf(key))
        assertThrows(Exception::class.java) { LibraryShare.seal(copy, "0102") }
        val code = LibraryShare.code(true)
        val bytes = LibraryShare.seal(copy, code)
        assertFalse(String(bytes).contains(token))
        assertEquals(20, LibraryShare.codeLength(bytes))
        assertTrue(LibraryShare.validCode(code))
        assertFalse(LibraryShare.validCode("0".repeat(20)))
        assertEquals(token, LibraryShare.open(bytes, code).keys.single().key)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertThrows(Exception::class.java) { LibraryShare.open(bytes, code) }
        assertThrows(Exception::class.java) { TransferKey(Provider.GROQ, token, "https://example.org", false) }
    }

    @Test fun absentProviderIsUntouchedAndReplacementRequiresExplicitSelection() {
        val app = RuntimeEnvironment.getApplication()
        val settings = app.getSharedPreferences("local", 0)
        settings.edit().putString("openaiSecret", "existing").apply()
        val prefs = Preferences(app)
        val copy = LibraryShare.parse(File("../../fixtures/settings-share.json").readBytes())
        prefs.importTransfer(copy.settings, emptyList())
        assertEquals("existing", settings.getString("openaiSecret", null))
        val incoming = TransferKey(Provider.OPENAI, "sk-" + "x".repeat(22), null, false)
        assertThrows(IllegalStateException::class.java) { prefs.importTransfer(null, listOf(incoming)) }
        assertEquals("existing", settings.getString("openaiSecret", null))
    }

    @Test fun recentCodeCanBeReopenedReplacedForgottenAndExpires() {
        var clock = 1000L
        val key = javax.crypto.KeyGenerator.getInstance("AES").generateKey()
        val store = SecretStore(RuntimeEnvironment.getApplication().noBackupFilesDir, "test.transfer") { key }
        val recent = RecentCode(store) { clock }
        recent.remember("0034")
        assertEquals("0034", RecentCode(store) { clock }.read())
        recent.remember("0123")
        clock += 899999
        assertEquals("0123", recent.read())
        clock += 1
        assertNull(recent.read())
        assertNull(store.read())
        recent.remember("0012")
        recent.forget()
        assertNull(recent.read())
    }

    @Test fun uriIsReadOnlyAndReplacedByNextShare() {
        val app = RuntimeEnvironment.getApplication()
        val intent = ShareProvider.send(app, bytes)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        val uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        val provider = ShareProvider()
        assertEquals("application/vnd.sesle.copy", provider.getType(uri))
        assertThrows(FileNotFoundException::class.java) { provider.openFile(uri, "rw") }
        ShareProvider.send(app, bytes)
        assertNull(provider.getType(uri))
        assertThrows(FileNotFoundException::class.java) { provider.openFile(uri, "r") }
    }
}
