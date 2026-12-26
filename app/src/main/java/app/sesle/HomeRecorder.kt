package app.sesle

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** Switching the intent is deliberately separate from opening the microphone. */
internal fun Context.recordingMode(compose: Boolean, change: (Boolean) -> Unit) = row().apply {
    tag = "sesle-recording-mode"
    background = shape(0x3B001F1B, 23, 0x20FFFFFF)
    pad(3)
    fun choice(labelId: Int, writing: Boolean) = row().apply {
        val title = getString(labelId)
        val active = compose == writing
        val tint = if (active) ink else light
        isSelected = active
        contentDescription = title
        gravity = Gravity.CENTER
        minimumHeight = dp(48)
        pad(4, 6)
        if (active) background = shape(if (writing) peach else mint, 20)
        if (writing) put(icon(R.drawable.spark, if (active) rust else coral), 17, 17)
        put(label(title, 15, tint, true).apply {
            gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, WRAP, left = if (writing) 5 else 0)
        press(20) { change(writing) }
    }
    put(choice(R.string.nav_dictate, false), 0, weight = 1f)
    put(choice(R.string.compose_mode, true), 0, weight = 1f)
}

/** Compact layouts put these actions beside the microphone instead of under the meter. */
internal fun MainActivity.recordingOptions(compact: Boolean, compose: Boolean): LinearLayout = row().apply {
    val narrow = compact || resources.configuration.run { screenWidthDp < 365 || fontScale > 1.1f }
    val spoken = prefs.spokenLanguage.label(context)
    val language = getString(R.string.home_language_description, spoken)
    fun chip(iconId: Int, title: String, description: String, tap: () -> Unit) = row().apply {
        gravity = Gravity.CENTER
        minimumHeight = dp(48)
        background = shape(0x14FFFFFF, 16, 0x20FFFFFF)
        pad(if (compact) 3 else 6, 5)
        val showIcon = !compact || compose
        if (showIcon) put(icon(iconId, light), 17, 17)
        put(label(title, if (compact) 13 else 14, white, true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, WRAP, left = if (showIcon) 5 else 0)
        if (!narrow) put(icon(R.drawable.down, light), 15, 15, left = 3)
        contentDescription = description
        press(16, tap)
    }
    val wide = resources.configuration.run { screenWidthDp >= 380 && fontScale <= 1.1f }
    val languageLabel = if (compose && (!compact || wide)) "${getString(R.string.spoken)} · $spoken" else spoken
    put(chip(R.drawable.globe, languageLabel, language) { dialogs.language() }, 0, weight = 1f)
    if (!compose) {
        val editing = getString(if (prefs.cleanup) R.string.home_smart_edit else R.string.home_raw)
        val label = if (narrow && prefs.cleanup) getString(R.string.home_smart) else editing
        put(chip(R.drawable.spark, label, getString(R.string.home_editing_description, editing)) {
            dialogs.editing()
        }, 0, weight = if (narrow) 1f else 1.4f, left = if (compact) 5 else 8)
    }
}

internal fun Context.composeIntro(compact: Boolean) = column().apply {
    background = wash(0xFFFFE8DB.toInt(), 0xFFFFF4EB.toInt(), 22)
    pad(if (compact) 12 else 16)
    put(row().apply {
        gravity = Gravity.TOP
        put(icon(R.drawable.spark, rust), 22, 22)
        put(label(getString(R.string.compose_hint), if (compact) 16 else 17, ink, true).apply {
            isAccessibilityHeading = true
        }, 0, weight = 1f, left = 9)
    })
    put(prose(getString(R.string.compose_example), ink, if (compact) 14 else 15).apply {
        background = shape(0xCEFFFFFF.toInt(), 15)
        pad(if (compact) 10 else 13, if (compact) 8 else 11)
    }, top = if (compact) 8 else 12)
    if (!compact) put(prose(getString(R.string.compose_bubble), dim, 14), top = 11)
}
