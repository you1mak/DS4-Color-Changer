package com.youmak.ps4led

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Compact sleek glowing battery bar for DualShock 4 charge telemetry.
 */
class BatteryBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(45, 255, 255, 255)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var level: Int = -1

    fun setBatteryLevel(percent: Int?) {
        val next = percent?.coerceIn(0, 100) ?: -1
        if (next != level) {
            level = next
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        val w = width.toFloat()
        if (w <= 0f || h <= 0f) return
        val radius = h / 2f
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        if (level < 0) return
        val frac = (level / 100f).coerceIn(0.05f, 1f)
        fillPaint.color = when {
            level >= 60 -> Color.rgb(34, 197, 94)
            level >= 30 -> Color.rgb(234, 179, 8)
            level >= 15 -> Color.rgb(249, 115, 22)
            else -> Color.rgb(239, 68, 68)
        }
        rect.set(0f, 0f, w * frac, h)
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
    }
}
