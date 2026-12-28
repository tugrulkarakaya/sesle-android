package app.sesle

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import java.text.DateFormat
import java.util.Date

internal class SyncPanel(private val home: MainActivity) : ContextWrapper(home) {
    private val panels get() = home.dialogs
    private val files = DocumentSync(home)
    private fun s(id: Int) = getString(id)
    private val title get() = s(R.string.sync_title)

    fun open() = run(files::status)

    private fun run(job: () -> SyncStatus?, success: Boolean = false) {
        panels.panel(title) { dialog ->
            put(prose(s(R.string.sync_working)), top = 15)
            PhraseStore.worker.execute {
                val result = runCatching(job)
                home.runOnUiThread {
                    if (!panels.current(dialog)) return@runOnUiThread
                    result.onSuccess {
                        if (success) toast(s(R.string.sync_saved))
                        show(it)
                    }.onFailure(::error)
                }
            }
        }
    }

    private fun error(e: Throwable) {
        val message = when (e) {
            is StaleSnapshot -> R.string.sync_stale
            is SecurityException -> R.string.sync_no_access
            is ChangedFile, is ConcurrentModificationException -> R.string.sync_changed
            is DuplicatePhrase -> R.string.sync_conflict
            is LexiconFull, is NotebookFull -> R.string.sync_full
            else -> R.string.sync_error
        }
        panels.panel(title, panels::close) {
            put(prose(s(message), rust), top = 12)
            put(action(s(R.string.personal_retry)) { open() }, top = 16)
            put(action(s(R.string.sync_disconnect), true) { confirmDisconnect() }, top = 10)
        }
    }

    internal fun show(status: SyncStatus?) {
        panels.panel(title, panels::close) {
            put(prose(s(R.string.sync_scope)), top = 10)
            put(column().apply {
                background = shape(mint, 18)
                pad(15)
                if (status == null) put(label(s(R.string.sync_no_file), 16, ink, true))
                else {
                    val stamp = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT,
                        resources.configuration.locales[0]).format(Date(status.time))
                    put(label(getString(R.string.sync_success, stamp), 16, ink, true))
                    put(prose(getString(R.string.sync_counts, status.notes, status.terms, status.snippets), green, 14), top = 6)
                }
            }, top = 14)
            put(prose(s(R.string.sync_instructions)), top = 16)
            if (status?.legacy == true) put(prose(s(R.string.sync_upgrade), rust, 14), top = 10)
            if (status == null) {
                put(prose(s(R.string.sync_protection), dim, 14), top = 10)
                put(action(s(R.string.sync_new_file)) { pick(true) }, top = 17)
                put(action(s(R.string.sync_open), true) { pick(false) }, top = 10)
            } else {
                put(action(s(R.string.sync_now)) { run(files::syncNow, true) }, top = 17)
                put(action(s(R.string.sync_disconnect), true) { confirmDisconnect() }, top = 10)
            }
        }
    }

    private fun confirmDisconnect() {
        panels.panel(s(R.string.sync_disconnect), ::open) {
            put(prose(s(R.string.sync_forget)), top = 10)
            put(action(s(R.string.sync_disconnect)) { run({ files.disconnect(); null }) }, top = 16)
            put(action(s(R.string.home_cancel), true) { open() }, top = 10)
        }
    }

    @Suppress("DEPRECATION")
    private fun pick(create: Boolean) {
        val intent = Intent(if (create) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(if (create) "application/octet-stream" else "*/*")
            .addFlags(DocumentSync.ACCESS or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        if (create) intent.putExtra(Intent.EXTRA_TITLE, "Sesle.sesle")
        runCatching { home.startActivityForResult(intent, if (create) CREATE else OPEN) }.onFailure(::error)
    }

    fun onFile(code: Int, result: Int, uri: Uri?) {
        if (code !in listOf(CREATE, OPEN) || result != Activity.RESULT_OK || uri?.scheme != "content") return
        unlock(uri, code == CREATE)
    }

    internal fun unlock(uri: Uri, create: Boolean) {
        panels.panel(s(if (create) R.string.sync_new_file else R.string.sync_open), ::open) {
            put(prose(s(R.string.sync_protection)), top = 10)
            fun field(id: Int) = EditText(home).apply {
                setSingleLine()
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                hint = s(id)
                contentDescription = hint
                isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
                setHintTextColor(muted)
                setTextColor(ink)
                background = shape(white, 14, muted)
                textSize = 16f
                pad(13, 12)
            }
            val password = field(R.string.sync_password)
            val repeat = if (create) field(R.string.sync_confirm) else null
            put(password, top = 14)
            if (repeat != null) put(repeat, top = 10)
            put(prose(s(R.string.sync_instructions), dim, 14), top = 13)
            put(prose(s(R.string.sync_upgrade), rust, 14), top = 10)
            put(action(s(R.string.sync_now)) {
                val value = password.text.toString()
                if (value.trim().length < 12 || (repeat != null && value != repeat.text.toString())) {
                    password.error = s(R.string.sync_mismatch)
                    return@action
                }
                password.text.clear()
                repeat?.text?.clear()
                run({ files.connect(uri, value, create) }, true)
            }, top = 16)
        }
    }

    private companion object {
        const val CREATE = 40
        const val OPEN = 41
    }
}
