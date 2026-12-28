package app.sesle

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.text.InputType
import app.sesle.speech.DraftPair
import app.sesle.speech.Transcript
import kotlin.math.hypot

/** Only Android's public editor flags are needed. No hints, field contents or view tree. */
internal fun EditorInfo.isSearchEditor() = allowedType(inputType) &&
    ((imeOptions and EditorInfo.IME_MASK_ACTION) == EditorInfo.IME_ACTION_SEARCH ||
        (inputType and InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_FILTER)

/** The bubble never takes focus. The active keyboard keeps its original input connection. */
class DictationService : AccessibilityService(), Listener {
    companion object {
        private var reference = java.lang.ref.WeakReference<DictationService>(null)
        private val instance get() = reference.get()
        val connected get() = instance != null
        fun disable() { instance?.run { clear(); disableSelf() } }
        fun isSnoozed(context: Context) = BubblePolicy(context).remaining() > 0L
        fun resumeBubble(context: Context) {
            BubblePolicy(context).resume()
            updateOptions()
        }
        fun pauseBubble(context: Context) {
            BubblePolicy(context).snooze()
            updateOptions()
        }
        internal fun updateOptions() { instance?.reset() }
        private val windowEdges = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
    }

    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { Preferences(this) }
    private val policy by lazy { BubblePolicy(this) }
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val dictation by lazy { Dictation(this, this) }
    private val params = WindowManager.LayoutParams(
        WRAP, WRAP, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_SECURE, PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "Sesle"
        setFitInsetsTypes(windowEdges)
        setFitInsetsIgnoringVisibility(true)
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
    }
    private var bubble: OverlayBar? = null
    private var waitingForMic = false
    private var editor: EditorInfo? = null
    private var epoch = 0L
    private var start = -1
    private var end = -1
    private var original: Target? = null
    private var writingTarget: Target? = null
    private var draft: WritingDraft? = null
    private var insertVisible = false
    private var elapsed = 0
    private var imeTop = Int.MAX_VALUE
    private var windowId = -1
    private data class CopyResult(val text: String, val note: String?)
    private var result: CopyResult? = null
    private data class Touch(val button: View, val field: Target, val x: Int, val y: Int,
        val rawX: Float, val rawY: Float, val opacity: Float, val gesture: BubbleGesture)
    private var press: Touch? = null
    private var dropZone: BubbleDropZone? = null
    private var timeWarning = false
    private val heldStart = Runnable {
        val touch = press ?: return@Runnable
        if (!touch.button.isAttachedToWindow || touch.field != target()) {
            reset()
            return@Runnable
        }
        if (touch.gesture.hold()) {
            touch.button.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            begin()
        }
    }
    private val resumeAfterPause = Runnable { schedule() }
    private var newField = false
    private val shrinkIdle = Runnable { if (press == null) bubble?.compact(true) }
    private val hideCopy = Runnable { reset() }
    private val refresh = Runnable { refreshWindow() }
    private val locked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            epoch++
            reset()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        reference = java.lang.ref.WeakReference(this)
        registerReceiver(locked, IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED)
        schedule()
    }

    override fun onCreateInputMethod(): InputMethod = object : InputMethod(this) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            epoch++
            newField = newField || !restarting || editor?.fieldId != attribute.fieldId ||
                editor?.packageName != attribute.packageName ||
                editor?.isSearchEditor() != attribute.isSearchEditor()
            editor = attribute.takeIf { allowedType(it.inputType) && !it.packageName.isNullOrBlank() &&
                it.packageName != packageName && !policy.blocked(it.packageName) }
            // A new input connection invalidates a draft even when the app reuses its field ID.
            if (editor == null || writingTarget != null) clear()
            start = attribute.initialSelStart
            end = attribute.initialSelEnd
            schedule()
        }

        override fun onFinishInput() {
            editor = null
            epoch++
            if (writingTarget != null) clear()
            schedule()
        }

        override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int,
            newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
            if (start != newSelStart || end != newSelEnd) {
                epoch++
                if (draft != null) schedule()
            }
            start = newSelStart
            end = newSelEnd
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val focused = event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED
        val changed = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if ((focused && event.isPassword) ||
            ((focused || changed) && event.packageName?.toString()?.let(policy::blocked) == true)) {
            epoch++
            editor = null
            clear()
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.packageName == editor?.packageName) epoch++
        schedule()
    }

    private fun schedule() {
        if (instance === this && !main.hasCallbacks(refresh)) main.postDelayed(refresh, 65)
    }

    private fun awake() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun target(): Target? {
        val info = editor ?: return null
        if (instance !== this || !prefs.consent || !awake() || !prefs.hasKey || !hasMic() ||
            policy.remaining() > 0L || policy.blocked(info.packageName)) return null
        val method = inputMethod ?: return null
        if (method.currentInputEditorInfo !== info || method.currentInputConnection == null) return null
        // Only window types, IDs and IME bounds are used. No accessibility node tree is walked.
        val visible = windows
        val active = visible.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }
            ?: return null
        val keyboard = visible.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        if (keyboard == null && policy.keyboardRequired) return null
        imeTop = keyboard?.let { current ->
            val box = Rect()
            current.getBoundsInScreen(box)
            box.top
        } ?: Int.MAX_VALUE
        if (active.id != windowId) {
            epoch++
            windowId = active.id
        }
        return Target(epoch, info.packageName, active.id, info.fieldId, start, end)
    }

    // A cursor change keeps the draft available for copying, but canInsert also requires the
    // original session and collapsed cursor. Moving back never re-enables insertion.
    private fun Target.sameEditor(now: Target?) = now != null && packageName == now.packageName &&
        window == now.window && field == now.field

    private fun refreshWindow() {
        if (instance !== this) return
        main.removeCallbacks(resumeAfterPause)
        val remaining = policy.remaining()
        if (!awake() || !prefs.consent || remaining > 0L) {
            clear()
            if (remaining > 0L) main.postDelayed(resumeAfterPause, remaining)
            return
        }
        val now = target()
        if (press?.let { it.field != now } == true) return reset()
        val writing = writingTarget
        val review = draft
        if (writing != null && (!writing.sameEditor(now) || review?.valid(this) == false)) return reset()
        when {
            dictation.phase != Phase.IDLE -> {
                if (original?.sameEditor(now) == false) original = null
                if (dictation.phase == Phase.RECORDING && now == null) reset()
                else position()
            }
            writing != null && review != null -> {
                val bar = bubble
                if (bar == null || insertVisible != writing.canInsert(now)) showDraft(review)
                else measureAndPosition(bar)
            }
            now == null -> remove()
            bubble == null -> result?.let(::showResult) ?: showIdle()
            press == null && newField && bubble?.isIdle == true -> showIdle()
            press == null -> position()
        }
    }

    private val compactSearch get() = prefs.shrink && prefs.shrinkSearch && editor?.isSearchEditor() == true

    private fun showIdle() {
        newField = false
        val bar = OverlayBar(this, prefs.leftSide)
        val button = bar.idle(prefs.bubbleSize, prefs.opacity, compactSearch, prefs.shrinkToDot, ::begin)
        draggable(button)
        display(bar)
        scheduleShrink()
    }

    private fun scheduleShrink() {
        main.removeCallbacks(shrinkIdle)
        if (!prefs.shrink) return
        if (compactSearch) bubble?.compact(true) else main.postDelayed(shrinkIdle, 3000L)
    }

    private fun begin() {
        if (writingTarget != null || dictation.phase != Phase.IDLE) return
        val selected = target() ?: return reset()
        main.removeCallbacks(hideCopy)
        result = null
        original = selected
        dictation.start(selected.packageName)
    }

    private fun switchToCompose() {
        val source = original ?: return reset()
        // A racing stop or automatic limit must never fall back to inserting instructions.
        original = null
        if (!source.sameEditor(target()) || !dictation.switchToCompose()) return reset()
        writingTarget = source
        showRecording()
        announceCompose()
    }

    private fun announceCompose() {
        if (writingTarget != null) toast(getString(R.string.compose_switched, prefs.writer(WritingTask.COMPOSE).summary))
    }

    // TalkBack users can reposition the bubble without a drag gesture.
    private val sideAction = R.id.overlay_move_side
    private val upAction = R.id.overlay_move_up
    private val downAction = R.id.overlay_move_down
    private val moveActions = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = "android.widget.Button"
            if (bubble?.isIdle == true) info.addAction(AccessibilityNodeInfo.AccessibilityAction(
                R.id.overlay_compose, getString(R.string.compose_start)))
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(
                R.id.bubble_pause_action, getString(R.string.bubble_pause)))
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(
                R.id.bubble_hide_action, getString(R.string.bubble_hide)))
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(sideAction,
                getString(if (prefs.leftSide) R.string.overlay_right else R.string.overlay_left)))
            if (prefs.heightFraction > 0f)
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(upAction, getString(R.string.overlay_up)))
            if (prefs.heightFraction < 1f)
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(downAction, getString(R.string.overlay_down)))
        }

        override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
            when (action) {
                R.id.overlay_compose -> {
                    if (host.parent !== bubble || bubble?.isIdle != true || press != null ||
                        dictation.phase != Phase.IDLE) return false
                    writingTarget = target() ?: return false
                    original = null
                    dictation.startCompose()
                    announceCompose()
                    return true
                }
                R.id.bubble_pause_action, R.id.bubble_hide_action -> {
                    val field = target() ?: return false
                    drop(if (action == R.id.bubble_pause_action) BubbleDrop.PAUSE else BubbleDrop.EXCLUDE, field)
                    return true
                }
                sideAction -> prefs.leftSide = !prefs.leftSide
                upAction -> prefs.heightFraction = (prefs.heightFraction - .2f).coerceAtLeast(0f)
                downAction -> prefs.heightFraction = (prefs.heightFraction + .2f).coerceAtMost(1f)
                else -> return super.performAccessibilityAction(host, action, args)
            }
            position()
            return true
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility") // Routes taps to performClick.
    private fun draggable(view: View) {
        view.accessibilityDelegate = moveActions
        val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        view.setOnTouchListener { button, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val field = target() ?: return@setOnTouchListener true
                    main.removeCallbacks(shrinkIdle)
                    press = Touch(button, field, params.x, params.y, event.rawX, event.rawY,
                        button.alpha, BubbleGesture(slop, dp(76).toFloat()))
                    button.isPressed = true
                    button.alpha = 1f
                    main.postDelayed(heldStart, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP ->
                    press?.let { handleMovement(it, event) }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                    if (press?.button !== button) return@setOnTouchListener true
                    if (press?.gesture?.state == BubbleGesture.State.HOLD) reset()
                    else {
                        endTouch()
                        position()
                        scheduleShrink()
                    }
                }
            }
            true
        }
    }

    private fun handleMovement(touch: Touch, event: MotionEvent) {
        val dx = event.rawX - touch.rawX
        val dy = event.rawY - touch.rawY
        val up = event.actionMasked == MotionEvent.ACTION_UP
        when (touch.gesture.move(hypot(dx, dy))) {
            BubbleGesture.State.PRESS -> if (up) {
                endTouch()
                if (target() == touch.field) touch.button.performClick() else reset()
            }
            BubbleGesture.State.HOLD -> if (up) {
                endTouch()
                if (target() == touch.field) dictation.stop() else reset()
            }
            BubbleGesture.State.CANCEL -> reset()
            BubbleGesture.State.DRAG -> {
                main.removeCallbacks(heldStart)
                if (!up) {
                    if (dropZone == null) {
                        bubble?.compact(false)
                        displayDropZone()
                    }
                    move(touch.x + dx.toInt(), touch.y + dy.toInt())
                    dropZone?.track(event.rawX, event.rawY)
                    return
                }
                val choice = dropZone?.let { zone ->
                    zone.selected?.takeIf { it == zone.at(event.rawX, event.rawY) }
                }
                endTouch()
                if (target() != touch.field) return reset()
                if (choice != null) return drop(choice, touch.field)
                val area = freeSpace()
                prefs.leftSide = params.x < area.x / 2
                prefs.heightFraction = ((params.y - dp(8)).toFloat() /
                    area.y.coerceAtLeast(1)).coerceIn(0f, 1f)
                position()
                scheduleShrink()
            }
        }
    }

    private fun endTouch() {
        main.removeCallbacks(heldStart)
        press?.let {
            it.button.isPressed = false
            if (it.gesture.state != BubbleGesture.State.HOLD) it.button.alpha = it.opacity
        }
        press = null
        dropZone?.let { zone -> runCatching { wm.removeViewImmediate(zone) } }
        dropZone = null
    }

    private fun drop(choice: BubbleDrop, field: Target) {
        when (choice) {
            BubbleDrop.PAUSE -> {
                pauseBubble(this)
                toast(getString(R.string.bubble_paused))
            }
            BubbleDrop.EXCLUDE -> {
                policy.hide(field.packageName)
                reset()
                toast(getString(R.string.bubble_hidden))
            }
        }
    }

    private fun displayDropZone() {
        val metrics = wm.currentWindowMetrics
        val bounds = metrics.bounds
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(windowEdges)
        val available = bounds.width() - insets.left - insets.right
        val dropWidth = minOf(available - dp(100), dp(290))
        if (dropWidth < dp(150)) return
        val zone = BubbleDropZone(this)
        zone.measure(View.MeasureSpec.makeMeasureSpec(dropWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val availableHeight = minOf(bounds.bottom - insets.bottom, imeTop) - bounds.top - insets.top
        val layout = WindowManager.LayoutParams().apply {
            copyFrom(params)
            width = dropWidth
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            x = (available - dropWidth) / 2
            y = (availableHeight - zone.measuredHeight - dp(8)).coerceAtLeast(0)
        }
        try {
            wm.addView(zone, layout)
            dropZone = zone
        } catch (_: WindowManager.BadTokenException) {
            // Keep repositioning usable while Android switches windows.
        }
    }

    // WindowManager positions this window relative to the safe frame. IME bounds are screen-relative.
    private fun freeSpace(): Point {
        val metrics = wm.currentWindowMetrics
        val bounds = metrics.bounds
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(windowEdges)
        val width = bounds.width() - insets.left - insets.right
        val height = minOf(bounds.bottom - insets.bottom, imeTop) - bounds.top - insets.top
        return Point(
            (width - (bubble?.measuredWidth ?: 0)).coerceAtLeast(0),
            (height - (bubble?.measuredHeight ?: 0) - dp(16)).coerceAtLeast(0)
        )
    }

    private fun move(x: Int, y: Int, area: Point = freeSpace()) {
        val bar = bubble ?: return
        val margin = minOf(dp(6), area.x / 2)
        val nextX = x.coerceIn(margin, area.x - margin)
        val nextY = y.coerceIn(dp(8), dp(8) + area.y)
        if (params.x == nextX && params.y == nextY) return
        params.x = nextX
        params.y = nextY
        if (bar.isAttachedToWindow) wm.updateViewLayout(bar, params)
    }

    private fun position() {
        if (bubble == null) return
        val area = freeSpace()
        move(if (prefs.leftSide) dp(6) else area.x - dp(6),
            dp(8) + (prefs.heightFraction * area.y).toInt(), area)
    }

    private fun measureAndPosition(bar: OverlayBar) {
        val metrics = wm.currentWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(windowEdges)
        val width = (metrics.bounds.width() - insets.left - insets.right - dp(12)).coerceAtLeast(1)
        if (bar.isReview) {
            val height = minOf(metrics.bounds.bottom - insets.bottom, imeTop) - metrics.bounds.top - insets.top
            bar.boundReview(width, height - dp(16))
        }
        bar.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        position()
    }

    private fun display(bar: OverlayBar) {
        remove()
        bubble = bar
        measureAndPosition(bar)
        try {
            wm.addView(bar, params)
        } catch (_: WindowManager.BadTokenException) {
            bubble = null
            clear()
        }
    }

    private fun remove() {
        main.removeCallbacks(shrinkIdle)
        endTouch()
        bubble?.let { bar -> runCatching { wm.removeViewImmediate(bar) } }
        bubble = null
    }

    private fun showResult(value: CopyResult) {
        val bar = OverlayBar(this, prefs.leftSide)
        val button = bar.ready(value.note, ::begin, {
            if (result === value && awake() && prefs.consent) {
                runCatching { copyPrivate(value.text) }
                    .onSuccess { reset() }
                    .onFailure { toast(getString(R.string.overlay_copy_failed)) }
            }
        }, ::reset)
        draggable(button)
        display(bar)
    }

    override fun phaseChanged(phase: Phase) {
        waitingForMic = phase == Phase.RECORDING
        if (waitingForMic) {
            elapsed = 0
            timeWarning = false
            val touch = press
            val bar = bubble
            if (touch != null && bar != null && touch.gesture.state == BubbleGesture.State.HOLD) {
                bar.holding(touch.button)
                measureAndPosition(bar)
                return
            }
        }
        val status = when (phase) {
            Phase.RECORDING -> getString(R.string.overlay_starting)
            Phase.TRANSCRIBING -> getString(R.string.overlay_transcribing)
            Phase.FORMATTING -> getString(if (dictation.composing) R.string.compose_working else R.string.overlay_editing)
            Phase.IDLE -> return
        }
        display(OverlayBar(this, prefs.leftSide).apply { busy(status, ::cancelRecording) })
    }

    private fun showRecording() {
        val mode = when {
            draft != null -> R.string.compose_revise
            writingTarget != null -> R.string.compose_mode
            else -> null
        }
        display(OverlayBar(this, prefs.leftSide).apply {
            recording(dictation::stop, ::cancelRecording, if (mode == null) ::switchToCompose else null, mode)
            sample(elapsed, 0f)
        })
    }

    override fun meter(seconds: Int, amplitude: Float) {
        elapsed = seconds
        if (waitingForMic) {
            waitingForMic = false
            if (bubble?.holding != true) showRecording()
        }
        if (!timeWarning && LIMIT > 60 && seconds >= LIMIT - 60) {
            timeWarning = true
            bubble?.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
        bubble?.sample(seconds, amplitude)
    }

    override fun finished(result: Transcript) {
        if (writingTarget != null) return reset()
        if (!awake() || !prefs.consent || policy.remaining() > 0L) return clear()
        val now = target()
        val connection = inputMethod?.currentInputConnection
        val commit = !result.rawFallback && connection != null && original?.canInsert(now) == true
        val wrote = commit && runCatching { connection!!.commitText(result.text, 1, null) }.isSuccess
        original = null
        main.removeCallbacks(hideCopy)
        // commitText is asynchronous and returns no success flag. Never re-send automatically.
        val value = CopyResult(result.text, when {
            wrote -> null
            result.rawFallback -> getString(R.string.overlay_raw)
            now == null || now.start != now.end -> getString(R.string.overlay_paste)
            else -> getString(R.string.overlay_changed)
        })
        this.result = value
        if (now != null) showResult(value) else remove()
        val minimum = if (wrote) 4500 else 18000
        val duration = getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(
            minimum, AccessibilityManager.FLAG_CONTENT_CONTROLS or AccessibilityManager.FLAG_CONTENT_TEXT
        )
        main.postDelayed(hideCopy, duration.coerceAtLeast(minimum).toLong())
    }

    override fun composed(result: DraftPair) {
        if (writingTarget == null || draft?.valid(this) == false) return reset()
        showDraft(WritingDraft(this, result, draft))
    }

    private fun showDraft(value: WritingDraft) {
        val source = writingTarget ?: return reset()
        val now = target()
        if (!source.sameEditor(now) || !value.valid(this)) return reset()
        main.removeCallbacks(hideCopy)
        draft = value
        insertVisible = source.canInsert(now)
        val bar = OverlayBar(this, prefs.leftSide)
        fun current() = bubble === bar && draft === value && dictation.phase == Phase.IDLE
        bar.review(draftReview(value, overlay = true,
            onRevise = {
                if (current()) {
                    if (source.sameEditor(target()) && value.valid(this)) dictation.startCompose(value.pair)
                    else reset()
                }
            },
            onClose = { if (current()) reset() },
            onInsert = if (!insertVisible) null else { text ->
                if (current() && text == value.selected.text) insertDraft(value, text)
            }
        ))
        // Switching languages can change the card height without an IME or window event.
        bar.addOnLayoutChangeListener { _, _, t, _, b, _, oldT, _, oldB ->
            if (b - t != oldB - oldT && current()) schedule()
        }
        display(bar)
    }

    private fun insertDraft(value: WritingDraft, text: String) {
        val source = writingTarget ?: return
        val now = target()
        if (!source.sameEditor(now) || !value.valid(this)) return reset()
        val connection = inputMethod?.currentInputConnection
        if (!source.canInsert(now) || connection == null) {
            toast(getString(R.string.overlay_changed))
            return showDraft(value)
        }
        // commitText has no delivery receipt. Do not retry or copy anything automatically.
        if (runCatching { connection.commitText(text, 1, null) }.isSuccess) reset()
        else {
            epoch++
            toast(getString(R.string.overlay_paste))
            showDraft(value)
        }
    }

    private fun cancelRecording() {
        val previous = draft ?: return reset()
        dictation.cancel()
        showDraft(previous)
    }

    override fun failed(reason: String) {
        toast(reason)
        cancelRecording()
    }

    private fun clear() {
        main.removeCallbacks(hideCopy)
        original = null
        writingTarget = null
        draft = null
        insertVisible = false
        result = null
        waitingForMic = false
        dictation.cancel()
        remove()
    }

    private fun reset() {
        clear()
        schedule()
    }

    override fun onInterrupt() { reset() }

    override fun onDestroy() {
        if (instance === this) reference.clear()
        main.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(locked) }
        clear()
        super.onDestroy()
    }
}
