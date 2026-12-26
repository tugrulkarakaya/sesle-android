package app.sesle

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.PersistableBundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

val paper = Color.parseColor("#F5F7F3")
val ink = Color.parseColor("#102F2C")
val dim = Color.parseColor("#536A65")
val muted = Color.parseColor("#5D716B")
val rule = Color.parseColor("#E2E9E4")
val coral = Color.parseColor("#FF9070")
val rust = Color.parseColor("#A93821")
val mint = Color.parseColor("#DBF3E8")
val green = Color.parseColor("#17664C")
val light = Color.parseColor("#D3E7DE")
val white = Color.WHITE
const val FILL = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
fun View.pad(h: Int, v: Int = h) = setPadding(context.dp(h), context.dp(v), context.dp(h), context.dp(v))
fun Context.shape(color: Int, radius: Int, border: Int? = null) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    if (border != null) setStroke(dp(1), border)
}
fun View.press(radius: Int = 18, onTap: () -> Unit) {
    isFocusable = true
    if (this is ImageView || this is TextView || contentDescription != null) accessibilityDelegate = ButtonRole
    foreground = RippleDrawable(ColorStateList.valueOf(0x3377AB9B), null, context.shape(white, radius))
    setOnClickListener { onTap() }
}
/** Scale the surface, never the touch bounds. Android handles reduced-motion settings. */
internal fun View.touchFeedback() {
    fun scale(value: Float, duration: Long) = AnimatorSet().apply {
        playTogether(ObjectAnimator.ofFloat(this@touchFeedback, View.SCALE_X, value),
            ObjectAnimator.ofFloat(this@touchFeedback, View.SCALE_Y, value))
        setDuration(duration)
    }
    stateListAnimator = StateListAnimator().apply {
        addState(intArrayOf(android.R.attr.state_pressed), scale(.96f, 75))
        addState(intArrayOf(), scale(1f, 145))
    }
}

fun Context.row() = LinearLayout(this).also {
    it.orientation = LinearLayout.HORIZONTAL
    it.gravity = Gravity.CENTER_VERTICAL
}
fun Context.column() = LinearLayout(this).also { it.orientation = LinearLayout.VERTICAL }
fun LinearLayout.put(view: View, w: Int = FILL, h: Int = WRAP, weight: Float = 0f, top: Int = 0, left: Int = 0) {
    fun size(i: Int) = if (i < 0) i else context.dp(i)
    addView(view, LinearLayout.LayoutParams(size(w), size(h), weight).apply {
        topMargin = context.dp(top)
        marginStart = context.dp(left)
    })
}
fun LinearLayout.spring() = put(View(context), 0, 1, 1f)
fun Context.label(value: String, size: Int = 15, color: Int = ink, bold: Boolean = false) = TextView(this).apply {
    text = value
    textSize = size.toFloat()
    setTextColor(color)
    val weight = when {
        !bold -> 400
        size >= 20 -> 720
        size <= 14 -> 580
        else -> 640
    }
    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, weight, false)
    letterSpacing = when {
        size >= 20 -> -.028f
        bold -> -.012f
        else -> 0f
    }
    includeFontPadding = false
    gravity = Gravity.CENTER_VERTICAL
    setLineSpacing(0f, 1.08f)
}
fun Context.icon(id: Int, tint: Int, description: String? = null) = ImageView(this).apply {
    setImageResource(id)
    imageTintList = ColorStateList.valueOf(tint)
    contentDescription = description
    scaleType = ImageView.ScaleType.FIT_CENTER
}
fun Context.action(text: String, secondary: Boolean = false, onTap: () -> Unit): TextView {
    return label(text, 16, if (secondary) ink else white, true).apply {
        gravity = Gravity.CENTER
        minimumHeight = dp(52)
        background = if (secondary) shape(white, 17, rule) else shape(ink, 17)
        pad(14, 14)
        press(17, onTap)
        touchFeedback()
    }
}
fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
fun Context.copyPrivate(value: String) {
    val clip = ClipData.newPlainText("Sesle", value)
    clip.description.extras = PersistableBundle().apply {
        putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

fun timer(seconds: Int) = "%02d:%02d".format(java.util.Locale.ROOT, seconds / 60, seconds % 60)

private val ButtonRole = object : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = "android.widget.Button"
    }
}

val peach = Color.parseColor("#FFE2D4")
val panelTint = Color.parseColor("#234A43")
fun Context.forest() = GradientDrawable(GradientDrawable.Orientation.TL_BR,
    intArrayOf(0xFF22594E.toInt(), 0xFF123D37.toInt(), 0xFF0B2A28.toInt())).apply { cornerRadius = dp(30).toFloat() }

fun Context.section(title: String) = label(title, 21, ink, true).apply {
    letterSpacing = -.024f
    isAccessibilityHeading = true
}
fun Context.prose(text: String, tone: Int = dim, size: Int = 15) =
    label(text, size, tone).apply { setLineSpacing(0f, 1.23f) }

fun Context.tool(drawable: Int, desc: String, tint: Int = ink, onTap: () -> Unit) =
    icon(drawable, tint, desc).apply {
        pad(13)
        press(24, onTap)
    }

fun LinearLayout.divider(inset: Int = 65) {
    put(View(context).apply { setBackgroundColor(rule) }, FILL, 1, left = inset)
}

