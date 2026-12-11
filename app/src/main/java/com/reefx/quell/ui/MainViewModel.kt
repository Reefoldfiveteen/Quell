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
import com.reefx.quell.data.system.AppPermissionMatch
import com.reefx.quell.data.system.GuardMonitorService
import com.reefx.quell.data.system.LockdownController
import com.reefx.quell.data.system.ManagedAppInfo
import com.reefx.quell.data.system.PermissionCategory
import com.reefx.quell.data.system.PrivilegeExecutor
import com.reefx.quell.data.system.PrivilegeMode
import com.reefx.quell.data.system.ProcessItem
import com.reefx.quell.data.system.ShizukuBridge
import com.reefx.quell.data.system.ShizukuStatus
import com.reefx.quell.data.system.SystemTelemetry
import com.reefx.quell.data.system.SystemTelemetryReader
import com.reefx.quell.ui.components.AppIconMemoryCache
import com.reefx.quell.ui.components.CommandSheetState
import com.reefx.quell.ui.i18n.AppLanguage
import com.reefx.quell.ui.i18n.resolveAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.withContext

enum class AppFilter(val label: String) {
    ALL("Semua"),
    USER("Pengguna"),
    SYSTEM("Sistem"),
    AUTO_START("Auto-Start"),
    RESTRICTED("Dibatasi"),
    FROZEN("Dibekukan")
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

data class LockdownUiState(
    val isActive: Boolean = false,
    val isTransitioning: Boolean = false,
    val isSuspending: Boolean = true,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0,
    val whitelistedPackages: Set<String> = emptySet(),
    val suspendedCount: Int = 0,
    val safeListPackages: Set<String> = emptySet(),
    val showSelectorSheet: Boolean = false,
    val showExitConfirmDialog: Boolean = false
)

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
    val showSystemProcesses: Boolean = false,
    val isLoadingApps: Boolean = true,
    val apps: List<ManagedAppInfo> = emptyList(),
    val appQuery: String = "",
    val appFilter: AppFilter = AppFilter.USER,
    val appSort: AppSort = AppSort.NAME,
    val selectedBatchPackages: Set<String> = emptySet(),
    val selectedPermissionCategory: PermissionCategory = PermissionCategory.AUTO_START,
    val permissionStatusFilter: PermissionStatusFilter = PermissionStatusFilter.ALL,
    val permissionMatches: List<AppPermissionMatch> = emptyList(),
    val isLoadingPermissions: Boolean = false,
    val guardQuery: String = "",
    val guardShowOnlyAutoStart: Boolean = false,
    val inspectedAppPackage: String? = null,
    val inspectedAppDetail: ManagedAppInfo? = null,
    val isLoadingAppDetail: Boolean = false,
    val commandDialog: CommandSheetState? = null,
    val isSweeping: Boolean = false,
    val isOptimizingRam: Boolean = false,
    val isGuardServiceRunning: Boolean = false,
    val quellRamBytes: Long = 0L,
    val quellIconCacheKb: Int = 0,
    val deepFrozenPackages: Set<String> = emptySet(),
    val lockdown: LockdownUiState = LockdownUiState()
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
    val lockdownController = LockdownController(application, privilegeExecutor)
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
    private val ownPackageName: String = application.packageName

    @Volatile
    private var isUiForeground: Boolean = true

    @Volatile
    private var activeTabRoute: String = "monitor"

    private val telemetryActiveFlow = MutableStateFlow(true)

    private var inspectJob: Job? = null
    private var permissionsJob: Job? = null

