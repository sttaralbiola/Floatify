package com.example.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BubbleThemeStyle
import com.example.data.FloatDockSettings
import com.example.data.LaunchMode
import com.example.data.WindowSizePreset
import com.example.ui.components.AssistiveBubblePreview
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusRose
import kotlin.math.roundToInt

@Composable
fun CustomizeScreen(
    settings: FloatDockSettings,
    activeCount: Int,
    onUpdateTheme: (BubbleThemeStyle) -> Unit,
    onUpdateSize: (Int) -> Unit,
    onUpdateOpacity: (Float) -> Unit,
    onUpdateDefaultWindowOpacity: (Float) -> Unit,
    onUpdatePulseBubble: (Boolean) -> Unit,
    onUpdateSnapToEdge: (Boolean) -> Unit,
    onUpdateDefaultMode: (LaunchMode) -> Unit,
    onUpdateWindowPreset: (WindowSizePreset) -> Unit,
    onUpdateAutoClosePanel: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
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
                    title = "Bubble & Window Studio",
                    subtitle = "Live monochrome preview updates your floating overlay"
                )
            }

            // Live Interactive Preview Stage
            item {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    color = Color(0xFF040405),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(212.dp)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF050507), Color(0xFF14161B), Color(0xFF07080A))
                                )
                            )
                            .padding(18.dp)
                    ) {
                        val (winBorder, winBg, winText) = when (settings.bubbleTheme) {
                            BubbleThemeStyle.OBSIDIAN_GLASS -> Triple(
                                Color(0x99E5E7EB),
                                Color(0xEB060709),
                                Color(0xFFF4F4F6)
                            )
                            BubbleThemeStyle.TITANIUM_GREY -> Triple(
                                Color(0xAAD1D5DB),
                                Color(0xEE181A1F),
                                Color(0xFFF9FAFB)
                            )
                            BubbleThemeStyle.STEALTH_SMOKE -> Triple(
                                Color(0x66A1A7B3),
                                Color(0xCC040405),
                                Color(0xFFE5E7EB)
                            )
                            BubbleThemeStyle.FROST_LIGHT -> Triple(
                                Color(0xAA181A1F),
                                Color(0xEBE5E7EB),
                                Color(0xFF090A0D)
                            )
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(204.dp)
                                .height(154.dp)
                                .alpha(settings.defaultWindowOpacity)
                                .clip(RoundedCornerShape(18.dp))
                                .background(winBg)
                                .border(1.5.dp, winBorder, RoundedCornerShape(18.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(winBorder.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(winBorder)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "App Window",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = winText,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = null,
                                    tint = winText.copy(alpha = 0.7f),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    tint = winText.copy(alpha = 0.7f),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Rounded.OpenInFull,
                                    contentDescription = null,
                                    tint = winText.copy(alpha = 0.7f),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = null,
                                    tint = winText,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = StatusRose,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = winBorder,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "${settings.defaultWindowPreset.label} • ${(settings.defaultWindowOpacity * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = winText.copy(alpha = 0.9f)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Tap − for icon bubble",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = winText.copy(alpha = 0.65f)
                                    )
                                }
                            }
                        }

                        // Live Pulsing AssistiveTouch Bubble Preview on right edge
                        Column(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AssistiveBubblePreview(
                                themeStyle = settings.bubbleTheme,
                                sizeDp = settings.bubbleSizeDp,
                                opacity = settings.idleOpacity,
                                activeCount = activeCount.coerceAtLeast(2),
                                pulseActive = settings.pulseBubbleOnActive
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "${settings.bubbleSizeDp}dp • ${(settings.idleOpacity * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF9CA3AF)
                            )
                        }
                    }
                }
            }

            // Glass Style Theme Picker (Black & Grey Monochrome Swatches)
            item {
                GlassCard(cornerRadius = 22.dp) {
                    Text(
                        text = "Glass Finish",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BubbleThemeStyle.entries.forEach { style ->
                            val selected = settings.bubbleTheme == style
                            val swatch = when (style) {
                                BubbleThemeStyle.OBSIDIAN_GLASS -> Color(0xFF0A0A0D)
                                BubbleThemeStyle.TITANIUM_GREY -> Color(0xFF525866)
                                BubbleThemeStyle.STEALTH_SMOKE -> Color(0xFF272A32)
                                BubbleThemeStyle.FROST_LIGHT -> Color(0xFFE5E7EB)
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onUpdateTheme(style) }
                                    .testTag("theme_${style.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(swatch)
                                            .border(1.dp, Color(0x88FFFFFF), CircleShape)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = style.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bubble Size, Bubble Opacity & Window Opacity Sliders
            item {
                GlassCard(cornerRadius = 22.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Bubble Size",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${settings.bubbleSizeDp} dp",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.bubbleSizeDp.toFloat(),
                        onValueChange = { onUpdateSize(it.roundToInt()) },
                        valueRange = 48f..72f,
                        modifier = Modifier.testTag("bubble_size_slider")
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Bubble Idle Opacity",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${(settings.idleOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.idleOpacity,
                        onValueChange = onUpdateOpacity,
                        valueRange = 0.30f..1.0f,
                        modifier = Modifier.testTag("bubble_opacity_slider")
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Default Window Opacity",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${(settings.defaultWindowOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.defaultWindowOpacity,
                        onValueChange = onUpdateDefaultWindowOpacity,
                        valueRange = 0.45f..1.0f,
                        modifier = Modifier.testTag("window_opacity_slider")
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsToggleRow(
                        title = "Pulse orb when apps run",
                        subtitle = "Subtle breathing animation on bubble while windows are active",
                        checked = settings.pulseBubbleOnActive,
                        onCheckedChange = onUpdatePulseBubble
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    SettingsToggleRow(
                        title = "Auto-snap bubble to edge",
                        subtitle = "Spring-docks bubble onto the left or right screen edge",
                        checked = settings.snapToEdge,
                        onCheckedChange = onUpdateSnapToEdge
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    SettingsToggleRow(
                        title = "Auto-hide drawer on launch",
                        subtitle = "Collapses the floating app menu when you open an app",
                        checked = settings.autoClosePanelOnLaunch,
                        onCheckedChange = onUpdateAutoClosePanel
                    )
                }
            }

            // Default Launch Mode & Window Size Preset
            item {
                GlassCard(cornerRadius = 22.dp) {
                    Text(
                        text = "Default Floating Mode",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LaunchMode.entries.forEach { mode ->
                        val selected = settings.defaultLaunchMode == mode
                        val accent = if (mode == LaunchMode.VIRTUAL_DISPLAY) MaterialTheme.colorScheme.primary else StatusEmerald
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) accent.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onUpdateDefaultMode(mode) }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Default Window Size",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WindowSizePreset.entries.forEach { preset ->
                            val selected = settings.defaultWindowPreset == preset
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onUpdateWindowPreset(preset) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurface
                                    )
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
internal fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
