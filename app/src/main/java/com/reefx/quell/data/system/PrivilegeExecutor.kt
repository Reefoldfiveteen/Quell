package com.reefx.quell.data.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.reefx.quell.UnfreezeLaunchActivity

class PrivilegeExecutor(private val context: Context) {

    private val semiFreezePrefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_SEMI_FREEZE, Context.MODE_PRIVATE)
    }

    private val deepFreezePrefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_DEEP_FREEZE, Context.MODE_PRIVATE)
    }

    @Volatile
    private var cachedMode: PrivilegeMode? = null

    @Volatile
    private var rootGranted: Boolean = false

    suspend fun detectPrivilegeMode(
        forceRefresh: Boolean = false,
        probeRoot: Boolean = false
    ): PrivilegeMode = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedMode != null) return@withContext cachedMode!!

        val shizukuStatus = ShizukuBridge.refreshStatus()
        if (shizukuStatus == ShizukuStatus.GRANTED) {
            cachedMode = PrivilegeMode.SHIZUKU_GRANTED
            return@withContext PrivilegeMode.SHIZUKU_GRANTED
        }

        if (probeRoot || rootGranted) {
            rootGranted = checkRootAvailable()
        }

        val mode = when {
            rootGranted -> PrivilegeMode.ROOT
            shizukuStatus == ShizukuStatus.NEED_PERMISSION ||
                shizukuStatus == ShizukuStatus.NOT_RUNNING -> PrivilegeMode.SHIZUKU_INSTALLED
            else -> PrivilegeMode.STANDARD
        }
        cachedMode = mode
        mode
    }

    fun isSuBinaryPresent(): Boolean {
        val suPaths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
            "/system/app/Superuser.apk"
        )
        return suPaths.any { File(it).exists() }
    }

    /**
     * Explicitly invokes `su -c id` to trigger the device's Superuser/Magisk/KernelSU prompt.
     */
    suspend fun requestRootAccess(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val (ok, output) = runRootCommand("id")
        rootGranted = ok
        cachedMode = null
        detectPrivilegeMode(forceRefresh = true, probeRoot = false)
        ok to output
    }

    private fun checkRootAvailable(): Boolean {
        if (!isSuBinaryPresent()) return false
        return runRootCommand("id").first
    }

    fun runRootCommand(command: String, timeoutMs: Long = 8_000L): Pair<Boolean, String> {
        var process: Process? = null
        return try {
            process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val proc = process
            val outputBuilder = StringBuilder()
            val outThread = Thread {
                runCatching {
                    proc.inputStream.bufferedReader().use { reader ->
                        outputBuilder.append(reader.readText())
                    }
                }
            }.apply { isDaemon = true; start() }

            var exitCode = -1
            val waitThread = Thread {
                runCatching { exitCode = proc.waitFor() }
            }.apply { isDaemon = true; start() }

            waitThread.join(timeoutMs)
            if (waitThread.isAlive) {
                runCatching { proc.destroyForcibly() }
                waitThread.interrupt()
                return false to "Timeout"
            }
            outThread.join(1_000L)
            (exitCode == 0) to outputBuilder.toString().trim()
        } catch (e: Throwable) {
            false to (e.message ?: "Root tidak tersedia")
        } finally {
            runCatching { process?.destroy() }
        }
    }

    /**
     * Executes a shell command via Shizuku (preferred if granted) or Root (`su`).
     */
    fun runPrivilegedCommand(command: String): Pair<Boolean, String> {
        if (ShizukuBridge.isGranted()) {
            val res = ShizukuBridge.runCommand(command)
            if (res.first) return res
            // Fall through to root if root is also available
            if (rootGranted) return runRootCommand(command)
            return res
        }
        if (rootGranted) {
            return runRootCommand(command)
        }
        return false to "Shizuku/Root belum aktif"
    }

    fun hasActivePrivilege(): Boolean = ShizukuBridge.isGranted() || rootGranted

    private fun activeEngineLabel(): String = when {
        ShizukuBridge.isGranted() -> "Shizuku"
        rootGranted -> "Root"
        else -> "Standar"
    }

    private fun getPackageUidOrNull(packageName: String): Int? {
        return runCatching {
            val ai = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(packageName, 0)
            }
            ai.uid
        }.getOrNull()
    }

    /**
     * Discovers background wake-up components (all BroadcastReceivers, all Services, and exported/init
     * ContentProviders) for Semi-Freeze mode. Never touches any Activity so the app's launcher icon
     * remains completely normal and launchable whenever the user explicitly opens it.
     */
    fun discoverBackgroundWakeupComponents(packageName: String): List<String> {
        val pm = context.packageManager
        val flags = PackageManager.GET_RECEIVERS or
            PackageManager.GET_SERVICES or
            PackageManager.GET_PROVIDERS or
            PackageManager.MATCH_DISABLED_COMPONENTS
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull() ?: return emptyList()

        val targets = LinkedHashSet<String>()
        pkgInfo.receivers?.forEach { receiver ->
            val name = receiver.name
            if (!name.isNullOrBlank() && SAFE_COMPONENT_REGEX.matches(name)) {
                targets.add(name)
            }
        }
        pkgInfo.services?.forEach { service ->
            val name = service.name
            if (!name.isNullOrBlank() && SAFE_COMPONENT_REGEX.matches(name)) {
                targets.add(name)
            }
        }
        pkgInfo.providers?.forEach { provider ->
            val name = provider.name ?: return@forEach
            if (!SAFE_COMPONENT_REGEX.matches(name)) return@forEach
            val lower = name.lowercase()
            val isWakeupProvider = provider.exported || BG_PROVIDER_KEYWORDS.any { lower.contains(it) }
            if (isWakeupProvider) {
                targets.add(name)
            }
        }
        return targets.toList()
    }

    fun getSemiFrozenComponentCount(packageName: String): Int {
        return semiFreezePrefs.getStringSet(packageName, null)?.size ?: 0
    }

    private fun saveSemiFrozenComponents(packageName: String, components: Collection<String>) {
        if (components.isEmpty()) {
            semiFreezePrefs.edit().remove(packageName).apply()
        } else {
            semiFreezePrefs.edit().putStringSet(packageName, HashSet(components)).apply()
        }
    }

    private fun getSavedSemiFrozenComponents(packageName: String): Set<String> {
        return semiFreezePrefs.getStringSet(packageName, null)?.toSet() ?: emptySet()
    }

    /**
     * Disables background Receivers/Services/Providers using single-quoted component names so
     * inner classes containing `$` (e.g., WorkManager ConstraintProxy$...) are never mangled by sh.
     * Probes the first component to detect whether Android 11+ shell UID 2000 blocks component-level
     * `pm disable` (SecurityException); returns -1 when shell component disabling is blocked by OS.
     */
    private fun applySemiFreezeComponentLock(packageName: String): Int {
        val components = discoverBackgroundWakeupComponents(packageName)
        if (components.isEmpty()) return 0

        // Probe first component so we don't waste shell calls if Android blocks shell UID 2000 component disable
        val firstFull = "$packageName/${components.first()}"
        val (probeOk, probeOut) = runPrivilegedCommand("pm disable --user 0 '$firstFull' 2>&1")
        if (!probeOk && probeOut.contains("SecurityException", ignoreCase = true)) {
            return -1
        }

        val remaining = components.drop(1)
        remaining.chunked(18).forEach { chunk ->
            val cmd = chunk.joinToString(" ; ") { comp ->
                val full = "$packageName/$comp"
                "(pm disable --user 0 '$full' >/dev/null 2>&1 || pm disable '$full' >/dev/null 2>&1 || true)"
            }
            runPrivilegedCommand(cmd)
        }
        saveSemiFrozenComponents(packageName, components)
        return components.size
    }

    private fun restoreSemiFreezeComponentLock(packageName: String) {
        val saved = getSavedSemiFrozenComponents(packageName)
        val targets = if (saved.isNotEmpty()) saved.toList() else discoverBackgroundWakeupComponents(packageName)
        if (targets.isNotEmpty()) {
            targets.chunked(18).forEach { chunk ->
                val cmd = chunk.joinToString(" ; ") { comp ->
                    val full = "$packageName/$comp"
                    "(pm default-state --user 0 '$full' >/dev/null 2>&1 || pm enable --user 0 '$full' >/dev/null 2>&1 || pm enable '$full' >/dev/null 2>&1 || true)"
                }
                runPrivilegedCommand(cmd)
            }
        }
        semiFreezePrefs.edit().remove(packageName).apply()
    }

    suspend fun restoreSemiFreezeForPackages(packages: List<String>) = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        if (!hasActivePrivilege()) return@withContext
        packages.distinct().forEach { pkg ->
            if (getSavedSemiFrozenComponents(pkg).isNotEmpty()) {
                restoreSemiFreezeComponentLock(pkg)
            }
        }
    }

    // ---- True Deep Freeze (pm disable-user) + Home Screen Launch Shortcut ----

    fun getDeepFrozenPackages(): Set<String> {
        return deepFreezePrefs.getStringSet(KEY_DEEP_FREEZE_SET, null)?.toSet() ?: emptySet()
    }

    fun isMarkedDeepFreeze(packageName: String): Boolean {
        return getDeepFrozenPackages().contains(packageName)
    }

    fun setMarkedDeepFreeze(packageName: String, enabled: Boolean) {
        val next = getDeepFrozenPackages().toMutableSet()
        if (enabled) next.add(packageName) else next.remove(packageName)
        deepFreezePrefs.edit().putStringSet(KEY_DEEP_FREEZE_SET, HashSet(next)).commit()
    }

    /**
     * Deep-freezes an app at OS package level (`am force-stop` + `pm disable-user --user 0`)
     * so NO background service, FCM push, alarm, job, or other app can ever wake it up (0% RAM/CPU).
     * Works 100% on both Shizuku (UID 2000) and Root.
     */
    suspend fun setDeepFreeze(packageName: String, freeze: Boolean): ExecutionResult = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        if (freeze && packageName == context.packageName) {
            return@withContext ExecutionResult(
                success = false,
                title = "Dilindungi",
                message = "Quell tidak dapat membekukan dirinya sendiri.",
                targetPackage = packageName
            )
        }
        val adbCmd = if (freeze) {
            "am force-stop --user 0 $packageName && pm disable-user --user 0 $packageName"
        } else {
            "pm enable --user 0 $packageName"
        }
        if (!hasActivePrivilege()) {
            return@withContext ExecutionResult(
                success = false,
                title = "Perlu Shizuku atau Root",
                message = "Mode Beku Total (Deep Freeze) memerlukan Shizuku atau Root.",
                adbCommand = adbCmd,
                needsSystemSettingsFallback = true,
                targetPackage = packageName
            )
        }
        val engine = activeEngineLabel()
        val execCmd = if (freeze) {
            "(am force-stop --user 0 $packageName 2>/dev/null || am force-stop $packageName 2>/dev/null || true) ; " +
                "(pm disable-user --user 0 $packageName || pm disable-user $packageName)"
        } else {
            "(pm enable --user 0 $packageName || pm enable $packageName)"
        }
        val (ok, out) = runPrivilegedCommand(execCmd)
        if (ok) {
            setMarkedDeepFreeze(packageName, freeze)
        }
        ExecutionResult(
            success = ok,
            title = if (ok) {
                if (freeze) "Beku Total Aktif ($engine)" else "Beku Total Dimatikan ($engine)"
            } else "Gagal ($engine)",
            message = if (ok) {
                if (freeze) {
                    "$packageName dibekukan total (0% BG/RAM). Buka lewat tombol Buka atau Ikon Pintasan Beranda."
                } else {
                    "$packageName dicairkan kembali ke status normal."
                }
            } else {
                out.ifBlank { "Gagal mengubah status Beku Total untuk $packageName." }
            },
            adbCommand = adbCmd,
            targetPackage = packageName
        )
    }

    /**
     * Instantly re-enables a Deep-Frozen package via Shizuku/Root and launches its main activity.
     * Keeps it registered in `deepFreezePrefs` so it auto-refreezes on Screen Off or next BG Sweep.
     */
    suspend fun unfreezeAndLaunchApp(packageName: String): Boolean = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        val isDisabled = runCatching {
            val ai = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(packageName, PackageManager.MATCH_DISABLED_COMPONENTS)
            }
            !ai.enabled
        }.getOrDefault(true)

        if (isDisabled && hasActivePrivilege()) {
            runPrivilegedCommand("(pm enable --user 0 $packageName >/dev/null 2>&1 || pm enable $packageName >/dev/null 2>&1 || true)")
            // Brief settle for PackageManager to register launcher activity
            runCatching { Thread.sleep(160L) }
        }
        launchApp(packageName)
    }

    /**
     * Re-freezes any Deep-Frozen packages that were temporarily unfrozen by the user when launched,
     * skipping the currently open foreground app while screen is ON.
     */
    suspend fun reFreezeDeepFrozenPackages(skipPackage: String? = null): Int = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        if (!hasActivePrivilege()) return@withContext 0
        val targets = getDeepFrozenPackages()
            .filter { it.isNotBlank() && it != context.packageName && it != skipPackage }
            .distinct()
        if (targets.isEmpty()) return@withContext 0
        targets.chunked(12).forEach { chunk ->
            val cmd = chunk.joinToString(" ; ") { pkg ->
                "(am force-stop --user 0 $pkg 2>/dev/null || am force-stop $pkg 2>/dev/null || true) ; " +
                    "(pm disable-user --user 0 $pkg >/dev/null 2>&1 || pm disable-user $pkg >/dev/null 2>&1 || true)"
            }
            runPrivilegedCommand(cmd)
        }
        targets.size
    }

    /**
     * Pins a Home Screen launcher shortcut icon (matching the app's exact icon & label) that opens
     * via `UnfreezeLaunchActivity`: tapping it instantly unfreezes and launches the app!
     */
    fun pinUnfreezeShortcutToHome(packageName: String, appLabel: String): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        return runCatching {
            val pm = context.packageManager
            val drawable = runCatching { pm.getApplicationIcon(packageName) }.getOrNull()
            val iconCompat = if (drawable != null) {
                val sizePx = 128
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, sizePx, sizePx)
                drawable.draw(canvas)
                IconCompat.createWithBitmap(bmp)
            } else {
                IconCompat.createWithResource(context, com.reefx.quell.R.drawable.ic_quell_logo)
            }

            val launchIntent = Intent(context, UnfreezeLaunchActivity::class.java).apply {
                action = UnfreezeLaunchActivity.ACTION_UNFREEZE_LAUNCH
                putExtra(UnfreezeLaunchActivity.EXTRA_TARGET_PACKAGE, packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }

            val shortcutInfo = ShortcutInfoCompat.Builder(context, "quell_launch_$packageName")
                .setShortLabel(appLabel.ifBlank { packageName })
                .setLongLabel(appLabel.ifBlank { packageName })
                .setIcon(iconCompat)
                .setIntent(launchIntent)
                .build()

            ShortcutManagerCompat.requestPinShortcut(context, shortcutInfo, null)
        }.getOrDefault(false)
    }

    /**
     * Whitelists Quell itself from Android Doze / App Standby so the user-enabled Keep-Alive
     * Guard Service stays alive until explicitly disabled in Dashboard or Settings.
     */
    suspend fun whitelistQuellKeepAlive() = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        if (!hasActivePrivilege()) return@withContext
        val own = context.packageName
        val cmd = listOf(
            "(dumpsys deviceidle whitelist +$own >/dev/null 2>&1 || true)",
            "(cmd appops set --user 0 $own RUN_IN_BACKGROUND allow 2>/dev/null || true)",
            "(cmd appops set --user 0 $own RUN_ANY_IN_BACKGROUND allow 2>/dev/null || true)",
            "(am set-standby-bucket --user 0 $own active 2>/dev/null || true)"
        ).joinToString(" ; ")
        runPrivilegedCommand(cmd)
    }

    /**
     * Generates hardened Android OS-level commands to stop an app from starting or waking up
     * in the background (appops, JobScheduler cancel, strict foreground-service block, Doze removal,
     * background network blacklist, standby bucket, UID idle, Semi-Freeze component lock, and force-stop).
     */
    fun buildDisableBackgroundCommands(
        packageName: String,
        blockBoot: Boolean = true,
        deepSleep: Boolean = true,
        forceStop: Boolean = true,
        strictMode: Boolean = true,
        semiFreeze: Boolean = true
    ): String {
        val uid = getPackageUidOrNull(packageName)
        val lines = mutableListOf(
            "cmd appops set --user 0 $packageName RUN_IN_BACKGROUND ignore",
            "cmd appops set --user 0 $packageName RUN_ANY_IN_BACKGROUND ignore",
            "cmd appops set --user 0 $packageName WAKE_LOCK ignore",
            "cmd appops set --user 0 $packageName SCHEDULE_EXACT_ALARM ignore",
            "cmd appops set --user 0 $packageName USE_EXACT_ALARM ignore",
            "cmd jobscheduler cancel --user 0 $packageName",
            "dumpsys deviceidle whitelist -$packageName"
        )
        if (uid != null && uid > 10_000) {
            lines += "cmd netpolicy add restrict-background-blacklist $uid"
        }
        if (strictMode) {
            lines += "cmd appops set --user 0 $packageName START_FOREGROUND ignore"
        }
        if (blockBoot) {
            lines += "cmd appops set --user 0 $packageName BOOT_COMPLETED ignore"
            lines += "cmd appops set --user 0 $packageName AUTO_START ignore"
        }
        if (deepSleep) {
            lines += "am set-standby-bucket --user 0 $packageName restricted"
            lines += "am set-inactive --user 0 $packageName true"
            lines += "am make-uid-idle --user 0 $packageName"
        }
        if (semiFreeze) {
            val comps = discoverBackgroundWakeupComponents(packageName)
            comps.take(12).forEach { comp ->
                lines += "pm disable-user --user 0 $packageName/$comp"
            }
            if (comps.size > 12) {
                lines += "# ... +${comps.size - 12} background wake-up components locked in Semi-Freeze"
            }
        }
        if (forceStop) {
            lines += "am force-stop --user 0 $packageName"
        }
        return lines.joinToString("\n")
    }

    /**
     * Builds a resilient POSIX shell command for privileged execution where optional/OEM-specific
     * ops never abort execution or mask exit codes of the core restriction commands.
     */
    private fun buildExecutableDisableShell(
        packageName: String,
        blockBoot: Boolean,
        deepSleep: Boolean,
        forceStop: Boolean,
        strictMode: Boolean = true
    ): String {
        val uid = getPackageUidOrNull(packageName)
        val parts = mutableListOf(
            "(cmd appops set --user 0 $packageName RUN_IN_BACKGROUND deny 2>/dev/null || cmd appops set --user 0 $packageName RUN_IN_BACKGROUND ignore 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName RUN_ANY_IN_BACKGROUND deny 2>/dev/null || cmd appops set --user 0 $packageName RUN_ANY_IN_BACKGROUND ignore 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName WAKE_LOCK ignore 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName SCHEDULE_EXACT_ALARM deny 2>/dev/null || cmd appops set --user 0 $packageName SCHEDULE_EXACT_ALARM ignore 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName USE_EXACT_ALARM deny 2>/dev/null || cmd appops set --user 0 $packageName USE_EXACT_ALARM ignore 2>/dev/null || true)",
            "(cmd jobscheduler cancel --user 0 $packageName >/dev/null 2>&1 || cmd jobscheduler cancel $packageName >/dev/null 2>&1 || true)",
            "(dumpsys deviceidle whitelist -$packageName >/dev/null 2>&1 || true)",
            "(cmd deviceidle tempwhitelist -r $packageName >/dev/null 2>&1 || true)"
        )
        if (uid != null && uid > 10_000) {
            parts += "(cmd netpolicy add restrict-background-blacklist $uid >/dev/null 2>&1 || true)"
        }
        if (strictMode) {
            parts += "(cmd appops set --user 0 $packageName START_FOREGROUND deny 2>/dev/null || cmd appops set --user 0 $packageName START_FOREGROUND ignore 2>/dev/null || true)"
        }
        if (blockBoot) {
            parts += "(cmd appops set --user 0 $packageName BOOT_COMPLETED deny 2>/dev/null || cmd appops set --user 0 $packageName BOOT_COMPLETED ignore 2>/dev/null || true)"
            parts += "(cmd appops set --user 0 $packageName AUTO_START deny 2>/dev/null || cmd appops set --user 0 $packageName AUTO_START ignore 2>/dev/null || true)"
        }
        if (deepSleep) {
            parts += "(am set-standby-bucket --user 0 $packageName never 2>/dev/null || am set-standby-bucket --user 0 $packageName restricted 2>/dev/null || am set-standby-bucket $packageName rare 2>/dev/null || true)"
            parts += "(am set-inactive --user 0 $packageName true 2>/dev/null || true)"
            parts += "(am make-uid-idle --user 0 $packageName 2>/dev/null || true)"
        }
        if (forceStop) {
            parts += "(am force-stop --user 0 $packageName 2>/dev/null || am force-stop $packageName)"
        }
        return parts.joinToString(" ; ")
    }

    fun buildEnableBackgroundCommands(packageName: String): String {
        val uid = getPackageUidOrNull(packageName)
        val lines = mutableListOf(
            "cmd appops set --user 0 $packageName RUN_IN_BACKGROUND allow",
            "cmd appops set --user 0 $packageName RUN_ANY_IN_BACKGROUND allow",
            "cmd appops set --user 0 $packageName START_FOREGROUND allow",
            "cmd appops set --user 0 $packageName WAKE_LOCK allow",
            "cmd appops set --user 0 $packageName SCHEDULE_EXACT_ALARM default",
            "cmd appops set --user 0 $packageName USE_EXACT_ALARM default",
            "cmd appops set --user 0 $packageName BOOT_COMPLETED allow",
            "cmd appops set --user 0 $packageName AUTO_START allow",
            "am set-standby-bucket --user 0 $packageName active",
            "am set-inactive --user 0 $packageName false"
        )
        if (uid != null && uid > 10_000) {
            lines += "cmd netpolicy remove restrict-background-blacklist $uid"
        }
        return lines.joinToString("\n")
    }

    private fun buildExecutableEnableShell(packageName: String): String {
        val uid = getPackageUidOrNull(packageName)
        val parts = mutableListOf(
            "(cmd appops set --user 0 $packageName RUN_IN_BACKGROUND allow 2>/dev/null || cmd appops set $packageName RUN_IN_BACKGROUND allow 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName RUN_ANY_IN_BACKGROUND allow 2>/dev/null || cmd appops set $packageName RUN_ANY_IN_BACKGROUND allow 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName START_FOREGROUND allow 2>/dev/null || cmd appops set $packageName START_FOREGROUND allow 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName WAKE_LOCK allow 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName SCHEDULE_EXACT_ALARM default 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName USE_EXACT_ALARM default 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName BOOT_COMPLETED allow 2>/dev/null || true)",
            "(cmd appops set --user 0 $packageName AUTO_START allow 2>/dev/null || true)",
            "(am set-standby-bucket --user 0 $packageName active 2>/dev/null || am set-standby-bucket $packageName active 2>/dev/null || true)",
            "(am set-inactive --user 0 $packageName false 2>/dev/null || true)"
        )
        if (uid != null && uid > 10_000) {
            parts += "(cmd netpolicy remove restrict-background-blacklist $uid >/dev/null 2>&1 || true)"
        }
        return parts.joinToString(" ; ")
    }

    fun buildBatchBackgroundGuardScript(
        packages: List<String>,
        strictMode: Boolean = true,
        semiFreeze: Boolean = true
    ): String {
        if (packages.isEmpty()) return "# Belum ada aplikasi dalam daftar Background Guard"
        val header = "#!/system/bin/sh\n# Quell — Batch Semi-Freeze & Disable Background Auto-Start\n# Jalankan via ADB Shell (adb shell) atau Shizuku/Root\n"
        val body = packages.joinToString("\n\n") { pkg ->
            "# $pkg\n" + buildDisableBackgroundCommands(pkg, strictMode = strictMode, semiFreeze = semiFreeze)
        }
        return "$header\n$body"
    }

    suspend fun applyBackgroundRestriction(
        packageName: String,
        restrict: Boolean,
        blockBoot: Boolean,
        deepSleep: Boolean,
        forceStop: Boolean,
        strictMode: Boolean = true,
        semiFreeze: Boolean = true
    ): ExecutionResult = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        if (restrict && packageName == context.packageName) {
            return@withContext ExecutionResult(
                success = false,
                title = "Dilindungi",
                message = "Quell tidak dapat membatasi dirinya sendiri.",
                targetPackage = packageName
            )
        }
        val displayCommands = if (restrict) {
            buildDisableBackgroundCommands(packageName, blockBoot, deepSleep, forceStop, strictMode, semiFreeze)
        } else {
            buildEnableBackgroundCommands(packageName)
        }

        if (hasActivePrivilege()) {
            val engine = activeEngineLabel()
            if (restrict) {
                var lockedCount = 0
                if (semiFreeze) {
                    lockedCount = applySemiFreezeComponentLock(packageName)
                }
                val execShell = buildExecutableDisableShell(packageName, blockBoot, deepSleep, forceStop, strictMode)
                val (ok, output) = runPrivilegedCommand(execShell)
                if (ok) {
                    val semiFreezeSuffix = when {
                        semiFreeze && lockedCount > 0 ->
                            " + Semi-Freeze ($lockedCount komponen latar belakang dikunci, ikon tetap normal)"
                        semiFreeze && lockedCount == -1 ->
                            " (Android membatasi kunci komponen pada Shizuku non-root — gunakan tombol Beku Total + Ikon Beranda agar 100% mati)"
                        else -> ""
                    }
                    return@withContext ExecutionResult(
                        success = true,
                        title = if (semiFreeze && lockedCount > 0) "Semi-Freeze BG Aktif ($engine)" else "BG Guard Aktif ($engine)",
                        message = "AppOps Deny, Standby Never, NetPolicy & Force-Stop$semiFreezeSuffix diterapkan untuk $packageName via $engine.",
                        adbCommand = displayCommands,
                        targetPackage = packageName
                    )
                } else {
                    return@withContext ExecutionResult(
                        success = false,
                        title = "Gagal Eksekusi $engine",
                        message = output.ifBlank { "Perintah ditolak. Anda bisa salin perintah ADB." },
                        adbCommand = displayCommands,
                        needsSystemSettingsFallback = true,
                        targetPackage = packageName
                    )
                }
            } else {
                restoreSemiFreezeComponentLock(packageName)
                val execShell = buildExecutableEnableShell(packageName)
                val (ok, output) = runPrivilegedCommand(execShell)
                if (ok) {
                    return@withContext ExecutionResult(
                        success = true,
                        title = "Background Dipulihkan ($engine)",
                        message = "Komponen Semi-Freeze, AppOps & izin latar belakang dipulihkan untuk $packageName via $engine.",
                        adbCommand = displayCommands,
                        targetPackage = packageName
                    )
                } else {
                    return@withContext ExecutionResult(
                        success = false,
                        title = "Gagal Eksekusi $engine",
                        message = output.ifBlank { "Perintah ditolak. Anda bisa salin perintah ADB." },
                        adbCommand = displayCommands,
                        needsSystemSettingsFallback = true,
                        targetPackage = packageName
                    )
                }
            }
        }

        // Standard mode: immediately terminate background processes we can reach
        if (restrict && forceStop) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                am.killBackgroundProcesses(packageName)
            }
        }

        ExecutionResult(
            success = true,
            title = if (restrict) "Aturan Background Guard Disimpan" else "Aturan Background Guard Dihapus",
            message = if (restrict) {
                "Proses latar belakang dibersihkan & aturan disimpan. Aktifkan Shizuku/Root atau gunakan Baterai → Terbatas / ADB untuk Semi-Freeze & blokir permanen tingkat OS."
            } else {
                "Aplikasi dihapus dari daftar pembatasan Background Guard."
            },
            adbCommand = displayCommands,
            needsSystemSettingsFallback = restrict,
            targetPackage = packageName
        )
    }

    /**
     * Enforces BG Guard + Semi-Freeze rules and force-stops a list of packages in fast privileged shell calls.
     * Only locks components that haven't been locked yet so repeat sweeps stay ultra-lightweight (~20ms).
     * Returns the number of packages swept.
     */
    suspend fun batchEnforceBackgroundGuard(
        packages: List<String>,
        forceStop: Boolean = true,
        strictMode: Boolean = true,
        semiFreeze: Boolean = true,
        forceReapplySemiFreeze: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        val safePackages = packages.filter { it.isNotBlank() && it != context.packageName }.distinct()
        if (safePackages.isEmpty()) return@withContext 0

        detectPrivilegeMode()
        if (hasActivePrivilege()) {
            if (semiFreeze) {
                safePackages.forEach { pkg ->
                    if (forceReapplySemiFreeze || getSavedSemiFrozenComponents(pkg).isEmpty()) {
                        applySemiFreezeComponentLock(pkg)
                    }
                }
            }
            // Chunk in batches of 12 packages per shell call so commands stay fast and under argument limits
            safePackages.chunked(12).forEach { chunk ->
                val script = chunk.joinToString(" ; ") { pkg ->
                    buildExecutableDisableShell(
                        packageName = pkg,
                        blockBoot = true,
                        deepSleep = true,
                        forceStop = forceStop,
                        strictMode = strictMode
                    )
                }
                runPrivilegedCommand(script)
            }
            return@withContext safePackages.size
        }

        // Standard fallback
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        safePackages.forEach { pkg ->
            runCatching { am.killBackgroundProcesses(pkg) }
        }
        safePackages.size
    }

    /**
     * Reads the currently focused foreground app package via Shizuku/Root using fast `dumpsys window`
     * with `dumpsys activity activities` fallback so the BG Guard watchdog never kills an app the
     * user is actively using.
     */
    suspend fun getForegroundPackage(): String? = withContext(Dispatchers.IO) {
        if (!hasActivePrivilege()) return@withContext null
        val pkgRegex = Regex("""([a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+)+)/""")
        val (okWin, winOut) = runPrivilegedCommand(
            "dumpsys window 2>/dev/null | grep -m 2 -E 'mCurrentFocus|mFocusedApp'"
        )
        if (okWin && winOut.isNotBlank()) {
            val match = pkgRegex.find(winOut)?.groupValues?.getOrNull(1)
            if (!match.isNullOrBlank()) return@withContext match
        }
        val (okAct, actOut) = runPrivilegedCommand(
            "dumpsys activity activities 2>/dev/null | grep -m 2 -E 'topResumedActivity|mResumedActivity'"
        )
        if (!okAct || actOut.isBlank()) return@withContext null
        pkgRegex.find(actOut)?.groupValues?.getOrNull(1)
    }

    /**
     * Ultra-fast running package name scan (~15ms) used by the persistent BG Guard watchdog
     * so checking for leaking restricted apps consumes virtually zero CPU and RAM.
     */
    suspend fun getRunningPackageNamesFast(): Set<String> = withContext(Dispatchers.IO) {
        if (!hasActivePrivilege()) return@withContext emptySet()
        val (ok, out) = runPrivilegedCommand("ps -A -o NAME 2>/dev/null || ps -A 2>/dev/null")
        if (!ok || out.isBlank()) return@withContext emptySet()
        val result = HashSet<String>(64)
        out.lineSequence().forEach { raw ->
            val token = raw.trim().substringAfterLast(' ')
            if (token.contains('.') && !token.startsWith('[')) {
                result.add(token.substringBefore(':'))
            }
        }
        result
    }

    /**
     * Performs a 1-tap device RAM cleanup: clears cached/background processes via `am kill-all`
     * (when Shizuku/Root is active), enforces BG Guard on restricted packages, and runs
     * `ActivityManager.killBackgroundProcesses` on non-protected user packages.
     * Returns Pair(freedKb, sweptCount).
     */
    suspend fun optimizeDeviceRam(
        restrictedPackages: List<String>,
        otherUserPackages: List<String>,
        strictMode: Boolean = true,
        semiFreeze: Boolean = true
    ): Pair<Long, Int> = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        val beforeAvailKb = readAvailableMemoryKb()
        var sweptCount = 0

        val safeRestricted = restrictedPackages.filter { it.isNotBlank() && it != context.packageName }.distinct()
        if (hasActivePrivilege()) {
            // Reclaim cached & empty background processes system-wide
            runPrivilegedCommand("am kill-all 2>/dev/null || true")
            if (safeRestricted.isNotEmpty()) {
                sweptCount += batchEnforceBackgroundGuard(
                    packages = safeRestricted,
                    forceStop = true,
                    strictMode = strictMode,
                    semiFreeze = semiFreeze
                )
            }
        }

        // Standard API pass on user background packages (excluding Quell itself)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val targets = (safeRestricted + otherUserPackages)
            .asSequence()
            .filter { it.isNotBlank() && it != context.packageName }
            .distinct()
            .toList()
        targets.forEach { pkg ->
            runCatching { am.killBackgroundProcesses(pkg) }
        }
        if (sweptCount == 0) sweptCount = targets.size

        // Brief settle window so Linux kernel reclaims pages into MemAvailable
        runCatching { Thread.sleep(350L) }
        val afterAvailKb = readAvailableMemoryKb()
        val freedKb = (afterAvailKb - beforeAvailKb).coerceAtLeast(0L)
        freedKb to sweptCount
    }

    private fun readAvailableMemoryKb(): Long {
        runCatching {
            File("/proc/meminfo").useLines { lines ->
                for (line in lines) {
                    if (line.startsWith("MemAvailable:")) {
                        val value = line.substringAfter(':').trim().substringBefore(' ').toLongOrNull()
                        if (value != null) return value
                    }
                }
            }
        }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.availMem / 1024L
    }

    suspend fun forceStopApp(packageName: String): ExecutionResult = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        val adbCmd = "am force-stop $packageName"
        if (hasActivePrivilege()) {
            val engine = activeEngineLabel()
            val (ok, out) = runPrivilegedCommand(adbCmd)
            return@withContext ExecutionResult(
                success = ok,
                title = if (ok) "Paksa Berhenti Berhasil ($engine)" else "Gagal Paksa Berhenti",
                message = if (ok) "$packageName dihentikan sepenuhnya via $engine." else out,
                adbCommand = adbCmd,
                targetPackage = packageName
            )
        }
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.killBackgroundProcesses(packageName)
        }
        ExecutionResult(
            success = true,
            title = "Proses Background Dihentikan",
            message = "killBackgroundProcesses dikirim ke $packageName. Aktifkan Shizuku/Root atau buka Info Aplikasi untuk Force Stop penuh.",
            adbCommand = adbCmd,
            needsSystemSettingsFallback = true,
            targetPackage = packageName
        )
    }

    suspend fun killProcessByPid(pid: Int, packageName: String): ExecutionResult = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        val isPackage = packageName.contains(".") && !packageName.startsWith("[") && !packageName.contains(" ")
        if (packageName == context.packageName) {
            return@withContext ExecutionResult(
                success = false,
                title = "Dilindungi",
                message = "Quell tidak dapat menghentikan dirinya sendiri.",
                targetPackage = packageName
            )
        }
        val adbCmd = if (isPackage) "am force-stop $packageName" else "kill -9 $pid"
        if (hasActivePrivilege()) {
            val engine = activeEngineLabel()
            val (ok, out) = if (isPackage) {
                // Use am force-stop for Android packages (works cleanly on Shizuku UID 2000 & Root UID 0
                // and terminates all sub-processes without failing on already-exited PIDs).
                val stopRes = runPrivilegedCommand("am force-stop $packageName")
                if (stopRes.first) stopRes else runPrivilegedCommand("kill -9 $pid")
            } else {
                runPrivilegedCommand("kill -9 $pid")
            }
            return@withContext ExecutionResult(
                success = ok,
                title = if (ok) "Aplikasi Dihentikan ($engine)" else "Gagal Menghentikan ($engine)",
                message = if (ok) {
                    if (isPackage) "$packageName berhasil dihentikan via $engine."
                    else "Proses PID $pid berhasil dihentikan via $engine."
                } else {
                    out.ifBlank { "Tidak dapat menghentikan proses (PID $pid)." }
                },
                adbCommand = adbCmd,
                targetPackage = packageName
            )
        }
        if (isPackage) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                am.killBackgroundProcesses(packageName)
            }
        }
        ExecutionResult(
            success = true,
            title = "Sinyal Hentikan Dikirim",
            message = "Aktifkan Shizuku/Root untuk Force Stop penuh. Proses latar belakang $packageName telah dibersihkan.",
            adbCommand = adbCmd,
            needsSystemSettingsFallback = isPackage,
            targetPackage = packageName
        )
    }

    suspend fun setAppDisabled(packageName: String, disable: Boolean): ExecutionResult = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        if (disable && packageName == context.packageName) {
            return@withContext ExecutionResult(
                success = false,
                title = "Dilindungi",
                message = "Quell tidak dapat membekukan dirinya sendiri.",
                targetPackage = packageName
            )
        }
        val adbCmd = if (disable) "pm disable-user --user 0 $packageName" else "pm enable --user 0 $packageName"
        if (hasActivePrivilege()) {
            val engine = activeEngineLabel()
            val execCmd = if (disable) {
                "pm disable-user --user 0 $packageName"
            } else {
                "pm enable --user 0 $packageName || pm enable $packageName"
            }
            val (ok, out) = runPrivilegedCommand(execCmd)
            return@withContext ExecutionResult(
                success = ok,
                title = if (ok) (if (disable) "Aplikasi Dibekukan ($engine)" else "Aplikasi Dicairkan ($engine)") else "Operasi Gagal",
                message = if (ok) {
                    if (disable) "$packageName berhasil dibekukan via $engine."
                    else "$packageName berhasil dicairkan via $engine."
                } else {
                    out.ifBlank { "Gagal mengubah status paket $packageName." }
                },
                adbCommand = adbCmd,
                targetPackage = packageName
            )
        }
        ExecutionResult(
            success = false,
            title = "Perlu Shizuku atau Root",
            message = "Membekukan atau mencairkan paket secara langsung memerlukan Shizuku/Root atau halaman Info Aplikasi.",
            adbCommand = adbCmd,
            needsSystemSettingsFallback = true,
            targetPackage = packageName
        )
    }

    suspend fun clearAppCacheOrData(packageName: String): ExecutionResult = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        val adbCmd = "pm clear $packageName"
        if (hasActivePrivilege()) {
            val engine = activeEngineLabel()
            val (ok, out) = runPrivilegedCommand(adbCmd)
            return@withContext ExecutionResult(
                success = ok,
                title = if (ok) "Data & Cache Dibersihkan ($engine)" else "Gagal Membersihkan",
                message = if (ok) "Cache & data $packageName dibersihkan via $engine." else out,
                adbCommand = adbCmd,
                targetPackage = packageName
            )
        }
        ExecutionResult(
            success = false,
            title = "Buka Setelan Penyimpanan",
            message = "Android melindungi cache aplikasi lain tanpa Shizuku/Root. Gunakan Info Aplikasi → Penyimpanan atau perintah ADB.",
            adbCommand = adbCmd,
            needsSystemSettingsFallback = true,
            targetPackage = packageName
        )
    }

    suspend fun togglePermission(packageName: String, permissionName: String, grant: Boolean): ExecutionResult =
        withContext(Dispatchers.IO) {
            detectPrivilegeMode()
            val verb = if (grant) "grant" else "revoke"
            val adbCmd = "pm $verb $packageName $permissionName"
            if (hasActivePrivilege()) {
                val engine = activeEngineLabel()
                val (ok, out) = runPrivilegedCommand(adbCmd)
                return@withContext ExecutionResult(
                    success = ok,
                    title = if (ok) (if (grant) "Izin Diberikan ($engine)" else "Izin Dicabut ($engine)") else "Gagal Mengubah Izin",
                    message = if (ok) "$permissionName diperbarui untuk $packageName via $engine." else out,
                    adbCommand = adbCmd,
                    targetPackage = packageName
                )
            }
            ExecutionResult(
                success = false,
                title = "Ubah Izin via Shizuku / Info Aplikasi",
                message = "Aktifkan Shizuku/Root atau buka Info Aplikasi → Izin untuk mengubah $permissionName.",
                adbCommand = adbCmd,
                needsSystemSettingsFallback = true,
                targetPackage = packageName
            )
        }

    suspend fun exportApkToUri(sourceApkPath: String, destinationUri: Uri): ExecutionResult =
        withContext(Dispatchers.IO) {
            try {
                val src = File(sourceApkPath)
                if (!src.exists() || !src.canRead()) {
                    return@withContext ExecutionResult(
                        success = false,
                        title = "APK Tidak Dapat Dibaca",
                        message = "File sumber APK tidak dapat diakses oleh sistem."
                    )
                }
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    FileInputStream(src).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: return@withContext ExecutionResult(
                    success = false,
                    title = "Gagal Membuka Tujuan",
                    message = "Tidak dapat menulis ke lokasi yang dipilih."
                )
                ExecutionResult(
                    success = true,
                    title = "Ekspor APK Berhasil",
                    message = "File APK berhasil dicadangkan ke penyimpanan pilihan Anda."
                )
            } catch (e: Throwable) {
                ExecutionResult(
                    success = false,
                    title = "Ekspor APK Gagal",
                    message = e.message ?: "Terjadi kesalahan saat menyalin APK."
                )
            }
        }

    suspend fun prepareShareApkIntent(appLabel: String, sourceApkPath: String): Intent? =
        withContext(Dispatchers.IO) {
            try {
                val src = File(sourceApkPath)
                if (!src.exists() || !src.canRead()) return@withContext null
                val outDir = File(context.cacheDir, "exported_apks").apply { mkdirs() }
                val safeName = appLabel.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "app" }
                val outFile = File(outDir, "$safeName.apk")
                src.copyTo(outFile, overwrite = true)
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.android.package-archive"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "$appLabel APK")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } catch (_: Throwable) {
                null
            }
        }

    fun openAppDetailsSettings(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openUsageAccessSettings() {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { openAppDetailsSettings(context.packageName) }
    }

    fun launchApp(packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    fun requestUninstall(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    companion object {
        private const val PREFS_SEMI_FREEZE = "quell_semifreeze_components"
        private const val PREFS_DEEP_FREEZE = "quell_deep_freeze_pkgs"
        private const val KEY_DEEP_FREEZE_SET = "deep_freeze_packages"
        private val SAFE_COMPONENT_REGEX = Regex("""^[A-Za-z0-9_.$]+$""")
        private val BG_PROVIDER_KEYWORDS = listOf(
            "firebase", "gms", "push", "mipush", "hms", "work", "startup",
            "sync", "account", "facebook", "meta", "bytedance", "analytics",
            "crash", "measurement", "ads", "install", "init", "lifecycle", "process"
        )
    }
}
