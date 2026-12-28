package app.sesle

import org.json.JSONArray
import org.json.JSONObject

/** Explicit allowlist. This is deliberately independent of preference and history formats. */
internal data class SyncLibrary(
    val notes: List<JournalItem> = emptyList(),
    val words: Lexicon = Lexicon(),
    val revision: SyncRevision? = null
) {
    fun sameData(other: SyncLibrary) = notes.toSet() == other.notes.toSet() &&
        words.phrases.toSet() == other.words.phrases.toSet()

    fun encode(): JSONObject {
        checkNotes(notes)
        return JSONObject().put("version", if (revision == null) 1 else 2)
            .apply { if (revision != null) put("revision", revision.encode()) }
            .put("notes", JSONArray(notes.map { it.encode() }))
            .put("phrases", JSONObject(words.encode()).getJSONArray("phrases"))
    }

    companion object {
        fun decode(doc: JSONObject): SyncLibrary {
            val revision = when (doc.get("version")) {
                1 -> {
                    require(!doc.has("revision"))
                    null
                }
                2 -> SyncRevision.decode(doc.getJSONObject("revision"))
                else -> throw IllegalArgumentException("Unsupported sync version")
            }
            val phrases = JSONObject().put("sesle", 1).put("phrases", doc.getJSONArray("phrases"))
            return SyncLibrary(decodeNotes(doc.getJSONArray("notes")), Lexicon.decode(phrases.toString()), revision)
        }

        /** Deleting an unchanged entry on either device removes it. Never guess between two
         * different texts for a single trigger. Lexicon reports the conflict before any write. */
        fun merge(base: SyncLibrary, local: SyncLibrary, remote: SyncLibrary): SyncLibrary {
            base.verifySuccessor(remote)
            val common = base.words.phrases.toSet()
            val left = local.words.phrases.toSet()
            val right = remote.words.phrases.toSet()
            val merged = (left + right).filter { it !in common || it in left && it in right }
            val result = SyncLibrary(mergeNotes(base.notes, local.notes, remote.notes), Lexicon(merged))
            if (remote.revision != null && remote.sameData(result)) return remote
            return result.copy(revision = SyncRevision.next(remote, result))
        }
    }
}

internal class ChangedFile : Exception()

/** Document providers have no compare-and-swap operation. Check immediately before and after writing.
 * Only advance the device's merge base after the provider returns the complete new file. */
internal class SyncDocument(
    private val read: () -> ByteArray, private val write: (ByteArray) -> Unit
) {
    fun exchange(
        local: SyncLibrary, base: SyncLibrary, password: String, create: Boolean,
        pending: String? = null, prepare: ((String) -> Unit)? = null
    ): SyncLibrary {
        val before = read()
        if (create) require(before.isEmpty())
        val remote = if (create) SyncLibrary() else
            SyncLibrary.decode(JSONObject(SyncCipher.decrypt(before, password)))
        // A failed sync may already have published an edit. If the user subsequently
        // reverted it, a normal merge against the older base could erase that reversion.
        if (pending != null && pending != local.localFingerprint() &&
            !local.sameData(remote) && !base.sameData(remote)) throw StaleSnapshot()
        val merged = SyncLibrary.merge(base, local, remote)
        val after = if (merged.revision == remote.revision) null
            else SyncCipher.encrypt(merged.encode().toString(), password)
        if (after != null || !merged.sameData(local)) prepare?.invoke(local.localFingerprint())
        if (!before.contentEquals(read())) throw ChangedFile()
        if (after != null) {
            try {
                write(after)
                val observed = read()
                if (!observed.contentEquals(after)) throw ChangedFile()
            } catch (e: Exception) {
                // A short magic prefix could belong to any writer. Only attempt repair
                // when the full randomized header and every subsequent byte match.
                if (before.isNotEmpty()) runCatching {
                    val current = read()
                    if (SyncCipher.isIncompleteWrite(current, after) && current.contentEquals(read())) write(before)
                }
                throw e
            }
        }
        return merged
    }
}
