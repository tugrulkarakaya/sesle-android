package app.sesle

import android.content.ClipboardManager
import android.content.ContextWrapper
import android.content.Intent
import android.text.InputType
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import app.sesle.speech.Provider
import android.net.Uri
import android.widget.TextView

internal const val IMPORT_COPY = 46

internal class SharePanel(private val home: MainActivity) : ContextWrapper(home) {
    private val back: () -> Unit = { open() }
    fun open() {
        panels.panel(text(R.string.transfer), panels::close) { dialog ->
            put(prose(text(R.string.transfer_hint)), top = 10)
            put(action(text(R.string.transfer_share)) { choose() }, top = 16)
            put(action(text(R.string.transfer_import), true) { pick() }, top = 8)
            val again = action(text(R.string.transfer_again), true) {
                work(recent::read) { code -> if (code != null) ready(null, code) else open() }
            }.apply { visibility = View.GONE }
            put(again, top = 8)
            PhraseStore.worker.execute {
                if (recent.read() != null) home.runOnUiThread {
                    if (panels.current(dialog)) again.visibility = View.VISIBLE
                }
            }
        }
    }

    private val recent = RecentCode(SecretStore(home, "last.transfer"))
    private var scan: ((String) -> Unit)? = null
    fun scanned(code: String?) {
        val callback = scan
        scan = null
        if (code != null) callback?.invoke(code)
    }
    private val prefs get() = home.prefs
    private val panels get() = home.dialogs
    private fun local() = SyncLibrary(Journal(home).notes(), PhraseStore(home).read())
    private fun text(id: Int) = home.getString(id)
    private fun counts(snapshot: SyncLibrary): String {
        val snippets = snapshot.words.phrases.count { it.snippet }
        return home.getString(R.string.sync_counts, snapshot.notes.size, snapshot.words.phrases.size - snippets, snippets)
    }

    private fun <T> work(task: () -> T, done: (T) -> Unit) {
        panels.panel(text(R.string.transfer), back) { dialog ->
            put(prose(text(R.string.transfer_work)), top = 12)
            PhraseStore.worker.execute {
                val result = runCatching(task)
                home.runOnUiThread {
                    if (!panels.current(dialog)) return@runOnUiThread
                    result.onSuccess(done).onFailure { problem ->
                        val message = when (problem) {
                            is DuplicatePhrase -> R.string.sync_conflict
                            is NotebookFull, is LexiconFull -> R.string.sync_full
                            else -> R.string.transfer_error
                        }
                        panels.panel(text(R.string.transfer), back) {
                            put(prose(text(message), rust), top = 14)
                        }
                    }
                }
            }
        }
    }

    fun choose() = work(::local) { select(it, Provider.entries.filter(prefs::connected)) }

    internal fun select(library: SyncLibrary, providers: List<Provider>) {
        panels.panel(text(R.string.transfer_share), back) {
            put(prose(text(R.string.transfer_scope)), top = 10)
            val selected = mutableSetOf<SharePart>()
            val keys = mutableSetOf<Provider>()
            var settings = false
            val hint = prose(text(R.string.transfer_short), rust, 14)
            val next = action(text(R.string.transfer_next)) {
                val parts = selected.toSet()
                val services = keys.toSet()
                val code = LibraryShare.code(services.isNotEmpty())
                work({
                    val copy = LibraryShare.Contents(LibraryShare.select(library, parts),
                        if (settings) TransferSettings.from(prefs) else null, services.map(prefs::transferKey))
                    LibraryShare.seal(copy, code).also { recent.remember(code) }
                }) { bytes -> ready(bytes, code) }
            }
            fun refresh() {
                next.isEnabled = selected.isNotEmpty() || keys.isNotEmpty() || settings
                next.alpha = if (next.isEnabled) 1f else 0.45f
                hint.text = text(if (keys.isEmpty()) R.string.transfer_short else R.string.transfer_long)
            }
            val counts = listOf(library.notes.size, library.words.phrases.count { !it.snippet },
                library.words.phrases.count { it.snippet })
            for ((index, part) in SharePart.entries.withIndex()) {
                val count = counts[index]
                put(switchRow(text(part.label) + " · " + count, false) { on ->
                    if (on) selected.add(part) else selected.remove(part)
                    refresh()
                }.apply { isEnabled = count > 0; if (!isEnabled) alpha = 0.5f }, top = 8)
            }
            put(switchRow(text(R.string.transfer_settings), false) { settings = it; refresh() }, top = 8)
            if (providers.isNotEmpty()) {
                put(switchRow(text(R.string.transfer_keys), false) { on ->
                    if (on) keys.addAll(providers) else keys.clear()
                    refresh()
                }, top = 8)
                put(prose(providers.joinToString(" · ") { it.title }, dim, 14), top = 6)
            }
            refresh()
            put(hint, top = 14)
            put(next, top = 12)
        }
    }

