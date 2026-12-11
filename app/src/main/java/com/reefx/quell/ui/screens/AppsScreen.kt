package com.reefx.quell.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reefx.quell.data.local.UserSettings
import com.reefx.quell.data.system.ManagedAppInfo
import com.reefx.quell.ui.AppFilter
import com.reefx.quell.ui.AppSort
import com.reefx.quell.ui.FormatUtils
import com.reefx.quell.ui.MainUiState
import com.reefx.quell.ui.components.AppIconImage
import com.reefx.quell.ui.components.StatusPill
import com.reefx.quell.ui.i18n.LocalAppStrings
import com.reefx.quell.ui.theme.LocalTelemetryColors
import com.reefx.quell.ui.theme.MonoFontFamily
import com.reefx.quell.ui.theme.QuellIcons

@Composable
fun AppsScreen(
    state: MainUiState,
    settings: UserSettings,
    onQueryChange: (String) -> Unit,
    onFilterChange: (AppFilter) -> Unit,
    onSortChange: (AppSort) -> Unit,
    onRefresh: () -> Unit,
    onInspectApp: (ManagedAppInfo) -> Unit,
    onToggleBatchSelect: (String) -> Unit,
    onClearBatchSelection: () -> Unit,
    onApplyBatchRestrict: () -> Unit,
    onQuickToggleBgRestrict: (ManagedAppInfo) -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    var sortMenuOpen by remember { mutableStateOf(false) }

    val filteredApps = remember(state.apps, state.appQuery, state.appFilter, state.appSort) {
        val q = state.appQuery.trim().lowercase()
        val matching = state.apps.filter { app ->
            val filterMatch = when (state.appFilter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.isSystemApp
                AppFilter.SYSTEM -> app.isSystemApp
                AppFilter.AUTO_START -> app.hasBootAutoStart
                AppFilter.RESTRICTED -> app.isBackgroundRestricted
                AppFilter.FROZEN -> !app.isEnabled
            }
            val queryMatch = q.isEmpty() ||
                app.appLabel.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            filterMatch && queryMatch
        }
        when (state.appSort) {
            AppSort.NAME -> matching.sortedBy { it.appLabel.lowercase() }
            AppSort.APK_SIZE -> matching.sortedByDescending { it.apkSizeBytes }
            AppSort.LAST_UPDATED -> matching.sortedByDescending { it.lastUpdateTime }
            AppSort.PERMISSIONS -> matching.sortedByDescending { it.grantedPermissionCount }
            AppSort.TARGET_SDK -> matching.sortedByDescending { it.targetSdk }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + Search + Sort
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.appsManagerTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "${filteredApps.size}/${state.apps.size} • ${s.appsCountSubtitle}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    Box {
                        IconButton(
                            onClick = { sortMenuOpen = true },
                            modifier = Modifier.testTag("apps_sort_button")
                        ) {
                            Icon(QuellIcons.Sort, contentDescription = s.sortAppsDesc)
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false }
                        ) {
                            AppSort.entries.forEach { sort ->
                                DropdownMenuItem(
                                    text = { Text(s.sortLabel(sort)) },
                                    onClick = {
                                        onSortChange(sort)
                                        sortMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("apps_refresh_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = s.refreshAppsDesc)
                    }
                }
            }

            OutlinedTextField(
                value = state.appQuery,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apps_search_input"),
                placeholder = { Text(s.searchAppsHint) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.appQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = s.clearSearchDesc)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.appFilter == filter,
                        onClick = { onFilterChange(filter) },
                        label = { Text(s.filterLabel(filter)) },
                        modifier = Modifier.testTag("app_filter_${filter.name.lowercase()}")
                    )
                }
            }

            // Batch Operation Banner
            AnimatedVisibility(visible = state.selectedBatchPackages.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${state.selectedBatchPackages.size} ${s.selectedBatchCount}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onApplyBatchRestrict,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = sem.danger,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("batch_block_bg_button")
                            ) {
                                Icon(QuellIcons.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(s.blockBgAction)
                            }
                            IconButton(onClick = onClearBatchSelection) {
                                Icon(Icons.Rounded.Close, contentDescription = s.closeLabel)
                            }
                        }
                    }
                }
            }
        }

        if (state.isLoadingApps) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(s.scanningPackages, style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else if (filteredApps.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = s.noAppsFound,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("apps_lazy_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = filteredApps, key = { it.packageName }) { app ->
                    val isBatchSelected = state.selectedBatchPackages.contains(app.packageName)
                    AppItemCard(
                        app = app,
                        settings = settings,
                        isBatchSelected = isBatchSelected,
                        onClick = {
                            if (state.selectedBatchPackages.isNotEmpty()) {
                                onToggleBatchSelect(app.packageName)
                            } else {
                                onInspectApp(app)
                            }
                        },
                        onLongClick = { onToggleBatchSelect(app.packageName) },
                        onQuickToggleBgRestrict = { onQuickToggleBgRestrict(app) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppItemCard(
    app: ManagedAppInfo,
    settings: UserSettings,
    isBatchSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onQuickToggleBgRestrict: () -> Unit
) {
    val sem = LocalTelemetryColors.current
    val s = LocalAppStrings.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isBatchSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isBatchSelected) 1.5.dp else 1.dp,
            color = if (isBatchSelected) MaterialTheme.colorScheme.primary else sem.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("app_card_${app.packageName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box {
                AppIconImage(
                    packageName = app.packageName,
                    contentDescription = app.appLabel,
                    size = 44.dp
                )
                if (isBatchSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(18.dp)
                            .align(Alignment.BottomEnd)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = app.appLabel,
                    style = MaterialTheme.typography.titleMedium,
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
                    StatusPill(
                        text = FormatUtils.formatBytes(app.apkSizeBytes, settings.sizeUnit),
                        accent = MaterialTheme.colorScheme.primary
                    )
                    StatusPill(
                        text = "API ${app.targetSdk}",
                        accent = MaterialTheme.colorScheme.secondary
                    )
                    if (!app.isEnabled) {
                        StatusPill(text = s.frozenPill, accent = MaterialTheme.colorScheme.primary)
                    }
                    if (app.hasBootAutoStart) {
                        StatusPill(text = s.filterAutoStart, accent = sem.warning)
                    }
                    if (app.isBackgroundRestricted) {
                        StatusPill(text = s.bgBlockedPill, accent = sem.danger)
                    }
                }
            }

            IconButton(
                onClick = onQuickToggleBgRestrict,
                modifier = Modifier.testTag("quick_bg_block_${app.packageName}")
            ) {
                Icon(
                    imageVector = QuellIcons.Block,
                    contentDescription = "${s.disableBgStartTitle}: ${app.appLabel}",
                    tint = if (app.isBackgroundRestricted) sem.danger else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
