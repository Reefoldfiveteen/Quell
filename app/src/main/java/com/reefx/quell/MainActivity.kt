package com.reefx.quell

import android.Manifest
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.core.content.ContextCompat
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reefx.quell.data.system.ShizukuBridge
import com.reefx.quell.ui.MainViewModel
import com.reefx.quell.ui.UiEvent
import com.reefx.quell.ui.components.AdbCommandDialog
import com.reefx.quell.ui.components.AppDetailSheet
import com.reefx.quell.ui.components.AppIconMemoryCache
import com.reefx.quell.ui.components.LockdownExitConfirmDialog
import com.reefx.quell.ui.components.LockdownSelectorSheet
import com.reefx.quell.ui.components.PrivilegePromptDialog
import com.reefx.quell.ui.i18n.AppStrings
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.i18n.resolveAppStrings
import com.reefx.quell.ui.i18n.resolveEffectiveLanguage
import com.reefx.quell.ui.screens.AppsScreen
import com.reefx.quell.ui.screens.BackgroundGuardScreen
import com.reefx.quell.ui.screens.MonitorScreen
import com.reefx.quell.ui.screens.PermissionsScreen
import com.reefx.quell.ui.screens.SettingsScreen
import com.reefx.quell.ui.theme.QuellIcons
import com.reefx.quell.ui.theme.SysPulseTheme
import kotlinx.coroutines.launch

private enum class MainTab(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    MONITOR("monitor", QuellIcons.MonitorHeart, QuellIcons.MonitorHeart),
    APPS("apps", QuellIcons.Apps, QuellIcons.Apps),
    GUARD("guard", QuellIcons.Shield, QuellIcons.ShieldOutlined),
    PERMISSIONS("permissions", QuellIcons.Security, QuellIcons.Security),
    SETTINGS("settings", QuellIcons.Tune, QuellIcons.Tune);

    fun label(s: AppStrings): String = when (this) {
        MONITOR -> s.navMonitor
        APPS -> s.navApps
        GUARD -> s.navGuard
        PERMISSIONS -> s.navPermissions
        SETTINGS -> s.navSettings
    }
}

class MainActivity : ComponentActivity() {
    private val openLockdownSheetTrigger = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(EXTRA_OPEN_LOCKDOWN_SHEET, false) == true) {
            openLockdownSheetTrigger.value = true
        }
        setContent {
            SysPulseApp(
                openLockdownSheetExternal = openLockdownSheetTrigger.value,
                onConsumeOpenLockdownSheet = { openLockdownSheetTrigger.value = false }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_LOCKDOWN_SHEET, false)) {
            openLockdownSheetTrigger.value = true
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.refreshStatus()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            AppIconMemoryCache.clear()
        }
    }

    companion object {
        const val EXTRA_OPEN_LOCKDOWN_SHEET = "com.reefx.quell.extra.OPEN_LOCKDOWN_SHEET"
    }
}

