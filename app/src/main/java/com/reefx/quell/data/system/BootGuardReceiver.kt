package com.reefx.quell.data.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.reefx.quell.data.local.ActionLogEntity
import com.reefx.quell.data.local.SysPulseDatabase
import com.reefx.quell.data.local.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Re-enforces saved Background Guard policies right after device boot so restricted apps
 * cannot slip through and auto-start in the background after a restart.
 */
class BootGuardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                ShizukuBridge.initialize(appContext)
                val settings = UserPreferencesRepository(appContext).settingsFlow.first()
                val db = SysPulseDatabase.getInstance(appContext)
                val dao = db.appDao()
                val restricted = dao.getRestrictedPolicies()
                if (restricted.isNotEmpty()) {
                    val executor = PrivilegeExecutor(appContext)
                    executor.detectPrivilegeMode(forceRefresh = true, probeRoot = true)
                    val swept = executor.batchEnforceBackgroundGuard(
                        packages = restricted.map { it.packageName },
                        forceStop = true,
                        strictMode = settings.strictGuardMode,
                        semiFreeze = settings.semiFreezeMode
                    )
                    val now = System.currentTimeMillis()
                    restricted.forEach { dao.incrementSweepCount(it.packageName, now) }
                    dao.insertLog(
                        ActionLogEntity(
                            packageName = "boot_guard",
                            actionType = "BOOT_GUARD_SWEEP",
                            summary = "Auto-Guard pasca-boot menghentikan $swept aplikasi terbatas",
                            success = true
                        )
                    )
                }
                if (settings.guardServiceEnabled || GuardMonitorService.isKeepAliveEnabled(appContext)) {
                    GuardMonitorService.startByUser(appContext)
                }
            } catch (_: Throwable) {
                // Never crash on boot broadcast
            } finally {
                pendingResult.finish()
            }
        }
    }
}
