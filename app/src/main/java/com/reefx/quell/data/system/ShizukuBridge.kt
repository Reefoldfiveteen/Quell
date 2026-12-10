package com.reefx.quell.data.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    NEED_PERMISSION,
    GRANTED
}

object ShizukuBridge {
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val REQUEST_CODE_SHIZUKU = 4201

    private val _status = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private var listenersRegistered = false
    private var appContext: Context? = null
    private var onPermissionCallback: ((Boolean) -> Unit)? = null

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        refreshStatus()
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            refreshStatus()
            onPermissionCallback?.invoke(granted)
        }
    }

    fun initialize(context: Context, onPermissionChanged: ((Boolean) -> Unit)? = null) {
        appContext = context.applicationContext
        if (onPermissionChanged != null) {
            onPermissionCallback = onPermissionChanged
        }
        if (!listenersRegistered) {
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
                listenersRegistered = true
            }
        }
        refreshStatus()
    }

    fun setPermissionCallback(callback: ((Boolean) -> Unit)?) {
        onPermissionCallback = callback
    }

    fun refreshStatus(): ShizukuStatus {
        val ctx = appContext
        val installed = ctx != null && isShizukuInstalled(ctx)
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

        val next = when {
            binderAlive -> {
                val granted = runCatching {
                    !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                }.getOrDefault(false)
                if (granted) ShizukuStatus.GRANTED else ShizukuStatus.NEED_PERMISSION
            }
            installed -> ShizukuStatus.NOT_RUNNING
            else -> ShizukuStatus.NOT_INSTALLED
        }
        _status.value = next
        return next
    }

    fun isShizukuInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun isGranted(): Boolean = refreshStatus() == ShizukuStatus.GRANTED

    fun getShizukuUid(): Int {
        return runCatching {
            if (Shizuku.pingBinder()) Shizuku.getUid() else -1
        }.getOrDefault(-1)
    }

    /**
     * Triggers the real Shizuku system permission dialog if Shizuku service is running.
     * Returns the current status so the caller can guide the user if Shizuku isn't running/installed.
     */
    fun requestPermission(): ShizukuStatus {
        val current = refreshStatus()
        if (current == ShizukuStatus.NEED_PERMISSION) {
            runCatching {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
        }
        return current
    }

    fun openShizukuOrDownload(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(launchIntent)
                true
            }.getOrDefault(false)
        }
        // Fallback: open official Shizuku website/release page
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(webIntent)
            true
        }.getOrDefault(false)
    }

    /**
     * Executes a shell command via Shizuku's privileged remote process (UID 2000 ADB or UID 0 Root).
     */
    fun runCommand(command: String): Pair<Boolean, String> {
        if (!isGranted()) return false to "Izin Shizuku belum diberikan"
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }

            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val finished = process.waitFor(5, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false to "Timeout"
            }
            val stdout = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val stderr = process.errorStream.bufferedReader().use { it.readText() }.trim()
            val combined = listOf(stdout, stderr).filter { it.isNotBlank() }.joinToString("\n")
            (process.exitValue() == 0) to combined
        } catch (e: Throwable) {
            false to (e.cause?.message ?: e.message ?: "Gagal menjalankan perintah Shizuku")
        }
    }
}
