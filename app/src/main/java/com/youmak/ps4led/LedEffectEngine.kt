package com.youmak.ps4led

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object LedEffectEngine {
    /**
     * Computes a visual RGB frame (1..255) for any [LedEffect].
     * Shared between the live DS4 controller preview and the background hardware service.
     */
    fun computeFrame(
        effect: LedEffect,
        elapsedMs: Long,
        speedMultiplier: Float,
        baseColor: Rgb,
        brightnessPercent: Int,
        batteryPercent: Int?
    ): Rgb {
        val t = (elapsedMs / 1000.0) * speedMultiplier.coerceIn(0.2f, 3.0f)
        val masterScale = (brightnessPercent.coerceIn(5, 100) / 100f)

        val raw = when (effect) {
            LedEffect.STATIC -> baseColor

            LedEffect.BREATHING -> {
                // Smooth eased breathing wave from 8% to 100%
                val wave = (sin(t * PI * 0.9 - PI / 2.0) + 1.0) / 2.0
                val eased = 0.08 + 0.92 * (wave * wave)
                Rgb(
                    (baseColor.r * eased).roundToInt(),
                    (baseColor.g * eased).roundToInt(),
                    (baseColor.b * eased).roundToInt()
                )
            }

            LedEffect.RAINBOW -> {
                val hue = ((t * 55.0) % 360.0).toFloat()
                Rgb.fromHsv(hue, 1f, 1f)
            }

            LedEffect.POLICE -> {
                // Realistic alternating double-strobe red & blue
                val phase = (t * 2.2) % 2.0
                val step = (phase * 6.0).toInt()
                when (step) {
                    0, 2 -> Rgb(255, 1, 1)
                    6, 8 -> Rgb(1, 35, 255)
                    else -> Rgb(1, 1, 1)
                }
            }

            LedEffect.FIRE -> {
                // Organic multi-harmonic ember flicker
                val flicker = 0.65 +
                    0.20 * sin(t * 7.3) +
                    0.10 * sin(t * 17.9 + 1.3) +
                    0.05 * cos(t * 29.1 + 0.7)
                val f = flicker.coerceIn(0.25, 1.0)
                val greenHue = (65 + 45 * sin(t * 5.2 + 0.4)).coerceIn(30.0, 125.0)
                Rgb(
                    (255 * f).roundToInt(),
                    (greenHue * f).roundToInt(),
                    (8 * f).roundToInt()
                )
            }

            LedEffect.OCEAN -> {
                // Flowing deep sapphire to glowing turquoise tide
                val mix = (sin(t * 1.1) + 1.0) / 2.0
                val hue = (182.0 + mix * 48.0).toFloat()
                val v = (0.55 + 0.45 * ((cos(t * 1.7) + 1.0) / 2.0)).toFloat()
                Rgb.fromHsv(hue, 0.95f, v)
            }

            LedEffect.CYBERPUNK -> {
                // Smooth neon magenta -> electric purple -> cyan cycle
                val p = (t * 0.55) % 3.0
                when {
                    p < 1.0 -> lerp(Rgb(255, 1, 175), Rgb(130, 15, 255), p)
                    p < 2.0 -> lerp(Rgb(130, 15, 255), Rgb(1, 240, 255), p - 1.0)
                    else -> lerp(Rgb(1, 240, 255), Rgb(255, 1, 175), p - 2.0)
                }
            }

            LedEffect.STROBE -> {
                val on = ((t * 4.5) % 1.0) < 0.35
                if (on) baseColor else Rgb(1, 1, 1)
            }

            LedEffect.BATTERY -> {
                val pct = batteryPercent ?: return Rgb.fromHsv(215f, 0.7f, (0.4f + 0.4f * ((sin(t * 2.0) + 1.0) / 2.0)).toFloat())
                when {
                    pct >= 75 -> Rgb(10, 235, 95)        // Vibrant green
                    pct >= 50 -> Rgb(95, 230, 35)        // Lime green
                    pct >= 30 -> Rgb(255, 190, 10)       // Amber yellow
                    pct >= 15 -> Rgb(255, 85, 10)        // Warning orange
                    else -> {
                        // Pulsing critical red
                        val pulse = if (((t * 2.5) % 1.0) < 0.55) 1.0 else 0.15
                        Rgb((255 * pulse).roundToInt(), 1, 1)
                    }
                }
            }
        }

        return Rgb(
            (raw.r * masterScale).roundToInt().coerceIn(1, 255),
            (raw.g * masterScale).roundToInt().coerceIn(1, 255),
            (raw.b * masterScale).roundToInt().coerceIn(1, 255)
        )
    }

    private fun lerp(a: Rgb, b: Rgb, t: Double): Rgb {
        val k = t.coerceIn(0.0, 1.0)
        return Rgb(
            (a.r + (b.r - a.r) * k).roundToInt().coerceIn(1, 255),
            (a.g + (b.g - a.g) * k).roundToInt().coerceIn(1, 255),
            (a.b + (b.b - a.b) * k).roundToInt().coerceIn(1, 255)
        )
    }
}
