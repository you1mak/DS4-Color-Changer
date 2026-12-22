package com.youmak.ps4led

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    companion object {
        // Keep legacy constants accessible for compatibility.
        const val PREFS = LedPrefs.PREFS_NAME
        const val KEY_R = LedPrefs.KEY_R
        const val KEY_G = LedPrefs.KEY_G
        const val KEY_B = LedPrefs.KEY_B
        const val KEY_AUTO = LedPrefs.KEY_AUTO
        private const val REQ_PERMISSIONS = 100
        private const val LIVE_SYNC_INTERVAL_MS = 75L
    }

    private lateinit var prefs: LedPrefs
    private val worker = Executors.newSingleThreadExecutor()
    private val uiHandler = Handler(Looper.getMainLooper())
    private val dp by lazy { resources.displayMetrics.density }

    // Header & Hero views
    private lateinit var topHeader: View
    private lateinit var statusDot: View
    private lateinit var headerStatusText: TextView
    private lateinit var headerBatteryBar: BatteryBarView
    private lateinit var headerBatteryText: TextView
    private lateinit var mainScroll: ScrollView
    private lateinit var heroCard: View
    private lateinit var controllerPreview: ControllerPreviewView
    private lateinit var hexChip: View
    private lateinit var miniSwatchDot: View
    private lateinit var hexText: TextView
    private lateinit var rgbText: TextView
    private lateinit var hwText: TextView

    // Tab containers & nav
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var tabStudio: View
    private lateinit var tabPresets: View
    private lateinit var tabEffects: View
    private lateinit var tabSystem: View

    // Studio views
    private lateinit var pickerModeGroup: MaterialButtonToggleGroup
    private lateinit var colorPicker: ColorPickerView
    private lateinit var colorWheel: ColorWheelView
    private lateinit var rgbPanel: View
    private lateinit var redSlider: BrightnessSliderView
    private lateinit var greenSlider: BrightnessSliderView
    private lateinit var blueSlider: BrightnessSliderView
    private lateinit var redInput: EditText
    private lateinit var greenInput: EditText
    private lateinit var blueInput: EditText
    private lateinit var hexInput: EditText
    private lateinit var setHexButton: MaterialButton
    private lateinit var brightnessSlider: BrightnessSliderView
    private lateinit var brightnessValueText: TextView
    private lateinit var brightnessLeftButton: MaterialButton
    private lateinit var brightnessRightButton: MaterialButton
    private lateinit var applyButton: MaterialButton
    private lateinit var liveSyncButton: MaterialButton
    private lateinit var dimButton: MaterialButton
    private lateinit var quickSaveButton: MaterialButton

    // Presets views
    private lateinit var recentColorsContainer: LinearLayout
    private lateinit var harmonyContainer: LinearLayout
    private lateinit var customPresetsContainer: LinearLayout
    private lateinit var builtinPresetsContainer: LinearLayout
    private lateinit var addProfileButton: MaterialButton

    // Effects views
    private lateinit var effectsBgWarningBanner: View
    private lateinit var openBgSettingsButton: MaterialButton
    private lateinit var effectsControlCard: View
    private lateinit var effectSpeedSlider: BrightnessSliderView
    private lateinit var effectSpeedText: TextView
    private lateinit var effectBrightnessSlider: BrightnessSliderView
    private lateinit var effectBrightnessText: TextView
    private lateinit var effectToggleButton: MaterialButton
    private lateinit var effectsGridContainer: LinearLayout

    // System views
    private lateinit var diagRootText: TextView
    private lateinit var diagPathText: TextView
    private lateinit var diagSysfsText: TextView
    private lateinit var controllerSelectorContainer: LinearLayout
    private lateinit var scanButton: MaterialButton
    private lateinit var testFlashButton: MaterialButton
    private lateinit var readSysfsButton: MaterialButton
    private lateinit var backgroundServiceSwitch: MaterialSwitch
    private lateinit var autoSwitch: MaterialSwitch
    private lateinit var liveSyncSwitch: MaterialSwitch
    private lateinit var reconnectFlashSwitch: MaterialSwitch
    private lateinit var autoDimSwitch: MaterialSwitch
    private lateinit var lowBatAlertSwitch: MaterialSwitch
    private lateinit var hwScaleGroup: MaterialButtonToggleGroup
    private lateinit var hapticsSwitch: MaterialSwitch
    private lateinit var langGroup: MaterialButtonToggleGroup
    private lateinit var exportProfilesButton: MaterialButton
    private lateinit var importProfilesButton: MaterialButton
    private lateinit var clearLogButton: MaterialButton
    private lateinit var logText: TextView
    private lateinit var resetDefaultsButton: MaterialButton
    private lateinit var aboutText: TextView

    // State — keep lossless float HSV so dimming to 1% and raising back never shifts the color!
    private var current = Rgb(1, 1, 80)
    private var baseHue = 240f
    private var baseSat = 1f
    private var brightnessPct = 31
    private var currentTab = R.id.nav_studio
    private var detectedControllers: List<ControllerInfo> = emptyList()
    private var activeBasePath: String? = null
    private var lastBattery: Int? = null
    private var hasRoot = false
    private var updatingUi = false
    private var lastLiveSyncMs = 0L
    private var pendingLiveSync: Runnable? = null
    private var receiverRegistered = false
    private var previewStartMs = System.currentTimeMillis()
    private var lastServiceBroadcastMs = 0L

    private val effectPreviewRunnable = object : Runnable {
        override fun run() {
            if (prefs.backgroundServiceEnabled && (currentTab == R.id.nav_effects || prefs.effectRunning)) {
                val previewEffect = prefs.activeEffect
                if (previewEffect != LedEffect.STATIC) {
                    val frame = LedEffectEngine.computeFrame(
                        effect = previewEffect,
                        elapsedMs = System.currentTimeMillis() - previewStartMs,
                        speedMultiplier = prefs.effectSpeedTenths / 10f,
                        baseColor = current,
                        brightnessPercent = prefs.effectBrightnessPercent,
                        batteryPercent = lastBattery
                    )
                    controllerPreview.setLedColor(frame)
                    updateReadoutOnly(frame)
                    uiHandler.postDelayed(this, 60L)
                    return
                }
            }
            controllerPreview.setLedColor(current)
            updateReadoutOnly(current)
        }
    }

    private val batteryPollRunnable = object : Runnable {
        override fun run() {
            // Skip manual polling when the monitor service is actively broadcasting updates.
            val serviceFresh = prefs.backgroundServiceEnabled &&
                prefs.autoApply &&
                (System.currentTimeMillis() - lastServiceBroadcastMs) < 3500L
            if (!serviceFresh) {
                worker.execute {
                    val rootOk = RootShell.hasRoot()
                    val controllers = if (rootOk) RootShell.findPs4Leds() else emptyList()
                    val base = pickPreferredBase(controllers)
                    val bat = if (base != null) RootShell.findSonyControllerBattery() else null
                    uiHandler.post {
                        if (isFinishing || isDestroyed) return@post
                        hasRoot = rootOk
                        detectedControllers = controllers
                        activeBasePath = base
                        updateConnectionBadge(rootOk, base)
                        updateBatteryUi(bat)
                        if (currentTab == R.id.nav_system) refreshDiagnosticsText()
                    }
                }
            }
            uiHandler.postDelayed(this, 4000L)
        }
    }

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != LedMonitorService.ACTION_STATUS) return
            lastServiceBroadcastMs = System.currentTimeMillis()
            val status = intent.getStringExtra(LedMonitorService.EXTRA_STATUS)
            val connected = intent.getBooleanExtra(LedMonitorService.EXTRA_CONNECTED, false)
            val base = intent.getStringExtra(LedMonitorService.EXTRA_BASE_PATH)
            val battery = intent.getIntExtra(LedMonitorService.EXTRA_BATTERY, -1).takeIf { it >= 0 }

            hasRoot = hasRoot || connected
            if (base != null) activeBasePath = base
            if (!status.isNullOrBlank()) headerStatusText.text = status
            updateStatusDot(connected = connected, rootOk = hasRoot)
            updateBatteryUi(battery)
            if (backgroundServiceSwitch.isChecked != prefs.backgroundServiceEnabled) {
                updatingUi = true
                backgroundServiceSwitch.isChecked = prefs.backgroundServiceEnabled
                updatingUi = false
                applyBackgroundServiceUiState()
            } else {
                updateEffectControlsUi()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = LedPrefs(this)
        applySavedLocaleIfNeeded()
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        bindViews()
        setupInsets()

        baseHue = prefs.getBaseHue()
        baseSat = prefs.getBaseSat()
        brightnessPct = prefs.getBrightnessPct()
        current = prefs.getColor()
        setupHeader()
        setupBottomNav()
        setupStudioControls()
        setupPresetsTab()
        setupEffectsTab()
        setupSystemTab()

        // Initialize visual state cleanly without triggering feedback loops
        syncAllStudioControls(current, fromBrightness = false)
        updateLiveSyncButtonUi()
        applyBackgroundServiceUiState()
        refreshPresetsTab()
        refreshLogView()
        refreshDiagnosticsText()

        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "2.0.0"
        } catch (_: Exception) {
            "2.0.0"
        }
        aboutText.text = getString(R.string.about_line, versionName)

        if (prefs.backgroundServiceEnabled && (prefs.autoApply || prefs.effectRunning)) {
            startMonitorService()
        }
        requestRequiredPermissions()
        scanRootAndControllers()
    }

    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                statusReceiver,
                IntentFilter(LedMonitorService.ACTION_STATUS),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
        uiHandler.removeCallbacks(batteryPollRunnable)
        uiHandler.postDelayed(batteryPollRunnable, 2000L)
        restartEffectPreviewLoop()
    }

    override fun onStop() {
        uiHandler.removeCallbacks(batteryPollRunnable)
        uiHandler.removeCallbacks(effectPreviewRunnable)
        pendingLiveSync?.let { uiHandler.removeCallbacks(it) }
        if (receiverRegistered) {
            try { unregisterReceiver(statusReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun applySavedLocaleIfNeeded() {
        val desired = when (prefs.language) {
            "ar" -> LocaleListCompat.forLanguageTags("ar")
            "en" -> LocaleListCompat.forLanguageTags("en")
            else -> LocaleListCompat.getEmptyLocaleList()
        }
        val currentLocales = AppCompatDelegate.getApplicationLocales()
        if (currentLocales.toLanguageTags() != desired.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(desired)
        }
    }

    private fun isArabicUi(): Boolean {
        val lang = prefs.language
        if (lang == "ar") return true
        if (lang == "en") return false
        return Locale.getDefault().language == "ar"
    }

    private fun bindViews() {
        topHeader = findViewById(R.id.topHeader)
        statusDot = findViewById(R.id.statusDot)
        headerStatusText = findViewById(R.id.headerStatusText)
        headerBatteryBar = findViewById(R.id.headerBatteryBar)
        headerBatteryText = findViewById(R.id.headerBatteryText)
        mainScroll = findViewById(R.id.mainScroll)
        heroCard = findViewById(R.id.heroCard)
        controllerPreview = findViewById(R.id.controllerPreview)
        hexChip = findViewById(R.id.hexChip)
        miniSwatchDot = findViewById(R.id.miniSwatchDot)
        hexText = findViewById(R.id.hexText)
        rgbText = findViewById(R.id.rgbText)
        hwText = findViewById(R.id.hwText)

        bottomNav = findViewById(R.id.bottomNav)
        tabStudio = findViewById(R.id.tabStudio)
        tabPresets = findViewById(R.id.tabPresets)
        tabEffects = findViewById(R.id.tabEffects)
        tabSystem = findViewById(R.id.tabSystem)

        pickerModeGroup = findViewById(R.id.pickerModeGroup)
        colorPicker = findViewById(R.id.colorPicker)
        colorWheel = findViewById(R.id.colorWheel)
        rgbPanel = findViewById(R.id.rgbPanel)
        redSlider = findViewById(R.id.redSlider)
        greenSlider = findViewById(R.id.greenSlider)
        blueSlider = findViewById(R.id.blueSlider)
        redInput = findViewById(R.id.redInput)
        greenInput = findViewById(R.id.greenInput)
        blueInput = findViewById(R.id.blueInput)
        hexInput = findViewById(R.id.hexInput)
        setHexButton = findViewById(R.id.setHexButton)
        brightnessSlider = findViewById(R.id.brightnessSlider)
        brightnessValueText = findViewById(R.id.brightnessValueText)
        brightnessLeftButton = findViewById(R.id.brightnessLeftButton)
        brightnessRightButton = findViewById(R.id.brightnessRightButton)
        applyButton = findViewById(R.id.applyButton)
        liveSyncButton = findViewById(R.id.liveSyncButton)
        dimButton = findViewById(R.id.dimButton)
        quickSaveButton = findViewById(R.id.quickSaveButton)

        recentColorsContainer = findViewById(R.id.recentColorsContainer)
        harmonyContainer = findViewById(R.id.harmonyContainer)
        customPresetsContainer = findViewById(R.id.customPresetsContainer)
        builtinPresetsContainer = findViewById(R.id.builtinPresetsContainer)
        addProfileButton = findViewById(R.id.addProfileButton)

        effectsBgWarningBanner = findViewById(R.id.effectsBgWarningBanner)
        openBgSettingsButton = findViewById(R.id.openBgSettingsButton)
        effectsControlCard = findViewById(R.id.effectsControlCard)
        effectSpeedSlider = findViewById(R.id.effectSpeedSlider)
        effectSpeedText = findViewById(R.id.effectSpeedText)
        effectBrightnessSlider = findViewById(R.id.effectBrightnessSlider)
        effectBrightnessText = findViewById(R.id.effectBrightnessText)
        effectToggleButton = findViewById(R.id.effectToggleButton)
        effectsGridContainer = findViewById(R.id.effectsGridContainer)

        diagRootText = findViewById(R.id.diagRootText)
        diagPathText = findViewById(R.id.diagPathText)
        diagSysfsText = findViewById(R.id.diagSysfsText)
        controllerSelectorContainer = findViewById(R.id.controllerSelectorContainer)
        scanButton = findViewById(R.id.scanButton)
        testFlashButton = findViewById(R.id.testFlashButton)
        readSysfsButton = findViewById(R.id.readSysfsButton)
        backgroundServiceSwitch = findViewById(R.id.backgroundServiceSwitch)
        autoSwitch = findViewById(R.id.autoSwitch)
        liveSyncSwitch = findViewById(R.id.liveSyncSwitch)
        reconnectFlashSwitch = findViewById(R.id.reconnectFlashSwitch)
        autoDimSwitch = findViewById(R.id.autoDimSwitch)
        lowBatAlertSwitch = findViewById(R.id.lowBatAlertSwitch)
        hwScaleGroup = findViewById(R.id.hwScaleGroup)
        hapticsSwitch = findViewById(R.id.hapticsSwitch)
        langGroup = findViewById(R.id.langGroup)
        exportProfilesButton = findViewById(R.id.exportProfilesButton)
        importProfilesButton = findViewById(R.id.importProfilesButton)
        clearLogButton = findViewById(R.id.clearLogButton)
        logText = findViewById(R.id.logText)
        resetDefaultsButton = findViewById(R.id.resetDefaultsButton)
        aboutText = findViewById(R.id.aboutText)
    }

    private fun setupInsets() {
        val headerBaseTop = topHeader.paddingTop
        val root = findViewById<View>(R.id.rootContainer)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            topHeader.setPadding(
                topHeader.paddingLeft,
                headerBaseTop + sysBars.top,
                topHeader.paddingRight,
                topHeader.paddingBottom
            )
            bottomNav.setPadding(0, 0, 0, sysBars.bottom)
            // Hide bottom bar padding overflow smoothly when keyboard opens
            val extraBottom = (ime.bottom - sysBars.bottom).coerceAtLeast(0)
            mainScroll.setPadding(
                mainScroll.paddingLeft,
                mainScroll.paddingTop,
                mainScroll.paddingRight,
                (16 * dp).roundToInt() + extraBottom
            )
            insets
        }
    }

    private fun setupHeader() {
        hexChip.setOnClickListener {
            copyToClipboard("HEX", current.toHex(), getString(R.string.copied_hex, current.toHex()))
            hapticTick(it)
        }
        controllerPreview.setOnClickListener {
            controllerPreview.triggerPulse()
            hapticTick(it)
            if (currentTab == R.id.nav_studio) applyCurrentColor(recordRecent = true)
        }
        findViewById<View>(R.id.batteryPill).setOnClickListener {
            scanRootAndControllers()
            hapticTick(it)
        }
    }

    private fun setupBottomNav() {
        bottomNav.setOnItemSelectedListener { item ->
            currentTab = item.itemId
            tabStudio.visibility = if (item.itemId == R.id.nav_studio) View.VISIBLE else View.GONE
            tabPresets.visibility = if (item.itemId == R.id.nav_presets) View.VISIBLE else View.GONE
            tabEffects.visibility = if (item.itemId == R.id.nav_effects) View.VISIBLE else View.GONE
            tabSystem.visibility = if (item.itemId == R.id.nav_system) View.VISIBLE else View.GONE
            heroCard.visibility = if (item.itemId == R.id.nav_system) View.GONE else View.VISIBLE
            mainScroll.scrollTo(0, 0)

            when (item.itemId) {
                R.id.nav_presets -> refreshPresetsTab()
                R.id.nav_effects -> {
                    rebuildEffectsGrid()
                    updateEffectControlsUi()
                }
                R.id.nav_system -> {
                    refreshDiagnosticsText()
                    refreshLogView()
                }
            }
            restartEffectPreviewLoop()
            true
        }
    }

    private fun setupStudioControls() {
        pickerModeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            colorPicker.visibility = if (checkedId == R.id.btnModeHsv) View.VISIBLE else View.GONE
            colorWheel.visibility = if (checkedId == R.id.btnModeWheel) View.VISIBLE else View.GONE
            rgbPanel.visibility = if (checkedId == R.id.btnModeRgb) View.VISIBLE else View.GONE
        }

        colorPicker.setOnHsvChangedListener { h, s, v ->
            if (updatingUi) return@setOnHsvChangedListener
            baseHue = h
            baseSat = s
            brightnessPct = (v * 100f).roundToInt().coerceIn(1, 100)
            val rgb = Rgb.fromHsv(baseHue, baseSat, brightnessPct / 100f, minVal = 1)
            onUserPickedColor(rgb, source = "hsv", updateHsvFromRgb = false)
        }

        colorWheel.setOnHsvChangedListener { h, s ->
            if (updatingUi) return@setOnHsvChangedListener
            baseHue = h
            baseSat = s
            val rgb = Rgb.fromHsv(baseHue, baseSat, brightnessPct / 100f, minVal = 1)
            onUserPickedColor(rgb, source = "wheel", updateHsvFromRgb = false)
        }

        // Precision RGB gradient sliders
        redSlider.configure(1, 255, Color.rgb(18, 18, 26), Color.rgb(255, 50, 50))
        greenSlider.configure(1, 255, Color.rgb(18, 18, 26), Color.rgb(40, 235, 95))
        blueSlider.configure(1, 255, Color.rgb(18, 18, 26), Color.rgb(45, 130, 255))

        val onChannelSlide = {
            if (!updatingUi) {
                val rgb = Rgb(redSlider.getValue(), greenSlider.getValue(), blueSlider.getValue())
                onUserPickedColor(rgb, source = "rgbSlider", updateHsvFromRgb = true)
            }
        }
        redSlider.setOnValueChangedListener { onChannelSlide() }
        greenSlider.setOnValueChangedListener { onChannelSlide() }
        blueSlider.setOnValueChangedListener { onChannelSlide() }

        // Direct numeric RGB inputs
        arrayOf(redInput, greenInput, blueInput).forEach { input ->
            input.filters = arrayOf(InputFilter.LengthFilter(3))
            input.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    applyManualRgbInputs()
                    true
                } else false
            }
        }

        // Direct HEX input
        setHexButton.setOnClickListener {
            val parsed = Rgb.parseHex(hexInput.text.toString())
            if (parsed == null) {
                toast(getString(R.string.invalid_hex))
            } else {
                onUserPickedColor(parsed, source = "hex", updateHsvFromRgb = true)
                hapticTick(it)
            }
        }
        hexInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                setHexButton.performClick()
                true
            } else false
        }

        // Master lossless HSV brightness percentage slider (1..100%)
        // Keeps baseHue & baseSat untouched so lowering to 1% and raising back restores the exact color!
        brightnessSlider.configure(1, 100, Color.rgb(14, 17, 26), Color.rgb(79, 142, 255))
        brightnessSlider.setOnValueChangedListener { percent ->
            if (updatingUi) return@setOnValueChangedListener
            brightnessPct = percent.coerceIn(1, 100)
            val next = Rgb.fromHsv(baseHue, baseSat, brightnessPct / 100f, minVal = 1)
            onUserPickedColor(next, source = "brightness", updateHsvFromRgb = false)
        }
        brightnessLeftButton.setOnClickListener { brightnessSlider.changeBy(-5) }
        brightnessRightButton.setOnClickListener { brightnessSlider.changeBy(5) }

        applyButton.setOnClickListener {
            hapticTick(it)
            controllerPreview.triggerPulse()
            // Stop any running dynamic effect when manually applying a solid color.
            if (prefs.effectRunning) {
                prefs.effectRunning = false
                notifyServiceModeChanged()
                updateEffectControlsUi()
                rebuildEffectsGrid()
            }
            applyCurrentColor(recordRecent = true)
        }

        liveSyncButton.setOnClickListener {
            prefs.liveSync = !prefs.liveSync
            liveSyncSwitch.isChecked = prefs.liveSync
            updateLiveSyncButtonUi()
            hapticTick(it)
        }

        dimButton.setOnClickListener {
            hapticTick(it)
            // Keep baseHue & baseSat intact so sliding brightness up restores the exact original color.
            brightnessPct = 1
            val dim = Rgb(1, 1, 1)
            current = dim
            prefs.setExactHsv(baseHue, baseSat, brightnessPct, dim)
            syncAllStudioControls(dim, fromBrightness = false, skipSource = "")
            if (prefs.effectRunning) {
                prefs.effectRunning = false
                notifyServiceModeChanged()
                updateEffectControlsUi()
                rebuildEffectsGrid()
            }
            applyCurrentColor(recordRecent = false)
        }

        quickSaveButton.setOnClickListener {
            hapticTick(it)
            showSaveProfileDialog(current)
        }
    }

    private fun applyManualRgbInputs() {
        val r = redInput.text.toString().trim().toIntOrNull()?.coerceIn(1, 255) ?: current.r
        val g = greenInput.text.toString().trim().toIntOrNull()?.coerceIn(1, 255) ?: current.g
        val b = blueInput.text.toString().trim().toIntOrNull()?.coerceIn(1, 255) ?: current.b
        onUserPickedColor(Rgb(r, g, b), source = "rgbInput", updateHsvFromRgb = true)
    }

    private fun onUserPickedColor(rgb: Rgb, source: String, updateHsvFromRgb: Boolean = true) {
        val safe = rgb.clamped(1)
        if (updateHsvFromRgb) {
            val hsv = safe.toHsv()
            // Preserve previous hue/sat only if the RGB is completely achromatic black/near-black? No, explicit RGB picks should set exact HSV.
            baseHue = hsv[0]
            baseSat = hsv[1]
            brightnessPct = (hsv[2] * 100f).roundToInt().coerceIn(1, 100)
        }
        current = safe
        prefs.setExactHsv(baseHue, baseSat, brightnessPct, safe)
        syncAllStudioControls(safe, fromBrightness = (source == "brightness"), skipSource = source)
        if (prefs.liveSync && !prefs.effectRunning) {
            scheduleLiveSync(safe)
        }
    }

    private fun syncAllStudioControls(
        rgb: Rgb,
        fromBrightness: Boolean = false,
        skipSource: String = ""
    ) {
        updatingUi = true
        val pct = brightnessPct.coerceIn(1, 100)

        // Always sync HSV Pad & Wheel using lossless baseHue/baseSat (never quantized RGB!)
        if (skipSource != "hsv") colorPicker.setHsv(baseHue, baseSat, pct / 100f, notify = false)
        if (skipSource != "wheel") colorWheel.setHsv(baseHue, baseSat)

        if (skipSource != "rgbSlider") {
            redSlider.setValue(rgb.r)
            greenSlider.setValue(rgb.g)
            blueSlider.setValue(rgb.b)
        }
        if (skipSource != "rgbInput") {
            redInput.setText(rgb.r.toString())
            greenInput.setText(rgb.g.toString())
            blueInput.setText(rgb.b.toString())
        }
        if (skipSource != "hex") {
            hexInput.setText(rgb.toHex())
        }

        // Dynamic brightness track showing full-value version of lossless baseHue/baseSat
        val brightEnd = Rgb.fromHsv(baseHue, baseSat, 1f).toColorInt()
        brightnessSlider.setTrackColors(Color.rgb(16, 20, 30), brightEnd)
        if (!fromBrightness) brightnessSlider.setValue(pct)
        brightnessValueText.text = "$pct%"

        // Update hero controller & accent button colors
        if (!prefs.effectRunning || currentTab == R.id.nav_studio || !prefs.backgroundServiceEnabled) {
            controllerPreview.setLedColor(rgb)
            updateReadoutOnly(rgb)
        }

        // Dynamic reactive tinting on primary Apply button
        val btnBg = if (rgb.luminance() < 0.08f) Color.rgb(42, 52, 78) else rgb.toColorInt()
        val btnText = if (rgb.luminance() < 0.08f) Color.WHITE else rgb.contrastingTextColor()
        applyButton.backgroundTintList = ColorStateList.valueOf(btnBg)
        applyButton.setTextColor(btnText)
        updatingUi = false
    }

    private fun updateReadoutOnly(rgb: Rgb) {
        val hw = rgb.toHardware(prefs.fullHardwareRange)
        hexText.text = rgb.toHex()
        rgbText.text = "RGB ${rgb.r}, ${rgb.g}, ${rgb.b}"
        hwText.text = "${getString(R.string.hw_output_label)} ${hw.r},${hw.g},${hw.b}"
        val dotBg = miniSwatchDot.background?.mutate()
        if (dotBg is GradientDrawable) {
            dotBg.setColor(rgb.toColorInt())
        } else {
            miniSwatchDot.setBackgroundColor(rgb.toColorInt())
        }
    }

    private fun updateLiveSyncButtonUi() {
        val active = prefs.liveSync
        liveSyncButton.backgroundTintList = ColorStateList.valueOf(
            if (active) ContextCompat.getColor(this, R.color.accent_container) else Color.TRANSPARENT
        )
        liveSyncButton.strokeColor = ColorStateList.valueOf(
            ContextCompat.getColor(this, if (active) R.color.accent else R.color.surface_stroke)
        )
        liveSyncButton.setTextColor(
            ContextCompat.getColor(this, if (active) R.color.accent else R.color.text_secondary)
        )
    }

    private fun scheduleLiveSync(rgb: Rgb) {
        val now = System.currentTimeMillis()
        pendingLiveSync?.let { uiHandler.removeCallbacks(it) }
        val delay = (LIVE_SYNC_INTERVAL_MS - (now - lastLiveSyncMs)).coerceAtLeast(0L)
        val task = Runnable {
            lastLiveSyncMs = System.currentTimeMillis()
            val targetBase = activeBasePath
            if (targetBase != null) {
                val hw = rgb.toHardware(prefs.fullHardwareRange)
                worker.execute { RootShell.setRgbFast(targetBase, hw.r, hw.g, hw.b) }
            }
        }
        pendingLiveSync = task
        uiHandler.postDelayed(task, delay)
    }

    private fun applyCurrentColor(recordRecent: Boolean) {
        headerStatusText.text = getString(R.string.status_applying)
        val targetColor = current
        if (recordRecent) {
            prefs.pushRecentColor(targetColor)
            if (currentTab == R.id.nav_presets) refreshPresetsTab()
        }
        worker.execute {
            val rootOk = RootShell.hasRoot()
            val controllers = if (rootOk) RootShell.findPs4Leds() else emptyList()
            val base = pickPreferredBase(controllers)
            if (!rootOk) {
                uiHandler.post {
                    hasRoot = false
                    updateConnectionBadge(false, null)
                    headerStatusText.text = getString(R.string.status_no_root)
                }
                return@execute
            }
            if (base == null) {
                uiHandler.post {
                    hasRoot = true
                    detectedControllers = emptyList()
                    activeBasePath = null
                    updateConnectionBadge(true, null)
                    headerStatusText.text = getString(R.string.status_not_found)
                }
                return@execute
            }
            val hw = targetColor.toHardware(prefs.fullHardwareRange)
            val res = RootShell.setRgb(base, hw.r, hw.g, hw.b)
            uiHandler.post {
                hasRoot = true
                detectedControllers = controllers
                activeBasePath = base
                updateConnectionBadge(true, base)
                headerStatusText.text = if (res.exitCode == 0) {
                    getString(R.string.status_applied)
                } else {
                    getString(R.string.status_apply_failed)
                }
                refreshLogView()
            }
        }
    }

    // ==================== PRESETS TAB ====================

    private fun setupPresetsTab() {
        addProfileButton.setOnClickListener {
            hapticTick(it)
            showSaveProfileDialog(current)
        }
    }

    private fun refreshPresetsTab() {
        // 1. Recent Colors row
        recentColorsContainer.removeAllViews()
        val recents = prefs.getRecentColors().ifEmpty {
            listOf(Rgb(1, 55, 255), Rgb(255, 20, 20), Rgb(18, 220, 75), Rgb(255, 1, 185), Rgb(1, 240, 255))
        }
        recents.forEach { rgb ->
            val swatch = View(this).apply {
                val size = (40 * dp).roundToInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = (10 * dp).roundToInt()
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(rgb.toColorInt())
                    setStroke((1.5f * dp).roundToInt(), Color.argb(90, 255, 255, 255))
                }
                setOnClickListener {
                    selectAndApplyPreset(rgb)
                    hapticTick(it)
                }
            }
            recentColorsContainer.addView(swatch)
        }

        // 2. Color Harmonies derived live from `current`
        harmonyContainer.removeAllViews()
        val rows = listOf(
            getString(R.string.harmony_comp) to ColorHarmonies.complementary(current),
            getString(R.string.harmony_analog) to ColorHarmonies.analogous(current),
            getString(R.string.harmony_triad) to ColorHarmonies.triadic(current),
            getString(R.string.harmony_shades) to ColorHarmonies.shades(current)
        )
        rows.forEach { (label, colors) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * dp).roundToInt() }
            }
            val tv = TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                layoutParams = LinearLayout.LayoutParams((96 * dp).roundToInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            row.addView(tv)
            val bar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, (28 * dp).roundToInt(), 1f)
            }
            colors.forEachIndexed { idx, rgb ->
                val chip = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (idx > 0) marginStart = (4 * dp).roundToInt()
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 8f * dp
                        setColor(rgb.toColorInt())
                        setStroke((1 * dp).roundToInt(), Color.argb(55, 255, 255, 255))
                    }
                    setOnClickListener {
                        selectAndApplyPreset(rgb)
                        hapticTick(it)
                    }
                }
                bar.addView(chip)
            }
            row.addView(bar)
            harmonyContainer.addView(row)
        }

        // 3. Custom Saved Profiles
        customPresetsContainer.removeAllViews()
        val custom = prefs.getCustomPresets()
        if (custom.isEmpty()) {
            customPresetsContainer.addView(TextView(this).apply {
                text = getString(R.string.no_custom_profiles)
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                setPadding((4 * dp).roundToInt(), (6 * dp).roundToInt(), (4 * dp).roundToInt(), (6 * dp).roundToInt())
            })
        } else {
            addPresetGrid(customPresetsContainer, custom, isCustom = true)
        }

        // 4. Built-in Categorized Presets
        builtinPresetsContainer.removeAllViews()
        val all = BuiltinPresets.all(isArabicUi())
        val categories = listOf(
            BuiltinPresets.CAT_PS to getString(R.string.cat_playstation),
            BuiltinPresets.CAT_NEON to getString(R.string.cat_neon),
            BuiltinPresets.CAT_AMBIENT to getString(R.string.cat_ambient)
        )
        categories.forEach { (catKey, title) ->
            builtinPresetsContainer.addView(TextView(this).apply {
                text = title
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (10 * dp).roundToInt()
                    bottomMargin = (8 * dp).roundToInt()
                }
            })
            addPresetGrid(builtinPresetsContainer, all.filter { it.category == catKey }, isCustom = false)
        }
    }

    private fun addPresetGrid(parent: LinearLayout, presets: List<LedPreset>, isCustom: Boolean) {
        presets.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * dp).roundToInt() }
            }
            pair.forEachIndexed { idx, preset ->
                val card = buildPresetCard(preset, isCustom)
                card.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx == 0) marginEnd = (4 * dp).roundToInt() else marginStart = (4 * dp).roundToInt()
                }
                row.addView(card)
            }
            if (pair.size == 1) {
                row.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 0, 1f).apply {
                        marginStart = (4 * dp).roundToInt()
                    }
                })
            }
            parent.addView(row)
        }
    }

    private fun buildPresetCard(preset: LedPreset, isCustom: Boolean): MaterialCardView {
        val rgb = preset.toRgb()
        val isSelected = (rgb == current)
        return MaterialCardView(this).apply {
            radius = 16f * dp
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.surface_card))
            strokeWidth = (if (isSelected) 2f else 1f).times(dp).roundToInt()
            strokeColor = if (isSelected) rgb.toColorInt()
            else ContextCompat.getColor(this@MainActivity, R.color.surface_stroke)

            val content = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val p = (11 * dp).roundToInt()
                setPadding(p, p, p, p)
            }

            val swatch = View(this@MainActivity).apply {
                val sz = (26 * dp).roundToInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(rgb.toColorInt())
                    setStroke((1.5f * dp).roundToInt(), Color.argb(110, 255, 255, 255))
                }
            }

            val textCol = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (10 * dp).roundToInt()
                }
            }

            textCol.addView(TextView(this@MainActivity).apply {
                text = preset.name
                textSize = 12.5f
                maxLines = 1
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            })
            textCol.addView(TextView(this@MainActivity).apply {
                text = rgb.toHex()
                textSize = 10.5f
                typeface = android.graphics.Typeface.MONOSPACE
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            })

            content.addView(swatch)
            content.addView(textCol)
            addView(content)

            setOnClickListener {
                selectAndApplyPreset(rgb)
                hapticTick(it)
            }
            if (isCustom) {
                setOnLongClickListener {
                    showCustomPresetMenu(preset)
                    true
                }
            }
        }
    }

    private fun selectAndApplyPreset(rgb: Rgb) {
        val safe = rgb.clamped(1)
        val hsv = safe.toHsv()
        baseHue = hsv[0]
        baseSat = hsv[1]
        brightnessPct = (hsv[2] * 100f).roundToInt().coerceIn(1, 100)
        current = safe
        prefs.setExactHsv(baseHue, baseSat, brightnessPct, safe)
        syncAllStudioControls(current, fromBrightness = false)
        controllerPreview.triggerPulse()
        if (prefs.effectRunning) {
            prefs.effectRunning = false
            notifyServiceModeChanged()
            updateEffectControlsUi()
            rebuildEffectsGrid()
        }
        applyCurrentColor(recordRecent = true)
        if (currentTab == R.id.nav_presets) refreshPresetsTab()
    }

    private fun showSaveProfileDialog(rgb: Rgb) {
        val input = EditText(this).apply {
            hint = getString(R.string.dialog_name_hint)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            setPadding((16 * dp).roundToInt(), (12 * dp).roundToInt(), (16 * dp).roundToInt(), (12 * dp).roundToInt())
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_save_title)
            .setMessage("${rgb.toHex()}  •  RGB ${rgb.r}, ${rgb.g}, ${rgb.b}")
            .setView(input)
            .setPositiveButton(R.string.dialog_save) { _, _ ->
                val saved = prefs.addCustomPreset(input.text.toString(), rgb)
                toast(getString(R.string.preset_saved, saved.name))
                refreshPresetsTab()
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun showCustomPresetMenu(preset: LedPreset) {
        val options = arrayOf(
            getString(R.string.dialog_apply),
            getString(R.string.dialog_rename),
            getString(R.string.dialog_delete)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(preset.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> selectAndApplyPreset(preset.toRgb())
                    1 -> {
                        val input = EditText(this).apply {
                            setText(preset.name)
                            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                            setPadding((16 * dp).roundToInt(), (12 * dp).roundToInt(), (16 * dp).roundToInt(), (12 * dp).roundToInt())
                        }
                        MaterialAlertDialogBuilder(this)
                            .setTitle(R.string.dialog_rename_title)
                            .setView(input)
                            .setPositiveButton(R.string.dialog_save) { _, _ ->
                                prefs.renameCustomPreset(preset.id, input.text.toString())
                                refreshPresetsTab()
                            }
                            .setNegativeButton(R.string.dialog_cancel, null)
                            .show()
                    }
                    2 -> {
                        prefs.deleteCustomPreset(preset.id)
                        toast(getString(R.string.preset_deleted))
                        refreshPresetsTab()
                    }
                }
            }
            .show()
    }

    // ==================== EFFECTS TAB ====================

    private fun setupEffectsTab() {
        openBgSettingsButton.setOnClickListener {
            hapticTick(it)
            bottomNav.selectedItemId = R.id.nav_system
            mainScroll.post {
                val targetY = (backgroundServiceSwitch.parent as? View)?.let { card ->
                    (card.parent as? View)?.top ?: 0
                } ?: 0
                mainScroll.smoothScrollTo(0, targetY)
            }
        }

        effectSpeedSlider.configure(2, 30, Color.rgb(24, 30, 48), ContextCompat.getColor(this, R.color.accent))
        effectSpeedSlider.setValue(prefs.effectSpeedTenths)
        effectSpeedText.text = "%.1fx".format(Locale.US, prefs.effectSpeedTenths / 10f)
        effectSpeedSlider.setOnValueChangedListener { tenths ->
            prefs.effectSpeedTenths = tenths
            effectSpeedText.text = "%.1fx".format(Locale.US, tenths / 10f)
        }

        effectBrightnessSlider.configure(5, 100, Color.rgb(20, 24, 38), Color.rgb(245, 248, 255))
        effectBrightnessSlider.setValue(prefs.effectBrightnessPercent)
        effectBrightnessText.text = "${prefs.effectBrightnessPercent}%"
        effectBrightnessSlider.setOnValueChangedListener { pct ->
            prefs.effectBrightnessPercent = pct
            effectBrightnessText.text = "$pct%"
        }

        effectToggleButton.setOnClickListener {
            hapticTick(it)
            if (!prefs.backgroundServiceEnabled) {
                toast(getString(R.string.effects_requires_bg_toast))
                return@setOnClickListener
            }
            if (prefs.effectRunning) {
                prefs.effectRunning = false
                notifyServiceModeChanged()
                applyCurrentColor(recordRecent = false)
            } else {
                if (prefs.activeEffect == LedEffect.STATIC) {
                    prefs.activeEffect = LedEffect.BREATHING
                }
                prefs.effectRunning = true
                startMonitorService(LedMonitorService.ACTION_REFRESH_MODE)
            }
            rebuildEffectsGrid()
            updateEffectControlsUi()
            restartEffectPreviewLoop()
        }
    }

    private fun rebuildEffectsGrid() {
        effectsGridContainer.removeAllViews()
        val bgEnabled = prefs.backgroundServiceEnabled
        val selected = if (bgEnabled) prefs.activeEffect else LedEffect.STATIC
        val running = bgEnabled && prefs.effectRunning
        LedEffect.entries.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * dp).roundToInt() }
            }
            pair.forEachIndexed { idx, effect ->
                val isStatic = effect == LedEffect.STATIC
                val isLocked = !bgEnabled && !isStatic
                val isSelected = effect == selected && !isLocked
                val card = MaterialCardView(this).apply {
                    radius = 18f * dp
                    cardElevation = 0f
                    alpha = if (isLocked) 0.44f else 1f
                    setCardBackgroundColor(
                        ContextCompat.getColor(
                            this@MainActivity,
                            if (isSelected) R.color.surface_elevated else R.color.surface_card
                        )
                    )
                    strokeWidth = (if (isSelected) 2f else 1f).times(dp).roundToInt()
                    strokeColor = if (isSelected) effect.accentHex
                    else ContextCompat.getColor(this@MainActivity, R.color.surface_stroke)

                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx == 0) marginEnd = (4 * dp).roundToInt() else marginStart = (4 * dp).roundToInt()
                    }

                    val col = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        val p = (12 * dp).roundToInt()
                        setPadding(p, p, p, p)
                    }

                    val topRow = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    topRow.addView(View(this@MainActivity).apply {
                        val sz = (12 * dp).roundToInt()
                        layoutParams = LinearLayout.LayoutParams(sz, sz)
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(if (isLocked) Color.rgb(100, 110, 130) else effect.accentHex)
                        }
                    })
                    topRow.addView(TextView(this@MainActivity).apply {
                        text = getString(effect.labelRes)
                        textSize = 13.5f
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginStart = (8 * dp).roundToInt()
                        }
                    })
                    if (isLocked) {
                        topRow.addView(TextView(this@MainActivity).apply {
                            text = getString(R.string.effect_locked_badge)
                            textSize = 9f
                            setTypeface(typeface, android.graphics.Typeface.BOLD)
                            setTextColor(Color.parseColor("#FBBF24"))
                            background = GradientDrawable().apply {
                                shape = GradientDrawable.RECTANGLE
                                cornerRadius = 99f * dp
                                setColor(Color.parseColor("#3B2C16"))
                            }
                            setPadding((6 * dp).roundToInt(), (2 * dp).roundToInt(), (6 * dp).roundToInt(), (2 * dp).roundToInt())
                        })
                    } else if (isSelected && running && !isStatic) {
                        topRow.addView(TextView(this@MainActivity).apply {
                            text = getString(R.string.effect_active_badge)
                            textSize = 9f
                            setTypeface(typeface, android.graphics.Typeface.BOLD)
                            setTextColor(Color.WHITE)
                            background = GradientDrawable().apply {
                                shape = GradientDrawable.RECTANGLE
                                cornerRadius = 99f * dp
                                setColor(effect.accentHex)
                            }
                            setPadding((6 * dp).roundToInt(), (2 * dp).roundToInt(), (6 * dp).roundToInt(), (2 * dp).roundToInt())
                        })
                    }

                    col.addView(topRow)
                    col.addView(TextView(this@MainActivity).apply {
                        text = getString(effect.descRes)
                        textSize = 11f
                        setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = (5 * dp).roundToInt() }
                    })

                    addView(col)
                    setOnClickListener {
                        hapticTick(it)
                        if (isLocked) {
                            toast(getString(R.string.effects_requires_bg_toast))
                            return@setOnClickListener
                        }
                        prefs.activeEffect = effect
                        previewStartMs = System.currentTimeMillis()
                        if (isStatic) {
                            prefs.effectRunning = false
                            notifyServiceModeChanged()
                            applyCurrentColor(recordRecent = false)
                        } else if (prefs.effectRunning) {
                            startMonitorService(LedMonitorService.ACTION_REFRESH_MODE)
                        }
                        rebuildEffectsGrid()
                        updateEffectControlsUi()
                        restartEffectPreviewLoop()
                    }
                }
                row.addView(card)
            }
            if (pair.size == 1) {
                row.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 0, 1f).apply {
                        marginStart = (4 * dp).roundToInt()
                    }
                })
            }
            effectsGridContainer.addView(row)
        }
    }

    private fun updateEffectControlsUi() {
        val bgEnabled = prefs.backgroundServiceEnabled
        val running = bgEnabled && prefs.effectRunning && prefs.activeEffect != LedEffect.STATIC
        effectsBgWarningBanner.visibility = if (bgEnabled) View.GONE else View.VISIBLE
        effectsControlCard.alpha = if (bgEnabled) 1f else 0.45f
        effectSpeedSlider.isEnabled = bgEnabled
        effectBrightnessSlider.isEnabled = bgEnabled
        effectToggleButton.isEnabled = bgEnabled

        effectToggleButton.text = getString(if (running) R.string.effect_stop else R.string.effect_start)
        val tintColor = when {
            !bgEnabled -> ContextCompat.getColor(this, R.color.surface_stroke)
            running -> ContextCompat.getColor(this, R.color.status_err)
            else -> prefs.activeEffect.accentHex
        }
        effectToggleButton.backgroundTintList = ColorStateList.valueOf(tintColor)
        effectToggleButton.setTextColor(if (bgEnabled) Color.WHITE else ContextCompat.getColor(this, R.color.text_muted))
    }

    private fun applyBackgroundServiceUiState() {
        val bgEnabled = prefs.backgroundServiceEnabled
        val dependentSwitches = arrayOf(autoSwitch, reconnectFlashSwitch, autoDimSwitch, lowBatAlertSwitch)
        dependentSwitches.forEach { sw ->
            sw.isEnabled = bgEnabled
            sw.alpha = if (bgEnabled) 1f else 0.45f
        }
        rebuildEffectsGrid()
        updateEffectControlsUi()
        restartEffectPreviewLoop()
    }

    private fun restartEffectPreviewLoop() {
        uiHandler.removeCallbacks(effectPreviewRunnable)
        previewStartMs = System.currentTimeMillis()
        uiHandler.post(effectPreviewRunnable)
    }

    // ==================== SYSTEM & SETTINGS TAB ====================

    private fun setupSystemTab() {
        backgroundServiceSwitch.isChecked = prefs.backgroundServiceEnabled
        autoSwitch.isChecked = prefs.autoApply
        liveSyncSwitch.isChecked = prefs.liveSync
        reconnectFlashSwitch.isChecked = prefs.reconnectFlash
        autoDimSwitch.isChecked = prefs.autoDimLowBattery
        lowBatAlertSwitch.isChecked = prefs.lowBatteryAlert
        hapticsSwitch.isChecked = prefs.hapticsEnabled

        backgroundServiceSwitch.setOnCheckedChangeListener { _, enabled ->
            if (updatingUi) return@setOnCheckedChangeListener
            prefs.backgroundServiceEnabled = enabled
            if (!enabled) {
                prefs.effectRunning = false
                prefs.activeEffect = LedEffect.STATIC
                stopMonitorService()
                headerStatusText.text = getString(R.string.status_bg_disabled)
            } else {
                if (prefs.autoApply) startMonitorService()
            }
            applyBackgroundServiceUiState()
        }

        autoSwitch.setOnCheckedChangeListener { _, enabled ->
            if (updatingUi) return@setOnCheckedChangeListener
            prefs.autoApply = enabled
            if (!prefs.backgroundServiceEnabled) return@setOnCheckedChangeListener
            if (enabled) startMonitorService() else if (!prefs.effectRunning) stopMonitorService()
        }
        liveSyncSwitch.setOnCheckedChangeListener { _, enabled ->
            if (updatingUi) return@setOnCheckedChangeListener
            prefs.liveSync = enabled
            updateLiveSyncButtonUi()
        }
        reconnectFlashSwitch.setOnCheckedChangeListener { _, enabled ->
            if (updatingUi) return@setOnCheckedChangeListener
            prefs.reconnectFlash = enabled
        }
        autoDimSwitch.setOnCheckedChangeListener { _, enabled ->
            if (updatingUi) return@setOnCheckedChangeListener
            prefs.autoDimLowBattery = enabled
        }
        lowBatAlertSwitch.setOnCheckedChangeListener { _, enabled ->
            if (updatingUi) return@setOnCheckedChangeListener
            prefs.lowBatteryAlert = enabled
        }
        hapticsSwitch.setOnCheckedChangeListener { _, enabled ->
            if (updatingUi) return@setOnCheckedChangeListener
            prefs.hapticsEnabled = enabled
            brightnessSlider.setHapticsEnabled(enabled)
            redSlider.setHapticsEnabled(enabled)
            greenSlider.setHapticsEnabled(enabled)
            blueSlider.setHapticsEnabled(enabled)
            effectSpeedSlider.setHapticsEnabled(enabled)
            effectBrightnessSlider.setHapticsEnabled(enabled)
        }

        // Hardware brightness scaling (Standard 1..128 vs Full 1..255)
        hwScaleGroup.check(if (prefs.fullHardwareRange) R.id.btnScaleFull else R.id.btnScaleStandard)
        hwScaleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || updatingUi) return@addOnButtonCheckedListener
            prefs.fullHardwareRange = (checkedId == R.id.btnScaleFull)
            updateReadoutOnly(current)
            if (prefs.autoApply && activeBasePath != null && !prefs.effectRunning) {
                applyCurrentColor(recordRecent = false)
            }
        }

        // App language switch
        val langBtn = when (prefs.language) {
            "ar" -> R.id.btnLangAr
            "en" -> R.id.btnLangEn
            else -> R.id.btnLangSystem
        }
        langGroup.check(langBtn)
        langGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || updatingUi) return@addOnButtonCheckedListener
            val target = when (checkedId) {
                R.id.btnLangAr -> "ar"
                R.id.btnLangEn -> "en"
                else -> "system"
            }
            if (target != prefs.language) {
                prefs.language = target
                applySavedLocaleIfNeeded()
            }
        }

        scanButton.setOnClickListener {
            hapticTick(it)
            scanRootAndControllers()
        }
        testFlashButton.setOnClickListener {
            hapticTick(it)
            runFlashTest()
        }
        readSysfsButton.setOnClickListener {
            hapticTick(it)
            readHardwareState()
        }
        clearLogButton.setOnClickListener {
            RootShell.clearLogs()
            refreshLogView()
        }

        exportProfilesButton.setOnClickListener {
            val json = prefs.exportPresetsJson()
            copyToClipboard("DS4 Profiles", json, getString(R.string.export_ok))
        }
        importProfilesButton.setOnClickListener {
            val cm = getSystemService(ClipboardManager::class.java)
            val clipText = cm?.primaryClip?.getItemAt(0)?.text?.toString()
            if (clipText.isNullOrBlank()) {
                toast(getString(R.string.import_empty))
                return@setOnClickListener
            }
            try {
                val count = prefs.importPresetsJson(clipText)
                if (count > 0) {
                    toast(getString(R.string.import_ok, count))
                    refreshPresetsTab()
                } else {
                    toast(getString(R.string.import_empty))
                }
            } catch (_: Exception) {
                toast(getString(R.string.import_empty))
            }
        }

        diagPathText.setOnClickListener {
            activeBasePath?.let { path ->
                copyToClipboard("LED Path", path, getString(R.string.copied_path))
            }
        }

        resetDefaultsButton.setOnClickListener {
            hapticTick(it)
            showResetDefaultsDialog()
        }
    }

    private fun showResetDefaultsDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.reset_dialog_title)
            .setMessage(R.string.reset_dialog_msg)
            .setPositiveButton(R.string.reset_keep_profiles) { _, _ ->
                performResetToDefaults(clearCustomPresets = false)
            }
            .setNeutralButton(R.string.reset_all_btn) { _, _ ->
                performResetToDefaults(clearCustomPresets = true)
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun performResetToDefaults(clearCustomPresets: Boolean) {
        val oldLang = prefs.language
        prefs.resetToDefaults(clearCustomPresets = clearCustomPresets)
        RootShell.clearLogs()

        baseHue = prefs.getBaseHue()
        baseSat = prefs.getBaseSat()
        brightnessPct = prefs.getBrightnessPct()
        current = prefs.getColor()

        updatingUi = true
        backgroundServiceSwitch.isChecked = prefs.backgroundServiceEnabled
        autoSwitch.isChecked = prefs.autoApply
        liveSyncSwitch.isChecked = prefs.liveSync
        reconnectFlashSwitch.isChecked = prefs.reconnectFlash
        autoDimSwitch.isChecked = prefs.autoDimLowBattery
        lowBatAlertSwitch.isChecked = prefs.lowBatteryAlert
        hapticsSwitch.isChecked = prefs.hapticsEnabled
        hwScaleGroup.check(R.id.btnScaleStandard)
        langGroup.check(R.id.btnLangAr)
        effectSpeedSlider.setValue(prefs.effectSpeedTenths)
        effectSpeedText.text = "%.1fx".format(Locale.US, prefs.effectSpeedTenths / 10f)
        effectBrightnessSlider.setValue(prefs.effectBrightnessPercent)
        effectBrightnessText.text = "${prefs.effectBrightnessPercent}%"
        updatingUi = false

        syncAllStudioControls(current, fromBrightness = false)
        updateLiveSyncButtonUi()
        applyBackgroundServiceUiState()
        refreshPresetsTab()
        refreshDiagnosticsText()
        refreshLogView()

        if (prefs.backgroundServiceEnabled && prefs.autoApply) {
            startMonitorService(LedMonitorService.ACTION_REFRESH_MODE)
        } else {
            stopMonitorService()
        }
        applyCurrentColor(recordRecent = false)
        toast(getString(R.string.reset_done))

        if (oldLang != prefs.language) {
            applySavedLocaleIfNeeded()
        }
    }

    private fun scanRootAndControllers() {
        headerStatusText.text = getString(R.string.status_scanning)
        worker.execute {
            val rootRes = RootShell.getRootInfo()
            val rootOk = rootRes.exitCode == 0
            val list = if (rootOk) RootShell.findPs4Leds() else emptyList()
            val base = pickPreferredBase(list)
            val bat = if (base != null) RootShell.findSonyControllerBattery() else null
            uiHandler.post {
                if (isFinishing || isDestroyed) return@post
                hasRoot = rootOk
                detectedControllers = list
                activeBasePath = base
                updateConnectionBadge(rootOk, base)
                updateBatteryUi(bat)
                refreshDiagnosticsText()
                refreshLogView()
            }
        }
    }

    private fun readHardwareState() {
        val base = activeBasePath
        if (base == null) {
            toast(getString(R.string.status_not_found))
            return
        }
        worker.execute {
            val reading = RootShell.readCurrentLed(base)
            uiHandler.post {
                if (isFinishing || isDestroyed) return@post
                diagSysfsText.text = buildString {
                    append(getString(R.string.sysfs_values)).append(": ")
                    append("R=${reading.r ?: "?"} G=${reading.g ?: "?"} B=${reading.b ?: "?"}")
                    if (reading.maxBrightness != null) append(" / max=${reading.maxBrightness}")
                    if (reading.batteryPath != null) append("\n${reading.batteryPath}: ${reading.battery ?: "?"}%")
                }
                updateBatteryUi(reading.battery)
                refreshLogView()
            }
        }
    }

    private fun runFlashTest() {
        headerStatusText.text = getString(R.string.status_testing_flash)
        worker.execute {
            val base = RootShell.findPs4Led(prefs.selectedBasePath)
            if (base == null) {
                uiHandler.post {
                    headerStatusText.text = getString(R.string.status_not_found)
                    toast(getString(R.string.status_not_found))
                }
                return@execute
            }
            val full = prefs.fullHardwareRange
            val seq = listOf(
                Rgb(255, 255, 255),
                Rgb(1, 70, 255),
                Rgb(10, 240, 100),
                current
            )
            for (c in seq) {
                val hw = c.toHardware(full)
                RootShell.setRgb(base, hw.r, hw.g, hw.b, recordLog = false)
                try { Thread.sleep(170) } catch (_: InterruptedException) { break }
            }
            uiHandler.post {
                headerStatusText.text = getString(R.string.status_flash_done)
                refreshLogView()
            }
        }
    }

    private fun refreshDiagnosticsText() {
        diagRootText.text = "${getString(R.string.root_label)}: " +
            getString(if (hasRoot) R.string.root_ok else R.string.root_missing)
        val base = activeBasePath
        if (base != null) {
            val info = detectedControllers.firstOrNull { it.basePath == base }
            val driver = if (info?.isUsb == true) getString(R.string.driver_usb) else getString(R.string.driver_bt)
            diagPathText.text = "${getString(R.string.path_label)} ($driver):\n$base"
        } else {
            diagPathText.text = "${getString(R.string.path_label)}: --\n(/sys/class/leds/0005:054C:*)"
        }

        // Populate multi-controller picker if >1 controller is connected
        controllerSelectorContainer.removeAllViews()
        if (detectedControllers.size > 1) {
            controllerSelectorContainer.addView(TextView(this).apply {
                text = getString(R.string.select_controller)
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            })
            detectedControllers.forEach { ctrl ->
                val btn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    val kind = if (ctrl.isUsb) "USB" else "BT"
                    text = "$kind • ${ctrl.idSuffix}" + if (ctrl.basePath == activeBasePath) " ✓" else ""
                    textSize = 12f
                    setOnClickListener {
                        prefs.selectedBasePath = ctrl.basePath
                        activeBasePath = ctrl.basePath
                        refreshDiagnosticsText()
                        applyCurrentColor(recordRecent = false)
                    }
                }
                controllerSelectorContainer.addView(btn)
            }
        }
    }

    private fun refreshLogView() {
        val entries = RootShell.getLogs()
        logText.text = if (entries.isEmpty()) getString(R.string.log_empty) else entries.take(15).joinToString("\n")
    }

    private fun pickPreferredBase(list: List<ControllerInfo>): String? {
        if (list.isEmpty()) return null
        val saved = prefs.selectedBasePath
        if (!saved.isNullOrBlank()) {
            list.firstOrNull { it.basePath == saved }?.let { return it.basePath }
        }
        return list.first().basePath
    }

    private fun updateConnectionBadge(rootOk: Boolean, base: String?) {
        val connected = rootOk && base != null
        updateStatusDot(connected = connected, rootOk = rootOk)
        headerStatusText.text = when {
            !rootOk -> getString(R.string.status_no_root)
            base == null -> getString(R.string.status_root_only)
            else -> getString(R.string.status_connected_suffix, base.substringAfterLast('.'))
        }
    }

    private fun updateStatusDot(connected: Boolean, rootOk: Boolean) {
        val colorRes = when {
            connected -> R.color.status_ok
            rootOk -> R.color.status_warn
            else -> R.color.status_err
        }
        val bg = statusDot.background?.mutate()
        if (bg is GradientDrawable) {
            bg.setColor(ContextCompat.getColor(this, colorRes))
        }
    }

    private fun updateBatteryUi(battery: Int?) {
        lastBattery = battery
        headerBatteryBar.setBatteryLevel(battery)
        headerBatteryText.text = if (battery != null) "$battery%" else getString(R.string.battery_unknown)
    }

    private fun startMonitorService(action: String? = null) {
        val intent = Intent(this, LedMonitorService::class.java).apply {
            if (action != null) this.action = action
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(this, intent)
            else startService(intent)
        } catch (e: Exception) {
            headerStatusText.text = e.message ?: getString(R.string.status_apply_failed)
        }
    }

    private fun notifyServiceModeChanged() {
        if (prefs.backgroundServiceEnabled && (prefs.autoApply || prefs.effectRunning)) {
            startMonitorService(LedMonitorService.ACTION_REFRESH_MODE)
        } else {
            stopMonitorService()
        }
    }

    private fun stopMonitorService() {
        stopService(Intent(this, LedMonitorService::class.java))
    }

    private fun requestRequiredPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
            }
        }
        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), REQ_PERMISSIONS)
        }
    }

    private fun copyToClipboard(label: String, text: String, toastMessage: String) {
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        toast(toastMessage)
    }

    private fun hapticTick(view: View) {
        if (prefs.hapticsEnabled) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
