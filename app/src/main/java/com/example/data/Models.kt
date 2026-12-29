package com.example.data

import android.graphics.Bitmap

enum class LaunchMode(val label: String, val shortLabel: String, val description: String) {
    VIRTUAL_DISPLAY(
        label = "Virtual Window",
        shortLabel = "Virtual",
        description = "Draggable window with '-' minimize to live icon bubble & screen-off support"
    ),
    NATIVE_FREEFORM(
        label = "Native Freeform",
        shortLabel = "Freeform",
        description = "Android OS freeform window via Shizuku (--windowingMode 5)"
    )
}

enum class WindowSizePreset(val label: String, val widthRatio: Float, val heightRatio: Float) {
    COMPACT("Compact", 0.72f, 0.44f),
    STANDARD("Standard", 0.84f, 0.56f),
    WIDE("Wide", 0.92f, 0.50f),
    TALL("Tall", 0.78f, 0.70f)
}

enum class BubbleThemeStyle(val label: String, val description: String) {
    OBSIDIAN_GLASS("Obsidian", "Pure carbon black glass with silver rim"),
    TITANIUM_GREY("Titanium", "Brushed gunmetal grey & chrome trim"),
    STEALTH_SMOKE("Stealth", "Smoked obsidian translucent glass"),
    FROST_LIGHT("Silver", "Frosted platinum daylight glass")
}

data class DockAppConfig(
    val packageName: String,
    val modeOverride: LaunchMode? = null
)

data class InstalledAppInfo(
    val packageName: String,
    val activityName: String,
    val label: String,
    val isSystemApp: Boolean,
    val iconBitmap: Bitmap? = null
) {
    val componentName: String get() = "$packageName/$activityName"
}

data class ActiveFloatingSession(
    val id: String,
    val packageName: String,
    val label: String,
    val componentName: String,
    val displayId: Int,
    val mode: LaunchMode,
    val isMinimized: Boolean,
    val isPinned: Boolean = false,
    val windowOpacity: Float = 1f,
    val startedAtMs: Long
)

data class DeviceTelemetry(
    val availableRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f
)

enum class LogSeverity { INFO, SUCCESS, WARN, ERROR }

data class SystemLogEntry(
    val id: Long,
    val timestamp: String,
    val tag: String,
    val message: String,
    val severity: LogSeverity
)

data class FloatDockSettings(
    val selectedApps: List<DockAppConfig> = emptyList(),
    val bubbleSizeDp: Int = 58,
    val idleOpacity: Float = 0.78f,
    val defaultWindowOpacity: Float = 1.0f,
    val pulseBubbleOnActive: Boolean = true,
    val snapToEdge: Boolean = true,
    val bubbleTheme: BubbleThemeStyle = BubbleThemeStyle.OBSIDIAN_GLASS,
    val defaultLaunchMode: LaunchMode = LaunchMode.VIRTUAL_DISPLAY,
    val defaultWindowPreset: WindowSizePreset = WindowSizePreset.STANDARD,
    val autoClosePanelOnLaunch: Boolean = true,
    val keepScreenOffWakeLock: Boolean = true,
    val keepWifiWakeLock: Boolean = true,
    val keepVirtualSurfaceAlive: Boolean = true,
    val startOnBoot: Boolean = false,
    val useDarkTheme: Boolean = true
)
