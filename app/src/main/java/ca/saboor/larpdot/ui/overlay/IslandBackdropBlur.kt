package ca.saboor.larpdot.ui.overlay

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.spatial.RelativeLayoutBounds
import androidx.compose.ui.unit.IntRect
import ca.saboor.larpdot.R
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.BackdropBlurMode
import ca.saboor.larpdot.service.SystemEventManager
import java.util.function.Consumer
import kotlin.math.roundToInt

internal class BackdropBlurRegion(val name: String) {
    companion object {
        val EXPANDED = BackdropBlurRegion("EXPANDED")
        val UP_NEXT = BackdropBlurRegion("UP_NEXT")
    }
}

internal data class BackdropBlurCorners(val topLeft: Float, val topRight: Float, val bottomLeft: Float, val bottomRight: Float) {
    val maximum get() = maxOf(topLeft, topRight, bottomLeft, bottomRight)
}

internal fun backdropBlurCorners(radius: Float, attachedEdge: CutoutEdge?, attachment: Float = 1f): BackdropBlurCorners {
    val outerRadius = radius * (1f - attachment)
    return when (attachedEdge) {
        CutoutEdge.TOP -> BackdropBlurCorners(outerRadius, outerRadius, radius, radius)
        CutoutEdge.BOTTOM -> BackdropBlurCorners(radius, radius, outerRadius, outerRadius)
        CutoutEdge.LEFT -> BackdropBlurCorners(outerRadius, radius, outerRadius, radius)
        CutoutEdge.RIGHT -> BackdropBlurCorners(radius, outerRadius, radius, outerRadius)
        null -> BackdropBlurCorners(radius, radius, radius, radius)
    }
}

internal val LocalIslandBackdropBlurHost = staticCompositionLocalOf<IslandBackdropBlurHost?> { null }

