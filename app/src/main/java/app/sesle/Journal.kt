package app.sesle

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.roundToLong

internal const val MAX_NOTES = 100
internal const val MAX_NOTE_LENGTH = 8192
internal const val HISTORY_LIMIT = 30
internal const val HISTORY_DAYS = 7
private const val HISTORY_MILLIS = HISTORY_DAYS * 86_400_000L

internal data class JournalItem(
    val text: String, val time: Long, val pinned: Boolean = false,
    val id: String = UUID.randomUUID().toString()
) {
    init { require(text.isNotBlank() && text.length <= MAX_NOTE_LENGTH && id.isNotBlank()) }
    fun encode(): JSONObject = JSONObject().put("text", text).put("time", time)
        .put("pinned", pinned).put("id", id)
}

internal class NotebookFull : Exception()

/** A history entry is always independent of any note the user made from it. */
internal data class JournalState(
    val notes: List<JournalItem> = emptyList(),
    val history: List<JournalItem> = emptyList(),
    val historyEnabled: Boolean = true,
    val countEnabled: Boolean = true,
    val words: Long = 0,
    val seconds: Long = 0,
    val weeks: List<Week> = emptyList(),
    val dictations: Int = 0
) {
    val wpm get() = if (seconds == 0L) 0L else (words * 60.0 / seconds).roundToLong()

    fun entries(past: Boolean, query: String): List<JournalItem> {
        val needle = query.trim()
        return (if (past) history else notes).filter { it.text.contains(needle, ignoreCase = true) }
            .sortedWith(compareByDescending<JournalItem> { it.pinned }.thenByDescending { it.time })
    }

    fun save(text: String, old: JournalItem?, pinned: Boolean, now: Long): JournalState {
        if (old == null && notes.size >= MAX_NOTES) throw NotebookFull()
        // Never recreate a removed note or overwrite a newer version from a stale editor.
        if (old != null) check(old in notes)
        val note = old?.copy(text = text, time = now, pinned = pinned) ?: JournalItem(text, now, pinned)
        return copy(notes = listOf(note) + notes.filterNot { it.id == note.id })
    }

    fun prune(now: Long): JournalState = copy(history = if (historyEnabled)
        history.filter { it.time > now - HISTORY_MILLIS }.take(HISTORY_LIMIT) else emptyList())

    fun record(text: String, duration: Int, now: Long, saveTranscript: Boolean = true): JournalState {
        if (text.isBlank()) return this
        val recent = if (saveTranscript && historyEnabled && text.length <= MAX_NOTE_LENGTH)
            listOf(JournalItem(text, now)) + history else history
        val added = if (countEnabled) word.findAll(text).count().toLong() else 0
        val elapsed = duration.coerceAtLeast(1).toLong()
        return copy(
            history = recent,
            weeks = if (countEnabled) Week.add(weeks, Week.ending(now), added, elapsed) else weeks,
            dictations = if (countEnabled) minOf(10, dictations + 1) else dictations,
            words = words + added,
            seconds = if (countEnabled) seconds + elapsed else seconds
        ).prune(now)
    }

    fun encode(): String = JSONObject().put("version", 1)
        .put("notes", JSONArray(notes.map { it.encode() }))
        .put("history", JSONArray(history.map { it.encode() }))
        .put("keep", historyEnabled).put("count", countEnabled)
        .put("weeks", JSONArray(weeks.map { it.encode() })).put("dictations", dictations)
        .put("words", words).put("seconds", seconds).toString()

    companion object {
        private val word = Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N}]*(?:['’\-][\p{L}\p{M}\p{N}]+)*""")

        fun decode(raw: String?): JournalState {
            if (raw == null) return JournalState()
            val doc = JSONObject(raw)
            require(doc.getInt("version") == 1)
            fun items(key: String): List<JournalItem> {
                val array = doc.getJSONArray(key)
                return List(array.length()) { i ->
                    val obj = array.getJSONObject(i)
                    JournalItem(obj.getString("text"), obj.getLong("time"), obj.getBoolean("pinned"), obj.getString("id"))
                }
            }
            return JournalState(decodeNotes(doc.getJSONArray("notes")), items("history"), doc.getBoolean("keep"),
                doc.getBoolean("count"), doc.getLong("words"), doc.getLong("seconds"), Week.decode(doc.optJSONArray("weeks")), doc.optInt("dictations"))
        }
    }
}

/** Serialize across the accessibility service and activity. Keep all storage and word counting off the UI thread. */
internal class Journal(private val openStore: () -> SecretStore) {
    constructor(context: Context) : this({ SecretStore(context.applicationContext, "journal") })

    /** Caller runs on a background thread. The sync boundary exposes only explicit notes. */
    fun notes(): List<JournalItem> = synchronized(lock) {
        JournalState.decode(openStore().read()).notes
    }

    fun replaceNotes(expected: List<JournalItem>, updated: List<JournalItem>) {
        val next = updated.toList()
        checkNotes(next)
        synchronized(lock) {
            val store = openStore()
            val latest = JournalState.decode(store.read())
            if (latest.notes != expected) throw ConcurrentModificationException()
            if (expected != next) store.write(latest.copy(notes = next).encode())
        }
    }

    fun onResult(text: String, seconds: Int, saveTranscript: Boolean, saved: (JournalState) -> Unit = {}) {
        val time = System.currentTimeMillis()
        submit({ it.record(text, seconds, time, saveTranscript) }) { it.onSuccess(saved) }
    }

    fun submit(change: (JournalState) -> JournalState, reply: ((Result<JournalState>) -> Unit)? = null) {
        worker.execute {
            val result = runCatching {
                synchronized(lock) {
                    val store = openStore()
                    val previous = JournalState.decode(store.read())
                    val next = change(previous.prune(System.currentTimeMillis()))
                    if (previous != next) store.write(next.encode())
                    next
                }
            }
            if (reply != null) Handler(Looper.getMainLooper()).post { reply(result) }
        }
    }

    private companion object {
        val lock = Any()
        val worker = Executors.newSingleThreadExecutor { Thread(it, "Sesle-journal").apply { isDaemon = true } }
    }
}
