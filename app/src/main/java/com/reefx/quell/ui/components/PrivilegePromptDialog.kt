package com.reefx.quell.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.reefx.quell.R
import com.reefx.quell.data.system.PrivilegeMode
import com.reefx.quell.data.system.ShizukuStatus
import com.reefx.quell.ui.MainUiState
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.theme.LocalTelemetryColors
import com.reefx.quell.ui.theme.MonoFontFamily

@Composable
fun PrivilegePromptDialog(
    state: MainUiState,
    onRequestShizuku: () -> Unit,
    onRequestRoot: () -> Unit,
    onContinueStandard: () -> Unit
) {
    val s = LocalAppStrings.current
    val sem = LocalTelemetryColors.current

    val shizukuStatusText = when (state.shizukuStatus) {
        ShizukuStatus.GRANTED -> {
            val uidSuffix = if (state.shizukuUid >= 0) " (UID ${state.shizukuUid})" else ""
            s.shizukuStatusGranted + uidSuffix
        }
        ShizukuStatus.NEED_PERMISSION -> s.shizukuStatusNeedPerm
        ShizukuStatus.NOT_RUNNING -> s.shizukuStatusNotRunning
        ShizukuStatus.NOT_INSTALLED -> s.shizukuStatusNotInstalled
    }

    val shizukuButtonLabel = when (state.shizukuStatus) {
        ShizukuStatus.GRANTED -> s.privShizukuGrantedBadge
        ShizukuStatus.NEED_PERMISSION -> s.requestShizukuButton
        ShizukuStatus.NOT_RUNNING -> s.startShizukuButton
        ShizukuStatus.NOT_INSTALLED -> s.installShizukuButton
    }

    val shizukuAccent = when (state.shizukuStatus) {
        ShizukuStatus.GRANTED -> sem.success
        ShizukuStatus.NEED_PERMISSION -> MaterialTheme.colorScheme.primary
        ShizukuStatus.NOT_RUNNING -> sem.warning
        ShizukuStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val rootActive = state.privilegeMode == PrivilegeMode.ROOT
    val rootStatusText = when {
        rootActive -> s.rootStatusActive
        state.isSuAvailableOnDevice -> s.rootStatusAvailable
        else -> s.rootStatusNotFound
    }
    val rootAccent = when {
        rootActive -> sem.success
        state.isSuAvailableOnDevice -> sem.warning
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    AlertDialog(
        onDismissRequest = onContinueStandard,
        icon = {
            Image(
                painter = painterResource(id = R.drawable.ic_quell_logo),
                contentDescription = "Quell",
                modifier = Modifier.size(44.dp)
            )
        },
        title = {
            Text(
                text = s.privilegePromptTitle,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = s.privilegePromptDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Shizuku status card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, shizukuAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (state.shizukuStatus == ShizukuStatus.GRANTED) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.Bolt
                            },
                            contentDescription = "Shizuku",
                            tint = shizukuAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Shizuku",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = shizukuStatusText,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Root status card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, rootAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (rootActive) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.AdminPanelSettings
                            },
                            contentDescription = "Root",
                            tint = rootAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Root (su)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = rootStatusText,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Primary Action: Request Shizuku
                Button(
                    onClick = onRequestShizuku,
                    enabled = !state.isRequestingPrivilege,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("startup_request_shizuku_button")
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(shizukuButtonLabel)
                }

                // Secondary Action: Request Root
                OutlinedButton(
                    onClick = onRequestRoot,
                    enabled = !state.isRequestingPrivilege,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("startup_request_root_button")
                ) {
                    if (state.isRequestingPrivilege) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(s.requestRootButton)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onContinueStandard,
                modifier = Modifier.testTag("startup_continue_standard_button")
            ) {
                Text(s.continueStandardButton)
            }
        }
    )
}
