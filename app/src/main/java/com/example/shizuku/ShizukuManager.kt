package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.view.MotionEvent
import com.example.BuildConfig
import com.example.data.EventLogManager
import com.example.data.LogSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

enum class ShizukuConnectionState {
    NOT_INSTALLED,
    STOPPED,
    PERMISSION_REQUIRED,
    CONNECTING,
    READY
}

data class ShizukuUiState(
    val connectionState: ShizukuConnectionState = ShizukuConnectionState.STOPPED,
    val isServiceBound: Boolean = false,
    val serverUid: Int = -1,
    val shizukuVersion: Int = -1,
    val freeformEnabled: Boolean = false,
    val forceResizableEnabled: Boolean = false,
    val nonResizableMultiWindowEnabled: Boolean = false,
    val lastStatusMessage: String = "Waiting for Shizuku"
) {
    val isReady: Boolean get() = connectionState == ShizukuConnectionState.READY && isServiceBound
    val privilegeLabel: String
        get() = when (serverUid) {
            0 -> "Root (UID 0)"
            2000 -> "ADB Shell (UID 2000)"
            -1 -> "Not connected"
            else -> "UID $serverUid"
        }
}

object ShizukuManager {
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE_SHIZUKU = 4107

    private lateinit var appContext: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(ShizukuUiState())
    val state: StateFlow<ShizukuUiState> = _state.asStateFlow()

    @Volatile
    private var shellService: IShizukuShellService? = null
    private var isInitialized = false
    private var isBinding = false

