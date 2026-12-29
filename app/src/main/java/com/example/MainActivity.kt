package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.FloatDockViewModel
import com.example.ui.components.AtmosphericBackdrop
import com.example.ui.screens.AppPickerScreen
import com.example.ui.screens.CustomizeScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.FloatDockTheme

private const val ROUTE_HOME = "home"
private const val ROUTE_APPS = "apps"
private const val ROUTE_STYLE = "style"
private const val ROUTE_SHIZUKU = "shizuku"

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val NAV_TABS = listOf(
    NavTab(ROUTE_HOME, R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home),
    NavTab(ROUTE_APPS, R.string.nav_apps, Icons.Rounded.Apps, Icons.Outlined.Apps),
    NavTab(ROUTE_STYLE, R.string.nav_style, Icons.Rounded.Palette, Icons.Outlined.Palette),
    NavTab(ROUTE_SHIZUKU, R.string.nav_settings, Icons.Rounded.Terminal, Icons.Outlined.Terminal)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FloatDockRoot()
        }
    }
}

@Composable
private fun FloatDockRoot(viewModel: FloatDockViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val shizuku by viewModel.shizukuState.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val isServiceRunning by viewModel.isServiceRunning.collectAsStateWithLifecycle()
    val activeSessions by viewModel.activeSessions.collectAsStateWithLifecycle()
    val isWakeLockHeld by viewModel.isWakeLockHeld.collectAsStateWithLifecycle()
    val isScreenOff by viewModel.isScreenOff.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val appFilter by viewModel.appFilter.collectAsStateWithLifecycle()
    val eventLogs by viewModel.eventLogs.collectAsStateWithLifecycle()
    val shellOutput by viewModel.shellOutput.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshPermissions() }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val navigateTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(ROUTE_HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val handleToggleService: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        viewModel.toggleFloatingService()
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HOME

    FloatDockTheme(darkTheme = settings.useDarkTheme) {
        AtmosphericBackdrop {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                tonalElevation = 0.dp,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                NAV_TABS.forEach { tab ->
                                    val selected = currentRoute == tab.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTab(tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes)) }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                            ) {
                                NAV_TABS.forEach { tab ->
                                    val selected = currentRoute == tab.route
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTab(tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes)) }
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_HOME,
                                enterTransition = {
                                    fadeIn(animationSpec = tween(220)) +
                                        slideInHorizontally(animationSpec = tween(220)) { it / 16 }
                                },
                                exitTransition = {
                                    fadeOut(animationSpec = tween(180)) +
                                        slideOutHorizontally(animationSpec = tween(180)) { -it / 24 }
                                },
                                popEnterTransition = {
                                    fadeIn(animationSpec = tween(220))
                                },
                                popExitTransition = {
                                    fadeOut(animationSpec = tween(180))
                                }
                            ) {
                                composable(ROUTE_HOME) {
                                    DashboardScreen(
                                        settings = settings,
                                        shizuku = shizuku,
                                        permissions = permissions,
                                        telemetry = telemetry,
                                        isServiceRunning = isServiceRunning,
                                        isWakeLockHeld = isWakeLockHeld,
                                        installedApps = installedApps,
                                        activeSessions = activeSessions,
                                        onToggleService = handleToggleService,
                                        onOpenDockPanel = viewModel::openDockPanel,
                                        onRequestOverlay = viewModel::openOverlayPermissionSettings,
                                        onConnectShizuku = viewModel::connectShizuku,
                                        onEnableFreeform = viewModel::enableFreeformFlags,
                                        onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                                        onRefreshTelemetry = viewModel::refreshTelemetry,
                                        onLaunchFloating = viewModel::launchAppFloating,
                                        onLaunchGroup = viewModel::launchGroupFloating,
                                        onRestoreSession = viewModel::restoreSession,
                                        onMinimizeSession = viewModel::minimizeSession,
                                        onCloseSession = viewModel::closeSession,
                                        onMinimizeAll = viewModel::minimizeAllSessions,
                                        onNavigateToApps = { navigateTab(ROUTE_APPS) },
                                        onNavigateToShizuku = { navigateTab(ROUTE_SHIZUKU) }
                                    )
                                }
                                composable(ROUTE_APPS) {
                                    AppPickerScreen(
                                        settings = settings,
                                        installedApps = installedApps,
                                        isLoading = isLoadingApps,
                                        searchQuery = searchQuery,
                                        activeFilter = appFilter,
                                        onSearchChanged = viewModel::setSearchQuery,
                                        onFilterChanged = viewModel::setAppFilter,
                                        onRefreshApps = viewModel::loadApps,
                                        onToggleApp = viewModel::toggleDockApp,
                                        onCycleMode = viewModel::setAppModeOverride,
                                        onMoveApp = viewModel::moveDockApp,
                                        onLaunchFloating = viewModel::launchAppFloating,
                                        onClearAll = viewModel::clearSelectedApps
                                    )
                                }
                                composable(ROUTE_STYLE) {
                                    CustomizeScreen(
                                        settings = settings,
                                        activeCount = activeSessions.size,
                                        onUpdateTheme = viewModel::updateBubbleTheme,
                                        onUpdateSize = viewModel::updateBubbleSize,
                                        onUpdateOpacity = viewModel::updateIdleOpacity,
                                        onUpdateDefaultWindowOpacity = viewModel::updateDefaultWindowOpacity,
                                        onUpdatePulseBubble = viewModel::updatePulseBubbleOnActive,
                                        onUpdateSnapToEdge = viewModel::updateSnapToEdge,
                                        onUpdateDefaultMode = viewModel::updateDefaultLaunchMode,
                                        onUpdateWindowPreset = viewModel::updateDefaultWindowPreset,
                                        onUpdateAutoClosePanel = viewModel::updateAutoClosePanel
                                    )
                                }
                                composable(ROUTE_SHIZUKU) {
                                    SettingsScreen(
                                        settings = settings,
                                        shizuku = shizuku,
                                        permissions = permissions,
                                        isBusy = isBusy,
                                        isWakeLockHeld = isWakeLockHeld,
                                        isScreenOff = isScreenOff,
                                        shellOutput = shellOutput,
                                        logs = eventLogs,
                                        onConnectShizuku = viewModel::connectShizuku,
                                        onOpenShizuku = viewModel::openShizukuApp,
                                        onEnableFreeform = viewModel::enableFreeformFlags,
                                        onWhitelistApps = viewModel::whitelistSelectedApps,
                                        onTrimRam = viewModel::trimBackgroundRam,
                                        onRunShellCommand = viewModel::runCustomShellCommand,
                                        onRunSelfTest = viewModel::runShizukuSelfTest,
                                        onToggleWakeLock = viewModel::updateKeepScreenOffWakeLock,
                                        onToggleWifiLock = viewModel::updateKeepWifiWakeLock,
                                        onToggleKeepSurface = viewModel::updateKeepVirtualSurfaceAlive,
                                        onToggleStartOnBoot = viewModel::updateStartOnBoot,
                                        onToggleDarkTheme = viewModel::updateUseDarkTheme,
                                        onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                                        onOpenAppSettings = viewModel::openAppDetailsSettings,
                                        onClearLogs = viewModel::clearLogs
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
