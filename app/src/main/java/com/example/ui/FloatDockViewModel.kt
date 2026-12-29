package com.example.ui

import android.app.ActivityManager
import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.FloatDockApp
import com.example.data.ActiveFloatingSession
import com.example.data.BubbleThemeStyle
import com.example.data.DeviceTelemetry
import com.example.data.EventLogManager
import com.example.data.FloatDockSettings
import com.example.data.InstalledAppInfo
import com.example.data.LaunchMode
import com.example.data.LogSeverity
import com.example.data.SystemLogEntry
import com.example.data.WindowSizePreset
import com.example.overlay.FloatingOverlayService
import com.example.overlay.OverlayStateHolder
import com.example.shizuku.ShizukuManager
import com.example.shizuku.ShizukuUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppFilter(val label: String) {
    ALL("All"),
    SELECTED("Selected"),
    USER("User Apps")
}

data class SystemPermissionsState(
    val overlayGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val batteryUnrestricted: Boolean = false
)

class FloatDockViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FloatDockApp
    private val settingsRepo = app.settingsRepository
    private val appCatalog = app.appCatalogRepository

    val settings: StateFlow<FloatDockSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = FloatDockSettings()
    )

    val shizukuState: StateFlow<ShizukuUiState> = ShizukuManager.state
    val isServiceRunning: StateFlow<Boolean> = OverlayStateHolder.isServiceRunning
    val activeSessions: StateFlow<List<ActiveFloatingSession>> = OverlayStateHolder.activeSessions
    val isScreenOff: StateFlow<Boolean> = OverlayStateHolder.isScreenOff
    val isWakeLockHeld: StateFlow<Boolean> = OverlayStateHolder.isWakeLockHeld
    val eventLogs: StateFlow<List<SystemLogEntry>> = EventLogManager.entries

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(true)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _appFilter = MutableStateFlow(AppFilter.ALL)
    val appFilter: StateFlow<AppFilter> = _appFilter.asStateFlow()

    private val _permissions = MutableStateFlow(SystemPermissionsState())
    val permissions: StateFlow<SystemPermissionsState> = _permissions.asStateFlow()

    private val _telemetry = MutableStateFlow(DeviceTelemetry())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _shellOutput = MutableStateFlow<String?>(null)
    val shellOutput: StateFlow<String?> = _shellOutput.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    init {
        refreshPermissions()
        refreshTelemetry()
        loadApps()
        ShizukuManager.refreshState()
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val overlay = Settings.canDrawOverlays(ctx)
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        } else true
        val pm = ctx.getSystemService(PowerManager::class.java)
        val battery = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false
        _permissions.value = SystemPermissionsState(
            overlayGranted = overlay,
            notificationsGranted = notif,
            batteryUnrestricted = battery
        )
        refreshTelemetry()
        ShizukuManager.refreshState()
    }

    fun refreshTelemetry() {
        val ctx = getApplication<Application>()
        val am = ctx.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val batteryStatus = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val temp = (batteryStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f

        _telemetry.value = DeviceTelemetry(
            availableRamMb = memInfo.availMem / (1024L * 1024L),
            totalRamMb = memInfo.totalMem / (1024L * 1024L),
            batteryPercent = pct,
            isCharging = charging,
            batteryTempC = temp
        )
    }

    fun loadApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            _installedApps.value = appCatalog.loadLaunchableApps()
            _isLoadingApps.value = false
        }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setAppFilter(filter: AppFilter) {
        _appFilter.value = filter
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun postToast(msg: String) {
        _toastMessage.value = msg
    }

    fun toggleFloatingService() {
        val ctx = getApplication<Application>()
        if (isServiceRunning.value) {
            FloatingOverlayService.stopService(ctx)
            postToast("FloatDock stopped")
        } else {
            if (!Settings.canDrawOverlays(ctx)) {
                openOverlayPermissionSettings()
                postToast("Enable Display over other apps first")
                return
            }
            FloatingOverlayService.startService(ctx)
            postToast("Floating dock bubble started")
        }
    }

    fun launchAppFloating(packageName: String, mode: LaunchMode? = null) {
        val ctx = getApplication<Application>()
        if (!Settings.canDrawOverlays(ctx)) {
            openOverlayPermissionSettings()
            postToast("Enable overlay permission first")
            return
        }
        FloatingOverlayService.launchApp(ctx, packageName, mode)
    }

    fun launchGroupFloating() {
        val ctx = getApplication<Application>()
        if (!Settings.canDrawOverlays(ctx)) {
            openOverlayPermissionSettings()
            postToast("Enable overlay permission first")
            return
        }
        if (settings.value.selectedApps.isEmpty()) {
            postToast("Select at least one app first")
            return
        }
        FloatingOverlayService.launchGroup(ctx)
        postToast("Launching dock group...")
    }

    fun openDockPanel() {
        val ctx = getApplication<Application>()
        if (!Settings.canDrawOverlays(ctx)) {
            openOverlayPermissionSettings()
            return
        }
        val intent = Intent(ctx, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_OPEN_PANEL
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(intent)
        } else {
            ctx.startService(intent)
        }
    }

    fun restoreSession(id: String) {
        FloatingOverlayService.sessionAction(
            getApplication(),
            FloatingOverlayService.ACTION_RESTORE_SESSION,
            id
        )
    }

    fun minimizeSession(id: String) {
        FloatingOverlayService.sessionAction(
            getApplication(),
            FloatingOverlayService.ACTION_MINIMIZE_SESSION,
            id
        )
    }

    fun closeSession(id: String) {
        FloatingOverlayService.sessionAction(
            getApplication(),
            FloatingOverlayService.ACTION_CLOSE_SESSION,
            id
        )
    }

    fun minimizeAllSessions() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_MINIMIZE_ALL
        }
        ctx.startService(intent)
    }

    fun toggleDockApp(packageName: String) {
        viewModelScope.launch { settingsRepo.toggleDockApp(packageName) }
    }

    fun setAppModeOverride(packageName: String, mode: LaunchMode?) {
        viewModelScope.launch { settingsRepo.setAppModeOverride(packageName, mode) }
    }

    fun moveDockApp(packageName: String, direction: Int) {
        viewModelScope.launch { settingsRepo.moveDockApp(packageName, direction) }
    }

    fun clearSelectedApps() {
        viewModelScope.launch {
            settingsRepo.clearSelectedApps()
            postToast("Cleared dock selection")
        }
    }

    fun updateBubbleSize(sizeDp: Int) {
        viewModelScope.launch { settingsRepo.updateBubbleSize(sizeDp) }
    }

    fun updateIdleOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepo.updateIdleOpacity(opacity) }
    }

    fun updateDefaultWindowOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepo.updateDefaultWindowOpacity(opacity) }
    }

    fun updatePulseBubbleOnActive(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updatePulseBubbleOnActive(enabled) }
    }

    fun updateSnapToEdge(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateSnapToEdge(enabled) }
    }

    fun updateBubbleTheme(style: BubbleThemeStyle) {
        viewModelScope.launch { settingsRepo.updateBubbleTheme(style) }
    }

    fun updateDefaultLaunchMode(mode: LaunchMode) {
        viewModelScope.launch { settingsRepo.updateDefaultLaunchMode(mode) }
    }

    fun updateDefaultWindowPreset(preset: WindowSizePreset) {
        viewModelScope.launch { settingsRepo.updateDefaultWindowPreset(preset) }
    }

    fun updateAutoClosePanel(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateAutoClosePanel(enabled) }
    }

    fun updateKeepScreenOffWakeLock(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateKeepScreenOffWakeLock(enabled) }
    }

    fun updateKeepWifiWakeLock(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateKeepWifiWakeLock(enabled) }
    }

    fun updateKeepVirtualSurfaceAlive(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateKeepVirtualSurfaceAlive(enabled) }
    }

    fun updateStartOnBoot(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateStartOnBoot(enabled) }
    }

    fun updateUseDarkTheme(dark: Boolean) {
        viewModelScope.launch { settingsRepo.updateUseDarkTheme(dark) }
    }

    fun connectShizuku() {
        ShizukuManager.requestPermissionOrBind()
    }

    fun openShizukuApp() {
        if (!ShizukuManager.openShizukuApp()) {
            postToast("Shizuku app not installed on this device")
        }
    }

    fun enableFreeformFlags() {
        viewModelScope.launch {
            _isBusy.update { true }
            val (ok, _) = ShizukuManager.enableFreeformFlags()
            _isBusy.update { false }
            postToast(
                if (ok) "Freeform window flags enabled via Shizuku"
                else "Could not enable flags — check Shizuku connection"
            )
        }
    }

    fun whitelistSelectedApps() {
        viewModelScope.launch {
            _isBusy.update { true }
            val pkgs = settings.value.selectedApps.map { it.packageName }
            val count = ShizukuManager.whitelistPackages(pkgs)
            _isBusy.update { false }
            postToast(
                if (count > 0) "Whitelisted $count app(s) for screen-off background"
                else "Connect Shizuku first to whitelist apps"
            )
        }
    }

    fun trimBackgroundRam() {
        viewModelScope.launch {
            _isBusy.update { true }
            val res = ShizukuManager.trimBackgroundCache()
            refreshTelemetry()
            _isBusy.update { false }
            _shellOutput.value = res
            postToast("Background cache trimmed")
        }
    }

    fun runCustomShellCommand(command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _isBusy.update { true }
            val out = ShizukuManager.execDiagnostic(trimmed)
            _shellOutput.value = out.ifBlank { "(no output)" }
            EventLogManager.log("Shell", "$ $trimmed", LogSeverity.INFO)
            _isBusy.update { false }
        }
    }

    fun runShizukuSelfTest() {
        viewModelScope.launch {
            _isBusy.update { true }
            val out = ShizukuManager.execDiagnostic("id && getprop ro.build.version.release")
            _isBusy.update { false }
            _shellOutput.value = out
            val clean = out.replace("\n", " • ").take(90)
            EventLogManager.log("SelfTest", clean, if (out.contains("uid=")) LogSeverity.SUCCESS else LogSeverity.WARN)
            postToast(clean)
        }
    }

    fun clearLogs() {
        EventLogManager.clear()
    }

    fun openOverlayPermissionSettings() {
        val ctx = getApplication<Application>()
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${ctx.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }

    fun openBatteryOptimizationSettings() {
        val ctx = getApplication<Application>()
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }

    fun openAppDetailsSettings() {
        val ctx = getApplication<Application>()
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${ctx.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }
}