@Composable
fun SysPulseApp(
    viewModel: MainViewModel = viewModel(),
    openLockdownSheetExternal: Boolean = false,
    onConsumeOpenLockdownSheet: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val logs by viewModel.recentLogs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onAppResumed()
                Lifecycle.Event.ON_PAUSE -> viewModel.onAppPaused()
                Lifecycle.Event.ON_STOP -> viewModel.onAppStopped()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Start GuardMonitorService regardless; notification displays cleanly when granted
        viewModel.setGuardServiceEnabled(true)
    }

    var currentTab by rememberSaveable { mutableStateOf(MainTab.MONITOR) }

    LaunchedEffect(currentTab) {
        viewModel.onActiveTabChanged(currentTab.route)
    }

    LaunchedEffect(openLockdownSheetExternal) {
        if (openLockdownSheetExternal) {
            viewModel.openLockdownSheet()
            onConsumeOpenLockdownSheet()
        }
    }

    // Back press on secondary tabs returns to Monitor tab cleanly
    BackHandler(enabled = currentTab != MainTab.MONITOR) {
        currentTab = MainTab.MONITOR
    }

    // Zero-permission SAF APK exporter
    val exportApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { uri ->
        if (uri != null) {
            viewModel.completeApkExport(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.text)
                }
                is UiEvent.LaunchShareIntent -> {
                    runCatching { context.startActivity(event.intent) }
                }
            }
        }
    }

    val restrictedCount = remember(state.apps) { state.apps.count { it.isBackgroundRestricted } }
    val inspectedApp = remember(state.inspectedAppPackage, state.apps) {
        state.inspectedAppPackage?.let { pkg -> state.apps.firstOrNull { it.packageName == pkg } }
    }

    val strings = remember(settings.language) { resolveAppStrings(settings.language) }
    val effectiveLang = remember(settings.language) { resolveEffectiveLanguage(settings.language) }
    val layoutDirection = if (effectiveLang.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalAppStrings provides strings,
        LocalLayoutDirection provides layoutDirection
    ) {
        SysPulseTheme(themePreference = settings.theme) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 680.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    val tabLabel = tab.label(strings)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        modifier = Modifier.testTag("nav_${tab.route}"),
                                        icon = {
                                            TabIconWithBadge(
                                                tab = tab,
                                                label = tabLabel,
                                                selected = selected,
                                                restrictedCount = restrictedCount
                                            )
                                        },
                                        label = { Text(tabLabel, maxLines = 1) }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .statusBarsPadding()
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    val tabLabel = tab.label(strings)
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        modifier = Modifier.testTag("nav_rail_${tab.route}"),
                                        icon = {
                                            TabIconWithBadge(
                                                tab = tab,
                                                label = tabLabel,
                                                selected = selected,
                                                restrictedCount = restrictedCount
                                            )
                                        },
                                        label = { Text(tabLabel, maxLines = 1) }
                                    )
                                }
                            }
                        }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 860.dp)
                        ) {
                            when (currentTab) {
                                MainTab.MONITOR -> MonitorScreen(
                                    state = state,
                                    settings = settings,
                                    onProcessQueryChange = viewModel::updateProcessQuery,
                                    onToggleSystemProcesses = viewModel::toggleShowSystemProcesses,
                                    onRefreshProcesses = viewModel::refreshProcessesNow,
                                    onKillProcess = viewModel::killProcess,
                                    onInspectPackage = { pkg -> viewModel.inspectApp(pkg) },
                                    onOpenPrivilegePrompt = viewModel::openPrivilegePrompt,
                                    onOptimizeRam = viewModel::optimizeDeviceRam,
                                    onToggleLockdownMaster = viewModel::onToggleLockdownMaster,
                                    onOpenLockdownSelector = viewModel::openLockdownSheet,
                                    onOpenLockdownDisplay = viewModel::openLockdownHomeDisplay,
                                    onRequestExitLockdown = viewModel::requestExitLockdown
                                )

                                MainTab.APPS -> AppsScreen(
                                    state = state,
                                    settings = settings,
                                    onQueryChange = viewModel::updateAppQuery,
                                    onFilterChange = viewModel::updateAppFilter,
                                    onSortChange = viewModel::updateAppSort,
                                    onRefresh = { viewModel.refreshPrivilegeAndApps() },
                                    onInspectApp = { app -> viewModel.inspectApp(app.packageName) },
                                    onToggleBatchSelect = viewModel::toggleBatchSelection,
                                    onClearBatchSelection = viewModel::clearBatchSelection,
                                    onApplyBatchRestrict = viewModel::applyBatchBackgroundRestrict,
                                    onQuickToggleBgRestrict = { app ->
                                        viewModel.setBackgroundRestriction(
                                            app = app,
                                            restrict = !app.isBackgroundRestricted,
                                            showAdbDialogOnNonRoot = false
                                        )
                                    }
                                )

                                MainTab.GUARD -> BackgroundGuardScreen(
                                    state = state,
                                    settings = settings,
                                    onQueryChange = viewModel::updateGuardQuery,
                                    onToggleOnlyAutoStart = viewModel::toggleGuardShowOnlyAutoStart,
                                    onToggleAppRestriction = { app, restrict ->
                                        viewModel.setBackgroundRestriction(
                                            app = app,
                                            restrict = restrict,
                                            showAdbDialogOnNonRoot = restrict
                                        )
                                    },
                                    onToggleGuardService = { enabled ->
                                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (!granted) {
                                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                viewModel.setGuardServiceEnabled(true)
                                            }
                                        } else {
                                            viewModel.setGuardServiceEnabled(enabled)
                                        }
                                    },
                                    onToggleSemiFreeze = viewModel::setSemiFreezeMode,
                                    onToggleStrictGuard = viewModel::setStrictGuardMode,
                                    onSweepAllRestricted = viewModel::sweepAllRestrictedApps,
                                    onOpenBatchAdbScript = viewModel::openBatchAdbScriptDialog,
                                    onShowAppAdbCommand = viewModel::showAdbCommandForApp,
                                    onInspectApp = { app -> viewModel.inspectApp(app.packageName) },
                                    onToggleLockdownMaster = viewModel::onToggleLockdownMaster,
                                    onOpenLockdownSelector = viewModel::openLockdownSheet,
                                    onOpenLockdownDisplay = viewModel::openLockdownHomeDisplay,
                                    onRequestExitLockdown = viewModel::requestExitLockdown,
                                    onToggleDeepFreeze = viewModel::toggleDeepFreeze,
                                    onPinShortcut = viewModel::pinUnfreezeShortcut,
                                    onLaunchApp = { app -> viewModel.launchAppSmart(app.packageName) }
                                )

                                MainTab.PERMISSIONS -> PermissionsScreen(
                                    state = state,
                                    onSelectCategory = viewModel::updatePermissionCategory,
                                    onSelectStatusFilter = viewModel::updatePermissionStatusFilter,
                                    onTogglePermission = { app, perm ->
                                        viewModel.togglePermission(app, perm.permissionName, perm.isGranted)
                                    },
                                    onInspectApp = { app -> viewModel.inspectApp(app.packageName) }
                                )

                                MainTab.SETTINGS -> SettingsScreen(
                                    state = state,
                                    settings = settings,
                                    logs = logs,
                                    onThemeChange = viewModel::setTheme,
                                    onLanguageChange = viewModel::setLanguage,
                                    onRefreshIntervalChange = viewModel::setRefreshInterval,
                                    onTempUnitChange = viewModel::setTempUnit,
                                    onSizeUnitChange = viewModel::setSizeUnit,
                                    onShowSystemAppsChange = viewModel::setShowSystemApps,
                                    onAutoForceStopChange = viewModel::setAutoForceStopOnRestrict,
                                    onRequestShizuku = viewModel::requestShizukuPermission,
                                    onOpenShizuku = viewModel::openShizukuApp,
                                    onRequestRoot = viewModel::requestRootAccess,
                                    onRescanPrivilege = { viewModel.refreshPrivilegeAndApps() },
                                    onOpenUsageAccess = { viewModel.privilegeExecutor.openUsageAccessSettings() },
                                    onClearLogs = viewModel::clearActionLogs,
                                    onTrimQuellMemory = viewModel::trimQuellMemory,
                                    onToggleGuardService = { enabled ->
                                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (!granted) {
                                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                viewModel.setGuardServiceEnabled(true)
                                            }
                                        } else {
                                            viewModel.setGuardServiceEnabled(enabled)
                                        }
                                    },
                                    onToggleSemiFreeze = viewModel::setSemiFreezeMode,
                                    onOpenBatteryOptimization = { viewModel.privilegeExecutor.openBatteryOptimizationSettings() }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Buge App Inspector + Background Control Bottom Sheet
        val sheetApp = state.inspectedAppDetail ?: inspectedApp
        if (sheetApp != null) {
            AppDetailSheet(
                app = sheetApp,
                sizeUnit = settings.sizeUnit,
                isLoadingDetail = state.isLoadingAppDetail,
                onDismiss = { viewModel.inspectApp(null) },
                onToggleBackgroundRestrict = { restrict ->
                    viewModel.setBackgroundRestriction(
                        app = sheetApp,
                        restrict = restrict,
                        showAdbDialogOnNonRoot = restrict
                    )
                },
                onShowAdbCommand = { viewModel.showAdbCommandForApp(sheetApp) },
                onLaunchApp = { viewModel.launchAppSmart(sheetApp.packageName) },
                onForceStop = { viewModel.forceStopApp(sheetApp) },
                onOpenSettings = { viewModel.privilegeExecutor.openAppDetailsSettings(sheetApp.packageName) },
                onToggleDisable = { viewModel.toggleAppEnabled(sheetApp) },
                onClearCache = { viewModel.clearAppCache(sheetApp) },
                onExportApk = {
                    val safeName = sheetApp.appLabel.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    viewModel.prepareApkExport(sheetApp.sourceApkPath)
                    exportApkLauncher.launch("${safeName}_v${sheetApp.versionName}.apk")
                },
                onShareApk = { viewModel.shareAppApk(sheetApp) },
                onUninstall = { viewModel.privilegeExecutor.requestUninstall(sheetApp.packageName) },
                onPinShortcut = { viewModel.pinUnfreezeShortcut(sheetApp) },
                onTogglePermission = { permName, granted ->
                    viewModel.togglePermission(sheetApp, permName, granted)
                }
            )
        }

        // ADB / Shizuku Command & Battery Settings Fallback Dialog
        val dialogState = state.commandDialog
        if (dialogState != null) {
            AdbCommandDialog(
                state = dialogState,
                onDismiss = viewModel::dismissCommandDialog,
                onOpenAppSettings = { pkg ->
                    viewModel.dismissCommandDialog()
                    viewModel.privilegeExecutor.openAppDetailsSettings(pkg)
                },
                onCopied = {
                    scope.launch {
                        snackbarHostState.showSnackbar(strings.copiedToast)
                    }
                }
            )
        }

        // Startup / On-Demand Shizuku & Root Access Prompt
        if (state.showStartupPrivilegePrompt) {
            PrivilegePromptDialog(
                state = state,
                onRequestShizuku = viewModel::requestShizukuPermission,
                onRequestRoot = viewModel::requestRootAccess,
                onContinueStandard = { viewModel.dismissStartupPrivilegePrompt(markSeen = true) }
            )
        }

        // Quell Lockdown Whitelist Selector Sheet
        if (state.lockdown.showSelectorSheet) {
            LockdownSelectorSheet(
                apps = state.apps,
                lockdown = state.lockdown,
                onDismiss = viewModel::dismissLockdownSheet,
                onToggleMaster = viewModel::onToggleLockdownMaster,
                onToggleWhitelist = viewModel::toggleLockdownWhitelist,
                onClearWhitelist = viewModel::clearLockdownWhitelist,
                onOpenLockdownDisplay = {
                    viewModel.dismissLockdownSheet()
                    viewModel.openLockdownHomeDisplay()
                }
            )
        }

        // 1-Tap Exit Lockdown Confirmation Dialog
        if (state.lockdown.showExitConfirmDialog) {
            LockdownExitConfirmDialog(
                onConfirm = viewModel::confirmExitLockdown,
                onDismiss = viewModel::dismissExitLockdownConfirm
            )
        }
    }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: MainTab,
    label: String,
    selected: Boolean,
    restrictedCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == MainTab.GUARD && restrictedCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(restrictedCount.coerceAtMost(99).toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}
