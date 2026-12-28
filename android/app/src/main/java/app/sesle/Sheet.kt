package app.sesle

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/** The window owns the full screen. Only the sheet body scrolls, including its bottom padding. */
@Suppress("DEPRECATION")
internal fun MainActivity.createSheet(
    title: String,
    back: (() -> Unit)?,
    closeSheet: () -> Unit,
    fixed: View? = null,
    consumeBack: () -> Boolean = { false },
    build: LinearLayout.(Dialog) -> Unit
): Dialog {
    val dialog = object : Dialog(this, android.R.style.Theme_Material_Light_NoActionBar) {
        // System Back and taps on the scrim both cancel a dialog.
        override fun cancel() {
            if (!consumeBack()) super.cancel()
        }
    }
    val window = requireNotNull(dialog.window)
    window.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_SECURE)
        setDimAmount(.40f)
        setDecorFitsSystemWindows(false)
        // Insets below own the entire adjustment. Never resize the window AND subtract the IME.
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        statusBarColor = Color.TRANSPARENT
        navigationBarColor = Color.TRANSPARENT
        isNavigationBarContrastEnforced = false
    }
    val gap = dp(8)
    val inset = if (resources.configuration.screenWidthDp < 360) 15 else 20
    val heading = section(title).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    val header = row().apply {
        tag = "sesle-sheet-header"
        setPadding(if (back == null) dp(inset) else gap, dp(10), dp(12), dp(4))
        if (back != null) put(tool(R.drawable.back, getString(R.string.sheet_back)) {
            if (!consumeBack()) back()
        }, 48, 48)
        put(heading, 0, weight = 1f)
        put(tool(R.drawable.close, getString(R.string.sheet_close), onTap = closeSheet).apply {
            background = android.graphics.drawable.InsetDrawable(shape(rule, 20), dp(5))
            pad(14)
        }, 48, 48, left = 6)
    }
    val body = column().apply {
        setPadding(dp(inset), 0, dp(inset), dp(24))
        build(dialog)
    }
    val scroll = ScrollView(this).apply {
        tag = "sesle-sheet-scroll"
        addView(body, FILL, WRAP)
        isVerticalScrollBarEnabled = true
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        isFillViewport = false
    }
    val card = object : LinearLayout(this) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = minOf(MeasureSpec.getSize(widthMeasureSpec), dp(500))
            val compact = MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED &&
                MeasureSpec.getSize(heightMeasureSpec) < dp(200)
            val lines = if (compact) 1 else 2
            if (heading.maxLines != lines) heading.maxLines = lines
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec)
        }
    }.apply {
        tag = "sesle-sheet"
        orientation = LinearLayout.VERTICAL
        background = shape(paper, 28)
        clipToOutline = true
        // Absorb blank taps inside the card without adding an extra TalkBack target.
        isClickable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        put(header)
        if (fixed != null) put(column().apply {
            setPadding(dp(inset), dp(4), dp(inset), dp(4))
            put(fixed)
        })
        put(scroll)
    }
    val root = FrameLayout(this).apply {
        tag = "sesle-sheet-root"
        accessibilityPaneTitle = title
        setPadding(gap, gap, gap, gap)
        addView(card, FrameLayout.LayoutParams(FILL, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        setOnClickListener { dialog.cancel() }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setOnApplyWindowInsetsListener { v, insets ->
            // getInsets combines overlapping sources by their maximum, including three-button navigation.
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or
                WindowInsets.Type.displayCutout() or WindowInsets.Type.mandatorySystemGestures())
            v.setPadding(safe.left + gap, safe.top + gap, safe.right + gap, safe.bottom + gap)
            WindowInsets.CONSUMED
        }
    }
    dialog.setContentView(root)
    window.setLayout(FILL, FILL)
    return dialog
}
