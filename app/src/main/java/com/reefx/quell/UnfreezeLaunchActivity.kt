package com.reefx.quell

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.reefx.quell.data.system.PrivilegeExecutor
import com.reefx.quell.data.system.ShizukuBridge
import kotlinx.coroutines.launch

/**
 * Lightweight zero-UI trampoline Activity invoked by Home Screen shortcuts pinned by Quell
 * for Deep-Frozen apps:
 * - Instantly re-enables the target package via Shizuku/Root (`pm enable --user 0 <pkg>`),
 * - Launches the app's main launcher Activity,
 * - Finishes immediately while keeping the app registered in Deep Freeze so it auto-refreezes
 *   when the screen turns off or when the user taps "Sapu BG".
 */
class UnfreezeLaunchActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val targetPackage = intent?.getStringExtra(EXTRA_TARGET_PACKAGE)?.trim().orEmpty()
        if (targetPackage.isBlank()) {
            finish()
            return
        }

        ShizukuBridge.initialize(applicationContext)
        val executor = PrivilegeExecutor(applicationContext)

        lifecycleScope.launch {
            val launched = executor.unfreezeAndLaunchApp(targetPackage)
            if (!launched) {
                Toast.makeText(
                    this@UnfreezeLaunchActivity,
                    "Tidak dapat membuka $targetPackage (pastikan Shizuku aktif).",
                    Toast.LENGTH_SHORT
                ).show()
            }
            finish()
        }
    }

    companion object {
        const val ACTION_UNFREEZE_LAUNCH = "com.reefx.quell.action.UNFREEZE_LAUNCH"
        const val EXTRA_TARGET_PACKAGE = "com.reefx.quell.extra.TARGET_PACKAGE"
    }
}
