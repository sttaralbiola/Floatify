package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.FloatDockSettings
import com.example.data.InstalledAppInfo
import com.example.data.LaunchMode
import com.example.ui.AppFilter
import com.example.ui.components.AppIconImage
import com.example.ui.components.EmptyDockHint
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.StatusEmerald

@Composable
fun AppPickerScreen(
    settings: FloatDockSettings,
    installedApps: List<InstalledAppInfo>,
    isLoading: Boolean,
    searchQuery: String,
    activeFilter: AppFilter,
    onSearchChanged: (String) -> Unit,
    onFilterChanged: (AppFilter) -> Unit,
    onRefreshApps: () -> Unit,
    onToggleApp: (String) -> Unit,
    onCycleMode: (String, LaunchMode?) -> Unit,
    onMoveApp: (String, Int) -> Unit,
    onLaunchFloating: (String, LaunchMode?) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedMap = remember(settings.selectedApps) {
        settings.selectedApps.associateBy { it.packageName }
    }

    val filteredApps = remember(installedApps, searchQuery, activeFilter, selectedMap) {
        val q = searchQuery.trim().lowercase()
        val list = installedApps.filter { app ->
            val matchesQuery = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            val matchesFilter = when (activeFilter) {
                AppFilter.ALL -> true
                AppFilter.SELECTED -> selectedMap.containsKey(app.packageName)
                AppFilter.USER -> !app.isSystemApp
            }
            matchesQuery && matchesFilter
        }
        if (activeFilter == AppFilter.SELECTED) {
            val order = settings.selectedApps.mapIndexed { idx, c -> c.packageName to idx }.toMap()
            list.sortedBy { order[it.packageName] ?: Int.MAX_VALUE }
        } else {
            list
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(10.dp))
            SectionHeader(
                title = "Floating Dock Apps",
                subtitle = "${settings.selectedApps.size} selected for your floating bubble menu",
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (settings.selectedApps.isNotEmpty()) {
                            IconButton(
                                onClick = onClearAll,
                                modifier = Modifier.testTag("clear_apps_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Clear selected apps",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = onRefreshApps,
                            modifier = Modifier.testTag("refresh_apps_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh installed apps",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChanged,
                placeholder = { Text("Search installed apps or package...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChanged("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("app_search_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Filter Chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AppFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        AppFilter.ALL -> installedApps.size
                        AppFilter.SELECTED -> settings.selectedApps.size
                        AppFilter.USER -> installedApps.count { !it.isSystemApp }
                    }
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { onFilterChanged(filter) },
                        label = {
                            Text(
                                text = "${filter.label} ($count)",
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Loading installed apps...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (filteredApps.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyDockHint(
                        icon = Icons.Rounded.Search,
                        title = "No matching apps",
                        message = if (activeFilter == AppFilter.SELECTED) {
                            "Switch to All and tap '+' to add apps into your floating bubble."
                        } else {
                            "Try a different search term or refresh the app list."
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        val cfg = selectedMap[app.packageName]
                        val isSelected = cfg != null
                        val effectiveMode = cfg?.modeOverride ?: settings.defaultLaunchMode
                        val selectedIndex = settings.selectedApps.indexOfFirst { it.packageName == app.packageName }

                        AppPickerRow(
                            app = app,
                            isSelected = isSelected,
                            effectiveMode = effectiveMode,
                            canMoveUp = activeFilter == AppFilter.SELECTED && selectedIndex > 0,
                            canMoveDown = activeFilter == AppFilter.SELECTED &&
                                selectedIndex in 0 until settings.selectedApps.lastIndex,
                            onToggle = { onToggleApp(app.packageName) },
                            onCycleMode = {
                                val next = when (cfg?.modeOverride) {
                                    null -> LaunchMode.NATIVE_FREEFORM
                                    LaunchMode.NATIVE_FREEFORM -> LaunchMode.VIRTUAL_DISPLAY
                                    LaunchMode.VIRTUAL_DISPLAY -> null
                                }
                                onCycleMode(app.packageName, next)
                            },
                            onMoveUp = { onMoveApp(app.packageName, -1) },
                            onMoveDown = { onMoveApp(app.packageName, 1) },
                            onFloatNow = { onLaunchFloating(app.packageName, effectiveMode) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppPickerRow(
    app: InstalledAppInfo,
    isSelected: Boolean,
    effectiveMode: LaunchMode,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    onCycleMode: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onFloatNow: () -> Unit
) {
    val accent = if (effectiveMode == LaunchMode.VIRTUAL_DISPLAY) {
        MaterialTheme.colorScheme.primary
    } else {
        StatusEmerald
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onToggle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AppIconImage(bitmap = app.iconBitmap, label = app.label, size = 44.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Float now icon button (>= 48.dp touch target)
                IconButton(onClick = onFloatNow) {
                    Icon(
                        imageVector = Icons.Rounded.PictureInPictureAlt,
                        contentDescription = "Float ${app.label} now",
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Selection toggle indicator inside 48dp IconButton
                IconButton(onClick = onToggle) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = if (isSelected) "Remove ${app.label}" else "Add ${app.label}",
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (isSelected) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onCycleMode)
                    ) {
                        Text(
                            text = "Mode: ${effectiveMode.label}  (tap to switch)",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    if (canMoveUp || canMoveDown) {
                        Row {
                            IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Move up",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = "Move down",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
