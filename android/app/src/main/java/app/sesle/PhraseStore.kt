package app.sesle

import android.content.Context
import java.util.concurrent.Executors

/** Read on the dictation thread. Serialize editor writes and reject stale forms. */
internal class PhraseStore(context: Context) {
    private val store = SecretStore(context.applicationContext, "phrases")

    fun read() = Lexicon.decode(store.read())

    fun replace(previous: Lexicon, next: Lexicon) {
        check(read() == previous)
        if (next.phrases.isEmpty()) store.clear() else store.write(next.encode())
    }

    companion object {
        val worker = Executors.newSingleThreadExecutor { Thread(it, "Sesle-phrases").apply { isDaemon = true } }
    }
}
