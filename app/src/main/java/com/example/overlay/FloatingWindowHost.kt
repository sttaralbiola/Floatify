package com.example.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.example.R
import com.example.data.ActiveFloatingSession
import com.example.data.BubbleThemeStyle
import com.example.data.EventLogManager
import com.example.data.LaunchMode
import com.example.data.LogSeverity
import com.example.data.WindowSizePreset
import com.example.shizuku.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Hosts a single floating app window backed by a direct hardware SurfaceView (zero GPU copy,
 * no TextureView black-box/crop artifacts) with real vector chrome controls:
 * Back, Pin/Lock Position, Ghost Opacity Cycle, Fullscreen Expand, Minimize (-), and Close.
 */
class FloatingWindowHost(
    private val context: Context,
    private val windowManager: WindowManager,
    private val scope: CoroutineScope,
    val sessionId: String,
    val packageName: String,
    val label: String,
    val componentName: String,
    val iconBitmap: Bitmap?,
    val mode: LaunchMode,
    private var themeStyle: BubbleThemeStyle,
    private val preset: WindowSizePreset,
    initialOpacity: Float,
    private val keepSurfaceAlive: Boolean,
    private val onStateChanged: () -> Unit,
    private val onClosed: (FloatingWindowHost) -> Unit
) {
    private val startedAtMs = System.currentTimeMillis()
    private val screenWidth: Int get() = context.resources.displayMetrics.widthPixels
    private val screenHeight: Int get() = context.resources.displayMetrics.heightPixels

    private var windowView: View? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var surfaceView: SurfaceView? = null
    private var surfaceHolderRef: SurfaceHolder? = null
    private var hintPillRef: TextView? = null
    private var offscreenReader: ImageReader? = null
    private var offscreenThread: HandlerThread? = null
    private var offscreenHandler: Handler? = null
    private var offscreenReaderW = 0
    private var offscreenReaderH = 0
    private var virtualDisplay: VirtualDisplay? = null

    private var miniBubbleView: View? = null
    private var miniBubbleParams: WindowManager.LayoutParams? = null
    private var pinBtnIcon: ImageView? = null
    private var opacityBtnIcon: ImageView? = null
    private var alphaAnimator: ValueAnimator? = null

    private var displayWidth = 720
    private var displayHeight = 1280
    private var displayDpi = 280

    var isMinimized: Boolean = false
        private set

    var isPinned: Boolean = false
        private set

    var windowOpacity: Float = initialOpacity.coerceIn(0.45f, 1.0f)
        private set

    private var isDestroyed = false
    private var hasLaunched = false
    private var isResizing = false
    private var touchDownTime = 0L
    private var lastTitleTapMs = 0L

    val virtualDisplayId: Int
        get() = virtualDisplay?.display?.displayId ?: -1

    fun toSession(): ActiveFloatingSession = ActiveFloatingSession(
        id = sessionId,
        packageName = packageName,
        label = label,
        componentName = componentName,
        displayId = virtualDisplayId,
        mode = mode,
        isMinimized = isMinimized,
        isPinned = isPinned,
        windowOpacity = windowOpacity,
        startedAtMs = startedAtMs
    )

    fun start(initialOffsetIndex: Int) {
        if (mode == LaunchMode.NATIVE_FREEFORM) {
            launchNativeFreeform(initialOffsetIndex)
            return
        }
        createVirtualWindow(initialOffsetIndex)
    }

    fun updateTheme(style: BubbleThemeStyle) {
        themeStyle = style
        val palette = OverlayThemeHelper.paletteFor(style)
        val radius = OverlayThemeHelper.dpf(context, 22f)
        val stroke = OverlayThemeHelper.dp(context, 1.5f)
        windowView?.background = OverlayThemeHelper.roundedRect(
            fillColor = palette.glassBg,
            radiusPx = radius,
            strokeColor = palette.glassBorder,
            strokeWidthPx = stroke
        )
    }

    private fun makeEven(value: Int): Int = (value and 1.inv()).coerceAtLeast(320)

    private fun computeDisplayDpi(widthPx: Int): Int {
        val realDpi = context.resources.displayMetrics.densityDpi
        // Target ~390-410dp virtual width so mobile sites/apps never wrap awkwardly
        val targetDpi = (widthPx * 160f / 390f).toInt()
        return targetDpi.coerceIn(140, realDpi.coerceAtLeast(240))
    }

    private fun launchNativeFreeform(offsetIndex: Int) {
        val w = (screenWidth * preset.widthRatio).toInt()
        val h = (screenHeight * preset.heightRatio).toInt()
        val left = ((screenWidth - w) / 2 + offsetIndex * 32).coerceAtLeast(16)
        val top = ((screenHeight - h) / 2 + offsetIndex * 32).coerceAtLeast(80)
        scope.launch {
            val (ok, _) = ShizukuManager.launchApp(
                component = componentName,
                displayId = -1,
                freeformMode = true,
                left = left,
                top = top,
                right = left + w,
                bottom = top + h
            )
            if (!ok) {
                EventLogManager.log(
                    "Freeform",
                    "Fallback launch for $label (check Shizuku)",
                    LogSeverity.WARN
                )
                openFullscreenFallback()
            }
        }
        isMinimized = true
        showMiniBubble(offsetIndex)
        onStateChanged()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createVirtualWindow(offsetIndex: Int) {
        val palette = OverlayThemeHelper.paletteFor(themeStyle)
        val winW = makeEven(
            (screenWidth * preset.widthRatio).toInt().coerceIn(
                OverlayThemeHelper.dp(context, 260f),
                screenWidth - OverlayThemeHelper.dp(context, 20f)
            )
        )
        val winH = makeEven(
            (screenHeight * preset.heightRatio).toInt().coerceIn(
                OverlayThemeHelper.dp(context, 320f),
                screenHeight - OverlayThemeHelper.dp(context, 120f)
            )
        )
        val titleHeight = OverlayThemeHelper.dp(context, 44f)
        val cornerRadiusPx = OverlayThemeHelper.dpf(context, 20f)

        displayWidth = winW
        displayHeight = makeEven(winH - titleHeight - 1)
        displayDpi = computeDisplayDpi(displayWidth)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = OverlayThemeHelper.roundedRect(
                fillColor = palette.glassBg,
                radiusPx = cornerRadiusPx,
                strokeColor = palette.glassBorder,
                strokeWidthPx = OverlayThemeHelper.dp(context, 1.5f)
            )
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                }
            }
            clipToOutline = true
            elevation = OverlayThemeHelper.dpf(context, 18f)
        }

        // Top titanium glass titlebar
        val titleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                OverlayThemeHelper.dp(context, 12f),
                0,
                OverlayThemeHelper.dp(context, 6f),
                0
            )
            setBackgroundColor(palette.titleBarBg)
        }

        val iconView = ImageView(context).apply {
            if (iconBitmap != null) setImageBitmap(iconBitmap)
            else setImageResource(R.drawable.ic_stat_floatdock)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = label
        }
        val iconSize = OverlayThemeHelper.dp(context, 22f)
        titleBar.addView(iconView, LinearLayout.LayoutParams(iconSize, iconSize).apply {
            marginEnd = OverlayThemeHelper.dp(context, 8f)
        })

        val titleText = TextView(context).apply {
            text = label
            setTextColor(palette.textPrimary)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleBar.addView(titleText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // Real vector icon chrome controls
        titleBar.addView(
            createChromeIconButton(
                resId = R.drawable.ic_ov_back,
                tintColor = palette.textSecondary,
                bgColor = palette.accentSoft,
                cd = "Back"
            ) {
                val id = virtualDisplayId
                if (id > 0) ShizukuManager.injectKeyEventAsync(id, KeyEvent.KEYCODE_BACK)
            }
        )

        val pinPair = createChromeIconButtonPair(
            resId = R.drawable.ic_ov_pin,
            tintColor = palette.textSecondary,
            bgColor = palette.accentSoft,
            cd = "Pin window"
        ) {
            togglePin()
        }
        pinBtnIcon = pinPair.second
        titleBar.addView(pinPair.first)

        val opacityPair = createChromeIconButtonPair(
            resId = R.drawable.ic_ov_opacity,
            tintColor = palette.textSecondary,
            bgColor = palette.accentSoft,
            cd = "Cycle window opacity"
        ) {
            cycleOpacity()
        }
        opacityBtnIcon = opacityPair.second
        titleBar.addView(opacityPair.first)

        titleBar.addView(
            createChromeIconButton(
                resId = R.drawable.ic_ov_expand,
                tintColor = palette.textSecondary,
                bgColor = palette.accentSoft,
                cd = "Expand fullscreen"
            ) {
                openFullscreenFallback()
            }
        )
        titleBar.addView(
            createChromeIconButton(
                resId = R.drawable.ic_ov_minimize,
                tintColor = palette.accent,
                bgColor = palette.accentSoft,
                cd = "Minimize to icon"
            ) {
                minimize()
            }
        )
        titleBar.addView(
            createChromeIconButton(
                resId = R.drawable.ic_ov_close,
                tintColor = palette.danger,
                bgColor = Color.parseColor("#2EF87171"),
                cd = "Close window"
            ) {
                close()
            }
        )

        root.addView(titleBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, titleHeight))

        // Metallic hairline divider
        root.addView(
            View(context).apply { setBackgroundColor(Color.parseColor("#26FFFFFF")) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
        )

        // Content container hosting direct hardware SurfaceView
        val contentFrame = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#FF040405"))
        }

        val sv = SurfaceView(context).apply {
            holder.setFormat(PixelFormat.OPAQUE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val bottomRadius = cornerRadiusPx
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, -bottomRadius.toInt(), view.width, view.height, bottomRadius)
                    }
                }
                clipToOutline = true
            }
        }
        surfaceView = sv
        contentFrame.addView(
            sv,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val hintPill = TextView(context).apply {
            text = if (ShizukuManager.state.value.isReady) {
                "Starting $label..."
            } else {
                "Connect Shizuku to run live window"
            }
            setTextColor(palette.textSecondary)
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(
                OverlayThemeHelper.dp(context, 14f),
                OverlayThemeHelper.dp(context, 8f),
                OverlayThemeHelper.dp(context, 14f),
                OverlayThemeHelper.dp(context, 8f)
            )
            background = OverlayThemeHelper.roundedRect(
                fillColor = palette.glassBgElevated,
                radiusPx = OverlayThemeHelper.dpf(context, 16f),
                strokeColor = palette.glassBorder,
                strokeWidthPx = 1
            )
        }
        hintPillRef = hintPill
        contentFrame.addView(
            hintPill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        // Sleek bottom-right diagonal resize corner grip
        val resizeHandle = FrameLayout(context).apply {
            contentDescription = context.getString(R.string.cd_resize_window)
            val badgeBg = FrameLayout(context).apply {
                background = OverlayThemeHelper.roundedRect(
                    fillColor = Color.parseColor("#880D0E12"),
                    radiusPx = OverlayThemeHelper.dpf(context, 10f),
                    strokeColor = Color.parseColor("#44FFFFFF"),
                    strokeWidthPx = 1
                )
                val gripIcon = ImageView(context).apply {
                    setImageResource(R.drawable.ic_ov_resize)
                    setColorFilter(palette.accent)
                    val p = OverlayThemeHelper.dp(context, 4f)
                    setPadding(p, p, p, p)
                }
                addView(
                    gripIcon,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
            }
            val badgeSz = OverlayThemeHelper.dp(context, 22f)
            addView(
                badgeBg,
                FrameLayout.LayoutParams(badgeSz, badgeSz, Gravity.BOTTOM or Gravity.END).apply {
                    setMargins(0, 0, OverlayThemeHelper.dp(context, 4f), OverlayThemeHelper.dp(context, 4f))
                }
            )
        }
        val handleSize = OverlayThemeHelper.dp(context, 44f)
        contentFrame.addView(
            resizeHandle,
            FrameLayout.LayoutParams(handleSize, handleSize, Gravity.BOTTOM or Gravity.END)
        )

        root.addView(contentFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        sv.setOnTouchListener { view, event ->
            val id = virtualDisplayId
            if (id <= 0 || view.width <= 0 || view.height <= 0) return@setOnTouchListener false

            // Scale every pointer (and its history) from SurfaceView coordinates into the
            // VirtualDisplay coordinate space. This preserves pinch, rotate, and multi-finger input.
            val mappedEvent = MotionEvent.obtain(event)
            val transform = Matrix().apply {
                setScale(
                    displayWidth.toFloat() / view.width.toFloat(),
                    displayHeight.toFloat() / view.height.toFloat()
                )
            }
            mappedEvent.transform(transform)
            ShizukuManager.injectMotionEventAsync(id, mappedEvent)
            mappedEvent.recycle()
            true
        }

        sv.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                surfaceHolderRef = holder
                if (isDestroyed || isMinimized) return
                holder.setFixedSize(displayWidth, displayHeight)
                if (virtualDisplay != null && holder.surface.isValid) {
                    runCatching { virtualDisplay?.surface = holder.surface }
                    hintPill.visibility = View.GONE
                }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                surfaceHolderRef = holder
                if (isDestroyed || isMinimized || isResizing) return
                if (width < 200 || height < 200) return

                val evenW = makeEven(width)
                val evenH = makeEven(height)

                if (virtualDisplay == null) {
                    displayWidth = evenW
                    displayHeight = evenH
                    displayDpi = computeDisplayDpi(evenW)
                    holder.setFixedSize(displayWidth, displayHeight)
                    if (holder.surface.isValid) {
                        setupVirtualDisplay(holder.surface, hintPill)
                    }
                } else {
                    if (holder.surface.isValid) {
                        runCatching { virtualDisplay?.surface = holder.surface }
                        releaseOffscreenReader()
                    }
                    if (evenW != displayWidth || evenH != displayHeight) {
                        displayWidth = evenW
                        displayHeight = evenH
                        displayDpi = computeDisplayDpi(evenW)
                        holder.setFixedSize(displayWidth, displayHeight)
                        runCatching {
                            virtualDisplay?.resize(displayWidth, displayHeight, displayDpi)
                        }
                        refitTaskToDisplay()
                    }
                    hintPill.visibility = View.GONE
                }
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                surfaceHolderRef = null
                if (!isDestroyed && keepSurfaceAlive && virtualDisplay != null) {
                    attachOffscreenSurface()
                }
            }
        })

        val params = WindowManager.LayoutParams(
            winW,
            winH,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 0f
            x = ((screenWidth - winW) / 2 + offsetIndex * 22).coerceIn(8, (screenWidth - winW - 8).coerceAtLeast(8))
            y = ((screenHeight - winH) / 2 + offsetIndex * 26).coerceIn(96, (screenHeight - winH - 96).coerceAtLeast(96))
        }

        attachDragMove(titleBar, params, root)
        attachResizeDrag(resizeHandle, params, root, titleHeight)

        windowView = root
        windowParams = params

        runCatching {
            windowManager.addView(root, params)
            animateWindowAlpha(0f, windowOpacity, 220L)
        }.onFailure {
            EventLogManager.log("Window", "Failed to add overlay window: ${it.message}", LogSeverity.ERROR)
            close()
            return
        }

        EventLogManager.log("Window", "Opened floating window for $label", LogSeverity.INFO)
        onStateChanged()
    }

    private fun animateWindowAlpha(from: Float, to: Float, durationMs: Long, onEnd: (() -> Unit)? = null) {
        val view = windowView ?: return
        val params = windowParams ?: return
        alphaAnimator?.cancel()
        alphaAnimator = ValueAnimator.ofFloat(from, to).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                if (isDestroyed || windowView == null) return@addUpdateListener
                params.alpha = (it.animatedValue as Float).coerceIn(0f, 1f)
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            if (onEnd != null) {
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: android.animation.Animator) {
                        cancelled = true
                    }
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (!cancelled && !isDestroyed) onEnd()
                    }
                })
            }
            start()
        }
    }

    private fun togglePin() {
        isPinned = !isPinned
        val palette = OverlayThemeHelper.paletteFor(themeStyle)
        pinBtnIcon?.setColorFilter(if (isPinned) palette.success else palette.textSecondary)
        EventLogManager.log(
            "Window",
            if (isPinned) "Pinned $label position" else "Unpinned $label position",
            LogSeverity.INFO
        )
        onStateChanged()
    }

    private fun cycleOpacity() {
        val previous = windowOpacity
        windowOpacity = when {
            windowOpacity > 0.85f -> 0.72f
            windowOpacity > 0.55f -> 0.48f
            else -> 1.0f
        }
        animateWindowAlpha(previous, windowOpacity, 180L)
        val palette = OverlayThemeHelper.paletteFor(themeStyle)
        opacityBtnIcon?.setColorFilter(if (windowOpacity < 0.99f) palette.warn else palette.textSecondary)
        onStateChanged()
    }

    private fun setupVirtualDisplay(targetSurface: Surface, hintPill: TextView) {
        val displayManager = context.getSystemService(DisplayManager::class.java) ?: return
        // PUBLIC + OWN_CONTENT_ONLY only (avoid PRESENTATION which causes OEM letterboxing/shrinking)
        val flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY

        val vd = runCatching {
            displayManager.createVirtualDisplay(
                "FloatDock-$packageName-$sessionId",
                displayWidth,
                displayHeight,
                displayDpi,
                targetSurface,
                flags
            )
        }.onFailure { err ->
            EventLogManager.log("Display", "VirtualDisplay error: ${err.message}", LogSeverity.ERROR)
        }.getOrNull()

        if (vd == null) {
            hintPill.text = "Virtual display unavailable — try Native Freeform"
            return
        }
        virtualDisplay = vd
        onStateChanged()

        if (!hasLaunched) {
            hasLaunched = true
            val vdId = vd.display.displayId
            scope.launch {
                val (ok, msg) = ShizukuManager.launchApp(
                    component = componentName,
                    displayId = vdId,
                    freeformMode = false,
                    left = 0,
                    top = 0,
                    right = displayWidth,
                    bottom = displayHeight
                )
                if (!ok) {
                    hintPill.text = "Need Shizuku: $msg"
                } else {
                    delay(550)
                    refitTaskToDisplay()
                    delay(550)
                    if (hintPill.visibility == View.VISIBLE) {
                        hintPill.animate().alpha(0f).setDuration(220).withEndAction {
                            hintPill.visibility = View.GONE
                        }.start()
                    }
                }
            }
        }
    }

    private fun refitTaskToDisplay() {
        val vdId = virtualDisplayId
        if (vdId <= 0 || !ShizukuManager.state.value.isReady) return
        val w = displayWidth
        val h = displayHeight
        val pkg = packageName
        scope.launch {
            ShizukuManager.execDiagnostic(
                "TASK=\$(dumpsys activity recents | grep -m1 '$pkg' | sed -n 's/.*id=\\([0-9]*\\).*/\\1/p'); " +
                    "if [ -n \"\$TASK\" ]; then " +
                    "am task set-windowing-mode \$TASK 1 2>/dev/null || true; " +
                    "am task resize \$TASK 0 0 $w $h 2>/dev/null || true; " +
                    "fi"
            )
        }
    }

    private fun attachOffscreenSurface() {
        val vd = virtualDisplay ?: return
        if (!keepSurfaceAlive || isDestroyed) return
        val targetW = displayWidth.coerceAtLeast(320)
        val targetH = displayHeight.coerceAtLeast(420)
        if (offscreenReader == null || offscreenReaderW != targetW || offscreenReaderH != targetH) {
            releaseOffscreenReader()
            val thread = HandlerThread("FloatDockDrain-$sessionId").apply { start() }
            val handler = Handler(thread.looper)
            val reader = ImageReader.newInstance(targetW, targetH, PixelFormat.RGBA_8888, 2).apply {
                setOnImageAvailableListener({ r ->
                    // Drain every frame immediately so the BufferQueue never blocks when minimized or screen-off.
                    runCatching { r.acquireLatestImage()?.close() }
                }, handler)
            }
            offscreenThread = thread
            offscreenHandler = handler
            offscreenReader = reader
            offscreenReaderW = targetW
            offscreenReaderH = targetH
        }
        val drainSurface = offscreenReader?.surface ?: return
        if (drainSurface.isValid) {
            runCatching { vd.surface = drainSurface }
        }
    }

    private fun releaseOffscreenReader() {
        runCatching { offscreenReader?.close() }
        offscreenReader = null
        offscreenReaderW = 0
        offscreenReaderH = 0
        offscreenHandler = null
        runCatching { offscreenThread?.quitSafely() }
        offscreenThread = null
    }

    fun ensureBackgroundSurfaceAlive() {
        if (isDestroyed) return
        if (keepSurfaceAlive && virtualDisplay != null) {
            attachOffscreenSurface()
        }
    }

    fun onScreenOff() {
        if (isDestroyed) return
        // Swap BOTH open and minimized virtual displays onto the frame-draining offscreen surface
        // so Android doesn't stall/pause the app when the physical display powers down.
        if (keepSurfaceAlive && virtualDisplay != null) {
            attachOffscreenSurface()
        }
    }

    fun onScreenOn() {
        if (isDestroyed || isMinimized) return
        surfaceHolderRef?.let { holder ->
            if (holder.surface.isValid && virtualDisplay != null) {
                holder.setFixedSize(displayWidth, displayHeight)
                runCatching {
                    virtualDisplay?.surface = holder.surface
                    virtualDisplay?.resize(displayWidth, displayHeight, displayDpi)
                }
                releaseOffscreenReader()
                hintPillRef?.visibility = View.GONE
                refitTaskToDisplay()
            }
        }
    }

    fun minimize() {
        if (isMinimized || isDestroyed) return
        isMinimized = true

        // Keep VirtualDisplay alive on offscreen surface before hiding SurfaceView
        if (virtualDisplay != null && keepSurfaceAlive) {
            attachOffscreenSurface()
        }

        animateWindowAlpha(windowOpacity, 0f, 160L) {
            windowView?.visibility = View.GONE
        }

        showMiniBubble(0)
        EventLogManager.log(
            "Background",
            "Minimized $label to icon bubble (running in background)",
            LogSeverity.SUCCESS
        )
        onStateChanged()
    }

    fun restore() {
        if (isDestroyed) return
        if (mode == LaunchMode.NATIVE_FREEFORM) {
            scope.launch {
                val (ok, _) = ShizukuManager.launchApp(
                    component = componentName,
                    displayId = -1,
                    freeformMode = true
                )
                if (!ok) openFullscreenFallback()
            }
            EventLogManager.log("Freeform", "Restored freeform app $label", LogSeverity.INFO)
            return
        }

        isMinimized = false
        removeMiniBubble()

        windowView?.visibility = View.VISIBLE
        surfaceHolderRef?.let { holder ->
            holder.setFixedSize(displayWidth, displayHeight)
            if (holder.surface.isValid && virtualDisplay != null) {
                runCatching {
                    virtualDisplay?.surface = holder.surface
                    virtualDisplay?.resize(displayWidth, displayHeight, displayDpi)
                }
                releaseOffscreenReader()
                hintPillRef?.visibility = View.GONE
            }
        }
        animateWindowAlpha(0f, windowOpacity, 200L)
        refitTaskToDisplay()
        EventLogManager.log("Window", "Restored $label from background bubble", LogSeverity.INFO)
        onStateChanged()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showMiniBubble(offsetIndex: Int) {
        if (miniBubbleView != null) return
        val palette = OverlayThemeHelper.paletteFor(themeStyle)
        val bubbleSize = OverlayThemeHelper.dp(context, 54f)
        val totalSize = OverlayThemeHelper.dp(context, 66f)

        val container = FrameLayout(context).apply {
            contentDescription = "$label minimized floating bubble"
        }

        val circleWrap = FrameLayout(context).apply {
            background = OverlayThemeHelper.circle(
                fillColor = palette.glassBgElevated,
                strokeColor = palette.accent,
                strokeWidthPx = OverlayThemeHelper.dp(context, 1.8f)
            )
            elevation = OverlayThemeHelper.dpf(context, 12f)
            clipToOutline = true
        }
        val iconView = ImageView(context).apply {
            if (iconBitmap != null) setImageBitmap(iconBitmap)
            else setImageResource(R.drawable.ic_stat_floatdock)
            scaleType = ImageView.ScaleType.FIT_CENTER
            val pad = OverlayThemeHelper.dp(context, 8f)
            setPadding(pad, pad, pad, pad)
        }
        circleWrap.addView(iconView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        container.addView(
            circleWrap,
            FrameLayout.LayoutParams(bubbleSize, bubbleSize, Gravity.CENTER)
        )

        // Emerald live-background indicator dot
        val liveDot = View(context).apply {
            background = OverlayThemeHelper.circle(
                fillColor = palette.success,
                strokeColor = Color.parseColor("#FF050507"),
                strokeWidthPx = OverlayThemeHelper.dp(context, 1.5f)
            )
        }
        val dotSize = OverlayThemeHelper.dp(context, 13f)
        container.addView(
            liveDot,
            FrameLayout.LayoutParams(dotSize, dotSize, Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, OverlayThemeHelper.dp(context, 5f), OverlayThemeHelper.dp(context, 5f))
            }
        )

        // Real vector close badge
        val closeWrap = FrameLayout(context).apply {
            background = OverlayThemeHelper.circle(
                fillColor = palette.danger,
                strokeColor = Color.parseColor("#FF050507"),
                strokeWidthPx = OverlayThemeHelper.dp(context, 1f)
            )
            setOnClickListener { close() }
        }
        val closeIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_ov_close)
            setColorFilter(Color.WHITE)
            val pad = OverlayThemeHelper.dp(context, 3.5f)
            setPadding(pad, pad, pad, pad)
        }
        closeWrap.addView(closeIcon, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val closeSize = OverlayThemeHelper.dp(context, 20f)
        container.addView(
            closeWrap,
            FrameLayout.LayoutParams(closeSize, closeSize, Gravity.TOP or Gravity.END).apply {
                setMargins(0, OverlayThemeHelper.dp(context, 2f), OverlayThemeHelper.dp(context, 2f), 0)
            }
        )

        val params = WindowManager.LayoutParams(
            totalSize,
            totalSize,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth - totalSize - OverlayThemeHelper.dp(context, 8f)
            y = OverlayThemeHelper.dp(context, 240f + offsetIndex * 74f)
                .coerceAtMost(screenHeight - totalSize - OverlayThemeHelper.dp(context, 100f))
        }

        var initialX = 0
        var initialY = 0
        var downX = 0f
        var downY = 0f
        var dragged = false
        circleWrap.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    dragged = false
                    circleWrap.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) dragged = true
                    params.x = (initialX + dx).coerceIn(0, screenWidth - totalSize)
                    params.y = (initialY + dy).coerceIn(48, screenHeight - totalSize - 48)
                    runCatching { windowManager.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    circleWrap.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                    if (!dragged && event.actionMasked == MotionEvent.ACTION_UP) {
                        restore()
                    } else {
                        snapBubbleToEdge(container, params, totalSize)
                    }
                    true
                }
                else -> false
            }
        }

        miniBubbleView = container
        miniBubbleParams = params
        runCatching {
            windowManager.addView(container, params)
            container.scaleX = 0.2f
            container.scaleY = 0.2f
            container.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240)
                .setInterpolator(OvershootInterpolator(1.25f))
                .start()
        }
    }

    private fun snapBubbleToEdge(view: View, params: WindowManager.LayoutParams, size: Int) {
        val margin = OverlayThemeHelper.dp(context, 6f)
        val targetX = if (params.x + size / 2 < screenWidth / 2) margin else screenWidth - size - margin
        ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 240
            interpolator = OvershootInterpolator(0.75f)
            addUpdateListener {
                params.x = it.animatedValue as Int
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            start()
        }
    }

    private fun removeMiniBubble() {
        miniBubbleView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        miniBubbleView = null
        miniBubbleParams = null
    }

    private fun createChromeIconButton(
        @DrawableRes resId: Int,
        tintColor: Int,
        bgColor: Int,
        cd: String,
        onClick: () -> Unit
    ): FrameLayout = createChromeIconButtonPair(resId, tintColor, bgColor, cd, onClick).first

    private fun createChromeIconButtonPair(
        @DrawableRes resId: Int,
        tintColor: Int,
        bgColor: Int,
        cd: String,
        onClick: () -> Unit
    ): Pair<FrameLayout, ImageView> {
        val size = OverlayThemeHelper.dp(context, 28f)
        val iconPad = OverlayThemeHelper.dp(context, 6f)
        val wrap = FrameLayout(context).apply {
            contentDescription = cd
            background = OverlayThemeHelper.circle(bgColor)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginStart = OverlayThemeHelper.dp(context, 4f)
            }
            setOnClickListener { onClick() }
        }
        val iv = ImageView(context).apply {
            setImageResource(resId)
            setColorFilter(tintColor)
            setPadding(iconPad, iconPad, iconPad, iconPad)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        wrap.addView(iv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        return wrap to iv
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragMove(handle: View, params: WindowManager.LayoutParams, root: View) {
        var initialX = 0
        var initialY = 0
        var downX = 0f
        var downY = 0f
        var moved = false
        handle.setOnTouchListener { _, event ->
            if (isPinned) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) moved = true
                    params.x = (initialX + dx).coerceIn(-params.width / 3, screenWidth - params.width / 3)
                    params.y = (initialY + dy).coerceIn(0, screenHeight - OverlayThemeHelper.dp(context, 60f))
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val now = SystemClock.uptimeMillis()
                        if (now - lastTitleTapMs < 320L) {
                            refitTaskToDisplay()
                            EventLogManager.log("Window", "Re-fitted $label to window", LogSeverity.INFO)
                        }
                        lastTitleTapMs = now
                    }
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachResizeDrag(
        handle: View,
        params: WindowManager.LayoutParams,
        root: View,
        titleHeight: Int
    ) {
        var startW = 0
        var startH = 0
        var downX = 0f
        var downY = 0f
        val minW = OverlayThemeHelper.dp(context, 220f)
        val minH = OverlayThemeHelper.dp(context, 260f)
        handle.setOnTouchListener { _, event ->
            if (isPinned) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isResizing = true
                    startW = params.width
                    startH = params.height
                    downX = event.rawX
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.width = makeEven((startW + (event.rawX - downX).toInt()).coerceIn(minW, screenWidth))
                    params.height = makeEven((startH + (event.rawY - downY).toInt()).coerceIn(minH, screenHeight - 80))
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isResizing = false
                    displayWidth = makeEven(params.width)
                    displayHeight = makeEven(params.height - titleHeight - 1)
                    displayDpi = computeDisplayDpi(displayWidth)
                    surfaceHolderRef?.setFixedSize(displayWidth, displayHeight)
                    runCatching { virtualDisplay?.resize(displayWidth, displayHeight, displayDpi) }
                    refitTaskToDisplay()
                    true
                }
                else -> false
            }
        }
    }

    private fun openFullscreenFallback() {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
        minimize()
    }

    fun close() {
        if (isDestroyed) return
        isDestroyed = true
        alphaAnimator?.cancel()
        alphaAnimator = null
        removeMiniBubble()
        windowView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        windowView = null
        windowParams = null
        surfaceView = null
        surfaceHolderRef = null
        hintPillRef = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        releaseOffscreenReader()
        EventLogManager.log("Window", "Closed $label", LogSeverity.INFO)
        onClosed(this)
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
}
