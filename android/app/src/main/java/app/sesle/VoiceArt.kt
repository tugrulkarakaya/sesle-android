package app.sesle

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.FrameLayout
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal fun Context.speechButton() = GradientDrawable(GradientDrawable.Orientation.TL_BR,
    intArrayOf(0xFFFFB899.toInt(), 0xFFFF9375.toInt(), 0xFFFF765C.toInt())).apply {
    shape = GradientDrawable.OVAL
    setStroke(dp(1), 0x77FFF0DC)
}

internal fun Context.wash(from: Int, to: Int, radius: Int = 26) =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(from, to)).apply {
        cornerRadius = dp(radius).toFloat()
    }

/** The onboarding illustration uses vector primitives so it stays sharp on any density. */
internal class VoiceArt(context: Context, private val dark: Boolean) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val salmon = LinearGradient(0f, 11f, 64f, 76f,
        0xFFFFB394.toInt(), 0xFFFF7258.toInt(), Shader.TileMode.CLAMP)
    private val glow = RadialGradient(43f, 45f, 46f, 0x3BFF906D, Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private val cream = 0xFFFFF8E9.toInt()
    private val leaf = 0xFF92E1C3.toInt()
    private val sparkle = Path().apply {
        moveTo(0f,-1f)
        cubicTo(.15f,-.24f,.27f,-.13f,1f,0f)
        cubicTo(.29f,.12f,.13f,.26f,0f,1f)
        cubicTo(-.14f,.26f,-.26f,.13f,-1f,0f)
        cubicTo(-.29f,-.12f,-.14f,-.28f,0f,-1f)
        close()
    }
    private val trace = Path()
    private val tail = Path().apply {
        moveTo(204f, 61f)
        lineTo(202f, 76f)
        quadTo(202f, 79f, 205f, 77f)
        lineTo(226f, 63f)
        close()
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    private fun fill(value: Int) {
        brush.style = Paint.Style.FILL
        brush.color = value
        brush.shader = null
    }
    private fun line(value: Int, thickness: Float) {
        fill(value)
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = thickness
    }
    private fun Canvas.star(x: Float, y: Float, size: Float, value: Int) {
        fill(value)
        save()
        translate(x,y)
        scale(size,size)
        drawPath(sparkle,brush)
        restore()
    }

    override fun onDraw(canvas: Canvas) = with(canvas) {
        val unit = min(this@VoiceArt.width / 300f, this@VoiceArt.height / 96f)
        save()
        translate((this@VoiceArt.width - unit * 300f) / 2f, (this@VoiceArt.height - unit * 96f) / 2f)
        scale(unit, unit)
        fill(white)
        brush.shader = glow
        drawCircle(43f,45f,46f,brush)
        line(if (dark) 0x3DB7EBCD else 0x3312664D, 1f)
        drawCircle(44f,48f,39f,brush)
        fill(coral)
        brush.shader = salmon
        drawCircle(44f,48f,31f,brush)
        line(ink, 3f)
        drawRoundRect(37f,31f,51f,51f,7f,7f,brush)
        drawArc(31f,31f,57f,57f,0f,180f,false,brush)
        drawLine(44f,58f,44f,64f,brush)
        drawLine(39f,64f,49f,64f,brush)
        for (i in -3..3) {
            line(if (dark) 0x4086D6BA else 0x2E58957B, .8f)
            trace.reset()
            trace.moveTo(78f, 48f + i)
            trace.cubicTo(110f, 48f + i * 7, 124f, 48f - i * 10, 153f, 48f)
            trace.cubicTo(166f, 48f + i * 5, 182f, 48f + i, 209f, 48f)
            drawPath(trace, brush)
        }
        for (i in 0..22) {
            val x = 87f + i * 4.8f
            val f = i / 22.0
            val h = 1f + (sin(PI * f) * (.59 + .41 * cos(i * .93)) * 27).toFloat()
            line(if (i < 12) coral else if (dark) leaf else green, 2.7f)
            drawLine(x,48f-h,x,48f+h,brush)
        }
        save()
        rotate(8f,237f,44f)
        fill(if (dark) 0xFF70CCAD.toInt() else 0xFF9DE2CA.toInt())
        drawRoundRect(199f,14f,280f,69f,14f,14f,brush)
        restore()
        save()
        rotate(-7f,228f,46f)
        fill(if (dark) 0x38072220 else 0x15182D25)
        drawRoundRect(190f,21f,273f,72f,13f,13f,brush)
        fill(if (dark) cream else ink)
        drawRoundRect(189f,17f,271f,68f,14f,14f,brush)
        drawPath(tail,brush)
        line(if (dark) ink else white,3.5f)
        drawLine(203f,33f,253f,33f,brush)
        drawLine(203f,43f,245f,43f,brush)
        drawLine(203f,53f,229f,53f,brush)
        line(coral,2.5f)
        drawLine(235f,49f,235f,57f,brush)
        restore()
        star(282f,15f,10f, coral)
        star(291f,31f,5f, if (dark) cream else green)
        star(81f,13f,5f, if (dark) leaf else green)
        star(178f,76f,6f, coral)
        restore()
    }
}

/** Recording progress doubles as a clock. Avoid invalidating the rest of the screen every frame. */
internal class RecordingClock(context: Context) : FrameLayout(context) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private val bounds = RectF()
    var second = 0
        set(value) { if (value != field) { field = value; invalidate() } }

    init { setWillNotDraw(false) }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(cx,cy) - context.dp(6)
        if (radius <= 0f) return
        bounds.set(cx - radius,cy - radius,cx + radius,cy + radius)
        pen.strokeWidth = context.dp(4).toFloat()
        pen.color = 0xFFE2EAE4.toInt()
        canvas.drawOval(bounds, pen)
        pen.color = if (LIMIT - second <= 10) rust else coral
        canvas.drawArc(bounds,-90f,360f * second / LIMIT,false,pen)
        canvas.save()
        for (tick in 0 until 60) {
            val major = tick % 5 == 0
            pen.strokeWidth = if (major) context.dp(2).toFloat() else resources.displayMetrics.density
            pen.color = if (major) 0xAA62827A.toInt() else 0x4449695E
            canvas.drawLine(cx,cy-radius+context.dp(9),cx,cy-radius+context.dp(if (major) 15 else 11),pen)
            canvas.rotate(6f,cx,cy)
        }
        canvas.restore()
    }
}