    private fun codeButton(code: String) = column().apply {
        val copy = getString(R.string.transfer_copy_code)
        val caption = label(copy, 14, green, true)
        background = shape(mint, 18)
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        pad(8, 10)
        put(label(code.chunked(5).joinToString(" "), if (code.length == 4) 32 else 19, ink, true).apply {
            gravity = Gravity.CENTER
        })
        put(row().apply {
            gravity = Gravity.CENTER
            put(icon(R.drawable.copy, green), 17, 17)
            put(caption, WRAP, left = 6)
        }, top = 5)
        contentDescription = copy
        val reset = Runnable { caption.text = copy }
        press {
            runCatching { home.copyPrivate(code) }
                .onSuccess {
                    caption.setText(R.string.home_copied)
                    caption.removeCallbacks(reset)
                    caption.postDelayed(reset, 1800)
                }
                .onFailure { home.toast(getString(R.string.overlay_copy_failed)) }
        }
    }

    internal fun ready(bytes: ByteArray?, code: String) {
        panels.panel(text(R.string.transfer_code), back) {
            put(android.widget.ImageView(home).apply {
                setImageBitmap(transferQr(code))
                contentDescription = getString(R.string.transfer_code)
            }, h = 184, top = 8)
            put(codeButton(code), top = 12)
            put(prose(text(R.string.transfer_guide)), top = 16)
            put(prose(text(R.string.transfer_expiry), dim, 14), top = 10)
            if (bytes == null) put(action(text(R.string.transfer_forget), true) {
                work(recent::forget) { back() }
            }, top = 12)
            else put(action(text(R.string.transfer_share)) {
                runCatching {
                    val intent = ShareProvider.send(home, bytes)
                    home.startActivity(Intent.createChooser(intent, text(R.string.transfer_share)))
                }.onFailure { home.toast(text(R.string.transfer_error)) }
            }, top = 18)
            put(action(text(R.string.personal_done), true, back), top = 8)
        }
    }