/** Tracks the card bounds and draws rounded system blur windows underneath the overlay. */
@RequiresApi(Build.VERSION_CODES.S)
internal class IslandBackdropBlurHost private constructor(
    context: Context,
    private val windowType: Int,
    private val drawView: View,
) {
    private val windowContext = if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) {
        val display = checkNotNull(context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
        context.createWindowContext(display, windowType, null)
    } else context
    private val windows = mutableListOf<BackdropWindow>()
    var clipBounds: IntRect? = null
    private val fadeDepth = (expandedListFadeDepth.value * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    private val frames = mutableMapOf<BackdropBlurRegion, BlurFrame>()
    private var overlayAlpha = 1f
    private var exiting = false
    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        drawBackdrops()
        true
    }
    var available by mutableStateOf(false)
        private set

    companion object {
        fun attach(context: Context, windowType: Int, drawView: View, listCapacity: Int = 0): IslandBackdropBlurHost? {
            var host: IslandBackdropBlurHost? = null
            return try {
                host = IslandBackdropBlurHost(context, windowType, drawView)
                // Blur windows must be attached before the content window. Reuse them as cards scroll.
                val names = if (listCapacity > 0) List(listCapacity) { "LIST_$it" }
                    else listOf(BackdropBlurRegion.EXPANDED.name, BackdropBlurRegion.UP_NEXT.name)
                for (name in names) host.windows.add(host.BackdropWindow(name, keepSize = listCapacity == 0))
                drawView.viewTreeObserver.addOnPreDrawListener(host.preDrawListener)
                host.available = true
                host
            } catch (error: RuntimeException) {
                host?.close()
                Log.w("IslandBackdropBlur", "Could not attach the backdrop windows", error)
                null
            }
        }
    }

    fun update(region: BackdropBlurRegion, bounds: IntRect, radius: Float, corner: Float) {
        if (!available) return
        if (bounds.width <= 0 || bounds.height <= 0 || radius <= 0f) {
            clear(region)
            return
        }
        val frame = BlurFrame(bounds, radius, corner)
        if (frames.put(region, frame) != frame) drawView.invalidate()
    }

    fun clear(region: BackdropBlurRegion) {
        if (frames.remove(region) == null) return
        if (drawView.isShown) drawView.invalidate() else drawBackdrops()
    }

    fun setOverlayAlpha(alpha: Float) {
        if (overlayAlpha == alpha) return
        overlayAlpha = alpha
        drawView.invalidate()
    }

    fun setExiting(value: Boolean) {
        exiting = value
        if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) drawBackdrops()
    }

    private fun drawBackdrops() {
        if (!available) return
        try {
            val clip = clipBounds
            var used = 0
            for (frame in frames.values) {
                if (used == windows.size) break
                val bounds = clip?.let { frame.bounds.intersect(it) } ?: frame.bounds
                if (bounds.isEmpty) continue
                if (bounds == frame.bounds) {
                    windows[used++].update(frame)
                    continue
                }
                // System blur lives in a separate window, outside the list's Compose alpha mask.
                // Inset clipped edges and taper the radius as the last sliver scrolls away.
                val inset = IntRect(
                    bounds.left, bounds.top + minOf(fadeDepth, bounds.top - frame.bounds.top),
                    bounds.right, bounds.bottom - minOf(fadeDepth, frame.bounds.bottom - bounds.bottom),
                )
                if (inset.isEmpty) continue
                val fraction = minOf(1f, inset.height.toFloat() / fadeDepth)
                windows[used++].update(frame.copy(bounds = inset, radius = frame.radius * fraction))
            }
            for (index in used until windows.size) windows[index].hide()
        } catch (error: RuntimeException) {
            Log.w("IslandBackdropBlur", "Could not update the backdrop", error)
            close()
        }
    }

    fun hideAll() {
        frames.clear()
        clipBounds = null
        drawBackdrops()
    }

    fun close() {
        available = false
        drawView.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        windows.forEach { runCatching { it.dialog.dismiss() } }
        windows.clear()
        frames.clear()
    }

    private data class BlurFrame(val bounds: IntRect, val radius: Float, val corner: Float)

    private inner class BackdropWindow(name: String, private val keepSize: Boolean) {
        val dialog = Dialog(windowContext, R.style.Theme_LarpDot_BackdropBlur)
        private val window = checkNotNull(dialog.window)
        private var bounds: IntRect? = null
        private var radius = 0
        private var corner = 0
        // Keep a translucent backing so the compositor can draw the blur even at 0% card opacity.
        private val background = GradientDrawable().apply { setColor(Color.argb(1, 0, 0, 0)) }

        init {
            dialog.setContentView(View(windowContext))
            window.setType(windowType)
            window.setBackgroundDrawable(background)
            window.attributes = window.attributes.apply {
                title = "LarpDot backdrop $name"
                gravity = Gravity.TOP or Gravity.LEFT
                width = 1
                height = 1
                alpha = 0f
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                windowAnimations = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
                fitInsetsSides = 0
            }
            dialog.show()
        }

        fun update(frame: BlurFrame) {
            val newRadius = (frame.radius * overlayAlpha).roundToInt()
            if (newRadius <= 0) {
                hide()
                return
            }
            val newCorner = frame.corner.roundToInt()
            val newBounds = frame.bounds
            val touchFlag = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            val touchable = !exiting && windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            val touchChanged = touchable != (window.attributes.flags and touchFlag == 0)
            if (newBounds == bounds && newCorner == corner && newRadius == radius && !touchChanged) return
            if (newCorner != corner) {
                corner = newCorner
                background.cornerRadius = corner.toFloat()
            }
            if (newBounds != bounds || touchChanged) {
                bounds = newBounds
                window.attributes = window.attributes.apply {
                    x = newBounds.left
                    y = newBounds.top
                    width = newBounds.width
                    height = newBounds.height
                    alpha = 1f
                    flags = if (touchable) flags and touchFlag.inv() else flags or touchFlag
                }
            }
            if (newRadius != radius) {
                radius = newRadius
                window.setBackgroundBlurRadius(radius)
            }
            window.decorView.invalidate()
        }

        fun hide() {
            if (bounds == null) return
            bounds = null
            radius = 0
            window.setBackgroundBlurRadius(0)
            // Reuse the player's two surfaces between taps. The lock screen can
            // have many more cards, so release their full-size buffers when hidden.
            window.attributes = window.attributes.apply {
                if (!keepSize) {
                    width = 1
                    height = 1
                }
                alpha = 0f
                flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }
        }
    }
}

