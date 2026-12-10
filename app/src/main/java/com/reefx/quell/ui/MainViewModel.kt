package com.reefx.quell.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reefx.quell.data.local.ActionLogEntity
import com.reefx.quell.data.local.BackgroundPolicyEntity
import com.reefx.quell.data.local.SizeUnit
import com.reefx.quell.data.local.SysPulseDatabase
import com.reefx.quell.data.local.TempUnit
import com.reefx.quell.data.local.ThemePreference
import com.reefx.quell.data.local.UserPreferencesRepository
import com.reefx.quell.data.local.UserSettings
import com.reefx.quell.data.system.AppInspectorRepository
import com.reefx.quell.data.system.ManagedAppInfo
import com.reefx.quell.data.system.PermissionCategory
import com.reefx.quell.data.system.PrivilegeExecutor
import com.reefx.quell.data.system.PrivilegeMode
import com.reefx.quell.data.system.ProcessItem
import com.reefx.quell.data.system.ShizukuBridge
import com.reefx.quell.data.system.ShizukuStatus
import com.reefx.quell.data.system.SystemTelemetry
import com.reefx.quell.data.system.SystemTelemetryReader
import com.reefx.quell.ui.components.CommandSheetState
import com.reefx.quell.ui.i18n.AppLanguage
import com.reefx.quell.ui.i18n.resolveAppStrings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppFilter(val label: String) {
    ALL("Semua"),
    USER("Pengguna"),
    SYSTEM("Sistem"),
    AUTO_START("Auto-Start"),
    RESTRICTED("Dibatasi")
}

enum class AppSort(val label: String) {
    NAME("Nama A-Z"),
    APK_SIZE("Ukuran APK"),
    LAST_UPDATED("Terbaru"),
    PERMISSIONS("Jumlah Izin"),
    TARGET_SDK("Target SDK")
}

enum class PermissionStatusFilter(val label: String) {
    ALL("Semua"),
    GRANTED("Diizinkan"),
    DENIED("Ditolak")
}

data class MainUiState(
    val privilegeMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val shizukuUid: Int = -1,
    val isSuAvailableOnDevice: Boolean = false,
    val isRequestingPrivilege: Boolean = false,
    val showStartupPrivilegePrompt: Boolean = false,
    val hasUsageAccess: Boolean = false,
    val telemetry: SystemTelemetry = SystemTelemetry(),
    val cpuHistory: List<Float> = emptyList(),
    val ramHistory: List<Float> = emptyList(),
    val netDownHistory: List<Float> = emptyList(),
    val netUpHistory: List<Float> = emptyList(),
    val processes: List<ProcessItem> = emptyList(),
    val processQuery: String = "",
    val showSystemProcesses: Boolean = true,
    val isLoadingApps: Boolean = true,
    val apps: List<ManagedAppInfo> = emptyList(),
    val appQuery: String = "",
    val appFilter: AppFilter = AppFilter.USER,
    val appSort: AppSort = AppSort.NAME,
    val selectedBatchPackages: Set<String> = emptySet(),
    val selectedPermissionCategory: PermissionCategory = PermissionCategory.AUTO_START,
    val permissionStatusFilter: PermissionStatusFilter = PermissionStatusFilter.ALL,
    val guardQuery: String = "",
    val guardShowOnlyAutoStart: Boolean = false,
    val inspectedAppPackage: String? = null,
    val commandDialog: CommandSheetState? = null,
    val isSweeping: Boolean = false
)

