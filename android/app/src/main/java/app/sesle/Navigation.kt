package app.sesle

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** Pages are destinations. A sheet is always scoped to the page that opened it. */
internal enum class Page(val title: Int, val image: Int) {
    DICTATE(R.string.nav_dictate, R.drawable.mic),
    LIBRARY(R.string.nav_library, R.drawable.note),
    SETTINGS(R.string.nav_settings, R.drawable.settings)
}

internal fun Context.navigation(selected: Page, select: (Page) -> Unit) = row().apply {
    tag = "sesle-nav"
    setBackgroundColor(white)
    pad(8, 6)
    for (item in Page.entries) {
        val active = item == selected
        val title = getString(item.title)
        put(column().apply {
            tag = "sesle-tab-" + item.name.lowercase()
            gravity = Gravity.CENTER
            minimumHeight = dp(60)
            isSelected = active
            contentDescription = title
            put(icon(item.image, if (active) white else dim).apply {
                if (active) background = shape(ink, 20)
                pad(10, 5)
            }, 60, 33)
            put(label(title, 13, if (active) ink else dim, active).apply {
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, top = 3)
            press { select(item) }
            touchFeedback()
        }, 0, weight = 1f)
    }
}

internal fun MainActivity.settingsPage(body: LinearLayout) = with(body) {
    var tone = green
    var tint = mint
    fun group(title: Int, block: LinearLayout.() -> Unit) {
        val palette = when (title) {
            R.string.nav_personal -> 0xFF904025.toInt() to 0xFFFFE7DB.toInt()
            R.string.nav_services -> 0xFF4D528A.toInt() to 0xFFE9ECFF.toInt()
            R.string.nav_general -> 0xFF4B6378.toInt() to 0xFFE5ECF2.toInt()
            else -> green to mint
        }
        tone = palette.first
        tint = palette.second
        put(label(getString(title), 15, dim, true).apply {
            isAccessibilityHeading = true
            pad(3, 0)
        }, top = 20)
        put(column().apply { background = shape(white, 22, rule); block() }, top = 8)
    }
    fun LinearLayout.item(image: Int, name: Int, detail: String, tap: () -> Unit) {
        if (childCount > 0) divider(63)
        put(row().apply {
            minimumHeight = dp(56)
            pad(14, 12)
            put(icon(image, tone).apply { background = shape(tint, 13); pad(9) }, 38, 38)
            put(column().apply {
                put(label(getString(name), 16, ink, true))
                if (detail.isNotEmpty()) put(label(detail, 13, dim), top = 3)
            }, 0, weight = 1f, left = 11)
            put(icon(R.drawable.right, muted), 18, 18, left = 6)
            contentDescription = listOf(getString(name), detail).filter(String::isNotEmpty).joinToString(". ")
            press(onTap = tap)
        })
    }
    group(R.string.nav_dictation) {
        item(R.drawable.bubble, R.string.home_bubble, getString(when {
            bubbleReady && DictationService.isSnoozed(context) -> R.string.bubble_resume
            bubbleReady -> R.string.home_bubble_enabled
            else -> R.string.home_bubble_optional
        })) { dialogs.bubble() }
        item(R.drawable.globe, R.string.spoken, prefs.spokenLanguage.label(context)) { dialogs.language() }
        item(R.drawable.spark, R.string.home_smart_edit,
            getString(if (prefs.cleanup) R.string.nav_on else R.string.nav_off)) { dialogs.editing() }
    }
    group(R.string.nav_personal) {
        item(R.drawable.book, R.string.lex_dictionary, getString(R.string.nav_spelling)) { phrases.open() }
        item(R.drawable.bolt, R.string.lex_snippets, getString(R.string.nav_phrases)) { phrases.open(true) }
        item(R.drawable.waveform, R.string.personal_styles, getString(R.string.style_groups)) { dialogs.styles() }
    }
    group(R.string.nav_services) {
        val summary = if (prefs.hasKey) prefs.model.provider.title + " · " + monthly(prefs.plan, prefs.cleanup)
            else getString(if (prefs.quickStart) R.string.quick_start else R.string.home_choose_provider)
        item(R.drawable.waveform, R.string.provider_model, summary) { dialogs.models() }
        item(R.drawable.key, R.string.home_api_keys, getString(R.string.home_manage_connections)) { dialogs.connections() }
        item(R.drawable.mic, R.string.home_microphone, getString(
            if (hasMic()) R.string.home_mic_granted else R.string.home_mic_allow)) { microphone() }
    }
    group(R.string.transfer_data) {
        item(R.drawable.share, R.string.transfer, getString(R.string.transfer_sub)) { transfer.open() }
        item(R.drawable.sync, R.string.sync_title, getString(R.string.sync_hint)) { fileSync.open() }
    }
    group(R.string.nav_general) {
        item(R.drawable.globe, R.string.app_language, appLanguageName()) { dialogs.appLanguage() }
        item(R.drawable.bell, R.string.alerts, "") { dialogs.alertPanel() }
        if (diagnostics.telemetry.available.isNotEmpty()) {
            item(R.drawable.shield, R.string.diagnostics, "") { dialogs.diagnosticsPanel() }
        }
        item(R.drawable.sync, R.string.updates, context.updates.available?.title(context).orEmpty()) { dialogs.updatesPanel() }
        item(R.drawable.help, R.string.privacy_help, "") { dialogs.help() }
        item(R.drawable.book, R.string.licenses, "") { dialogs.licenses() }
    }
    put(label(getString(R.string.about_version, BuildConfig.VERSION_NAME), 13, dim).apply {
        gravity = Gravity.CENTER
    }, top = 16)
}

internal fun Context.appLanguageName() = resources.configuration.locales[0].let { locale ->
    locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
}
