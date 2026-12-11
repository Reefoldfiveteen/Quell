package com.reefx.quell.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reefx.quell.data.system.AppPermissionDetail
import com.reefx.quell.data.system.AppPermissionMatch
import com.reefx.quell.data.system.ManagedAppInfo
import com.reefx.quell.data.system.PermissionCategory
import com.reefx.quell.ui.MainUiState
import com.reefx.quell.ui.PermissionStatusFilter
import com.reefx.quell.ui.components.AppIconImage
import com.reefx.quell.ui.components.StatusPill
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.theme.LocalTelemetryColors
import com.reefx.quell.ui.theme.MonoFontFamily
import com.reefx.quell.ui.theme.QuellIcons

@Composable
fun PermissionsScreen(
    state: MainUiState,
    onSelectCategory: (PermissionCategory) -> Unit,
    onSelectStatusFilter: (PermissionStatusFilter) -> Unit,
    onTogglePermission: (ManagedAppInfo, AppPermissionDetail) -> Unit,
    onInspectApp: (ManagedAppInfo) -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current

    val matchedApps = remember(state.permissionMatches, state.permissionStatusFilter) {
        if (state.permissionStatusFilter == PermissionStatusFilter.ALL) {
            state.permissionMatches
        } else {
            state.permissionMatches.mapNotNull { match ->
                val perms = match.matchingPermissions.filter { p ->
                    when (state.permissionStatusFilter) {
                        PermissionStatusFilter.ALL -> true
                        PermissionStatusFilter.GRANTED -> p.isGranted
                        PermissionStatusFilter.DENIED -> !p.isGranted
                    }
                }
                if (perms.isEmpty()) null else AppPermissionMatch(match.app, perms)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = QuellIcons.Security,
                    contentDescription = s.permissionsTitle,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(s.permissionsTitle, style = MaterialTheme.typography.headlineSmall)
                    val catText = s.categoryLabel(state.selectedPermissionCategory)
                    val suffix = if (s.permissionsInCategory.isNotBlank()) " ${s.permissionsInCategory}" else ""
                    Text(
                        text = "${matchedApps.size} ${s.permissionsSubtitlePrefix} $catText$suffix",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Category Pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PermissionCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = state.selectedPermissionCategory == cat,
                        onClick = { onSelectCategory(cat) },
                        label = { Text(s.categoryLabel(cat)) },
                        modifier = Modifier.testTag("perm_cat_${cat.name.lowercase()}")
                    )
                }
            }

            // Granted / Denied Filter
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PermissionStatusFilter.entries.forEach { status ->
                    FilterChip(
                        selected = state.permissionStatusFilter == status,
                        onClick = { onSelectStatusFilter(status) },
                        label = { Text(s.statusFilterLabel(status)) },
                        modifier = Modifier.testTag("perm_status_${status.name.lowercase()}")
                    )
                }
            }
        }

        if (state.isLoadingPermissions) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (matchedApps.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = s.noPermissionsMatch,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("permissions_lazy_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = matchedApps, key = { it.app.packageName }) { match ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, sem.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onInspectApp(match.app) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AppIconImage(
                                    packageName = match.app.packageName,
                                    contentDescription = match.app.appLabel,
                                    size = 38.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = match.app.appLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee()
                                    )
                                    Text(
                                        text = match.app.packageName,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                StatusPill(
                                    text = "${match.matchingPermissions.count { it.isGranted }}/${match.matchingPermissions.size}",
                                    accent = MaterialTheme.colorScheme.primary
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                match.matchingPermissions.forEach { perm ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        onClick = { onTogglePermission(match.app, perm) },
                                        modifier = Modifier.testTag("perm_toggle_${match.app.packageName}_${perm.shortName}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = perm.shortName,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFamily = MonoFontFamily,
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            StatusPill(
                                                text = if (perm.isGranted) s.permGrantedPill else s.permDeniedPill,
                                                accent = if (perm.isGranted) sem.success else MaterialTheme.colorScheme.outline
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
