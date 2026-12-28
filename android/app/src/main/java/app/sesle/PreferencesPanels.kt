package app.sesle

import android.app.LocaleManager
import android.os.LocaleList
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.sesle.speech.SpokenLanguage
import java.util.Locale

private fun LinearLayout.info(id: Int) = put(context.prose(context.getString(id)), top = 12)

internal fun Panels.editing(back: () -> Unit = ::close): Unit =
    panel(getString(R.string.home_smart_edit), back) {
        put(switchRow(getString(R.string.home_smart_edit), prefs.cleanup) {
            prefs.cleanup = it
            home.drawPage()
        }, top = 10)
        info(R.string.editing_body)
        put(action(getString(R.string.example_title), true) { examples { editing(back) } }, top = 12)
        put(option(R.drawable.spark, getString(R.string.personal_styles), getString(R.string.style_groups)) {
            styles { editing(back) }
        }.apply { background = shape(white, 18, rule) }, top = 14)
        if (prefs.hasKey) {
            val target = prefs.writer(WritingTask.EDIT)
            put(prose(getString(R.string.editing_route, target.service, target.modelName), dim, 14), top = 12)
            put(action(getString(R.string.writer_change), true) {
                chooseWriter(WritingTask.EDIT) { editing(back) }
            }, top = 10)
        }
        put(action(getString(R.string.personal_done), onTap = back), top = 16)
    }

private val languages = listOf("en", "tr", "es", "de", "fr", "pt").associateWith { code ->
    val locale = Locale.forLanguageTag(code)
    locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
}

internal fun Panels.localeOption() = option(R.drawable.globe, getString(R.string.app_language),
    languages[resources.configuration.locales[0].language] ?: languages.getValue("en")) { appLanguage() }

internal fun Panels.appLanguage() = panel(getString(R.string.app_language)) {
    info(R.string.app_language_body)
    val selected = resources.configuration.locales[0].language
    for ((code, name) in languages) {
        put(action(name, secondary = code != selected) {
            close()
            if (code != selected) home.getSystemService(LocaleManager::class.java)
                .applicationLocales = LocaleList.forLanguageTags(code)
        }.apply { isSelected = code == selected }, top = 9)
    }
}

internal fun Panels.language() = panel(getString(R.string.spoken)) {
    info(R.string.spoken_body)
    val current = prefs.spokenLanguage
    val locale = resources.configuration.locales[0]
    val choices = SpokenLanguage.entries.sortedWith(compareBy<SpokenLanguage> {
        when {
            it == SpokenLanguage.AUTO -> 0
            it == current -> 1
            it.code == locale.language -> 2
            it == SpokenLanguage.ENGLISH || it == SpokenLanguage.TURKISH -> 3
            else -> 4
        }
    }.thenBy { it.label(home) })
    val rows = mutableListOf<Pair<SpokenLanguage, TextView>>()
    val noMatches = prose(getString(R.string.lex_empty)).apply { visibility = View.GONE }
    put(home.searchField(getString(R.string.lex_search)) { value ->
        val term = value.trim()
        for ((language, button) in rows) {
            val match = button.text.contains(term, true) || language.englishName.contains(term, true)
            button.visibility = if (match) View.VISIBLE else View.GONE
        }
        noMatches.visibility = if (rows.any { it.second.visibility == View.VISIBLE }) View.GONE else View.VISIBLE
    }, top = 12)
    put(noMatches, top = 10)
    for (choice in choices) {
        val name = choice.label(home)
        val native = choice.code?.let { choice.label(home, Locale.forLanguageTag(it)) }
        val title = if (native == null || native == name) name else "$name · $native"
        put(action(title, secondary = current != choice) {
            prefs.spokenLanguage = choice
            close()
            home.drawPage()
        }.apply { isSelected = current == choice; rows.add(choice to this) }, top = 8)
    }
}

internal fun Panels.micAccess() = panel(getString(R.string.home_microphone)) {
    info(R.string.mic_help)
    put(action(getString(R.string.open_info)) { close(); home.androidSettings(true) }, top = 16)
}

