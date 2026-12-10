package com.reefx.quell.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reefx.quell.R
import com.reefx.quell.data.local.UserSettings
import com.reefx.quell.data.system.PrivilegeMode
import com.reefx.quell.data.system.ProcessItem
import com.reefx.quell.ui.FormatUtils
import com.reefx.quell.ui.MainUiState
import com.reefx.quell.ui.components.AppIconImage
import com.reefx.quell.ui.components.RadialMetricGauge
import com.reefx.quell.ui.components.StatusPill
import com.reefx.quell.ui.components.TelemetrySparklineChart
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.theme.LocalTelemetryColors
import com.reefx.quell.ui.theme.MonoFontFamily
import java.util.Locale

@Composable
fun MonitorScreen(
    state: MainUiState,
    settings: UserSettings,
    onProcessQueryChange: (String) -> Unit,
    onToggleSystemProcesses: () -> Unit,
    onRefreshProcesses: () -> Unit,
    onKillProcess: (ProcessItem) -> Unit,
    onInspectPackage: (String) -> Unit,
    onOpenPrivilegePrompt: () -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    var showCpuCores by rememberSaveable { mutableStateOf(false) }

    val filteredProcesses = remember(state.processes, state.processQuery, state.showSystemProcesses) {
        val q = state.processQuery.trim().lowercase()
        state.processes.filter { proc ->
            (state.showSystemProcesses || !proc.isSystem) &&
                (q.isEmpty() ||
                    proc.appLabel.lowercase().contains(q) ||
                    proc.processName.lowercase().contains(q) ||
                    proc.pid.toString().contains(q))
        }
    }

    val t = state.telemetry

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("monitor_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Atmospheric Telemetry Hero Header
        item(key = "hero_banner") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_telemetry_banner_1796926738412),
                    contentDescription = "Latar telemetri sistem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xE80C0F14),
                                    Color(0xB80C0F14),
                                    Color(0x880C0F14)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = s.allUnlockedBadge,
                            accent = Color(0xFF00BAD4)
                        )
                        val isPrivileged = state.privilegeMode == PrivilegeMode.SHIZUKU_GRANTED ||
                            state.privilegeMode == PrivilegeMode.ROOT
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenPrivilegePrompt)
                                .testTag("monitor_privilege_badge_button")
                        ) {
                            StatusPill(
                                text = s.privilegeBadge(state.privilegeMode),
                                accent = if (isPrivileged) sem.success else Color(0xFFFF3B47)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_quell_logo),
                            contentDescription = "Logo Quell",
                            modifier = Modifier.size(44.dp)
                        )
                        Column {
                            Text(
                                text = s.monitorHeroTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color(0xFFEBF0F7)
                            )
                            Text(
                                text = "Quell background bloat • Powered by Shizuku",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF00BAD4)
                            )
                        }
                    }
                    Text(
                        text = "${s.uptimeLabel} ${FormatUtils.formatUptime(t.uptimeMs)} • ${t.cpuCoreCount} ${s.coresLabel} • ${s.pollingLabel} ${settings.refreshIntervalMs}ms",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        color = Color(0xFF9AA7B8)
                    )
                }
            }
        }

        // CPU Live Telemetry Card (GNOME System Monitor style)
        item(key = "cpu_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = "CPU",
                                tint = sem.cpuAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(s.cpuTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${t.cpuCoreCount} ${s.coresLabel} • ${s.sourceLabel}: ${t.cpuSourceLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = String.format(Locale.US, "%.1f%%", t.cpuUsagePercent),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = sem.cpuAccent
                        )
                    }

                    TelemetrySparklineChart(
                        values = state.cpuHistory,
                        lineColor = sem.cpuAccent,
                        maxValue = 100f
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showCpuCores = !showCpuCores }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                            .testTag("toggle_cpu_cores_button"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showCpuCores) s.hideCoresLabel else "${s.showCoresLabel} (${t.cpuCoreCount})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (showCpuCores) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    AnimatedVisibility(visible = showCpuCores) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            t.cpuCores.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { core ->
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        "CPU ${core.coreIndex}",
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                    Text(
                                                        if (core.currentMhz > 0) "${core.currentMhz} MHz" else s.activeLabel,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                        color = sem.cpuAccent
                                                    )
                                                }
                                                LinearProgressIndicator(
                                                    progress = { (core.loadPercent / 100f).coerceIn(0.05f, 1f) },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(5.dp)
                                                        .clip(RoundedCornerShape(4.dp)),
                                                    color = sem.cpuAccent,
                                                    trackColor = MaterialTheme.colorScheme.outlineVariant
                                                )
                                            }
                                        }
                                    }
                                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // RAM & Swap Card
        item(key = "ram_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        RadialMetricGauge(
                            progress = t.ramUsedFraction,
                            accentColor = if (t.ramLowMemory) sem.danger else sem.ramAccent,
                            centerValue = "${(t.ramUsedFraction * 100).toInt()}%",
                            centerLabel = "RAM",
                            gaugeSize = 86.dp
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = "RAM",
                                    tint = sem.ramAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(s.memorySwapTitle, style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = "${s.usedLabel}: ${FormatUtils.formatBytes(t.ramUsedBytes, settings.sizeUnit)} / ${FormatUtils.formatBytes(t.ramTotalBytes, settings.sizeUnit)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${s.availableLabel}: ${FormatUtils.formatBytes(t.ramAvailableBytes, settings.sizeUnit)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (t.swapTotalBytes > 0L) {
                                Text(
                                    text = "${s.swapLabel}: ${FormatUtils.formatBytes(t.swapUsedBytes, settings.sizeUnit)} / ${FormatUtils.formatBytes(t.swapTotalBytes, settings.sizeUnit)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = sem.warning
                                )
                            }
                        }
                    }

                    TelemetrySparklineChart(
                        values = state.ramHistory,
                        lineColor = sem.ramAccent,
                        maxValue = 100f
                    )
                }
            }
        }

        // Compact Grid: Network RX/TX + Thermal/Battery + Storage
        item(key = "quick_telemetry_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, sem.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.NetworkCheck,
                                contentDescription = s.networkTitle,
                                tint = sem.netDownAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.networkTitle, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            text = "↓ ${FormatUtils.formatSpeed(t.netRxBytesPerSec, settings.sizeUnit)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = sem.netDownAccent
                        )
                        Text(
                            text = "↑ ${FormatUtils.formatSpeed(t.netTxBytesPerSec, settings.sizeUnit)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = sem.netUpAccent
                        )
                    }
                }

                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, sem.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Thermostat,
                                contentDescription = s.thermalTitle,
                                tint = sem.warning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.thermalTitle, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            text = "${FormatUtils.formatTemp(t.batteryTempC, settings.tempUnit)} • ${t.thermalStatusLabel}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (t.batteryCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                contentDescription = null,
                                tint = sem.success,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${s.batteryLabel} ${t.batteryPercent}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Storage Telemetry Strip
        item(key = "storage_card") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, sem.cardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.SdStorage,
                                contentDescription = s.internalStorageTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(s.internalStorageTitle, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            text = "${FormatUtils.formatBytes(t.storageUsedBytes, settings.sizeUnit)} / ${FormatUtils.formatBytes(t.storageTotalBytes, settings.sizeUnit)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { t.storageUsedFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (t.storageUsedFraction > 0.85f) sem.danger else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
            }
        }

        // Running Tasks & Linux Processes Header
        item(key = "processes_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${s.activeTasksTitle} (${filteredProcesses.size})",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    IconButton(
                        onClick = onRefreshProcesses,
                        modifier = Modifier.testTag("refresh_processes_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = s.refreshProcessesDesc)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = state.processQuery,
                        onValueChange = onProcessQueryChange,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("process_search_input"),
                        placeholder = { Text(s.searchProcessHint, maxLines = 1) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.processQuery.isNotEmpty()) {
                                IconButton(onClick = { onProcessQueryChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = s.clearSearchDesc)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    FilterChip(
                        selected = state.showSystemProcesses,
                        onClick = onToggleSystemProcesses,
                        label = { Text(s.systemFilterChip) },
                        modifier = Modifier.testTag("toggle_system_processes_chip")
                    )
                }
            }
        }

        if (filteredProcesses.isEmpty()) {
            item(key = "empty_procs") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = s.noProcessesFound,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            items(
                items = filteredProcesses,
                key = { "${it.pid}_${it.processName}" }
            ) { proc ->
                ProcessRowCard(
                    process = proc,
                    settings = settings,
                    onKill = { onKillProcess(proc) },
                    onInspect = {
                        if (!proc.isLinuxRawProcess) onInspectPackage(proc.packageName)
                    }
                )
            }
        }
    }
}

