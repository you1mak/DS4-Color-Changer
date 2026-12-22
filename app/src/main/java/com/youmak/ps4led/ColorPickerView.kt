package com.youmak.ps4led

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.max

/**
 * Upgraded HSV Saturation/Value square + Hue strip picker.
 * Fixes the inverted hue strip / touch mismatch bug from the original implementation
 * and uses proper density-independent sizing (dp) with rounded corners & glowing reticle.
 */
class ColorPickerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private enum class TouchControl { NONE, SV, HUE }

    private val dp = resources.displayMetrics.density
    private val cornerRadius = 16f * dp
    private val hueCornerRadius = 12f * dp

    private val svPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blackGradientPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val huePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * dp
        color = Color.argb(48, 255, 255, 255)
    }
    private val thumbOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * dp
        color = Color.WHITE
    }
    private val thumbShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f * dp
        color = Color.argb(120, 0, 0, 0)
    }
    private val thumbFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val clipPath = Path()

    private var hue = 240f
    private var sat = 1f
    private var value = 0.31f
    private var listener: ((Rgb) -> Unit)? = null
    private var hsvListener: ((Float, Float, Float) -> Unit)? = null

    private var svBounds = RectF()
    private var hueBounds = RectF()
    private var touchControl = TouchControl.NONE

    fun setOnColorChangedListener(listener: (Rgb) -> Unit) {
        this.listener = listener
    }

    fun setOnHsvChangedListener(listener: (Float, Float, Float) -> Unit) {
        this.hsvListener = listener
    }

    fun setHsv(h: Float, s: Float, v: Float, notify: Boolean = false) {
        hue = ((h % 360f) + 360f) % 360f
        sat = s.coerceIn(0f, 1f)
        value = v.coerceIn(0f, 1f)
        rebuildSvShader()
        invalidate()
        if (notify) {
            hsvListener?.invoke(hue, sat, value)
            listener?.invoke(currentRgb())
        }
    }

    fun setRgb(r: Int, g: Int, b: Int, notify: Boolean = false) {
        val hsv = FloatArray(3)
        Color.RGBToHSV(r.coerceIn(1, 255), g.coerceIn(1, 255), b.coerceIn(1, 255), hsv)
        setHsv(hsv[0], hsv[1], hsv[2], notify)
    }

    fun currentRgb(): Rgb = Rgb.fromHsv(hue, sat, value, minVal = 1)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val pad = 4f * dp
        val gap = 14f * dp
        val hueWidth = 30f * dp
        val svW = max(2f, w - hueWidth - gap - pad * 2f)
        val svH = max(2f, h - pad * 2f)
        svBounds = RectF(pad, pad, pad + svW, pad + svH)
        hueBounds = RectF(pad + svW + gap, pad, pad + svW + gap + hueWidth, pad + svH)
        rebuildShaders()
    }

    private fun rebuildShaders() {
        if (svBounds.width() <= 0f || svBounds.height() <= 0f) return
        rebuildSvShader()
        blackGradientPaint.shader = LinearGradient(
            0f, svBounds.top, 0f, svBounds.bottom,
            Color.TRANSPARENT, Color.BLACK,
            Shader.TileMode.CLAMP
        )
        // Proper ascending HSV order (0° -> 360°) matching touch math 1:1.
        val hsvColors = intArrayOf(
            Color.RED,
            Color.YELLOW,
            Color.GREEN,
            Color.CYAN,
            Color.BLUE,
            Color.MAGENTA,
            Color.RED
        )
        huePaint.shader = LinearGradient(
            0f, hueBounds.top, 0f, hueBounds.bottom,
            hsvColors, null,
            Shader.TileMode.CLAMP
        )
    }

    private fun rebuildSvShader() {
        if (svBounds.width() <= 0f || svBounds.height() <= 0f) return
        val hueColor = Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
        svPaint.shader = LinearGradient(
            svBounds.left, 0f, svBounds.right, 0f,
            Color.WHITE, hueColor,
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (svBounds.width() <= 0f || svBounds.height() <= 0f) return

        // SV rounded square
        clipPath.reset()
        clipPath.addRoundRect(svBounds, cornerRadius, cornerRadius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRect(svBounds, svPaint)
        canvas.drawRect(svBounds, blackGradientPaint)
        canvas.restore()
        canvas.drawRoundRect(svBounds, cornerRadius, cornerRadius, borderPaint)

        // Hue rounded vertical strip (matches touch coordinate exactly)
        canvas.drawRoundRect(hueBounds, hueCornerRadius, hueCornerRadius, huePaint)
        canvas.drawRoundRect(hueBounds, hueCornerRadius, hueCornerRadius, borderPaint)

        // SV selector reticle with live color center
        val sx = svBounds.left + sat * svBounds.width()
        val sy = svBounds.top + (1f - value) * svBounds.height()
        val r = 11f * dp
        thumbFillPaint.color = currentRgb().toColorInt()
        canvas.drawCircle(sx, sy, r, thumbFillPaint)
        canvas.drawCircle(sx, sy, r, thumbShadowPaint)
        canvas.drawCircle(sx, sy, r, thumbOuterPaint)

        // Hue selector pill indicator
        val hy = hueBounds.top + (hue / 360f) * hueBounds.height()
        val indH = 6.5f * dp
        val indRect = RectF(
            hueBounds.left - 3f * dp,
            (hy - indH).coerceAtLeast(hueBounds.top),
            hueBounds.right + 3f * dp,
            (hy + indH).coerceAtMost(hueBounds.bottom)
        )
        thumbFillPaint.color = Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
        canvas.drawRoundRect(indRect, indH, indH, thumbFillPaint)
        canvas.drawRoundRect(indRect, indH, indH, thumbShadowPaint)
        canvas.drawRoundRect(indRect, indH, indH, thumbOuterPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val touchSlop = 10f * dp
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hueHit = RectF(
                    hueBounds.left - touchSlop,
                    hueBounds.top - touchSlop,
                    hueBounds.right + touchSlop,
                    hueBounds.bottom + touchSlop
                )
                touchControl = when {
                    svBounds.contains(event.x, event.y) -> TouchControl.SV
                    hueHit.contains(event.x, event.y) -> TouchControl.HUE
                    else -> TouchControl.NONE
                }
                if (touchControl == TouchControl.NONE) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouch(event.x, event.y)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (touchControl == TouchControl.NONE) return false
                updateFromTouch(event.x, event.y)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (touchControl != TouchControl.NONE) {
                    updateFromTouch(event.x, event.y)
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
                touchControl = TouchControl.NONE
                return true
            }
        }
        return true
    }

    private fun updateFromTouch(x: Float, y: Float) {
        when (touchControl) {
            TouchControl.SV -> {
                sat = ((x - svBounds.left) / svBounds.width()).coerceIn(0f, 1f)
                value = (1f - (y - svBounds.top) / svBounds.height()).coerceIn(0f, 1f)
            }

            TouchControl.HUE -> {
                hue = ((y - hueBounds.top) / hueBounds.height() * 360f).coerceIn(0f, 360f)
                rebuildSvShader()
            }

            TouchControl.NONE -> return
        }
        invalidate()
        hsvListener?.invoke(hue, sat, value)
        listener?.invoke(currentRgb())
    }
}
