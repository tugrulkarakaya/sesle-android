package app.sesle

import org.json.JSONArray
import org.json.JSONObject

/** Explicit allowlist. This is deliberately independent of preference and history formats. */
internal data class SyncLibrary(
    val notes: List<JournalItem> = emptyList(), val words: Lexicon = Lexicon()
) {
    fun encode(): JSONObject {
        checkNotes(notes)
        return JSONObject().put("version", 1)
            .put("notes", JSONArray(notes.map { it.encode() }))
            .put("phrases", JSONObject(words.encode()).getJSONArray("phrases"))
    }

    companion object {
        fun decode(doc: JSONObject): SyncLibrary {
            require(doc.getInt("version") == 1)
            val phrases = JSONObject().put("sesle", 1).put("phrases", doc.getJSONArray("phrases"))
            return SyncLibrary(decodeNotes(doc.getJSONArray("notes")), Lexicon.decode(phrases.toString()))
        }

        /** Deleting an unchanged entry on either device removes it. Never guess between two
         * different texts for a single trigger. Lexicon reports the conflict before any write. */
        fun merge(base: SyncLibrary, local: SyncLibrary, remote: SyncLibrary): SyncLibrary {
            val common = base.words.phrases.toSet()
            val left = local.words.phrases.toSet()
            val right = remote.words.phrases.toSet()
            val merged = (left + right).filter { it !in common || it in left && it in right }
            return SyncLibrary(mergeNotes(base.notes, local.notes, remote.notes), Lexicon(merged))
        }
    }
}

internal class ChangedFile : Exception()

/** Document providers have no compare-and-swap operation. Check immediately before and after writing.
 * Only advance the device's merge base after the provider returns the complete new file. */
internal class SyncDocument(
    private val read: () -> ByteArray, private val write: (ByteArray) -> Unit
) {
    fun exchange(local: SyncLibrary, base: SyncLibrary, password: String, create: Boolean): SyncLibrary {
        val before = read()
        if (create) require(before.isEmpty())
        val remote = if (create) SyncLibrary() else
            SyncLibrary.decode(JSONObject(SyncCipher.decrypt(before, password)))
        val merged = SyncLibrary.merge(base, local, remote)
        if (create || remote.notes.toSet() != merged.notes.toSet() ||
            remote.words.phrases.toSet() != merged.words.phrases.toSet()) {
            val after = SyncCipher.encrypt(merged.encode().toString(), password)
            if (!before.contentEquals(read())) throw ChangedFile()
            try {
                write(after)
                val observed = read()
                if (!observed.contentEquals(after)) throw ChangedFile()
            } catch (e: Exception) {
                // Never clobber a concurrent writer. Try to repair only our own incomplete prefix.
                if (before.isNotEmpty()) runCatching {
                    val current = read()
                    if (current.size < after.size && current.indices.all { current[it] == after[it] }) write(before)
                }
                throw e
            }
        } else if (!before.contentEquals(read())) throw ChangedFile()
        return merged
    }
}