@Composable
private fun ProcessRowCard(
    process: ProcessItem,
    settings: UserSettings,
    onKill: () -> Unit,
    onInspect: () -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, sem.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !process.isLinuxRawProcess, onClick = onInspect)
            .testTag("process_card_${process.pid}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIconImage(
                packageName = process.packageName,
                contentDescription = process.appLabel,
                size = 40.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = process.appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
                Text(
                    text = "PID ${process.pid} • ${process.user} • ${process.processName}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(
                        text = process.stateLabel,
                        accent = when (process.stateLabel) {
                            "Foreground", "Running" -> sem.cpuAccent
                            "FG Service", "Layanan BG" -> sem.warning
                            else -> MaterialTheme.colorScheme.secondary
                        }
                    )
                    if (process.rssKb > 0L) {
                        StatusPill(
                            text = FormatUtils.formatBytes(process.rssKb * 1024L, settings.sizeUnit),
                            accent = sem.ramAccent
                        )
                    }
                    if (process.isBackgroundRestricted) {
                        StatusPill(text = s.bgBlockedPill, accent = sem.danger)
                    }
                }
            }
            IconButton(
                onClick = onKill,
                modifier = Modifier.testTag("kill_process_${process.pid}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.StopCircle,
                    contentDescription = "${s.killProcessDesc} ${process.appLabel}",
                    tint = sem.danger
                )
            }
        }
    }
}
