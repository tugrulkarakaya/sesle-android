package app.sesle

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Controls expand towards the screen centre. Start and stop stay under the same thumb. */
internal class OverlayBar(context: Context, private val onLeft: Boolean) : LinearLayout(context) {
    private var level: AudioLevel? = null
    private var clock: TextView? = null
    private var shownSecond = -1
    private var idleControl: RestingMic? = null
    val isIdle get() = idleControl != null && !holding
    var holding = false
        private set

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL
        pad(10)
        background = context.wash(0xFF1C5047.toInt(), 0xFF0E312E.toInt(), 36)
        clipChildren = false
    }

    private fun microphone(onStart: () -> Unit) =
        context.icon(R.drawable.mic, white, context.getString(R.string.overlay_start)).apply {
            pad(12)
            background = context.shape(ink, 24, coral)
            press(24, onStart)
        }

    fun idle(
        size: Int = 2, opacity: Int = 85, compact: Boolean = false, dot: Boolean = false,
        onStart: () -> Unit
    ): View {
        background = null
        pad(4)
        val mic = RestingMic(context, size, compact, dot).apply {
            alpha = opacity.coerceIn(30, 100) / 100f
            contentDescription = context.getString(R.string.overlay_start)
            press(30, onStart)
        }
        idleControl = mic
        put(mic, 60, 60)
        return mic
    }

    fun compact(value: Boolean) {
        idleControl?.compact(value)
    }

    /** Only the artwork shrinks. The voice control keeps a 60 dp hit area even in dot mode. */
    private class RestingMic(context: Context, size: Int, compact: Boolean, dot: Boolean) : View(context) {
        private val normalDp = 36 + size.coerceIn(0, 3) * 8
        private val smallDp = if (dot) 14 else (normalDp * .65f).roundToInt()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shading = android.graphics.LinearGradient(
            0f, 0f, 0f, context.dp(60).toFloat(), 0xFF24594E.toInt(), 0xFF0B2A28.toInt(),
            android.graphics.Shader.TileMode.CLAMP)
        private val glyph = requireNotNull(context.getDrawable(R.drawable.mic)).mutate().apply {
            setTint(white)
        }
        private var diameter = context.dp(if (compact) smallDp else normalDp).toFloat()
        private var shrinkAnimation: ValueAnimator? = null

        fun compact(value: Boolean) {
            val target = context.dp(if (value) smallDp else normalDp).toFloat()
            shrinkAnimation?.cancel()
            if (target == diameter) return
            if (!isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) {
                diameter = target
                invalidate()
                return
            }
            shrinkAnimation = ValueAnimator.ofFloat(diameter, target).apply {
                duration = 180L
                addUpdateListener {
                    diameter = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        override fun onDetachedFromWindow() {
            shrinkAnimation?.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val x = width / 2f
            val y = height / 2f
            val radius = diameter / 2f
            paint.color = coral
            canvas.drawCircle(x, y, radius, paint)
            paint.shader = shading
            canvas.drawCircle(x, y, radius - context.dp(1), paint)
            paint.shader = null
            if (diameter <= context.dp(18)) {
                paint.color = coral
                canvas.drawCircle(x, y, radius * .47f, paint)
            } else {
                val half = diameter * .255f
                glyph.setBounds((x - half).roundToInt(), (y - half).roundToInt(),
                    (x + half).roundToInt(), (y + half).roundToInt())
                glyph.draw(canvas)
            }
        }
    }

    private fun controls(primary: View, centre: View, cancel: () -> Unit, dismiss: Boolean = false) {
        val close = context.icon(R.drawable.close, white,
            context.getString(if (dismiss) R.string.sheet_close else R.string.overlay_cancel)).apply {
            pad(13)
            press(24, cancel)
        }
        put(if (onLeft) primary else close, 48, 48)
        put(centre, WRAP, WRAP, 1f)
        put(if (onLeft) close else primary, 48, 48)
    }

    fun recording(onStop: () -> Unit, cancel: () -> Unit) =
        recording(onStop, cancel, onCompose = null, mode = null)

    /** A selected mode is a status, never a toggle back to automatic insertion. */
    fun recording(onStop: () -> Unit, cancel: () -> Unit, onCompose: (() -> Unit)?, mode: Int?) {
        val stopLabel = if (mode == null) R.string.overlay_stop else R.string.compose_stop
        val stop = context.icon(R.drawable.stop, ink, context.getString(stopLabel)).apply {
            pad(10)
            background = context.speechButton()
            press(24, onStop)
        }
        val wave = AudioLevel(context)
        val time = context.label("00:00", 16, white, true).apply {
            fontFeatureSettings = "tnum"
            minimumWidth = kotlin.math.ceil(paint.measureText("00:00")).toInt()
            gravity = Gravity.CENTER
            maxLines = 1
        }
        clock = time
        level = wave
        val spark = onCompose?.let { select ->
            context.icon(R.drawable.spark, coral, context.getString(R.string.compose_mode)).apply {
                background = android.graphics.drawable.InsetDrawable(context.shape(0x1FFFFFFF, 20), context.dp(4))
                pad(12)
                press(24, select)
            }
        }
        controls(stop, context.row().apply {
            pad(if (spark != null) 4 else 8, 0)
            if (spark != null && !onLeft) put(spark, 48, 48)
            if (mode == null) {
                put(wave, if (spark == null) 32 else 24, 26)
                put(time, WRAP, WRAP, 1f, left = 8)
            } else {
                put(wave, 24, 26)
                put(context.column().apply {
                    gravity = Gravity.CENTER
                    put(context.label(context.getString(mode), 13, coral, true).apply {
                        isSelected = true
                        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }, WRAP)
                    put(time, WRAP, top = 1)
                }, WRAP, WRAP, 1f, left = 8)
                put(context.icon(R.drawable.spark, coral), 22, 22, left = 8)
            }
            if (spark != null && onLeft) put(spark, 48, 48)
        }, cancel)
    }

    private var reviewHeight = 0
    private var reviewWidth = 0
    val isReview get() = reviewWidth > 0

    fun review(content: View) {
        reviewWidth = context.dp(340)
        reviewHeight = context.dp(420)
        background = context.shape(white, 24, rule)
        clipToOutline = true
        pad(1)
        put(ScrollView(context).apply {
            accessibilityPaneTitle = context.getString(R.string.compose_title)
            isSaveEnabled = false
            addView(content, FILL, WRAP)
        })
    }

    /** WindowManager measures again on attach, so the IME limit must survive the first layout. */
    fun boundReview(width: Int, height: Int) {
        val w = width.coerceIn(1, context.dp(340))
        val h = height.coerceIn(1, context.dp(420))
        if (reviewWidth == w && reviewHeight == h) return
        reviewWidth = w
        reviewHeight = h
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!isReview) return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        fun limit(value: Int, parent: Int) = if (MeasureSpec.getMode(parent) == MeasureSpec.UNSPECIFIED) value
            else minOf(value, MeasureSpec.getSize(parent))
        super.onMeasure(MeasureSpec.makeMeasureSpec(limit(reviewWidth, widthMeasureSpec), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(limit(reviewHeight, heightMeasureSpec), MeasureSpec.AT_MOST))
    }

    /** Keep the pressed child attached to prevent a synthetic ACTION_CANCEL during a hold. */
    fun holding(button: View) {
        holding = true
        for (i in childCount - 1 downTo 0) if (getChildAt(i) !== button) removeViewAt(i)
        pad(4)
        background = context.wash(0xFF1C5047.toInt(), 0xFF0E312E.toInt(), 34)
        button.isPressed = false
        button.alpha = 1f
        button.layoutParams = LayoutParams(context.dp(60), context.dp(60))
        compact(false)
        val wave = AudioLevel(context)
        val time = context.label(context.getString(R.string.overlay_starting), 14, white, true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        clock = time
        level = wave
        val content = context.column().apply {
            pad(10, 2)
            gravity = Gravity.CENTER
            put(context.row().apply {
                put(wave, 28, 20)
                put(time, WRAP, WRAP, 1f, left = 8)
            }, WRAP)
            put(context.label(context.getString(R.string.bubble_release), 13, coral, true).apply {
                gravity = Gravity.CENTER
                maxLines = 2
            }, WRAP, top = 2)
        }
        addView(content, if (onLeft) 1 else 0,
            LayoutParams(context.dp(158), WRAP, 1f))
    }

    fun sample(seconds: Int, amplitude: Float) {
        level?.sample(amplitude)
        if (shownSecond == seconds) return
        shownSecond = seconds
        val remaining = (LIMIT - seconds).coerceAtLeast(0)
        clock?.apply {
            if (remaining <= 10) {
                text = context.getString(R.string.overlay_short_time, remaining)
                setTextColor(coral)
                contentDescription = resources.getQuantityString(R.plurals.overlay_remaining, remaining, remaining)
            } else {
                text = timer(seconds)
                contentDescription = resources.getQuantityString(R.plurals.overlay_elapsed, seconds, seconds)
            }
        }
    }

    fun busy(status: String, cancel: () -> Unit) {
        val indicator = object : View(context) {
            private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = context.dp(2).toFloat()
                strokeCap = Paint.Cap.ROUND
            }

            override fun onDraw(canvas: Canvas) {
                val centre = width / 2f
                val radius = centre * .42f
                val moving = isAttachedToWindow && ValueAnimator.areAnimatorsEnabled()
                val angle = if (moving) android.os.SystemClock.uptimeMillis() % 900 * .4f else -90f
                stroke.color = 0x38FFFFFF
                canvas.drawCircle(centre, centre, radius, stroke)
                stroke.color = coral
                canvas.drawArc(centre - radius, centre - radius, centre + radius, centre + radius,
                    angle, 235f, false, stroke)
                if (moving) postInvalidateOnAnimation()
            }
        }
        indicator.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val message = context.label(status, 14, white, true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        }
        controls(indicator, message, cancel)
    }

    fun ready(note: String?, onStart: () -> Unit, copy: () -> Unit, dismiss: () -> Unit): View {
        val action = context.row().apply {
            pad(10, 4)
            minimumHeight = context.dp(48)
            put(context.icon(R.drawable.copy, coral), 18, 18)
            put(context.column().apply {
                put(context.label(context.getString(R.string.overlay_copy), 15, coral, true).apply { maxLines = 1 }, WRAP)
                if (note != null) put(context.label(note, 12, white).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, WRAP)
            }, WRAP, WRAP, 1f, left = 8)
            contentDescription = if (note == null) context.getString(R.string.overlay_copy_last)
                else context.getString(R.string.overlay_copy_note, note)
            press(22, copy)
        }
        val button = microphone(onStart)
        controls(button, action, dismiss, dismiss = true)
        return button
    }

    /** A short history of actual peaks. Silence stays flat even if the recorder is running. */
    private class AudioLevel(context: Context) : View(context) {
        private val heights = FloatArray(8)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = coral
            strokeCap = Paint.Cap.ROUND
        }

        fun sample(amplitude: Float) {
            heights.copyInto(heights, 0, 1)
            heights[heights.lastIndex] = sqrt(amplitude.coerceIn(0f, 1f))
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val step = width.toFloat() / heights.size
            val middle = height / 2f
            paint.strokeWidth = step * .62f
            for (i in heights.indices) {
                val x = step * (i + .5f)
                val h = middle * (.02f + .82f * heights[i])
                canvas.drawLine(x, middle - h, x, middle + h, paint)
            }
        }
    }
}
