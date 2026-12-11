package com.reefx.quell.data.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Revives GuardMonitorService if the OS reclaimed it or after app update/reboot,
 * strictly honoring the user's Keep-Alive toggle from Dashboard or Settings.
 */
class GuardKeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        if (GuardMonitorService.isKeepAliveEnabled(appContext)) {
            GuardMonitorService.startIfEnabled(appContext)
        }
    }

    companion object {
        const val ACTION_REVIVE_GUARD = "com.reefx.quell.action.REVIVE_GUARD_SERVICE"
    }
}
