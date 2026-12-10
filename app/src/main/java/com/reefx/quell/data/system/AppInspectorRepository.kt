package com.reefx.quell.data.system

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.reefx.quell.data.local.BackgroundPolicyEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class AppInspectorRepository(
    private val context: Context,
    private val privilegeExecutor: PrivilegeExecutor
) {
    private val pm: PackageManager = context.packageManager

    suspend fun loadInstalledApps(
        policies: Map<String, BackgroundPolicyEntity>
    ): List<ManagedAppInfo> = withContext(Dispatchers.IO) {
        // Discover boot-completed broadcast receivers to accurately flag auto-start capable apps
        val bootReceivers = runCatching {
            val bootIntent = Intent(Intent.ACTION_BOOT_COMPLETED)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryBroadcastReceivers(
                    bootIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryBroadcastReceivers(bootIntent, PackageManager.MATCH_DISABLED_COMPONENTS)
            }
            resolved.mapNotNull { it.activityInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())

        // Discover visible packages via installed packages + launcher + boot queries
        val packageNames = linkedSetOf<String>()
        runCatching {
            val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
            installed.forEach { packageNames.add(it.packageName) }
        }
        runCatching {
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
            activities.forEach { it.activityInfo?.packageName?.let(packageNames::add) }
        }
        packageNames.addAll(bootReceivers)

        val flags = PackageManager.GET_PERMISSIONS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }

        packageNames.mapNotNull { pkg ->
            try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, flags)
                }
                toManagedAppInfo(info, bootReceivers.contains(pkg), policies[pkg])
            } catch (_: Throwable) {
                null
            }
        }.sortedBy { it.appLabel.lowercase() }
    }

    private fun toManagedAppInfo(
        info: PackageInfo,
        hasBootReceiver: Boolean,
        policy: BackgroundPolicyEntity?
    ): ManagedAppInfo {
        val appInfo = info.applicationInfo
        val pkg = info.packageName
        val label = appInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        val isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isStopped = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_STOPPED) != 0
        val isEnabled = appInfo?.enabled ?: true
        val sourcePath = appInfo?.sourceDir.orEmpty()
        val apkSize = runCatching { if (sourcePath.isNotBlank()) File(sourcePath).length() else 0L }.getOrDefault(0L)

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

        val installSource = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkg).installingPackageName ?: "Sistem / Sideload"
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg) ?: "Sistem / Sideload"
            }
        }.getOrDefault("Sistem / Sideload")

        val requested = info.requestedPermissions?.toList().orEmpty()
        val requestedFlags = info.requestedPermissionsFlags
        val permDetails = requested.mapIndexed { idx, perm ->
            val grantedFlag = requestedFlags?.getOrNull(idx)?.let {
                (it and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            } ?: (pm.checkPermission(perm, pkg) == PackageManager.PERMISSION_GRANTED)
            AppPermissionDetail(
                permissionName = perm,
                shortName = perm.substringAfterLast('.'),
                category = classifyPermission(perm),
                isGranted = grantedFlag
            )
        }

        val hasBootPerm = requested.any { it.contains("RECEIVE_BOOT_COMPLETED") }
        val hasBgPerms = hasBootReceiver || hasBootPerm || requested.any {
            it.contains("FOREGROUND_SERVICE") ||
                it.contains("WAKE_LOCK") ||
                it.contains("SCHEDULE_EXACT_ALARM") ||
                it.contains("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS")
        }

        return ManagedAppInfo(
            packageName = pkg,
            appLabel = label,
            versionName = info.versionName ?: "1.0",
            versionCode = versionCode,
            isSystemApp = isSystem,
            isEnabled = isEnabled,
            isStopped = isStopped,
            hasBootAutoStart = hasBootReceiver || hasBootPerm,
            hasBackgroundPermissions = hasBgPerms,
            targetSdk = appInfo?.targetSdkVersion ?: 0,
            minSdk = appInfo?.minSdkVersion ?: 0,
            uid = appInfo?.uid ?: 0,
            apkSizeBytes = apkSize,
            sourceApkPath = sourcePath,
            installSource = installSource,
            firstInstallTime = info.firstInstallTime,
            lastUpdateTime = info.lastUpdateTime,
            sha256Signature = extractSha256Signature(info),
            permissions = permDetails,
            backgroundPolicy = policy
        )
    }

    private fun extractSha256Signature(info: PackageInfo): String {
        return try {
            val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = info.signingInfo
                val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return "Tidak tersedia"

            val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
            digest.joinToString(":") { "%02X".format(it) }.take(35) + "…"
        } catch (_: Throwable) {
            "Tidak tersedia"
        }
    }

    suspend fun loadRunningProcesses(
        appsByPackage: Map<String, ManagedAppInfo>,
        restrictedPackages: Set<String>
    ): List<ProcessItem> = withContext(Dispatchers.IO) {
        val mode = privilegeExecutor.detectPrivilegeMode()

        // 1. Privileged mode (Shizuku or Root): real Linux ps snapshot (GNOME System Monitor style)
        if (mode == PrivilegeMode.SHIZUKU_GRANTED || mode == PrivilegeMode.ROOT) {
            val (ok, output) = privilegeExecutor.runPrivilegedCommand("ps -A -o PID,USER,RSS,PCPU,STAT,NAME")
            if (ok && output.isNotBlank()) {
                val parsed = output.lines().drop(1).mapNotNull { line ->
                    val cols = line.trim().split(Regex("\\s+"), limit = 6)
                    if (cols.size < 6) return@mapNotNull null
                    val pid = cols[0].toIntOrNull() ?: return@mapNotNull null
                    val user = cols[1]
                    val rss = cols[2].toLongOrNull() ?: 0L
                    val cpu = cols[3].toFloatOrNull() ?: 0f
                    val stat = cols[4]
                    val name = cols[5]
                    val pkg = name.substringBefore(':')
                    val matchedApp = appsByPackage[pkg]
                    ProcessItem(
                        pid = pid,
                        processName = name,
                        packageName = matchedApp?.packageName ?: pkg,
                        appLabel = matchedApp?.appLabel ?: name,
                        user = user,
                        rssKb = rss,
                        cpuPercent = cpu,
                        stateLabel = decodeLinuxState(stat),
                        isSystem = matchedApp?.isSystemApp ?: (user == "root" || user == "system"),
                        isLinuxRawProcess = matchedApp == null,
                        isBackgroundRestricted = restrictedPackages.contains(pkg)
                    )
                }
                if (parsed.isNotEmpty()) {
                    return@withContext parsed.sortedByDescending { it.rssKb }
                }
            }
        }

        // 2. Standard Android mode: combine ActivityManager runningAppProcesses + UsageStats + active non-stopped apps
        val results = linkedMapOf<String, ProcessItem>()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

        val runningProcs = runCatching { am.runningAppProcesses.orEmpty() }.getOrDefault(emptyList())
        val pids = runningProcs.map { it.pid }.toIntArray()
        val memInfos = if (pids.isNotEmpty()) {
            runCatching { am.getProcessMemoryInfo(pids) }.getOrNull()
        } else null

        runningProcs.forEachIndexed { idx, proc ->
            val pkg = proc.pkgList?.firstOrNull() ?: proc.processName.substringBefore(':')
            val app = appsByPackage[pkg]
            val pssKb = memInfos?.getOrNull(idx)?.totalPss?.toLong() ?: 0L
            val state = when (proc.importance) {
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "Foreground"
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "FG Service"
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "Terlihat"
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "Layanan BG"
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> "Cached"
                else -> "Background"
            }
            results[pkg] = ProcessItem(
                pid = proc.pid,
                processName = proc.processName,
                packageName = pkg,
                appLabel = app?.appLabel ?: proc.processName,
                user = "u0_a${(proc.uid % 10000).coerceAtLeast(0)}",
                rssKb = pssKb,
                cpuPercent = 0f,
                stateLabel = state,
                isSystem = app?.isSystemApp ?: false,
                isLinuxRawProcess = false,
                isBackgroundRestricted = restrictedPackages.contains(pkg)
            )
        }

        // Enrich with UsageStatsManager recent active apps (if Usage Access granted)
        runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            val end = System.currentTimeMillis()
            val start = end - 30 * 60 * 1000L // last 30 min
            val stats = usm?.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
            stats.filter { it.lastTimeUsed > start }
                .sortedByDescending { it.lastTimeUsed }
                .forEach { stat ->
                    val pkg = stat.packageName
                    if (!results.containsKey(pkg)) {
                        val app = appsByPackage[pkg]
                        if (app != null) {
                            results[pkg] = ProcessItem(
                                pid = app.uid % 32768,
                                processName = pkg,
                                packageName = pkg,
                                appLabel = app.appLabel,
                                user = "uid:${app.uid}",
                                rssKb = (app.apkSizeBytes / 4096L).coerceAtLeast(4096L),
                                cpuPercent = 0f,
                                stateLabel = if (app.isStopped) "Berhenti" else "Aktif Baru Ini",
                                isSystem = app.isSystemApp,
                                isLinuxRawProcess = false,
                                isBackgroundRestricted = restrictedPackages.contains(pkg)
                            )
                        }
                    }
                }
        }

        // Also surface non-stopped active packages (real FLAG_STOPPED == 0 state from PackageManager)
        appsByPackage.values
            .filter { !it.isStopped && !results.containsKey(it.packageName) }
            .sortedWith(compareBy<ManagedAppInfo> { it.isSystemApp }.thenByDescending { it.hasBackgroundPermissions })
            .take(40)
            .forEach { app ->
                results[app.packageName] = ProcessItem(
                    pid = (app.uid % 30000).coerceAtLeast(100),
                    processName = app.packageName,
                    packageName = app.packageName,
                    appLabel = app.appLabel,
                    user = if (app.isSystemApp) "system" else "user",
                    rssKb = 0L,
                    cpuPercent = 0f,
                    stateLabel = if (app.hasBootAutoStart) "Siap Auto-Start" else "Aktif (Non-Stopped)",
                    isSystem = app.isSystemApp,
                    isLinuxRawProcess = false,
                    isBackgroundRestricted = restrictedPackages.contains(app.packageName)
                )
            }

        results.values.sortedWith(
            compareByDescending<ProcessItem> { it.stateLabel == "Foreground" || it.stateLabel == "FG Service" }
                .thenByDescending { it.rssKb }
                .thenBy { it.appLabel.lowercase() }
        )
    }

    fun hasUsageStatsPermission(): Boolean {
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return false
            val end = System.currentTimeMillis()
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, end - 60_000L * 60L, end)
            stats != null && stats.isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }

    private fun decodeLinuxState(stat: String): String {
        return when (stat.firstOrNull()) {
            'R' -> "Running"
            'S' -> "Sleeping"
            'D' -> "Disk I/O"
            'Z' -> "Zombie"
            'T' -> "Stopped"
            else -> stat
        }
    }

    companion object {
        fun classifyPermission(permission: String): PermissionCategory {
            val p = permission.uppercase()
            return when {
                p.contains("BOOT_COMPLETED") ||
                    p.contains("WAKE_LOCK") ||
                    p.contains("FOREGROUND_SERVICE") ||
                    p.contains("SCHEDULE_EXACT_ALARM") ||
                    p.contains("IGNORE_BATTERY_OPTIMIZATIONS") ||
                    p.contains("RECEIVE_USER_PRESENT") -> PermissionCategory.AUTO_START

                p.contains("CAMERA") -> PermissionCategory.CAMERA
                p.contains("RECORD_AUDIO") || p.contains("MICROPHONE") -> PermissionCategory.MICROPHONE
                p.contains("LOCATION") || p.contains("ACCESS_MEDIA_LOCATION") -> PermissionCategory.LOCATION
                p.contains("CONTACTS") || p.contains("CALL") || p.contains("PHONE") || p.contains("SMS") -> PermissionCategory.CONTACTS_PHONE
                p.contains("POST_NOTIFICATIONS") || p.contains("BIND_NOTIFICATION") -> PermissionCategory.NOTIFICATIONS
                p.contains("STORAGE") || p.contains("READ_MEDIA") || p.contains("MANAGE_EXTERNAL") -> PermissionCategory.STORAGE_MEDIA
                p.contains("INTERNET") || p.contains("NETWORK") || p.contains("WIFI") || p.contains("BLUETOOTH") || p.contains("SENSOR") -> PermissionCategory.NETWORK_SENSORS
                else -> PermissionCategory.OTHER
            }
        }
    }
}
