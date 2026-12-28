package app.sesle

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.widget.EditText
import app.sesle.speech.Provider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransferClipboardTest {
    private val screen get() = ShadowDialog.getLatestDialog().window!!.decorView

    @Test fun copyAndPasteOnlyTheCodeForShortAndLongTransfers() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val clipboard = home.getSystemService(ClipboardManager::class.java)
        try {
            for (code in listOf("0372", "AJ6K3WHG2T89XB4YUQ5M")) {
                val keys = if (code.length == 4) emptyList() else
                    listOf(TransferKey(Provider.GROQ, "gsk_" + "x".repeat(22), null, false))
                val bytes = LibraryShare.seal(LibraryShare.Contents(SyncLibrary(), null, keys), code)
                for (file in listOf(bytes, null)) {
                    home.transfer.ready(file, code)
                    screen.tap(home.getString(R.string.transfer_copy_code))
                    val clip = requireNotNull(clipboard.primaryClip)
                    assertEquals(1, clip.itemCount)
                    assertEquals(code, clip.getItemAt(0).text.toString())
                    assertTrue(clip.description.extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
                    assertNotNull(screen.find(home.getString(R.string.home_copied)))
                }

                home.transfer.unlock(bytes)
                val field = screen.find(home.getString(R.string.transfer_code)) as EditText
                assertTrue(field.text.isEmpty())
                val paste = home.getString(R.string.transfer_paste_code)
                screen.tap(paste)
                assertEquals(code, field.text.toString())
                assertEquals(code.length, field.selectionStart)
                assertNotNull(screen.find(home.getString(R.string.transfer_preview)))
                assertFalse(home.prefs.connected(Provider.GROQ))

                field.setText("2")
                clipboard.setPrimaryClip(ClipData.newPlainText("test", code + "9"))
                screen.tap(paste)
                assertEquals("2", field.text.toString())
                assertEquals(home.getString(R.string.transfer_paste_invalid), ShadowToast.getTextOfLatestToast())
                clipboard.clearPrimaryClip()
                screen.tap(paste)
                assertEquals("2", field.text.toString())
                val formatted = code.lowercase().chunked(5).joinToString(" - ")
                clipboard.setPrimaryClip(ClipData.newPlainText("test", " $formatted\n"))
                screen.tap(paste)
                assertEquals(code, field.text.toString())
            }
        } finally {
            clipboard.clearPrimaryClip()
            controller.pause().stop().destroy()
        }
    }
}
