package com.youmak.ps4led

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

class LedPrefs(context: Context) {
    companion object {
        // Original keys preserved verbatim so upgrades keep user settings intact.
        const val PREFS_NAME = "ps4_led"
        const val KEY_R = "r"
        const val KEY_G = "g"
        const val KEY_B = "b"
        const val KEY_AUTO = "auto"

        const val KEY_BRIGHTNESS_FULL_RANGE = "hw_full_range"
        const val KEY_BG_SERVICE = "background_service_enabled"
        const val KEY_LIVE_SYNC = "live_sync"
        const val KEY_ACTIVE_EFFECT = "active_effect"
        const val KEY_EFFECT_RUNNING = "effect_running"
        const val KEY_EFFECT_SPEED = "effect_speed"
        const val KEY_EFFECT_BRIGHTNESS = "effect_brightness"
        const val KEY_AUTO_DIM_LOW_BAT = "auto_dim_low_bat"
        const val KEY_LOW_BAT_ALERT = "low_bat_alert"
        const val KEY_RECONNECT_FLASH = "reconnect_flash"
        const val KEY_HAPTICS = "haptics_enabled"
        const val KEY_LANGUAGE = "app_language"
        const val KEY_SELECTED_BASE = "selected_base_path"
        const val KEY_CUSTOM_PRESETS = "custom_presets_json"
        const val KEY_RECENT_COLORS = "recent_colors_json"
        const val KEY_BASE_HUE = "base_hue"
        const val KEY_BASE_SAT = "base_sat"
        const val KEY_BRIGHTNESS_PCT = "brightness_pct"

        val DEFAULT_COLOR = Rgb(1, 1, 80)
    }

    val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getColor(): Rgb = Rgb(
        prefs.getInt(KEY_R, DEFAULT_COLOR.r).coerceIn(1, 255),
        prefs.getInt(KEY_G, DEFAULT_COLOR.g).coerceIn(1, 255),
        prefs.getInt(KEY_B, DEFAULT_COLOR.b).coerceIn(1, 255)
    )

    fun setColor(rgb: Rgb) {
        val safe = rgb.clamped(1)
        prefs.edit {
            putInt(KEY_R, safe.r)
            putInt(KEY_G, safe.g)
            putInt(KEY_B, safe.b)
        }
    }

    fun getBaseHue(): Float {
        return if (prefs.contains(KEY_BASE_HUE)) {
            prefs.getFloat(KEY_BASE_HUE, 240f).coerceIn(0f, 360f)
        } else {
            getColor().toHsv()[0]
        }
    }

    fun getBaseSat(): Float {
        return if (prefs.contains(KEY_BASE_SAT)) {
            prefs.getFloat(KEY_BASE_SAT, 1f).coerceIn(0f, 1f)
        } else {
            getColor().toHsv()[1]
        }
    }

    fun getBrightnessPct(): Int {
        return if (prefs.contains(KEY_BRIGHTNESS_PCT)) {
            prefs.getInt(KEY_BRIGHTNESS_PCT, 31).coerceIn(1, 100)
        } else {
            (getColor().toHsv()[2] * 100f).toInt().coerceIn(1, 100)
        }
    }

    fun setExactHsv(hue: Float, sat: Float, brightnessPct: Int, rgb: Rgb) {
        val safe = rgb.clamped(1)
        prefs.edit {
            putFloat(KEY_BASE_HUE, ((hue % 360f) + 360f) % 360f)
            putFloat(KEY_BASE_SAT, sat.coerceIn(0f, 1f))
            putInt(KEY_BRIGHTNESS_PCT, brightnessPct.coerceIn(1, 100))
            putInt(KEY_R, safe.r)
            putInt(KEY_G, safe.g)
            putInt(KEY_B, safe.b)
        }
    }

