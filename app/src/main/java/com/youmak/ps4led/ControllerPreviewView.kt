package com.youmak.ps4led

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * Hero DualShock 4 silhouette with a real-time multi-layer glowing LED lightbar.
 * Visually reflects the selected color or active animated effect.
 */
class ControllerPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private var ledColor = Color.rgb(1, 55, 255)
    private var pulseScale = 1f

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * dp
        color = Color.argb(65, 255, 255, 255)
    }
    private val shoulderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val touchpadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(18, 22, 34)
    }
    private val touchpadStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * dp
        color = Color.argb(55, 255, 255, 255)
    }
    private val barGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barCorePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 255, 255, 255)
    }
    private val gripDetailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(26, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * dp
    }
    private val reflectionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val controllerPath = Path()
    private val leftShoulderPath = Path()
    private val rightShoulderPath = Path()
    private val lightbarRect = RectF()
    private val touchpadRect = RectF()

    fun setLedColor(rgb: Rgb) {
        val c = Color.rgb(rgb.r.coerceIn(1, 255), rgb.g.coerceIn(1, 255), rgb.b.coerceIn(1, 255))
        if (c != ledColor) {
            ledColor = c
            invalidate()
        }
    }

    fun getLedColor(): Int = ledColor

    fun triggerPulse() {
        animate().cancel()
        pulseScale = 1.18f
        animate()
            .scaleX(1.025f)
            .scaleY(1.025f)
            .setDuration(110)
            .withEndAction {
                pulseScale = 1f
                animate().scaleX(1f).scaleY(1f).setDuration(220).start()
                invalidate()
            }
            .start()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w / 2f
        val cy = h * 0.50f
        val unit = min(w * 0.90f, h * 1.55f)
        val halfW = unit * 0.44f
        val topY = cy - unit * 0.24f
        val bottomY = cy + unit * 0.28f

        val r = Color.red(ledColor)
        val g = Color.green(ledColor)
        val b = Color.blue(ledColor)
        val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        val glowStrength = (0.35f + 0.65f * lum).coerceIn(0.28f, 1f) * pulseScale

        // 1. Wide ambient radial halo around the lightbar
        val auraRadius = unit * 0.42f
        val auraCy = topY + unit * 0.085f
        auraPaint.shader = RadialGradient(
            cx, auraCy, auraRadius,
            intArrayOf(
                Color.argb((120 * glowStrength).toInt().coerceIn(0, 200), r, g, b),
                Color.argb((42 * glowStrength).toInt().coerceIn(0, 140), r, g, b),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, auraCy, auraRadius, auraPaint)

        // 2. Shoulder buttons (L2/R2 recessed silhouettes)
        leftShoulderPath.reset()
        leftShoulderPath.moveTo(cx - halfW * 0.72f, topY + unit * 0.01f)
        leftShoulderPath.quadTo(cx - halfW * 0.54f, topY - unit * 0.055f, cx - halfW * 0.34f, topY)
        leftShoulderPath.lineTo(cx - halfW * 0.36f, topY + unit * 0.06f)
        leftShoulderPath.lineTo(cx - halfW * 0.70f, topY + unit * 0.06f)
        leftShoulderPath.close()

        rightShoulderPath.reset()
        rightShoulderPath.moveTo(cx + halfW * 0.72f, topY + unit * 0.01f)
        rightShoulderPath.quadTo(cx + halfW * 0.54f, topY - unit * 0.055f, cx + halfW * 0.34f, topY)
        rightShoulderPath.lineTo(cx + halfW * 0.36f, topY + unit * 0.06f)
        rightShoulderPath.lineTo(cx + halfW * 0.70f, topY + unit * 0.06f)
        rightShoulderPath.close()

        shoulderPaint.color = Color.rgb(34, 41, 58)
        canvas.drawPath(leftShoulderPath, shoulderPaint)
        canvas.drawPath(rightShoulderPath, shoulderPaint)
        canvas.drawPath(leftShoulderPath, bodyStrokePaint)
        canvas.drawPath(rightShoulderPath, bodyStrokePaint)

        // 3. DualShock 4 back silhouette path
        controllerPath.reset()
        controllerPath.moveTo(cx - halfW * 0.36f, topY + unit * 0.012f)
        // Top ridge across lightbar
        controllerPath.lineTo(cx + halfW * 0.36f, topY + unit * 0.012f)
        // Right shoulder curve
        controllerPath.cubicTo(
            cx + halfW * 0.62f, topY - unit * 0.005f,
            cx + halfW * 0.80f, topY + unit * 0.04f,
            cx + halfW * 0.88f, topY + unit * 0.19f
        )
        // Right outer grip
        controllerPath.cubicTo(
            cx + halfW * 0.99f, cy + unit * 0.08f,
            cx + halfW * 1.03f, bottomY - unit * 0.02f,
            cx + halfW * 0.85f, bottomY + unit * 0.025f
        )
        // Right grip tip
        controllerPath.cubicTo(
            cx + halfW * 0.72f, bottomY + unit * 0.055f,
            cx + halfW * 0.60f, bottomY - unit * 0.01f,
            cx + halfW * 0.49f, cy + unit * 0.14f
        )
        // Inner arch between grips
        controllerPath.cubicTo(
            cx + halfW * 0.38f, cy + unit * 0.085f,
            cx - halfW * 0.38f, cy + unit * 0.085f,
            cx - halfW * 0.49f, cy + unit * 0.14f
        )
        // Left grip tip
        controllerPath.cubicTo(
            cx - halfW * 0.60f, bottomY - unit * 0.01f,
            cx - halfW * 0.72f, bottomY + unit * 0.055f,
            cx - halfW * 0.85f, bottomY + unit * 0.025f
        )
        // Left outer grip
        controllerPath.cubicTo(
            cx - halfW * 1.03f, bottomY - unit * 0.02f,
            cx - halfW * 0.99f, cy + unit * 0.08f,
            cx - halfW * 0.88f, topY + unit * 0.19f
        )
        // Left shoulder curve back to start
        controllerPath.cubicTo(
            cx - halfW * 0.80f, topY + unit * 0.04f,
            cx - halfW * 0.62f, topY - unit * 0.005f,
            cx - halfW * 0.36f, topY + unit * 0.012f
        )
        controllerPath.close()

        // Chassis gradient fill (deep obsidian titanium)
        bodyPaint.shader = LinearGradient(
            cx, topY, cx, bottomY,
            intArrayOf(
                Color.rgb(42, 49, 68),
                Color.rgb(24, 29, 42),
                Color.rgb(16, 20, 30)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(controllerPath, bodyPaint)

        // Subtle LED color bounce reflection onto the upper chassis
        canvas.save()
        canvas.clipPath(controllerPath)
        reflectionPaint.shader = RadialGradient(
            cx, topY + unit * 0.05f, halfW * 0.62f,
            intArrayOf(
                Color.argb((110 * glowStrength).toInt().coerceIn(0, 160), r, g, b),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(cx - halfW, topY, cx + halfW, bottomY, reflectionPaint)
        canvas.restore()

        // Crisp body outline
        canvas.drawPath(controllerPath, bodyStrokePaint)

        // Subtle inner grip contour curves
        canvas.drawLine(
            cx - halfW * 0.52f, cy + unit * 0.02f,
            cx - halfW * 0.72f, bottomY - unit * 0.06f,
            gripDetailPaint
        )
        canvas.drawLine(
            cx + halfW * 0.52f, cy + unit * 0.02f,
            cx + halfW * 0.72f, bottomY - unit * 0.06f,
            gripDetailPaint
        )

        // USB Micro-B port hint right above lightbar
        val portW = unit * 0.085f
        val portH = unit * 0.014f
        touchpadPaint.color = Color.rgb(10, 13, 20)
        canvas.drawRoundRect(
            cx - portW / 2f, topY + unit * 0.020f,
            cx + portW / 2f, topY + unit * 0.020f + portH,
            portH, portH,
            touchpadPaint
        )

        // Rear subtle chamfer frame around the lightbar recess
        val barW = halfW * 0.66f
        val barH = unit * 0.046f
        val barTop = topY + unit * 0.052f
        touchpadRect.set(
            cx - barW / 2f - 4f * dp,
            barTop - 3.5f * dp,
            cx + barW / 2f + 4f * dp,
            barTop + barH + 3.5f * dp
        )
        touchpadPaint.color = Color.rgb(11, 14, 22)
        canvas.drawRoundRect(touchpadRect, barH, barH, touchpadPaint)
        canvas.drawRoundRect(touchpadRect, barH, barH, touchpadStrokePaint)

        // Soft glowing lightbar bloom layers
        lightbarRect.set(cx - barW / 2f, barTop, cx + barW / 2f, barTop + barH)
        barGlowPaint.color = Color.argb((75 * glowStrength).toInt().coerceIn(0, 150), r, g, b)
        canvas.drawRoundRect(
            lightbarRect.left - 10f * dp,
            lightbarRect.top - 7f * dp,
            lightbarRect.right + 10f * dp,
            lightbarRect.bottom + 7f * dp,
            barH, barH, barGlowPaint
        )
        barGlowPaint.color = Color.argb((130 * glowStrength).toInt().coerceIn(0, 210), r, g, b)
        canvas.drawRoundRect(
            lightbarRect.left - 4f * dp,
            lightbarRect.top - 3f * dp,
            lightbarRect.right + 4f * dp,
            lightbarRect.bottom + 3f * dp,
            barH, barH, barGlowPaint
        )

        // Vibrant core lightbar
        barCorePaint.color = ledColor
        canvas.drawRoundRect(lightbarRect, barH / 2f, barH / 2f, barCorePaint)

        // Specular center filament highlight
        barHighlightPaint.alpha = (95 + (115 * lum).toInt()).coerceIn(60, 210)
        canvas.drawRoundRect(
            lightbarRect.left + barW * 0.08f,
            lightbarRect.top + barH * 0.22f,
            lightbarRect.right - barW * 0.08f,
            lightbarRect.top + barH * 0.48f,
            barH, barH,
            barHighlightPaint
        )
    }
}
