package com.reefx.quell.data.system

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.reefx.quell.MainActivity
import com.reefx.quell.R
import com.reefx.quell.data.local.ActionLogEntity
import com.reefx.quell.data.local.SysPulseDatabase
import com.reefx.quell.data.local.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Ultra-lightweight, zero-polling Keep-Alive BG Guard service (0.0% idle CPU).
 *
 * - No periodic auto-check/auto-kill timers: relies on OS-level Semi-Freeze component locking
 *   + single sweep on ACTION_SCREEN_OFF or 1-tap notification "Sapu BG" action.
 * - True Keep-Alive: stays alive across Recents swipe and OS process reclaims until explicitly
 *   disabled by the user from the Dashboard or Settings.
 */
class GuardMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var screenOffJob: Job? = null
    private lateinit var executor: PrivilegeExecutor
    private lateinit var prefsRepo: UserPreferencesRepository
    private var screenReceiverRegistered = false
    private var sessionBlockedCount = 0
    private var lastGuardedCount = 0

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOffJob?.cancel()
                    screenOffJob = serviceScope.launch {
                        // Brief settle window so the last active app transitions cleanly to background
                        delay(1_500L)
                        runCatching { sweepLeakingApps(screenOffSweep = true) }
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOffJob?.cancel()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        executor = PrivilegeExecutor(applicationContext)
        prefsRepo = UserPreferencesRepository(applicationContext)
        ShizukuBridge.initialize(applicationContext)
        ensureNotificationChannel()
        registerScreenStateReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        // Only stop when explicitly requested by user from Dashboard/Settings
        if (action == ACTION_STOP_BY_USER) {
            setKeepAliveEnabled(applicationContext, false)
            cancelPendingRevivalAlarm(applicationContext)
            stopSelf()
            return START_NOT_STICKY
        }

        // If OS restarted us with null intent after user already turned it off, exit cleanly
        if (!isKeepAliveEnabled(applicationContext)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification(
            guardedCount = lastGuardedCount,
            blockedCount = sessionBlockedCount
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
            stopSelf()
            return START_NOT_STICKY
        }

        _isRunning.value = true

        when (action) {
            ACTION_SWEEP_NOW -> {
                serviceScope.launch {
                    runCatching { sweepLeakingApps(screenOffSweep = false, forceManualSweep = true) }
                }
            }
            ACTION_RELOAD_CONFIG -> {
                serviceScope.launch {
                    refreshNotificationStatus()
                }
            }
            else -> {
                serviceScope.launch {
                    runCatching { executor.whitelistQuellKeepAlive() }
                    refreshNotificationStatus()
                }
            }
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Swiping Quell from Recents must NOT kill the service if user enabled Keep-Alive
        if (isKeepAliveEnabled(applicationContext)) {
            scheduleRevivalAlarm(applicationContext, delayMs = 1_500L)
        }
    }

    override fun onDestroy() {
        _isRunning.value = false
        screenOffJob?.cancel()
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenStateReceiver) }
            screenReceiverRegistered = false
        }
        serviceScope.cancel()
        // If destroyed by OS while Keep-Alive is still ON, schedule automatic revival
        if (isKeepAliveEnabled(applicationContext)) {
            scheduleRevivalAlarm(applicationContext, delayMs = 2_000L)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun registerScreenStateReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenReceiverRegistered = true
        }
    }

    private suspend fun refreshNotificationStatus() {
        val db = SysPulseDatabase.getInstance(applicationContext)
        lastGuardedCount = db.appDao().getRestrictedPolicies().size
        updateNotification(lastGuardedCount, sessionBlockedCount)
    }

    private suspend fun sweepLeakingApps(
        screenOffSweep: Boolean,
        forceManualSweep: Boolean = false
    ) {
        val db = SysPulseDatabase.getInstance(applicationContext)
        val dao = db.appDao()
        val restrictedPolicies = dao.getRestrictedPolicies()
        lastGuardedCount = restrictedPolicies.size
        val deepFrozenPkgs = executor.getDeepFrozenPackages()
        if (restrictedPolicies.isEmpty() && deepFrozenPkgs.isEmpty()) {
            updateNotification(guardedCount = 0, blockedCount = sessionBlockedCount)
            return
        }

        val settings = prefsRepo.settingsFlow.first()
        executor.detectPrivilegeMode()
        if (!executor.hasActivePrivilege()) {
            updateNotification(lastGuardedCount, sessionBlockedCount)
            return
        }

        // Never kill/refreeze the app currently open in the foreground while screen is ON
        val fgPkg = if (screenOffSweep) null else executor.getForegroundPackage()

        // 1. Re-freeze any Deep-Frozen apps that were temporarily launched by the user
        val refrozenCount = executor.reFreezeDeepFrozenPackages(skipPackage = fgPkg)

        // 2. Sweep any remaining leaking BG-restricted apps
        val restrictedSet = restrictedPolicies.map { it.packageName }.toSet()
        val runningPackages = executor.getRunningPackageNamesFast()
        val aliveRestricted = restrictedSet.filter { pkg ->
            pkg != applicationContext.packageName && runningPackages.contains(pkg)
        }
        val toStop = aliveRestricted.filter { it != fgPkg }
        val swept = if (toStop.isNotEmpty()) {
            executor.batchEnforceBackgroundGuard(
                packages = toStop,
                forceStop = true,
                strictMode = settings.strictGuardMode,
                semiFreeze = settings.semiFreezeMode
            )
        } else 0

        val totalCleaned = swept + refrozenCount
        if (totalCleaned > 0) {
            val now = System.currentTimeMillis()
            sessionBlockedCount += totalCleaned
            toStop.forEach { pkg -> dao.incrementSweepCount(pkg, now) }
            dao.insertLog(
                ActionLogEntity(
                    packageName = toStop.firstOrNull() ?: deepFrozenPkgs.firstOrNull() ?: "bg_guard",
                    actionType = when {
                        screenOffSweep -> "SCREEN_OFF_GUARD"
                        forceManualSweep -> "NOTIF_SWEEP_GUARD"
                        else -> "WATCHDOG_GUARD"
                    },
                    summary = when {
                        screenOffSweep -> "Screen-Off Guard membekukan ulang $totalCleaned aplikasi"
                        forceManualSweep -> "Sapu Notifikasi menghentikan/membekukan $totalCleaned aplikasi"
                        else -> "Auto-Guard menghentikan $totalCleaned aplikasi di latar belakang"
                    },
                    success = true
                )
            )
            updateNotification(lastGuardedCount, sessionBlockedCount)
        } else {
            updateNotification(lastGuardedCount, sessionBlockedCount)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Quell Keep-Alive BG Guard",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menjaga aplikasi Semi-Freeze tetap nonaktif di latar belakang (0% CPU saat idle)"
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(guardedCount: Int, blockedCount: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sweepIntent = Intent(this, GuardMonitorService::class.java).apply {
            action = ACTION_SWEEP_NOW
        }
        val sweepPending = PendingIntent.getService(
            this,
            2,
            sweepIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val text = if (guardedCount > 0) {
            "0% CPU Idle • $guardedCount app dijaga • $blockedCount disapu"
        } else {
            "0% CPU Idle • Keep-Alive aktif (matikan di Dashboard/Setelan)"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_quell_logo)
            .setContentTitle("Quell BG Guard Keep-Alive")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openPending)
            .addAction(0, "Sapu BG", sweepPending)
            .build()
    }

    private fun updateNotification(guardedCount: Int, blockedCount: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            nm.notify(NOTIFICATION_ID, buildNotification(guardedCount, blockedCount))
        }
    }

    companion object {
        private const val PREFS_KEEP_ALIVE = "quell_guard_keepalive"
        private const val KEY_KEEP_ALIVE = "keep_alive_enabled"
        private const val CHANNEL_ID = "quell_guard_watchdog"
        private const val NOTIFICATION_ID = 4109
        private const val REVIVAL_REQ_CODE = 4199
        private const val ACTION_STOP_BY_USER = "com.reefx.quell.action.STOP_GUARD_BY_USER"
        private const val ACTION_SWEEP_NOW = "com.reefx.quell.action.SWEEP_NOW"
        private const val ACTION_RELOAD_CONFIG = "com.reefx.quell.action.RELOAD_GUARD_CONFIG"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun isKeepAliveEnabled(context: Context): Boolean {
            return context.applicationContext
                .getSharedPreferences(PREFS_KEEP_ALIVE, Context.MODE_PRIVATE)
                .getBoolean(KEY_KEEP_ALIVE, false)
        }

        fun setKeepAliveEnabled(context: Context, enabled: Boolean) {
            context.applicationContext
                .getSharedPreferences(PREFS_KEEP_ALIVE, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_KEEP_ALIVE, enabled)
                .apply()
        }

        fun startByUser(context: Context) {
            setKeepAliveEnabled(context, true)
            startIfEnabled(context)
        }

        fun startIfEnabled(context: Context) {
            if (!isKeepAliveEnabled(context)) return
            val intent = Intent(context, GuardMonitorService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stopByUser(context: Context) {
            setKeepAliveEnabled(context, false)
            cancelPendingRevivalAlarm(context)
            runCatching {
                val stopIntent = Intent(context, GuardMonitorService::class.java).apply {
                    action = ACTION_STOP_BY_USER
                }
                context.stopService(stopIntent)
            }
            _isRunning.value = false
        }

        fun reloadConfigIfRunning(context: Context) {
            if (!_isRunning.value) return
            val intent = Intent(context, GuardMonitorService::class.java).apply {
                action = ACTION_RELOAD_CONFIG
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        private fun scheduleRevivalAlarm(context: Context, delayMs: Long) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, GuardKeepAliveReceiver::class.java).apply {
                action = GuardKeepAliveReceiver.ACTION_REVIVE_GUARD
            }
            val pi = PendingIntent.getBroadcast(
                context,
                REVIVAL_REQ_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                am.set(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + delayMs,
                    pi
                )
            }
        }

        private fun cancelPendingRevivalAlarm(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, GuardKeepAliveReceiver::class.java).apply {
                action = GuardKeepAliveReceiver.ACTION_REVIVE_GUARD
            }
            val pi = PendingIntent.getBroadcast(
                context,
                REVIVAL_REQ_CODE,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: return
            runCatching { am.cancel(pi) }
        }
    }
}
