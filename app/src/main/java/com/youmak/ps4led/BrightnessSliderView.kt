package com.youmak.ps4led

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * Modern density-independent gradient slider used for Brightness (1..100%),
 * RGB channels (1..255), and Effect speed/intensity.
 */
class BrightnessSliderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * dp
        color = Color.argb(48, 255, 255, 255)
    }
    private val thumbHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * dp
        color = Color.WHITE
    }
    private val trackRect = RectF()

    private var minVal = 1
    private var maxVal = 100
    private var value = 100
    private var startColor = Color.rgb(18, 22, 34)
    private var endColor = Color.rgb(79, 142, 255)
    private var hapticsEnabled = true
    private var active = false
    private var listener: ((Int) -> Unit)? = null
    private var dragStateListener: ((Boolean) -> Unit)? = null

    fun configure(min: Int, max: Int, startColor: Int, endColor: Int) {
        this.minVal = min
        this.maxVal = max.coerceAtLeast(min + 1)
        this.value = value.coerceIn(minVal, maxVal)
        this.startColor = startColor
        this.endColor = endColor
        rebuildShader()
        invalidate()
    }

    fun setTrackColors(startColor: Int, endColor: Int) {
        if (this.startColor == startColor && this.endColor == endColor) return
        this.startColor = startColor
        this.endColor = endColor
        rebuildShader()
        invalidate()
    }

    fun setHapticsEnabled(enabled: Boolean) {
        this.hapticsEnabled = enabled
    }

    fun setValue(newValue: Int, notify: Boolean = false) {
        val clamped = newValue.coerceIn(minVal, maxVal)
        value = clamped
        invalidate()
        if (notify) listener?.invoke(value)
    }

    fun getValue(): Int = value

    fun changeBy(delta: Int) {
        val next = (value + delta).coerceIn(minVal, maxVal)
        if (next == value) return
        value = next
        invalidate()
        if (hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        listener?.invoke(value)
    }

    fun isDragging(): Boolean = active

    fun setOnValueChangedListener(listener: (Int) -> Unit) {
        this.listener = listener
    }

    fun setOnDragStateChangedListener(listener: (Boolean) -> Unit) {
        this.dragStateListener = listener
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShader()
    }

    private fun rebuildShader() {
        val left = paddingLeft + 14f * dp
        val right = width - paddingRight - 14f * dp
        if (right <= left) return
        trackPaint.shader = LinearGradient(
            left, 0f, right, 0f,
            startColor, endColor,
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerY = height / 2f
        val left = paddingLeft + 14f * dp
        val right = width - paddingRight - 14f * dp
        val span = (right - left).coerceAtLeast(1f)
        val trackHeight = 14f * dp
        val thumbRadius = 11f * dp

        trackRect.set(left, centerY - trackHeight / 2f, right, centerY + trackHeight / 2f)
        canvas.drawRoundRect(trackRect, trackHeight / 2f, trackHeight / 2f, trackPaint)
        canvas.drawRoundRect(trackRect, trackHeight / 2f, trackHeight / 2f, borderPaint)

        val fraction = (value - minVal).toFloat() / (maxVal - minVal).coerceAtLeast(1)
        val thumbX = left + fraction * span

        // Halo glow using interpolated track color
        val r = (Color.red(startColor) + (Color.red(endColor) - Color.red(startColor)) * fraction).roundToInt()
        val g = (Color.green(startColor) + (Color.green(endColor) - Color.green(startColor)) * fraction).roundToInt()
        val b = (Color.blue(startColor) + (Color.blue(endColor) - Color.blue(startColor)) * fraction).roundToInt()
        thumbHaloPaint.color = Color.argb(if (active) 115 else 65, r, g, b)
        canvas.drawCircle(thumbX, centerY, thumbRadius + (if (active) 8f else 4f) * dp, thumbHaloPaint)

        thumbPaint.color = Color.rgb(r, g, b)
        canvas.drawCircle(thumbX, centerY, thumbRadius, thumbPaint)
        canvas.drawCircle(thumbX, centerY, thumbRadius, thumbBorderPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                active = true
                dragStateListener?.invoke(true)
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouch(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!active) return false
                updateFromTouch(event.x)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (active) updateFromTouch(event.x)
                active = false
                dragStateListener?.invoke(false)
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                return true
            }
        }
        return true
    }

    private fun updateFromTouch(x: Float) {
        val left = paddingLeft + 14f * dp
        val right = width - paddingRight - 14f * dp
        val span = (right - left).coerceAtLeast(1f)
        val fraction = ((x - left) / span).coerceIn(0f, 1f)
        val next = (minVal + fraction * (maxVal - minVal)).roundToInt().coerceIn(minVal, maxVal)
        if (next != value) {
            value = next
            if (hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            listener?.invoke(value)
        }
        invalidate()
    }
}
