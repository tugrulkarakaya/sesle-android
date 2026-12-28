package app.sesle

import android.app.Dialog
import android.content.ContextWrapper
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import app.sesle.speech.SpokenLanguage

/** Each flow owns its active dialog. The invoking flow supplies its immediate parent. */
internal class Panels(val home: MainActivity, private val onClose: () -> Unit = {}) : ContextWrapper(home) {
    val prefs get() = home.prefs
    private var sheet: Dialog? = null
    val showing get() = sheet?.isShowing == true
    private var title = ""
    private val positions = mutableMapOf<String, Int>()
    private fun Dialog.scroll() = window?.decorView?.findViewWithTag<ScrollView>("sesle-sheet-scroll")

    fun close() {
        positions.clear()
        sheet?.dismiss()
        sheet = null
        onClose()
    }
    fun current(dialog: Dialog) = dialog === sheet && dialog.isShowing && !home.isDestroyed

    fun panel(title: String, back: (() -> Unit)? = null,
              closeOverride: (() -> Unit)? = null, fixed: View? = null,
              consumeBack: () -> Boolean = { false }, build: LinearLayout.(Dialog) -> Unit) {
        sheet?.let {
            positions[this.title] = it.scroll()?.scrollY ?: 0
            it.dismiss()
        }
        this.title = title
        val up = back ?: ::close
        val dialog = home.createSheet(title, up, closeOverride ?: ::close, fixed, consumeBack, build)
        sheet = dialog
        dialog.setOnCancelListener { if (dialog === sheet && !home.isDestroyed) up() }
        dialog.show()
        positions.remove(title)?.let { y ->
            dialog.scroll()?.run { post { if (current(dialog)) scrollTo(0, y) } }
        }
    }

    fun LinearLayout.explain(text: String) = put(prose(text), top = 13)

    fun licenses(): Unit = panel(getString(R.string.licenses)) {
        for (name in listOf("LICENSE", "THIRD_PARTY_NOTICES.md")) {
            val text = assets.open(name).bufferedReader().use { it.readText() }
            put(prose(text, dim, 13), top = 15)
        }
    }
}

internal fun SpokenLanguage.label(context: android.content.Context, locale: java.util.Locale =
    context.resources.configuration.locales[0]): String {
    val tag = code ?: return context.getString(R.string.home_auto)
    return java.util.Locale.forLanguageTag(tag).getDisplayLanguage(locale)
        .replaceFirstChar { it.titlecase(locale) }
}