internal fun Panels.bubble(back: () -> Unit = ::close): Unit = panel(getString(R.string.home_bubble), back) {
    val here = { bubble(back) }
    put(column().apply {
        background = shape(if (home.bubbleReady) mint else white, 20, rule)
        pad(16)
        put(label(getString(if (home.bubbleReady) R.string.guide_bubble_ready
            else R.string.home_bubble_card_title), 17, ink, true))
        put(prose(getString(if (home.bubbleReady) R.string.bubble_use
            else R.string.home_bubble_card_body)), top = 7)
        if (!home.bubbleReady) {
            if (!prefs.hasKey || !home.hasMic()) put(prose(getString(R.string.bubble_setup), dim, 14), top = 8)
            put(action(getString(R.string.guide_enable)) { consent(here) }, top = 12)
        }
    }, top = 10)
    put(column().apply {
        background = shape(white, 20, rule)
        put(option(R.drawable.bubble, getString(R.string.bubble_options),
            getString(R.string.bubble_options_hint)) { home.bubbleOptions(here) })
        divider()
        put(option(R.drawable.spark, getString(R.string.personal_appearance),
            getString(R.string.appearance_summary)) { appearance(here) })
    }, top = 14)
    put(action(getString(R.string.help_bubble), true) { bubbleHelp(here) }, top = 12)
    if (prefs.consent) put(action(getString(R.string.disable), true) {
        prefs.consent = false
        DictationService.disable()
        home.drawPage()
        here()
    }.apply { setTextColor(rust) }, top = 10)
}

/** The disclosure and the affirmative action appear together before opening system settings. */
private fun Panels.consent(back: () -> Unit) = panel(getString(R.string.guide_access), back) {
    info(R.string.bubble_access)
    info(R.string.bubble_scope)
    info(R.string.compose_scope)
    info(R.string.journal_default)
    put(prose(getString(R.string.bubble_how, getString(R.string.service)), ink).apply {
        background = shape(mint, 16)
        pad(14)
    }, top = 12)
    put(action(getString(R.string.accept)) {
        prefs.consent = true
        close()
        home.androidSettings(false)
    }, top = 16)
    put(action(getString(R.string.decline), true, back), top = 10)
}

private fun Panels.bubbleHelp(back: () -> Unit) = panel(getString(R.string.help_bubble), back) {
    info(R.string.bubble_setup)
    info(R.string.compose_bubble)
    info(R.string.compose_scope)
    info(R.string.help_keyboard)
    info(R.string.help_restricted)
    info(R.string.bubble_bank_warning)
    put(action(getString(R.string.personal_done), onTap = back), top = 15)
}

internal fun Panels.deleteText(delete: () -> Unit) = panel(getString(R.string.delete_question)) {
    info(R.string.delete_warning)
    put(primary(getString(R.string.home_delete), R.drawable.trash, rust, white) { close(); delete() }, top = 17)
    put(action(getString(R.string.home_cancel), true) { close() }, top = 10)
}

internal fun Panels.help(): Unit = panel(getString(R.string.privacy_help)) {
    info(R.string.help_setup)
    put(action(getString(R.string.home_demo)) { demo { help() } }, top = 14)
    put(column().apply {
        background = shape(white, 20, rule)
        put(option(R.drawable.bubble, getString(R.string.home_bubble), getString(R.string.help_bubble)) {
            bubble { help() }
        })
        divider()
        put(option(R.drawable.key, getString(R.string.home_api_keys), getString(R.string.home_manage_connections)) {
            connections { help() }
        })
        divider()
        put(option(R.drawable.shield, getString(R.string.privacy), getString(R.string.guide_privacy)) {
            privacy()
        })
    }, top = 14)
}

private fun Panels.privacy(): Unit = panel(getString(R.string.privacy), { help() }) {
    if (prefs.hasKey) explain(prefs.model.notice(context, prefs.cleanup, prefs.writer(WritingTask.EDIT)))
    info(R.string.privacy_remote)
    info(R.string.compose_scope)
    info(R.string.journal_default)
    info(R.string.privacy_local)
    put(action(getString(R.string.privacy_policy), true) {
        openBrowserLink("https://github.com/tugrulkarakaya/sesle-android/blob/main/android/PRIVACY.md")
    }, top = 14)
    put(action(getString(R.string.personal_done)) { help() }, top = 16)
}
