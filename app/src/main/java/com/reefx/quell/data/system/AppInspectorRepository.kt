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

        // When Shizuku/Root is active, read exact OS disabled-package list so frozen apps never disappear
        val disabledByPm = if (privilegeExecutor.hasActivePrivilege()) {
            val (ok, out) = privilegeExecutor.runPrivilegedCommand("pm list packages -d")
            if (ok && out.isNotBlank()) {
                out.lines()
                    .mapNotNull { line ->
                        val t = line.trim()
                        if (t.startsWith("package:")) t.removePrefix("package:").trim() else null
                    }
                    .toSet()
            } else {
                emptySet()
            }
        } else {
            emptySet()
        }

        // Discover visible packages via installed packages + launcher (including disabled/frozen) + boot queries
        val packageNames = linkedSetOf<String>()
        val matchDisabledFlags = PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS
        runCatching {
            val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(matchDisabledFlags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(matchDisabledFlags)
            }
            installed.forEach { packageNames.add(it.packageName) }
        }
        runCatching {
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(matchDisabledFlags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, matchDisabledFlags)
            }
            activities.forEach { it.activityInfo?.packageName?.let(packageNames::add) }
        }
        packageNames.addAll(bootReceivers)
        packageNames.addAll(disabledByPm)

        // Lightweight scan: omit GET_SIGNING_CERTIFICATES & discard permission object arrays
        // so Quell does not retain thousands of permission objects + X.509 certs in RAM.
        val flags = PackageManager.GET_PERMISSIONS or matchDisabledFlags

        packageNames.mapNotNull { pkg ->
            try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, flags)
                }
                toManagedAppInfo(
                    info = info,
                    hasBootReceiver = bootReceivers.contains(pkg),
                    policy = policies[pkg],
                    isDisabledByPm = disabledByPm.contains(pkg)
                )
            } catch (_: Throwable) {
                null
            }
        }.sortedBy { it.appLabel.lowercase() }
    }

    /**
     * Loads full permissions & SHA-256 signing certificate on-demand for a single inspected app
     * instead of retaining certificate/permission data for hundreds of apps in RAM.
     */
    suspend fun loadAppFullDetail(app: ManagedAppInfo): ManagedAppInfo = withContext(Dispatchers.IO) {
        try {
            val matchDisabledFlags = PackageManager.MATCH_DISABLED_COMPONENTS or
                PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS
            val flags = PackageManager.GET_PERMISSIONS or
                matchDisabledFlags or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    @Suppress("DEPRECATION")
                    PackageManager.GET_SIGNATURES
                }
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(app.packageName, flags)
            }
            val permDetails = extractPermissionDetails(info)
            val sig = extractSha256Signature(info)
            app.copy(
                permissionCount = permDetails.size,
                grantedPermissionCount = permDetails.count { it.isGranted },
                sha256Signature = sig,
                permissions = permDetails
            )
        } catch (_: Throwable) {
            app.copy(sha256Signature = app.sha256Signature.ifBlank { "Tidak tersedia" })
        }
    }

    /**
     * Loads permissions on-demand ONLY for the active PermissionCategory when the user opens
     * the Permissions tab, avoiding permanent retention of 10,000+ permission objects in RAM.
     */
    suspend fun loadPermissionsForCategory(
        apps: List<ManagedAppInfo>,
        category: PermissionCategory
    ): List<AppPermissionMatch> = withContext(Dispatchers.IO) {
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS
        val matches = ArrayList<AppPermissionMatch>(48)
        for (app in apps) {
            if (app.permissionCount == 0) continue
            try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(app.packageName, flags)
                }
                val requested = info.requestedPermissions ?: continue
                val reqFlags = info.requestedPermissionsFlags
                var list: MutableList<AppPermissionDetail>? = null
                for (idx in requested.indices) {
                    val perm = requested[idx] ?: continue
                    if (classifyPermission(perm) != category) continue
                    val grantedFlag = reqFlags?.getOrNull(idx)?.let {
                        (it and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                    } ?: (pm.checkPermission(perm, app.packageName) == PackageManager.PERMISSION_GRANTED)
                    if (list == null) list = ArrayList(4)
                    list.add(
                        AppPermissionDetail(
                            permissionName = perm,
                            shortName = perm.substringAfterLast('.'),
                            category = category,
                            isGranted = grantedFlag
                        )
                    )
                }
                if (list != null && list.isNotEmpty()) {
                    matches.add(AppPermissionMatch(app, list))
                }
            } catch (_: Throwable) {
                // Skip uninstalled/inaccessible package
            }
        }
        matches.sortByDescending { match -> match.matchingPermissions.count { it.isGranted } }
        matches
    }

    private fun extractPermissionDetails(info: PackageInfo): List<AppPermissionDetail> {
        val requested = info.requestedPermissions ?: return emptyList()
        val requestedFlags = info.requestedPermissionsFlags
        val pkg = info.packageName
        return requested.mapIndexedNotNull { idx, perm ->
            if (perm.isNullOrBlank()) return@mapIndexedNotNull null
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
    }

    private fun toManagedAppInfo(
        info: PackageInfo,
        hasBootReceiver: Boolean,
        policy: BackgroundPolicyEntity?,
        isDisabledByPm: Boolean = false
    ): ManagedAppInfo {
        val appInfo = info.applicationInfo
        val pkg = info.packageName
        val label = appInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        val isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isStopped = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_STOPPED) != 0
        val enabledSetting = runCatching { pm.getApplicationEnabledSetting(pkg) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val isDisabledBySetting = enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
            enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
            enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
        val isEnabled = !isDisabledByPm && !isDisabledBySetting && (appInfo?.enabled ?: true)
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

        // Compute scalar permission flags/counts without allocating AppPermissionDetail lists in RAM
        val requested = info.requestedPermissions
        val requestedFlags = info.requestedPermissionsFlags
        val permCount = requested?.size ?: 0
        var grantedCount = 0
        var hasBootPerm = false
        var hasBgPerms = hasBootReceiver
        if (requested != null) {
            for (idx in requested.indices) {
                val perm = requested[idx] ?: continue
                if (requestedFlags != null && idx < requestedFlags.size &&
                    (requestedFlags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                ) {
                    grantedCount++
                }
                if (!hasBootPerm && perm.contains("RECEIVE_BOOT_COMPLETED")) {
                    hasBootPerm = true
                    hasBgPerms = true
                } else if (!hasBgPerms && (
                        perm.contains("FOREGROUND_SERVICE") ||
                            perm.contains("WAKE_LOCK") ||
                            perm.contains("SCHEDULE_EXACT_ALARM") ||
                            perm.contains("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS")
                        )
                ) {
                    hasBgPerms = true
                }
            }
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
            permissionCount = permCount,
            grantedPermissionCount = grantedCount,
            sha256Signature = "",
            permissions = emptyList(),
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

        // 1. Privileged mode (Shizuku or Root): read real running APKs & RAM via toybox-safe `ps`
        //    (Note: Android toybox ps does NOT support `PCPU` on many devices — use PID,USER,RSS,STAT,NAME)
        if (mode == PrivilegeMode.SHIZUKU_GRANTED || mode == PrivilegeMode.ROOT) {
            val psParsed = loadProcessesViaPrivilegedPs(appsByPackage, restrictedPackages)
            if (psParsed.isNotEmpty()) {
                return@withContext psParsed
            }
            // Secondary privileged fallback: parse `dumpsys meminfo` Total PSS by process
            val meminfoParsed = loadProcessesViaDumpsysMeminfo(appsByPackage, restrictedPackages)
            if (meminfoParsed.isNotEmpty()) {
                return@withContext meminfoParsed
            }
        }

        // 2. Standard Android mode: combine ActivityManager runningAppProcesses + UsageStats (when granted)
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
            val pssKb = memInfos?.getOrNull(idx)?.totalPss?.toLong()?.coerceAtLeast(0L) ?: 0L
            val state = when (proc.importance) {
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "Foreground"
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "FG Service"
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "Visible"
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "BG Service"
                ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> "Cached"
                else -> "Background"
            }
            val existing = results[pkg]
            if (existing != null) {
                results[pkg] = existing.copy(rssKb = existing.rssKb + pssKb)
            } else {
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
                        if (app != null && !app.isStopped) {
                            results[pkg] = ProcessItem(
                                pid = (app.uid % 32768).coerceAtLeast(100),
                                processName = pkg,
                                packageName = pkg,
                                appLabel = app.appLabel,
                                user = "uid:${app.uid}",
                                rssKb = 0L,
                                cpuPercent = 0f,
                                stateLabel = "Recent",
                                isSystem = app.isSystemApp,
                                isLinuxRawProcess = false,
                                isBackgroundRestricted = restrictedPackages.contains(pkg)
                            )
                        }
                    }
                }
        }

        // Only surface non-stopped active packages if Standard Mode sees almost nothing (Android 8+ sandbox)
        if (results.size <= 3) {
            appsByPackage.values
                .filter { !it.isStopped && !results.containsKey(it.packageName) }
                .sortedWith(compareBy<ManagedAppInfo> { it.isSystemApp }.thenByDescending { it.hasBackgroundPermissions })
                .take(25)
                .forEach { app ->
                    results[app.packageName] = ProcessItem(
                        pid = (app.uid % 30000).coerceAtLeast(100),
                        processName = app.packageName,
                        packageName = app.packageName,
                        appLabel = app.appLabel,
                        user = if (app.isSystemApp) "system" else "user",
                        rssKb = 0L,
                        cpuPercent = 0f,
                        stateLabel = if (app.hasBootAutoStart) "Auto-Start" else "Active",
                        isSystem = app.isSystemApp,
                        isLinuxRawProcess = false,
                        isBackgroundRestricted = restrictedPackages.contains(app.packageName)
                    )
                }
        }

        results.values.sortedWith(
            compareByDescending<ProcessItem> { it.stateLabel == "Foreground" || it.stateLabel == "FG Service" }
                .thenByDescending { it.rssKb }
                .thenBy { it.appLabel.lowercase() }
        )
    }

    private fun loadProcessesViaPrivilegedPs(
        appsByPackage: Map<String, ManagedAppInfo>,
        restrictedPackages: Set<String>
    ): List<ProcessItem> {
        val psCmd = "ps -A -o PID,USER,RSS,STAT,NAME 2>/dev/null || ps -A -o PID,USER,RSS,S,ARGS 2>/dev/null || ps -e -o PID,USER,RSS,S,NAME 2>/dev/null"
        val (ok, output) = privilegeExecutor.runPrivilegedCommand(psCmd)
        if (!ok || output.isBlank()) return emptyList()

        data class RawProc(
            val pid: Int,
            val user: String,
            val rssKb: Long,
            val stat: String,
            val name: String,
            val pkg: String,
            val app: ManagedAppInfo?
        )

        val rawList = output.lineSequence().mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("PID")) return@mapNotNull null
            val cols = trimmed.split(WHITESPACE_REGEX, limit = 5)
            if (cols.size < 5) return@mapNotNull null
            val pid = cols[0].toIntOrNull() ?: return@mapNotNull null
            val user = cols[1]
            val rss = cols[2].toLongOrNull() ?: 0L
            val stat = cols[3]
            val name = cols[4].substringBefore(' ')
            if (name.startsWith("[") && rss == 0L) return@mapNotNull null // skip kernel threads

            val pkg = name.substringBefore(':')
            val matchedApp = appsByPackage[pkg]
            RawProc(pid, user, rss, stat, name, pkg, matchedApp)
        }.toList()

        if (rawList.isEmpty()) return emptyList()

        // Aggregate sub-processes belonging to the same Android APK so each running app shows its true total RAM
        val appGroups = linkedMapOf<String, MutableList<RawProc>>()
        val linuxProcesses = mutableListOf<ProcessItem>()

        for (raw in rawList) {
            val isAndroidApp = raw.app != null ||
                (raw.pkg.contains(".") && !raw.pkg.startsWith("/") && !raw.pkg.startsWith("[") &&
                    (raw.user.startsWith("u0_a") || raw.user.startsWith("u") || raw.user == "system"))
            if (isAndroidApp) {
                val key = raw.app?.packageName ?: raw.pkg
                appGroups.getOrPut(key) { mutableListOf() }.add(raw)
            } else if (raw.rssKb > 0L) {
                // Skip temporary shell commands spawned by Quell itself
                if (raw.name == "sh" || raw.name == "ps" || raw.name == "su") continue
                linuxProcesses += ProcessItem(
                    pid = raw.pid,
                    processName = raw.name,
                    packageName = raw.pkg,
                    appLabel = raw.name,
                    user = raw.user,
                    rssKb = raw.rssKb,
                    cpuPercent = 0f,
                    stateLabel = decodeLinuxState(raw.stat),
                    isSystem = true,
                    isLinuxRawProcess = true,
                    isBackgroundRestricted = restrictedPackages.contains(raw.pkg)
                )
            }
        }

        val appProcesses = appGroups.map { (pkg, group) ->
            val primary = group.firstOrNull { it.name == pkg } ?: group.maxBy { it.rssKb }
            val totalRssKb = group.sumOf { it.rssKb }
            val anyRunning = group.any { it.stat.startsWith("R") }
            val app = primary.app
            val pmAppInfo = if (app == null) runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() else null
            val resolvedLabel = app?.appLabel
                ?: pmAppInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
                ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            val isSystemApp = app?.isSystemApp
                ?: pmAppInfo?.let { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
                ?: !primary.user.startsWith("u0_a")
            val procLabel = if (group.size > 1) "$pkg (+${group.size - 1} proc)" else primary.name
            ProcessItem(
                pid = primary.pid,
                processName = procLabel,
                packageName = pkg,
                appLabel = resolvedLabel,
                user = primary.user,
                rssKb = totalRssKb,
                cpuPercent = 0f,
                stateLabel = if (anyRunning) "Running" else "Active",
                isSystem = isSystemApp,
                isLinuxRawProcess = false,
                isBackgroundRestricted = restrictedPackages.contains(pkg)
            )
        }

        // Keep top 40 native Linux processes by RSS so Quell's own heap stays lean
        val topLinux = linuxProcesses.sortedByDescending { it.rssKb }.take(40)
        return (appProcesses + topLinux).sortedWith(
            compareBy<ProcessItem> { it.isLinuxRawProcess }
                .thenByDescending { it.rssKb }
                .thenBy { it.appLabel.lowercase() }
        )
    }

    private fun loadProcessesViaDumpsysMeminfo(
        appsByPackage: Map<String, ManagedAppInfo>,
        restrictedPackages: Set<String>
    ): List<ProcessItem> {
        val (ok, output) = privilegeExecutor.runPrivilegedCommand("dumpsys meminfo")
        if (!ok || output.isBlank()) return emptyList()

        val grouped = linkedMapOf<String, ProcessItem>()
        var inSection = false

        for (line in output.lineSequence()) {
            if (line.contains("Total PSS by process:")) {
                inSection = true
                continue
            }
            if (inSection && line.contains("Total PSS by OOM adjustment:")) {
                break
            }
            if (!inSection) continue

            val match = MEMINFO_LINE_REGEX.find(line) ?: continue
            val pssKb = match.groupValues[1].replace(",", "").toLongOrNull() ?: 0L
            val procName = match.groupValues[2]
            val pid = match.groupValues[3].toIntOrNull() ?: continue
            val detail = match.groupValues.getOrNull(4).orEmpty()

            val pkg = procName.substringBefore(':')
            val app = appsByPackage[pkg]
            val key = app?.packageName ?: "$pid:$procName"
            val existing = grouped[key]
            if (existing != null) {
                grouped[key] = existing.copy(rssKb = existing.rssKb + pssKb)
            } else {
                grouped[key] = ProcessItem(
                    pid = pid,
                    processName = procName,
                    packageName = app?.packageName ?: pkg,
                    appLabel = app?.appLabel ?: procName,
                    user = if (app == null || app.isSystemApp) "system" else "user",
                    rssKb = pssKb,
                    cpuPercent = 0f,
                    stateLabel = if (detail.contains("activities")) "Foreground" else "Active",
                    isSystem = app?.isSystemApp ?: true,
                    isLinuxRawProcess = app == null,
                    isBackgroundRestricted = restrictedPackages.contains(pkg)
                )
            }
        }

        return grouped.values.sortedWith(
            compareBy<ProcessItem> { it.isLinuxRawProcess }
                .thenByDescending { it.rssKb }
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
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val MEMINFO_LINE_REGEX = Regex("""^\s*([\d,]+)K:\s+(\S+)\s+\(pid\s+(\d+)(?:\s*/\s*([^)]+))?\)""")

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
