package com.reefx.quell.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.reefx.quell.data.local.ActionLogEntity
import com.reefx.quell.data.local.SizeUnit
import com.reefx.quell.data.local.TempUnit
import com.reefx.quell.data.local.ThemePreference
import com.reefx.quell.data.local.UserSettings
import com.reefx.quell.data.system.PrivilegeMode
import com.reefx.quell.data.system.ShizukuStatus
import com.reefx.quell.ui.FormatUtils
import com.reefx.quell.ui.MainUiState
import com.reefx.quell.ui.components.StatusPill
import com.reefx.quell.ui.i18n.AppLanguage
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.theme.LocalTelemetryColors
import com.reefx.quell.ui.theme.MonoFontFamily
import com.reefx.quell.ui.theme.QuellIcons

@Composable
fun SettingsScreen(
    state: MainUiState,
    settings: UserSettings,
    logs: List<ActionLogEntity>,
    onThemeChange: (ThemePreference) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onRefreshIntervalChange: (Int) -> Unit,
    onTempUnitChange: (TempUnit) -> Unit,
    onSizeUnitChange: (SizeUnit) -> Unit,
    onShowSystemAppsChange: (Boolean) -> Unit,
    onAutoForceStopChange: (Boolean) -> Unit,
    onRequestShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onRequestRoot: () -> Unit,
    onRescanPrivilege: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onClearLogs: () -> Unit,
    onTrimQuellMemory: () -> Unit,
    onToggleGuardService: (Boolean) -> Unit,
    onToggleSemiFreeze: (Boolean) -> Unit,
    onOpenBatteryOptimization: () -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    var showLanguageDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Unlocked Banner
        item(key = "unlocked_banner") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = QuellIcons.LockOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(s.allUnlockedTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = s.allUnlockedDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Global Multi-Language Selector Card
        item(key = "language_selector") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, sem.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showLanguageDialog = true }
                    .testTag("open_language_picker_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = QuellIcons.Language,
                        contentDescription = s.languageSectionTitle,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.languageSectionTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${settings.language.nativeName} • ${s.languageSectionSubtitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(
                        text = settings.language.code,
                        accent = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Privilege & Diagnostics (Shizuku & Root)
        item(key = "privilege_diag") {
            val shizukuStatusText = when (state.shizukuStatus) {
                ShizukuStatus.GRANTED -> {
                    val uidSuffix = if (state.shizukuUid >= 0) " (UID ${state.shizukuUid})" else ""
                    s.shizukuStatusGranted + uidSuffix
                }
                ShizukuStatus.NEED_PERMISSION -> s.shizukuStatusNeedPerm
                ShizukuStatus.NOT_RUNNING -> s.shizukuStatusNotRunning
                ShizukuStatus.NOT_INSTALLED -> s.shizukuStatusNotInstalled
            }
            val shizukuButtonText = when (state.shizukuStatus) {
                ShizukuStatus.GRANTED -> s.openShizukuButton
                ShizukuStatus.NEED_PERMISSION -> s.requestShizukuButton
                ShizukuStatus.NOT_RUNNING -> s.startShizukuButton
                ShizukuStatus.NOT_INSTALLED -> s.installShizukuButton
            }
            val isPrivileged = state.privilegeMode == PrivilegeMode.SHIZUKU_GRANTED ||
                state.privilegeMode == PrivilegeMode.ROOT
            val badgeAccent = if (isPrivileged) sem.success else MaterialTheme.colorScheme.primary

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, sem.cardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.privilegeDiagnosticsTitle, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = s.privilegeLabel(state.privilegeMode),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPill(text = s.privilegeBadge(state.privilegeMode), accent = badgeAccent)
                    }

                    // Live Shizuku Status Strip
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (state.shizukuStatus == ShizukuStatus.GRANTED) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    QuellIcons.Bolt
                                },
                                contentDescription = "Shizuku",
                                tint = if (state.shizukuStatus == ShizukuStatus.GRANTED) sem.success else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Shizuku", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = shizukuStatusText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Primary Shizuku & Root Request Buttons
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (state.shizukuStatus == ShizukuStatus.GRANTED) {
                                    onOpenShizuku()
                                } else {
                                    onRequestShizuku()
                                }
                            },
                            enabled = !state.isRequestingPrivilege,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_request_shizuku_button")
                        ) {
                            Icon(QuellIcons.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(shizukuButtonText, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onRequestRoot,
                            enabled = !state.isRequestingPrivilege,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_request_root_button")
                        ) {
                            if (state.isRequestingPrivilege) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(QuellIcons.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.requestRootButton, maxLines = 1)
                        }
                    }

                    // Rescan & Usage Access Row
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onRescanPrivilege,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rescan_privilege_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.rescanButton, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenUsageAccess,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_usage_access_button")
                        ) {
                            Icon(QuellIcons.QueryStats, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (state.hasUsageAccess) s.usageActiveButton else s.usageGrantButton,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Quell Own RAM Footprint & Cache Control
        item(key = "quell_memory_card") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, sem.cardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = QuellIcons.Memory,
                                contentDescription = s.quellRamTitle,
                                tint = sem.ramAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(s.quellRamTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = s.quellRamSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPill(
                            text = if (state.quellRamBytes > 0L) {
                                FormatUtils.formatBytes(state.quellRamBytes, settings.sizeUnit)
                            } else {
                                "—"
                            },
                            accent = sem.ramAccent
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${s.quellIconCacheLabel}: ${state.quellIconCacheKb} KB / 1024 KB",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onTrimQuellMemory,
                            modifier = Modifier.testTag("trim_quell_ram_button")
                        ) {
                            Icon(
                                imageVector = QuellIcons.CleaningServices,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.trimQuellRamButton, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Keep-Alive Service & Semi-Freeze Controls (synced with Dashboard)
        item(key = "keep_alive_service_card") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, sem.cardBorder)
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = QuellIcons.Shield,
                                contentDescription = s.guardWatchdogTitle,
                                tint = if (state.isGuardServiceRunning) sem.success else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(s.guardWatchdogTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = s.guardWatchdogDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.guardServiceEnabled || state.isGuardServiceRunning,
                            onCheckedChange = onToggleGuardService,
                            modifier = Modifier.testTag("settings_keep_alive_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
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
                            modifier = Modifier.testTag("settings_semi_freeze_switch")
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenBatteryOptimization,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_battery_unrestricted_button")
                    ) {
                        Icon(
                            imageVector = QuellIcons.BatteryStd,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.keepAliveBatteryButton, maxLines = 1)
                    }
                }
            }
        }

        // Appearance & Telemetry Units
        item(key = "telemetry_prefs") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, sem.cardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = QuellIcons.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(s.appearanceUnitsTitle, style = MaterialTheme.typography.titleMedium)
                    }

                    // Theme
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.appThemeLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemePreference.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.theme == mode,
                                    onClick = { onThemeChange(mode) },
                                    label = {
                                        Text(
                                            when (mode) {
                                                ThemePreference.DARK -> s.themeDark
                                                ThemePreference.LIGHT -> s.themeLight
                                                ThemePreference.SYSTEM -> s.themeSystem
                                            }
                                        )
                                    },
                                    modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Polling interval
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.pollingIntervalLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(500 to "0.5s", 1000 to "1s", 1500 to "1.5s", 3000 to "3s").forEach { (ms, label) ->
                                FilterChip(
                                    selected = settings.refreshIntervalMs == ms,
                                    onClick = { onRefreshIntervalChange(ms) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("interval_chip_$ms")
                                )
                            }
                        }
                    }

                    // Temperature Unit
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.tempUnitLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.tempUnit == TempUnit.CELSIUS,
                                onClick = { onTempUnitChange(TempUnit.CELSIUS) },
                                label = { Text("Celsius (°C)") },
                                modifier = Modifier.testTag("unit_celsius_chip")
                            )
                            FilterChip(
                                selected = settings.tempUnit == TempUnit.FAHRENHEIT,
                                onClick = { onTempUnitChange(TempUnit.FAHRENHEIT) },
                                label = { Text("Fahrenheit (°F)") },
                                modifier = Modifier.testTag("unit_fahrenheit_chip")
                            )
                        }
                    }

                    // Size Unit
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.sizeUnitLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.sizeUnit == SizeUnit.BINARY_MIB,
                                onClick = { onSizeUnitChange(SizeUnit.BINARY_MIB) },
                                label = { Text(s.unitBinary) },
                                modifier = Modifier.testTag("unit_binary_chip")
                            )
                            FilterChip(
                                selected = settings.sizeUnit == SizeUnit.METRIC_MB,
                                onClick = { onSizeUnitChange(SizeUnit.METRIC_MB) },
                                label = { Text(s.unitMetric) },
                                modifier = Modifier.testTag("unit_metric_chip")
                            )
                        }
                    }

                    // Toggles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.autoStopOnRestrictTitle, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = s.autoStopOnRestrictDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.autoForceStopOnRestrict,
                            onCheckedChange = onAutoForceStopChange,
                            modifier = Modifier.testTag("setting_auto_stop_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.showSystemDefaultTitle, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = s.showSystemDefaultDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.showSystemAppsByDefault,
                            onCheckedChange = onShowSystemAppsChange,
                            modifier = Modifier.testTag("setting_show_system_switch")
                        )
                    }
                }
            }
        }

        // Local Action Audit Log
        item(key = "logs_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${s.localLogsTitle} (${logs.size})", style = MaterialTheme.typography.titleMedium)
                if (logs.isNotEmpty()) {
                    IconButton(
                        onClick = onClearLogs,
                        modifier = Modifier.testTag("clear_logs_button")
                    ) {
                        Icon(QuellIcons.DeleteSweep, contentDescription = s.clearLogsDesc)
                    }
                }
            }
        }

        if (logs.isEmpty()) {
            item(key = "empty_logs") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = s.emptyLogsHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(items = logs, key = { it.id }) { log ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, sem.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(log.summary, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "${log.actionType} • ${FormatUtils.formatDateTime(log.timestamp)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPill(
                            text = if (log.success) "OK" else "INFO",
                            accent = if (log.success) sem.success else sem.warning
                        )
                    }
                }
            }
        }
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            selectedLanguage = settings.language,
            onSelect = { lang ->
                onLanguageChange(lang)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }
}

@Composable
private fun LanguagePickerDialog(
    selectedLanguage: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = QuellIcons.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(s.chooseLanguageTitle) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AppLanguage.entries.forEach { lang ->
                    val isSelected = lang == selectedLanguage
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(lang) }
                            .testTag("lang_option_${lang.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                StatusPill(
                                    text = lang.code,
                                    accent = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column {
                                    Text(
                                        text = lang.nativeName,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = lang.englishName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_language_dialog_button")
            ) {
                Text(s.closeLabel)
            }
        }
    )
}