    @Suppress("DEPRECATION")
    fun pick() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { home.startActivityForResult(intent, IMPORT_COPY) }
            .onFailure { home.toast(text(R.string.transfer_error)) }
    }

    fun receive(uri: Uri) = work({
        requireNotNull(home.contentResolver.openInputStream(uri)).use {
            it.readNBytes(LibraryShare.MAX + 1).also { bytes -> LibraryShare.codeLength(bytes) }
        }
    }) { unlock(it) }

    private fun normalizeCode(value: CharSequence) = value.toString()
        .filterNot { it.isWhitespace() || it == '-' }.uppercase()

    // Read only on a user tap. Never resolve clipboard URIs or paste a partial key.
    private fun pastedCode(size: Int): String? = runCatching {
        val clip = home.getSystemService(ClipboardManager::class.java).primaryClip ?: return null
        if (clip.itemCount != 1) return null
        val input = clip.getItemAt(0).text ?: return null
        if (input.length > 128) return null
        normalizeCode(input).takeIf { it.length == size && LibraryShare.validCode(it) }
    }.getOrNull()

    internal fun unlock(bytes: ByteArray, retry: Boolean = false) {
        val size = LibraryShare.codeLength(bytes)
        panels.panel(text(R.string.transfer_import), back) { dialog ->
            put(prose(text(R.string.transfer_enter)), top = 12)
            val field = EditText(home).apply {
                setSingleLine()
                inputType = if (size == 4) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                    else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                filters = arrayOf(InputFilter.LengthFilter(if (size == 4) 4 else 23))
                hint = getString(R.string.transfer_code)
                contentDescription = getString(R.string.transfer_code)
                isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
                setHintTextColor(muted)
                setTextColor(ink)
                background = shape(white, 14, muted)
                gravity = Gravity.CENTER
                textSize = 20f
                pad(10, 14)
            }
            val scanButton = action(text(R.string.transfer_scan), true) {
                scan = { value ->
                    if (panels.current(dialog)) {
                        if (value.length == size) {
                            field.setText(value)
                            dialog.window?.decorView?.findViewWithTag<View>("review-copy")?.performClick()
                        } else field.error = text(R.string.transfer_retry)
                    }
                }
                @Suppress("DEPRECATION")
                home.startActivityForResult(Intent(home, TransferScanner::class.java), SCAN_COPY)
            }
            dialog.setOnDismissListener { scan = null }
            val paste = action(text(R.string.transfer_paste_code), true) {
                val code = pastedCode(size)
                if (code == null) {
                    home.toast(text(R.string.transfer_paste_invalid))
                } else {
                    field.error = null
                    field.setText(code)
                    field.setSelection(code.length)
                }
            }
            put(row().apply {
                put(scanButton, 0, FILL, 1f)
                put(paste, 0, FILL, 1f, left = 8)
            }, top = 12)
            put(field, top = 14)
            if (retry) put(prose(text(R.string.transfer_retry), rust), top = 10)
            put(action(text(R.string.transfer_preview)) {
                val code = normalizeCode(field.text)
                if (code.length != size || !LibraryShare.validCode(code)) {
                    field.error = text(R.string.transfer_retry)
                    return@action
                }
                field.text.clear()
                work({ runCatching { LibraryShare.open(bytes, code) }.getOrNull() }) { copy ->
                    if (copy == null) unlock(bytes, true) else work({
                        val before = local()
                        before to LibraryShare.adding(before, copy.library)
                    }) { (before, after) -> review(before, after, copy) }
                }
            }.apply { tag = "review-copy" }, top = 14)
        }
    }

    internal fun review(before: SyncLibrary, after: SyncLibrary, copy: LibraryShare.Contents) {
        val added = SyncLibrary(after.notes - before.notes.toSet(),
            Lexicon(after.words.phrases - before.words.phrases.toSet()))
        val hasNew = added.notes.isNotEmpty() || added.words.phrases.isNotEmpty()
        val (existing, fresh) = copy.keys.partition { prefs.connected(it.provider) }
        val options = copy.settings
        panels.panel(text(R.string.transfer_preview), back) {
            if (!hasNew && options == null && copy.keys.isEmpty()) {
                put(prose(text(R.string.transfer_nothing)), top = 12)
            } else {
                put(prose(text(R.string.transfer_review)), top = 12)
                if (hasNew) put(label(counts(added), 16, ink, true), top = 12)
                var applySettings = false
                val selected = mutableSetOf<TransferKey>()
                val add = action(text(R.string.transfer_add)) {
                    work({
                        check(local() == before)
                        if (before.notes != after.notes) Journal(home).replaceNotes(before.notes, after.notes)
                        if (before.words != after.words) PhraseStore(home).replace(before.words, after.words)
                        prefs.importTransfer(options.takeIf { applySettings }, selected.toList(),
                            existing.map { it.provider }.toSet())
                    }) {
                        home.refreshPage()
                        home.toast(text(R.string.transfer_done))
                        back()
                    }
                }
                fun refresh() {
                    add.isEnabled = hasNew || applySettings || selected.isNotEmpty()
                    add.alpha = if (add.isEnabled) 1f else 0.45f
                }
                if (options != null) {
                    put(switchRow(text(R.string.transfer_apply), false) { applySettings = it; refresh() }, top = 12)
                    val details = listOf(options.speech.title, options.language.label(home),
                        text(R.string.home_smart_edit) + " · " + text(if (options.smart) R.string.nav_on else R.string.nav_off))
                    put(prose(details.joinToString(" · "), dim, 14), top = 8)
                    for ((task, route) in options.writers) {
                        put(prose(text(task.label) + " · " + route.summary, dim, 14), top = 4)
                    }
                }
                fun keyGroup(label: Int, entries: List<TransferKey>) {
                    if (entries.isEmpty()) return
                    put(switchRow(text(label), false) { on ->
                        if (on) selected.addAll(entries) else selected.removeAll(entries.toSet())
                        refresh()
                    }, top = 12)
                    put(prose(entries.joinToString(" · ") { it.host ?: it.provider.title }, dim, 14), top = 5)
                }
                keyGroup(R.string.transfer_new, fresh)
                keyGroup(R.string.transfer_replace, existing)
                if (copy.keys.any { it.host != null }) put(prose(text(R.string.transfer_worker), rust, 14), top = 6)
                refresh()
                put(add, top = 14)
            }
            put(action(text(R.string.home_cancel), true, back), top = 8)
        }
    }
}