/** A small, noninteractive preview of the optional overlay above a text field. */
internal class BubblePreview(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mic = requireNotNull(context.getDrawable(R.drawable.mic)).mutate().apply {
        setTint(white)
        setBounds(60, 11, 81, 32)
    }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) = with(canvas) {
        save()
        val scale = min(this@BubblePreview.width / 96f, this@BubblePreview.height / 71f)
        scale(scale,scale)
        paint.color = 0x0E0B3B31
        drawRoundRect(4f,18f,80f,68f,11f,11f,paint)
        paint.color = white
        drawRoundRect(3f,14f,79f,64f,11f,11f,paint)
        paint.color = 0xFF80A89B.toInt()
        drawRoundRect(12f,24f,42f,28f,2f,2f,paint)
        paint.color = 0xFFDFEDE6.toInt()
        for (r in 0..1) for (c in 0..6) {
            val x = 11f + 9 * c
            val y = 36f + 10 * r
            drawRoundRect(x,y,x+7,y+7,2f,2f,paint)
        }
        paint.color = 0x29103430
        drawCircle(71f,24f,20f,paint)
        paint.color = ink
        drawCircle(70f,21f,20f,paint)
        mic.draw(canvas)
        paint.color = coral
        drawCircle(84f,7f,4.5f,paint)
        restore()
    }
}
