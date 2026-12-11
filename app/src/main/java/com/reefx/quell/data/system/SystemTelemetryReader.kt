package com.reefx.quell.data.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import java.io.File

data class RamUsageSnapshot(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val lowMemory: Boolean = false
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Allocation-conscious system telemetry reader.
 * Caches system service handles, IntentFilter, static CPU max frequencies, thermal sensor path,
 * and pre-compiled regexes so live monitoring creates minimal GC pressure and RAM churn.
 */
class SystemTelemetryReader(private val context: Context) {

    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val batteryFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    private val reusableMemInfo = ActivityManager.MemoryInfo()
    private val dataDirPath = Environment.getDataDirectory().path

    private val coreCount: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    private val cachedMaxMhz = IntArray(coreCount) { -1 }
    private var thermalFileResolved = false
    private var cachedThermalTempFile: File? = null

    private var cachedStorageTotal: Long = 0L
    private var cachedStorageUsed: Long = 0L
    private var storageTickCounter: Int = 0

    private var lastCpuTotal: Long = 0L
    private var lastCpuIdle: Long = 0L
    private var lastProcessCpuTimeMs: Long = 0L
    private var lastSampleWallTimeMs: Long = 0L
    private var lastRxBytes: Long = TrafficStats.UNSUPPORTED.toLong()
    private var lastTxBytes: Long = TrafficStats.UNSUPPORTED.toLong()

    /**
     * Ultra-lightweight RAM-only snapshot (<0.5ms, zero shell/CPU/network/disk work)
     * used for realtime per-second RAM readout on the Lockdown Home Display.
     */
    fun readRamUsageOnly(): RamUsageSnapshot {
        activityManager.getMemoryInfo(reusableMemInfo)
        val memFileStats = readProcMemInfo()
        val totalRam = memFileStats.totalRamBytes.takeIf { it > 0L } ?: reusableMemInfo.totalMem
        val availRam = memFileStats.availableRamBytes.takeIf { it > 0L } ?: reusableMemInfo.availMem
        val usedRam = (totalRam - availRam).coerceAtLeast(0L)
        return RamUsageSnapshot(
            totalBytes = totalRam,
            usedBytes = usedRam,
            availableBytes = availRam,
            lowMemory = reusableMemInfo.lowMemory
        )
    }

    fun readSnapshot(): SystemTelemetry {
        val nowMs = SystemClock.elapsedRealtime()
        val deltaMs = if (lastSampleWallTimeMs > 0L) (nowMs - lastSampleWallTimeMs).coerceAtLeast(250L) else 1000L

        val coreList = readCpuCores(coreCount)
        val (cpuPercent, cpuSource) = readCpuUtilization(coreList, deltaMs)

        // Memory & Swap
        activityManager.getMemoryInfo(reusableMemInfo)
        val memFileStats = readProcMemInfo()
        val totalRam = memFileStats.totalRamBytes.takeIf { it > 0L } ?: reusableMemInfo.totalMem
        val availRam = memFileStats.availableRamBytes.takeIf { it > 0L } ?: reusableMemInfo.availMem
        val usedRam = (totalRam - availRam).coerceAtLeast(0L)

        // Storage (refreshed once every 6 ticks to avoid unnecessary StatFs syscalls)
        if (cachedStorageTotal == 0L || storageTickCounter % 6 == 0) {
            runCatching {
                val statFs = StatFs(dataDirPath)
                cachedStorageTotal = statFs.totalBytes
                cachedStorageUsed = (statFs.totalBytes - statFs.availableBytes).coerceAtLeast(0L)
            }
        }
        storageTickCounter++

        // Network RX/TX
        val currentRx = TrafficStats.getTotalRxBytes()
        val currentTx = TrafficStats.getTotalTxBytes()
        val rxRate = if (currentRx >= 0L && lastRxBytes >= 0L && currentRx >= lastRxBytes) {
            ((currentRx - lastRxBytes) * 1000L) / deltaMs
        } else 0L
        val txRate = if (currentTx >= 0L && lastTxBytes >= 0L && currentTx >= lastTxBytes) {
            ((currentTx - lastTxBytes) * 1000L) / deltaMs
        } else 0L
        if (currentRx >= 0L) lastRxBytes = currentRx
        if (currentTx >= 0L) lastTxBytes = currentTx

        // Battery & Thermal
        val batteryIntent = context.registerReceiver(null, batteryFilter)
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val batteryTempC = readThermalSensorC() ?: (tempTenths / 10f)
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val thermalLabel = readThermalStatusLabel()
        lastSampleWallTimeMs = nowMs

        return SystemTelemetry(
            timestampMs = System.currentTimeMillis(),
            cpuUsagePercent = cpuPercent.coerceIn(0f, 100f),
            cpuCoreCount = coreCount,
            cpuCores = coreList,
            cpuSourceLabel = cpuSource,
            ramTotalBytes = totalRam,
            ramUsedBytes = usedRam,
            ramAvailableBytes = availRam,
            ramLowMemory = reusableMemInfo.lowMemory,
            swapTotalBytes = memFileStats.swapTotalBytes,
            swapUsedBytes = (memFileStats.swapTotalBytes - memFileStats.swapFreeBytes).coerceAtLeast(0L),
            storageTotalBytes = cachedStorageTotal,
            storageUsedBytes = cachedStorageUsed,
            netRxBytesPerSec = rxRate,
            netTxBytesPerSec = txRate,
            batteryPercent = batteryPct,
            batteryTempC = batteryTempC,
            batteryCharging = isCharging,
            thermalStatusLabel = thermalLabel,
            uptimeMs = nowMs
        )
    }

    /**
     * Reads Quell's own live process PSS (Proportional Set Size) in bytes.
     */
    fun readOwnAppPssBytes(): Long {
        val pssKb = runCatching { Debug.getPss() }.getOrDefault(0L)
        if (pssKb > 0L) return pssKb * 1024L
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
    }

    private fun readCpuUtilization(cores: List<CpuCoreTelemetry>, deltaMs: Long): Pair<Float, String> {
        // 1. Try /proc/stat directly (works on Root / older Android / permissive kernels)
        try {
            val line = File("/proc/stat").bufferedReader().use { it.readLine() }
            if (line != null && line.startsWith("cpu ")) {
                val parts = line.trim().split(WHITESPACE_REGEX).drop(1).mapNotNull { it.toLongOrNull() }
                if (parts.size >= 4) {
                    val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
                    val total = parts.sum()
                    val deltaTotal = total - lastCpuTotal
                    val deltaIdle = idle - lastCpuIdle
                    lastCpuTotal = total
                    lastCpuIdle = idle
                    if (deltaTotal > 0L) {
                        val pct = ((deltaTotal - deltaIdle).toFloat() / deltaTotal.toFloat()) * 100f
                        return pct.coerceIn(0f, 100f) to "/proc/stat"
                    }
                }
            }
        } catch (_: Throwable) {
            // SELinux restricts /proc/stat on Android 8+ without root
        }

        // 2. Try average frequency scaling ratio from sysfs cpuinfo
        var sumLoad = 0f
        var countReadable = 0
        for (c in cores) {
            if (c.maxMhz > 0 && c.currentMhz > 0) {
                sumLoad += c.loadPercent
                countReadable++
            }
        }
        if (countReadable > 0) {
            return (sumLoad / countReadable).coerceIn(0f, 100f) to "CPU Freq Scaling"
        }

        // 3. Fallback: /proc/loadavg
        try {
            val loadText = File("/proc/loadavg").readText().trim()
            val load1m = loadText.substringBefore(' ').toFloatOrNull()
            if (load1m != null) {
                val normalized = (load1m / coreCount) * 100f
                return normalized.coerceIn(0f, 100f) to "/proc/loadavg"
            }
        } catch (_: Throwable) {
        }

        val currentProcCpu = Process.getElapsedCpuTime()
        val cpuDelta = (currentProcCpu - lastProcessCpuTimeMs).coerceAtLeast(0L)
        lastProcessCpuTimeMs = currentProcCpu
        val procPct = ((cpuDelta.toFloat() / deltaMs.toFloat()) * 100f).coerceIn(1f, 100f)
        return procPct to "Process CPU Time"
    }

    private fun readCpuCores(count: Int): List<CpuCoreTelemetry> {
        val list = ArrayList<CpuCoreTelemetry>(count)
        for (idx in 0 until count) {
            val curKhz = readSysInt("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_cur_freq")
            var maxMhz = cachedMaxMhz[idx]
            if (maxMhz < 0) {
                val maxKhz = readSysInt("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
                    ?: readSysInt("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_max_freq")
                maxMhz = (maxKhz ?: 0) / 1000
                cachedMaxMhz[idx] = maxMhz
            }
            val curMhz = (curKhz ?: 0) / 1000
            val loadPct = if (maxMhz > 0 && curMhz > 0) {
                ((curMhz.toFloat() / maxMhz.toFloat()) * 100f).coerceIn(0f, 100f)
            } else 0f
            list.add(
                CpuCoreTelemetry(
                    coreIndex = idx,
                    currentMhz = curMhz,
                    maxMhz = maxMhz,
                    loadPercent = loadPct
                )
            )
        }
        return list
    }

    private fun readSysInt(path: String): Int? {
        return try {
            File(path).bufferedReader().use { it.readLine()?.trim()?.toIntOrNull() }
        } catch (_: Throwable) {
            null
        }
    }

    private data class ProcMemStats(
        val totalRamBytes: Long = 0L,
        val availableRamBytes: Long = 0L,
        val swapTotalBytes: Long = 0L,
        val swapFreeBytes: Long = 0L
    )

    private fun readProcMemInfo(): ProcMemStats {
        var total = 0L
        var available = 0L
        var swapTotal = 0L
        var swapFree = 0L
        var found = 0
        try {
            File("/proc/meminfo").bufferedReader().use { reader ->
                while (found < 4) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("MemTotal:") -> { total = parseKbLineToBytes(line); found++ }
                        line.startsWith("MemAvailable:") -> { available = parseKbLineToBytes(line); found++ }
                        line.startsWith("SwapTotal:") -> { swapTotal = parseKbLineToBytes(line); found++ }
                        line.startsWith("SwapFree:") -> { swapFree = parseKbLineToBytes(line); found++ }
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return ProcMemStats(total, available, swapTotal, swapFree)
    }

    private fun parseKbLineToBytes(line: String): Long {
        val afterColon = line.substringAfter(':', "").trimStart()
        val numStr = afterColon.substringBefore(' ')
        return (numStr.toLongOrNull() ?: 0L) * 1024L
    }

    private fun readThermalSensorC(): Float? {
        if (!thermalFileResolved) {
            thermalFileResolved = true
            runCatching {
                val zones = File("/sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") }
                if (zones != null) {
                    for (zone in zones.take(8)) {
                        val type = runCatching { File(zone, "type").readText().trim().lowercase() }.getOrNull().orEmpty()
                        if (type.contains("cpu") || type.contains("soc") || type.contains("tsens")) {
                            val tempFile = File(zone, "temp")
                            if (tempFile.canRead()) {
                                cachedThermalTempFile = tempFile
                                break
                            }
                        }
                    }
                }
            }
        }
        val tempFile = cachedThermalTempFile ?: return null
        return runCatching {
            val raw = tempFile.bufferedReader().use { it.readLine()?.trim()?.toFloatOrNull() } ?: return@runCatching null
            if (raw <= 0f) return@runCatching null
            val celsius = if (raw > 1000f) raw / 1000f else raw
            if (celsius in 15f..115f) celsius else null
        }.getOrNull()
    }

    private fun readThermalStatusLabel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return when (powerManager?.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Normal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Hangat"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderat"
                PowerManager.THERMAL_STATUS_SEVERE -> "Panas"
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Kritis"
                else -> "Normal"
            }
        }
        return "Normal"
    }

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
