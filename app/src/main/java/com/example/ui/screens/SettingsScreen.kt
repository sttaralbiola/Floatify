package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FloatDockSettings
import com.example.data.LogSeverity
import com.example.data.SystemLogEntry
import com.example.shizuku.ShizukuUiState
import com.example.ui.SystemPermissionsState
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusRose

@Composable
fun SettingsScreen(
    settings: FloatDockSettings,
    shizuku: ShizukuUiState,
    permissions: SystemPermissionsState,
    isBusy: Boolean,
    isWakeLockHeld: Boolean,
    isScreenOff: Boolean,
    shellOutput: String?,
    logs: List<SystemLogEntry>,
    onConnectShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onEnableFreeform: () -> Unit,
    onWhitelistApps: () -> Unit,
    onTrimRam: () -> Unit,
    onRunShellCommand: (String) -> Unit,
    onRunSelfTest: () -> Unit,
    onToggleWakeLock: (Boolean) -> Unit,
    onToggleWifiLock: (Boolean) -> Unit,
    onToggleKeepSurface: (Boolean) -> Unit,
    onToggleStartOnBoot: (Boolean) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var shellInput by remember { mutableStateOf("") }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                SectionHeader(
                    title = "Shizuku & Background Guard",
                    subtitle = "Privileged freeform control, cache cleaner & screen-off guard"
                )
            }

            // Shizuku Diagnostics & Power Actions Card
            item {
                GlassCard(
                    cornerRadius = 24.dp,
                    accentBorder = if (shizuku.isReady) StatusEmerald.copy(alpha = 0.42f)
                    else StatusAmber.copy(alpha = 0.42f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        (if (shizuku.isReady) StatusEmerald else StatusAmber).copy(alpha = 0.14f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    tint = if (shizuku.isReady) StatusEmerald else StatusAmber
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Shizuku Engine",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = shizuku.privilegeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (shizuku.isReady) StatusEmerald else StatusAmber
                                )
                            }
                        }
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            StatusPill(
                                label = if (shizuku.isReady) "BOUND" else "OFFLINE",
                                dotColor = if (shizuku.isReady) StatusEmerald else StatusAmber,
                                pulse = shizuku.isReady
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = shizuku.lastStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FlagBadge(
                            label = "Freeform",
                            enabled = shizuku.freeformEnabled,
                            modifier = Modifier.weight(1f)
                        )
                        FlagBadge(
                            label = "Resizable",
                            enabled = shizuku.forceResizableEnabled,
                            modifier = Modifier.weight(1f)
                        )
                        FlagBadge(
                            label = "MultiWin",
                            enabled = shizuku.nonResizableMultiWindowEnabled,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onConnectShizuku,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("connect_shizuku_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(if (shizuku.isReady) "Re-sync" else "Connect Shizuku")
                        }
                        OutlinedButton(
                            onClick = onOpenShizuku,
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onEnableFreeform,
                            enabled = shizuku.isReady && !isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("enable_freeform_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Enable Freeform", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = onWhitelistApps,
                            enabled = shizuku.isReady && !isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("whitelist_apps_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Whitelist", maxLines = 1)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onTrimRam,
                            enabled = shizuku.isReady && !isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("trim_ram_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CleaningServices,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Trim RAM", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onRunSelfTest,
                            enabled = shizuku.isReady && !isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Self Test", maxLines = 1)
                        }
                    }

                    // Shizuku Mini Shell Runner
                    AnimatedVisibility(visible = shizuku.isReady) {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            Text(
                                text = "Quick Shizuku Shell",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = shellInput,
                                    onValueChange = { shellInput = it },
                                    placeholder = { Text("e.g. dumpsys window displays") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("shizuku_shell_input")
                                )
                                IconButton(
                                    onClick = { onRunShellCommand(shellInput) },
                                    enabled = shellInput.isNotBlank() && !isBusy
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = "Run command",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (!shellOutput.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = shellOutput.take(600),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Background & Screen-Off Keep-Alive Settings
            item {
                GlassCard(cornerRadius = 24.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.LockClock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Screen-Off & Background",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        StatusPill(
                            label = if (isWakeLockHeld) "LOCK HELD" else if (isScreenOff) "SCREEN OFF" else "IDLE",
                            dotColor = if (isWakeLockHeld) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            pulse = isWakeLockHeld
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingsToggleRow(
                        title = "Partial WakeLock (Screen Off)",
                        subtitle = "Keeps CPU and minimized floating apps running with screen off",
                        checked = settings.keepScreenOffWakeLock,
                        onCheckedChange = onToggleWakeLock
                    )
                    SettingsToggleRow(
                        title = "Wi-Fi Keep-Alive Lock",
                        subtitle = "Maintains low-latency network while screen is locked",
                        checked = settings.keepWifiWakeLock,
                        onCheckedChange = onToggleWifiLock
                    )
                    SettingsToggleRow(
                        title = "Keep Virtual Surface Alive",
                        subtitle = "Uses offscreen SurfaceTexture after tapping '-' so apps never pause",
                        checked = settings.keepVirtualSurfaceAlive,
                        onCheckedChange = onToggleKeepSurface
                    )
                    SettingsToggleRow(
                        title = "Start bubble after reboot",
                        subtitle = "Automatically restarts FloatDock when device boots",
                        checked = settings.startOnBoot,
                        onCheckedChange = onToggleStartOnBoot
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onOpenBatterySettings,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BatteryChargingFull,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (permissions.batteryUnrestricted) "Battery OK" else "Battery", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenAppSettings,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("App Info", maxLines = 1)
                        }
                    }
                }
            }

            // Appearance Card
            item {
                GlassCard(cornerRadius = 22.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.DarkMode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "App Appearance",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsToggleRow(
                        title = "Carbon Black Theme",
                        subtitle = "Switch between obsidian black and frosted silver",
                        checked = settings.useDarkTheme,
                        onCheckedChange = onToggleDarkTheme
                    )
                }
            }

            // Shizuku Quick Setup Guide
            item {
                GlassCard(cornerRadius = 22.dp) {
                    Text(
                        text = "How to Enable Shizuku (No Root)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    GuideStep("1", "Install and open Shizuku, then enable Developer Options & Wireless Debugging.")
                    GuideStep("2", "Tap Pairing in Shizuku and enter the 6-digit Wireless Debugging code.")
                    GuideStep("3", "Tap Start in Shizuku. Return to FloatDock and tap Connect Shizuku.")
                    GuideStep("4", "Tap Enable Freeform + Whitelist, then set Battery to Unrestricted for screen-off execution.")
                }
            }

            // Live Activity & Diagnostic Log
            item {
                SectionHeader(
                    title = "Live System Log",
                    subtitle = "Shizuku commands, floating windows & screen-off events",
                    trailing = {
                        if (logs.isNotEmpty()) {
                            IconButton(onClick = onClearLogs) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Clear logs"
                                )
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                GlassCard(cornerRadius = 20.dp) {
                    if (logs.isEmpty()) {
                        Text(
                            text = "Events will appear here as Shizuku and floating windows run.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            logs.take(18).forEach { entry ->
                                val dotColor = when (entry.severity) {
                                    LogSeverity.SUCCESS -> StatusEmerald
                                    LogSeverity.WARN -> StatusAmber
                                    LogSeverity.ERROR -> StatusRose
                                    LogSeverity.INFO -> MaterialTheme.colorScheme.primary
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 5.dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${entry.timestamp}  [${entry.tag}]",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = dotColor
                                        )
                                        Text(
                                            text = entry.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun FlagBadge(label: String, enabled: Boolean, modifier: Modifier = Modifier) {
    val color = if (enabled) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (enabled) "ON" else "OFF",
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun GuideStep(number: String, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
