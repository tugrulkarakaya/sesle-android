package app.sesle

import android.content.Context
import android.content.res.Configuration
import app.sesle.speech.SpeechExamples
import java.text.DateFormatSymbols
import java.util.Locale

/** UI examples double as spoken cues, independent of the user's interface language. */
internal fun Context.spokenExamples(locale: Locale): SpeechExamples {
    val local = createConfigurationContext(Configuration(resources.configuration).apply { setLocale(locale) })
    fun words(id: Int) = local.getString(id).split(", ").map { it.lowercase(locale) }
    return SpeechExamples(
        local.getString(R.string.example_at), words(R.string.example_cues), words(R.string.example_or),
        words(R.string.example_units), words(R.string.example_important), words(R.string.example_pronouns),
        words(R.string.example_order), local.getString(R.string.example_break),
        words(R.string.example_hours), words(R.string.example_amounts),
        DateFormatSymbols.getInstance(locale).weekdays.filter(String::isNotBlank).map { it.lowercase(locale) }
    )
}

internal fun Panels.examples(back: () -> Unit) = panel(getString(R.string.example_title), back) {
    put(prose(getString(R.string.example_intro)), top = 10)
    fun sample(labelId: Int, value: String) {
        put(label(getString(labelId), 15, ink, true), top = 17)
        put(prose(value, green).apply { background = shape(mint, 15); pad(13) }, top = 7)
    }
    val prefix = getString(R.string.example_at)
    val cue = getString(R.string.example_cues).substringBefore(",")
    val or = getString(R.string.example_or).substringBefore(",")
    sample(R.string.example_fix, "$prefix 13:00, $cue 14:30  →  $prefix 14:30")
    sample(R.string.example_choice, "13:00 $or 14:30")
    sample(R.string.example_list, getString(R.string.example_order))
    sample(R.string.example_line, getString(R.string.example_break))
    sample(R.string.example_restart, getString(R.string.example_pronouns).split(", ").joinToString("   ·   ") {
        "$it $it …  →  $it …"
    })
    sample(R.string.example_keep, getString(R.string.example_important))
    val amounts = listOf(R.string.example_hours, R.string.example_amounts, R.string.example_units)
    sample(R.string.example_quantity, amounts.joinToString("\n") { getString(it) })
    put(action(getString(R.string.personal_done), onTap = back), top = 18)
}
