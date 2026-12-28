package app.sesle

import android.app.Application
import app.sesle.speech.SpeechExamples
import java.util.Locale
import android.app.LocaleManager
import android.os.LocaleList

class SesleApp : Application() {
    internal val diagnostics by lazy { Diagnostics(this) }
    override fun onCreate() {
        super.onCreate()
        val app = applicationContext
        DailyUpdates.start(app)
        SpeechExamples.load = { app.spokenExamples(Locale.forLanguageTag("tr")) }
        // First launch is English even if Android's system language is supported.
        val state = getSharedPreferences("local", MODE_PRIVATE)
        if (state.getBoolean("languageInitialized", false)) return
        val manager = getSystemService(LocaleManager::class.java)
        if (manager.applicationLocales.isEmpty) manager.applicationLocales = LocaleList.forLanguageTags("en")
        state.edit().putBoolean("languageInitialized", true).apply()
    }
}
