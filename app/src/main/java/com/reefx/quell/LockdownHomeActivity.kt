package com.reefx.quell

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.material3.HorizontalDivider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.reefx.quell.data.local.SizeUnit
import com.reefx.quell.data.local.UserPreferencesRepository
import com.reefx.quell.data.local.UserSettings
import com.reefx.quell.data.system.LockdownController
import com.reefx.quell.data.system.PrivilegeExecutor
import com.reefx.quell.data.system.RamUsageSnapshot
import com.reefx.quell.data.system.ShizukuBridge
import com.reefx.quell.data.system.SystemTelemetryReader
import com.reefx.quell.ui.FormatUtils
import com.reefx.quell.ui.components.AppIconImage
import com.reefx.quell.ui.components.StatusPill
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.i18n.resolveAppStrings
import com.reefx.quell.ui.i18n.resolveEffectiveLanguage
import com.reefx.quell.ui.theme.LocalTelemetryColors
import com.reefx.quell.ui.theme.MonoFontFamily
import com.reefx.quell.ui.theme.QuellIcons
import com.reefx.quell.ui.theme.SysPulseTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class WhitelistedLaunchTile(
    val packageName: String,
    val label: String
)

/**
 * Temporary Home Launcher displayed ONLY while Quell Lockdown Mode is active.
 * - Shows ONLY whitelisted app icons, tactical clock/status, and Exit Lockdown controls.
 * - Preserves full status bar visibility & pull-down notification shade gestures (no fullscreen hiding).
 * - Automatically self-disables and finishes if Lockdown is not active (fail-safe anti-lockout).
 */
class LockdownHomeActivity : ComponentActivity() {

    private lateinit var privilegeExecutor: PrivilegeExecutor
    private lateinit var lockdownController: LockdownController
    private lateinit var telemetryReader: SystemTelemetryReader
    private lateinit var prefsRepo: UserPreferencesRepository
    private val exitPromptTrigger = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge while keeping status bar & notification pull-down gesture 100% enabled
        enableEdgeToEdge()

        ShizukuBridge.initialize(applicationContext)
        privilegeExecutor = PrivilegeExecutor(applicationContext)
        lockdownController = LockdownController(applicationContext, privilegeExecutor)
        telemetryReader = SystemTelemetryReader(applicationContext)
        prefsRepo = UserPreferencesRepository(applicationContext)

        // Fail-safe guard: never trap the user if Lockdown is not active
        if (!lockdownController.isLockdownActive()) {
            lockdownController.setLockdownHomeComponentEnabled(false)
            lockdownController.launchRestoredHomeLauncher()
            finish()
            return
        }

        lockdownController.readSnapshot()
        if (intent?.getBooleanExtra(EXTRA_REQUEST_EXIT, false) == true) {
            exitPromptTrigger.value = true
        }