@Composable
internal fun rememberBackdropBlurAvailable(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false

    val context = LocalContext.current
    val wm = remember(context) { context.getSystemService(WindowManager::class.java) }
    var enabled by remember(wm) {
        mutableStateOf(runCatching { wm.isCrossWindowBlurEnabled }.getOrDefault(false))
    }
    DisposableEffect(wm) {
        val listener = Consumer<Boolean> { enabled = it }
        val registered = runCatching {
            wm.addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
            true
        }.getOrDefault(false)
        onDispose {
            if (registered) wm.removeCrossWindowBlurEnabledListener(listener)
        }
    }
    return enabled
}

// Battery Saver can make the active blur mode OFF even when the user selected Lite or Full.
internal fun expandedBackgroundOpacity(opacity: Float, requestedBlur: BackdropBlurMode, batterySaver: Boolean): Float =
    if (batterySaver && requestedBlur != BackdropBlurMode.OFF) 1f else opacity.coerceIn(0f, 1f)

@Composable
internal fun rememberExpandedBackgroundOpacity(): Float {
    val opacity by OverlayPreferences.expandedBackgroundOpacity.collectAsState()
    if (opacity >= 1f) return 1f
    val requested by OverlayPreferences.backdropBlurMode.collectAsState()
    val batterySaver by SystemEventManager.isBatterySaverActive.collectAsState()
    return expandedBackgroundOpacity(opacity, requested, batterySaver)
}

@Composable
internal fun rememberActiveBackdropBlurMode(): BackdropBlurMode {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return BackdropBlurMode.OFF
    val requested by OverlayPreferences.backdropBlurMode.collectAsState()
    if (requested == BackdropBlurMode.OFF || !rememberBackdropBlurAvailable()) return BackdropBlurMode.OFF
    if (requested == BackdropBlurMode.FULL && hasFullBackdropBlur && isFullBackdropBlurAvailable()) {
        return BackdropBlurMode.FULL
    }
    return if (LocalIslandBackdropBlurHost.current?.available == true) BackdropBlurMode.LITE else BackdropBlurMode.OFF
}

@Composable
internal fun rememberExpandedSquircleEnabled(): Boolean {
    val squircleEnabled by OverlayPreferences.islandSquircleEnabled.collectAsState()
    val requestedBlur by OverlayPreferences.backdropBlurMode.collectAsState()
    // Keep the shape consistent even when the current window cannot render backdrop blur.
    return squircleEnabled && !requestedBlur.requiresRoundedCorners
}

@Composable
internal fun IslandBackdropBlur(
    region: BackdropBlurRegion,
    mode: BackdropBlurMode,
    radiusPx: Float,
    corners: BackdropBlurCorners,
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || mode == BackdropBlurMode.OFF) return
    var fullUnavailable by remember(region, mode) { mutableStateOf(false) }
    if (mode == BackdropBlurMode.FULL && !fullUnavailable) {
        FullBackdropBlur(radiusPx, corners, modifier, onUnavailable = { fullUnavailable = true })
        return
    }
    val host = LocalIslandBackdropBlurHost.current ?: return
    val radius by rememberUpdatedState(radiusPx)
    val corner by rememberUpdatedState(corners.maximum)
    val geometry = remember(host, region) { BlurRegionGeometry() }
    val onBoundsChanged = remember(host, region) {
        { layout: RelativeLayoutBounds ->
            val bounds = layout.boundsInScreen
            geometry.bounds = bounds
            host.update(region, bounds, radius, corner)
        }
    }
    SideEffect {
        geometry.bounds?.let { host.update(region, it, radius, corner) }
    }
    DisposableEffect(host, region) {
        onDispose { host.clear(region) }
    }
    Box(modifier.onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0, callback = onBoundsChanged))
}

private class BlurRegionGeometry(var bounds: IntRect? = null)
