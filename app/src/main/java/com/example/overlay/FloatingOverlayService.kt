package com.example.overlay

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppCatalogRepository
import com.example.data.EventLogManager
import com.example.data.FloatDockSettings
import com.example.data.InstalledAppInfo
import com.example.data.LaunchMode
import com.example.data.LogSeverity
import com.example.data.SettingsRepository
import com.example.shizuku.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs

class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var appCatalog: AppCatalogRepository
    private lateinit var notificationManager: NotificationManager

    private var currentSettings = FloatDockSettings()
    private var installedAppsMap: Map<String, InstalledAppInfo> = emptyMap()

    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var badgeView: TextView? = null
    private var pulseRingView: View? = null
    private var pulseAnimator: ObjectAnimator? = null
    private var panelView: View? = null
    private var dimJob: Job? = null
    private var screenOffKeepAliveJob: Job? = null

    private val activeWindows = mutableListOf<FloatingWindowHost>()

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    OverlayStateHolder.setScreenOff(true)
                    ensureWakeLocks()
                    activeWindows.forEach { it.onScreenOff() }
                    startScreenOffHeartbeat()
                    if (ShizukuManager.state.value.isReady && activeWindows.isNotEmpty()) {
                        val pkgs = activeWindows.map { it.packageName }
                        scope.launch { ShizukuManager.whitelistPackages(pkgs) }
                    }
                    EventLogManager.log(
                        "ScreenOff",
                        "Screen off — keeping ${activeWindows.size} floating app(s) alive with drain surface & wake lock",
                        LogSeverity.INFO
                    )
                }
                Intent.ACTION_SCREEN_ON -> {
                    OverlayStateHolder.setScreenOff(false)
                    stopScreenOffHeartbeat()
                    ensureWakeLocks()
                    activeWindows.forEach { it.onScreenOn() }
                    EventLogManager.log("ScreenOn", "Screen on — re-attached ${activeWindows.size} live window(s)", LogSeverity.INFO)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        notificationManager = getSystemService(NotificationManager::class.java)
        settingsRepo = SettingsRepository(applicationContext)
        appCatalog = AppCatalogRepository(applicationContext)

        ShizukuManager.init(applicationContext)
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())
        OverlayStateHolder.setServiceRunning(true)
        OverlayStateHolder.setScreenOff(
            getSystemService(PowerManager::class.java)?.isInteractive == false
        )

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        scope.launch {
            installedAppsMap = appCatalog.loadLaunchableApps().associateBy { it.packageName }
        }

        scope.launch {
            settingsRepo.settingsFlow.collectLatest { updated ->
                val styleChanged = updated.bubbleTheme != currentSettings.bubbleTheme ||
                    updated.bubbleSizeDp != currentSettings.bubbleSizeDp ||
                    updated.idleOpacity != currentSettings.idleOpacity ||
                    updated.pulseBubbleOnActive != currentSettings.pulseBubbleOnActive
                currentSettings = updated
                ensureWakeLocks()
                if (styleChanged && bubbleView != null) {
                    removeBubble()
                    showBubble()
                    activeWindows.forEach { it.updateTheme(updated.bubbleTheme) }
                }
                if (panelView != null) {
                    dismissPanel()
                    showPanel()
                }
                updateNotification()
            }
        }

        showBubble()
        EventLogManager.log("Service", "FloatDock bubble service started", LogSeverity.SUCCESS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            EventLogManager.log("Overlay", "Overlay permission missing — stopping service", LogSeverity.ERROR)
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_OPEN_PANEL -> {
                if (panelView == null) showPanel()
            }
            ACTION_LAUNCH_APP -> {
                val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME)
                val modeName = intent.getStringExtra(EXTRA_LAUNCH_MODE)
                val mode = modeName?.let { runCatching { LaunchMode.valueOf(it) }.getOrNull() }
                if (!pkg.isNullOrBlank()) {
                    scope.launch {
                        if (installedAppsMap.isEmpty()) {
                            installedAppsMap = appCatalog.loadLaunchableApps().associateBy { it.packageName }
                        }
                        launchFloatingApp(pkg, mode)
                    }
                }
            }
            ACTION_LAUNCH_GROUP -> {
                scope.launch {
                    if (installedAppsMap.isEmpty()) {
                        installedAppsMap = appCatalog.loadLaunchableApps().associateBy { it.packageName }
                    }
                    currentSettings.selectedApps.take(4).forEach { cfg ->
                        launchFloatingApp(cfg.packageName, cfg.modeOverride)
                        delay(220)
                    }
                }
            }
            ACTION_RESTORE_SESSION -> {
                val id = intent.getStringExtra(EXTRA_SESSION_ID)
                activeWindows.find { it.sessionId == id }?.restore()
            }
            ACTION_MINIMIZE_SESSION -> {
                val id = intent.getStringExtra(EXTRA_SESSION_ID)
                activeWindows.find { it.sessionId == id }?.minimize()
            }
            ACTION_CLOSE_SESSION -> {
                val id = intent.getStringExtra(EXTRA_SESSION_ID)
                activeWindows.find { it.sessionId == id }?.close()
            }
            ACTION_MINIMIZE_ALL -> {
                activeWindows.forEach { it.minimize() }
            }
            else -> {
                if (bubbleView == null) showBubble()
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        stopScreenOffHeartbeat()
        runCatching { unregisterReceiver(screenReceiver) }
        dismissPanel()
        activeWindows.toList().forEach { it.close() }
        activeWindows.clear()
        removeBubble()
        releaseWakeLocks()
        OverlayStateHolder.setServiceRunning(false)
        EventLogManager.log("Service", "FloatDock bubble service stopped", LogSeverity.INFO)
        scope.cancel()
        super.onDestroy()
    }

    private fun startScreenOffHeartbeat() {
        screenOffKeepAliveJob?.cancel()
        screenOffKeepAliveJob = scope.launch {
            while (true) {
                delay(15_000L)
                if (activeWindows.isEmpty()) break
                ensureWakeLocks()
                activeWindows.forEach { it.ensureBackgroundSurfaceAlive() }
            }
        }
    }

    private fun stopScreenOffHeartbeat() {
        screenOffKeepAliveJob?.cancel()
        screenOffKeepAliveJob = null
    }

    @SuppressLint("WakelockTimeout")
    private fun ensureWakeLocks() {
        // These locks are only useful while the display is off and a floating session exists.
        // Holding them during normal screen-on use needlessly increases battery drain.
        val shouldKeepAwake = OverlayStateHolder.isScreenOff.value && activeWindows.isNotEmpty()

        if (currentSettings.keepScreenOffWakeLock && shouldKeepAwake) {
            if (wakeLock == null) {
                val pm = getSystemService(PowerManager::class.java)
                wakeLock = pm?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "FloatDock::ScreenOffKeepAlive"
                )?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                runCatching { wakeLock?.acquire() }
            }
        } else {
            runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        }
        OverlayStateHolder.setWakeLockHeld(wakeLock?.isHeld == true)

        if (currentSettings.keepWifiWakeLock && shouldKeepAwake) {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(WifiManager::class.java)
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(lockMode, "FloatDock::WifiKeepAlive")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                runCatching { wifiLock?.acquire() }
            }
        } else {
            runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        }
    }

    private fun releaseWakeLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
        OverlayStateHolder.setWakeLockHeld(false)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        if (bubbleView != null || !Settings.canDrawOverlays(this)) return
        val palette = OverlayThemeHelper.paletteFor(currentSettings.bubbleTheme)
        val sizePx = OverlayThemeHelper.dp(this, currentSettings.bubbleSizeDp.toFloat())

        val container = FrameLayout(this).apply {
            alpha = currentSettings.idleOpacity
            contentDescription = getString(R.string.cd_floating_bubble)
        }

        // Apple AssistiveTouch-inspired obsidian/titanium squircle shell
        val squircle = FrameLayout(this).apply {
            background = OverlayThemeHelper.roundedRect(
                fillColor = palette.glassBg,
                radiusPx = sizePx * 0.34f,
                strokeColor = palette.glassBorder,
                strokeWidthPx = OverlayThemeHelper.dp(this@FloatingOverlayService, 1.5f)
            )
            elevation = OverlayThemeHelper.dpf(this@FloatingOverlayService, 14f)
        }

        val outerRing = View(this).apply {
            background = OverlayThemeHelper.circle(palette.orbOuter)
        }
        val midRing = View(this).apply {
            background = OverlayThemeHelper.circle(palette.orbMiddle)
        }
        val innerDot = View(this).apply {
            background = OverlayThemeHelper.circle(palette.orbInner)
        }
        squircle.addView(outerRing, FrameLayout.LayoutParams((sizePx * 0.70f).toInt(), (sizePx * 0.70f).toInt(), Gravity.CENTER))
        squircle.addView(midRing, FrameLayout.LayoutParams((sizePx * 0.50f).toInt(), (sizePx * 0.50f).toInt(), Gravity.CENTER))
        squircle.addView(innerDot, FrameLayout.LayoutParams((sizePx * 0.30f).toInt(), (sizePx * 0.30f).toInt(), Gravity.CENTER))
        pulseRingView = outerRing

        container.addView(squircle, FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER))

        val badge = TextView(this).apply {
            textSize = 10f
            setTextColor(Color.parseColor("#FF090A0D"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = OverlayThemeHelper.circle(
                fillColor = palette.accent,
                strokeColor = Color.parseColor("#FF050507"),
                strokeWidthPx = OverlayThemeHelper.dp(this@FloatingOverlayService, 1.5f)
            )
            visibility = if (activeWindows.isEmpty()) View.GONE else View.VISIBLE
            text = activeWindows.size.toString()
        }
        val badgeSize = OverlayThemeHelper.dp(this, 20f)
        val badgeParams = FrameLayout.LayoutParams(badgeSize, badgeSize, Gravity.TOP or Gravity.END).apply {
            topMargin = OverlayThemeHelper.dp(this@FloatingOverlayService, 1f)
            marginEnd = OverlayThemeHelper.dp(this@FloatingOverlayService, 1f)
        }
        container.addView(badge, badgeParams)
        badgeView = badge

        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val totalSize = sizePx + OverlayThemeHelper.dp(this, 14f)

        val params = WindowManager.LayoutParams(
            totalSize,
            totalSize,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenW - totalSize - OverlayThemeHelper.dp(this@FloatingOverlayService, 6f)
            y = (screenH * 0.36f).toInt()
        }

        var initialX = 0
        var initialY = 0
        var downX = 0f
        var downY = 0f
        var dragged = false

        squircle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dimJob?.cancel()
                    container.animate().alpha(1f).scaleX(0.91f).scaleY(0.91f).setDuration(90).start()
                    initialX = params.x
                    initialY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) dragged = true
                    params.x = (initialX + dx).coerceIn(0, screenWidth() - totalSize)
                    params.y = (initialY + dy).coerceIn(48, screenHeight() - totalSize - 48)
                    runCatching { windowManager.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    container.animate().scaleX(1f).scaleY(1f).setDuration(150).setInterpolator(OvershootInterpolator(1.2f)).start()
                    if (!dragged && event.actionMasked == MotionEvent.ACTION_UP) {
                        if (panelView == null) showPanel() else dismissPanel()
                    } else if (currentSettings.snapToEdge) {
                        snapToEdge(container, params, screenWidth(), totalSize)
                    }
                    scheduleIdleDim(container)
                    true
                }
                else -> false
            }
        }

        bubbleView = container
        bubbleParams = params
        runCatching { windowManager.addView(container, params) }
        updatePulseAnimation()
        scheduleIdleDim(container)
    }

    private fun screenWidth(): Int = resources.displayMetrics.widthPixels
    private fun screenHeight(): Int = resources.displayMetrics.heightPixels

    private fun updatePulseAnimation() {
        val ring = pulseRingView ?: return
        val shouldPulse = activeWindows.isNotEmpty() && currentSettings.pulseBubbleOnActive
        if (shouldPulse) {
            if (pulseAnimator == null) {
                val sx = PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.16f, 1f)
                val sy = PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.16f, 1f)
                val al = PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.55f, 1f)
                pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(ring, sx, sy, al).apply {
                    duration = 1900
                    repeatCount = ObjectAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                    start()
                }
            }
        } else {
            pulseAnimator?.cancel()
            pulseAnimator = null
            ring.scaleX = 1f
            ring.scaleY = 1f
            ring.alpha = 1f
        }
    }

    private fun snapToEdge(view: View, params: WindowManager.LayoutParams, screenW: Int, size: Int) {
        val margin = OverlayThemeHelper.dp(this, 6f)
        val targetX = if (params.x + size / 2 < screenW / 2) margin else screenW - size - margin
        ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 250
            interpolator = OvershootInterpolator(0.8f)
            addUpdateListener {
                params.x = it.animatedValue as Int
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            start()
        }
    }

    private fun scheduleIdleDim(view: View) {
        dimJob?.cancel()
        dimJob = scope.launch {
            delay(2800)
            if (panelView == null) {
                view.animate().alpha(currentSettings.idleOpacity).setDuration(400).start()
            }
        }
    }

    private fun removeBubble() {
        dimJob?.cancel()
        pulseAnimator?.cancel()
        pulseAnimator = null
        pulseRingView = null
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
        bubbleParams = null
        badgeView = null
    }

    private fun showPanel() {
        if (panelView != null || !Settings.canDrawOverlays(this)) return
        val palette = OverlayThemeHelper.paletteFor(currentSettings.bubbleTheme)
        val screenW = resources.displayMetrics.widthPixels

        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#73020203"))
            setOnClickListener { dismissPanel() }
        }

        val cardWidth = (screenW * 0.90f).toInt().coerceAtMost(OverlayThemeHelper.dp(this, 368f))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setPadding(
                OverlayThemeHelper.dp(this@FloatingOverlayService, 18f),
                OverlayThemeHelper.dp(this@FloatingOverlayService, 16f),
                OverlayThemeHelper.dp(this@FloatingOverlayService, 18f),
                OverlayThemeHelper.dp(this@FloatingOverlayService, 16f)
            )
            background = OverlayThemeHelper.roundedRect(
                fillColor = palette.glassBgElevated,
                radiusPx = OverlayThemeHelper.dpf(this@FloatingOverlayService, 30f),
                strokeColor = palette.glassBorder,
                strokeWidthPx = OverlayThemeHelper.dp(this@FloatingOverlayService, 1.5f)
            )
            elevation = OverlayThemeHelper.dpf(this@FloatingOverlayService, 24f)
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "FloatDock"
            setTextColor(palette.textPrimary)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        val shizukuReady = ShizukuManager.state.value.isReady
        val statusText = buildString {
            append(if (shizukuReady) "Shizuku Ready" else "Shizuku Offline")
            if (currentSettings.keepScreenOffWakeLock) append(" • Screen-Off Guard")
        }
        titleCol.addView(TextView(this).apply {
            text = statusText
            setTextColor(if (shizukuReady) palette.success else palette.warn)
            textSize = 11f
        })
        header.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (activeWindows.isNotEmpty()) {
            val minAllWrap = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    OverlayThemeHelper.dp(this@FloatingOverlayService, 10f),
                    OverlayThemeHelper.dp(this@FloatingOverlayService, 6f),
                    OverlayThemeHelper.dp(this@FloatingOverlayService, 10f),
                    OverlayThemeHelper.dp(this@FloatingOverlayService, 6f)
                )
                background = OverlayThemeHelper.roundedRect(
                    fillColor = palette.accentSoft,
                    radiusPx = OverlayThemeHelper.dpf(this@FloatingOverlayService, 14f)
                )
                setOnClickListener {
                    activeWindows.forEach { it.minimize() }
                    dismissPanel()
                }
            }
            val minIcon = ImageView(this).apply {
                setImageResource(R.drawable.ic_ov_collapse_all)
                setColorFilter(palette.accent)
            }
            val minIconSz = OverlayThemeHelper.dp(this, 14f)
            minAllWrap.addView(minIcon, LinearLayout.LayoutParams(minIconSz, minIconSz).apply {
                marginEnd = OverlayThemeHelper.dp(this@FloatingOverlayService, 4f)
            })
            minAllWrap.addView(TextView(this).apply {
                text = "Min All"
                textSize = 11f
                setTextColor(palette.accent)
            })
            header.addView(minAllWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = OverlayThemeHelper.dp(this@FloatingOverlayService, 8f)
            })
        }

        // Real close icon button
        val closeWrap = FrameLayout(this).apply {
            background = OverlayThemeHelper.circle(palette.actionButtonBg)
            setOnClickListener { dismissPanel() }
        }
        val closeIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_ov_close)
            setColorFilter(palette.textSecondary)
            val pad = OverlayThemeHelper.dp(this@FloatingOverlayService, 8f)
            setPadding(pad, pad, pad, pad)
        }
        closeWrap.addView(closeIcon, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val closeSize = OverlayThemeHelper.dp(this, 34f)
        header.addView(closeWrap, LinearLayout.LayoutParams(closeSize, closeSize))
        card.addView(header)

        // Running / Minimized apps quick restore row
        if (activeWindows.isNotEmpty()) {
            card.addView(sectionLabel("Running in Background (${activeWindows.size})", palette.textSecondary))
            val activeRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (win in activeWindows.take(5)) {
                val chip = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(
                        OverlayThemeHelper.dp(this@FloatingOverlayService, 8f),
                        OverlayThemeHelper.dp(this@FloatingOverlayService, 6f),
                        OverlayThemeHelper.dp(this@FloatingOverlayService, 10f),
                        OverlayThemeHelper.dp(this@FloatingOverlayService, 6f)
                    )
                    background = OverlayThemeHelper.roundedRect(
                        fillColor = palette.accentSoft,
                        radiusPx = OverlayThemeHelper.dpf(this@FloatingOverlayService, 16f),
                        strokeColor = palette.glassBorder,
                        strokeWidthPx = 1
                    )
                    setOnClickListener {
                        win.restore()
                        dismissPanel()
                    }
                }
                val icon = ImageView(this).apply {
                    if (win.iconBitmap != null) setImageBitmap(win.iconBitmap)
                    else setImageResource(R.drawable.ic_stat_floatdock)
                }
                val iconSz = OverlayThemeHelper.dp(this, 20f)
                chip.addView(icon, LinearLayout.LayoutParams(iconSz, iconSz).apply {
                    marginEnd = OverlayThemeHelper.dp(this@FloatingOverlayService, 6f)
                })
                chip.addView(TextView(this).apply {
                    text = win.label.take(8)
                    textSize = 11f
                    setTextColor(palette.textPrimary)
                    maxLines = 1
                })
                activeRow.addView(chip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = OverlayThemeHelper.dp(this@FloatingOverlayService, 6f)
                })
            }
            card.addView(activeRow)
        }

        // Selected Apps Grid
        card.addView(sectionLabel("Your Floating Apps", palette.textSecondary))

        val selectedConfigs = currentSettings.selectedApps
        if (selectedConfigs.isEmpty()) {
            val emptyBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, OverlayThemeHelper.dp(this@FloatingOverlayService, 24f), 0, OverlayThemeHelper.dp(this@FloatingOverlayService, 20f))
            }
            emptyBox.addView(TextView(this).apply {
                text = "No apps selected yet"
                setTextColor(palette.textPrimary)
                textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            emptyBox.addView(TextView(this).apply {
                text = "Pick apps inside FloatDock to pin them here"
                setTextColor(palette.textSecondary)
                textSize = 12f
                setPadding(0, OverlayThemeHelper.dp(this@FloatingOverlayService, 4f), 0, OverlayThemeHelper.dp(this@FloatingOverlayService, 14f))
            })
            val openBtn = TextView(this).apply {
                text = "Select Apps"
                textSize = 13f
                setTextColor(Color.parseColor("#FF090A0D"))
                typeface = Typeface.DEFAULT_BOLD
                setPadding(
                    OverlayThemeHelper.dp(this@FloatingOverlayService, 20f),
                    OverlayThemeHelper.dp(this@FloatingOverlayService, 10f),
                    OverlayThemeHelper.dp(this@FloatingOverlayService, 20f),
                    OverlayThemeHelper.dp(this@FloatingOverlayService, 10f)
                )
                background = OverlayThemeHelper.roundedRect(
                    fillColor = palette.accent,
                    radiusPx = OverlayThemeHelper.dpf(this@FloatingOverlayService, 20f)
                )
                setOnClickListener {
                    openMainApp()
                    dismissPanel()
                }
            }
            emptyBox.addView(openBtn)
            card.addView(emptyBox)
        } else {
            val scroll = ScrollView(this)
            val grid = GridLayout(this).apply {
                columnCount = 4
            }
            val cellWidth = (cardWidth - OverlayThemeHelper.dp(this, 36f)) / 4
            for (cfg in selectedConfigs) {
                val app = installedAppsMap[cfg.packageName]
                val iconBmp = app?.iconBitmap ?: appCatalog.getCachedIcon(cfg.packageName)
                val appLabel = app?.label ?: cfg.packageName.substringAfterLast('.')
                val mode = cfg.modeOverride ?: currentSettings.defaultLaunchMode

                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(
                        OverlayThemeHelper.dp(this@FloatingOverlayService, 4f),
                        OverlayThemeHelper.dp(this@FloatingOverlayService, 10f),
                        OverlayThemeHelper.dp(this@FloatingOverlayService, 4f),
                        OverlayThemeHelper.dp(this@FloatingOverlayService, 10f)
                    )
                    background = OverlayThemeHelper.roundedRect(
                        fillColor = Color.TRANSPARENT,
                        radiusPx = OverlayThemeHelper.dpf(this@FloatingOverlayService, 16f)
                    )
                    setOnClickListener {
                        scope.launch { launchFloatingApp(cfg.packageName, mode) }
                        if (currentSettings.autoClosePanelOnLaunch) dismissPanel()
                    }
                }

                val iconWrap = FrameLayout(this)
                val iconImg = ImageView(this).apply {
                    if (iconBmp != null) setImageBitmap(iconBmp)
                    else setImageResource(R.drawable.ic_stat_floatdock)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                val iconSz = OverlayThemeHelper.dp(this, 44f)
                iconWrap.addView(iconImg, FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER))

                val modeDot = View(this).apply {
                    background = OverlayThemeHelper.circle(
                        fillColor = if (mode == LaunchMode.VIRTUAL_DISPLAY) palette.accent else palette.success,
                        strokeColor = Color.parseColor("#FF050507"),
                        strokeWidthPx = OverlayThemeHelper.dp(this@FloatingOverlayService, 1.2f)
                    )
                }
                val dotSz = OverlayThemeHelper.dp(this, 10f)
                iconWrap.addView(modeDot, FrameLayout.LayoutParams(dotSz, dotSz, Gravity.BOTTOM or Gravity.END))
                cell.addView(iconWrap, LinearLayout.LayoutParams(OverlayThemeHelper.dp(this, 48f), OverlayThemeHelper.dp(this, 48f)))

                cell.addView(TextView(this).apply {
                    text = appLabel
                    textSize = 11f
                    setTextColor(palette.textPrimary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, OverlayThemeHelper.dp(this@FloatingOverlayService, 6f), 0, 0)
                })

                val gp = GridLayout.LayoutParams().apply {
                    width = cellWidth
                    height = GridLayout.LayoutParams.WRAP_CONTENT
                }
                grid.addView(cell, gp)
            }
            scroll.addView(grid)
            val maxGridHeight = OverlayThemeHelper.dp(this, 240f)
            card.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxGridHeight.coerceAtMost(
                OverlayThemeHelper.dp(this, ((selectedConfigs.size + 3) / 4) * 90f)
            )))
        }

        // Real-Icon iPhone AssistiveTouch Quick Actions (2 clean rows of 4)
        val divider = View(this).apply { setBackgroundColor(Color.parseColor("#24FFFFFF")) }
        card.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
            topMargin = OverlayThemeHelper.dp(this@FloatingOverlayService, 10f)
            bottomMargin = OverlayThemeHelper.dp(this@FloatingOverlayService, 10f)
        })

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row1.addView(createQuickActionTile(R.drawable.ic_ov_back, "Back", palette) {
            ShizukuManager.injectKeyEventAsync(0, KeyEvent.KEYCODE_BACK)
            dismissPanel()
        })
        row1.addView(createQuickActionTile(R.drawable.ic_ov_home, "Home", palette) {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            runCatching { startActivity(homeIntent) }
            dismissPanel()
        })
        row1.addView(createQuickActionTile(R.drawable.ic_ov_recents, "Recents", palette) {
            ShizukuManager.injectKeyEventAsync(0, KeyEvent.KEYCODE_APP_SWITCH)
            dismissPanel()
        })
        row1.addView(createQuickActionTile(R.drawable.ic_ov_notifications, "Notifs", palette) {
            ShizukuManager.expandNotificationsAsync()
            dismissPanel()
        })
        card.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, OverlayThemeHelper.dp(this@FloatingOverlayService, 6f), 0, 0)
        }
        row2.addView(createQuickActionTile(R.drawable.ic_ov_screenshot, "Shot", palette) {
            dismissPanel()
            scope.launch {
                delay(180)
                ShizukuManager.takeScreenshotAsync()
            }
        })
        row2.addView(createQuickActionTile(R.drawable.ic_ov_lock, "Lock", palette) {
            dismissPanel()
            ShizukuManager.lockScreenAsync()
        })
        row2.addView(createQuickActionTile(R.drawable.ic_ov_expand, "Group", palette) {
            dismissPanel()
            scope.launch {
                currentSettings.selectedApps.take(3).forEach { cfg ->
                    launchFloatingApp(cfg.packageName, cfg.modeOverride)
                    delay(200)
                }
            }
        })
        row2.addView(createQuickActionTile(R.drawable.ic_ov_dock, "FloatDock", palette) {
            openMainApp()
            dismissPanel()
        })
        card.addView(row2)

        backdrop.addView(
            card,
            FrameLayout.LayoutParams(cardWidth, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )

        panelView = backdrop
        runCatching {
            windowManager.addView(backdrop, params)
            card.scaleX = 0.82f
            card.scaleY = 0.82f
            card.alpha = 0f
            card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(230)
                .setInterpolator(OvershootInterpolator(1.08f))
                .start()
        }
    }

    private fun dismissPanel() {
        panelView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        panelView = null
        bubbleView?.let { scheduleIdleDim(it) }
    }

    private fun sectionLabel(text: String, color: Int): TextView = TextView(this).apply {
        this.text = text
        setTextColor(color)
        textSize = 11f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(
            0,
            OverlayThemeHelper.dp(this@FloatingOverlayService, 14f),
            0,
            OverlayThemeHelper.dp(this@FloatingOverlayService, 8f)
        )
    }

    private fun createQuickActionTile(
        @DrawableRes iconRes: Int,
        label: String,
        palette: OverlayPalette,
        onClick: () -> Unit
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(
            OverlayThemeHelper.dp(this@FloatingOverlayService, 6f),
            OverlayThemeHelper.dp(this@FloatingOverlayService, 8f),
            OverlayThemeHelper.dp(this@FloatingOverlayService, 6f),
            OverlayThemeHelper.dp(this@FloatingOverlayService, 8f)
        )
        background = OverlayThemeHelper.roundedRect(
            fillColor = palette.actionButtonBg,
            radiusPx = OverlayThemeHelper.dpf(this@FloatingOverlayService, 14f),
            strokeColor = Color.parseColor("#18FFFFFF"),
            strokeWidthPx = 1
        )
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = OverlayThemeHelper.dp(this@FloatingOverlayService, 3f)
            marginEnd = OverlayThemeHelper.dp(this@FloatingOverlayService, 3f)
        }

        val iconSz = OverlayThemeHelper.dp(this@FloatingOverlayService, 18f)
        addView(ImageView(this@FloatingOverlayService).apply {
            setImageResource(iconRes)
            setColorFilter(palette.textPrimary)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(iconSz, iconSz))

        addView(TextView(this@FloatingOverlayService).apply {
            text = label
            textSize = 10f
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(0, OverlayThemeHelper.dp(this@FloatingOverlayService, 4f), 0, 0)
        })

        setOnClickListener { onClick() }
    }

    private fun launchFloatingApp(packageName: String, modeOverride: LaunchMode?) {
        val existing = activeWindows.find { it.packageName == packageName }
        if (existing != null) {
            existing.restore()
            return
        }

        val appInfo = installedAppsMap[packageName]
        val component = appInfo?.componentName ?: run {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            val cn = launchIntent?.component
            if (cn != null) "${cn.packageName}/${cn.className}" else null
        }

        if (component == null) {
            EventLogManager.log("Launch", "No launcher activity found for $packageName", LogSeverity.ERROR)
            return
        }

        val cfgMode = currentSettings.selectedApps.find { it.packageName == packageName }?.modeOverride
        val resolvedMode = modeOverride ?: cfgMode ?: currentSettings.defaultLaunchMode
        val iconBmp = appInfo?.iconBitmap ?: appCatalog.getCachedIcon(packageName)
        val label = appInfo?.label ?: packageName.substringAfterLast('.')

        val host = FloatingWindowHost(
            context = this,
            windowManager = windowManager,
            scope = scope,
            sessionId = UUID.randomUUID().toString().take(8),
            packageName = packageName,
            label = label,
            componentName = component,
            iconBitmap = iconBmp,
            mode = resolvedMode,
            themeStyle = currentSettings.bubbleTheme,
            preset = currentSettings.defaultWindowPreset,
            initialOpacity = currentSettings.defaultWindowOpacity,
            keepSurfaceAlive = currentSettings.keepVirtualSurfaceAlive,
            onStateChanged = { syncSessionsState() },
            onClosed = { closed ->
                activeWindows.remove(closed)
                syncSessionsState()
            }
        )
        activeWindows.add(host)
        if (currentSettings.keepScreenOffWakeLock && OverlayStateHolder.isScreenOff.value && ShizukuManager.state.value.isReady) {
            scope.launch { ShizukuManager.whitelistPackages(listOf(packageName)) }
        }
        host.start(activeWindows.lastIndex)
        syncSessionsState()
    }

    private fun syncSessionsState() {
        val list = activeWindows.map { it.toSession() }
        OverlayStateHolder.updateSessions(list)
        badgeView?.let { badge ->
            if (list.isEmpty()) {
                badge.visibility = View.GONE
            } else {
                badge.visibility = View.VISIBLE
                badge.text = list.size.toString()
            }
        }
        // A service restored while the display is already off will not receive a new
        // SCREEN_OFF broadcast; start/stop the heartbeat from the actual session state too.
        if (OverlayStateHolder.isScreenOff.value && activeWindows.isNotEmpty()) {
            if (screenOffKeepAliveJob?.isActive != true) startScreenOffHeartbeat()
        } else {
            stopScreenOffHeartbeat()
        }
        ensureWakeLocks()
        updatePulseAnimation()
        updateNotification()
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val panelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingOverlayService::class.java).apply { action = ACTION_OPEN_PANEL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val count = activeWindows.size
        val wakeInfo = if (currentSettings.keepScreenOffWakeLock) "Screen-Off Guard ON" else "Standard Mode"
        val subtitle = if (count == 0) {
            "Dock bubble ready • $wakeInfo"
        } else {
            "$count floating app(s) running • $wakeInfo"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_floatdock)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(subtitle)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notif_action_show_panel), panelIntent)
            .addAction(0, getString(R.string.notif_action_stop), stopIntent)
            .build()
    }

    private fun updateNotification() {
        runCatching { notificationManager.notify(NOTIF_ID, buildNotification()) }
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    companion object {
        private const val CHANNEL_ID = "floatdock_overlay_channel"
        private const val NOTIF_ID = 7024

        const val ACTION_OPEN_PANEL = "com.example.action.OPEN_PANEL"
        const val ACTION_STOP = "com.example.action.STOP"
        const val ACTION_LAUNCH_APP = "com.example.action.LAUNCH_APP"
        const val ACTION_LAUNCH_GROUP = "com.example.action.LAUNCH_GROUP"
        const val ACTION_RESTORE_SESSION = "com.example.action.RESTORE_SESSION"
        const val ACTION_MINIMIZE_SESSION = "com.example.action.MINIMIZE_SESSION"
        const val ACTION_CLOSE_SESSION = "com.example.action.CLOSE_SESSION"
        const val ACTION_MINIMIZE_ALL = "com.example.action.MINIMIZE_ALL"

        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_LAUNCH_MODE = "extra_launch_mode"
        const val EXTRA_SESSION_ID = "extra_session_id"

        fun startService(context: Context) {
            val intent = Intent(context, FloatingOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }

        fun launchApp(context: Context, packageName: String, mode: LaunchMode? = null) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                action = ACTION_LAUNCH_APP
                putExtra(EXTRA_PACKAGE_NAME, packageName)
                mode?.let { putExtra(EXTRA_LAUNCH_MODE, it.name) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun launchGroup(context: Context) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                action = ACTION_LAUNCH_GROUP
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun sessionAction(context: Context, action: String, sessionId: String) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                this.action = action
                putExtra(EXTRA_SESSION_ID, sessionId)
            }
            context.startService(intent)
        }
    }
}
