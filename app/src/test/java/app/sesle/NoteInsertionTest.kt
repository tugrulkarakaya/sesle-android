package app.sesle

import android.graphics.Typeface
import android.text.Selection
import android.text.Spanned
import android.text.style.StyleSpan
import android.widget.EditText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteInsertionTest {
    private fun editor(value: String, start: Int = value.length, end: Int = start) =
        EditText(RuntimeEnvironment.getApplication()).apply {
            setText(value)
            setSelection(start, end)
        }

    private fun EditText.insert(transcript: String, expected: String, cursor: Int = expected.length) {
        assertTrue(NoteInsertion(this).applyTo(this, transcript))
        assertEquals(expected, text.toString())
        assertEquals(cursor, selectionStart)
        assertEquals(cursor, selectionEnd)
    }

    @Test fun successiveDictationsStayAtTheCapturedJoin() {
        val field = editor("Firstlast", 5)
        field.insert("second", "First second last", "First second".length)
        field.insert("and third", "First second and third last", "First second and third".length)
        editor("end", 0).insert("The", "The end", 3)
        editor("").insert("First line\nSecond line", "First line\nSecond line")
    }

    @Test fun reverseSelectionSurvivesFocusMovementAndPreservesUnrelatedSpans() {
        val field = editor("Buy red apples.", 7, 4)
        val emphasis = StyleSpan(Typeface.BOLD)
        field.text.setSpan(emphasis, 0, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val original = field.text
        val pending = NoteInsertion(field)
        field.setSelection(0)
        assertTrue(pending.applyTo(field, "green"))
        assertSame(original, field.text)
        assertEquals(0, field.text.getSpanStart(emphasis))
        assertEquals(3, field.text.getSpanEnd(emphasis))
        assertEquals("Buy green apples.", field.text.toString())
        assertEquals("Buy green".length, field.selectionStart)
        assertEquals(field.selectionStart, field.selectionEnd)
    }

    @Test fun punctuationAndLineBreaksKeepTheirOriginalSpacing() {
        editor("Hello.").insert("Next sentence.", "Hello. Next sentence.")
        editor("Hello").insert(", world!", "Hello, world!")
        editor("Use ().", 5).insert("this", "Use (this).", 9)
        editor("red-blue", 4, 8).insert("green", "red-green")
        editor("Plan\n\nEnd", 5).insert("Step one", "Plan\nStep one\nEnd", 13)
        editor("  First\t").insert("second", "  First\tsecond")
        editor("First").insert("\nSecond", "First\nSecond")
    }

    @Test fun scriptBoundariesUseUnicodeCodePoints() {
        // Each pair exercises one script without a word separator, including supplementary Han.
        for (code in listOf(0x4E00, 0x20000, 0x3042, 0x30A2, 0x0E01, 0x0E81, 0x1780, 0x1000)) {
            val unit = String(Character.toChars(code))
            editor(unit + unit, unit.length).insert(unit, unit.repeat(3), unit.length * 2)
        }
        editor("Cafe\u0301").insert("review", "Cafe\u0301 review")
    }

    @Test fun invalidRangesBlankResultsAndStaleEditorsCannotReplaceText() {
        val field = editor("Original", 1, 5)
        val pending = NoteInsertion(field)
        assertFalse(pending.applyTo(field, ""))
        assertFalse(pending.applyTo(field, " \n\t"))
        assertEquals("Original", field.text.toString())
        assertEquals(1, field.selectionStart)
        assertEquals(5, field.selectionEnd)
        val another = editor("Original")
        assertFalse(pending.applyTo(another, "late result"))
        assertEquals("Original", another.text.toString())
        field.setText("Modified")
        field.setSelection(2)
        assertFalse(pending.applyTo(field, "late result"))
        assertEquals("Modified", field.text.toString())
        assertEquals(2, field.selectionStart)

        Selection.removeSelection(field.text)
        assertFalse(NoteInsertion(field).applyTo(field, "no cursor"))
        val pair = editor(String(Character.toChars(0x20000)), 1)
        assertFalse(NoteInsertion(pair).applyTo(pair, "split"))
        assertEquals(2, pair.text.length)
    }
}
