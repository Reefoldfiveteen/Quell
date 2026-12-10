package com.reefx.quell.data.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.TimeUnit

class PrivilegeExecutor(private val context: Context) {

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

    fun runRootCommand(command: String): Pair<Boolean, String> {
        return try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(5, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false to "Timeout"
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            (process.exitValue() == 0) to output
        } catch (e: Throwable) {
            false to (e.message ?: "Root tidak tersedia")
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

    /**
     * Generates exact Android appops + standby + force-stop commands to disable an app
     * from starting or running in the background.
     */
    fun buildDisableBackgroundCommands(
        packageName: String,
        blockBoot: Boolean = true,
        deepSleep: Boolean = true,
        forceStop: Boolean = true
    ): String {
        val lines = mutableListOf(
            "cmd appops set $packageName RUN_IN_BACKGROUND ignore",
            "cmd appops set $packageName RUN_ANY_IN_BACKGROUND ignore"
        )
        if (blockBoot) {
            lines += "cmd appops set $packageName BOOT_COMPLETED ignore"
        }
        if (deepSleep) {
            lines += "am set-standby-bucket $packageName restricted"
        }
        if (forceStop) {
            lines += "am force-stop $packageName"
        }
        return lines.joinToString("\n")
    }

    fun buildEnableBackgroundCommands(packageName: String): String {
        return listOf(
            "cmd appops set $packageName RUN_IN_BACKGROUND allow",
            "cmd appops set $packageName RUN_ANY_IN_BACKGROUND allow",
            "cmd appops set $packageName BOOT_COMPLETED allow",
            "am set-standby-bucket $packageName active"
        ).joinToString("\n")
    }

    fun buildBatchBackgroundGuardScript(packages: List<String>): String {
        if (packages.isEmpty()) return "# Belum ada aplikasi dalam daftar Background Guard"
        val header = "#!/system/bin/sh\n# Quell — Batch Disable Background Auto-Start\n# Jalankan via ADB Shell (adb shell) atau Shizuku/Root\n"
        val body = packages.joinToString("\n\n") { pkg ->
            "# $pkg\n" + buildDisableBackgroundCommands(pkg)
        }
        return "$header\n$body"
    }

    suspend fun applyBackgroundRestriction(
        packageName: String,
        restrict: Boolean,
        blockBoot: Boolean,
        deepSleep: Boolean,
        forceStop: Boolean
    ): ExecutionResult = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        val commands = if (restrict) {
            buildDisableBackgroundCommands(packageName, blockBoot, deepSleep, forceStop)
        } else {
            buildEnableBackgroundCommands(packageName)
        }

        if (hasActivePrivilege()) {
            val engine = activeEngineLabel()
            val joined = commands.lines().joinToString(" ; ")
            val (ok, output) = runPrivilegedCommand(joined)
            if (ok) {
                return@withContext ExecutionResult(
                    success = true,
                    title = if (restrict) "Background Diblokir ($engine)" else "Background Diizinkan ($engine)",
                    message = if (restrict) {
                        "RUN_IN_BACKGROUND, BOOT_COMPLETED & standby bucket dibatasi untuk $packageName via $engine."
                    } else {
                        "Izin latar belakang & auto-start dipulihkan untuk $packageName via $engine."
                    },
                    adbCommand = commands,
                    targetPackage = packageName
                )
            } else {
                return@withContext ExecutionResult(
                    success = false,
                    title = "Gagal Eksekusi $engine",
                    message = output.ifBlank { "Perintah ditolak. Anda bisa salin perintah ADB." },
                    adbCommand = commands,
                    needsSystemSettingsFallback = true,
                    targetPackage = packageName
                )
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
                "Proses latar belakang dibersihkan & aturan disimpan. Aktifkan Shizuku/Root atau gunakan Baterai → Terbatas / ADB untuk blokir permanen tingkat OS."
            } else {
                "Aplikasi dihapus dari daftar pembatasan Background Guard."
            },
            adbCommand = commands,
            needsSystemSettingsFallback = restrict,
            targetPackage = packageName
        )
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
        val adbCmd = if (packageName.contains(".")) {
            "kill -9 $pid && am force-stop $packageName"
        } else {
            "kill -9 $pid"
        }
        if (hasActivePrivilege()) {
            val engine = activeEngineLabel()
            val cmd = if (packageName.contains(".")) "am force-stop $packageName ; kill -9 $pid" else "kill -9 $pid"
            val (ok, out) = runPrivilegedCommand(cmd)
            return@withContext ExecutionResult(
                success = ok,
                title = if (ok) "Proses Dihentikan ($engine)" else "Gagal Menghentikan PID $pid",
                message = if (ok) "Proses PID $pid berhasil dihentikan via $engine." else out,
                adbCommand = adbCmd,
                targetPackage = packageName
            )
        }
        if (packageName.isNotBlank() && packageName.contains(".")) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                am.killBackgroundProcesses(packageName)
            }
        }
        ExecutionResult(
            success = true,
            title = "Sinyal Hentikan Dikirim",
            message = "PID $pid memerlukan Shizuku/Root untuk SIGKILL langsung. Proses latar belakang paket telah dibersihkan.",
            adbCommand = adbCmd,
            needsSystemSettingsFallback = packageName.contains("."),
            targetPackage = packageName
        )
    }

    suspend fun setAppDisabled(packageName: String, disable: Boolean): ExecutionResult = withContext(Dispatchers.IO) {
        detectPrivilegeMode()
        val adbCmd = if (disable) "pm disable-user --user 0 $packageName" else "pm enable $packageName"
        if (hasActivePrivilege()) {
            val engine = activeEngineLabel()
            val (ok, out) = runPrivilegedCommand(adbCmd)
            return@withContext ExecutionResult(
                success = ok,
                title = if (ok) (if (disable) "Aplikasi Dibekukan ($engine)" else "Aplikasi Diaktifkan ($engine)") else "Operasi Gagal",
                message = if (ok) "Status paket $packageName diperbarui via $engine." else out,
                adbCommand = adbCmd,
                targetPackage = packageName
            )
        }
        ExecutionResult(
            success = false,
            title = "Perlu Shizuku atau Root",
            message = "Membekukan paket secara langsung memerlukan Shizuku/Root atau halaman Info Aplikasi.",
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
}
