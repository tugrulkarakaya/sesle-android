package app.sesle

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.net.Uri
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout

internal fun MainActivity.searchField(title: String, changed: (String) -> Unit) =
    phraseField(title).apply {
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_ACTION_SEARCH
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = changed(s.toString())
            override fun afterTextChanged(s: Editable?) {}
        })
    }

private fun MainActivity.phraseField(title: String, initial: String = "", multiline: Boolean = false) =
    EditText(this).apply {
        setSingleLine(!multiline)
        if (multiline) { minLines = 3; maxLines = 8 }
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            (if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        hint = title
        contentDescription = title
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
        setHintTextColor(muted)
        setTextColor(ink)
        setText(initial)
        background = shape(white, 14, muted)
        textSize = 16f
        minimumHeight = dp(50)
        pad(13, 11)
    }

/** Every edit is explicit. A write error leaves the filled form in place. */
internal class PhrasePanel(private val home: MainActivity) {
    private val store = PhraseStore(home)
    private val panels get() = home.dialogs

    private var filter = ""
    var selectedSnippets = false
    private fun <T> work(dialog: Dialog, task: () -> T, failed: () -> Unit = {}, success: (T) -> Unit) {
        PhraseStore.worker.execute {
            val result = runCatching(task)
            home.runOnUiThread {
                if (!panels.current(dialog)) return@runOnUiThread
                result.onSuccess(success).onFailure {
                    home.toast(home.getString(R.string.lex_failure))
                    failed()
                }
            }
        }
    }

    fun open(snippets: Boolean = false) = with(home) {
        filter = ""
        selectedSnippets = snippets
        panels.panel(getString(if (snippets) R.string.lex_snippets else R.string.lex_dictionary)) { dialog ->
            put(prose(getString(R.string.lex_loading)), top = 12)
            work(dialog, store::read, panels::close) { show(it, snippets) }
        }
    }

    internal fun show(book: Lexicon, snippets: Boolean): Unit = with(home) {
        if (selectedSnippets != snippets) filter = ""
        selectedSnippets = snippets
        val title = if (snippets) R.string.lex_snippets else R.string.lex_dictionary
        panels.panel(getString(title)) {
            val results = column()
            fun render(query: String) {
                filter = query
                results.removeAllViews()
                val matches = book.search(snippets, query)
                if (matches.isEmpty()) {
                    val hint = when {
                        query.isNotBlank() -> R.string.lex_empty
                        snippets -> R.string.lex_sample_snippet
                        else -> R.string.lex_sample_word
                    }
                    results.put(prose(getString(hint), green).apply {
                        pad(15)
                        background = shape(mint, 15)
                    }, top = 12)
                } else {
                    results.put(column().apply {
                        background = shape(white, 18)
                        for ((index, item) in matches.withIndex()) {
                            if (index > 0) divider(15)
                            put(row().apply {
                                pad(14, 13)
                                minimumHeight = dp(52)
                                put(column().apply {
                                    put(label(if (snippets) item.trigger else item.value, 16, ink, true))
                                    if (snippets || item.trigger != item.value) {
                                        put(prose(if (snippets) item.value else item.trigger, dim, 14).apply {
                                            maxLines = 2
                                            ellipsize = android.text.TextUtils.TruncateAt.END
                                        }, top = 3)
                                    }
                                }, 0, weight = 1f)
                                put(icon(R.drawable.right, dim), 18, 18, left = 5)
                                press { edit(book, snippets, item) }
                            })
                        }
                    }, top = 12)
                }
            }
            put(prose(getString(if (snippets) R.string.lex_snippet_hint else R.string.lex_word_hint)), top = 9)
            put(primary(getString(if (snippets) R.string.lex_new_snippet else R.string.lex_new_word),
                R.drawable.add) { edit(book, snippets, null) }, top = 16)
            if (book.phrases.any { it.snippet == snippets }) {
                put(searchField(getString(R.string.lex_search), ::render).apply {
                    if (filter.isNotEmpty()) { setText(filter); setSelection(filter.length) }
                }, top = 12)
            } else filter = ""
            put(results)
            render(filter)
            if (book.phrases.isNotEmpty()) put(action(getString(R.string.lex_try), true) { preview(book, snippets) }, top = 12)
            put(action(getString(R.string.lex_transfer), true) { transfer(book, snippets) }, top = 10)
        }
    }

    private fun edit(book: Lexicon, snippets: Boolean, before: Phrase?, draft: Pair<String, String>? = null): Unit = with(home) {
        val title = when {
            before != null -> R.string.lex_edit
            snippets -> R.string.lex_new_snippet
            else -> R.string.lex_new_word
        }
        val back = { show(book, snippets) }
        lateinit var first: EditText
        lateinit var second: EditText
        val initial = if (snippets) before?.trigger.orEmpty() to before?.value.orEmpty()
            else before?.value.orEmpty() to before?.trigger?.takeIf { it != before.value }.orEmpty()
        fun fields() = first.text.toString() to second.text.toString()
        fun restore() = edit(book, snippets, before, fields())
        fun leave(exit: () -> Unit) {
            if (fields() == initial) return exit()
            panels.panel(getString(R.string.nav_discard), ::restore, ::restore) {
                put(prose(getString(R.string.nav_discard_detail)), top = 12)
                put(action(getString(R.string.nav_continue_edit), onTap = ::restore), top = 16)
                put(action(getString(R.string.nav_discard_action), true, exit).apply { setTextColor(rust) }, top = 10)
            }
        }
        panels.panel(getString(title), { leave(back) }, { leave(panels::close) }) { dialog ->
            fun field(id: Int, initial: String?, multi: Boolean = false): EditText {
                put(label(getString(id), 15, ink, true), top = 16)
                return phraseField(getString(id), initial.orEmpty(), multi).also { put(it, top = 6) }
            }
            val (a, b) = draft ?: initial
            first = field(if (snippets) R.string.lex_trigger else R.string.lex_term, a)
            second = field(if (snippets) R.string.lex_text else R.string.lex_alias, b, snippets)
            put(prose(getString(if (snippets) R.string.lex_sample_snippet else R.string.lex_sample_word), dim, 14), top = 12)
            val error = prose("", rust, 14).apply {
                visibility = View.GONE
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            put(error, top = 10)
            put(action(getString(R.string.lex_save)) {
                val a = first.text.toString().trim()
                val b = second.text.toString().trim()
                val next = try {
                    book.update(before, if (snippets) Phrase(a, b, true) else Phrase(b.ifEmpty { a }, a, false))
                } catch (e: Exception) {
                    error.text = getString(when (e) {
                        is DuplicatePhrase -> R.string.lex_duplicate
                        is LexiconFull -> R.string.lex_full
                        else -> R.string.lex_invalid
                    })
                    error.visibility = View.VISIBLE
                    return@action
                }
                work(dialog, { store.replace(book, next) }) {
                    filter = ""
                    show(next, snippets)
                }
            }, top = 16)
            if (before != null) put(action(getString(R.string.lex_delete), true) {
                panels.panel(getString(R.string.lex_delete_confirm), ::restore, ::restore) { confirm ->
                    put(prose(before.trigger), top = 12)
                    put(primary(getString(R.string.lex_delete), R.drawable.trash, rust, white) {
                        val next = book.update(before, null)
                        work(confirm, { store.replace(book, next) }) { show(next, snippets) }
                    }, top = 16)
                    put(action(getString(R.string.home_cancel), true) { restore() }, top = 10)
                }
            }.apply { setTextColor(rust) }, top = 10)
        }
    }

    private fun preview(book: Lexicon, snippets: Boolean) = with(home) {
        panels.panel(getString(R.string.lex_try), { show(book, snippets) }) {
            put(prose(getString(R.string.lex_local)), top = 12)
            val output = prose("", ink, 17).apply {
                pad(16)
                background = shape(mint, 16)
                visibility = View.GONE
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            put(searchField(getString(R.string.lex_trigger)) {
                output.visibility = if (it.isBlank()) View.GONE else View.VISIBLE
                output.text = book.expand(it.take(500), prefs.spokenLanguage)
            }, top = 12)
            put(output, top = 12)
        }
    }

    @Suppress("DEPRECATION")
    private fun transfer(book: Lexicon, snippets: Boolean) = with(home) {
        panels.panel(getString(R.string.lex_transfer), { show(book, snippets) }) {
            put(prose(getString(R.string.lex_transfer_info)), top = 12)
            fun picker(code: Int) {
                val intent = Intent(if (code == EXPORT) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                if (code == EXPORT) intent.putExtra(Intent.EXTRA_TITLE, "sesle.json")
                runCatching { startActivityForResult(intent, code) }.onFailure { toast(getString(R.string.lex_failure)) }
            }
            if (book.phrases.isNotEmpty()) put(action(getString(R.string.lex_export)) { picker(EXPORT) }, top = 14)
            put(action(getString(R.string.lex_import), true) { picker(IMPORT) }, top = 10)
        }
    }

    fun onFile(code: Int, result: Int, uri: Uri?) = with(home) {
        if (code !in listOf(EXPORT, IMPORT) || result != Activity.RESULT_OK || uri?.scheme != "content") return@with
        val snippets = selectedSnippets
        val back = { open(snippets) }
        panels.panel(getString(R.string.lex_transfer), back) { dialog ->
            put(prose(getString(R.string.lex_loading)), top = 12)
            work(dialog, {
                val old = store.read()
                if (code == EXPORT) {
                    requireNotNull(contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(old.encode()) }
                    old to null
                } else {
                    val bytes = requireNotNull(contentResolver.openInputStream(uri)).use { it.readNBytes(4_000_001) }
                    require(bytes.size <= 4_000_000)
                    old to Lexicon.decode(bytes.toString(Charsets.UTF_8))
                }
            }, back) { (old, imported) ->
                if (imported == null) {
                    transfer(old, snippets)
                    toast(getString(R.string.lex_exported))
                } else review(old, imported)
            }
        }
    }

    private fun review(old: Lexicon, incoming: Lexicon) = with(home) {
        val (merged, added) = old.merge(incoming)
        val snippets = selectedSnippets
        val back = { transfer(old, snippets) }
        panels.panel(getString(R.string.lex_import), back) { dialog ->
            put(prose(getString(R.string.lex_preview, added.size, incoming.phrases.size - added.size)), top = 14)
            for (item in added) {
                put(label(item.trigger, 15, ink, true), top = 14)
                put(prose(item.value), top = 4)
            }
            if (added.isNotEmpty()) put(action(getString(R.string.lex_import)) {
                work(dialog, { store.replace(old, merged) }) { show(merged, snippets) }
            }, top = 16)
            put(action(getString(R.string.home_cancel), true, back), top = 10)
        }
    }

    private companion object {
        const val EXPORT = 30
        const val IMPORT = 31
    }
}
