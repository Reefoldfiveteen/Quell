package com.reefx.quell.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reefx.quell.data.local.UserSettings
import com.reefx.quell.data.system.ManagedAppInfo
import com.reefx.quell.data.system.PrivilegeMode
import com.reefx.quell.ui.MainUiState
import com.reefx.quell.ui.components.AppIconImage
import com.reefx.quell.ui.components.LockdownControlCard
import com.reefx.quell.ui.components.StatusPill
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.theme.LocalTelemetryColors
import com.reefx.quell.ui.theme.MonoFontFamily
import com.reefx.quell.ui.theme.QuellIcons

@Composable
fun BackgroundGuardScreen(
    state: MainUiState,
    settings: UserSettings,
    onQueryChange: (String) -> Unit,
    onToggleOnlyAutoStart: () -> Unit,
    onToggleAppRestriction: (ManagedAppInfo, Boolean) -> Unit,
    onToggleGuardService: (Boolean) -> Unit,
    onToggleSemiFreeze: (Boolean) -> Unit,
    onToggleStrictGuard: (Boolean) -> Unit,
    onSweepAllRestricted: () -> Unit,
    onOpenBatchAdbScript: () -> Unit,
    onShowAppAdbCommand: (ManagedAppInfo) -> Unit,
    onInspectApp: (ManagedAppInfo) -> Unit,
    onToggleLockdownMaster: (Boolean) -> Unit,
    onOpenLockdownSelector: () -> Unit,
    onOpenLockdownDisplay: () -> Unit,
    onRequestExitLockdown: () -> Unit,
    onToggleDeepFreeze: (ManagedAppInfo) -> Unit,
    onPinShortcut: (ManagedAppInfo) -> Unit,
    onLaunchApp: (ManagedAppInfo) -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current

    val restrictedCount = remember(state.apps) { state.apps.count { it.isBackgroundRestricted } }
    val autoStartCount = remember(state.apps) { state.apps.count { it.hasBootAutoStart } }
    val eligibleUserAppsCount = remember(state.apps, state.lockdown.safeListPackages) {
        state.apps.count { !it.isSystemApp && !state.lockdown.safeListPackages.contains(it.packageName) }
    }
    val runningPackages = remember(state.processes) {
        state.processes.asSequence().filter { !it.isLinuxRawProcess }.map { it.packageName }.toSet()
    }

    val visibleApps = remember(state.apps, state.guardQuery, state.guardShowOnlyAutoStart, state.deepFrozenPackages) {
        val q = state.guardQuery.trim().lowercase()
        state.apps
            .filter { app ->
                val isDeepFrozen = !app.isEnabled || state.deepFrozenPackages.contains(app.packageName)
                val autoStartPass = !state.guardShowOnlyAutoStart || app.hasBootAutoStart || app.isBackgroundRestricted || isDeepFrozen
                val queryPass = q.isEmpty() ||
                    app.appLabel.lowercase().contains(q) ||
                    app.packageName.lowercase().contains(q)
                autoStartPass && queryPass
            }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { !it.isEnabled || state.deepFrozenPackages.contains(it.packageName) }
                    .thenByDescending { it.isBackgroundRestricted }
                    .thenByDescending { it.hasBootAutoStart }
                    .thenBy { it.isSystemApp }
                    .thenBy { it.appLabel.lowercase() }
            )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("background_guard_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Guard Command Center Hero Card
        item(key = "guard_hero") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = QuellIcons.Shield,
                                contentDescription = "Background Guard",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(s.bgGuardTitle, style = MaterialTheme.typography.titleLarge)
                                    if (state.isGuardServiceRunning) {
                                        StatusPill(text = s.guardWatchdogRunningPill, accent = sem.success)
                                    }
                                }
                                Text(
                                    text = s.bgGuardSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Key KPI Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GuardMetricBox(
                            label = s.metricBgBlocked,
                            value = restrictedCount.toString(),
                            accent = sem.danger,
                            modifier = Modifier.weight(1f)
                        )
                        GuardMetricBox(
                            label = s.metricBootAutoStart,
                            value = autoStartCount.toString(),
                            accent = sem.warning,
                            modifier = Modifier.weight(1f)
                        )
                        GuardMetricBox(
                            label = s.metricEngine,
                            value = s.engineShort(state.privilegeMode),
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Semi-Freeze, Keep-Alive Service, Zero-CPU Watchdog Mode & Strict Mode
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.semiFreezeTitle, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = s.semiFreezeDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = settings.semiFreezeMode,
                                    onCheckedChange = onToggleSemiFreeze,
                                    modifier = Modifier.testTag("guard_semi_freeze_switch")
                                )
                            }

                            HorizontalDivider(color = sem.cardBorder)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.guardWatchdogTitle, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = s.guardWatchdogDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = settings.guardServiceEnabled || state.isGuardServiceRunning,
                                    onCheckedChange = onToggleGuardService,
                                    modifier = Modifier.testTag("guard_watchdog_switch")
                                )
                            }

                            HorizontalDivider(color = sem.cardBorder)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.strictGuardTitle, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = s.strictGuardDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = settings.strictGuardMode,
                                    onCheckedChange = onToggleStrictGuard,
                                    modifier = Modifier.testTag("guard_strict_mode_switch")
                                )
                            }
                        }
                    }

                    // Primary Guard Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onSweepAllRestricted,
                            enabled = !state.isSweeping,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sweep_restricted_button")
                        ) {
                            if (state.isSweeping) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(QuellIcons.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.sweepRestrictedButton, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onOpenBatchAdbScript,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_adb_script_button")
                        ) {
                            Icon(QuellIcons.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.adbScriptButton, maxLines = 1)
                        }
                    }

                    if (state.privilegeMode != PrivilegeMode.ROOT && state.privilegeMode != PrivilegeMode.SHIZUKU_GRANTED) {
                        Text(
                            text = s.bgGuardNonRootTip,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Quell Lockdown Mode (Whitelist Default-Deny) Card
        item(key = "guard_lockdown_card") {
            LockdownControlCard(
                lockdown = state.lockdown,
                userAppsCount = eligibleUserAppsCount,
                tagPrefix = "guard",
                onToggleMaster = onToggleLockdownMaster,
                onOpenSelector = onOpenLockdownSelector,
                onOpenLockdownDisplay = onOpenLockdownDisplay,
                onRequestExitLockdown = onRequestExitLockdown
            )
        }

        // Search + Auto-Start Only Filter
        item(key = "guard_search") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.guardQuery,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("guard_search_input"),
                    placeholder = { Text(s.searchSimpleHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.guardQuery.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = s.clearSearchDesc)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                FilterChip(
                    selected = state.guardShowOnlyAutoStart,
                    onClick = onToggleOnlyAutoStart,
                    label = { Text(s.bootChipLabel) },
                    modifier = Modifier.testTag("guard_boot_filter_chip")
                )
            }
        }

        items(items = visibleApps, key = { it.packageName }) { app ->
            val isDeepFrozen = !app.isEnabled || state.deepFrozenPackages.contains(app.packageName)
            BackgroundGuardAppCard(
                app = app,
                isRunningNow = runningPackages.contains(app.packageName),
                semiFreezeActive = settings.semiFreezeMode && app.isBackgroundRestricted,
                isDeepFrozen = isDeepFrozen,
                onToggleRestrict = { checked -> onToggleAppRestriction(app, checked) },
                onShowAdb = { onShowAppAdbCommand(app) },
                onInspect = { onInspectApp(app) },
                onToggleDeepFreeze = { onToggleDeepFreeze(app) },
                onPinShortcut = { onPinShortcut(app) },
                onLaunchApp = { onLaunchApp(app) }
            )
        }
    }
}

