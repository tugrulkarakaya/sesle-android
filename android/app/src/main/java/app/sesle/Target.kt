package app.sesle

import android.text.InputType

fun allowedType(type: Int): Boolean {
    if ((type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
    return when (type and InputType.TYPE_MASK_VARIATION) {
        InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> false
        else -> true
    }
}

/** No field contents, clipboard, or surrounding text needed for this check. */
data class Target(
    val session: Long,
    val packageName: String,
    val window: Int,
    val field: Int,
    val start: Int,
    val end: Int
) {
    fun canInsert(now: Target?) = now == this && start >= 0 && start == end && window >= 0
}
