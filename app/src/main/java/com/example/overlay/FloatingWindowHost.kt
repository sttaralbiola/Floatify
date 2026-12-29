package com.example.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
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
 * Hosts a single floating app window with real vector chrome controls:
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
    private var textureView: TextureView? = null
    private var offscreenTexture: SurfaceTexture? = null
    private var offscreenSurface: Surface? = null
    private var liveSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null

    private var miniBubbleView: View? = null
    private var miniBubbleParams: WindowManager.LayoutParams? = null
    private var pinBtnIcon: ImageView? = null
    private var opacityBtnIcon: ImageView? = null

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
    private var touchDownTime = 0L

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
        val winW = (screenWidth * preset.widthRatio).toInt().coerceIn(
            OverlayThemeHelper.dp(context, 250f),
            screenWidth - OverlayThemeHelper.dp(context, 20f)
        )
        val winH = (screenHeight * preset.heightRatio).toInt().coerceIn(
            OverlayThemeHelper.dp(context, 290f),
            screenHeight - OverlayThemeHelper.dp(context, 110f)
        )
        val titleHeight = OverlayThemeHelper.dp(context, 44f)

        displayWidth = winW.coerceAtLeast(360)
        displayHeight = (winH - titleHeight).coerceAtLeast(420)
        displayDpi = (context.resources.displayMetrics.densityDpi * 0.65f).toInt().coerceIn(160, 320)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            alpha = windowOpacity
            background = OverlayThemeHelper.roundedRect(
                fillColor = palette.glassBg,
                radiusPx = OverlayThemeHelper.dpf(context, 22f),
                strokeColor = palette.glassBorder,
                strokeWidthPx = OverlayThemeHelper.dp(context, 1.5f)
            )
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
            background = OverlayThemeHelper.roundedRect(
                fillColor = palette.titleBarBg,
                radiusPx = OverlayThemeHelper.dpf(context, 20f)
            )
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

        // Content container
        val contentFrame = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#FF040405"))
        }

        val tv = TextureView(context).apply {
            isOpaque = false
        }
        textureView = tv
        contentFrame.addView(
            tv,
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
        contentFrame.addView(
            hintPill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        // Bottom-right resize grip
        val resizeHandle = FrameLayout(context).apply {
            contentDescription = context.getString(R.string.cd_resize_window)
            val gripDot = View(context).apply {
                background = OverlayThemeHelper.circle(palette.accent)
            }
            addView(
                gripDot,
                FrameLayout.LayoutParams(
                    OverlayThemeHelper.dp(context, 9f),
                    OverlayThemeHelper.dp(context, 9f),
                    Gravity.BOTTOM or Gravity.END
                ).apply {
                    setMargins(0, 0, OverlayThemeHelper.dp(context, 7f), OverlayThemeHelper.dp(context, 7f))
                }
            )
        }
        val handleSize = OverlayThemeHelper.dp(context, 36f)
        contentFrame.addView(
            resizeHandle,
            FrameLayout.LayoutParams(handleSize, handleSize, Gravity.BOTTOM or Gravity.END)
        )

        root.addView(contentFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        tv.setOnTouchListener { view, event ->
            val id = virtualDisplayId
            if (id <= 0 || view.width <= 0 || view.height <= 0) return@setOnTouchListener false
            val vx = (event.x / view.width) * displayWidth
            val vy = (event.y / view.height) * displayHeight
            val now = SystemClock.uptimeMillis()
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                touchDownTime = now
            }
            ShizukuManager.injectMotionEventAsync(
                displayId = id,
                action = event.actionMasked,
                x = vx,
                y = vy,
                downTime = if (touchDownTime > 0L) touchDownTime else now,
                eventTime = now
            )
            true
        }

        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                if (isDestroyed) return
                liveSurface?.release()
                liveSurface = Surface(surface)
                if (virtualDisplay == null) {
                    setupVirtualDisplay(liveSurface!!, hintPill)
                } else {
                    virtualDisplay?.surface = liveSurface
                    hintPill.visibility = View.GONE
                }
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                if (width > 120 && height > 120) {
                    displayWidth = width
                    displayHeight = height
                    runCatching {
                        virtualDisplay?.resize(displayWidth, displayHeight, displayDpi)
                    }
                }
            }

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                if (!isDestroyed && keepSurfaceAlive && virtualDisplay != null) {
                    attachOffscreenSurface()
                }
                liveSurface?.release()
                liveSurface = null
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                if (hintPill.visibility == View.VISIBLE) {
                    hintPill.animate().alpha(0f).setDuration(220).withEndAction {
                        hintPill.visibility = View.GONE
                    }.start()
                }
            }
        }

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
            x = ((screenWidth - winW) / 2 + offsetIndex * 22).coerceAtLeast(16)
            y = ((screenHeight - winH) / 2 + offsetIndex * 26).coerceAtLeast(100)
        }

        attachDragMove(titleBar, params, root)
        attachResizeDrag(resizeHandle, params, root, titleHeight)

        windowView = root
        windowParams = params

        runCatching {
            windowManager.addView(root, params)
            root.scaleX = 0.84f
            root.scaleY = 0.84f
            root.alpha = 0f
            root.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(windowOpacity)
                .setDuration(240)
                .setInterpolator(OvershootInterpolator(1.08f))
                .start()
        }.onFailure {
            EventLogManager.log("Window", "Failed to add overlay window: ${it.message}", LogSeverity.ERROR)
            close()
            return
        }

        EventLogManager.log("Window", "Opened floating window for $label", LogSeverity.INFO)
        onStateChanged()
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
        windowOpacity = when {
            windowOpacity > 0.85f -> 0.72f
            windowOpacity > 0.55f -> 0.48f
            else -> 1.0f
        }
        windowView?.animate()?.alpha(windowOpacity)?.setDuration(180)?.start()
        val palette = OverlayThemeHelper.paletteFor(themeStyle)
        opacityBtnIcon?.setColorFilter(if (windowOpacity < 0.99f) palette.warn else palette.textSecondary)
        onStateChanged()
    }

    private fun setupVirtualDisplay(targetSurface: Surface, hintPill: TextView) {
        val displayManager = context.getSystemService(DisplayManager::class.java) ?: return
        val flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION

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
                    freeformMode = false
                )
                if (!ok) {
                    hintPill.text = "Need Shizuku: $msg"
                } else {
                    delay(1400)
                    if (hintPill.visibility == View.VISIBLE) {
                        hintPill.animate().alpha(0f).setDuration(240).withEndAction {
                            hintPill.visibility = View.GONE
                        }.start()
                    }
                }
            }
        }
    }

    private fun attachOffscreenSurface() {
        val vd = virtualDisplay ?: return
        if (!keepSurfaceAlive) return
        if (offscreenTexture == null) {
            offscreenTexture = SurfaceTexture(0).apply {
                setDefaultBufferSize(displayWidth.coerceAtLeast(320), displayHeight.coerceAtLeast(420))
            }
            offscreenSurface = Surface(offscreenTexture)
        }
        runCatching { vd.surface = offscreenSurface }
    }

    fun ensureBackgroundSurfaceAlive() {
        if (isDestroyed) return
        if (isMinimized && keepSurfaceAlive && virtualDisplay != null) {
            attachOffscreenSurface()
        }
    }

    fun minimize() {
        if (isMinimized || isDestroyed) return
        isMinimized = true

        if (virtualDisplay != null && keepSurfaceAlive) {
            attachOffscreenSurface()
        }

        windowView?.let { v ->
            v.animate()
                .scaleX(0.4f)
                .scaleY(0.4f)
                .alpha(0f)
                .setDuration(180)
                .withEndAction {
                    v.visibility = View.GONE
                    v.scaleX = 1f
                    v.scaleY = 1f
                    v.alpha = windowOpacity
                }
                .start()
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

        windowView?.let { v ->
            v.visibility = View.VISIBLE
            v.scaleX = 0.72f
            v.scaleY = 0.72f
            v.alpha = 0f
            v.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(windowOpacity)
                .setDuration(220)
                .setInterpolator(OvershootInterpolator(1.06f))
                .start()
        }

        val st = textureView?.surfaceTexture
        if (st != null && virtualDisplay != null) {
            liveSurface?.release()
            liveSurface = Surface(st)
            runCatching { virtualDisplay?.surface = liveSurface }
        }
        EventLogManager.log("Window", "Restored $label from background bubble", LogSeverity.INFO)
        onStateChanged()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showMiniBubble(offsetIndex: Int) {
        if (miniBubbleView != null) return
        val palette = OverlayThemeHelper.paletteFor(themeStyle)
        val bubbleSize = OverlayThemeHelper.dp(context, 54f)
        val totalSize = OverlayThemeHelper.dp(context, 64f)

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
                setMargins(0, 0, OverlayThemeHelper.dp(context, 4f), OverlayThemeHelper.dp(context, 4f))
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
        handle.setOnTouchListener { _, event ->
            if (isPinned) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (initialX + (event.rawX - downX).toInt())
                        .coerceIn(-params.width / 3, screenWidth - params.width / 3)
                    params.y = (initialY + (event.rawY - downY).toInt())
                        .coerceIn(0, screenHeight - OverlayThemeHelper.dp(context, 60f))
                    runCatching { windowManager.updateViewLayout(root, params) }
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
        val minH = OverlayThemeHelper.dp(context, 250f)
        handle.setOnTouchListener { _, event ->
            if (isPinned) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startW = params.width
                    startH = params.height
                    downX = event.rawX
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.width = (startW + (event.rawX - downX).toInt()).coerceIn(minW, screenWidth)
                    params.height = (startH + (event.rawY - downY).toInt()).coerceIn(minH, screenHeight - 80)
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    displayWidth = params.width.coerceAtLeast(320)
                    displayHeight = (params.height - titleHeight).coerceAtLeast(320)
                    runCatching { virtualDisplay?.resize(displayWidth, displayHeight, displayDpi) }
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
        removeMiniBubble()
        windowView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        windowView = null
        windowParams = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { liveSurface?.release() }
        liveSurface = null
        runCatching { offscreenSurface?.release() }
        offscreenSurface = null
        runCatching { offscreenTexture?.release() }
        offscreenTexture = null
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
