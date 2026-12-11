package com.reefx.quell.data.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import androidx.core.app.NotificationCompat
import com.reefx.quell.LockdownHomeActivity
import com.reefx.quell.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class LockdownSnapshot(
    val isActive: Boolean = false,
    val whitelistedPackages: Set<String> = emptySet(),
    val suspendedByLockdown: Set<String> = emptySet(),
    val preSuspendedPackages: Set<String> = emptySet(),
    val safeListPackages: Set<String> = emptySet(),
    val previousHomeComponent: String? = null
)

data class LockdownExecutionResult(
    val success: Boolean,
    val affectedCount: Int,
    val needsPrivilege: Boolean = false,
    val message: String = ""
)

data class LockdownRamReclaimResult(
    val freedBytes: Long,
    val stoppedCount: Int
)

/**
 * Core engine for Quell Lockdown Mode (Whitelist Default-Deny):
 * - Protects Quell, Shizuku, Google Auth/Services, SystemUI/Settings, active Launcher,
 *   active Keyboard (IME), and default Phone/SMS OTP apps via an immutable + dynamic Safe-List.
 * - Snapshots apps that were already suspended before Lockdown so exit recovery never alters them.
 * - Executes chunked `am force-stop --user 0` + `pm suspend --user 0` via Shizuku/Root (preserving
 *   original launcher icons & widgets intact) and restores via `pm unsuspend --user 0`.
 * - Enables `LockdownHomeActivity` as temporary Home Launcher while Lockdown is active and
 *   always disables it locally on exit so the user can never be locked out even without Shizuku.
 */
