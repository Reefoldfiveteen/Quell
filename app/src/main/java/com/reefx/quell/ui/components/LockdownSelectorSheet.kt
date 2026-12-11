package com.reefx.quell.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reefx.quell.data.system.ManagedAppInfo
import com.reefx.quell.ui.LockdownUiState
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.theme.LocalTelemetryColors
import com.reefx.quell.ui.theme.MonoFontFamily
import com.reefx.quell.ui.theme.QuellIcons

/**
 * Compact Lockdown Mode control card shared across Monitor (Dashboard) & BG Guard tabs.
 */
@Composable
fun LockdownControlCard(
    lockdown: LockdownUiState,
    userAppsCount: Int,
    tagPrefix: String,
    onToggleMaster: (Boolean) -> Unit,
    onOpenSelector: () -> Unit,
    onOpenLockdownDisplay: () -> Unit,
    onRequestExitLockdown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    val borderColor = if (lockdown.isActive) {
        sem.danger.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
    }
    val toFreezeCount = if (lockdown.isActive) {
        lockdown.suspendedCount
    } else {
        (userAppsCount - lockdown.whitelistedPackages.size).coerceAtLeast(0)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (lockdown.isActive) {
            sem.dangerContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("${tagPrefix}_lockdown_card")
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
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (lockdown.isActive) QuellIcons.Lock else QuellIcons.LockOpen,
                        contentDescription = s.lockdownTitle,
                        tint = if (lockdown.isActive) sem.danger else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(s.lockdownTitle, style = MaterialTheme.typography.titleMedium)
                            StatusPill(
                                text = if (lockdown.isActive) s.lockdownActivePill else s.lockdownInactivePill,
                                accent = if (lockdown.isActive) sem.danger else MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = s.lockdownSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = lockdown.isActive,
                    enabled = !lockdown.isTransitioning,
                    onCheckedChange = onToggleMaster,
                    modifier = Modifier.testTag("${tagPrefix}_lockdown_switch")
                )
            }

            // Compact summary metrics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LockdownStatPill(
                    label = s.lockdownWhitelistCountLabel,
                    value = lockdown.whitelistedPackages.size.toString(),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                LockdownStatPill(
                    label = s.lockdownFreezeTargetLabel,
                    value = toFreezeCount.toString(),
                    accent = sem.danger,
                    modifier = Modifier.weight(1f)
                )
                LockdownStatPill(
                    label = s.lockdownSafeProtectedLabel,
                    value = lockdown.safeListPackages.size.toString(),
                    accent = sem.success,
                    modifier = Modifier.weight(1f)
                )
            }

            // Live mass-suspend / unsuspend progress bar
            AnimatedVisibility(visible = lockdown.isTransitioning) {
                LockdownProgressBar(
                    label = if (lockdown.isSuspending) s.lockdownSuspendingProgress else s.lockdownRestoringProgress,
                    current = lockdown.progressCurrent,
                    total = lockdown.progressTotal
                )
            }

            // Action Buttons
            if (lockdown.isActive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenLockdownDisplay,
                        enabled = !lockdown.isTransitioning,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("${tagPrefix}_lockdown_open_display_button")
                    ) {
                        Icon(QuellIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.lockdownOpenDisplayButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = onRequestExitLockdown,
                        enabled = !lockdown.isTransitioning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = sem.danger,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("${tagPrefix}_lockdown_exit_button")
                    ) {
                        Icon(QuellIcons.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.lockdownExitButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                OutlinedButton(
                    onClick = onOpenSelector,
                    enabled = !lockdown.isTransitioning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("${tagPrefix}_lockdown_configure_button")
                ) {
                    Icon(QuellIcons.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.lockdownConfigureButton, maxLines = 1)
                }
            } else {
                FilledTonalButton(
                    onClick = onOpenSelector,
                    enabled = !lockdown.isTransitioning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("${tagPrefix}_lockdown_configure_button")
                ) {
                    Icon(QuellIcons.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(s.lockdownConfigureButton, maxLines = 1)
                }
            }
        }
    }
}

/**
 * Dedicated "Quell Lockdown" Whitelist Selector & Master Toggle Bottom Sheet.
 * Filters strictly to user-installed (non-system) apps outside the immutable/dynamic Safe-List.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LockdownSelectorSheet(
    apps: List<ManagedAppInfo>,
    lockdown: LockdownUiState,
    onDismiss: () -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onToggleWhitelist: (String) -> Unit,
    onClearWhitelist: () -> Unit,
    onOpenLockdownDisplay: () -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by rememberSaveable { mutableStateOf("") }

    // Clean & safe user-installed app list (excludes system apps and protected Safe-List packages)
    val eligibleUserApps = remember(apps, lockdown.safeListPackages) {
        apps.filter { app ->
            !app.isSystemApp && !lockdown.safeListPackages.contains(app.packageName)
        }
    }

    val filteredApps = remember(eligibleUserApps, searchQuery, lockdown.whitelistedPackages) {
        val q = searchQuery.trim().lowercase()
        eligibleUserApps
            .filter { app ->
                q.isEmpty() ||
                    app.appLabel.lowercase().contains(q) ||
                    app.packageName.lowercase().contains(q)
            }
            .sortedWith(
                compareByDescending<ManagedAppInfo> { lockdown.whitelistedPackages.contains(it.packageName) }
                    .thenBy { it.appLabel.lowercase() }
            )
    }

    val whitelistedCount = remember(eligibleUserApps, lockdown.whitelistedPackages) {
        eligibleUserApps.count { lockdown.whitelistedPackages.contains(it.packageName) }
    }
    val toFreezeCount = (eligibleUserApps.size - whitelistedCount).coerceAtLeast(0)

    ModalBottomSheet(
        onDismissRequest = { if (!lockdown.isTransitioning) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxHeight(0.92f)
            .testTag("lockdown_selector_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (lockdown.isActive) QuellIcons.Lock else QuellIcons.Shield,
                        contentDescription = s.lockdownSheetTitle,
                        tint = if (lockdown.isActive) sem.danger else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(s.lockdownSheetTitle, style = MaterialTheme.typography.titleLarge)
                        StatusPill(
                            text = if (lockdown.isActive) s.lockdownActivePill else s.lockdownInactivePill,
                            accent = if (lockdown.isActive) sem.danger else MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    enabled = !lockdown.isTransitioning,
                    modifier = Modifier.testTag("lockdown_sheet_close_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = s.closeLabel)
                }
            }

            // Master ON/OFF Toggle Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (lockdown.isActive) {
                    sem.dangerContainer.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(
                    1.dp,
                    if (lockdown.isActive) sem.danger.copy(alpha = 0.55f) else sem.cardBorder
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.lockdownMasterToggleTitle, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (lockdown.isActive) s.lockdownMasterToggleOnDesc else s.lockdownMasterToggleOffDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = lockdown.isActive,
                            enabled = !lockdown.isTransitioning,
                            onCheckedChange = onToggleMaster,
                            modifier = Modifier.testTag("lockdown_master_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LockdownStatPill(
                            label = s.lockdownWhitelistCountLabel,
                            value = whitelistedCount.toString(),
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        LockdownStatPill(
                            label = s.lockdownFreezeTargetLabel,
                            value = toFreezeCount.toString(),
                            accent = sem.danger,
                            modifier = Modifier.weight(1f)
                        )
                        LockdownStatPill(
                            label = s.lockdownSafeProtectedLabel,
                            value = lockdown.safeListPackages.size.toString(),
                            accent = sem.success,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AnimatedVisibility(visible = lockdown.isTransitioning) {
                        LockdownProgressBar(
                            label = if (lockdown.isSuspending) s.lockdownSuspendingProgress else s.lockdownRestoringProgress,
                            current = lockdown.progressCurrent,
                            total = lockdown.progressTotal
                        )
                    }

                    if (lockdown.isActive && !lockdown.isTransitioning) {
                        FilledTonalButton(
                            onClick = onOpenLockdownDisplay,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("lockdown_sheet_open_display_button")
                        ) {
                            Icon(QuellIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(s.lockdownOpenDisplayButton)
                        }
                    }
                }
            }

            // Hardcoded + Dynamic Safe-List Notice
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, sem.success.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = QuellIcons.Security,
                        contentDescription = s.lockdownSafeProtectedLabel,
                        tint = sem.success,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = s.lockdownSafeListNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Search Bar + Quick Clear
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lockdown_search_input"),
                    placeholder = { Text(s.lockdownSearchUserAppsHint, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = s.clearSearchDesc)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                if (whitelistedCount > 0) {
                    TextButton(
                        onClick = onClearWhitelist,
                        enabled = !lockdown.isTransitioning,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("lockdown_clear_whitelist_button")
                    ) {
                        Text(s.lockdownClearWhitelistButton)
                    }
                }
            }

            // User-Installed Apps Checklist
            if (filteredApps.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                ) {
                    Text(
                        text = s.lockdownNoUserAppsHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .testTag("lockdown_user_apps_list"),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = filteredApps, key = { it.packageName }) { app ->
                        val isWhitelisted = lockdown.whitelistedPackages.contains(app.packageName)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isWhitelisted) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isWhitelisted) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else sem.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .clickable(enabled = !lockdown.isTransitioning) {
                                    onToggleWhitelist(app.packageName)
                                }
                                .testTag("lockdown_whitelist_${app.packageName}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppIconImage(
                                    packageName = app.packageName,
                                    contentDescription = app.appLabel,
                                    size = 40.dp
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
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
                                }
                                Checkbox(
                                    checked = isWhitelisted,
                                    enabled = !lockdown.isTransitioning,
                                    onCheckedChange = { onToggleWhitelist(app.packageName) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LockdownExitConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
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
                onClick = onConfirm,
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
                onClick = onDismiss,
                modifier = Modifier.testTag("lockdown_exit_cancel_button")
            ) {
                Text(s.lockdownCancelAction)
            }
        }
    )
}

@Composable
private fun LockdownStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LockdownProgressBar(
    label: String,
    current: Int,
    total: Int
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lockdown_progress_container"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (total > 0) {
                Text(
                    text = "$current / $total",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (total > 0) {
            LinearProgressIndicator(
                progress = { (current.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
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
