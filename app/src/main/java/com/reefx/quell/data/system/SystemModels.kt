package com.reefx.quell.data.system

import com.reefx.quell.data.local.BackgroundPolicyEntity

enum class PrivilegeMode(val label: String, val badge: String) {
    SHIZUKU_GRANTED("Shizuku Aktif", "SHIZUKU AKTIF"),
    ROOT("Akses Root (su)", "ROOT AKTIF"),
    SHIZUKU_INSTALLED("Shizuku Terdeteksi", "SHIZUKU READY"),
    STANDARD("Mode Standar Android", "STANDAR + ADB")
}

data class CpuCoreTelemetry(
    val coreIndex: Int,
    val currentMhz: Int,
    val maxMhz: Int,
    val loadPercent: Float
)

data class SystemTelemetry(
    val timestampMs: Long = System.currentTimeMillis(),
    val cpuUsagePercent: Float = 0f,
    val cpuCoreCount: Int = 1,
    val cpuCores: List<CpuCoreTelemetry> = emptyList(),
    val cpuSourceLabel: String = "Kernel",
    val ramTotalBytes: Long = 0L,
    val ramUsedBytes: Long = 0L,
    val ramAvailableBytes: Long = 0L,
    val ramLowMemory: Boolean = false,
    val swapTotalBytes: Long = 0L,
    val swapUsedBytes: Long = 0L,
    val storageTotalBytes: Long = 0L,
    val storageUsedBytes: Long = 0L,
    val netRxBytesPerSec: Long = 0L,
    val netTxBytesPerSec: Long = 0L,
    val batteryPercent: Int = 0,
    val batteryTempC: Float = 0f,
    val batteryCharging: Boolean = false,
    val thermalStatusLabel: String = "Normal",
    val uptimeMs: Long = 0L
) {
    val ramUsedFraction: Float
        get() = if (ramTotalBytes > 0) (ramUsedBytes.toFloat() / ramTotalBytes).coerceIn(0f, 1f) else 0f

    val swapUsedFraction: Float
        get() = if (swapTotalBytes > 0) (swapUsedBytes.toFloat() / swapTotalBytes).coerceIn(0f, 1f) else 0f

    val storageUsedFraction: Float
        get() = if (storageTotalBytes > 0) (storageUsedBytes.toFloat() / storageTotalBytes).coerceIn(0f, 1f) else 0f
}

data class ProcessItem(
    val pid: Int,
    val processName: String,
    val packageName: String,
    val appLabel: String,
    val user: String,
    val rssKb: Long,
    val cpuPercent: Float,
    val stateLabel: String,
    val isSystem: Boolean,
    val isLinuxRawProcess: Boolean,
    val isBackgroundRestricted: Boolean = false
)

enum class PermissionCategory(val displayName: String) {
    AUTO_START("Latar Belakang & Boot"),
    CAMERA("Kamera"),
    MICROPHONE("Mikrofon"),
    LOCATION("Lokasi"),
    CONTACTS_PHONE("Kontak & Telepon"),
    NOTIFICATIONS("Notifikasi"),
    STORAGE_MEDIA("Penyimpanan & Media"),
    NETWORK_SENSORS("Jaringan & Sensor"),
    OTHER("Lainnya")
}

data class AppPermissionDetail(
    val permissionName: String,
    val shortName: String,
    val category: PermissionCategory,
    val isGranted: Boolean
)

data class AppPermissionMatch(
    val app: ManagedAppInfo,
    val matchingPermissions: List<AppPermissionDetail>
)

data class ManagedAppInfo(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val isEnabled: Boolean,
    val isStopped: Boolean,
    val hasBootAutoStart: Boolean,
    val hasBackgroundPermissions: Boolean,
    val targetSdk: Int,
    val minSdk: Int,
    val uid: Int,
    val apkSizeBytes: Long,
    val sourceApkPath: String,
    val installSource: String,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val permissionCount: Int = 0,
    val grantedPermissionCount: Int = 0,
    val sha256Signature: String = "",
    val permissions: List<AppPermissionDetail> = emptyList(),
    val backgroundPolicy: BackgroundPolicyEntity? = null
) {
    val isBackgroundRestricted: Boolean
        get() = backgroundPolicy?.restrictBackground == true
}

data class ExecutionResult(
    val success: Boolean,
    val title: String,
    val message: String,
    val adbCommand: String? = null,
    val needsSystemSettingsFallback: Boolean = false,
    val targetPackage: String? = null
)
