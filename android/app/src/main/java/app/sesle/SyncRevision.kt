package app.sesle

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

internal class StaleSnapshot : Exception()

private const val MAX_REVISIONS = 512
private const val MAX_REMOVALS = 4096
private val fingerprint = Regex("[0-9a-f]{64}")

@OptIn(ExperimentalStdlibApi::class)
private fun String.fingerprint(): String =
    MessageDigest.getInstance("SHA-256").digest(toByteArray()).toHexString()

/** Remember what was on this device before a possibly interrupted two-way write. */
internal fun SyncLibrary.localFingerprint() = copy(revision = null).encode().toString().fingerprint()

// Phrases have no persistent ID. Identify an exact removed entry without storing its text.
// Triggers cannot contain a NUL. The flag and trigger delimit the remaining free-form value.
private fun Phrase.marker() = "$snippet\u0000$trigger\u0000$value".fingerprint()

private fun SyncLibrary.removalsSince(previous: SyncLibrary): Set<String> = buildSet {
    val remaining = notes.mapTo(hashSetOf()) { it.id }
    for (note in previous.notes) if (note.id !in remaining) add(note.id)
    for (phrase in previous.words.phrases - words.phrases.toSet()) add(phrase.marker())
}

internal data class SyncChange(val id: String, val removed: Set<String>) {
    init {
        require(uuidPattern.matches(id))
        require(removed.all { uuidPattern.matches(it) || fingerprint.matches(it) })
    }
}

/** Oldest first. A counter alone cannot tell apart two writers starting at the same file. */
internal data class SyncRevision(val generation: Long, val changes: List<SyncChange>) {
    init {
        require(changes.size in 1..MAX_REVISIONS && generation >= changes.size)
        require(changes.distinctBy { it.id }.size == changes.size)
        require(changes.sumOf { it.removed.size } <= MAX_REMOVALS)
    }

    fun encode(): JSONObject = JSONObject().put("generation", generation)
        .put("changes", JSONArray(changes.map {
            JSONObject().put("id", it.id).put("removed", JSONArray(it.removed))
        }))

    companion object {
        fun decode(doc: JSONObject): SyncRevision {
            val generation = doc.get("generation")
            require(generation is Int || generation is Long)
            val array = doc.getJSONArray("changes")
            require(array.length() in 1..MAX_REVISIONS)
            var remaining = MAX_REMOVALS
            val changes = List(array.length()) { i ->
                val item = array.getJSONObject(i)
                val removed = item.getJSONArray("removed")
                require(removed.length() <= remaining)
                remaining -= removed.length()
                val markers = List(removed.length()) { removed.get(it) as String }.toSet()
                require(markers.size == removed.length())
                SyncChange(item.get("id") as String, markers)
            }
            return SyncRevision((generation as Number).toLong(), changes)
        }

        fun next(previous: SyncLibrary, updated: SyncLibrary): SyncRevision {
            val prior = previous.revision
            val change = SyncChange(UUID.randomUUID().toString(), updated.removalsSince(previous))
            val history = prior?.changes.orEmpty() + change
            // Drop whole revisions only. A device outside this window must stop, never guess.
            var start = (history.size - MAX_REVISIONS).coerceAtLeast(0)
            var count = history.drop(start).sumOf { it.removed.size }
            while (count > MAX_REMOVALS) count -= history[start++].removed.size
            return SyncRevision(Math.addExact(prior?.generation ?: 0L, 1L), history.drop(start))
        }
    }
}

/** Validate before deriving any deletion, including when there are unsent local edits. */
internal fun SyncLibrary.verifySuccessor(remote: SyncLibrary) {
    val prior = revision
    if (prior == null) {
        // First connection (empty base), or a legacy link with no ordering information.
        if (!remote.notes.containsAll(notes) || !remote.words.phrases.containsAll(words.phrases))
            throw StaleSnapshot()
        return
    }

    val current = remote.revision ?: throw StaleSnapshot()
    val distance = current.generation - prior.generation
    if (distance < 0 || distance >= current.changes.size) throw StaleSnapshot()
    val index = current.changes.lastIndex - distance.toInt()
    if (current.changes[index] != prior.changes.last()) throw StaleSnapshot()
    if (distance == 0L) {
        if (!sameData(remote)) throw StaleSnapshot()
        return
    }

    val removals = current.changes.drop(index + 1).flatMapTo(hashSetOf()) { it.removed }
    if (!removals.containsAll(remote.removalsSince(this))) throw StaleSnapshot()
}
