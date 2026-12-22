package com.youmak.ps4led

import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

object RootShell {
    data class Result(val exitCode: Int, val output: String)

    private val safeLedPathRegex = Regex("^/sys/class/leds/000[35]:054C:[a-zA-Z0-9:._-]+$")
    private val logs = CopyOnWriteArrayList<String>()
    private const val MAX_LOGS = 40

    private val sessionLock = Any()
    private var fastProcess: Process? = null
    private var fastWriter: BufferedWriter? = null

    fun getLogs(): List<String> = logs.toList()

    fun clearLogs() {
        logs.clear()
    }

    private fun log(entry: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        logs.add(0, "[$ts] $entry")
        while (logs.size > MAX_LOGS) {
            logs.removeAt(logs.size - 1)
        }
    }

    fun isSafeBasePath(base: String): Boolean = safeLedPathRegex.matches(base)

    /**
     * Runs a command via `su -c` while draining stdout asynchronously so timeouts
     * can never deadlock even if a child process keeps stdout open.
     */
    fun exec(command: String, timeoutMs: Long = 4000, recordLog: Boolean = false): Result {
        var p: Process? = null
        return try {
            p = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()

            val outputBuilder = StringBuilder()
            val readerThread = Thread {
                try {
                    p.inputStream.bufferedReader().use { reader ->
                        val buffer = CharArray(1024)
                        var read: Int
                        while (reader.read(buffer).also { read = it } != -1) {
                            synchronized(outputBuilder) {
                                if (outputBuilder.length < 16384) {
                                    outputBuilder.append(buffer, 0, read)
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }.apply {
                isDaemon = true
                start()
            }

            val finished = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                p.destroyForcibly()
                readerThread.join(250)
                if (recordLog) log("CMD timeout (${timeoutMs}ms)")
                return Result(-1, "timeout")
            }

            readerThread.join(500)
            val text = synchronized(outputBuilder) { outputBuilder.toString().trim() }
            val result = Result(p.exitValue(), text)
            if (recordLog) {
                val snippet = text.replace('\n', ' ').take(90)
                log("exit=${result.exitCode} $snippet")
            }
            result
        } catch (e: Exception) {
            p?.destroyForcibly()
            val msg = e.message ?: e.javaClass.simpleName
            if (recordLog) log("ERR: $msg")
            Result(-2, msg)
        }
    }

    fun hasRoot(): Boolean = exec("id").exitCode == 0

    fun getRootInfo(): Result = exec("id", recordLog = true)

    /**
     * Finds all connected DualShock / Sony controller LED base paths.
     * Prioritizes Bluetooth (0005:054C) first to preserve exact original behavior,
     * and also detects USB DualShock 4 (0003:054C) as a fallback.
     */
    fun findPs4Leds(): List<ControllerInfo> {
        val script = """
            for red in /sys/class/leds/0005:054C:*:red /sys/class/leds/0003:054C:*:red; do
                [ -e "${'$'}red" ] || continue
                base="${'$'}{red%:red}"
                [ -e "${'$'}base:green/brightness" ] || continue
                [ -e "${'$'}base:blue/brightness" ] || continue
                printf '%s\n' "${'$'}base"
            done
        """.trimIndent()

        val result = exec(script)
        if (result.exitCode != 0 || result.output.isBlank()) return emptyList()

        return result.output.lineSequence()
            .map { it.trim() }
            .filter { isSafeBasePath(it) }
            .distinct()
            .map { path ->
                val name = path.substringAfterLast('/')
                ControllerInfo(
                    basePath = path,
                    idSuffix = name.substringAfterLast('.'),
                    isUsb = name.startsWith("0003:")
                )
            }
            .toList()
    }

    fun findPs4Led(preferredBase: String? = null): String? {
        val list = findPs4Leds()
        if (list.isEmpty()) return null
        if (!preferredBase.isNullOrBlank()) {
            list.firstOrNull { it.basePath == preferredBase }?.let { return it.basePath }
        }
        return list.first().basePath
    }

    fun findSonyControllerBatteryWithPath(): Pair<Int, String>? {
        val script = """
            for capacity in /sys/class/power_supply/sony_cont*/capacity /sys/class/power_supply/ps-controller-battery-*/capacity; do
                [ -f "${'$'}capacity" ] || continue
                value="${'$'}(cat "${'$'}capacity" 2>/dev/null)"
                case "${'$'}value" in
                    ''|*[!0-9]*) continue ;;
                esac
                printf '%s|%s' "${'$'}value" "${'$'}capacity"
                exit 0
            done
            exit 1
        """.trimIndent()

        val result = exec(script)
        if (result.exitCode != 0 || result.output.isBlank()) return null
        val parts = result.output.split('|', limit = 2)
        val cap = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 100) ?: return null
        val path = parts.getOrNull(1) ?: ""
        return cap to path
    }

    fun findSonyControllerBattery(): Int? = findSonyControllerBatteryWithPath()?.first

    fun readCurrentLed(base: String): LiveSysfsReading {
        if (!isSafeBasePath(base)) {
            return LiveSysfsReading(null, null, null, null, null, null)
        }
        val script = """
            r="${'$'}(cat '${base}:red/brightness' 2>/dev/null)"
            g="${'$'}(cat '${base}:green/brightness' 2>/dev/null)"
            b="${'$'}(cat '${base}:blue/brightness' 2>/dev/null)"
            m="${'$'}(cat '${base}:red/max_brightness' 2>/dev/null)"
            printf '%s,%s,%s,%s' "${'$'}r" "${'$'}g" "${'$'}b" "${'$'}m"
        """.trimIndent()
        val res = exec(script, recordLog = true)
        val parts = if (res.exitCode == 0) res.output.split(',') else emptyList()
        val bat = findSonyControllerBatteryWithPath()
        return LiveSysfsReading(
            r = parts.getOrNull(0)?.trim()?.toIntOrNull(),
            g = parts.getOrNull(1)?.trim()?.toIntOrNull(),
            b = parts.getOrNull(2)?.trim()?.toIntOrNull(),
            maxBrightness = parts.getOrNull(3)?.trim()?.toIntOrNull(),
            battery = bat?.first,
            batteryPath = bat?.second
        )
    }

    /**
     * Standard safe RGB write (exact sysfs interface as the original app).
     * Clamps each channel to 1..255 because hardware ignores/rejects 0 on some DS4 kernels.
     */
    fun setRgb(base: String, red: Int, green: Int, blue: Int, recordLog: Boolean = true): Result {
        if (!isSafeBasePath(base)) {
            return Result(-3, "Invalid LED path: $base")
        }
        val r = red.coerceIn(1, 255)
        val g = green.coerceIn(1, 255)
        val b = blue.coerceIn(1, 255)

        val cmd =
            "printf '%d' $r > '${base}:red/brightness'; " +
            "printf '%d' $g > '${base}:green/brightness'; " +
            "printf '%d' $b > '${base}:blue/brightness'"

        val result = exec(cmd, recordLog = recordLog)
        if (recordLog) {
            log("SET HW($r,$g,$b) -> ${base.substringAfterLast('.')} [exit=${result.exitCode}]")
        }
        return result
    }

    /**
     * Lightweight reusable `su` pipe for smooth effects & live dragging.
     * Automatically restarts or falls back to [setRgb] if the shell exits.
     */
    fun setRgbFast(base: String, red: Int, green: Int, blue: Int): Boolean {
        if (!isSafeBasePath(base)) return false
        val r = red.coerceIn(1, 255)
        val g = green.coerceIn(1, 255)
        val b = blue.coerceIn(1, 255)
        val cmd =
            "printf '%d' $r > '${base}:red/brightness' 2>/dev/null; " +
            "printf '%d' $g > '${base}:green/brightness' 2>/dev/null; " +
            "printf '%d' $b > '${base}:blue/brightness' 2>/dev/null\n"

        synchronized(sessionLock) {
            try {
                if (fastProcess == null || fastProcess?.isAlive != true || fastWriter == null) {
                    closeFastSessionLocked()
                    val proc = ProcessBuilder("su")
                        .redirectErrorStream(true)
                        .start()
                    // Drain stdout quietly so the shell pipe never stalls.
                    Thread {
                        try {
                            proc.inputStream.bufferedReader().use { it.readText() }
                        } catch (_: Exception) {
                        }
                    }.apply {
                        isDaemon = true
                        start()
                    }
                    fastProcess = proc
                    fastWriter = BufferedWriter(OutputStreamWriter(proc.outputStream))
                }
                val writer = fastWriter ?: return false
                writer.write(cmd)
                writer.flush()
                return true
            } catch (_: Exception) {
                closeFastSessionLocked()
            }
        }
        return setRgb(base, r, g, b, recordLog = false).exitCode == 0
    }

    fun closeFastSession() {
        synchronized(sessionLock) {
            closeFastSessionLocked()
        }
    }

    private fun closeFastSessionLocked() {
        try { fastWriter?.write("exit\n"); fastWriter?.flush() } catch (_: Exception) {}
        try { fastWriter?.close() } catch (_: Exception) {}
        try { fastProcess?.destroy() } catch (_: Exception) {}
        fastWriter = null
        fastProcess = null
    }
}