        setContent {
            val settings by prefsRepo.settingsFlow.collectAsStateWithLifecycle(initialValue = UserSettings())
            val snapshot by LockdownController.sharedState.collectAsStateWithLifecycle()
            val strings = remember(settings.language) { resolveAppStrings(settings.language) }
            val effectiveLang = remember(settings.language) { resolveEffectiveLanguage(settings.language) }
            val layoutDirection = if (effectiveLang.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(
                LocalAppStrings provides strings,
                LocalLayoutDirection provides layoutDirection
            ) {
                SysPulseTheme(themePreference = settings.theme) {
                    LockdownHomeScreen(
                        whitelistedPackages = snapshot.whitelistedPackages,
                        suspendedCount = snapshot.suspendedByLockdown.size,
                        sizeUnit = settings.sizeUnit,
                        refreshIntervalMs = settings.refreshIntervalMs,
                        onReadRamUsage = { telemetryReader.readRamUsageOnly() },
                        onReclaimRam = {
                            val res = lockdownController.reclaimLockdownRam()
                            val msg = if (res.freedBytes >= 1024L * 1024L) {
                                val formatted = FormatUtils.formatBytes(res.freedBytes, settings.sizeUnit)
                                "${strings.ramCleanedPrefix} $formatted (${res.stoppedCount} app)"
                            } else {
                                strings.ramCleanedNoDelta
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        },
                        showExitDialogExternal = exitPromptTrigger.value,
                        onDismissExternalExitDialog = { exitPromptTrigger.value = false },
                        onResolveTiles = { pkgs -> resolveWhitelistedTiles(pkgs) },
                        onLaunchApp = { pkg ->
                            if (!privilegeExecutor.launchApp(pkg)) {
                                Toast.makeText(this, strings.noLaunchActivityToast, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onOpenWhitelistSettings = {
                            val openIntent = Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                putExtra(MainActivity.EXTRA_OPEN_LOCKDOWN_SHEET, true)
                            }
                            runCatching { startActivity(openIntent) }
                        },
                        onConfirmExitLockdown = { onProgress ->
                            val result = lockdownController.exitLockdown(onProgress)
                            val msg = if (result.needsPrivilege) {
                                strings.lockdownExitedNoPrivToast
                            } else {
                                "${strings.lockdownExitedToastPrefix} ${result.affectedCount} ${strings.lockdownExitedToastSuffix}"
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                            lockdownController.launchRestoredHomeLauncher()
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_REQUEST_EXIT, false)) {
            exitPromptTrigger.value = true
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.refreshStatus()
        if (!lockdownController.isLockdownActive()) {
            lockdownController.setLockdownHomeComponentEnabled(false)
            lockdownController.launchRestoredHomeLauncher()
            finish()
            return
        }
        lockdownController.readSnapshot()
    }

    private suspend fun resolveWhitelistedTiles(packages: Set<String>): List<WhitelistedLaunchTile> =
        withContext(Dispatchers.IO) {
            val pm = packageManager
            packages.mapNotNull { pkg ->
                runCatching {
                    val launchable = pm.getLaunchIntentForPackage(pkg) != null
                    if (!launchable) return@runCatching null
                    val ai = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getApplicationInfo(pkg, 0)
                    }
                    val label = pm.getApplicationLabel(ai)?.toString()?.ifBlank { pkg } ?: pkg
                    WhitelistedLaunchTile(packageName = pkg, label = label)
                }.getOrNull()
            }.sortedBy { it.label.lowercase(Locale.getDefault()) }
        }

    companion object {
        const val EXTRA_REQUEST_EXIT = "com.reefx.quell.extra.REQUEST_LOCKDOWN_EXIT"
    }
}

@Composable
private fun LockdownHomeScreen(
    whitelistedPackages: Set<String>,
    suspendedCount: Int,
    sizeUnit: SizeUnit,
    refreshIntervalMs: Int,
    onReadRamUsage: () -> RamUsageSnapshot,
    onReclaimRam: suspend () -> Unit,
    showExitDialogExternal: Boolean,
    onDismissExternalExitDialog: () -> Unit,
    onResolveTiles: suspend (Set<String>) -> List<WhitelistedLaunchTile>,
    onLaunchApp: (String) -> Unit,
    onOpenWhitelistSettings: () -> Unit,
    onConfirmExitLockdown: suspend (onProgress: (Int, Int) -> Unit) -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var tiles by remember { mutableStateOf<List<WhitelistedLaunchTile>>(emptyList()) }
    var ramUsage by remember { mutableStateOf(RamUsageSnapshot()) }
    var isCleaningRam by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var isExiting by remember { mutableStateOf(false) }
    var exitCurrent by remember { mutableIntStateOf(0) }
    var exitTotal by remember { mutableIntStateOf(0) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Prevent accidental back-button exit while Lockdown Home is active
    BackHandler(enabled = true) { }

    LaunchedEffect(showExitDialogExternal) {
        if (showExitDialogExternal) {
            showExitConfirm = true
            onDismissExternalExitDialog()
        }
    }

    LaunchedEffect(whitelistedPackages) {
        tiles = onResolveTiles(whitelistedPackages)
    }

    // Realtime per-second RAM & clock ticker ONLY while Lockdown Home is actively visible (RESUMED)
    LaunchedEffect(lifecycleOwner, refreshIntervalMs) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                ramUsage = withContext(Dispatchers.IO) { onReadRamUsage() }
                delay(refreshIntervalMs.coerceIn(500, 5000).toLong())
            }
        }
    }

    val timeText = remember(nowMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMillis))
    }
    val dateText = remember(nowMillis) {
        SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(Date(nowMillis))
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("lockdown_home_root"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        )
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Tactical Focus Header
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, sem.danger.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = QuellIcons.Lock,
                                    contentDescription = s.lockdownActivePill,
                                    tint = sem.danger,
                                    modifier = Modifier.size(18.dp)
                                )
                                StatusPill(
                                    text = s.lockdownActivePill,
                                    accent = sem.danger
                                )
                            }
                            Text(
                                text = dateText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = timeText,
                                style = MaterialTheme.typography.displayMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${tiles.size} ${s.lockdownWhitelistCountLabel}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "$suspendedCount ${s.lockdownFreezeTargetLabel}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Realtime RAM Usage Strip
                        if (ramUsage.totalBytes > 0L) {
                            HorizontalDivider(color = sem.cardBorder)
                            val ramPercent = (ramUsage.usedFraction * 100f).toInt()
                            val ramAccent = if (ramUsage.lowMemory || ramUsage.usedFraction > 0.85f) {
                                sem.danger
                            } else {
                                sem.ramAccent
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lockdown_home_ram_usage"),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = QuellIcons.Memory,
                                            contentDescription = "RAM",
                                            tint = ramAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "RAM $ramPercent%",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontFamily = MonoFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = ramAccent
                                        )
                                    }
                                    Text(
                                        text = "${FormatUtils.formatBytes(ramUsage.usedBytes, sizeUnit)} / ${FormatUtils.formatBytes(ramUsage.totalBytes, sizeUnit)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ramUsage.usedFraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = ramAccent,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${s.availableLabel}: ${FormatUtils.formatBytes(ramUsage.availableBytes, sizeUnit)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            if (!isCleaningRam) {
                                                isCleaningRam = true
                                                scope.launch {
                                                    onReclaimRam()
                                                    ramUsage = withContext(Dispatchers.IO) { onReadRamUsage() }
                                                    isCleaningRam = false
                                                }
                                            }
                                        },
                                        enabled = !isCleaningRam && !isExiting,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("lockdown_home_clean_ram_button")
                                    ) {
                                        if (isCleaningRam) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = QuellIcons.CleaningServices,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isCleaningRam) s.cleaningRamLabel else s.cleanRamButton,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Exit Recovery Progress Banner
                AnimatedVisibility(visible = isExiting) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = s.lockdownRestoringProgress,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (exitTotal > 0) {
                                    Text(
                                        text = "$exitCurrent / $exitTotal",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (exitTotal > 0) {
                                LinearProgressIndicator(
                                    progress = { (exitCurrent.toFloat() / exitTotal.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }
                }

                // Whitelisted Apps Grid (ONLY allowed apps appear here)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (tiles.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, sem.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.Center)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = QuellIcons.Shield,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = s.lockdownHomeEmptyTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = s.lockdownHomeEmptySubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 86.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("lockdown_home_app_grid"),
                            contentPadding = PaddingValues(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(items = tiles, key = { it.packageName }) { tile ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable(enabled = !isExiting) { onLaunchApp(tile.packageName) }
                                        .padding(vertical = 10.dp, horizontal = 6.dp)
                                        .testTag("lockdown_home_app_${tile.packageName}"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, sem.cardBorder)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AppIconImage(
                                                packageName = tile.packageName,
                                                contentDescription = tile.label,
                                                size = 48.dp
                                            )
                                        }
                                    }
                                    Text(
                                        text = tile.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Controls: Whitelist quick button + prominent Exit Lockdown button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onOpenWhitelistSettings,
                        enabled = !isExiting,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("lockdown_home_open_quell_button")
                    ) {
                        Icon(
                            imageVector = QuellIcons.Tune,
                            contentDescription = s.lockdownHomeManageButton,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.lockdownHomeManageButton, maxLines = 1)
                    }

                    Button(
                        onClick = { showExitConfirm = true },
                        enabled = !isExiting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = sem.danger,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("lockdown_home_exit_button")
                    ) {
                        Icon(
                            imageVector = QuellIcons.ExitToApp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(s.lockdownExitButton, maxLines = 1)
                    }
                }
            }
        }
    }

    // 1-Tap Confirmation Dialog for Exit Lockdown
    if (showExitConfirm && !isExiting) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            modifier = Modifier.testTag("lockdown_exit_confirm_dialog"),
            icon = {
                Icon(
                    imageVector = QuellIcons.LockOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(s.lockdownExitConfirmTitle) },
            text = { Text(s.lockdownExitConfirmMessage) },
            confirmButton = {
                Button(
                    onClick = {
                        showExitConfirm = false
                        isExiting = true
                        scope.launch {
                            onConfirmExitLockdown { cur, tot ->
                                exitCurrent = cur
                                exitTotal = tot
                            }
                            isExiting = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = sem.danger,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("lockdown_exit_confirm_button")
                ) {
                    Text(s.lockdownExitConfirmAction)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExitConfirm = false },
                    modifier = Modifier.testTag("lockdown_exit_cancel_button")
                ) {
                    Text(s.lockdownCancelAction)
                }
            }
        )
    }
}
