package app.sesle

import org.json.JSONArray

internal val uuidPattern = Regex("[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}")

internal fun checkNotes(items: List<JournalItem>) {
    if (items.size > MAX_NOTES) throw NotebookFull()
    val ids = mutableSetOf<String>()
    for (item in items) require(uuidPattern.matches(item.id) && item.time >= 0 && ids.add(item.id))
}

internal fun decodeNotes(text: String): List<JournalItem> = decodeNotes(JSONArray(text))

internal fun decodeNotes(array: JSONArray): List<JournalItem> {
    if (array.length() > MAX_NOTES) throw NotebookFull()
    return List(array.length()) { i ->
        val obj = array.getJSONObject(i)
        val time = obj.get("time")
        require(time is Long || time is Int)
        JournalItem(obj.get("text") as String, (time as Number).toLong(), obj.get("pinned") as Boolean,
            obj.get("id") as String)
    }.also(::checkNotes)
}

private fun JournalItem.sameContent(other: JournalItem?) =
    other != null && text == other.text && pinned == other.pinned

/** Keep UUID version and variant intact while probing deterministic spare suffixes. */
private fun JournalItem.conflictId(slot: Long) =
    id.dropLast(8) + (id.takeLast(8).toLong(16) xor slot).toString(16).padStart(8, '0')

/** Merge by ID. A deletion wins over an unchanged copy, but never over an edit. */
internal fun mergeNotes(
    base: List<JournalItem>, local: List<JournalItem>, remote: List<JournalItem>
): List<JournalItem> {
    listOf(base, local, remote).forEach(::checkNotes)
    val before = base.associateBy { it.id }
    val left = local.associateBy { it.id }
    val right = remote.associateBy { it.id }
    val merged = mutableMapOf<String, JournalItem>()
    val conflicts = mutableListOf<JournalItem>()
    for (id in (left.keys + right.keys).sorted()) {
        val b = before[id]
        val l = left[id]
        val r = right[id]
        if (l == null || r == null) {
            val survivor = l ?: requireNotNull(r)
            if (!survivor.sameContent(b)) merged[id] = survivor
            continue
        }
        val text = when {
            l.text == r.text -> l.text
            b?.text == l.text -> r.text
            b?.text == r.text -> l.text
            else -> null
        }
        if (text != null) {
            val pin = if (l.pinned == r.pinned) l.pinned else b?.pinned != true
            merged[id] = JournalItem(text, maxOf(l.time, r.time), pin, id)
        } else {
            val first = l.time > r.time || (l.time == r.time && l.text > r.text)
            merged[id] = if (first) l else r
            conflicts.add(if (first) r else l)
        }
    }
    for (copy in conflicts) {
        var slot = 1L
        while (true) {
            val id = copy.conflictId(slot++)
            val existing = merged[id]
            if (existing == null) {
                merged[id] = copy.copy(id = id)
                break
            }
            if (copy.sameContent(existing)) break
        }
    }
    if (merged.size > MAX_NOTES) throw NotebookFull()
    return merged.values.sortedBy { it.id }
}
