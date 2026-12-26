package app.sesle

import android.text.InputType
import app.sesle.speech.pcmToWav
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DictationTest {
    private val wav = pcmToWav(shortArrayOf(-1024, 1, 4096), 2)
    private val target = Target(17, "example.app", 5, 6, 2, 2)

    @Test fun audioIsLittleEndianMonoPcmWithExactLength() {
        val b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(48, wav.size)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals(40, b.getInt(4))
        assertEquals(16000, b.getInt(24))
        assertEquals(1, b.getShort(22).toInt())
        assertEquals(16, b.getShort(34).toInt())
        assertEquals(4, b.getInt(40))
        assertEquals(-1024, b.getShort(44).toInt())
    }

    @Test fun passwordsAndNumericFieldsAreExcluded() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(allowedType(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertFalse(allowedType(InputType.TYPE_CLASS_NUMBER))
        assertFalse(allowedType(InputType.TYPE_CLASS_PHONE))
        assertFalse(allowedType(InputType.TYPE_NULL))
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) {
            assertFalse(allowedType(text or variation or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
        }
    }

    @Test fun focusAndCursorChangesInvalidateTheTarget() {
        assertTrue(target.canInsert(target.copy()))
        listOf(null, target.copy(start = 3, end = 3), target.copy(session = 18),
            target.copy(window = 1), target.copy(packageName = "app2"), target.copy(field = 9))
            .forEach { assertFalse(target.canInsert(it)) }
    }

    @Test fun noOverwritingSelectionsOrUnknownOffsets() {
        listOf(target.copy(start = -1, end = -1), target.copy(end = 4)).forEach {
            assertFalse(it.canInsert(it))
        }
    }
}
