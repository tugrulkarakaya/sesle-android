package app.sesle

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

val paper = Color.parseColor("#F6F7F3")
val ink = Color.parseColor("#102F2C")
val dim = Color.parseColor("#536A65")
val muted = Color.parseColor("#60716D")
val rule = Color.parseColor("#E5E8E2")
val coral = Color.parseColor("#FF8969")
val rust = Color.parseColor("#A93821")
val mint = Color.parseColor("#DAF4E8")
val green = Color.parseColor("#17664C")
val light = Color.parseColor("#BCD4CB")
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
    if (this is ImageView || this is TextView) accessibilityDelegate = ButtonRole
    foreground = RippleDrawable(ColorStateList.valueOf(0x3377AB9B), null, context.shape(white, radius))
    setOnClickListener { onTap() }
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
    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, if (bold) 650 else 400, false)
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
        background = shape(if (secondary) rule else ink, 17)
        pad(12, 15)
        press(17, onTap)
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
    intArrayOf(0xFF1C4941.toInt(), ink, 0xFF0B2826.toInt())).apply { cornerRadius = dp(30).toFloat() }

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

fun Context.primary(title: String, symbol: Int, bg: Int = coral, fg: Int = ink, onTap: () -> Unit) =
    row().apply {
        gravity = Gravity.CENTER
        pad(16, 14)
        minimumHeight = dp(52)
        background = shape(bg, 18)
        put(icon(symbol, fg), 20, 20)
        put(label(title, 16, fg, true), WRAP, left = 9)
        contentDescription = title
        press(18, onTap)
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
        background = shape(rule, 16)
        pad(4)
        fun select(secondTab: Boolean) {
            for (i in 0..1) {
                val v = band.getChildAt(i) as TextView
                v.isSelected = (i == 1) == secondTab
                v.background = if (v.isSelected) shape(white, 12) else null
                v.setTextColor(if (v.isSelected) ink else dim)
            }
        }
        listOf(first, second).forEachIndexed { i, title ->
            put(label(title, 14, ink, true).apply {
                gravity = Gravity.CENTER
                minimumHeight = dp(48)
                pad(6, 8)
                press(12) {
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
    var gap = 58
    private var level = 0f
    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val start = context.dp(gap).toFloat()
        val radius = context.dp(53).toFloat()
        val moving = phase != Phase.IDLE && android.animation.ValueAnimator.areAnimatorsEnabled()
        val time = if (moving) android.os.SystemClock.uptimeMillis() / 150.0 else 0.0
        if (gap == 58) {
            pen.style = Paint.Style.FILL
            pen.color = 0x28FFB594
            canvas.drawCircle(cx, cy, radius, pen)
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = context.dp(2).toFloat()
            pen.color = 0x50FFB594
            canvas.drawCircle(cx, cy, radius, pen)
            pen.color = coral
            if (phase == Phase.RECORDING)
                canvas.drawArc(cx-radius, cy-radius, cx+radius, cy+radius, -90f, seconds * 360f / LIMIT, false, pen)
            else if (phase != Phase.IDLE)
                canvas.drawArc(cx-radius, cy-radius, cx+radius, cy+radius, (time*55).toFloat(), 100f, false, pen)
        }
        val count = ((cx - start) / context.dp(5)).roundToInt().coerceIn(5, 33)
        val step = (cx - start) / count
        if (step <= 0) return
        pen.strokeWidth = step * .55f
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
                pen.color = if (phase == Phase.RECORDING || t < .42f) coral else 0xFF99DFCA.toInt()
                pen.alpha = (245 - t * 165).toInt()
                canvas.drawLine(x, cy - half, x, cy + half, pen)
            }
        }
        if (moving) postInvalidateOnAnimation()
    }
}
