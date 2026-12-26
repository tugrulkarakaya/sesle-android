package app.sesle

import android.app.Dialog
import android.graphics.Rect
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import app.sesle.speech.DraftPair
import app.sesle.speech.Model
import app.sesle.speech.Transcript

/** One editor owns the microphone and its result. Nothing here targets an accessibility field. */
internal class NoteVoice(
    private val home: MainActivity,
    private val field: EditText,
    private val recorder: (Listener) -> RecordingControls
) {
    val bar = FrameLayout(home)
    private val setup = Panels(home) { refresh() }
    private lateinit var dialog: Dialog
    private lateinit var lock: (Boolean) -> Unit
    private var recording: Session? = null
    private val current get() = home.dialogs.current(dialog)
    private var saving = false

    fun attach(owner: Dialog, lockEditor: (Boolean) -> Unit) {
        dialog = owner
        lock = lockEditor
        showMic()
    }

    fun refresh() {
        if (current && recording == null && !saving) showMic()
    }

    fun saving(value: Boolean) {
        saving = value
        val row = bar.getChildAt(0) as android.widget.LinearLayout
        for (i in 0 until row.childCount) row.getChildAt(i).isEnabled = !value
        bar.alpha = if (value) .45f else 1f
    }

    private fun showMic() = with(home) {
        val title = getString(R.string.journal_dictate)
        val detail = when {
            !prefs.hasKey -> getString(R.string.home_choose_provider)
            !hasMic() -> getString(R.string.home_mic_allow)
            prefs.model == Model.LIVE -> getString(R.string.home_live_active)
            else -> prefs.model.title
        }
        val button = row().apply {
            gravity = Gravity.CENTER_VERTICAL
            pad(10)
            background = wash(0xFF1C5047.toInt(), 0xFF0E312E.toInt(), 24)
            put(row().apply {
                put(icon(R.drawable.mic, ink).apply { pad(12); background = speechButton() }, 48, 48)
                put(column().apply {
                    put(label(title, 16, white, true))
                    put(label(detail, 13, light).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }, top = 2)
                }, 0, weight = 1f, left = 12)
                contentDescription = "$title. $detail"
                press(24) { start(false) }
                touchFeedback()
            }, 0, weight = 1f)
            put(tool(R.drawable.spark, getString(R.string.compose_mode), coral) {
                if (current && !saving && recording == null) start(true)
            }.apply { background = shape(panelTint, 18) }, 48, 48, left = 8)
        }
        bar.removeAllViews()
        bar.addView(button, FILL, WRAP)
    }

    private fun start(compose: Boolean) {
        if (!current || saving || recording != null) return
        when {
            !home.prefs.hasKey -> setup.setupProvider()
            !home.hasMic() -> home.microphone(setup)
            compose -> with(home) {
                setup.panel(getString(R.string.compose_mode)) {
                    put(prose(getString(R.string.compose_note)), top = 10)
                    put(prose(getString(R.string.compose_example), ink).apply {
                        pad(15)
                        background = shape(mint, 16)
                    }, top = 12)
                    put(prose(getString(R.string.compose_provider, prefs.model.editProvider), size = 14), top = 10)
                    put(primary(getString(R.string.compose_start), R.drawable.mic) {
                        setup.close()
                        begin(Session(NoteInsertion(field), true))
                    }, top = 12)
                }
            }
            else -> begin(Session(NoteInsertion(field), false))
        }
    }

    private fun begin(session: Session) {
        if (!current || saving || recording != null) return
        bar.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        field.clearComposingText()
        recording = session
        session.start()
    }

    private fun preview(at: NoteInsertion, draft: WritingDraft) = with(home) {
        if (!current || !draft.valid(home)) return@with
        setup.panel(getString(R.string.compose_title)) { sheet ->
            put(draftReview(draft, onRevise = {
                if (current && setup.current(sheet)) {
                    setup.close()
                    begin(Session(at, true, draft))
                }
            }, onClose = setup::close, onInsert = { text ->
                if (current && setup.current(sheet)) {
                    if (at.applyTo(field, text)) {
                        setup.close()
                        revealInsertion()
                    } else toast(getString(R.string.journal_changed))
                }
            }, inSheet = true))
        }
    }

    fun cancel(restore: Boolean = true): Boolean {
        val running = recording ?: return false
        release()
        running.engine.cancel()
        if (restore) running.restore()
        return true
    }

    fun dispose() {
        cancel(restore = false)
        setup.close()
    }

    private fun release() {
        recording = null
        dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (current) {
            lock(false)
            showMic()
        }
    }

    private fun revealInsertion() {
        field.error = if (field.length() > MAX_NOTE_LENGTH)
            home.getString(R.string.journal_invalid, MAX_NOTE_LENGTH) else null
        field.post {
            if (!current || recording != null) return@post
            val layout = field.layout ?: return@post
            val line = layout.getLineForOffset(field.selectionEnd.coerceAtLeast(0))
            val top = layout.getLineTop(line) + field.totalPaddingTop
            val bottom = layout.getLineBottom(line) + field.totalPaddingTop
            field.requestRectangleOnScreen(Rect(0, top, field.width, bottom))
        }
    }

    // Never silently replace a selection with an unchecked result.
    private fun review(text: String, reason: Int) = with(home) {
        setup.panel(getString(R.string.home_raw_title)) {
            put(prose(getString(reason), rust), top = 12)
            put(prose(text, ink, 17).apply {
                setTextIsSelectable(true)
                isSaveEnabled = false
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
            }, top = 14)
            put(action(getString(R.string.journal_insert)) {
                if (current && NoteInsertion(field).applyTo(field, text)) {
                    setup.close()
                    revealInsertion()
                }
            }, top = 14)
            put(action(getString(R.string.home_cancel), true, setup::close), top = 8)
        }
    }

    /** Ignore delayed callbacks after cancellation, including when the same draft records again. */
    private inner class Session(
        private val at: NoteInsertion,
        private val compose: Boolean,
        private val previous: WritingDraft? = null
    ) : Listener {
        fun start() = if (compose) engine.startCompose(previous?.pair) else engine.start()
        fun restore() { if (previous != null) preview(at, previous) }
        val engine = recorder(this)
        private val active get() = recording === this && current
        private var controls: OverlayBar? = null
        private var stopping = false

        override fun phaseChanged(phase: Phase) {
            // Dictation sends IDLE just before delivering the final result or error.
            if (!active || phase == Phase.IDLE) return
            val next = OverlayBar(home, onLeft = true)
            when (phase) {
                Phase.RECORDING -> {
                    dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    lock(true)
                    next.recording({
                        if (active && !stopping) {
                            stopping = true
                            engine.stop()
                        }
                    }, ::onCancel, null, when {
                        previous != null -> R.string.compose_revise
                        compose -> R.string.compose_mode
                        else -> null
                    })
                }
                else -> next.busy(home.getString(when {
                    phase == Phase.TRANSCRIBING -> R.string.overlay_transcribing
                    compose -> R.string.compose_working
                    else -> R.string.overlay_editing
                }), ::onCancel)
            }
            controls = next
            bar.removeAllViews()
            bar.addView(next, FILL, WRAP)
        }

        private fun onCancel() {
            if (active) cancel()
        }

        override fun meter(seconds: Int, amplitude: Float) {
            if (active) controls?.sample(seconds, amplitude)
        }

        override fun composed(result: DraftPair) {
            if (!active || !compose) return
            release()
            preview(at, WritingDraft(home, result, previous))
        }

        override fun finished(result: Transcript) {
            if (!active || compose) return
            release()
            when {
                result.text.isBlank() -> home.toast(home.getString(R.string.err_no_speech))
                result.rawFallback -> review(result.text, R.string.home_edit_failed)
                at.applyTo(field, result.text) -> revealInsertion()
                else -> review(result.text, R.string.journal_changed)
            }
        }

        override fun failed(reason: String) {
            if (!active) return
            release()
            restore()
            home.toast(reason)
        }
    }
}
