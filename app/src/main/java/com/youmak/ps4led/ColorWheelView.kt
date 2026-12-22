package com.youmak.ps4led

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Smooth radial HSV Color Wheel view for console-grade color selection.
 */
class ColorWheelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private val huePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val satPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * dp
        color = Color.argb(65, 255, 255, 255)
    }
    private val thumbShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f * dp
        color = Color.argb(120, 0, 0, 0)
    }
    private val thumbStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * dp
        color = Color.WHITE
    }
    private val thumbFill = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cx = 0f
    private var cy = 0f
    private var radius = 0f
    private var hue = 240f
    private var sat = 1f
    private var value = 1f
    private var active = false
    private var listener: ((Rgb) -> Unit)? = null
    private var hsvListener: ((Float, Float) -> Unit)? = null

    fun setOnColorChangedListener(listener: (Rgb) -> Unit) {
        this.listener = listener
    }

    fun setOnHsvChangedListener(listener: (Float, Float) -> Unit) {
        this.hsvListener = listener
    }

    fun setHsv(h: Float, s: Float) {
        hue = ((h % 360f) + 360f) % 360f
        sat = s.coerceIn(0f, 1f)
        invalidate()
    }

    fun setRgb(r: Int, g: Int, b: Int) {
        val hsv = FloatArray(3)
        Color.RGBToHSV(r.coerceIn(1, 255), g.coerceIn(1, 255), b.coerceIn(1, 255), hsv)
        hue = hsv[0]
        sat = hsv[1]
        value = hsv[2].coerceAtLeast(0.15f)
        invalidate()
    }

    fun currentRgb(): Rgb = Rgb.fromHsv(hue, sat, value, minVal = 1)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        cy = h / 2f
        radius = (min(w, h) / 2f) - 12f * dp
        if (radius <= 0f) return

        val colors = intArrayOf(
            Color.RED,
            Color.MAGENTA,
            Color.BLUE,
            Color.CYAN,
            Color.GREEN,
            Color.YELLOW,
            Color.RED
        )
        huePaint.shader = SweepGradient(cx, cy, colors, null)
        satPaint.shader = RadialGradient(
            cx, cy, radius,
            Color.WHITE,
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (radius <= 0f) return

        canvas.drawCircle(cx, cy, radius, huePaint)
        canvas.drawCircle(cx, cy, radius, satPaint)
        canvas.drawCircle(cx, cy, radius, rimPaint)

        // Android SweepGradient goes clockwise starting at 3 o'clock (0°),
        // with colors reversed to match negative hue angle math.
        val rad = (-hue * PI / 180.0)
        val dist = sat * radius
        val tx = cx + (cos(rad) * dist).toFloat()
        val ty = cy + (sin(rad) * dist).toFloat()
        val r = 11.5f * dp
        thumbFill.color = Rgb.fromHsv(hue, sat, 1f).toColorInt()
        canvas.drawCircle(tx, ty, r, thumbFill)
        canvas.drawCircle(tx, ty, r, thumbShadow)
        canvas.drawCircle(tx, ty, r, thumbStroke)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val dist = hypot(event.x - cx, event.y - cy)
                if (dist > radius + 14f * dp) return false
                active = true
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouch(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!active) return false
                updateFromTouch(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (active) {
                    updateFromTouch(event.x, event.y)
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
                active = false
                return true
            }
        }
        return true
    }

    private fun updateFromTouch(x: Float, y: Float) {
        val dx = x - cx
        val dy = y - cy
        val dist = hypot(dx, dy)
        sat = (dist / radius.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val angle = -Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        hue = ((angle % 360f) + 360f) % 360f
        invalidate()
        hsvListener?.invoke(hue, sat)
        listener?.invoke(currentRgb())
    }
}
