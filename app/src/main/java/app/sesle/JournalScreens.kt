package app.sesle

import android.app.Dialog
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

internal fun MainActivity.saveNote(text: String) = archive.compose(text)

// Retained only in memory on configuration changes, with no view or activity references.
internal data class NoteDraft(
    val old: JournalItem? = null, val initial: String = old?.text.orEmpty(),
    val fromHistory: JournalItem? = null, val historyChanged: Boolean = false,
    val text: String = initial, val pinned: Boolean = old?.pinned ?: false,
    val start: Int = text.length, val end: Int = start
)

internal class JournalScreens(
    private val home: MainActivity,
    private val recorder: (Listener) -> RecordingControls = {
        Dictation(home.applicationContext, it, saveTranscript = false)
    },
    private val submit: ((JournalState) -> JournalState, (Result<JournalState>) -> Unit) -> Unit =
        { change, reply -> Journal(home).submit(change, reply) }
) : ContextWrapper(home) {
    private val panels get() = home.dialogs
    private val locale get() = resources.configuration.locales[0]
    private val day by lazy { DateFormat.getDateInstance(DateFormat.MEDIUM, locale) }
    private val timeOfDay by lazy { DateFormat.getTimeInstance(DateFormat.SHORT, locale) }
    private val stamp by lazy { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale) }
    private fun s(id: Int) = getString(id)

    // The activity can retain the selected section. Queries live only in this screen instance.
    internal var showingNotes = false
    private class Filter(var query: String = "", var limit: Int = PAGE_SIZE)
    private val historyFilter = Filter()
    private val notesFilter = Filter()
    private var request = 0L

    fun renderPage(body: LinearLayout, onReady: () -> Unit) {
        val ticket = ++request
        val target = column()
        body.put(target)
        target.put(prose(s(R.string.journal_loading)), top = 14)
        submit({ it }) { result ->
            if (ticket != request || target.parent !== body || !home.isPageCurrent(body)) return@submit
            target.removeAllViews()
            result.onSuccess { target.render(it) }.onFailure {
                target.put(prose(s(R.string.journal_error), rust), top = 14)
                target.put(action(s(R.string.personal_retry), onTap = { home.refreshPage() }), top = 12)
            }
            onReady()
        }
    }

    private fun LinearLayout.render(state: JournalState) {
        val section = column()
        put(tabs(s(R.string.journal_history), s(R.string.journal_notes), showingNotes) { notes ->
            showingNotes = notes
            section.renderSection(state)
        }, top = 12)
        put(section)
        section.renderSection(state)
    }

    private fun LinearLayout.renderSection(state: JournalState) {
        removeAllViews()
        val history = !showingNotes
        val filter = if (history) historyFilter else notesFilter
        val rows = column()
        val populated = if (history) state.historyEnabled && state.history.isNotEmpty() else state.notes.isNotEmpty()

        if (!history) {
            put(primary(s(R.string.journal_new), R.drawable.add) {
                editor(NoteDraft())
            }, top = 14)
        }
        if (populated) {
            put(search(filter) { rows.entries(state, history, filter) }, top = 14)
        } else {
            filter.query = ""
            filter.limit = PAGE_SIZE
        }
        if (history) {
            val manage = if (state.historyEnabled) R.string.journal_manage else R.string.journal_enable
            val stacked = resources.configuration.run { screenWidthDp < 350 || fontScale > 1.2f }
            put((if (stacked) column() else row()).apply {
                fun shortcut(image: Int, title: Int, tap: () -> Unit) {
                    val link = row().apply {
                        minimumHeight = dp(48)
                        gravity = Gravity.CENTER
                        pad(4, 6)
                        put(icon(image, green), 18, 18)
                        put(label(s(title), 14, green, true).apply { gravity = Gravity.CENTER }, WRAP, left = 7)
                        contentDescription = s(title)
                        press(onTap = tap)
                    }
                    if (stacked) put(link) else put(link, 0, weight = 1f)
                }
                shortcut(R.drawable.shield, manage) { historySettings(state.historyEnabled) }
                shortcut(R.drawable.waveform, R.string.journal_stats) { stats(state) }
            }, top = if (populated) 4 else 10)
        }
        put(rows)
        if (populated) {
            rows.entries(state, history, filter)
        } else {
            val message = when {
                !history -> R.string.journal_empty
                !state.historyEnabled -> R.string.journal_off
                else -> R.string.journal_waiting
            }
            rows.put(column().apply {
                background = shape(white, 24, rule)
                gravity = Gravity.CENTER_HORIZONTAL
                pad(24, 28)
                put(ImageView(context).apply {
                    setImageResource(R.drawable.archive_empty)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, 156, 104)
                put(label(s(message), 18, ink, true).apply {
                    gravity = Gravity.CENTER
                    setLineSpacing(0f, 1.14f)
                }, top = 16)
                if (!history || state.historyEnabled) {
                    val help = if (history) s(R.string.journal_scope) else s(R.string.journal_private)
                    put(prose(help, dim, 14).apply { gravity = Gravity.CENTER }, top = 9)
                }
            }, top = if (history) 8 else 16)
        }
    }

    private fun field(search: Boolean, initial: String) = EditText(home).apply {
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
        inputType = InputType.TYPE_CLASS_TEXT or if (search) InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            else InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        isSingleLine = search
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            if (search) EditorInfo.IME_ACTION_SEARCH else EditorInfo.IME_ACTION_NONE
        minLines = if (search) 1 else 5
        minimumHeight = dp(50)
        gravity = Gravity.START or if (search) Gravity.CENTER_VERTICAL else Gravity.TOP
        hint = s(if (search) R.string.journal_search else R.string.journal_write)
        setText(initial)
        setSelection(initial.length)
        textSize = if (search) 16f else 17f
        setTextColor(ink)
        setHintTextColor(dim)
        setLineSpacing(0f, if (search) 1f else 1.24f)
        if (search) {
            background = null
            pad(15, 10)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.archive_search, 0, 0, 0)
            compoundDrawablePadding = dp(10)
        } else {
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), shape(white, 19, green))
                addState(intArrayOf(), shape(white, 19, rule))
            }
            pad(17, 16)
        }
    }

    private fun search(filter: Filter, changed: () -> Unit) = row().apply {
        background = shape(white, 18, rule)
        val input = field(true, filter.query)
        input.setOnFocusChangeListener { _, focused ->
            background = shape(white, 18, if (focused) green else rule)
        }
        val clear = tool(R.drawable.close, s(R.string.archive_clear_search)) { input.text.clear() }
        clear.visibility = if (filter.query.isEmpty()) View.GONE else View.VISIBLE
        put(input, 0, weight = 1f)
        put(clear, 48, 48)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(value: Editable?) {
                filter.query = value.toString()
                filter.limit = PAGE_SIZE
                clear.visibility = if (filter.query.isEmpty()) View.GONE else View.VISIBLE
                changed()
            }
        })
    }

    private fun LinearLayout.entries(state: JournalState, history: Boolean, filter: Filter) {
        removeAllViews()
        val matches = state.entries(history, filter.query)
        if (matches.isEmpty()) {
            put(prose(s(R.string.journal_no_match)).apply { gravity = Gravity.CENTER; pad(12, 18) }, top = 10)
            return
        }
        var lastDay: String? = null
        for (item in matches.take(filter.limit)) {
            val whenSaved = Date(item.time)
            val calendarDay = day.format(whenSaved)
            if (history && calendarDay != lastDay) {
                put(row().apply {
                    pad(3, 0)
                    put(label(calendarDay, 14, dim, true).apply { isAccessibilityHeading = true }, WRAP)
                    put(View(context).apply { setBackgroundColor(rule) }, 0, 1, weight = 1f, left = 12)
                }, top = if (lastDay == null) 6 else 20)
                lastDay = calendarDay
            }
            val pinned = item.pinned
            val metadata = when {
                history -> timeOfDay.format(whenSaved)
                pinned -> getString(R.string.journal_pinned, stamp.format(whenSaved))
                else -> stamp.format(whenSaved)
            }
            put(row().apply {
                background = if (pinned) shape(mint, 20) else shape(white, 20, rule)
                setPadding(0, 0, dp(9), 0)
                put(column().apply {
                    pad(16, 15)
                    put(row().apply {
                        if (pinned) put(icon(R.drawable.archive_pin, green), 17, 17)
                        put(label(metadata, 13, if (pinned || history) green else dim, pinned || history).apply {
                            fontFeatureSettings = "tnum"
                        }, 0, weight = 1f, left = if (pinned) 5 else 0)
                    })
                    put(prose(item.text.take(380), ink, 16).apply {
                        maxLines = 3
                        ellipsize = TextUtils.TruncateAt.END
                        isSaveEnabled = false
                        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
                    }, top = 7)
                    press(20) {
                        if (history) detail(item)
                        else editor(NoteDraft(old = item))
                    }
                }, 0, weight = 1f)
                if (history) put(copyButton { item.text }, 48, 48)
                else put(tool(R.drawable.right, s(R.string.journal_edit), if (pinned) green else dim) {
                    editor(NoteDraft(old = item))
                }, 48, 48)
            }, top = if (!history && childCount == 0) 14 else 10)
        }
        if (matches.size > filter.limit) {
            put(action(s(R.string.journal_more), true) {
                filter.limit += PAGE_SIZE
                entries(state, history, filter)
            }, top = 12)
        }
    }

    private fun returnAfterChange() {
        panels.close()
        home.refreshPage()
    }

    private fun failure(error: Throwable) = toast(if (error is NotebookFull)
        getString(R.string.journal_full, MAX_NOTES) else s(R.string.journal_error))

    private fun change(dialog: Dialog, update: (JournalState) -> JournalState, done: (JournalState) -> Unit) {
        submit(update) { result ->
            if (panels.current(dialog)) result.fold(done, ::failure)
        }
    }

    private fun confirm(
        title: Int, body: Int, accept: Int, cancel: () -> Unit, proceed: (Dialog) -> Unit
    ): Unit = panels.panel(s(title), cancel, closeOverride = cancel) { dialog ->
        put(prose(s(body)), top = 12)
        put(action(s(accept)) { proceed(dialog) }.apply { background = shape(rust, 17) }, top = 18)
        put(action(s(R.string.home_cancel), true, cancel), top = 10)
    }

    private fun historySettings(enabled: Boolean) {
        val title = s(if (enabled) R.string.journal_manage else R.string.journal_history)
        panels.panel(title, panels::close) { dialog ->
            put(row().apply {
                pad(15, 14)
                background = shape(mint, 18)
                gravity = Gravity.TOP
                put(icon(R.drawable.shield, green), 21, 21, top = 1)
                put(prose(s(R.string.journal_scope), ink, 15), 0, weight = 1f, left = 10)
            }, top = 12)
            put(prose(getString(R.string.journal_retention, HISTORY_LIMIT, HISTORY_DAYS)), top = 14)
            if (!enabled) {
                put(action(s(R.string.journal_enable)) {
                    change(dialog, { it.copy(historyEnabled = true) }) { returnAfterChange() }
                }, top = 16)
            } else {
                for (disable in listOf(false, true)) {
                    val actionId = if (disable) R.string.journal_disable else R.string.journal_clear
                    put(action(s(actionId), true) {
                        confirm(actionId, R.string.journal_clear_warning, actionId, { historySettings(true) }) { d ->
                            change(d, { it.copy(history = emptyList(), historyEnabled = !disable) }) {
                                returnAfterChange()
                            }
                        }
                    }.apply { setTextColor(rust) }, top = 12)
                }
            }
        }
    }

    fun openStats() {
        submit({ it }) { result ->
            if (!home.isFinishing && !home.isDestroyed && home.showingLibrary()) result.onSuccess { stats(it) }
        }
    }

    private fun stats(state: JournalState, changed: Boolean = false) {
        fun leave() = if (changed) returnAfterChange() else panels.close()
        panels.panel(s(R.string.journal_stats), ::leave, closeOverride = ::leave) { d ->
            val number = NumberFormat.getIntegerInstance(locale)
            val time = String.format(locale, "%d:%02d:%02d", state.seconds / 3600, state.seconds / 60 % 60, state.seconds % 60)
            put(column().apply {
                pad(20)
                background = forest()
                for ((title, value) in listOf(R.string.journal_words to number.format(state.words),
                    R.string.journal_wpm to number.format(state.wpm), R.string.journal_time to time)) {
                    put(label(s(title), 14, light), top = if (childCount == 0) 0 else 14)
                    put(label(value, 23, white, true).apply { fontFeatureSettings = "tnum" }, top = 3)
                }
            }, top = 12)
            put(prose(s(R.string.journal_stats_help), dim, 14), top = 14)
            put(action(s(if (state.countEnabled) R.string.journal_pause else R.string.journal_resume)) {
                change(d, { it.copy(countEnabled = !state.countEnabled) }) {
                    LocalAlerts(home).update(it)
                    stats(it, true)
                }
            }, top = 14)
            put(action(s(R.string.journal_reset), true) {
                confirm(R.string.journal_reset, R.string.journal_reset_warning, R.string.journal_reset,
                    { stats(state, changed) }) { dialog ->
                    change(dialog, { it.copy(words = 0, seconds = 0, weeks = emptyList(), dictations = 0) }) {
                        LocalAlerts(home).update(it)
                        stats(it, true)
                    }
                }
            }.apply { setTextColor(rust) }, top = 10)
        }
    }

    private fun copyButton(value: () -> String): ImageView {
        val button = icon(R.drawable.archive_copy, green, s(R.string.home_copy))
        fun copied(success: Boolean) {
            button.setImageResource(if (success) R.drawable.check else R.drawable.archive_copy)
            button.imageTintList = ColorStateList.valueOf(if (success) white else green)
            button.contentDescription = s(if (success) R.string.home_copied else R.string.home_copy)
            // Keep a full 48 dp touch target around the small circular affordance.
            button.background = InsetDrawable(shape(if (success) green else mint, 20), dp(4))
            button.pad(13)
        }
        val reset = Runnable { copied(false) }
        copied(false)
        button.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        button.press(24) {
            val text = value()
            if (text.isNotBlank()) runCatching { copyPrivate(text) }
                .onSuccess {
                    copied(true)
                    button.removeCallbacks(reset)
                    button.postDelayed(reset, 1700)
                }.onFailure { toast(s(R.string.home_copy_failed)) }
        }
        return button
    }

    private fun LinearLayout.actions(title: Int, value: () -> String, click: () -> Unit) {
        val main = action(s(title), onTap = click)
        val compact = resources.configuration.run { screenWidthDp < 355 || fontScale > 1.15f }
        if (compact) put(main, top = 14)
        put(row().apply {
            gravity = Gravity.CENTER
            if (!compact) put(main, 0, weight = 1f)
            put(copyButton(value), 48, 48, left = if (compact) 0 else 6)
            put(tool(R.drawable.share, s(R.string.home_share)) {
                val text = value()
                if (text.isNotBlank()) runCatching {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    home.startActivity(Intent.createChooser(send, null))
                }.onFailure { toast(s(R.string.home_share_failed)) }
            }, 48, 48, left = 4)
        }, top = if (compact) 6 else 14)
    }

    private fun detail(item: JournalItem, changed: Boolean = false) {
        fun leave() = if (changed) returnAfterChange() else panels.close()
        fun restore() = detail(item, changed)
        panels.panel(s(R.string.journal_history), ::leave, closeOverride = ::leave) {
            put(row().apply {
                put(label(stamp.format(Date(item.time)), 14, dim, true), 0, weight = 1f)
                contentReportMenu(ReportSource.HISTORY, item.text)?.let { put(it, 48, 48) }
            }, top = 12)
            actions(R.string.journal_save_as_note, { item.text }) {
                editor(NoteDraft(initial = item.text, fromHistory = item, historyChanged = changed))
            }
            put(prose(item.text, ink, 17).apply {
                background = shape(white, 19, rule)
                pad(17, 16)
                setTextIsSelectable(true)
                isSaveEnabled = false
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
            }, top = 14)
            put(action(s(R.string.home_delete), true) {
                confirm(R.string.home_delete, R.string.journal_delete_warning, R.string.home_delete, ::restore) { d ->
                    change(d, { it.copy(history = it.history - item) }) { returnAfterChange() }
                }
            }.apply { setTextColor(rust) }, top = 12)
        }
    }

    fun compose(text: String) = editor(NoteDraft(initial = text))

    private var voice: NoteVoice? = null
    private var snapshot: (() -> NoteDraft?)? = null
    fun currentDraft() = snapshot?.invoke()
    fun refreshVoice() { voice?.refresh() }
    fun stopVoice() {
        if (voice?.cancel() == true && !home.isChangingConfigurations)
            toast(s(R.string.home_background_cancel))
    }
    fun disposeVoice() {
        voice?.dispose()
        voice = null
        snapshot = null
    }

    fun editor(draft: NoteDraft) {
        val old = draft.old
        val text = field(false, draft.text)
        text.setSelection(draft.start, draft.end)
        var pin = draft.pinned
        var saving = false
        val mic = NoteVoice(home, text, recorder)
        fun capture() = draft.copy(text = text.text.toString(), pinned = pin,
            start = text.selectionStart.coerceIn(0, text.length()), end = text.selectionEnd.coerceIn(0, text.length()))
        fun restore() = editor(capture())
        fun leave() = when {
            draft.fromHistory != null -> detail(draft.fromHistory, draft.historyChanged)
            else -> panels.close()
        }
        fun exit() {
            if (saving) return
            if (mic.cancel()) {
                // Android dismisses the dialog before dispatching system Back or an outside tap.
                if (currentDraft() == null) restore()
                return
            }
            if (text.text.toString() == draft.initial && pin == (old?.pinned ?: false)) leave()
            else confirm(R.string.journal_discard, R.string.journal_discard_warning, R.string.journal_discard,
                ::restore) { leave() }
        }
        panels.panel(s(if (old == null) R.string.journal_new else R.string.journal_edit),
            ::exit, closeOverride = ::exit, fixed = mic.bar) { d ->
            voice = mic
            snapshot = { if (panels.current(d) && !saving) capture() else null }
            d.setOnDismissListener {
                mic.dispose()
                if (voice === mic) {
                    voice = null
                    snapshot = null
                }
            }
            val body = this
            fun View.enableTree(enabled: Boolean) {
                isEnabled = enabled
                if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).enableTree(enabled)
            }
            mic.attach(d) { busy ->
                body.enableTree(!busy)
                for (i in 1 until body.childCount) body.getChildAt(i).alpha = if (busy) .45f else 1f
            }
            val toggle = switchRow(s(R.string.journal_pin), pin) { pin = it }.apply {
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.archive_pin, 0, 0, 0)
                compoundDrawablePadding = dp(10)
                val checked = intArrayOf(android.R.attr.state_checked)
                compoundDrawableTintList = ColorStateList(arrayOf(checked, intArrayOf()), intArrayOf(green, dim))
                background = StateListDrawable().apply {
                    addState(checked, shape(mint, 17))
                    addState(intArrayOf(), shape(white, 17, rule))
                }
                pad(15, 11)
            }
            put(text, top = 12)
            put(toggle, top = 12)
            actions(R.string.personal_save, { text.text.toString() }) {
                if (saving) return@actions
                val body = text.text.toString()
                if (body.isBlank() || body.length > MAX_NOTE_LENGTH) {
                    text.error = getString(R.string.journal_invalid, MAX_NOTE_LENGTH)
                    text.requestFocus()
                    return@actions
                }
                saving = true
                mic.saving(true)
                d.setCancelable(false)
                text.isEnabled = false
                toggle.isEnabled = false
                val selectedPin = pin
                submit({ it.save(body, old, selectedPin, System.currentTimeMillis()) }) { result ->
                    if (!panels.current(d)) return@submit
                    saving = false
                    mic.saving(false)
                    d.setCancelable(true)
                    text.isEnabled = true
                    toggle.isEnabled = true
                    result.onSuccess {
                        toast(s(R.string.journal_saved))
                        if (draft.fromHistory != null) detail(draft.fromHistory, true)
                        else returnAfterChange()
                    }.onFailure(::failure)
                }
            }
            if (old != null) put(action(s(R.string.home_delete), true) {
                if (saving) return@action
                confirm(R.string.home_delete, R.string.journal_delete_warning, R.string.home_delete, ::restore) { confirm ->
                    change(confirm, { it.copy(notes = it.notes - old) }) { returnAfterChange() }
                }
            }.apply { setTextColor(rust) }, top = 10)
        }
    }

    private companion object { const val PAGE_SIZE = 12 }
}
