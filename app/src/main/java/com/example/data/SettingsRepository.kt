package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.floatDockDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "floatdock_prefs"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SELECTED_APPS_JSON = stringPreferencesKey("selected_apps_json")
        val BUBBLE_SIZE_DP = intPreferencesKey("bubble_size_dp")
        val IDLE_OPACITY = floatPreferencesKey("idle_opacity")
        val DEFAULT_WINDOW_OPACITY = floatPreferencesKey("default_window_opacity")
        val PULSE_BUBBLE_ACTIVE = booleanPreferencesKey("pulse_bubble_active")
        val SNAP_TO_EDGE = booleanPreferencesKey("snap_to_edge")
        val BUBBLE_THEME = stringPreferencesKey("bubble_theme")
        val DEFAULT_LAUNCH_MODE = stringPreferencesKey("default_launch_mode")
        val DEFAULT_WINDOW_PRESET = stringPreferencesKey("default_window_preset")
        val AUTO_CLOSE_PANEL = booleanPreferencesKey("auto_close_panel")
        val KEEP_SCREEN_OFF_WAKELOCK = booleanPreferencesKey("keep_screen_off_wakelock")
        val KEEP_WIFI_WAKELOCK = booleanPreferencesKey("keep_wifi_wakelock")
        val KEEP_VIRTUAL_SURFACE_ALIVE = booleanPreferencesKey("keep_virtual_surface_alive")
        val START_ON_BOOT = booleanPreferencesKey("start_on_boot")
        val USE_DARK_THEME = booleanPreferencesKey("use_dark_theme")
    }

    val settingsFlow: Flow<FloatDockSettings> = context.floatDockDataStore.data.map { prefs ->
        FloatDockSettings(
            selectedApps = decodeApps(prefs[Keys.SELECTED_APPS_JSON]),
            bubbleSizeDp = (prefs[Keys.BUBBLE_SIZE_DP] ?: 58).coerceIn(48, 72),
            idleOpacity = (prefs[Keys.IDLE_OPACITY] ?: 0.78f).coerceIn(0.30f, 1.0f),
            defaultWindowOpacity = (prefs[Keys.DEFAULT_WINDOW_OPACITY] ?: 1.0f).coerceIn(0.45f, 1.0f),
            pulseBubbleOnActive = prefs[Keys.PULSE_BUBBLE_ACTIVE] ?: true,
            snapToEdge = prefs[Keys.SNAP_TO_EDGE] ?: true,
            bubbleTheme = parseEnum(prefs[Keys.BUBBLE_THEME], BubbleThemeStyle.OBSIDIAN_GLASS),
            defaultLaunchMode = parseEnum(prefs[Keys.DEFAULT_LAUNCH_MODE], LaunchMode.VIRTUAL_DISPLAY),
            defaultWindowPreset = parseEnum(prefs[Keys.DEFAULT_WINDOW_PRESET], WindowSizePreset.STANDARD),
            autoClosePanelOnLaunch = prefs[Keys.AUTO_CLOSE_PANEL] ?: true,
            keepScreenOffWakeLock = prefs[Keys.KEEP_SCREEN_OFF_WAKELOCK] ?: true,
            keepWifiWakeLock = prefs[Keys.KEEP_WIFI_WAKELOCK] ?: true,
            keepVirtualSurfaceAlive = prefs[Keys.KEEP_VIRTUAL_SURFACE_ALIVE] ?: true,
            startOnBoot = prefs[Keys.START_ON_BOOT] ?: false,
            useDarkTheme = prefs[Keys.USE_DARK_THEME] ?: true
        )
    }

    suspend fun toggleDockApp(packageName: String) {
        context.floatDockDataStore.edit { prefs ->
            val current = decodeApps(prefs[Keys.SELECTED_APPS_JSON]).toMutableList()
            val idx = current.indexOfFirst { it.packageName == packageName }
            if (idx >= 0) {
                current.removeAt(idx)
            } else {
                current.add(DockAppConfig(packageName = packageName))
            }
            prefs[Keys.SELECTED_APPS_JSON] = encodeApps(current)
        }
    }

    suspend fun setAppModeOverride(packageName: String, mode: LaunchMode?) {
        context.floatDockDataStore.edit { prefs ->
            val current = decodeApps(prefs[Keys.SELECTED_APPS_JSON]).toMutableList()
            val idx = current.indexOfFirst { it.packageName == packageName }
            if (idx >= 0) {
                current[idx] = current[idx].copy(modeOverride = mode)
            } else {
                current.add(DockAppConfig(packageName = packageName, modeOverride = mode))
            }
            prefs[Keys.SELECTED_APPS_JSON] = encodeApps(current)
        }
    }

    suspend fun moveDockApp(packageName: String, direction: Int) {
        context.floatDockDataStore.edit { prefs ->
            val current = decodeApps(prefs[Keys.SELECTED_APPS_JSON]).toMutableList()
            val idx = current.indexOfFirst { it.packageName == packageName }
            val target = idx + direction
            if (idx in current.indices && target in current.indices) {
                val item = current.removeAt(idx)
                current.add(target, item)
                prefs[Keys.SELECTED_APPS_JSON] = encodeApps(current)
            }
        }
    }

    suspend fun clearSelectedApps() {
        context.floatDockDataStore.edit { prefs ->
            prefs[Keys.SELECTED_APPS_JSON] = "[]"
        }
    }

    suspend fun updateBubbleSize(sizeDp: Int) {
        context.floatDockDataStore.edit { it[Keys.BUBBLE_SIZE_DP] = sizeDp.coerceIn(48, 72) }
    }

    suspend fun updateIdleOpacity(opacity: Float) {
        context.floatDockDataStore.edit { it[Keys.IDLE_OPACITY] = opacity.coerceIn(0.30f, 1.0f) }
    }

    suspend fun updateDefaultWindowOpacity(opacity: Float) {
        context.floatDockDataStore.edit { it[Keys.DEFAULT_WINDOW_OPACITY] = opacity.coerceIn(0.45f, 1.0f) }
    }

    suspend fun updatePulseBubbleOnActive(enabled: Boolean) {
        context.floatDockDataStore.edit { it[Keys.PULSE_BUBBLE_ACTIVE] = enabled }
    }

    suspend fun updateSnapToEdge(enabled: Boolean) {
        context.floatDockDataStore.edit { it[Keys.SNAP_TO_EDGE] = enabled }
    }

    suspend fun updateBubbleTheme(style: BubbleThemeStyle) {
        context.floatDockDataStore.edit { it[Keys.BUBBLE_THEME] = style.name }
    }

    suspend fun updateDefaultLaunchMode(mode: LaunchMode) {
        context.floatDockDataStore.edit { it[Keys.DEFAULT_LAUNCH_MODE] = mode.name }
    }

    suspend fun updateDefaultWindowPreset(preset: WindowSizePreset) {
        context.floatDockDataStore.edit { it[Keys.DEFAULT_WINDOW_PRESET] = preset.name }
    }

    suspend fun updateAutoClosePanel(enabled: Boolean) {
        context.floatDockDataStore.edit { it[Keys.AUTO_CLOSE_PANEL] = enabled }
    }

    suspend fun updateKeepScreenOffWakeLock(enabled: Boolean) {
        context.floatDockDataStore.edit { it[Keys.KEEP_SCREEN_OFF_WAKELOCK] = enabled }
    }

    suspend fun updateKeepWifiWakeLock(enabled: Boolean) {
        context.floatDockDataStore.edit { it[Keys.KEEP_WIFI_WAKELOCK] = enabled }
    }

    suspend fun updateKeepVirtualSurfaceAlive(enabled: Boolean) {
        context.floatDockDataStore.edit { it[Keys.KEEP_VIRTUAL_SURFACE_ALIVE] = enabled }
    }

    suspend fun updateStartOnBoot(enabled: Boolean) {
        context.floatDockDataStore.edit { it[Keys.START_ON_BOOT] = enabled }
    }

    suspend fun updateUseDarkTheme(dark: Boolean) {
        context.floatDockDataStore.edit { it[Keys.USE_DARK_THEME] = dark }
    }

    private fun encodeApps(apps: List<DockAppConfig>): String {
        val arr = JSONArray()
        for (app in apps) {
            val obj = JSONObject()
            obj.put("pkg", app.packageName)
            app.modeOverride?.let { obj.put("mode", it.name) }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeApps(raw: String?): List<DockAppConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val pkg = obj.optString("pkg")
                    if (pkg.isBlank()) continue
                    val modeStr = obj.optString("mode", "")
                    val mode = if (modeStr.isNotBlank()) parseEnumOrNull<LaunchMode>(modeStr) else null
                    add(DockAppConfig(packageName = pkg, modeOverride = mode))
                }
            }
        }.getOrDefault(emptyList())
    }

    private inline fun <reified T : Enum<T>> parseEnum(value: String?, fallback: T): T {
        if (value.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(value) }.getOrDefault(fallback)
    }

    private inline fun <reified T : Enum<T>> parseEnumOrNull(value: String?): T? {
        if (value.isNullOrBlank()) return null
        return runCatching { enumValueOf<T>(value) }.getOrNull()
    }
}
