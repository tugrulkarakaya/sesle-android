package app.sesle

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject

internal data class SyncStatus(
    val time: Long, val notes: Int, val terms: Int, val snippets: Int,
    val legacy: Boolean = false
)
private data class Link(
    val uri: Uri, val password: String, val time: Long, val base: SyncLibrary, val pending: String? = null
) {
    fun encode() = JSONObject().put("uri", uri.toString()).put("password", password)
        .put("time", time).put("base", base.encode()).put("pending", pending).toString()

    fun status(): SyncStatus {
        val snippets = base.words.phrases.count { it.snippet }
        return SyncStatus(time, base.notes.size, base.words.phrases.size - snippets, snippets, base.revision == null)
    }
}

/** No Drive API token. The system picker grants access to just the chosen document. */
internal class DocumentSync(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val settings = SecretStore(app, "sync")
    private val journal = Journal(app)
    private val phrases = PhraseStore(app)

    private fun link(): Link? {
        val doc = JSONObject(settings.read() ?: return null)
        return Link(Uri.parse(doc.getString("uri")), doc.getString("password"), doc.getLong("time"),
            SyncLibrary.decode(doc.getJSONObject("base")), doc.opt("pending") as String?)
    }

    fun status(): SyncStatus? = link()?.status()

    fun disconnect() {
        val uri = runCatching { link()?.uri }.getOrNull()
        settings.clear()
        if (uri != null) release(uri)
    }

    private fun release(uri: Uri) {
        runCatching { resolver.releasePersistableUriPermission(uri, ACCESS) }
    }

    fun connect(uri: Uri, password: String, create: Boolean): SyncStatus {
        require(password.trim().length >= 12 && uri.scheme == "content" && link() == null)
        resolver.takePersistableUriPermission(uri, ACCESS)
        try {
            return sync(Link(uri, password, 0, SyncLibrary()), create)
        } catch (e: Exception) {
            release(uri)
            throw e
        }
    }

    fun syncNow(): SyncStatus = sync(requireNotNull(link()), false)

    private fun sync(link: Link, create: Boolean): SyncStatus {
        val local = SyncLibrary(journal.notes(), phrases.read())
        val file = SyncDocument(read = {
            requireNotNull(resolver.openInputStream(link.uri)).use {
                it.readNBytes(SyncCipher.MAX_BYTES + 1).also { bytes -> require(bytes.size <= SyncCipher.MAX_BYTES) }
            }
        }, write = { data ->
            requireNotNull(resolver.openOutputStream(link.uri, "wt")).use { it.write(data) }
        })
        val merged = file.exchange(local, link.base, link.password, create, link.pending) { fingerprint ->
            // The first connection has no merge base to replay on failure.
            if (link.time != 0L) settings.write(link.copy(pending = fingerprint).encode())
        }
        // All phrase mutations and sync operations share PhraseStore.worker. Notes also check
        // their preflight snapshot so a concurrent edit in the app cannot silently be overwritten.
        journal.replaceNotes(local.notes, merged.notes)
        if (local.words != merged.words) phrases.replace(local.words, merged.words)
        val updated = link.copy(base = merged, time = System.currentTimeMillis(), pending = null)
        settings.write(updated.encode())
        return updated.status()
    }

    companion object {
        const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
