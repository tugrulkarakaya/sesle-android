package app.sesle

import org.json.JSONObject
import org.json.JSONArray
import java.security.SecureRandom

internal enum class SharePart(val label: Int) {
    NOTES(R.string.journal_notes), DICTIONARY(R.string.lex_dictionary), SNIPPETS(R.string.lex_snippets)
}

/** A one-time copy has no sync ancestry and no access to history, preferences or credentials. */
internal object LibraryShare {
    private const val FORMAT = "sesle-library-share-1"
    const val MAX = 7 * 1024 * 1024

    fun select(local: SyncLibrary, parts: Set<SharePart>): SyncLibrary {
        val notes = if (SharePart.NOTES in parts) local.notes else emptyList()
        val words = local.words.phrases.filter {
            (if (it.snippet) SharePart.SNIPPETS else SharePart.DICTIONARY) in parts
        }

        return SyncLibrary(notes, Lexicon(words))
    }

    private val random = SecureRandom()
    private val prefix = "SESLECOPY1".toByteArray()

    class Contents(val library: SyncLibrary, val settings: TransferSettings?, val keys: List<TransferKey>)

    private const val ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    fun validCode(code: String) = when (code.length) {
        4 -> code.all { it in '0'..'9' }
        20 -> code.all { it in ALPHABET }
        else -> false
    }

    fun code(hasKeys: Boolean) = buildString {
        val symbols = if (hasKeys) ALPHABET else "0123456789"
        repeat(if (hasKeys) 20 else 4) { append(symbols[random.nextInt(symbols.length)]) }
    }

    fun seal(contents: Contents, code: String): ByteArray {
        val length = if (contents.keys.isEmpty()) 4 else 20
        require(code.length == length && validCode(code))
        val doc = JSONObject().put("format", FORMAT).put("library", contents.library.encode())
            .put("settings", contents.settings?.encode())
        if (contents.keys.isNotEmpty()) doc.put("keys", JSONArray(contents.keys.map { it.encode() }))
        val bytes = prefix + length.toByte() + SyncCipher.encrypt(doc.toString(), "Sesle-copy-v1/" + code)
        require(bytes.size <= MAX)
        return bytes
    }

    fun codeLength(bytes: ByteArray): Int {
        require(bytes.size in prefix.size + 55..MAX && prefix.indices.all { bytes[it] == prefix[it] })
        return bytes[prefix.size].toInt().also { require(it == 4 || it == 20) }
    }

    fun open(bytes: ByteArray, code: String): Contents {
        require(code.length == codeLength(bytes) && validCode(code))
        val raw = SyncCipher.decrypt(bytes.copyOfRange(prefix.size + 1, bytes.size), "Sesle-copy-v1/" + code)
        return parse(raw.toByteArray(), code.length == 20)
    }

    internal fun parse(bytes: ByteArray, protectedKeys: Boolean = false): Contents {
        require(bytes.size in 1..MAX)
        val json = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        require(json.getString("format") == FORMAT)
        val data = json.getJSONObject("library")
        require(data.get("version") == 1 && !data.has("revision"))
        val library = SyncLibrary.decode(data)
        val settings = if (json.has("settings")) TransferSettings.decode(json.getJSONObject("settings")) else null
        val keys = if (json.has("keys")) {
            require(protectedKeys)
            val items = json.getJSONArray("keys")
            require(items.length() in 1..7)
            List(items.length()) { TransferKey.decode(items.getJSONObject(it)) }.also { list ->
                require(list.distinctBy { it.provider }.size == list.size)
            }
        } else emptyList()
        require(settings != null || keys.isNotEmpty() || library.notes.isNotEmpty() || library.words.phrases.isNotEmpty())
        return Contents(library, settings, keys)
    }

    /** Repeated imports are idempotent. Refuse conflicting IDs or spelling rules before writing. */
    fun adding(local: SyncLibrary, incoming: SyncLibrary): SyncLibrary {
        val notes = (local.notes + incoming.notes).distinct()
        checkNotes(notes)
        return SyncLibrary(notes, Lexicon((local.words.phrases + incoming.words.phrases).distinct()))
    }
}
