package app.sesle

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout

/** No app inventory. Only explicitly excluded editor IDs are retained on this device. */
internal class BubblePolicy(context: Context) {
    private val state = context.getSharedPreferences("local", Context.MODE_PRIVATE)
    var keyboardRequired: Boolean
        get() = state.getBoolean("bubbleKeyboard", true)
        set(value) { state.edit().putBoolean("bubbleKeyboard", value).apply() }

    val exclusions: Set<String> get() = state.getStringSet("bubbleHiddenApps", null).orEmpty().toSet()

    fun hide(name: String) {
        if (name.isNotBlank() && !blocked(name)) {
            state.edit().putStringSet("bubbleHiddenApps", exclusions + name).apply()
        }
    }

    fun restore(name: String) {
        state.edit().putStringSet("bubbleHiddenApps", exclusions - name).apply()
    }

    fun blocked(name: String): Boolean =
        name in financialApps || name in state.getStringSet("bubbleHiddenApps", null).orEmpty()

    fun snooze(now: Long = System.currentTimeMillis()) {
        state.edit().putLong("bubbleUntil", now + PAUSE_MS).apply()
    }

    fun remaining(now: Long = System.currentTimeMillis()): Long {
        val until = state.getLong("bubbleUntil", 0L)
        if (until == 0L) return 0L
        val delta = until - now
        if (delta in 1L..PAUSE_MS) return delta
        resume()
        return 0L
    }

    fun resume() {
        state.edit().remove("bubbleUntil").apply()
    }

    private companion object {
        const val PAUSE_MS = 10 * 60_000L

        // Best effort only. Web banking and unlisted app variants cannot be identified this way.
        val financialApps = setOf(
            "com.garanti.cepsubesi", "com.akbank.android.apps.akbank_direkt", "com.pozitron.iscep",
            "com.ziraat.ziraatmobil", "com.ykb.android", "com.finansbank.mobile",
            "com.denizbank.mobildeniz", "com.vakifbank.mobile", "com.pozitron.vakifbank",
            "com.tmobtech.halkbank", "com.teb", "com.ingbanktr.ingmobil", "com.papara.android",
            "com.paypal.android.p2pmobile", "com.transferwise.android", "com.revolut.revolut",
            "co.uk.getmondo", "com.starlingbank.android", "uk.co.hsbc.hsbcukmobilebanking",
            "com.android.barclaysmobilebanking", "com.grppl.android.shell.CMBlloydsTSB73",
            "com.google.android.apps.walletnfcrel", "com.google.android.apps.nbu.paisa.user",
            "com.samsung.android.spay", "com.phonepe.app", "com.squareup.cash", "com.venmo",
            "com.chase.sig.android", "com.infonow.bofa", "com.wf.wellsfargomobile"
        )
    }
}

internal fun MainActivity.bubbleOptions(back: () -> Unit = dialogs::close): Unit = with(dialogs) {
    val policy = BubblePolicy(home)
    panel(getString(R.string.bubble_options), back) {
        explain(getString(R.string.bubble_gestures))
        explain(getString(R.string.compose_bubble))
        val paused = policy.remaining() > 0L
        put(action(getString(if (paused) R.string.bubble_resume else R.string.bubble_pause)) {
            if (paused) DictationService.resumeBubble(home) else DictationService.pauseBubble(home)
            home.drawPage()
            home.bubbleOptions(back)
        }, top = 12)
        put(switchRow(getString(R.string.bubble_require_keyboard), policy.keyboardRequired) {
            policy.keyboardRequired = it
            DictationService.updateOptions()
            home.drawPage()
        }, top = 12)
        put(prose(getString(R.string.bubble_keyboard_hint), dim, 13), top = 6)
        put(section(getString(R.string.bubble_hidden_apps)), top = 20)
        explain(getString(R.string.bubble_exclusions_hint))
        policy.exclusions.sorted().forEach { name ->
            put(column().apply {
                pad(12)
                background = shape(white, 18, rule)
                put(label(name, 14, ink, true))
                put(action(getString(R.string.bubble_unhide), true) {
                    policy.restore(name)
                    DictationService.updateOptions()
                    home.bubbleOptions(back)
                }.apply {
                    contentDescription = getString(R.string.bubble_unhide_named, name)
                }, top = 6)
            }, top = 8)
        }
        put(prose(getString(R.string.bubble_bank_warning), dim, 13), top = 12)
        put(action(getString(R.string.personal_done), true, back), top = 15)
    }
}

/** A stable touch target keeps receiving UP after the long press. */
internal class BubbleGesture(private val dragThreshold: Float, private val cancelThreshold: Float) {
    enum class State { PRESS, DRAG, HOLD, CANCEL }
    var state = State.PRESS
        private set

    fun hold(): Boolean {
        if (state != State.PRESS) return false
        state = State.HOLD
        return true
    }

    fun move(distance: Float): State {
        when {
            state == State.HOLD && distance > cancelThreshold -> state = State.CANCEL
            state == State.PRESS && distance > dragThreshold -> state = State.DRAG
        }
        return state
    }
}

internal enum class BubbleDrop { PAUSE, EXCLUDE }

/** This companion overlay is never focusable or touchable. Hit testing uses pointer coordinates. */
internal class BubbleDropZone(context: Context) : LinearLayout(context) {
    private val buttons = BubbleDrop.entries.map { drop ->
        val label = if (drop == BubbleDrop.PAUSE) R.string.bubble_pause else R.string.bubble_hide
        context.label(context.getString(label), 13, white, true).apply {
            gravity = Gravity.CENTER
            minimumHeight = context.dp(52)
            pad(6, 8)
            background = context.shape(ink, 18)
        }
    }
    private val screen = IntArray(2)
    var selected: BubbleDrop? = null
        private set

    init {
        gravity = Gravity.CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        put(buttons[0], 0, WRAP, 1f)
        put(buttons[1], 0, WRAP, 1f, left = 6)
    }

    fun at(x: Float, y: Float): BubbleDrop? {
        if (!isAttachedToWindow || !isLaidOut) return null
        for ((index, button) in buttons.withIndex()) {
            button.getLocationOnScreen(screen)
            if (x >= screen[0] && x < screen[0] + button.width &&
                y >= screen[1] && y < screen[1] + button.height) return BubbleDrop.entries[index]
        }
        return null
    }

    fun track(x: Float, y: Float) {
        val next = at(x, y)
        if (next == selected) return
        selected = next
        buttons.forEachIndexed { index, button ->
            val inside = index == next?.ordinal
            button.background = context.shape(if (inside) coral else ink, 18)
            button.setTextColor(if (inside) ink else white)
        }
    }
}