@Composable
private fun GuardMetricBox(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BackgroundGuardAppCard(
    app: ManagedAppInfo,
    isRunningNow: Boolean,
    semiFreezeActive: Boolean,
    isDeepFrozen: Boolean,
    onToggleRestrict: (Boolean) -> Unit,
    onShowAdb: () -> Unit,
    onInspect: () -> Unit,
    onToggleDeepFreeze: () -> Unit,
    onPinShortcut: () -> Unit,
    onLaunchApp: () -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    val isHighlighted = app.isBackgroundRestricted || isDeepFrozen
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = when {
            !app.isEnabled -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            app.isBackgroundRestricted -> sem.dangerContainer.copy(alpha = 0.35f)
            else -> MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            when {
                !app.isEnabled -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                app.isBackgroundRestricted -> sem.danger.copy(alpha = 0.45f)
                else -> sem.cardBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect)
            .testTag("guard_card_${app.packageName}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppIconImage(
                    packageName = app.packageName,
                    contentDescription = app.appLabel,
                    size = 42.dp
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = app.appLabel,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!app.isEnabled) {
                            StatusPill(text = s.deepFreezeActivePill, accent = MaterialTheme.colorScheme.primary)
                        } else if (app.isBackgroundRestricted) {
                            StatusPill(
                                text = if (isRunningNow) s.bgRunningNowPill else s.bgStoppedPill,
                                accent = if (isRunningNow) sem.warning else sem.success
                            )
                            if (semiFreezeActive) {
                                StatusPill(text = s.semiFreezePill, accent = MaterialTheme.colorScheme.primary)
                            }
                        } else if (isRunningNow) {
                            StatusPill(text = s.bgRunningNowPill, accent = sem.warning)
                        }
                        if (app.hasBootAutoStart) {
                            StatusPill(text = "BOOT", accent = sem.warning)
                        }
                        val sweeps = app.backgroundPolicy?.sweepCount ?: 0
                        if (sweeps > 0) {
                            StatusPill(text = "${s.sweptTimesPrefix} ${sweeps}x", accent = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                IconButton(
                    onClick = onShowAdb,
                    modifier = Modifier.testTag("guard_adb_${app.packageName}")
                ) {
                    Icon(
                        imageVector = QuellIcons.Terminal,
                        contentDescription = "${s.adbCommandButton}: ${app.appLabel}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Switch(
                    checked = app.isBackgroundRestricted,
                    onCheckedChange = onToggleRestrict,
                    modifier = Modifier.testTag("guard_switch_${app.packageName}")
                )
            }

            if (isHighlighted && !app.isSystemApp) {
                HorizontalDivider(
                    color = sem.cardBorder.copy(alpha = 0.65f),
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (app.isEnabled) {
                        FilledTonalButton(
                            onClick = onToggleDeepFreeze,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("guard_deep_freeze_${app.packageName}")
                        ) {
                            Icon(QuellIcons.AcUnit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(s.deepFreezeButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Button(
                            onClick = onToggleDeepFreeze,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("guard_deep_freeze_${app.packageName}")
                        ) {
                            Icon(QuellIcons.WbSunny, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(s.enableAppButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedButton(
                        onClick = onPinShortcut,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("guard_pin_shortcut_${app.packageName}")
                    ) {
                        Icon(QuellIcons.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(s.pinShortcutButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onLaunchApp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("guard_launch_${app.packageName}")
                    ) {
                        Icon(QuellIcons.OpenInNew, contentDescription = "${s.launchAppButton}: ${app.appLabel}", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(s.launchAppButton, maxLines = 1)
                    }
                }
            }
        }
    }
}
