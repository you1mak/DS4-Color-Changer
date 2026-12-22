package com.youmak.ps4led

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class LedMonitorService : Service() {
    companion object {
        const val ACTION_STATUS = "com.youmak.ps4led.STATUS"
        const val ACTION_APPLY_NOW = "com.youmak.ps4led.ACTION_APPLY_NOW"
        const val ACTION_DIM_OFF = "com.youmak.ps4led.ACTION_DIM_OFF"
        const val ACTION_STOP_SERVICE = "com.youmak.ps4led.ACTION_STOP_SERVICE"
        const val ACTION_REFRESH_MODE = "com.youmak.ps4led.ACTION_REFRESH_MODE"

        const val EXTRA_STATUS = "status"
        const val EXTRA_CONNECTED = "connected"
        const val EXTRA_BASE_PATH = "base_path"
        const val EXTRA_BATTERY = "battery"
        const val EXTRA_EFFECT_RUNNING = "effect_running"
        const val EXTRA_EFFECT_ID = "effect_id"

        private const val CHANNEL_ID = "ps4_led_monitor"
        private const val NOTIFICATION_ID = 1001
        private const val EFFECT_FRAME_MS = 65L // ~15 FPS smooth animation without draining battery
        private const val POLL_INTERVAL_MS = 1000L
    }

    private lateinit var prefs: LedPrefs
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    private var monitorFuture: ScheduledFuture<*>? = null
    private var effectFuture: ScheduledFuture<*>? = null

    private var lastBase: String? = null
    private var lastBattery: Int? = null
    private var firstRun = true
    private var effectStartMs = System.currentTimeMillis()
    private var lastLowBatFlashMs = 0L

    override fun onCreate() {
        super.onCreate()
        prefs = LedPrefs(this)
        createChannel()
        val notification = buildNotification(getString(R.string.notif_waiting))
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        startLoops()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                prefs.backgroundServiceEnabled = false
                prefs.effectRunning = false
                stopEffectLoop()
                sendStatus(getString(R.string.status_bg_disabled), lastBase != null, lastBase, lastBattery)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DIM_OFF -> {
                prefs.effectRunning = false
                stopEffectLoop()
                executor.execute {
                    val base = RootShell.findPs4Led(prefs.selectedBasePath)
                    if (base != null) {
                        RootShell.setRgb(base, 1, 1, 1)
                        sendStatus(getString(R.string.status_led_dimmed), true, base, lastBattery)
                        updateNotification(getString(R.string.status_led_dimmed))
                    }
                }
            }
            ACTION_APPLY_NOW -> {
                executor.execute {
                    val base = RootShell.findPs4Led(prefs.selectedBasePath)
                    if (base != null) {
                        applyCurrentColor(base, allowBatteryDim = true)
                    } else {
                        sendStatus(getString(R.string.status_not_found), false, null, null)
                    }
                }
            }
            ACTION_REFRESH_MODE -> {
                if (!prefs.backgroundServiceEnabled) {
                    prefs.effectRunning = false
                    stopEffectLoop()
                    stopSelf()
                    return START_NOT_STICKY
                }
                effectStartMs = System.currentTimeMillis()
                syncEffectLoopState()
                if (!prefs.effectRunning && lastBase != null) {
                    executor.execute {
                        lastBase?.let { applyCurrentColor(it, allowBatteryDim = true) }
                    }
                }
            }
            else -> {
                if (!prefs.backgroundServiceEnabled) {
                    prefs.effectRunning = false
                    stopEffectLoop()
                    stopSelf()
                    return START_NOT_STICKY
                }
                syncEffectLoopState()
            }
        }
        return START_STICKY
    }

    private fun startLoops() {
        if (!prefs.backgroundServiceEnabled) {
            stopSelf()
            return
        }
        monitorFuture?.cancel(false)
        monitorFuture = executor.scheduleWithFixedDelay(::pollController, 0, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS)
        syncEffectLoopState()
    }

    private fun syncEffectLoopState() {
        val shouldRun = prefs.backgroundServiceEnabled && prefs.effectRunning && prefs.activeEffect != LedEffect.STATIC
        if (shouldRun) {
            if (effectFuture == null || effectFuture?.isCancelled == true) {
                effectStartMs = System.currentTimeMillis()
                effectFuture = executor.scheduleWithFixedDelay(
                    ::tickEffect,
                    0,
                    EFFECT_FRAME_MS,
                    TimeUnit.MILLISECONDS
                )
            }
            updateNotification(
                getString(R.string.notif_effect_running, getString(prefs.activeEffect.labelRes))
            )
        } else {
            stopEffectLoop()
        }
    }

    private fun stopEffectLoop() {
        effectFuture?.cancel(false)
        effectFuture = null
        RootShell.closeFastSession()
    }

    private fun pollController() {
        try {
            if (!prefs.backgroundServiceEnabled) {
                stopEffectLoop()
                stopSelf()
                return
            }
            val base = RootShell.findPs4Led(prefs.selectedBasePath)
            val battery = if (base != null) RootShell.findSonyControllerBattery() else null
            lastBattery = battery

            if (base == null) {
                if (lastBase != null || firstRun) {
                    firstRun = false
                    lastBase = null
                    RootShell.closeFastSession()
                    sendStatus(getString(R.string.status_disconnected), false, null, null)
                    updateNotification(getString(R.string.notif_waiting))
                }
                return
            }

            val reconnected = (base != lastBase || firstRun)
            if (reconnected) {
                firstRun = false
                if (prefs.autoApply) {
                    if (prefs.reconnectFlash && !prefs.effectRunning) {
                        RootShell.setRgb(base, 1, 1, 1, recordLog = false)
                        Thread.sleep(70)
                        RootShell.setRgb(base, 18, 90, 128, recordLog = false)
                        Thread.sleep(90)
                    }
                    val ok = if (prefs.effectRunning && prefs.activeEffect != LedEffect.STATIC) {
                        lastBase = base
                        true
                    } else {
                        applyCurrentColor(base, allowBatteryDim = true)
                    }
                    if (ok) {
                        lastBase = base
                        val suffix = base.substringAfterLast('.')
                        val msg = if (prefs.effectRunning && prefs.activeEffect != LedEffect.STATIC) {
                            getString(R.string.notif_effect_running, getString(prefs.activeEffect.labelRes))
                        } else {
                            getString(R.string.status_auto_applied, suffix)
                        }
                        sendStatus(msg, true, base, battery)
                        updateNotification(msg)
                    } else {
                        lastBase = null
                        sendStatus(getString(R.string.status_apply_failed), true, base, battery)
                    }
                } else {
                    lastBase = base
                    sendStatus(getString(R.string.status_connected), true, base, battery)
                    updateNotification(getString(R.string.status_connected))
                }
            } else {
                // Periodically broadcast battery updates without spamming sysfs writes
                sendStatus(
                    if (prefs.effectRunning && prefs.activeEffect != LedEffect.STATIC) {
                        getString(R.string.notif_effect_running, getString(prefs.activeEffect.labelRes))
                    } else {
                        getString(R.string.status_connected_suffix, base.substringAfterLast('.'))
                    },
                    true,
                    base,
                    battery
                )

                // Low battery visual pulse warning (every 45s when <= 15%)
                if (prefs.lowBatteryAlert && !prefs.effectRunning && battery != null && battery <= 15) {
                    val now = System.currentTimeMillis()
                    if (now - lastLowBatFlashMs >= 45_000L) {
                        lastLowBatFlashMs = now
                        val redHw = Rgb(255, 1, 1).toHardware(prefs.fullHardwareRange)
                        RootShell.setRgb(base, redHw.r, redHw.g, redHw.b, recordLog = false)
                        Thread.sleep(160)
                        RootShell.setRgb(base, 1, 1, 1, recordLog = false)
                        Thread.sleep(120)
                        applyCurrentColor(base, allowBatteryDim = true)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun tickEffect() {
        val base = lastBase ?: return
        if (!prefs.backgroundServiceEnabled || !prefs.effectRunning) {
            stopEffectLoop()
            return
        }
        val effect = prefs.activeEffect
        if (effect == LedEffect.STATIC) {
            stopEffectLoop()
            return
        }
        var brightness = prefs.effectBrightnessPercent
        if (prefs.autoDimLowBattery && lastBattery != null && lastBattery!! <= 20) {
            brightness = brightness.coerceAtMost(30)
        }
        val frame = LedEffectEngine.computeFrame(
            effect = effect,
            elapsedMs = System.currentTimeMillis() - effectStartMs,
            speedMultiplier = prefs.effectSpeedTenths / 10f,
            baseColor = prefs.getColor(),
            brightnessPercent = brightness,
            batteryPercent = lastBattery
        )
        val hw = frame.toHardware(prefs.fullHardwareRange)
        RootShell.setRgbFast(base, hw.r, hw.g, hw.b)
    }

    private fun applyCurrentColor(base: String, allowBatteryDim: Boolean): Boolean {
        var color = prefs.getColor()
        if (allowBatteryDim && prefs.autoDimLowBattery && lastBattery != null && lastBattery!! <= 20) {
            color = color.scaledByBrightness(30)
        }
        val hw = color.toHardware(prefs.fullHardwareRange)
        return RootShell.setRgb(base, hw.r, hw.g, hw.b).exitCode == 0
    }

    private fun sendStatus(status: String, connected: Boolean, base: String?, battery: Int?) {
        sendBroadcast(
            Intent(ACTION_STATUS)
                .setPackage(packageName)
                .putExtra(EXTRA_STATUS, status)
                .putExtra(EXTRA_CONNECTED, connected)
                .putExtra(EXTRA_BASE_PATH, base)
                .putExtra(EXTRA_BATTERY, battery ?: -1)
                .putExtra(EXTRA_EFFECT_RUNNING, prefs.effectRunning)
                .putExtra(EXTRA_EFFECT_ID, prefs.activeEffect.id)
        )
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.app_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val applyIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LedMonitorService::class.java).setAction(ACTION_APPLY_NOW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dimIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, LedMonitorService::class.java).setAction(ACTION_DIM_OFF),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, LedMonitorService::class.java).setAction(ACTION_STOP_SERVICE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_controller_notif)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.action_apply_short), applyIntent)
            .addAction(0, getString(R.string.action_dim_short), dimIntent)
            .addAction(0, getString(R.string.action_stop_short), stopIntent)
            .build()
    }

    override fun onDestroy() {
        monitorFuture?.cancel(true)
        effectFuture?.cancel(true)
        RootShell.closeFastSession()
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
