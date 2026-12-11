package com.reefx.quell.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reefx.quell.data.local.SizeUnit
import com.reefx.quell.data.system.ManagedAppInfo
import com.reefx.quell.ui.FormatUtils
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.theme.LocalTelemetryColors
import com.reefx.quell.ui.theme.MonoFontFamily
import com.reefx.quell.ui.theme.QuellIcons

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppDetailSheet(
    app: ManagedAppInfo,
    sizeUnit: SizeUnit,
    isLoadingDetail: Boolean = false,
    onDismiss: () -> Unit,
    onToggleBackgroundRestrict: (Boolean) -> Unit,
    onShowAdbCommand: () -> Unit,
    onLaunchApp: () -> Unit,
    onForceStop: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDisable: () -> Unit,
    onClearCache: () -> Unit,
    onExportApk: () -> Unit,
    onShareApk: () -> Unit,
    onUninstall: () -> Unit,
    onPinShortcut: () -> Unit,
    onTogglePermission: (String, Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // App Identity Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AppIconImage(
                    packageName = app.packageName,
                    contentDescription = "Ikon ${app.appLabel}",
                    size = 56.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.appLabel,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusPill(
                            text = "v${app.versionName} (${app.versionCode})",
                            accent = MaterialTheme.colorScheme.primary
                        )
                        StatusPill(
                            text = if (app.isSystemApp) s.systemPill else s.userPill,
                            accent = if (app.isSystemApp) sem.warning else sem.success
                        )
                        if (!app.isEnabled) {
                            StatusPill(text = s.frozenPill, accent = MaterialTheme.colorScheme.primary)
                        }
                        if (app.hasBootAutoStart) {
                            StatusPill(text = s.bootAutoStartPill, accent = sem.danger)
                        }
                    }
                }
            }

            // Dedicated Background Auto-Start Blocker Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (app.isBackgroundRestricted) {
                    sem.dangerContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                border = BorderStroke(
                    1.dp,
                    if (app.isBackgroundRestricted) sem.danger.copy(alpha = 0.5f) else sem.cardBorder
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = QuellIcons.Block,
                                contentDescription = null,
                                tint = if (app.isBackgroundRestricted) sem.danger else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = s.disableBgStartTitle,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (app.isBackgroundRestricted) {
                                        s.disableBgStartActiveDesc
                                    } else {
                                        s.disableBgStartInactiveDesc
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = app.isBackgroundRestricted,
                            onCheckedChange = onToggleBackgroundRestrict,
                            modifier = Modifier.testTag("detail_bg_restrict_switch")
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onShowAdbCommand,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("detail_adb_cmd_button")
                        ) {
                            Icon(QuellIcons.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.adbCommandButton, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("detail_battery_settings_button")
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.infoBatteryButton, maxLines = 1)
                        }
                    }
                }
            }

            // Primary Buge-style Action Grid
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onLaunchApp,
                    modifier = Modifier.testTag("detail_launch_button")
                ) {
                    Icon(QuellIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.launchAppButton)
                }
                Button(
                    onClick = onForceStop,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = sem.danger,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("detail_force_stop_button")
                ) {
                    Icon(QuellIcons.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.forceStopButton)
                }
                FilledTonalButton(
                    onClick = onExportApk,
                    modifier = Modifier.testTag("detail_export_apk_button")
                ) {
                    Icon(QuellIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.exportApkButton)
                }
                OutlinedButton(
                    onClick = onShareApk,
                    modifier = Modifier.testTag("detail_share_apk_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.shareApkButton)
                }
                if (app.isEnabled) {
                    OutlinedButton(
                        onClick = onToggleDisable,
                        modifier = Modifier.testTag("detail_freeze_button")
                    ) {
                        Icon(QuellIcons.AcUnit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.freezeAppButton)
                    }
                } else {
                    Button(
                        onClick = onToggleDisable,
                        modifier = Modifier.testTag("detail_unfreeze_button")
                    ) {
                        Icon(QuellIcons.WbSunny, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.enableAppButton)
                    }
                }
                if (!app.isSystemApp) {
                    OutlinedButton(
                        onClick = onPinShortcut,
                        modifier = Modifier.testTag("detail_pin_shortcut_button")
                    ) {
                        Icon(QuellIcons.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.pinShortcutButton)
                    }
                }
                OutlinedButton(
                    onClick = onClearCache,
                    modifier = Modifier.testTag("detail_clear_cache_button")
                ) {
                    Icon(QuellIcons.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.clearCacheButton)
                }
                if (!app.isSystemApp) {
                    OutlinedButton(
                        onClick = onUninstall,
                        modifier = Modifier.testTag("detail_uninstall_button")
                    ) {
                        Icon(
                            QuellIcons.DeleteOutline,
                            contentDescription = null,
                            tint = sem.danger,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.uninstallButton, color = sem.danger)
                    }
                }
            }

            HorizontalDivider(color = sem.cardBorder)

            // Deep Technical Metadata (Buge App Manager Insights)
            Text(
                text = s.technicalMetadataTitle,
                style = MaterialTheme.typography.titleMedium
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, sem.cardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetadataRow(s.metaApkSize, FormatUtils.formatBytes(app.apkSizeBytes, sizeUnit))
                    MetadataRow(s.metaSdk, "API ${app.targetSdk} / API ${app.minSdk}")
                    MetadataRow(s.metaUid, app.uid.toString())
                    MetadataRow(s.metaInstallSource, app.installSource)
                    MetadataRow(
                        s.metaCurrentState,
                        when {
                            !app.isEnabled -> s.frozenPill
                            app.isStopped -> s.metaStateStopped
                            else -> s.metaStateActive
                        }
                    )
                    MetadataRow(s.metaLastUpdated, FormatUtils.formatDateTime(app.lastUpdateTime))
                    MetadataRow("SHA-256", app.sha256Signature.ifBlank { if (isLoadingDetail) "…" else "—" })
                }
            }

            // Permissions Breakdown
            val totalPermCount = maxOf(app.permissionCount, app.permissions.size)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = QuellIcons.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${s.appPermissionsTitle} (${app.grantedPermissionCount}/$totalPermCount)",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            if (isLoadingDetail && app.permissions.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            } else if (app.permissions.isEmpty()) {
                Text(
                    text = s.noSpecialPermissions,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    app.permissions.take(18).forEach { perm ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            onClick = { onTogglePermission(perm.permissionName, perm.isGranted) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = perm.shortName,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = s.categoryLabel(perm.category),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPill(
                                    text = if (perm.isGranted) s.permGrantedPill else s.permDeniedPill,
                                    accent = if (perm.isGranted) sem.success else MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                    if (app.permissions.size > 18) {
                        Text(
                            text = "+${app.permissions.size - 18} ${s.morePermissionsHint}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = accent,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