/** Prefer a single complete action label over a decorative symbol on small screens. */
private class ActionRow(context: Context) : LinearLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val label = getChildAt(1) as TextView
        val limit = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val fits = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED ||
            label.paint.measureText(label.text.toString()) + context.dp(30) <= limit
        getChildAt(0).visibility = if (fits) VISIBLE else GONE
        (label.layoutParams as LayoutParams).marginStart = if (fits) context.dp(9) else 0
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

fun Context.primary(title: String, symbol: Int, bg: Int = coral, fg: Int = ink, onTap: () -> Unit): LinearLayout =
    ActionRow(this).apply {
        gravity = Gravity.CENTER
        pad(16, 14)
        minimumHeight = dp(52)
        background = shape(bg, 18)
        put(icon(symbol, fg), 20, 20)
        put(label(title, 16, fg, true), WRAP, left = 9)
        contentDescription = title
        press(18, onTap)
        touchFeedback()
    }

fun Context.option(image: Int, name: String, subtitle: String, done: Boolean = false,
                   highlight: Boolean = false, tap: () -> Unit) = row().apply {
    pad(14, 14)
    put(icon(image, if (done) green else ink).apply {
        pad(10)
        background = shape(when { done -> mint; highlight -> coral; else -> paper }, 14)
    }, 42, 42)
    put(column().apply {
        put(label(name, 16, ink, true))
        put(label(subtitle, 13, dim), top = 4)
    }, 0, weight = 1f, left = 12)
    put(icon(if (done) R.drawable.check else R.drawable.right, if (done) green else muted), 20, 20, left = 6)
    contentDescription = listOfNotNull(name, subtitle, if (done) context.getString(R.string.complete) else null).joinToString(". ")
    press(onTap = tap)
}

/** Two equal, scalable tab targets. Selected state is also exposed to screen readers. */
fun Context.tabs(first: String, second: String, secondActive: Boolean, changed: (Boolean) -> Unit) =
    row().apply {
        val band = this
        background = shape(0xFFE5EBE6.toInt(), 24)
        pad(3)
        fun select(secondTab: Boolean) {
            for (i in 0..1) {
                val v = band.getChildAt(i) as TextView
                v.isSelected = (i == 1) == secondTab
                v.background = if (v.isSelected) shape(ink, 22) else null
                v.setTextColor(if (v.isSelected) white else dim)
            }
        }
        listOf(first, second).forEachIndexed { i, title ->
            put(label(title, 14, ink, true).apply {
                gravity = Gravity.CENTER
                minimumHeight = dp(48)
                pad(6, 8)
                press(22) {
                    if (!isSelected) {
                        select(i == 1)
                        changed(i == 1)
                    }
                }
            }, 0, weight = 1f)
        }
        select(secondActive)
    }

/** A stationary trace until the recorder has delivered its first buffer. */
class Wave(context: Context) : View(context) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    var amplitude = 0f
    var phase = Phase.IDLE
        set(value) { field = value; invalidate() }
    var seconds = 0
        set(value) { field = value; invalidate() }
    private var level = 0f
    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val start = context.dp(62).toFloat()
        val radius = context.dp(if (width > context.dp(120)) 54 else 49).toFloat()
        val moving = phase != Phase.IDLE && android.animation.ValueAnimator.areAnimatorsEnabled()
        val time = if (moving) android.os.SystemClock.uptimeMillis() / 150.0 else 0.0
        run {
            pen.style = Paint.Style.FILL
            pen.color = 0x11FFDFC7
            canvas.drawCircle(cx, cy, radius + context.dp(6), pen)
            pen.color = 0x27FFB594
            canvas.drawCircle(cx, cy, radius, pen)
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = resources.displayMetrics.density
            pen.color = 0x6AFFBC9C
            canvas.drawCircle(cx, cy, radius, pen)
            pen.color = coral
            pen.strokeWidth = context.dp(3).toFloat()
            if (phase == Phase.RECORDING)
                canvas.drawArc(cx-radius, cy-radius, cx+radius, cy+radius, -90f, seconds * 360f / LIMIT, false, pen)
            else if (phase != Phase.IDLE)
                canvas.drawArc(cx-radius, cy-radius, cx+radius, cy+radius, (time*55).toFloat(), 100f, false, pen)
        }
        val count = ((cx - start) / context.dp(5)).roundToInt().coerceIn(5, 33)
        val step = (cx - start) / count
        if (step <= 0) {
            if (moving && phase != Phase.RECORDING) postInvalidateOnAnimation()
            return
        }
        pen.strokeWidth = step * .60f
        level += (amplitude - level) * .27f
        for (side in -1..1 step 2) {
            for (i in 0 until count) {
                val t = i.toFloat() / count
                val x = cx + side * (start + i * step)
                val ripple = ((sin(time + i * .91 + side * PI / 3) + 1) / 2).toFloat()
                val a = when (phase) {
                    Phase.IDLE -> (.4f + .55f * ripple) * (.5f + .38f * sin(14f*t - 1.2f))
                    Phase.RECORDING -> level * (.26f + ripple * .72f)
                    else -> .08f + ripple * .36f
                }
                val half = (a * cy * .93f * (1f - t * .66f)) + context.dp(2)
                pen.color = Color.argb(1f - .66f * t, 1f - t * .46f, .60f + .31f * t, .46f + .32f * t)
                canvas.drawLine(x, cy - half, x, cy + half, pen)
            }
        }
        if (moving) postInvalidateOnAnimation()
    }
}