    private fun updateTelemetryActiveState() {
        telemetryActiveFlow.value = isUiForeground
    }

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
        observeGuardServiceStatus()
        observeLockdownStatus()
        refreshPrivilegeAndApps(checkStartupPrompt = true)
        observePolicyChanges()
        startTelemetryLoop()
    }

    private fun observeLockdownStatus() {
        lockdownController.readSnapshot()
        viewModelScope.launch {
            LockdownController.sharedState.collectLatest { snap ->
                _uiState.update { state ->
                    state.copy(
                        lockdown = state.lockdown.copy(
                            isActive = snap.isActive,
                            whitelistedPackages = snap.whitelistedPackages,
                            suspendedCount = snap.suspendedByLockdown.size,
                            safeListPackages = snap.safeListPackages
                        )
                    )
                }
            }
        }
    }

    private fun observeGuardServiceStatus() {
        viewModelScope.launch {
            GuardMonitorService.isRunning.collectLatest { running ->
                _uiState.update { it.copy(isGuardServiceRunning = running) }
            }
        }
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
                        inspectedAppDetail = state.inspectedAppDetail?.let { detail ->
                            detail.copy(backgroundPolicy = map[detail.packageName])
                        },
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
            while (isActive) {
                // Park at 0.0% CPU only while Quell is in the background;
                // keep CPU & RAM telemetry strictly realtime per second while foregrounded.
                telemetryActiveFlow.first { it }

                val snapshot = telemetryReader.readSnapshot()
                val netDownKb = snapshot.netRxBytesPerSec / 1024f
                val netUpKb = snapshot.netTxBytesPerSec / 1024f

                _uiState.update { state ->
                    state.copy(
                        telemetry = snapshot,
                        cpuHistory = (state.cpuHistory + snapshot.cpuUsagePercent).takeLast(20),
                        ramHistory = (state.ramHistory + (snapshot.ramUsedFraction * 100f)).takeLast(20),
                        netDownHistory = (state.netDownHistory + netDownKb).takeLast(20),
                        netUpHistory = (state.netUpHistory + netUpKb).takeLast(20)
                    )
                }

                delay(settings.value.refreshIntervalMs.coerceIn(500, 5000).toLong())
            }
        }
    }

    fun refreshPrivilegeAndApps(
        checkStartupPrompt: Boolean = false,
        showLoadingSpinner: Boolean = true
    ) {
        viewModelScope.launch {
            if (showLoadingSpinner) {
                _uiState.update { it.copy(isLoadingApps = true) }
            }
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

            if (checkStartupPrompt &&
                (persistedSettings.guardServiceEnabled || GuardMonitorService.isKeepAliveEnabled(getApplication())) &&
                !GuardMonitorService.isRunning.value
            ) {
                GuardMonitorService.startByUser(getApplication())
            }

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
                    isLoadingApps = false,
                    isGuardServiceRunning = GuardMonitorService.isRunning.value,
                    deepFrozenPackages = privilegeExecutor.getDeepFrozenPackages()
                )
            }
            if (activeTabRoute == "monitor" || activeTabRoute == "guard") {
                refreshProcessesInternal()
            } else if (activeTabRoute == "permissions") {
                loadPermissionsTabInternal()
            }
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

    fun onActiveTabChanged(route: String) {
        activeTabRoute = route
        updateTelemetryActiveState()
        when (route) {
            "permissions" -> loadPermissionsTabInternal()
            "settings" -> {
                permissionsJob?.cancel()
                _uiState.update { it.copy(permissionMatches = emptyList(), isLoadingPermissions = false) }
                refreshOwnMemoryUsage()
            }
            "monitor", "guard" -> {
                permissionsJob?.cancel()
                _uiState.update { it.copy(permissionMatches = emptyList(), isLoadingPermissions = false) }
                if (_uiState.value.apps.isNotEmpty()) {
                    viewModelScope.launch { refreshProcessesInternal() }
                }
            }
            else -> {
                permissionsJob?.cancel()
                _uiState.update { it.copy(permissionMatches = emptyList(), isLoadingPermissions = false) }
            }
        }
    }

    /**
     * Parks UI telemetry coroutine at 0.0% CPU while Quell is paused.
     */
    fun onAppPaused() {
        isUiForeground = false
        updateTelemetryActiveState()
    }

    /**
     * Aggressively releases Quell's UI bitmap cache & transient lists when backgrounded,
     * keeping Quell's resident RAM minimal while GuardMonitorService stays Keep-Alive.
     */
    fun onAppStopped() {
        isUiForeground = false
        updateTelemetryActiveState()
        inspectJob?.cancel()
        permissionsJob?.cancel()
        AppIconMemoryCache.clear()
        _uiState.update {
            it.copy(
                processes = emptyList(),
                permissionMatches = emptyList(),
                isLoadingPermissions = false,
                inspectedAppDetail = null,
                isLoadingAppDetail = false,
                cpuHistory = emptyList(),
                ramHistory = emptyList(),
                netDownHistory = emptyList(),
                netUpHistory = emptyList()
            )
        }
    }

    /**
     * Called when Quell returns to foreground: resumes telemetry if on Monitor tab,
     * refreshes Shizuku status, and restores the active tab's live data.
     */
    fun onAppResumed() {
        isUiForeground = true
        updateTelemetryActiveState()
        ShizukuBridge.refreshStatus()
        lockdownController.readSnapshot()
        _uiState.update { it.copy(deepFrozenPackages = privilegeExecutor.getDeepFrozenPackages()) }
        viewModelScope.launch {
            when (activeTabRoute) {
                "monitor", "guard" -> {
                    if (_uiState.value.apps.isNotEmpty()) refreshProcessesInternal()
                }
                "permissions" -> loadPermissionsTabInternal()
                "settings" -> refreshOwnMemoryUsage()
            }
            val openPkg = _uiState.value.inspectedAppPackage
            if (openPkg != null && _uiState.value.inspectedAppDetail == null) {
                inspectApp(openPkg)
            }
        }
    }

    fun refreshOwnMemoryUsage() {
        viewModelScope.launch {
            val pss = withContext(Dispatchers.IO) { telemetryReader.readOwnAppPssBytes() }
            val cacheKb = AppIconMemoryCache.currentSizeKb()
            _uiState.update { it.copy(quellRamBytes = pss, quellIconCacheKb = cacheKb) }
        }
    }

    fun trimQuellMemory() {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            AppIconMemoryCache.clear()
            _uiState.update {
                it.copy(
                    cpuHistory = it.cpuHistory.takeLast(8),
                    ramHistory = it.ramHistory.takeLast(8),
                    netDownHistory = it.netDownHistory.takeLast(8),
                    netUpHistory = it.netUpHistory.takeLast(8),
                    permissionMatches = if (activeTabRoute == "permissions") it.permissionMatches else emptyList()
                )
            }
            val pss = withContext(Dispatchers.IO) {
                Runtime.getRuntime().gc()
                delay(180L)
                telemetryReader.readOwnAppPssBytes()
            }
            _uiState.update {
                it.copy(
                    quellRamBytes = pss,
                    quellIconCacheKb = AppIconMemoryCache.currentSizeKb()
                )
            }
            _events.emit(UiEvent.ShowMessage(s.quellRamTrimmedToast))
        }
    }

    private fun loadPermissionsTabInternal() {
        permissionsJob?.cancel()
        val apps = _uiState.value.apps
        val cat = _uiState.value.selectedPermissionCategory
        if (apps.isEmpty()) return
        permissionsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPermissions = true) }
            val matches = inspector.loadPermissionsForCategory(apps, cat)
            _uiState.update {
                it.copy(
                    permissionMatches = matches,
                    isLoadingPermissions = false
                )
            }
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
    fun updatePermissionCategory(cat: PermissionCategory) {
        _uiState.update { it.copy(selectedPermissionCategory = cat) }
        if (activeTabRoute == "permissions") {
            loadPermissionsTabInternal()
        }
    }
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

    fun inspectApp(packageName: String?) {
        inspectJob?.cancel()
        if (packageName == null) {
            _uiState.update {
                it.copy(
                    inspectedAppPackage = null,
                    inspectedAppDetail = null,
                    isLoadingAppDetail = false
                )
            }
            return
        }
        val baseApp = _uiState.value.apps.firstOrNull { it.packageName == packageName }
        _uiState.update {
            it.copy(
                inspectedAppPackage = packageName,
                inspectedAppDetail = baseApp,
                isLoadingAppDetail = baseApp != null
            )
        }
        if (baseApp != null) {
            inspectJob = viewModelScope.launch {
                val detailed = inspector.loadAppFullDetail(baseApp)
                _uiState.update { state ->
                    if (state.inspectedAppPackage == packageName) {
                        state.copy(inspectedAppDetail = detailed, isLoadingAppDetail = false)
                    } else state
                }
            }
        }
    }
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
            val strictMode = settings.value.strictGuardMode
            val semiFreeze = settings.value.semiFreezeMode
            val result = privilegeExecutor.applyBackgroundRestriction(
                packageName = app.packageName,
                restrict = restrict,
                blockBoot = blockBoot,
                deepSleep = deepSleep,
                forceStop = autoForceStop,
                strictMode = strictMode,
                semiFreeze = semiFreeze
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
                if (privilegeExecutor.isMarkedDeepFreeze(app.packageName)) {
                    privilegeExecutor.setDeepFreeze(app.packageName, freeze = false)
                    _uiState.update { state ->
                        state.copy(
                            deepFrozenPackages = privilegeExecutor.getDeepFrozenPackages(),
                            apps = state.apps.map { item ->
                                if (item.packageName == app.packageName) item.copy(isEnabled = true) else item
                            },
                            inspectedAppDetail = state.inspectedAppDetail?.let { detail ->
                                if (detail.packageName == app.packageName) detail.copy(isEnabled = true) else detail
                            }
                        )
                    }
                }
            }

            dao.insertLog(
                ActionLogEntity(
                    packageName = app.packageName,
                    actionType = if (restrict) "BLOCK_BG_START" else "ALLOW_BG_START",
                    summary = "${app.appLabel}: ${result.title}",
                    success = result.success
                )
            )

            if (restrict && result.success && autoForceStop) {
                _uiState.update { state ->
                    state.copy(
                        processes = state.processes.filterNot { !it.isLinuxRawProcess && it.packageName == app.packageName }
                    )
                }
            }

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
            delay(250)
            refreshProcessesInternal()
        }
    }

    fun sweepAllRestrictedApps() {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            val restricted = policies.value.filter { it.restrictBackground }
            val deepFrozen = privilegeExecutor.getDeepFrozenPackages()
            if (restricted.isEmpty() && deepFrozen.isEmpty()) {
                _events.emit(UiEvent.ShowMessage(s.noGuardAppsToast))
                return@launch
            }
            _uiState.update { it.copy(isSweeping = true) }
            val now = System.currentTimeMillis()
            val pkgs = restricted.map { it.packageName }
            val guardCount = if (pkgs.isNotEmpty()) {
                privilegeExecutor.batchEnforceBackgroundGuard(
                    packages = pkgs,
                    forceStop = true,
                    strictMode = settings.value.strictGuardMode,
                    semiFreeze = settings.value.semiFreezeMode
                )
            } else 0
            val refrozenCount = privilegeExecutor.reFreezeDeepFrozenPackages()
            val totalCount = (pkgs + deepFrozen).distinct().size.coerceAtLeast(guardCount.coerceAtLeast(refrozenCount))
            pkgs.forEach { pkg ->
                dao.incrementSweepCount(pkg, now)
            }
            dao.insertLog(
                ActionLogEntity(
                    packageName = "batch_sweep",
                    actionType = "BG_SWEEP",
                    summary = "${s.sweepSuccessPrefix} $totalCount ${s.sweepSuccessSuffix}",
                    success = true
                )
            )
            val stoppedSet = (pkgs + deepFrozen).toSet()
            _uiState.update { state ->
                state.copy(
                    isSweeping = false,
                    deepFrozenPackages = privilegeExecutor.getDeepFrozenPackages(),
                    apps = if (deepFrozen.isEmpty()) state.apps else state.apps.map { item ->
                        if (deepFrozen.contains(item.packageName)) item.copy(isEnabled = false, isStopped = true) else item
                    },
                    processes = state.processes.filterNot { !it.isLinuxRawProcess && stoppedSet.contains(it.packageName) }
                )
            }
            _events.emit(UiEvent.ShowMessage("${s.sweepSuccessPrefix} $totalCount ${s.sweepSuccessSuffix}"))
            delay(250)
            refreshProcessesInternal()
        }
    }

    fun applyBatchBackgroundRestrict() {
        val selected = _uiState.value.selectedBatchPackages.toList()
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val appsMap = _uiState.value.apps.associateBy { it.packageName }
            val now = System.currentTimeMillis()
            val strictMode = settings.value.strictGuardMode
            val semiFreeze = settings.value.semiFreezeMode
            privilegeExecutor.batchEnforceBackgroundGuard(
                packages = selected,
                forceStop = true,
                strictMode = strictMode,
                semiFreeze = semiFreeze
            )
            selected.forEach { pkg ->
                val app = appsMap[pkg] ?: return@forEach
                dao.upsertPolicy(
                    BackgroundPolicyEntity(
                        packageName = pkg,
                        appLabel = app.appLabel,
                        restrictBackground = true,
                        blockBootAutoStart = true,
                        deepSleepBucket = true,
                        executionMethod = _uiState.value.privilegeMode.name,
                        updatedAt = now,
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
            val script = privilegeExecutor.buildBatchBackgroundGuardScript(
                packages = selected,
                strictMode = strictMode,
                semiFreeze = semiFreeze
            )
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
            delay(250)
            refreshProcessesInternal()
        }
    }

    fun openBatchAdbScriptDialog() {
        val pkgs = policies.value.filter { it.restrictBackground }.map { it.packageName }
        val script = privilegeExecutor.buildBatchBackgroundGuardScript(
            packages = pkgs,
            strictMode = settings.value.strictGuardMode,
            semiFreeze = settings.value.semiFreezeMode
        )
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
        val cmd = privilegeExecutor.buildDisableBackgroundCommands(
            packageName = app.packageName,
            strictMode = settings.value.strictGuardMode,
            semiFreeze = settings.value.semiFreezeMode
        )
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

    fun optimizeDeviceRam() {
        if (_uiState.value.isOptimizingRam) return
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            _uiState.update { it.copy(isOptimizingRam = true) }
            // Also trim Quell's own bitmap cache first
            AppIconMemoryCache.trimToHalf()

            val restrictedPkgs = policies.value.filter { it.restrictBackground }.map { it.packageName }
            val userRunningPkgs = _uiState.value.processes
                .asSequence()
                .filter { !it.isLinuxRawProcess && !it.isSystem && it.packageName != ownPackageName }
                .map { it.packageName }
                .distinct()
                .toList()

            val (freedKb, sweptCount) = privilegeExecutor.optimizeDeviceRam(
                restrictedPackages = restrictedPkgs,
                otherUserPackages = userRunningPkgs,
                strictMode = settings.value.strictGuardMode,
                semiFreeze = settings.value.semiFreezeMode
            )

            val freshSnapshot = telemetryReader.readSnapshot()
            val msg = if (freedKb >= 1024L) {
                val formatted = FormatUtils.formatBytes(freedKb * 1024L, settings.value.sizeUnit)
                "${s.ramCleanedPrefix} $formatted ($sweptCount app)"
            } else {
                s.ramCleanedNoDelta
            }
            dao.insertLog(
                ActionLogEntity(
                    packageName = "ram_cleaner",
                    actionType = "RAM_CLEAN",
                    summary = msg,
                    success = true
                )
            )
            _uiState.update {
                it.copy(
                    isOptimizingRam = false,
                    telemetry = freshSnapshot
                )
            }
            _events.emit(UiEvent.ShowMessage(msg))
            refreshProcessesInternal()
        }
    }

    fun setGuardServiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            prefsRepo.setGuardServiceEnabled(enabled)
            if (enabled) {
                privilegeExecutor.whitelistQuellKeepAlive()
                GuardMonitorService.startByUser(getApplication())
                _events.emit(UiEvent.ShowMessage(s.guardServiceStartedToast))
            } else {
                GuardMonitorService.stopByUser(getApplication())
                _events.emit(UiEvent.ShowMessage(s.guardServiceStoppedToast))
            }
        }
    }

    fun setSemiFreezeMode(enabled: Boolean) {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            prefsRepo.setSemiFreezeMode(enabled)
            val restrictedPkgs = policies.value.filter { it.restrictBackground }.map { it.packageName }
            if (restrictedPkgs.isNotEmpty() && privilegeExecutor.hasActivePrivilege()) {
                if (enabled) {
                    privilegeExecutor.batchEnforceBackgroundGuard(
                        packages = restrictedPkgs,
                        forceStop = true,
                        strictMode = settings.value.strictGuardMode,
                        semiFreeze = true,
                        forceReapplySemiFreeze = true
                    )
                    _events.emit(UiEvent.ShowMessage(s.semiFreezeEnabledToast))
                } else {
                    privilegeExecutor.restoreSemiFreezeForPackages(restrictedPkgs)
                    _events.emit(UiEvent.ShowMessage(s.semiFreezeDisabledToast))
                }
                refreshProcessesInternal()
            }
        }
    }

    fun setGuardWatchdogIntervalMin(minutes: Int) {
        viewModelScope.launch {
            prefsRepo.setGuardWatchdogIntervalMin(minutes)
            GuardMonitorService.reloadConfigIfRunning(getApplication())
        }
    }

    fun setStrictGuardMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setStrictGuardMode(enabled)
            if (enabled && privilegeExecutor.hasActivePrivilege()) {
                val restrictedPkgs = policies.value.filter { it.restrictBackground }.map { it.packageName }
                if (restrictedPkgs.isNotEmpty()) {
                    privilegeExecutor.batchEnforceBackgroundGuard(
                        packages = restrictedPkgs,
                        forceStop = true,
                        strictMode = true,
                        semiFreeze = settings.value.semiFreezeMode
                    )
                    refreshProcessesInternal()
                }
            }
        }
    }

    // ---- Quell Lockdown Mode (Whitelist Default-Deny) ----
    fun openLockdownSheet() {
        lockdownController.readSnapshot()
        _uiState.update { it.copy(lockdown = it.lockdown.copy(showSelectorSheet = true)) }
    }

    fun dismissLockdownSheet() {
        if (_uiState.value.lockdown.isTransitioning) return
        _uiState.update { it.copy(lockdown = it.lockdown.copy(showSelectorSheet = false)) }
    }

    fun toggleLockdownWhitelist(packageName: String) {
        viewModelScope.launch {
            val snap = lockdownController.toggleWhitelistPackageLive(packageName)
            _uiState.update { state ->
                state.copy(
                    lockdown = state.lockdown.copy(
                        whitelistedPackages = snap.whitelistedPackages,
                        suspendedCount = snap.suspendedByLockdown.size,
                        safeListPackages = snap.safeListPackages
                    )
                )
            }
        }
    }

    fun clearLockdownWhitelist() {
        viewModelScope.launch {
            val snap = withContext(Dispatchers.IO) {
                lockdownController.setWhitelistedPackages(emptySet())
            }
            _uiState.update { state ->
                state.copy(lockdown = state.lockdown.copy(whitelistedPackages = snap.whitelistedPackages))
            }
        }
    }

    fun onToggleLockdownMaster(enable: Boolean) {
        if (enable) {
            activateLockdown()
        } else {
            requestExitLockdown()
        }
    }

    fun activateLockdown() {
        if (_uiState.value.lockdown.isTransitioning) return
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            privilegeExecutor.detectPrivilegeMode(forceRefresh = true)
            if (!privilegeExecutor.hasActivePrivilege()) {
                _events.emit(UiEvent.ShowMessage(s.lockdownNeedPrivilegeToast))
                openPrivilegePrompt()
                return@launch
            }
            _uiState.update {
                it.copy(
                    lockdown = it.lockdown.copy(
                        isTransitioning = true,
                        isSuspending = true,
                        progressCurrent = 0,
                        progressTotal = 0
                    )
                )
            }
            val result = lockdownController.enterLockdown { cur, tot ->
                _uiState.update {
                    it.copy(
                        lockdown = it.lockdown.copy(
                            progressCurrent = cur,
                            progressTotal = tot
                        )
                    )
                }
            }
            dao.insertLog(
                ActionLogEntity(
                    packageName = "quell_lockdown",
                    actionType = "LOCKDOWN_ON",
                    summary = "${s.lockdownActivatedToastPrefix} ${result.affectedCount} ${s.lockdownActivatedToastSuffix}",
                    success = result.success
                )
            )
            _uiState.update {
                it.copy(
                    lockdown = it.lockdown.copy(
                        isTransitioning = false,
                        showSelectorSheet = false
                    )
                )
            }
            if (result.success) {
                _events.emit(UiEvent.ShowMessage("${s.lockdownActivatedToastPrefix} ${result.affectedCount} ${s.lockdownActivatedToastSuffix}"))
                lockdownController.launchLockdownHomeDisplay()
            } else if (result.needsPrivilege) {
                _events.emit(UiEvent.ShowMessage(s.lockdownNeedPrivilegeToast))
                openPrivilegePrompt()
            }
        }
    }

    fun requestExitLockdown() {
        if (_uiState.value.lockdown.isTransitioning) return
        _uiState.update { it.copy(lockdown = it.lockdown.copy(showExitConfirmDialog = true)) }
    }

    fun dismissExitLockdownConfirm() {
        _uiState.update { it.copy(lockdown = it.lockdown.copy(showExitConfirmDialog = false)) }
    }

    fun confirmExitLockdown() {
        if (_uiState.value.lockdown.isTransitioning) return
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            _uiState.update {
                it.copy(
                    lockdown = it.lockdown.copy(
                        showExitConfirmDialog = false,
                        isTransitioning = true,
                        isSuspending = false,
                        progressCurrent = 0,
                        progressTotal = 0
                    )
                )
            }
            val result = lockdownController.exitLockdown { cur, tot ->
                _uiState.update {
                    it.copy(
                        lockdown = it.lockdown.copy(
                            progressCurrent = cur,
                            progressTotal = tot
                        )
                    )
                }
            }
            val msg = if (result.needsPrivilege) {
                s.lockdownExitedNoPrivToast
            } else {
                "${s.lockdownExitedToastPrefix} ${result.affectedCount} ${s.lockdownExitedToastSuffix}"
            }
            dao.insertLog(
                ActionLogEntity(
                    packageName = "quell_lockdown",
                    actionType = "LOCKDOWN_OFF",
                    summary = msg,
                    success = result.success
                )
            )
            _uiState.update {
                it.copy(lockdown = it.lockdown.copy(isTransitioning = false))
            }
            _events.emit(UiEvent.ShowMessage(msg))
            refreshProcessesInternal()
        }
    }

    fun openLockdownHomeDisplay() {
        lockdownController.launchLockdownHomeDisplay()
    }

    // ---- Process & App Actions ----
    fun killProcess(process: ProcessItem) {
        viewModelScope.launch {
            val isDeepFrozenPkg = !process.isLinuxRawProcess && privilegeExecutor.isMarkedDeepFreeze(process.packageName)
            val isRestrictedPkg = !process.isLinuxRawProcess && policies.value.any {
                it.packageName == process.packageName && it.restrictBackground
            }
            val res = when {
                isDeepFrozenPkg -> privilegeExecutor.setDeepFreeze(process.packageName, freeze = true)
                isRestrictedPkg -> privilegeExecutor.applyBackgroundRestriction(
                    packageName = process.packageName,
                    restrict = true,
                    blockBoot = true,
                    deepSleep = true,
                    forceStop = true,
                    strictMode = settings.value.strictGuardMode,
                    semiFreeze = settings.value.semiFreezeMode
                )
                else -> privilegeExecutor.killProcessByPid(process.pid, process.packageName)
            }
            dao.insertLog(
                ActionLogEntity(
                    packageName = process.packageName,
                    actionType = if (isDeepFrozenPkg) "DEEP_FREEZE_ON" else "KILL_PID",
                    summary = "PID ${process.pid} (${process.appLabel}): ${res.title}",
                    success = res.success
                )
            )
            if (res.success && !res.needsSystemSettingsFallback) {
                _uiState.update { state ->
                    state.copy(
                        apps = if (isDeepFrozenPkg) {
                            state.apps.map { item ->
                                if (item.packageName == process.packageName) item.copy(isEnabled = false, isStopped = true) else item
                            }
                        } else state.apps,
                        processes = state.processes.filterNot {
                            it.pid == process.pid || (!process.isLinuxRawProcess && it.packageName == process.packageName)
                        }
                    )
                }
            }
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
            delay(300)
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
        toggleDeepFreeze(app)
    }

    fun toggleDeepFreeze(app: ManagedAppInfo) {
        viewModelScope.launch {
            val willFreeze = app.isEnabled
            val res = privilegeExecutor.setDeepFreeze(app.packageName, freeze = willFreeze)
            dao.insertLog(
                ActionLogEntity(
                    packageName = app.packageName,
                    actionType = if (willFreeze) "DEEP_FREEZE_ON" else "DEEP_FREEZE_OFF",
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
                if (res.success) {
                    _uiState.update { state ->
                        state.copy(
                            deepFrozenPackages = privilegeExecutor.getDeepFrozenPackages(),
                            apps = state.apps.map { item ->
                                if (item.packageName == app.packageName) {
                                    item.copy(
                                        isEnabled = !willFreeze,
                                        isStopped = if (willFreeze) true else item.isStopped
                                    )
                                } else item
                            },
                            inspectedAppDetail = state.inspectedAppDetail?.let { detail ->
                                if (detail.packageName == app.packageName) {
                                    detail.copy(
                                        isEnabled = !willFreeze,
                                        isStopped = if (willFreeze) true else detail.isStopped
                                    )
                                } else detail
                            },
                            processes = if (willFreeze) {
                                state.processes.filterNot { !it.isLinuxRawProcess && it.packageName == app.packageName }
                            } else state.processes
                        )
                    }
                }
                _events.emit(UiEvent.ShowMessage(res.message))
                delay(250)
                refreshProcessesInternal()
            }
        }
    }

    fun pinUnfreezeShortcut(app: ManagedAppInfo) {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            val ok = privilegeExecutor.pinUnfreezeShortcutToHome(app.packageName, app.appLabel)
            _events.emit(UiEvent.ShowMessage(if (ok) s.pinShortcutSentToast else s.pinShortcutUnsupportedToast))
        }
    }

    fun launchAppSmart(packageName: String) {
        viewModelScope.launch {
            val s = resolveAppStrings(settings.value.language)
            val launched = privilegeExecutor.unfreezeAndLaunchApp(packageName)
            if (launched) {
                _uiState.update { state ->
                    state.copy(
                        apps = state.apps.map { item ->
                            if (item.packageName == packageName) item.copy(isEnabled = true) else item
                        },
                        inspectedAppDetail = state.inspectedAppDetail?.let { detail ->
                            if (detail.packageName == packageName) detail.copy(isEnabled = true) else detail
                        }
                    )
                }
            } else {
                _events.emit(UiEvent.ShowMessage(s.noLaunchActivityToast))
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
                if (_uiState.value.inspectedAppPackage == app.packageName) {
                    val base = _uiState.value.apps.firstOrNull { it.packageName == app.packageName } ?: app
                    val updated = inspector.loadAppFullDetail(base)
                    _uiState.update { state ->
                        state.copy(
                            inspectedAppDetail = updated,
                            apps = state.apps.map { item ->
                                if (item.packageName == app.packageName) {
                                    item.copy(
                                        permissionCount = updated.permissionCount,
                                        grantedPermissionCount = updated.grantedPermissionCount
                                    )
                                } else item
                            }
                        )
                    }
                }
                if (activeTabRoute == "permissions") {
                    loadPermissionsTabInternal()
                }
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