sealed interface UiEvent {
    data class ShowMessage(val text: String) : UiEvent
    data class LaunchShareIntent(val intent: Intent) : UiEvent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = SysPulseDatabase.getInstance(application)
    private val dao = database.appDao()
    private val prefsRepo = UserPreferencesRepository(application)
    private val telemetryReader = SystemTelemetryReader(application)
    val privilegeExecutor = PrivilegeExecutor(application)
    private val inspector = AppInspectorRepository(application, privilegeExecutor)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val settings: StateFlow<UserSettings> = prefsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings()
    )

    val policies: StateFlow<List<BackgroundPolicyEntity>> = dao.observePolicies().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val recentLogs: StateFlow<List<ActionLogEntity>> = dao.observeRecentLogs().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var pendingExportApkPath: String? = null

    init {
        ShizukuBridge.initialize(application) { granted ->
            viewModelScope.launch {
                val s = resolveAppStrings(settings.value.language)
                val mode = privilegeExecutor.detectPrivilegeMode(forceRefresh = true)
                _uiState.update {
                    it.copy(
                        privilegeMode = mode,
                        shizukuStatus = ShizukuBridge.refreshStatus(),
                        shizukuUid = ShizukuBridge.getShizukuUid(),
                        isRequestingPrivilege = false,
                        showStartupPrivilegePrompt = if (granted) false else it.showStartupPrivilegePrompt
                    )
                }
                if (granted) {
                    prefsRepo.setHasSeenPrivilegePrompt(true)
                    _events.emit(UiEvent.ShowMessage(s.shizukuGrantedToast))
                    refreshProcessesInternal()
                } else {
                    _events.emit(UiEvent.ShowMessage(s.shizukuDeniedToast))
                }
            }
        }
        observeShizukuStatus()
        refreshPrivilegeAndApps(checkStartupPrompt = true)
        observePolicyChanges()
        startTelemetryLoop()
    }

    private fun observeShizukuStatus() {
        viewModelScope.launch {
            ShizukuBridge.status.collectLatest { shizukuStatus ->
                val mode = privilegeExecutor.detectPrivilegeMode(forceRefresh = true)
                _uiState.update {
                    it.copy(
                        shizukuStatus = shizukuStatus,
                        shizukuUid = ShizukuBridge.getShizukuUid(),
                        privilegeMode = mode
                    )
                }
            }
        }
    }

    private fun observePolicyChanges() {
        viewModelScope.launch {
            policies.collectLatest { policyList ->
                val map = policyList.associateBy { it.packageName }
                val restrictedSet = policyList.filter { it.restrictBackground }.map { it.packageName }.toSet()
                _uiState.update { state ->
                    state.copy(
                        apps = state.apps.map { app -> app.copy(backgroundPolicy = map[app.packageName]) },
                        processes = state.processes.map { proc ->
                            proc.copy(isBackgroundRestricted = restrictedSet.contains(proc.packageName))
                        }
                    )
                }
            }
        }
    }

    private fun startTelemetryLoop() {
        viewModelScope.launch {
            var tick = 0
            while (isActive) {
                val snapshot = telemetryReader.readSnapshot()
                val netDownKb = snapshot.netRxBytesPerSec / 1024f
                val netUpKb = snapshot.netTxBytesPerSec / 1024f

                _uiState.update { state ->
                    state.copy(
                        telemetry = snapshot,
                        cpuHistory = (state.cpuHistory + snapshot.cpuUsagePercent).takeLast(32),
                        ramHistory = (state.ramHistory + (snapshot.ramUsedFraction * 100f)).takeLast(32),
                        netDownHistory = (state.netDownHistory + netDownKb).takeLast(32),
                        netUpHistory = (state.netUpHistory + netUpKb).takeLast(32)
                    )
                }

                // Refresh process snapshot every 3 ticks so it stays live without janking UI
                if (tick % 3 == 0 && _uiState.value.apps.isNotEmpty()) {
                    refreshProcessesInternal()
                }
                tick++
                delay(settings.value.refreshIntervalMs.coerceIn(500, 5000).toLong())
            }
        }
    }

    fun refreshPrivilegeAndApps(checkStartupPrompt: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val shizukuStatus = ShizukuBridge.refreshStatus()
            val mode = privilegeExecutor.detectPrivilegeMode(forceRefresh = true)
            val suPresent = privilegeExecutor.isSuBinaryPresent()
            val usageGranted = inspector.hasUsageStatsPermission()
            val persistedSettings = prefsRepo.settingsFlow.first()
            val policyMap = policies.value.associateBy { it.packageName }
            val loadedApps = inspector.loadInstalledApps(policyMap)
            val defaultFilter = if (persistedSettings.showSystemAppsByDefault) AppFilter.ALL else _uiState.value.appFilter

            val shouldPrompt = checkStartupPrompt &&
                !persistedSettings.hasSeenPrivilegePrompt &&
                mode != PrivilegeMode.SHIZUKU_GRANTED &&
                mode != PrivilegeMode.ROOT

            _uiState.update {
                it.copy(
                    privilegeMode = mode,
                    shizukuStatus = shizukuStatus,
                    shizukuUid = ShizukuBridge.getShizukuUid(),
                    isSuAvailableOnDevice = suPresent,
                    showStartupPrivilegePrompt = if (checkStartupPrompt) shouldPrompt else it.showStartupPrivilegePrompt,
                    hasUsageAccess = usageGranted,
                    apps = loadedApps,
                    appFilter = defaultFilter,
                    isLoadingApps = false
                )
            }
            refreshProcessesInternal()
        }
    }

    fun openPrivilegePrompt() {
        val shizukuStatus = ShizukuBridge.refreshStatus()
        _uiState.update {
            it.copy(
                shizukuStatus = shizukuStatus,
                shizukuUid = ShizukuBridge.getShizukuUid(),
                isSuAvailableOnDevice = privilegeExecutor.isSuBinaryPresent(),
                showStartupPrivilegePrompt = true
            )
        }
    }

    fun dismissStartupPrivilegePrompt(markSeen: Boolean = true) {
        _uiState.update { it.copy(showStartupPrivilegePrompt = false) }
        if (markSeen) {
            viewModelScope.launch { prefsRepo.setHasSeenPrivilegePrompt(true) }
        }
    }

    fun requestShizukuPermission() {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            val status = ShizukuBridge.requestPermission()
            _uiState.update {
                it.copy(
                    shizukuStatus = status,
                    shizukuUid = ShizukuBridge.getShizukuUid()
                )
            }
            when (status) {
                ShizukuStatus.GRANTED -> {
                    val mode = privilegeExecutor.detectPrivilegeMode(forceRefresh = true)
                    _uiState.update {
                        it.copy(privilegeMode = mode, showStartupPrivilegePrompt = false)
                    }
                    prefsRepo.setHasSeenPrivilegePrompt(true)
                    _events.emit(UiEvent.ShowMessage(s.shizukuGrantedToast))
                    refreshProcessesInternal()
                }
                ShizukuStatus.NEED_PERMISSION -> {
                    _events.emit(UiEvent.ShowMessage(s.shizukuRequestSentToast))
                }
                ShizukuStatus.NOT_RUNNING -> {
                    _events.emit(UiEvent.ShowMessage(s.shizukuNotRunningToast))
                    ShizukuBridge.openShizukuOrDownload(getApplication())
                }
                ShizukuStatus.NOT_INSTALLED -> {
                    _events.emit(UiEvent.ShowMessage(s.shizukuNotInstalledToast))
                    ShizukuBridge.openShizukuOrDownload(getApplication())
                }
            }
        }
    }

    fun openShizukuApp() {
        ShizukuBridge.openShizukuOrDownload(getApplication())
    }

    fun requestRootAccess() {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            _uiState.update { it.copy(isRequestingPrivilege = true) }
            val (ok, _) = privilegeExecutor.requestRootAccess()
            val mode = privilegeExecutor.detectPrivilegeMode(forceRefresh = true)
            _uiState.update {
                it.copy(
                    isRequestingPrivilege = false,
                    privilegeMode = mode,
                    showStartupPrivilegePrompt = if (ok) false else it.showStartupPrivilegePrompt
                )
            }
            if (ok) {
                prefsRepo.setHasSeenPrivilegePrompt(true)
                _events.emit(UiEvent.ShowMessage(s.rootGrantedToast))
                refreshProcessesInternal()
            } else {
                _events.emit(UiEvent.ShowMessage(s.rootDeniedToast))
            }
        }
    }

    fun refreshProcessesNow() {
        viewModelScope.launch {
            refreshProcessesInternal()
        }
    }

    private suspend fun refreshProcessesInternal() {
        val currentApps = _uiState.value.apps.associateBy { it.packageName }
        val restricted = policies.value.filter { it.restrictBackground }.map { it.packageName }.toSet()
        val procs = inspector.loadRunningProcesses(currentApps, restricted)
        _uiState.update { it.copy(processes = procs) }
    }

    // ---- Queries & Filters ----
    fun updateProcessQuery(query: String) = _uiState.update { it.copy(processQuery = query) }
    fun toggleShowSystemProcesses() = _uiState.update { it.copy(showSystemProcesses = !it.showSystemProcesses) }
    fun updateAppQuery(query: String) = _uiState.update { it.copy(appQuery = query) }
    fun updateAppFilter(filter: AppFilter) = _uiState.update { it.copy(appFilter = filter) }
    fun updateAppSort(sort: AppSort) = _uiState.update { it.copy(appSort = sort) }
    fun updatePermissionCategory(cat: PermissionCategory) = _uiState.update { it.copy(selectedPermissionCategory = cat) }
    fun updatePermissionStatusFilter(filter: PermissionStatusFilter) = _uiState.update { it.copy(permissionStatusFilter = filter) }
    fun updateGuardQuery(query: String) = _uiState.update { it.copy(guardQuery = query) }
    fun toggleGuardShowOnlyAutoStart() = _uiState.update { it.copy(guardShowOnlyAutoStart = !it.guardShowOnlyAutoStart) }

    fun toggleBatchSelection(packageName: String) {
        _uiState.update { state ->
            val next = state.selectedBatchPackages.toMutableSet()
            if (!next.add(packageName)) next.remove(packageName)
            state.copy(selectedBatchPackages = next)
        }
    }

    fun clearBatchSelection() = _uiState.update { it.copy(selectedBatchPackages = emptySet()) }

    fun inspectApp(packageName: String?) = _uiState.update { it.copy(inspectedAppPackage = packageName) }
    fun dismissCommandDialog() = _uiState.update { it.copy(commandDialog = null) }

    // ---- Core Feature: Disable App to Start in Background ----
    fun setBackgroundRestriction(
        app: ManagedAppInfo,
        restrict: Boolean,
        blockBoot: Boolean = true,
        deepSleep: Boolean = true,
        showAdbDialogOnNonRoot: Boolean = false
    ) {
        viewModelScope.launch {
            val autoForceStop = settings.value.autoForceStopOnRestrict
            val result = privilegeExecutor.applyBackgroundRestriction(
                packageName = app.packageName,
                restrict = restrict,
                blockBoot = blockBoot,
                deepSleep = deepSleep,
                forceStop = autoForceStop
            )

            if (restrict) {
                val existing = dao.getPolicy(app.packageName)
                dao.upsertPolicy(
                    BackgroundPolicyEntity(
                        packageName = app.packageName,
                        appLabel = app.appLabel,
                        restrictBackground = true,
                        blockBootAutoStart = blockBoot,
                        deepSleepBucket = deepSleep,
                        executionMethod = _uiState.value.privilegeMode.name,
                        updatedAt = System.currentTimeMillis(),
                        sweepCount = (existing?.sweepCount ?: 0) + 1
                    )
                )
            } else {
                dao.deletePolicy(app.packageName)
            }

            dao.insertLog(
                ActionLogEntity(
                    packageName = app.packageName,
                    actionType = if (restrict) "BLOCK_BG_START" else "ALLOW_BG_START",
                    summary = "${app.appLabel}: ${result.title}",
                    success = result.success
                )
            )

            if (showAdbDialogOnNonRoot && result.needsSystemSettingsFallback && result.adbCommand != null) {
                _uiState.update {
                    it.copy(
                        commandDialog = CommandSheetState(
                            title = "Blokir Auto-Start: ${app.appLabel}",
                            description = result.message,
                            command = result.adbCommand,
                            targetPackage = app.packageName
                        )
                    )
                }
            } else {
                _events.emit(UiEvent.ShowMessage(result.title + " — " + app.appLabel))
            }
            refreshProcessesInternal()
        }
    }

    fun sweepAllRestrictedApps() {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            val restricted = policies.value.filter { it.restrictBackground }
            if (restricted.isEmpty()) {
                _events.emit(UiEvent.ShowMessage(s.noGuardAppsToast))
                return@launch
            }
            _uiState.update { it.copy(isSweeping = true) }
            val now = System.currentTimeMillis()
            var count = 0
            for (policy in restricted) {
                privilegeExecutor.applyBackgroundRestriction(
                    packageName = policy.packageName,
                    restrict = true,
                    blockBoot = policy.blockBootAutoStart,
                    deepSleep = policy.deepSleepBucket,
                    forceStop = true
                )
                dao.incrementSweepCount(policy.packageName, now)
                count++
            }
            dao.insertLog(
                ActionLogEntity(
                    packageName = "batch_sweep",
                    actionType = "BG_SWEEP",
                    summary = "${s.sweepSuccessPrefix} $count ${s.sweepSuccessSuffix}",
                    success = true
                )
            )
            _uiState.update { it.copy(isSweeping = false) }
            _events.emit(UiEvent.ShowMessage("${s.sweepSuccessPrefix} $count ${s.sweepSuccessSuffix}"))
            refreshProcessesInternal()
        }
    }

    fun applyBatchBackgroundRestrict() {
        val selected = _uiState.value.selectedBatchPackages.toList()
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val appsMap = _uiState.value.apps.associateBy { it.packageName }
            selected.forEach { pkg ->
                val app = appsMap[pkg] ?: return@forEach
                privilegeExecutor.applyBackgroundRestriction(
                    packageName = pkg,
                    restrict = true,
                    blockBoot = true,
                    deepSleep = true,
                    forceStop = true
                )
                dao.upsertPolicy(
                    BackgroundPolicyEntity(
                        packageName = pkg,
                        appLabel = app.appLabel,
                        restrictBackground = true,
                        blockBootAutoStart = true,
                        deepSleepBucket = true,
                        executionMethod = _uiState.value.privilegeMode.name,
                        updatedAt = System.currentTimeMillis(),
                        sweepCount = 1
                    )
                )
            }
            dao.insertLog(
                ActionLogEntity(
                    packageName = "batch_guard",
                    actionType = "BATCH_RESTRICT",
                    summary = "Memblokir auto-start untuk ${selected.size} aplikasi",
                    success = true
                )
            )
            clearBatchSelection()
            val script = privilegeExecutor.buildBatchBackgroundGuardScript(selected)
            val isPrivileged = _uiState.value.privilegeMode == PrivilegeMode.ROOT ||
                _uiState.value.privilegeMode == PrivilegeMode.SHIZUKU_GRANTED
            if (!isPrivileged) {
                _uiState.update {
                    it.copy(
                        commandDialog = CommandSheetState(
                            title = "Skrip Batch Background Guard (${selected.size} App)",
                            description = "${selected.size} aplikasi disimpan ke Background Guard & dibersihkan. Jalankan skrip berikut via ADB/Shizuku untuk blokir appops permanen.",
                            command = script
                        )
                    )
                }
            } else {
                val via = if (_uiState.value.privilegeMode == PrivilegeMode.SHIZUKU_GRANTED) "Shizuku" else "Root"
                _events.emit(UiEvent.ShowMessage("${selected.size} aplikasi berhasil dibatasi via $via."))
            }
            refreshProcessesInternal()
        }
    }

    fun openBatchAdbScriptDialog() {
        val pkgs = policies.value.filter { it.restrictBackground }.map { it.packageName }
        val script = privilegeExecutor.buildBatchBackgroundGuardScript(pkgs)
        _uiState.update {
            it.copy(
                commandDialog = CommandSheetState(
                    title = "Skrip Batch ADB / Shizuku (${pkgs.size} Aplikasi)",
                    description = "Salin atau bagikan skrip shell ini lalu jalankan melalui Wireless ADB, PC ADB (`adb shell`), atau terminal Shizuku untuk memblokir RUN_IN_BACKGROUND & BOOT_COMPLETED secara permanen.",
                    command = script
                )
            )
        }
    }

    fun showAdbCommandForApp(app: ManagedAppInfo) {
        val cmd = privilegeExecutor.buildDisableBackgroundCommands(app.packageName)
        _uiState.update {
            it.copy(
                commandDialog = CommandSheetState(
                    title = "Perintah Blokir Latar Belakang: ${app.appLabel}",
                    description = "Gunakan perintah ini di ADB Shell / Shizuku atau buka Setelan Baterai → Terbatas.",
                    command = cmd,
                    targetPackage = app.packageName
                )
            )
        }
    }

    // ---- Process & App Actions ----
    fun killProcess(process: ProcessItem) {
        viewModelScope.launch {
            val res = privilegeExecutor.killProcessByPid(process.pid, process.packageName)
            dao.insertLog(
                ActionLogEntity(
                    packageName = process.packageName,
                    actionType = "KILL_PID",
                    summary = "PID ${process.pid} (${process.appLabel}): ${res.title}",
                    success = res.success
                )
            )
            if (res.needsSystemSettingsFallback && res.adbCommand != null) {
                _uiState.update {
                    it.copy(
                        commandDialog = CommandSheetState(
                            title = res.title,
                            description = res.message,
                            command = res.adbCommand,
                            targetPackage = res.targetPackage
                        )
                    )
                }
            } else {
                _events.emit(UiEvent.ShowMessage(res.message))
            }
            refreshProcessesInternal()
        }
    }

    fun forceStopApp(app: ManagedAppInfo) {
        viewModelScope.launch {
            val res = privilegeExecutor.forceStopApp(app.packageName)
            dao.insertLog(
                ActionLogEntity(
                    packageName = app.packageName,
                    actionType = "FORCE_STOP",
                    summary = "${app.appLabel}: ${res.title}",
                    success = res.success
                )
            )
            if (res.needsSystemSettingsFallback && res.adbCommand != null) {
                _uiState.update {
                    it.copy(
                        commandDialog = CommandSheetState(
                            title = res.title,
                            description = res.message,
                            command = res.adbCommand,
                            targetPackage = app.packageName
                        )
                    )
                }
            } else {
                _events.emit(UiEvent.ShowMessage(res.message))
            }
            refreshProcessesInternal()
        }
    }

    fun toggleAppEnabled(app: ManagedAppInfo) {
        viewModelScope.launch {
            val res = privilegeExecutor.setAppDisabled(app.packageName, disable = app.isEnabled)
            dao.insertLog(
                ActionLogEntity(
                    packageName = app.packageName,
                    actionType = if (app.isEnabled) "DISABLE_APP" else "ENABLE_APP",
                    summary = "${app.appLabel}: ${res.title}",
                    success = res.success
                )
            )
            if (!res.success && res.adbCommand != null) {
                _uiState.update {
                    it.copy(
                        commandDialog = CommandSheetState(
                            title = res.title,
                            description = res.message,
                            command = res.adbCommand,
                            targetPackage = app.packageName
                        )
                    )
                }
            } else {
                _events.emit(UiEvent.ShowMessage(res.message))
                refreshPrivilegeAndApps()
            }
        }
    }

    fun clearAppCache(app: ManagedAppInfo) {
        viewModelScope.launch {
            val res = privilegeExecutor.clearAppCacheOrData(app.packageName)
            if (!res.success && res.adbCommand != null) {
                _uiState.update {
                    it.copy(
                        commandDialog = CommandSheetState(
                            title = res.title,
                            description = res.message,
                            command = res.adbCommand,
                            targetPackage = app.packageName
                        )
                    )
                }
            } else {
                _events.emit(UiEvent.ShowMessage(res.message))
            }
        }
    }

    fun togglePermission(app: ManagedAppInfo, permissionName: String, currentlyGranted: Boolean) {
        viewModelScope.launch {
            val res = privilegeExecutor.togglePermission(app.packageName, permissionName, grant = !currentlyGranted)
            if (!res.success && res.adbCommand != null) {
                _uiState.update {
                    it.copy(
                        commandDialog = CommandSheetState(
                            title = res.title,
                            description = res.message,
                            command = res.adbCommand,
                            targetPackage = app.packageName
                        )
                    )
                }
            } else {
                _events.emit(UiEvent.ShowMessage(res.message))
                refreshPrivilegeAndApps()
            }
        }
    }

    fun prepareApkExport(sourceApkPath: String) {
        pendingExportApkPath = sourceApkPath
    }

    fun completeApkExport(destinationUri: Uri) {
        val src = pendingExportApkPath ?: return
        pendingExportApkPath = null
        viewModelScope.launch {
            val res = privilegeExecutor.exportApkToUri(src, destinationUri)
            dao.insertLog(
                ActionLogEntity(
                    packageName = src.substringAfterLast('/'),
                    actionType = "EXPORT_APK",
                    summary = res.title,
                    success = res.success
                )
            )
            _events.emit(UiEvent.ShowMessage(res.message))
        }
    }

    fun shareAppApk(app: ManagedAppInfo) {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            val intent = privilegeExecutor.prepareShareApkIntent(app.appLabel, app.sourceApkPath)
            if (intent != null) {
                _events.emit(UiEvent.LaunchShareIntent(Intent.createChooser(intent, "${s.shareApkButton}: ${app.appLabel}")))
            } else {
                _events.emit(UiEvent.ShowMessage(s.shareApkFailedToast))
            }
        }
    }

    // ---- All-Unlocked Settings ----
    fun setTheme(theme: ThemePreference) = viewModelScope.launch { prefsRepo.setTheme(theme) }
    fun setLanguage(language: AppLanguage) = viewModelScope.launch { prefsRepo.setLanguage(language) }
    fun setRefreshInterval(ms: Int) = viewModelScope.launch { prefsRepo.setRefreshInterval(ms) }
    fun setTempUnit(unit: TempUnit) = viewModelScope.launch { prefsRepo.setTempUnit(unit) }
    fun setSizeUnit(unit: SizeUnit) = viewModelScope.launch { prefsRepo.setSizeUnit(unit) }
    fun setShowSystemApps(show: Boolean) = viewModelScope.launch { prefsRepo.setShowSystemApps(show) }
    fun setAutoForceStopOnRestrict(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoForceStopOnRestrict(enabled) }
    fun clearActionLogs() = viewModelScope.launch {
        dao.clearLogs()
        _events.emit(UiEvent.ShowMessage(resolveAppStrings(settings.value.language).logsClearedToast))
    }
}
