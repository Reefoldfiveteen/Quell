package com.reefx.quell.data.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import java.io.File

class SystemTelemetryReader(private val context: Context) {

    private var lastCpuTotal: Long = 0L
    private var lastCpuIdle: Long = 0L
    private var lastProcessCpuTimeMs: Long = 0L
    private var lastSampleWallTimeMs: Long = 0L
    private var lastRxBytes: Long = TrafficStats.UNSUPPORTED.toLong()
    private var lastTxBytes: Long = TrafficStats.UNSUPPORTED.toLong()

    fun readSnapshot(): SystemTelemetry {
        val nowMs = SystemClock.elapsedRealtime()
        val deltaMs = if (lastSampleWallTimeMs > 0L) (nowMs - lastSampleWallTimeMs).coerceAtLeast(250L) else 1000L

        val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val coreList = readCpuCores(coreCount)
        val (cpuPercent, cpuSource) = readCpuUtilization(coreList, deltaMs)

        // Memory & Swap
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val memFileStats = readProcMemInfo()
        val totalRam = memFileStats.totalRamBytes.takeIf { it > 0L } ?: memInfo.totalMem
        val availRam = memFileStats.availableRamBytes.takeIf { it > 0L } ?: memInfo.availMem
        val usedRam = (totalRam - availRam).coerceAtLeast(0L)

        // Storage
        val statFs = StatFs(Environment.getDataDirectory().path)
        val totalStorage = statFs.totalBytes
        val availStorage = statFs.availableBytes
        val usedStorage = (totalStorage - availStorage).coerceAtLeast(0L)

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
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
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
            ramLowMemory = memInfo.lowMemory,
            swapTotalBytes = memFileStats.swapTotalBytes,
            swapUsedBytes = (memFileStats.swapTotalBytes - memFileStats.swapFreeBytes).coerceAtLeast(0L),
            storageTotalBytes = totalStorage,
            storageUsedBytes = usedStorage,
            netRxBytesPerSec = rxRate,
            netTxBytesPerSec = txRate,
            batteryPercent = batteryPct,
            batteryTempC = batteryTempC,
            batteryCharging = isCharging,
            thermalStatusLabel = thermalLabel,
            uptimeMs = nowMs
        )
    }

    private fun readCpuUtilization(cores: List<CpuCoreTelemetry>, deltaMs: Long): Pair<Float, String> {
        // 1. Try /proc/stat directly (works on Root / older Android / permissive kernels)
        try {
            val line = File("/proc/stat").bufferedReader().use { it.readLine() }
            if (line != null && line.startsWith("cpu ")) {
                val parts = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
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
        val readableCores = cores.filter { it.maxMhz > 0 && it.currentMhz > 0 }
        if (readableCores.isNotEmpty()) {
            val avg = readableCores.map { it.loadPercent }.average().toFloat()
            return avg.coerceIn(0f, 100f) to "CPU Freq Scaling"
        }

        // 3. Fallback: measure real app/process CPU time delta + loadavg if available
        try {
            val loadLine = File("/proc/loadavg").readText().trim().split(Regex("\\s+"))
            val load1m = loadLine.firstOrNull()?.toFloatOrNull()
            if (load1m != null) {
                val coreCount = cores.size.coerceAtLeast(1)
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

    private fun readCpuCores(coreCount: Int): List<CpuCoreTelemetry> {
        return (0 until coreCount).map { idx ->
            val curKhz = readSysInt("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_cur_freq")
            val maxKhz = readSysInt("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
                ?: readSysInt("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_max_freq")
            val curMhz = (curKhz ?: 0) / 1000
            val maxMhz = (maxKhz ?: 0) / 1000
            val loadPct = if (maxMhz > 0 && curMhz > 0) {
                ((curMhz.toFloat() / maxMhz.toFloat()) * 100f).coerceIn(0f, 100f)
            } else 0f
            CpuCoreTelemetry(
                coreIndex = idx,
                currentMhz = curMhz,
                maxMhz = maxMhz,
                loadPercent = loadPct
            )
        }
    }

    private fun readSysInt(path: String): Int? {
        return try {
            File(path).readText().trim().toIntOrNull()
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
        try {
            File("/proc/meminfo").forEachLine { line ->
                when {
                    line.startsWith("MemTotal:") -> total = parseKbLineToBytes(line)
                    line.startsWith("MemAvailable:") -> available = parseKbLineToBytes(line)
                    line.startsWith("SwapTotal:") -> swapTotal = parseKbLineToBytes(line)
                    line.startsWith("SwapFree:") -> swapFree = parseKbLineToBytes(line)
                }
            }
        } catch (_: Throwable) {
        }
        return ProcMemStats(total, available, swapTotal, swapFree)
    }

    private fun parseKbLineToBytes(line: String): Long {
        val number = line.split(Regex("\\s+")).getOrNull(1)?.toLongOrNull() ?: 0L
        return number * 1024L
    }

    private fun readThermalSensorC(): Float? {
        return try {
            val thermalDir = File("/sys/class/thermal")
            val zones = thermalDir.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return null
            for (zone in zones.take(8)) {
                val type = runCatching { File(zone, "type").readText().trim().lowercase() }.getOrNull().orEmpty()
                if (type.contains("cpu") || type.contains("soc") || type.contains("tsens")) {
                    val raw = runCatching { File(zone, "temp").readText().trim().toFloatOrNull() }.getOrNull()
                    if (raw != null && raw > 0f) {
                        val celsius = if (raw > 1000f) raw / 1000f else raw
                        if (celsius in 15f..115f) return celsius
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun readThermalStatusLabel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            return when (pm?.currentThermalStatus) {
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
}
