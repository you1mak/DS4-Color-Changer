package com.youmak.ps4led

import android.graphics.Color
import kotlin.math.roundToInt

data class Rgb(val r: Int, val g: Int, val b: Int) {
    fun clamped(minVal: Int = 1): Rgb = Rgb(
        r.coerceIn(minVal, 255),
        g.coerceIn(minVal, 255),
        b.coerceIn(minVal, 255)
    )

    fun toColorInt(): Int = Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))

    fun toHex(): String = "#%02X%02X%02X".format(
        r.coerceIn(0, 255),
        g.coerceIn(0, 255),
        b.coerceIn(0, 255)
    )

    fun toHsv(): FloatArray {
        val hsv = FloatArray(3)
        Color.RGBToHSV(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255), hsv)
        return hsv
    }

    fun luminance(): Float {
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
    }

    fun contrastingTextColor(): Int {
        return if (luminance() > 0.58f) Color.rgb(12, 16, 26) else Color.WHITE
    }

    fun scaledByBrightness(percent: Int): Rgb {
        val factor = percent.coerceIn(1, 100) / 100f
        return Rgb(
            (r * factor).roundToInt().coerceIn(1, 255),
            (g * factor).roundToInt().coerceIn(1, 255),
            (b * factor).roundToInt().coerceIn(1, 255)
        )
    }

    /**
     * Converts an RGB 0..255 channel into the hardware sysfs value.
     * Standard mode (1..128) matches the original app formula: (value * 128) / 255.
     * Full mode (1..255) writes the full channel range directly.
     */
    fun toHardware(fullRange: Boolean): Rgb {
        fun mapChannel(value: Int): Int {
            val mapped = if (fullRange) value else (value * 128) / 255
            return mapped.coerceIn(1, 255)
        }
        return Rgb(mapChannel(r), mapChannel(g), mapChannel(b))
    }

    companion object {
        fun fromColorInt(color: Int, minVal: Int = 1): Rgb = Rgb(
            Color.red(color).coerceIn(minVal, 255),
            Color.green(color).coerceIn(minVal, 255),
            Color.blue(color).coerceIn(minVal, 255)
        )

        fun fromHsv(h: Float, s: Float, v: Float, minVal: Int = 1): Rgb {
            val wrappedH = ((h % 360f) + 360f) % 360f
            val c = Color.HSVToColor(floatArrayOf(wrappedH, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))
            return fromColorInt(c, minVal)
        }

        fun parseHex(raw: String): Rgb? {
            val cleaned = raw.trim().removePrefix("#")
            val fullHex = when (cleaned.length) {
                3 -> cleaned.map { "$it$it" }.joinToString("")
                6 -> cleaned
                else -> return null
            }
            return try {
                val color = Color.parseColor("#$fullHex")
                fromColorInt(color, minVal = 1)
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class LedPreset(
    val id: String,
    val name: String,
    val r: Int,
    val g: Int,
    val b: Int,
    val category: String = "custom",
    val isCustom: Boolean = false
) {
    fun toRgb(): Rgb = Rgb(r.coerceIn(1, 255), g.coerceIn(1, 255), b.coerceIn(1, 255))
}

data class ControllerInfo(
    val basePath: String,
    val idSuffix: String,
    val isUsb: Boolean
)

data class LiveSysfsReading(
    val r: Int?,
    val g: Int?,
    val b: Int?,
    val maxBrightness: Int?,
    val battery: Int?,
    val batteryPath: String?
)

enum class LedEffect(
    val id: String,
    val labelRes: Int,
    val descRes: Int,
    val accentHex: Int
) {
    STATIC("static", R.string.effect_static, R.string.effect_static_desc, 0xFF4F8EFF.toInt()),
    BREATHING("breathing", R.string.effect_breathing, R.string.effect_breathing_desc, 0xFF60A5FA.toInt()),
    RAINBOW("rainbow", R.string.effect_rainbow, R.string.effect_rainbow_desc, 0xFFEC4899.toInt()),
    POLICE("police", R.string.effect_police, R.string.effect_police_desc, 0xFFEF4444.toInt()),
    FIRE("fire", R.string.effect_fire, R.string.effect_fire_desc, 0xFFF97316.toInt()),
    OCEAN("ocean", R.string.effect_ocean, R.string.effect_ocean_desc, 0xFF06B6D4.toInt()),
    CYBERPUNK("cyberpunk", R.string.effect_cyberpunk, R.string.effect_cyberpunk_desc, 0xFFA855F7.toInt()),
    STROBE("strobe", R.string.effect_strobe, R.string.effect_strobe_desc, 0xFFEAB308.toInt()),
    BATTERY("battery", R.string.effect_battery, R.string.effect_battery_desc, 0xFF22C55E.toInt());

    companion object {
        fun fromId(id: String?): LedEffect =
            entries.firstOrNull { it.id == id } ?: STATIC
    }
}

object ColorHarmonies {
    fun complementary(base: Rgb): List<Rgb> {
        val hsv = base.toHsv()
        return listOf(
            Rgb.fromHsv(hsv[0], hsv[1], hsv[2]),
            Rgb.fromHsv(hsv[0] + 180f, hsv[1].coerceAtLeast(0.45f), hsv[2].coerceAtLeast(0.5f))
        )
    }

    fun analogous(base: Rgb): List<Rgb> {
        val hsv = base.toHsv()
        val s = hsv[1].coerceAtLeast(0.35f)
        val v = hsv[2].coerceAtLeast(0.45f)
        return listOf(
            Rgb.fromHsv(hsv[0] - 30f, s, v),
            Rgb.fromHsv(hsv[0], hsv[1], hsv[2]),
            Rgb.fromHsv(hsv[0] + 30f, s, v)
        )
    }

    fun triadic(base: Rgb): List<Rgb> {
        val hsv = base.toHsv()
        val s = hsv[1].coerceAtLeast(0.45f)
        val v = hsv[2].coerceAtLeast(0.5f)
        return listOf(
            Rgb.fromHsv(hsv[0], hsv[1], hsv[2]),
            Rgb.fromHsv(hsv[0] + 120f, s, v),
            Rgb.fromHsv(hsv[0] + 240f, s, v)
        )
    }

    fun shades(base: Rgb): List<Rgb> {
        val hsv = base.toHsv()
        return listOf(0.22f, 0.45f, 0.72f, 1.0f).map { v ->
            Rgb.fromHsv(hsv[0], hsv[1], v)
        }
    }
}

object BuiltinPresets {
    const val CAT_PS = "playstation"
    const val CAT_NEON = "neon"
    const val CAT_AMBIENT = "ambient"

    fun all(isArabic: Boolean): List<LedPreset> = listOf(
        // PlayStation Classics
        LedPreset("ps_blue", if (isArabic) "أزرق PS4" else "PS4 Blue", 1, 55, 255, CAT_PS),
        LedPreset("ds_ice", if (isArabic) "جليدي DualSense" else "DualSense Ice", 70, 175, 255, CAT_PS),
        LedPreset("p2_red", if (isArabic) "أحمر اللاعب 2" else "Player 2 Red", 255, 20, 20, CAT_PS),
        LedPreset("p3_green", if (isArabic) "أخضر اللاعب 3" else "Player 3 Green", 18, 220, 75, CAT_PS),
        LedPreset("p4_pink", if (isArabic) "وردي اللاعب 4" else "Player 4 Pink", 255, 50, 165, CAT_PS),

        // Neon & Cyber
        LedPreset("cyber_magenta", if (isArabic) "ماجنتا سايبر" else "Cyber Magenta", 255, 1, 185, CAT_NEON),
        LedPreset("synth_purple", if (isArabic) "بنفسجي سينث" else "Synth Purple", 145, 20, 255, CAT_NEON),
        LedPreset("acid_green", if (isArabic) "أخضر نيون" else "Acid Green", 85, 255, 12, CAT_NEON),
        LedPreset("electric_cyan", if (isArabic) "سماوي كهربائي" else "Electric Cyan", 1, 240, 255, CAT_NEON),
        LedPreset("sunset_orange", if (isArabic) "برتقالي غروب" else "Sunset Orange", 255, 92, 10, CAT_NEON),
        LedPreset("laser_gold", if (isArabic) "ذهبي لامع" else "Laser Gold", 255, 195, 15, CAT_NEON),

        // Calm & Ambient
        LedPreset("deep_ocean", if (isArabic) "أعماق المحيط" else "Deep Ocean", 1, 65, 130, CAT_AMBIENT),
        LedPreset("moonlight", if (isArabic) "ضوء القمر" else "Moonlight", 130, 155, 220, CAT_AMBIENT),
        LedPreset("warm_candle", if (isArabic) "شمعة دافئة" else "Warm Candle", 255, 145, 55, CAT_AMBIENT),
        LedPreset("forest_mint", if (isArabic) "نعناع الغابة" else "Forest Mint", 40, 205, 155, CAT_AMBIENT),
        LedPreset("soft_white", if (isArabic) "أبيض ناعم" else "Soft White", 215, 220, 235, CAT_AMBIENT),
        LedPreset("dim_stealth", if (isArabic) "تخفي خافت" else "Stealth Dim", 1, 1, 1, CAT_AMBIENT),
        LedPreset("night_indigo", if (isArabic) "نيلي ليلي" else "Night Indigo", 35, 15, 110, CAT_AMBIENT)
    )
}
