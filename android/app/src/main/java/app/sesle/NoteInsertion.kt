package app.sesle

import android.widget.EditText
import java.lang.Character.UnicodeScript
import java.lang.ref.WeakReference

/** Snapshot the note before the microphone takes focus. Never retarget a late result. */
internal class NoteInsertion(field: EditText) {
    private val editor = WeakReference(field)
    private val original = field.text.toString()
    private val start = minOf(field.selectionStart, field.selectionEnd)
    private val end = maxOf(field.selectionStart, field.selectionEnd)

    fun applyTo(field: EditText, transcript: String): Boolean {
        val text = field.text
        if (editor.get() !== field || transcript.isBlank() || !original.contentEquals(text)) return false
        if (start < 0 || end > original.length || splitsPair(start) || splitsPair(end)) return false

        val before = if (start > 0 && needsSpace(original.codePointBefore(start), transcript.codePointAt(0))) " " else ""
        val after = if (end < original.length &&
            needsSpace(transcript.codePointBefore(transcript.length), original.codePointAt(end))) " " else ""

        // A single edit preserves spans outside the selection. Keep the trailing separator
        // to the right of the caret so the next dictation can continue the same phrase.
        text.replace(start, end, before + transcript + after)
        field.setSelection((start + before.length + transcript.length).coerceAtMost(text.length))
        return true
    }

    private fun splitsPair(index: Int) = index > 0 && index < original.length &&
        original[index - 1].isHighSurrogate() && original[index].isLowSurrogate()

    private fun needsSpace(left: Int, right: Int): Boolean {
        if (!Character.isLetterOrDigit(right) || unspaced(left) || unspaced(right)) return false
        // Keep opening brackets, hyphens, apostrophes and existing whitespace intact.
        return Character.isLetterOrDigit(left) || when (Character.getType(left)) {
            Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
            Character.END_PUNCTUATION.toInt(), Character.FINAL_QUOTE_PUNCTUATION.toInt() -> true
            else -> left <= Char.MAX_VALUE.code && left.toChar() in ".,!?:;…\u060c\u061b\u061f\u0964"
        }
    }

    private fun unspaced(codePoint: Int) = when (UnicodeScript.of(codePoint)) {
        UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA,
        UnicodeScript.THAI, UnicodeScript.LAO, UnicodeScript.KHMER, UnicodeScript.MYANMAR -> true
        // Full-width punctuation and Japanese long vowels can have the Common script.
        else -> codePoint in 0x3000..0x303F || codePoint in 0x30FB..0x30FC || codePoint in 0xFF01..0xFF65
    }
}