class LockdownController(
    private val context: Context,
    private val privilegeExecutor: PrivilegeExecutor
) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_LOCKDOWN, Context.MODE_PRIVATE)
    }

    fun readSnapshot(): LockdownSnapshot {
        val snap = LockdownSnapshot(
            isActive = prefs.getBoolean(KEY_IS_ACTIVE, false),
            whitelistedPackages = prefs.getStringSet(KEY_WHITELIST, null)?.toSet() ?: emptySet(),
            suspendedByLockdown = prefs.getStringSet(KEY_SUSPENDED_BY_LOCKDOWN, null)?.toSet() ?: emptySet(),
            preSuspendedPackages = prefs.getStringSet(KEY_PRE_SUSPENDED, null)?.toSet() ?: emptySet(),
            safeListPackages = resolveSafeListPackages(),
            previousHomeComponent = prefs.getString(KEY_PREVIOUS_HOME, null)
        )
        _sharedState.value = snap
        return snap
    }

    fun isLockdownActive(): Boolean = prefs.getBoolean(KEY_IS_ACTIVE, false)

    fun getWhitelistedPackages(): Set<String> {
        return prefs.getStringSet(KEY_WHITELIST, null)?.toSet() ?: emptySet()
    }

    fun setWhitelistedPackages(packages: Set<String>): LockdownSnapshot {
        val sanitized = packages.filter { SAFE_PKG_REGEX.matches(it) }.toSet()
        prefs.edit().putStringSet(KEY_WHITELIST, HashSet(sanitized)).apply()
        return readSnapshot()
    }

    fun toggleWhitelistPackage(packageName: String): LockdownSnapshot {
        if (!SAFE_PKG_REGEX.matches(packageName)) return readSnapshot()
        val current = getWhitelistedPackages().toMutableSet()
        if (!current.add(packageName)) {
            current.remove(packageName)
        }
        return setWhitelistedPackages(current)
    }

    /**
     * Toggles a package in the Whitelist and, if Lockdown is currently active, immediately
     * unsuspends newly whitelisted apps or suspends newly removed apps while keeping
     * `suspendedByLockdown` and the persistent notification accurately synchronized.
     */
    suspend fun toggleWhitelistPackageLive(packageName: String): LockdownSnapshot = withContext(Dispatchers.IO) {
        if (!SAFE_PKG_REGEX.matches(packageName)) return@withContext readSnapshot()
        val wasWhitelisted = getWhitelistedPackages().contains(packageName)
        val updated = toggleWhitelistPackage(packageName)
        if (updated.isActive && privilegeExecutor.hasActivePrivilege()) {
            val suspendedSet = (prefs.getStringSet(KEY_SUSPENDED_BY_LOCKDOWN, null) ?: emptySet()).toMutableSet()
            val preSuspended = prefs.getStringSet(KEY_PRE_SUSPENDED, null) ?: emptySet()
            if (!wasWhitelisted) {
                privilegeExecutor.runPrivilegedCommand(
                    "(pm unsuspend --user 0 $packageName >/dev/null 2>&1 || pm unsuspend $packageName >/dev/null 2>&1 || true)"
                )
                suspendedSet.remove(packageName)
            } else if (!updated.safeListPackages.contains(packageName) && !preSuspended.contains(packageName)) {
                privilegeExecutor.runPrivilegedCommand(
                    "(am force-stop --user 0 $packageName 2>/dev/null || true) ; " +
                        "(pm suspend --user 0 $packageName >/dev/null 2>&1 || pm suspend $packageName >/dev/null 2>&1 || true)"
                )
                suspendedSet.add(packageName)
            }
            prefs.edit().putStringSet(KEY_SUSPENDED_BY_LOCKDOWN, HashSet(suspendedSet)).commit()
            showLockdownNotification(
                whitelistedCount = updated.whitelistedPackages.size,
                suspendedCount = suspendedSet.size
            )
            return@withContext readSnapshot()
        }
        updated
    }

    /**
     * Resolves the immutable hardcoded Safe-List merged with dynamic runtime system essentials:
     * active Home Launcher(s), active & enabled IME/keyboards, default Phone/Dialer, and default SMS.
     */
    fun resolveSafeListPackages(): Set<String> {
        val safe = LinkedHashSet<String>(IMMUTABLE_SAFE_LIST)
        safe.add(appContext.packageName)

        val pm = appContext.packageManager

        // 1. Active default Home Launcher + installed Home Launchers
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        runCatching {
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved?.activityInfo?.packageName?.takeIf { it.isNotBlank() && it != "android" }?.let { safe.add(it) }
        }
        runCatching {
            val allHomes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            allHomes.forEach { info ->
                val pkg = info.activityInfo?.packageName
                if (!pkg.isNullOrBlank() && pkg != "android") safe.add(pkg)
            }
        }

        // Preserve previously saved original launcher package if present
        prefs.getString(KEY_PREVIOUS_HOME, null)
            ?.substringBefore('/')
            ?.takeIf { it.isNotBlank() }
            ?.let { safe.add(it) }

        // 2. Active Keyboard / Input Method (Settings.Secure.DEFAULT_INPUT_METHOD + enabled IMEs)
        runCatching {
            val defaultIme = Settings.Secure.getString(appContext.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            if (!defaultIme.isNullOrBlank()) {
                val imePkg = ComponentName.unflattenFromString(defaultIme)?.packageName
                    ?: defaultIme.substringBefore('/')
                if (imePkg.isNotBlank()) safe.add(imePkg)
            }
        }
        runCatching {
            val imm = appContext.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { imi ->
                if (imi.packageName.isNotBlank()) safe.add(imi.packageName)
            }
        }

        // 3. Default Phone / Dialer (for calls & voice OTP)
        runCatching {
            val telecom = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecom?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let { safe.add(it) }
        }

        // 4. Default SMS app (for OTP verification codes)
        runCatching {
            Telephony.Sms.getDefaultSmsPackage(appContext)?.takeIf { it.isNotBlank() }?.let { safe.add(it) }
        }

        return safe
    }

    /**
     * Identifies user-installed (non-system) packages eligible for Lockdown suspension.
     */
    fun getEligibleUserPackages(): List<String> {
        val pm = appContext.packageManager
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
        }.getOrDefault(emptyList())

        return installed
            .asSequence()
            .filter { ai ->
                val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                !isSystem && SAFE_PKG_REGEX.matches(ai.packageName)
            }
            .map { it.packageName }
            .distinct()
            .toList()
    }

    /**
     * Snapshots packages that are already suspended (`FLAG_SUSPENDED`) or disabled before Lockdown
     * begins so Exit Lockdown never unintentionally unsuspends them.
     */
    fun snapshotAlreadySuspendedOrDisabled(packages: Collection<String>): Set<String> {
        val pm = appContext.packageManager
        val result = HashSet<String>()
        packages.forEach { pkg ->
            runCatching {
                val ai = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(pkg, 0)
                }
                val isSuspended = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    (ai.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
                if (isSuspended || !ai.enabled) {
                    result.add(pkg)
                }
            }
        }
        return result
    }

    private fun resolveCurrentNonQuellHomeComponent(): String? {
        val pm = appContext.packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return runCatching {
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            val act = resolved?.activityInfo ?: return@runCatching null
            if (act.packageName == appContext.packageName || act.packageName == "android") {
                null
            } else {
                "${act.packageName}/${act.name}"
            }
        }.getOrNull()
    }

    /**
     * Activates Quell Lockdown Mode:
     * 1. Verifies Shizuku/Root privilege.
     * 2. Snapshots current Home Launcher and pre-suspended packages.
     * 3. Force-stops and `pm suspend --user 0` all non-whitelisted, non-safe-list user apps in chunks.
     * 4. Enables `LockdownHomeActivity` as temporary Home Launcher and posts persistent notification.
     */
    suspend fun enterLockdown(
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): LockdownExecutionResult = withContext(Dispatchers.IO) {
        privilegeExecutor.detectPrivilegeMode(forceRefresh = true)
        if (!privilegeExecutor.hasActivePrivilege()) {
            return@withContext LockdownExecutionResult(
                success = false,
                affectedCount = 0,
                needsPrivilege = true,
                message = "Shizuku atau Root diperlukan untuk mengaktifkan Lockdown Mode."
            )
        }

        val whitelist = getWhitelistedPackages()
        val safeList = resolveSafeListPackages()
        val userPackages = getEligibleUserPackages()

        // Preserve original launcher & pre-suspended snapshot before modifying anything
        val prevHome = prefs.getString(KEY_PREVIOUS_HOME, null) ?: resolveCurrentNonQuellHomeComponent()
        val preSuspended = if (isLockdownActive()) {
            prefs.getStringSet(KEY_PRE_SUSPENDED, null)?.toSet() ?: emptySet()
        } else {
            snapshotAlreadySuspendedOrDisabled(userPackages)
        }

        val targets = userPackages
            .asSequence()
            .filter { pkg ->
                !whitelist.contains(pkg) &&
                    !safeList.contains(pkg) &&
                    !preSuspended.contains(pkg) &&
                    SAFE_PKG_REGEX.matches(pkg)
            }
            .distinct()
            .toList()

        // Persist pre-Lockdown snapshot synchronously before executing commands
        prefs.edit()
            .putStringSet(KEY_PRE_SUSPENDED, HashSet(preSuspended))
            .apply {
                if (!prevHome.isNullOrBlank()) {
                    putString(KEY_PREVIOUS_HOME, prevHome)
                }
            }
            .commit()

        val suspendedAccumulated = LinkedHashSet<String>(
            prefs.getStringSet(KEY_SUSPENDED_BY_LOCKDOWN, null) ?: emptySet()
        )
        val total = targets.size
        onProgress(0, total)

        var processed = 0
        targets.chunked(10).forEach { chunk ->
            val cmd = chunk.joinToString(" ; ") { pkg ->
                "(am force-stop --user 0 $pkg 2>/dev/null || am force-stop $pkg 2>/dev/null || true) ; " +
                    "(pm suspend --user 0 $pkg >/dev/null 2>&1 || pm suspend $pkg >/dev/null 2>&1 || true)"
            }
            privilegeExecutor.runPrivilegedCommand(cmd)
            suspendedAccumulated.addAll(chunk)
            processed += chunk.size
            // Persist incrementally so even process death never loses track of suspended packages
            prefs.edit()
                .putStringSet(KEY_SUSPENDED_BY_LOCKDOWN, HashSet(suspendedAccumulated))
                .commit()
            onProgress(processed.coerceAtMost(total), total)
        }

        // Deep RAM Reclaim: drop OS cached processes + force-stop running non-Safe-List launchable bloatware
        reclaimLockdownRamInternal(safeList = safeList, whitelist = whitelist)

        // Enable LockdownHomeActivity locally and switch default Home Launcher via Shizuku
        setLockdownHomeComponentEnabled(enabled = true)
        val lockdownHomeComp = "${appContext.packageName}/${LockdownHomeActivity::class.java.name}"
        val setHomeCmd = "(cmd package set-home-activity --user 0 $lockdownHomeComp >/dev/null 2>&1 || " +
            "cmd role add-role-holder --user 0 android.app.role.HOME ${appContext.packageName} >/dev/null 2>&1 || true)"
        privilegeExecutor.runPrivilegedCommand(setHomeCmd)

        prefs.edit()
            .putBoolean(KEY_IS_ACTIVE, true)
            .commit()

        showLockdownNotification(
            whitelistedCount = whitelist.size,
            suspendedCount = suspendedAccumulated.size
        )
        readSnapshot()

        LockdownExecutionResult(
            success = true,
            affectedCount = suspendedAccumulated.size
        )
    }

    /**
     * Deep RAM Reclaim tailored for Lockdown Mode:
     * 1. Runs `am kill-all` to drop cached & empty background processes system-wide.
     * 2. Discovers currently running launchable (CATEGORY_LAUNCHER) pre-installed/OEM/user apps
     *    that are NOT in the Whitelist and NOT in the Hardcoded/Dynamic Safe-List (so SystemUI,
     *    Google Auth/GMS, Launchers, Keyboards, Phone/SMS OTP, Shizuku, and Quell remain 100% untouched)
     *    and runs `am force-stop --user 0` on them to reclaim resident RAM immediately.
     * 3. Runs a final `am kill-all` and settles briefly to measure freed RAM bytes.
     */
    suspend fun reclaimLockdownRam(): LockdownRamReclaimResult = withContext(Dispatchers.IO) {
        privilegeExecutor.detectPrivilegeMode()
        val safeList = resolveSafeListPackages()
        val whitelist = getWhitelistedPackages()
        reclaimLockdownRamInternal(safeList = safeList, whitelist = whitelist)
    }

    private suspend fun reclaimLockdownRamInternal(
        safeList: Set<String>,
        whitelist: Set<String>
    ): LockdownRamReclaimResult {
        val telemetry = SystemTelemetryReader(appContext)
        val beforeAvail = telemetry.readRamUsageOnly().availableBytes
        val protectedPackages = HashSet<String>(safeList.size + whitelist.size + 2).apply {
            addAll(safeList)
            addAll(whitelist)
            add(appContext.packageName)
        }

        // Only target launchable user-facing apps (safe: excludes low-level system daemons, HALs, telephony, etc.)
        val launchablePackages = resolveLaunchablePackages()
            .filter { pkg -> !protectedPackages.contains(pkg) && SAFE_PKG_REGEX.matches(pkg) }
            .toSet()

        var stoppedCount = 0
        if (privilegeExecutor.hasActivePrivilege()) {
            // Pass 1: drop cached & empty background processes across the OS
            privilegeExecutor.runPrivilegedCommand("am kill-all 2>/dev/null || true")

            // Pass 2: force-stop any running non-whitelisted, non-safe-list launchable apps (including OEM/pre-installed bloatware)
            val runningNow = privilegeExecutor.getRunningPackageNamesFast()
            val runningLaunchableToStop = runningNow
                .filter { pkg -> launchablePackages.contains(pkg) }
                .distinct()

            runningLaunchableToStop.chunked(12).forEach { chunk ->
                val cmd = chunk.joinToString(" ; ") { pkg ->
                    "(am force-stop --user 0 $pkg 2>/dev/null || am force-stop $pkg 2>/dev/null || true)"
                }
                privilegeExecutor.runPrivilegedCommand(cmd)
                stoppedCount += chunk.size
            }

            // Pass 3: second kill-all + best-effort cache trim to free remaining cached pages
            privilegeExecutor.runPrivilegedCommand(
                "(am kill-all 2>/dev/null || true) ; (pm trim-caches 128M >/dev/null 2>&1 || true)"
            )
        } else {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            launchablePackages.forEach { pkg ->
                runCatching { am?.killBackgroundProcesses(pkg) }
            }
            stoppedCount = launchablePackages.size
        }

        // Brief settle window so Linux kernel returns reclaimed pages to MemAvailable
        runCatching { Thread.sleep(350L) }
        val afterAvail = telemetry.readRamUsageOnly().availableBytes
        val freedBytes = (afterAvail - beforeAvail).coerceAtLeast(0L)
        return LockdownRamReclaimResult(
            freedBytes = freedBytes,
            stoppedCount = stoppedCount
        )
    }

    private fun resolveLaunchablePackages(): Set<String> {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())
        return activities
            .mapNotNull { it.activityInfo?.packageName?.takeIf { pkg -> pkg.isNotBlank() } }
            .toSet()
    }

    /**
     * Exits Quell Lockdown Mode cleanly:
     * 1. Runs `pm unsuspend --user 0` ONLY for packages suspended by this Lockdown session
     *    (never touching packages recorded in `preSuspendedPackages`).
     * 2. Restores original default Home Launcher via Shizuku/Root.
     * 3. ALWAYS disables `LockdownHomeActivity` locally via PackageManager (fail-safe even if Shizuku disconnects).
     * 4. Cancels persistent Lockdown notification and clears active state.
     */
    suspend fun exitLockdown(
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): LockdownExecutionResult = withContext(Dispatchers.IO) {
        privilegeExecutor.detectPrivilegeMode(forceRefresh = true)
        val hasPriv = privilegeExecutor.hasActivePrivilege()

        val suspendedByLockdown = prefs.getStringSet(KEY_SUSPENDED_BY_LOCKDOWN, null)?.toSet() ?: emptySet()
        val preSuspended = prefs.getStringSet(KEY_PRE_SUSPENDED, null)?.toSet() ?: emptySet()
        val prevHome = prefs.getString(KEY_PREVIOUS_HOME, null)

        val toRestore = (suspendedByLockdown - preSuspended)
            .filter { SAFE_PKG_REGEX.matches(it) }
            .distinct()

        val total = toRestore.size
        onProgress(0, total)

        var restored = 0
        if (hasPriv && toRestore.isNotEmpty()) {
            toRestore.chunked(10).forEach { chunk ->
                val cmd = chunk.joinToString(" ; ") { pkg ->
                    "(pm unsuspend --user 0 $pkg >/dev/null 2>&1 || pm unsuspend $pkg >/dev/null 2>&1 || true)"
                }
                privilegeExecutor.runPrivilegedCommand(cmd)
                restored += chunk.size
                onProgress(restored.coerceAtMost(total), total)
            }
        } else {
            onProgress(total, total)
        }

        // Restore original Home Launcher via Shizuku if available
        if (hasPriv) {
            val homeCmdParts = mutableListOf<String>()
            homeCmdParts += "(cmd role remove-role-holder --user 0 android.app.role.HOME ${appContext.packageName} >/dev/null 2>&1 || true)"
            if (!prevHome.isNullOrBlank() && SAFE_COMP_REGEX.matches(prevHome)) {
                val prevPkg = prevHome.substringBefore('/')
                homeCmdParts += "(cmd package set-home-activity --user 0 $prevHome >/dev/null 2>&1 || true)"
                if (SAFE_PKG_REGEX.matches(prevPkg)) {
                    homeCmdParts += "(cmd role add-role-holder --user 0 android.app.role.HOME $prevPkg >/dev/null 2>&1 || true)"
                }
            }
            privilegeExecutor.runPrivilegedCommand(homeCmdParts.joinToString(" ; "))
        }

        // Fail-safe local disable: guarantees Android immediately exits Quell Home even without Shizuku
        setLockdownHomeComponentEnabled(enabled = false)

        // Clear active state & dismiss notification
        prefs.edit()
            .putBoolean(KEY_IS_ACTIVE, false)
            .remove(KEY_SUSPENDED_BY_LOCKDOWN)
            .remove(KEY_PRE_SUSPENDED)
            .remove(KEY_PREVIOUS_HOME)
            .commit()

        cancelLockdownNotification()
        readSnapshot()

        LockdownExecutionResult(
            success = hasPriv || toRestore.isEmpty(),
            affectedCount = restored,
            needsPrivilege = !hasPriv && toRestore.isNotEmpty()
        )
    }

    fun setLockdownHomeComponentEnabled(enabled: Boolean) {
        val component = ComponentName(appContext, LockdownHomeActivity::class.java)
        val newState = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        runCatching {
            appContext.packageManager.setComponentEnabledSetting(
                component,
                newState,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    fun launchLockdownHomeDisplay(requestExitDialog: Boolean = false) {
        val intent = Intent(appContext, LockdownHomeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (requestExitDialog) {
                putExtra(LockdownHomeActivity.EXTRA_REQUEST_EXIT, true)
            }
        }
        runCatching { appContext.startActivity(intent) }
    }

    fun launchRestoredHomeLauncher() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(homeIntent) }
    }

    fun showLockdownNotification(whitelistedCount: Int, suspendedCount: Int) {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureNotificationChannel(nm)

        val openHomeIntent = Intent(appContext, LockdownHomeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openHomePi = PendingIntent.getActivity(
            appContext,
            4111,
            openHomeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val exitIntent = Intent(appContext, LockdownHomeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(LockdownHomeActivity.EXTRA_REQUEST_EXIT, true)
        }
        val exitPi = PendingIntent.getActivity(
            appContext,
            4112,
            exitIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_quell_logo)
            .setContentTitle("Quell Lockdown Aktif")
            .setContentText("$whitelistedCount Whitelist aktif • $suspendedCount aplikasi dibekukan sementara")
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openHomePi)
            .addAction(0, "Exit Lockdown", exitPi)
            .build()

        runCatching { nm.notify(NOTIFICATION_ID, notification) }
    }

    fun cancelLockdownNotification() {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.cancel(NOTIFICATION_ID) }
    }

    private fun ensureNotificationChannel(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Quell Lockdown Mode",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menampilkan status aktif Quell Lockdown Mode dan akses cepat Exit Lockdown"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val PREFS_LOCKDOWN = "quell_lockdown_state"
        private const val KEY_IS_ACTIVE = "is_lockdown_active"
        private const val KEY_WHITELIST = "whitelisted_packages"
        private const val KEY_SUSPENDED_BY_LOCKDOWN = "suspended_by_lockdown"
        private const val KEY_PRE_SUSPENDED = "pre_suspended_packages"
        private const val KEY_PREVIOUS_HOME = "previous_home_component"

        private const val CHANNEL_ID = "quell_lockdown_mode"
        private const val NOTIFICATION_ID = 4110

        private val SAFE_PKG_REGEX = Regex("""^[A-Za-z0-9_.]+$""")
        private val SAFE_COMP_REGEX = Regex("""^[A-Za-z0-9_./$]+$""")

        private val _sharedState = MutableStateFlow(LockdownSnapshot())
        val sharedState: StateFlow<LockdownSnapshot> = _sharedState.asStateFlow()

        /**
         * Immutable hardcoded Safe-List: these core packages are NEVER suspended during Lockdown
         * even if not checked by the user.
         */
        val IMMUTABLE_SAFE_LIST: Set<String> = linkedSetOf(
            "com.reefx.quell",
            "moe.shizuku.privileged.api",
            // Google Auth, Services, Play Store & OAuth WebView/Browser
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.android.vending",
            "com.google.android.webview",
            "com.android.webview",
            "com.android.chrome",
            "com.google.android.ext.services",
            // Essential Android System & OTP (Phone/SMS/IME fallbacks)
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.providers.telephony",
            "com.android.server.telecom",
            "com.android.messaging",
            "com.google.android.apps.messaging",
            "com.google.android.dialer",
            "com.android.dialer",
            "com.android.contacts",
            "com.google.android.contacts",
            "com.google.android.inputmethod.latin"
        )
    }
}