    // Keep multi-pointer gesture events in their original DOWN/MOVE/POINTER/UP order.
    private val inputEventMutex = Mutex()

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, ShizukuShellService::class.java.name)
        )
            .daemon(true)
            .processNameSuffix("shizuku_shell")
            .tag("floatdock_shell_v1")
            .version(BuildConfig.VERSION_CODE)
            .debuggable(BuildConfig.DEBUG)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            isBinding = false
            if (binder == null || !binder.pingBinder()) {
                shellService = null
                _state.update {
                    it.copy(
                        isServiceBound = false,
                        connectionState = ShizukuConnectionState.STOPPED,
                        lastStatusMessage = "Shizuku binder disconnected"
                    )
                }
                EventLogManager.log("Shizuku", "Shell service returned dead binder", LogSeverity.WARN)
                return
            }

            val svc = IShizukuShellService.Stub.asInterface(binder)
            shellService = svc
            scope.launch {
                val uid = runCatching { svc.serverUid }.getOrDefault(-1)
                _state.update {
                    it.copy(
                        connectionState = ShizukuConnectionState.READY,
                        isServiceBound = true,
                        serverUid = uid,
                        shizukuVersion = runCatching { Shizuku.getVersion() }.getOrDefault(-1),
                        lastStatusMessage = if (uid == 0) "Connected with Root" else "Connected with ADB Shell"
                    )
                }
                EventLogManager.log(
                    "Shizuku",
                    "UserService bound (${if (uid == 0) "Root" else "UID $uid"})",
                    LogSeverity.SUCCESS
                )
                refreshFreeformStatus()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            isBinding = false
            shellService = null
            _state.update {
                it.copy(
                    isServiceBound = false,
                    serverUid = -1,
                    connectionState = evaluateConnectionWithoutService(),
                    lastStatusMessage = "Shizuku UserService disconnected"
                )
            }
            EventLogManager.log("Shizuku", "UserService disconnected", LogSeverity.WARN)
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        EventLogManager.log("Shizuku", "Binder received from Shizuku server", LogSeverity.INFO)
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellService = null
        isBinding = false
        _state.update {
            it.copy(
                connectionState = if (isShizukuInstalled()) ShizukuConnectionState.STOPPED else ShizukuConnectionState.NOT_INSTALLED,
                isServiceBound = false,
                serverUid = -1,
                lastStatusMessage = "Shizuku service stopped"
            )
        }
        EventLogManager.log("Shizuku", "Binder died — restart Shizuku", LogSeverity.WARN)
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                EventLogManager.log("Shizuku", "Permission granted by user", LogSeverity.SUCCESS)
                bindUserService()
            } else {
                _state.update {
                    it.copy(
                        connectionState = ShizukuConnectionState.PERMISSION_REQUIRED,
                        lastStatusMessage = "Shizuku permission denied"
                    )
                }
                EventLogManager.log("Shizuku", "Permission denied", LogSeverity.ERROR)
            }
        }
    }

    fun init(context: Context) {
        if (isInitialized) return
        appContext = context.applicationContext
        isInitialized = true
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshState()
    }

    fun isShizukuInstalled(): Boolean {
        return try {
            appContext.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun evaluateConnectionWithoutService(): ShizukuConnectionState {
        if (!isShizukuInstalled()) return ShizukuConnectionState.NOT_INSTALLED
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return ShizukuConnectionState.STOPPED
        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) ShizukuConnectionState.CONNECTING else ShizukuConnectionState.PERMISSION_REQUIRED
    }

    fun refreshState() {
        val next = evaluateConnectionWithoutService()
        when (next) {
            ShizukuConnectionState.NOT_INSTALLED -> {
                _state.update {
                    it.copy(
                        connectionState = next,
                        isServiceBound = false,
                        lastStatusMessage = "Install Shizuku app first"
                    )
                }
            }
            ShizukuConnectionState.STOPPED -> {
                _state.update {
                    it.copy(
                        connectionState = next,
                        isServiceBound = false,
                        lastStatusMessage = "Open Shizuku and start via Wireless Debugging"
                    )
                }
            }
            ShizukuConnectionState.PERMISSION_REQUIRED -> {
                _state.update {
                    it.copy(
                        connectionState = next,
                        isServiceBound = false,
                        shizukuVersion = runCatching { Shizuku.getVersion() }.getOrDefault(-1),
                        lastStatusMessage = "Tap to grant Shizuku access"
                    )
                }
            }
            ShizukuConnectionState.CONNECTING -> {
                if (shellService != null && _state.value.isServiceBound) {
                    _state.update { it.copy(connectionState = ShizukuConnectionState.READY) }
                    scope.launch { refreshFreeformStatus() }
                } else {
                    bindUserService()
                }
            }
            ShizukuConnectionState.READY -> Unit
        }
    }

    fun requestPermissionOrBind() {
        val installed = isShizukuInstalled()
        if (!installed) {
            _state.update {
                it.copy(
                    connectionState = ShizukuConnectionState.NOT_INSTALLED,
                    lastStatusMessage = "Shizuku is not installed"
                )
            }
            return
        }
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            _state.update {
                it.copy(
                    connectionState = ShizukuConnectionState.STOPPED,
                    lastStatusMessage = "Start Shizuku first"
                )
            }
            openShizukuApp()
            return
        }
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (granted) {
            bindUserService()
        } else {
            runCatching {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
                EventLogManager.log("Shizuku", "Requested Shizuku permission dialog", LogSeverity.INFO)
            }.onFailure { err ->
                EventLogManager.log("Shizuku", "Permission request failed: ${err.message}", LogSeverity.ERROR)
            }
        }
    }

    fun bindUserService() {
        if (isBinding) return
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return
        isBinding = true
        _state.update {
            it.copy(
                connectionState = ShizukuConnectionState.CONNECTING,
                lastStatusMessage = "Binding privileged service..."
            )
        }
        runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }.onFailure { err ->
            isBinding = false
            _state.update {
                it.copy(
                    connectionState = ShizukuConnectionState.STOPPED,
                    lastStatusMessage = "Bind failed: ${err.message}"
                )
            }
            EventLogManager.log("Shizuku", "Bind error: ${err.message}", LogSeverity.ERROR)
        }
    }

    fun openShizukuApp(): Boolean {
        val intent = appContext.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun refreshFreeformStatus() = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext
        val raw = runCatching { svc.freeformStatus }.getOrNull() ?: return@withContext
        val parts = raw.split("|")
        val freeform = parts.getOrNull(0) == "1"
        val resizable = parts.getOrNull(1) == "1"
        val nonResizable = parts.getOrNull(2) == "1"
        _state.update {
            it.copy(
                freeformEnabled = freeform,
                forceResizableEnabled = resizable,
                nonResizableMultiWindowEnabled = nonResizable
            )
        }
    }

    suspend fun enableFreeformFlags(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext false to "Shizuku service not bound yet"
        val res = runCatching { svc.enableFreeformFlags() }.getOrElse { "ERROR: ${it.message}" }
        val ok = res.startsWith("OK")
        refreshFreeformStatus()
        EventLogManager.log(
            "Freeform",
            if (ok) "Freeform & resizable global flags enabled" else "Flag update partial/failed",
            if (ok) LogSeverity.SUCCESS else LogSeverity.WARN
        )
        ok to res
    }

    suspend fun launchApp(
        component: String,
        displayId: Int,
        freeformMode: Boolean,
        left: Int = 0,
        top: Int = 0,
        right: Int = 0,
        bottom: Int = 0
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val svc = shellService
        if (svc == null) {
            return@withContext false to "Shizuku not connected"
        }
        val res = runCatching {
            svc.launchApp(component, displayId, freeformMode, left, top, right, bottom)
        }.getOrElse { "ERROR: ${it.message}" }
        val ok = res.startsWith("OK")
        EventLogManager.log(
            "Launch",
            if (ok) "Launched $component (display=$displayId, freeform=$freeformMode)" else "Failed $component: ${res.take(80)}",
            if (ok) LogSeverity.SUCCESS else LogSeverity.ERROR
        )
        ok to res
    }

    fun injectMotionEventAsync(displayId: Int, event: MotionEvent) {
        val svc = shellService ?: return
        // SurfaceView recycles its MotionEvent as soon as the listener returns. Keep an
        // independent snapshot until the remote Shizuku transaction has completed.
        val snapshot = MotionEvent.obtain(event)
        scope.launch {
            try {
                inputEventMutex.withLock {
                    runCatching { svc.injectMotionEvent(displayId, snapshot) }
                }
            } finally {
                snapshot.recycle()
            }
        }
    }

    fun injectKeyEventAsync(displayId: Int, keyCode: Int) {
        val svc = shellService ?: return
        scope.launch {
            runCatching {
                svc.injectKeyEvent(displayId, keyCode)
            }
        }
    }

    suspend fun whitelistPackages(packages: Collection<String>): Int = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext 0
        var count = 0
        val targets = (packages + appContext.packageName).distinct()
        for (pkg in targets) {
            val res = runCatching { svc.whitelistPackage(pkg) }.getOrNull() ?: ""
            if (res.startsWith("OK")) count++
        }
        EventLogManager.log(
            "Background",
            "Whitelisted $count/${targets.size} apps for screen-off execution",
            if (count > 0) LogSeverity.SUCCESS else LogSeverity.WARN
        )
        count
    }

    suspend fun execDiagnostic(command: String): String = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext "Shizuku not connected"
        runCatching { svc.execCommand(command) }.getOrElse { "ERROR: ${it.message}" }
    }

    fun expandNotificationsAsync() {
        val svc = shellService ?: return
        scope.launch {
            runCatching { svc.execCommand("cmd statusbar expand-notifications") }
            EventLogManager.log("Shizuku", "Expanded status bar notifications", LogSeverity.INFO)
        }
    }

    fun takeScreenshotAsync() {
        val svc = shellService ?: return
        scope.launch {
            runCatching { svc.injectKeyEvent(0, android.view.KeyEvent.KEYCODE_SYSRQ) }
            EventLogManager.log("Shizuku", "Triggered system screenshot", LogSeverity.INFO)
        }
    }

    fun lockScreenAsync() {
        val svc = shellService ?: return
        scope.launch {
            runCatching { svc.injectKeyEvent(0, android.view.KeyEvent.KEYCODE_POWER) }
            EventLogManager.log("Shizuku", "Triggered power/lock key", LogSeverity.INFO)
        }
    }

    suspend fun trimBackgroundCache(): String = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext "Shizuku not connected"
        val res = runCatching { svc.execCommand("am kill-all && echo 'Trimmed cached processes'") }
            .getOrElse { "ERROR: ${it.message}" }
        EventLogManager.log("Shizuku", "Trimmed background cached processes", LogSeverity.SUCCESS)
        res
    }
}
