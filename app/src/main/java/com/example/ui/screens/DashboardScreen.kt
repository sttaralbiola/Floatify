package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ActiveFloatingSession
import com.example.data.DeviceTelemetry
import com.example.data.FloatDockSettings
import com.example.data.InstalledAppInfo
import com.example.data.LaunchMode
import com.example.shizuku.ShizukuConnectionState
import com.example.shizuku.ShizukuUiState
import com.example.ui.SystemPermissionsState
import com.example.ui.components.AppIconImage
import com.example.ui.components.EmptyDockHint
import com.example.ui.components.GlassCard
import com.example.ui.components.MetricTile
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.PlatinumSilver
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusRose
import com.example.ui.theme.SteelGrey
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    settings: FloatDockSettings,
    shizuku: ShizukuUiState,
    permissions: SystemPermissionsState,
    telemetry: DeviceTelemetry,
    isServiceRunning: Boolean,
    isWakeLockHeld: Boolean,
    installedApps: List<InstalledAppInfo>,
    activeSessions: List<ActiveFloatingSession>,
    onToggleService: () -> Unit,
    onOpenDockPanel: () -> Unit,
    onRequestOverlay: () -> Unit,
    onConnectShizuku: () -> Unit,
    onEnableFreeform: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRefreshTelemetry: () -> Unit,
    onLaunchFloating: (String, LaunchMode?) -> Unit,
    onLaunchGroup: () -> Unit,
    onRestoreSession: (String) -> Unit,
    onMinimizeSession: (String) -> Unit,
    onCloseSession: (String) -> Unit,
    onMinimizeAll: () -> Unit,
    onNavigateToApps: () -> Unit,
    onNavigateToShizuku: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appsMap = installedApps.associateBy { it.packageName }
    val selectedAppInfos = settings.selectedApps.mapNotNull { cfg ->
        appsMap[cfg.packageName]?.let { it to (cfg.modeOverride ?: settings.defaultLaunchMode) }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Titanium & Carbon Hero Banner Card
            item {
                HeroControlCard(
                    isServiceRunning = isServiceRunning,
                    shizukuReady = shizuku.isReady,
                    activeCount = activeSessions.size,
                    wakeLockHeld = isWakeLockHeld,
                    onToggleService = onToggleService,
                    onOpenDockPanel = onOpenDockPanel
                )
            }

            // Live 2x2 Status Metrics Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricTile(
                            title = "Shizuku",
                            value = when (shizuku.connectionState) {
                                ShizukuConnectionState.READY -> "Ready"
                                ShizukuConnectionState.CONNECTING -> "Binding"
                                ShizukuConnectionState.PERMISSION_REQUIRED -> "Allow"
                                ShizukuConnectionState.STOPPED -> "Stopped"
                                ShizukuConnectionState.NOT_INSTALLED -> "Missing"
                            },
                            subtitle = if (shizuku.isReady) shizuku.privilegeLabel else "Tap to connect",
                            icon = Icons.Rounded.Terminal,
                            accent = if (shizuku.isReady) StatusEmerald else StatusAmber,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_shizuku_card"),
                            onClick = if (shizuku.isReady) onNavigateToShizuku else onConnectShizuku
                        )
                        MetricTile(
                            title = "Overlay",
                            value = if (permissions.overlayGranted) "Allowed" else "Needed",
                            subtitle = if (permissions.overlayGranted) "Can draw dock" else "Tap to grant",
                            icon = Icons.Rounded.Layers,
                            accent = if (permissions.overlayGranted) PlatinumSilver else StatusRose,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_overlay_card"),
                            onClick = onRequestOverlay
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricTile(
                            title = "Screen-Off",
                            value = if (settings.keepScreenOffWakeLock) {
                                if (isWakeLockHeld) "Active" else "Armed"
                            } else "Off",
                            subtitle = if (settings.keepScreenOffWakeLock) "WakeLock ready" else "Tap to manage",
                            icon = Icons.Rounded.LockClock,
                            accent = if (settings.keepScreenOffWakeLock) SteelGrey else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToShizuku
                        )
                        MetricTile(
                            title = "Dock Apps",
                            value = "${settings.selectedApps.size} selected",
                            subtitle = "${activeSessions.size} floating now",
                            icon = Icons.Rounded.Apps,
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToApps
                        )
                    }
                }
            }

            // Device RAM & Battery Telemetry Bar
            item {
                GlassCard(cornerRadius = 20.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = "Memory",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${telemetry.availableRamMb} MB free / ${telemetry.totalRamMb} MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (telemetry.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                    contentDescription = "Battery",
                                    tint = if (telemetry.batteryPercent > 20) StatusEmerald else StatusAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${telemetry.batteryPercent}% • ${telemetry.batteryTempC}°C",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = onRefreshTelemetry) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh device telemetry",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Setup Checklist (collapses automatically once core items are green)
            val needsSetup = !permissions.overlayGranted || !shizuku.isReady || !shizuku.freeformEnabled || !permissions.batteryUnrestricted
            item {
                AnimatedVisibility(
                    visible = needsSetup,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column {
                        SectionHeader(
                            title = "Quick Setup",
                            subtitle = "Complete these steps for smooth floating windows"
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        GlassCard(cornerRadius = 22.dp) {
                            SetupStepRow(
                                title = "Display over other apps",
                                subtitle = if (permissions.overlayGranted) "Granted" else "Required for floating bubble & windows",
                                done = permissions.overlayGranted,
                                icon = Icons.Rounded.Layers,
                                onClick = onRequestOverlay
                            )
                            StepDivider()
                            SetupStepRow(
                                title = "Shizuku connection",
                                subtitle = if (shizuku.isReady) shizuku.privilegeLabel else shizuku.lastStatusMessage,
                                done = shizuku.isReady,
                                icon = Icons.Rounded.Terminal,
                                onClick = onConnectShizuku
                            )
                            StepDivider()
                            SetupStepRow(
                                title = "Freeform global flags",
                                subtitle = if (shizuku.freeformEnabled) "Enabled via Shizuku" else "One-tap enable freeform & resizability",
                                done = shizuku.freeformEnabled,
                                icon = Icons.Rounded.Tune,
                                onClick = if (shizuku.isReady) onEnableFreeform else onConnectShizuku
                            )
                            StepDivider()
                            SetupStepRow(
                                title = "Unrestricted background",
                                subtitle = if (permissions.batteryUnrestricted) "Battery optimization disabled" else "Prevents sleep when screen is off",
                                done = permissions.batteryUnrestricted,
                                icon = Icons.Rounded.BatteryChargingFull,
                                onClick = onOpenBatterySettings
                            )
                        }
                    }
                }
            }

            // Quick Launch Dock Strip + Group Launch
            item {
                SectionHeader(
                    title = "Floating Dock Apps",
                    subtitle = "Tap to float or launch group",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (selectedAppInfos.size >= 2) {
                                FilledTonalButton(
                                    onClick = onLaunchGroup,
                                    modifier = Modifier.testTag("launch_group_button"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DynamicFeed,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Group", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            FilledTonalButton(
                                onClick = onNavigateToApps,
                                modifier = Modifier.testTag("manage_dock_apps_button"),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = if (selectedAppInfos.isEmpty()) "Add Apps" else "Edit",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                GlassCard(cornerRadius = 22.dp) {
                    if (selectedAppInfos.isEmpty()) {
                        EmptyDockHint(
                            icon = Icons.Rounded.PictureInPictureAlt,
                            title = "Your floating dock is empty",
                            message = "Choose apps to appear inside the iPhone-style floating bubble menu.",
                            actionLabel = "Select Floating Apps",
                            onAction = onNavigateToApps
                        )
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            items(selectedAppInfos, key = { it.first.packageName }) { (app, mode) ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onLaunchFloating(app.packageName, mode) }
                                        .padding(vertical = 6.dp, horizontal = 4.dp)
                                ) {
                                    Box {
                                        AppIconImage(
                                            bitmap = app.iconBitmap,
                                            label = app.label,
                                            size = 48.dp
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(13.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (mode == LaunchMode.VIRTUAL_DISPLAY) MaterialTheme.colorScheme.primary
                                                    else StatusEmerald
                                                )
                                                .border(1.5.dp, Color(0xFF0B0C0E), CircleShape)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Active & Minimized Background Windows Monitor
            item {
                SectionHeader(
                    title = "Active & Background Windows",
                    subtitle = "Tap '-' on any window to turn it into an icon bubble",
                    trailing = {
                        AnimatedVisibility(visible = activeSessions.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable(onClick = onMinimizeAll)
                            ) {
                                Text(
                                    text = "Minimize All",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                GlassCard(cornerRadius = 22.dp) {
                    if (activeSessions.isEmpty()) {
                        EmptyDockHint(
                            icon = Icons.Rounded.Shield,
                            title = "No floating apps running",
                            message = "Open the floating dock bubble and tap an app to launch it in a background-safe window."
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            activeSessions.forEach { session ->
                                val icon = appsMap[session.packageName]?.iconBitmap
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f))
                                        .clickable { onRestoreSession(session.id) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box {
                                        AppIconImage(bitmap = icon, label = session.label, size = 40.dp)
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(if (session.isMinimized) StatusEmerald else MaterialTheme.colorScheme.primary)
                                                .border(1.5.dp, Color(0xFF0B0C0E), CircleShape)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = session.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (session.isPinned) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = Icons.Rounded.PushPin,
                                                    contentDescription = "Pinned",
                                                    tint = StatusEmerald,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                        val pct = (session.windowOpacity * 100).roundToInt()
                                        Text(
                                            text = if (session.isMinimized) {
                                                "Icon bubble • Running in background"
                                            } else {
                                                "Floating (${session.mode.shortLabel}) • $pct%"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (session.isMinimized) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!session.isMinimized && session.mode == LaunchMode.VIRTUAL_DISPLAY) {
                                        IconButton(onClick = { onMinimizeSession(session.id) }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Remove,
                                                contentDescription = stringResource(R.string.cd_minimize_window),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onCloseSession(session.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cd_close_window),
                                            tint = StatusRose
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
private fun HeroControlCard(
    isServiceRunning: Boolean,
    shizukuReady: Boolean,
    activeCount: Int,
    wakeLockHeld: Boolean,
    onToggleService: () -> Unit,
    onOpenDockPanel: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "hero_shimmer")
    val shimmerX by infinite.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_hero_obsidian_1798534723645)
    } else null

    Surface(
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(
            1.dp,
            if (isServiceRunning) Color(0x88E5E7EB) else Color(0x443F444E)
        ),
        color = Color(0xFF040405),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = R.drawable.img_hero_obsidian_1798534723645,
                contentDescription = stringResource(R.string.cd_app_logo),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xF2040405),
                                Color(0xCC060709),
                                Color(0x4D040405)
                            )
                        )
                    )
            )
            // Subtle sweeping titanium sheen across the hero card
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.045f),
                                Color.Transparent
                            ),
                            start = Offset(shimmerX * 700f, 0f),
                            end = Offset(shimmerX * 700f + 260f, 260f)
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        label = if (isServiceRunning) "DOCK ACTIVE" else "STANDBY",
                        dotColor = if (isServiceRunning) StatusEmerald else StatusAmber,
                        pulse = isServiceRunning
                    )
                    if (wakeLockHeld) {
                        StatusPill(
                            label = "SCREEN-OFF ON",
                            dotColor = Color(0xFFE5E7EB),
                            icon = Icons.Rounded.LockClock
                        )
                    }
                }
                Column {
                    Text(
                        text = "FloatDock",
                        style = MaterialTheme.typography.displaySmall,
                        color = Color(0xFFF9FAFB)
                    )
                    Text(
                        text = if (shizukuReady) {
                            "Shizuku ready • $activeCount active floating window(s)"
                        } else {
                            "Obsidian floating dock powered by Shizuku"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD1D5DB)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onToggleService,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("toggle_service_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isServiceRunning) StatusRose else Color(0xFFF3F4F6),
                            contentColor = if (isServiceRunning) Color.White else Color(0xFF090A0D)
                        )
                    ) {
                        Icon(
                            imageVector = if (isServiceRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isServiceRunning) "Stop Bubble" else "Start Bubble",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    AnimatedVisibility(visible = isServiceRunning) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0x2BFFFFFF),
                            border = BorderStroke(1.dp, Color(0x4DFFFFFF)),
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(onClick = onOpenDockPanel)
                                .testTag("open_dock_panel_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Open Dock",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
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
private fun SetupStepRow(
    title: String,
    subtitle: String,
    done: Boolean,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val accent = if (done) StatusEmerald else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (done) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun StepDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 50.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    )
}
