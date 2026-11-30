package ca.saboor.larpdot.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.DotAccessibilityService
import ca.saboor.larpdot.service.FullscreenStateTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ScreenStateTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Screen-space bounds for the invisible top-right full-shade swipe zone in the status bar. */
internal data class RightShadeSwipeBounds(
    val xPx: Int,
    val yPx: Int,
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * Places a generous touch strip along the top-right status bar, staying clear of the camera
 * cutout / island while catching both high bezel pulls and slightly lower right-thumb swipes.
 */
internal fun calculateRightShadeSwipeBounds(
    cutout: CutoutInfo,
    screenWidthPx: Int,
    statusBarHeightPx: Int,
    density: Float,
    islandRightEdgePx: Float = 0f,
): RightShadeSwipeBounds {
    val safeDensity = density.coerceAtLeast(0.5f)
    val safeScreenW = screenWidthPx.coerceAtLeast(0)
    val cutoutClearLeft = (cutout.centerX + cutout.radiusPx + 14f * safeDensity).roundToInt()
    val islandClearLeft = if (islandRightEdgePx > 0f) {
        (islandRightEdgePx + 10f * safeDensity).roundToInt()
    } else 0
    val rightZoneLeft = (safeScreenW * 0.58f).roundToInt()
    val leftPx = maxOf(rightZoneLeft, cutoutClearLeft, islandClearLeft).coerceIn(0, safeScreenW)
    val widthPx = (safeScreenW - leftPx).coerceAtLeast(0)
    val minStripWidthPx = (24f * safeDensity).roundToInt()
    if (widthPx < minStripWidthPx) {
        return RightShadeSwipeBounds(xPx = safeScreenW, yPx = 0, widthPx = 0, heightPx = 0)
    }
    val minHeightPx = (36f * safeDensity).roundToInt()
    val maxHeightPx = (52f * safeDensity).roundToInt()
    val extraBottomPx = (2f * safeDensity).roundToInt()
    val heightPx = (statusBarHeightPx + extraBottomPx).coerceIn(minHeightPx, maxHeightPx)
    return RightShadeSwipeBounds(
        xPx = leftPx,
        yPx = 0,
        widthPx = widthPx,
        heightPx = heightPx,
    )
}

/**
 * True when a finger movement in the top-right strip is a downward pull (forgiving of natural
 * inward-curved right-thumb swipes, fast flicks, and early SystemUI pointer pilfering).
 */
internal fun shouldTriggerRightShadeSwipe(
    dxPx: Float,
    dyPx: Float,
    density: Float,
    velocityYPxPerSec: Float = 0f,
    gestureEnded: Boolean = false,
    cancelled: Boolean = false,
): Boolean {
    val d = density.coerceAtLeast(0.5f)
    if (dyPx <= 0f) return false
    val absDx = abs(dxPx)
    if (cancelled) {
        // When SystemUI steals a top-edge downward swipe mid-gesture, promote it to full Quick Settings.
        return (dyPx >= 3f * d && dyPx > absDx * 0.65f) ||
            (dyPx >= 2f * d && velocityYPxPerSec >= 120f * d && dyPx >= absDx * 0.55f)
    }
    if (gestureEnded) {
        return (dyPx >= 6f * d && dyPx > absDx * 0.70f) ||
            (dyPx >= 3f * d && velocityYPxPerSec >= 140f * d && dyPx >= absDx * 0.60f)
    }
    return (dyPx >= 8f * d && dyPx > absDx * 0.75f) ||
        (dyPx >= 4f * d && velocityYPxPerSec >= 220f * d && dyPx > absDx * 0.65f)
}

/** True when a touch in the right-side swipe strip was a simple tap rather than a swipe/drag. */
internal fun isTapWithoutSwipe(
    dxPx: Float,
    dyPx: Float,
    durationMs: Long,
    density: Float,
): Boolean {
    val slopPx = 10f * density.coerceAtLeast(0.5f)
    return durationMs in 0L..350L && abs(dxPx) < slopPx && abs(dyPx) < slopPx
}

/**
 * Hosts a zero-draw transparent touch strip in the top-right status bar that opens
 * the full Quick Settings / notification shade in a single downward swipe.
 * Automatically detaches whenever disabled, locked, fullscreen, island-expanded, or shade-open.
 */
class QuickShadeSwipeController(
    private val context: Context,
    private val windowType: Int,
    private val isIslandExpandedFlow: StateFlow<Boolean>,
    private val islandRightEdgePxFlow: StateFlow<Float> = MutableStateFlow(0f),
) {
    private var windowManager: WindowManager? = null
    private var touchView: View? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var isWindowAttached = false
    private var isVisibleAllowed = false
    private var velocityTracker: VelocityTracker? = null

    private var controllerJob = SupervisorJob()
    private var controllerScope = CoroutineScope(Dispatchers.Main + controllerJob)
    private var cooldownJob: Job? = null
    private var tapPassthroughJob: Job? = null
    private val isCoolingDown = MutableStateFlow(false)

    fun show() {
        if (isVisibleAllowed) return
        isVisibleAllowed = true
        windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

        controllerJob.cancel()
        controllerJob = SupervisorJob()
        controllerScope = CoroutineScope(Dispatchers.Main + controllerJob)

        controllerScope.launch {
            val deviceReadyFlow = combine(
                ScreenStateTracker.isScreenOn,
                ScreenStateTracker.isDeviceLocked,
                FullscreenStateTracker.isFullscreenOrGame,
                DotAccessibilityService.isNotificationShadeOpenFlow,
            ) { screenOn, locked, fullscreen, shadeOpen ->
                screenOn && !locked && !fullscreen && !shadeOpen
            }
            combine(
                OverlayPreferences.rightSwipeFullShadeEnabledFlow,
                isIslandExpandedFlow,
                deviceReadyFlow,
                isCoolingDown,
                islandRightEdgePxFlow,
            ) { enabled, islandExpanded, deviceReady, coolingDown, islandRightPx ->
                val shouldAttach = enabled && !islandExpanded && deviceReady && !coolingDown
                shouldAttach to islandRightPx.roundToInt()
            }.distinctUntilChanged().collectLatest { (shouldAttach, _) ->
                if (shouldAttach) {
                    attachOrUpdateWindow()
                } else {
                    detachWindow()
                }
            }
        }
    }

    fun onConfigurationChanged(@Suppress("UNUSED_PARAMETER") newConfig: Configuration) {
        if (isWindowAttached) {
            attachOrUpdateWindow()
        }
    }

    fun hide() {
        if (!isVisibleAllowed) return
        isVisibleAllowed = false
        cooldownJob?.cancel()
        cooldownJob = null
        tapPassthroughJob?.cancel()
        tapPassthroughJob = null
        isCoolingDown.value = false
        controllerJob.cancel()
        detachWindow()
    }

    fun destroy() {
        hide()
    }

    private fun resetVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun addScreenSpaceSample(event: MotionEvent) {
        val tracker = velocityTracker ?: return
        val copy = MotionEvent.obtain(event)
        copy.setLocation(event.rawX, event.rawY)
        tracker.addMovement(copy)
        copy.recycle()
    }

    private fun setStripTouchable(touchable: Boolean) {
        val wm = windowManager ?: return
        val view = touchView ?: return
        val params = windowParams ?: return
        if (!isWindowAttached) return
        val nextFlags = if (touchable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (nextFlags != params.flags) {
            params.flags = nextFlags
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    private fun replayTapThroughStrip(x: Float, y: Float) {
        tapPassthroughJob?.cancel()
        tapPassthroughJob = controllerScope.launch {
            setStripTouchable(false)
            try {
                // Give WindowManager one frame to apply FLAG_NOT_TOUCHABLE before injecting the tap.
                delay(20L)
                val dispatched = DotAccessibilityService.dispatchTap(x, y)
                if (!dispatched) {
                    ca.saboor.larpdot.service.ProximityWakeController.injectTapIfReady(x, y)
                }
                delay(90L)
            } finally {
                setStripTouchable(true)
            }
        }
    }

    private fun startTriggerCooldown() {
        cooldownJob?.cancel()
        isCoolingDown.value = true
        cooldownJob = controllerScope.launch {
            delay(TRIGGER_COOLDOWN_MS)
            isCoolingDown.value = false
        }
    }

    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun statusBarHeightPx(wm: WindowManager, density: Float): Int {
        val metricsInset = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = wm.currentWindowMetrics.windowInsets
            maxOf(
                insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top,
                insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures()).top,
                insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout()).top,
            )
        } else 0
        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val dimenInset = if (resId > 0) context.resources.getDimensionPixelSize(resId) else 0
        val resolved = maxOf(metricsInset, dimenInset)
        return if (resolved > 0) resolved else (32f * density).roundToInt()
    }

    @SuppressLint("RtlHardcoded", "ClickableViewAccessibility")
    private fun attachOrUpdateWindow() {
        if (!isVisibleAllowed) return
        val wm = windowManager ?: return
        val cutout = CutoutDetector.detect(context)
        val dm = context.resources.displayMetrics
        val screenWidthPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.bounds.width()
        } else {
            dm.widthPixels
        }
        val bounds = calculateRightShadeSwipeBounds(
            cutout = cutout,
            screenWidthPx = screenWidthPx,
            statusBarHeightPx = statusBarHeightPx(wm, dm.density),
            density = dm.density,
            islandRightEdgePx = islandRightEdgePxFlow.value,
        )
        if (bounds.widthPx <= 0 || bounds.heightPx <= 0) {
            detachWindow()
            return
        }

        val params = WindowManager.LayoutParams(
            bounds.widthPx,
            bounds.heightPx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = bounds.xPx
            y = bounds.yPx
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
                fitInsetsSides = 0
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val existing = touchView
        if (existing != null && isWindowAttached) {
            val prev = windowParams
            if (prev == null || prev.x != params.x || prev.y != params.y ||
                prev.width != params.width || prev.height != params.height
            ) {
                windowParams = params
                runCatching { wm.updateViewLayout(existing, params) }
            }
            return
        }

        val density = dm.density
        var downX = 0f
        var downY = 0f
        var downTimeMs = 0L
        var lastX = 0f
        var lastY = 0f
        var triggered = false

        fun fireQuickSettings(v: View) {
            triggered = true
            if (OverlayPreferences.hapticsEnabledFlow.value) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            DotAccessibilityService.openQuickSettings(context)
            startTriggerCooldown()
        }

        val view = View(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        downTimeMs = event.eventTime
                        lastX = event.rawX
                        lastY = event.rawY
                        triggered = false
                        resetVelocityTracker()
                        @Suppress("Recycle")
                        velocityTracker = VelocityTracker.obtain()
                        addScreenSpaceSample(event)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lastX = event.rawX
                        lastY = event.rawY
                        addScreenSpaceSample(event)
                        if (!triggered) {
                            velocityTracker?.computeCurrentVelocity(1000)
                            val vy = velocityTracker?.yVelocity ?: 0f
                            if (shouldTriggerRightShadeSwipe(
                                    dxPx = lastX - downX,
                                    dyPx = lastY - downY,
                                    density = density,
                                    velocityYPxPerSec = vy,
                                )
                            ) {
                                fireQuickSettings(v)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                        if (!cancelled) {
                            lastX = event.rawX
                            lastY = event.rawY
                            addScreenSpaceSample(event)
                        }
                        velocityTracker?.computeCurrentVelocity(1000)
                        val vy = velocityTracker?.yVelocity ?: 0f
                        resetVelocityTracker()
                        val dx = lastX - downX
                        val dy = lastY - downY
                        if (!triggered && shouldTriggerRightShadeSwipe(
                                dxPx = dx,
                                dyPx = dy,
                                density = density,
                                velocityYPxPerSec = vy,
                                gestureEnded = !cancelled,
                                cancelled = cancelled,
                            )
                        ) {
                            fireQuickSettings(v)
                        } else if (!triggered && !cancelled && isTapWithoutSwipe(
                                dxPx = dx,
                                dyPx = dy,
                                durationMs = event.eventTime - downTimeMs,
                                density = density,
                            )
                        ) {
                            replayTapThroughStrip(downX, downY)
                        }
                        triggered = false
                        true
                    }
                    else -> false
                }
            }
        }
        try {
            wm.addView(view, params)
            touchView = view
            windowParams = params
            isWindowAttached = true
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun detachWindow() {
        resetVelocityTracker()
        val view = touchView
        touchView = null
        windowParams = null
        if (view != null && isWindowAttached) {
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        isWindowAttached = false
    }

    companion object {
        private const val TRIGGER_COOLDOWN_MS = 900L
    }
}