    var backgroundServiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_BG_SERVICE, true)
        set(value) = prefs.edit { putBoolean(KEY_BG_SERVICE, value) }

    var autoApply: Boolean
        get() = prefs.getBoolean(KEY_AUTO, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO, value) }

    var fullHardwareRange: Boolean
        get() = prefs.getBoolean(KEY_BRIGHTNESS_FULL_RANGE, false)
        set(value) = prefs.edit { putBoolean(KEY_BRIGHTNESS_FULL_RANGE, value) }

    var liveSync: Boolean
        get() = prefs.getBoolean(KEY_LIVE_SYNC, false)
        set(value) = prefs.edit { putBoolean(KEY_LIVE_SYNC, value) }

    var activeEffect: LedEffect
        get() = LedEffect.fromId(prefs.getString(KEY_ACTIVE_EFFECT, LedEffect.STATIC.id))
        set(value) = prefs.edit { putString(KEY_ACTIVE_EFFECT, value.id) }

    var effectRunning: Boolean
        get() = prefs.getBoolean(KEY_EFFECT_RUNNING, false)
        set(value) = prefs.edit { putBoolean(KEY_EFFECT_RUNNING, value) }

    /** Speed multiplier in integer tenths (2 = 0.2x, 10 = 1.0x, 30 = 3.0x). */
    var effectSpeedTenths: Int
        get() = prefs.getInt(KEY_EFFECT_SPEED, 10).coerceIn(2, 30)
        set(value) = prefs.edit { putInt(KEY_EFFECT_SPEED, value.coerceIn(2, 30)) }

    var effectBrightnessPercent: Int
        get() = prefs.getInt(KEY_EFFECT_BRIGHTNESS, 100).coerceIn(5, 100)
        set(value) = prefs.edit { putInt(KEY_EFFECT_BRIGHTNESS, value.coerceIn(5, 100)) }

    var autoDimLowBattery: Boolean
        get() = prefs.getBoolean(KEY_AUTO_DIM_LOW_BAT, false)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_DIM_LOW_BAT, value) }

    var lowBatteryAlert: Boolean
        get() = prefs.getBoolean(KEY_LOW_BAT_ALERT, false)
        set(value) = prefs.edit { putBoolean(KEY_LOW_BAT_ALERT, value) }

    var reconnectFlash: Boolean
        get() = prefs.getBoolean(KEY_RECONNECT_FLASH, true)
        set(value) = prefs.edit { putBoolean(KEY_RECONNECT_FLASH, value) }

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTICS, true)
        set(value) = prefs.edit { putBoolean(KEY_HAPTICS, value) }

    /** "ar", "en", or "system" */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, "ar") ?: "ar"
        set(value) = prefs.edit { putString(KEY_LANGUAGE, value) }

    var selectedBasePath: String?
        get() = prefs.getString(KEY_SELECTED_BASE, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit {
            if (value.isNullOrBlank()) remove(KEY_SELECTED_BASE)
            else putString(KEY_SELECTED_BASE, value)
        }

    fun resetToDefaults(clearCustomPresets: Boolean = false) {
        val defaultHsv = DEFAULT_COLOR.toHsv()
        prefs.edit {
            putInt(KEY_R, DEFAULT_COLOR.r)
            putInt(KEY_G, DEFAULT_COLOR.g)
            putInt(KEY_B, DEFAULT_COLOR.b)
            putFloat(KEY_BASE_HUE, defaultHsv[0])
            putFloat(KEY_BASE_SAT, defaultHsv[1])
            putInt(KEY_BRIGHTNESS_PCT, (defaultHsv[2] * 100f).toInt().coerceIn(1, 100))
            putBoolean(KEY_BG_SERVICE, true)
            putBoolean(KEY_AUTO, true)
            putBoolean(KEY_BRIGHTNESS_FULL_RANGE, false)
            putBoolean(KEY_LIVE_SYNC, false)
            putString(KEY_ACTIVE_EFFECT, LedEffect.STATIC.id)
            putBoolean(KEY_EFFECT_RUNNING, false)
            putInt(KEY_EFFECT_SPEED, 10)
            putInt(KEY_EFFECT_BRIGHTNESS, 100)
            putBoolean(KEY_AUTO_DIM_LOW_BAT, false)
            putBoolean(KEY_LOW_BAT_ALERT, false)
            putBoolean(KEY_RECONNECT_FLASH, true)
            putBoolean(KEY_HAPTICS, true)
            putString(KEY_LANGUAGE, "ar")
            remove(KEY_SELECTED_BASE)
            remove(KEY_RECENT_COLORS)
            if (clearCustomPresets) {
                remove(KEY_CUSTOM_PRESETS)
            }
        }
    }

    fun getCustomPresets(): List<LedPreset> {
        val raw = prefs.getString(KEY_CUSTOM_PRESETS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        LedPreset(
                            id = obj.optString("id", "c_${i}_${System.currentTimeMillis()}"),
                            name = obj.optString("name", "Custom"),
                            r = obj.optInt("r", 1).coerceIn(1, 255),
                            g = obj.optInt("g", 1).coerceIn(1, 255),
                            b = obj.optInt("b", 80).coerceIn(1, 255),
                            category = "custom",
                            isCustom = true
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveCustomPresets(presets: List<LedPreset>) {
        val arr = JSONArray()
        presets.forEach { preset ->
            arr.put(JSONObject().apply {
                put("id", preset.id)
                put("name", preset.name)
                put("r", preset.r.coerceIn(1, 255))
                put("g", preset.g.coerceIn(1, 255))
                put("b", preset.b.coerceIn(1, 255))
            })
        }
        prefs.edit { putString(KEY_CUSTOM_PRESETS, arr.toString()) }
    }

    fun addCustomPreset(name: String, rgb: Rgb): LedPreset {
        val current = getCustomPresets().toMutableList()
        val preset = LedPreset(
            id = "u_${System.currentTimeMillis()}",
            name = name.trim().ifEmpty { rgb.toHex() },
            r = rgb.r.coerceIn(1, 255),
            g = rgb.g.coerceIn(1, 255),
            b = rgb.b.coerceIn(1, 255),
            category = "custom",
            isCustom = true
        )
        current.add(0, preset)
        saveCustomPresets(current)
        return preset
    }

    fun deleteCustomPreset(id: String) {
        saveCustomPresets(getCustomPresets().filterNot { it.id == id })
    }

    fun renameCustomPreset(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val updated = getCustomPresets().map {
            if (it.id == id) it.copy(name = trimmed) else it
        }
        saveCustomPresets(updated)
    }

    fun getRecentColors(): List<Rgb> {
        val raw = prefs.getString(KEY_RECENT_COLORS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        Rgb(
                            obj.optInt("r", 1).coerceIn(1, 255),
                            obj.optInt("g", 1).coerceIn(1, 255),
                            obj.optInt("b", 80).coerceIn(1, 255)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun pushRecentColor(rgb: Rgb) {
        val safe = rgb.clamped(1)
        val updated = mutableListOf(safe)
        updated.addAll(getRecentColors().filterNot { it == safe })
        val trimmed = updated.take(12)
        val arr = JSONArray()
        trimmed.forEach { c ->
            arr.put(JSONObject().apply {
                put("r", c.r)
                put("g", c.g)
                put("b", c.b)
            })
        }
        prefs.edit { putString(KEY_RECENT_COLORS, arr.toString()) }
    }

    fun exportPresetsJson(): String {
        val root = JSONObject()
        root.put("version", 2)
        root.put("currentColor", JSONObject().apply {
            val c = getColor()
            put("r", c.r); put("g", c.g); put("b", c.b)
        })
        val arr = JSONArray()
        getCustomPresets().forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id); put("name", p.name)
                put("r", p.r); put("g", p.g); put("b", p.b)
            })
        }
        root.put("presets", arr)
        return root.toString(2)
    }

    fun importPresetsJson(json: String): Int {
        val root = JSONObject(json)
        val arr = root.optJSONArray("presets") ?: return 0
        val existing = getCustomPresets().toMutableList()
        var imported = 0
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) continue
            val preset = LedPreset(
                id = "imp_${System.currentTimeMillis()}_$i",
                name = name,
                r = obj.optInt("r", 1).coerceIn(1, 255),
                g = obj.optInt("g", 1).coerceIn(1, 255),
                b = obj.optInt("b", 80).coerceIn(1, 255),
                category = "custom",
                isCustom = true
            )
            existing.add(0, preset)
            imported++
        }
        if (imported > 0) saveCustomPresets(existing)
        return imported
    }
}
