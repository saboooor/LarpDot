package ca.saboor.larpdot.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.service.OverlayLifecycleOwner
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.theme.LarpDotTheme
import ca.saboor.larpdot.ui.theme.motionFraction
import ca.saboor.larpdot.ui.theme.CompactIslandBackgroundColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Source geometry for expanding an island when opening an app. */
data class IslandLaunchRequest(
    val sourceBounds: Rect,
    val startCornerRadiusPx: Float,
    val accentColor: Color = Color.Black,
    val iconBitmap: Bitmap? = null,
    val packageName: String? = null,
    val fromExpanded: Boolean = false,
    val attachedEdge: CutoutEdge? = null,
    val teardrop: Boolean = false,
)

/** Interpolated frame of the pure-black app-launch morph as it expands, blurs its edges away, and fades out. */
internal data class LaunchMorphFrame(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float,
    val cornerRadiusPx: Float,
    val surfaceAlpha: Float,
    val blurRadiusDp: Float,
)

private val launchWidthEasing = CubicBezierEasing(0.16f, 0.88f, 0.22f, 1.0f)
private val launchHeightEasing = CubicBezierEasing(0.18f, 0.84f, 0.24f, 1.0f)
private const val MAX_EDGE_BLUR_DP = 32f
private const val EDGE_BLUR_STEP_DP = 1f
private const val LAUNCH_GROWTH_FACTOR = 2f

internal fun calculateLaunchMorphFrame(
    startBounds: Rect,
    screenWidthPx: Float,
    screenHeightPx: Float,
    startCornerRadiusPx: Float,
    @Suppress("UNUSED_PARAMETER") displayCornerRadiusPx: Float,
    progress: Float,
): LaunchMorphFrame {
    val p = progress.coerceIn(0f, 1f)
    val safeScreenW = screenWidthPx.coerceAtLeast(1f)
    val safeScreenH = screenHeightPx.coerceAtLeast(1f)
    val clampedStartLeft = startBounds.left.coerceIn(0f, safeScreenW)
    val clampedStartTop = startBounds.top.coerceIn(0f, safeScreenH)
    val clampedStartWidth = startBounds.width.coerceIn(1f, safeScreenW)
    val clampedStartHeight = startBounds.height.coerceIn(1f, safeScreenH)

    val targetWidth = (clampedStartWidth * LAUNCH_GROWTH_FACTOR).coerceAtMost(safeScreenW)
    val targetHeight = (clampedStartHeight * LAUNCH_GROWTH_FACTOR).coerceAtMost(safeScreenH)
    val startCenterX = clampedStartLeft + clampedStartWidth * 0.5f
    val startCenterY = clampedStartTop + clampedStartHeight * 0.5f
    val targetLeft = (startCenterX - targetWidth * 0.5f).coerceIn(0f, (safeScreenW - targetWidth).coerceAtLeast(0f))
    val targetTop = (startCenterY - targetHeight * 0.5f).coerceIn(0f, (safeScreenH - targetHeight).coerceAtLeast(0f))

    val spatialX = launchWidthEasing.transform(p)
    val spatialY = launchHeightEasing.transform(p)

    val widthPx = lerp(clampedStartWidth, targetWidth, spatialX)
    val heightPx = lerp(clampedStartHeight, targetHeight, spatialY)
    val leftPx = lerp(clampedStartLeft, targetLeft, spatialX)
    val topPx = lerp(clampedStartTop, targetTop, spatialY)
    val maxCorner = minOf(widthPx, heightPx) / 2f
    val targetCorner = (startCornerRadiusPx * LAUNCH_GROWTH_FACTOR).coerceIn(0f, maxCorner)
    val cornerRadiusPx = lerp(startCornerRadiusPx.coerceIn(0f, maxCorner), targetCorner, spatialY)

    // Smooth C1 fade-out over linear time so the black pill dissolves smoothly.
    val fadeOut = motionFraction(p, 0.12f, 0.96f)
    val surfaceAlpha = (1f - fadeOut).coerceIn(0f, 1f)

    // Gaussian edge feathering ramps early so the island borders blur away cleanly.
    val blurRadiusDp = lerp(0f, MAX_EDGE_BLUR_DP, motionFraction(p, 0.02f, 0.80f))

    return LaunchMorphFrame(
        leftPx = leftPx,
        topPx = topPx,
        widthPx = widthPx,
        heightPx = heightPx,
        cornerRadiusPx = cornerRadiusPx,
        surfaceAlpha = surfaceAlpha,
        blurRadiusDp = blurRadiusDp,
    )
}

private data class LaunchPlayback(
    val id: Long,
    val request: IslandLaunchRequest,
    val screenWidthPx: Float,
    val screenHeightPx: Float,
    val displayCornerRadiusPx: Float,
    val compactDepthPx: Float,
    val progress: Animatable<Float, *> = Animatable(0f),
)

@Composable
private fun rememberEdgeBlurMaskFilters(): List<BlurMaskFilter?> {
    val density = LocalDensity.current
    val stepCount = (MAX_EDGE_BLUR_DP / EDGE_BLUR_STEP_DP).roundToInt().coerceAtLeast(1)
    return remember(density) {
        val stepPx = with(density) { EDGE_BLUR_STEP_DP.dp.toPx() }
        List(stepCount + 1) { step ->
            if (step == 0) null
            else BlurMaskFilter((step * stepPx).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
        }
    }
}

private fun List<BlurMaskFilter?>.maskFilterForDp(blurDp: Float): BlurMaskFilter? {
    if (isEmpty() || blurDp <= 0.1f) return null
    val idx = (blurDp / EDGE_BLUR_STEP_DP).roundToInt().coerceIn(0, lastIndex)
    return this[idx]
}

@Composable
private fun IslandLaunchOverlayRoot(
    playbackFlow: StateFlow<LaunchPlayback?>,
    onFinished: (Long) -> Unit,
) {
    val playback by playbackFlow.collectAsState()
    val edgeMaskFilters = rememberEdgeBlurMaskFilters()
    val animationSpeed by OverlayPreferences.animationSpeedFlow.collectAsState()
    val active = playback ?: return

    IslandLaunchMorphContent(
        playback = active,
        edgeMaskFilters = edgeMaskFilters,
        speedMultiplier = animationSpeed.durationMultiplier,
        onFinished = { onFinished(active.id) },
    )
}

@Composable
private fun IslandLaunchMorphContent(
    playback: LaunchPlayback,
    edgeMaskFilters: List<BlurMaskFilter?>,
    speedMultiplier: Float,
    onFinished: () -> Unit,
) {
    val request = playback.request
    val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }

    LaunchedEffect(playback.id) {
        val speedScale = speedMultiplier.coerceIn(0.5f, 2f)
        val openMs = (380f * speedScale).roundToInt().coerceIn(200, 640)
        playback.progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = openMs, easing = LinearEasing),
        )
        onFinished()
    }

    val progressState = playback.progress.asState()

    val compactRadius by OverlayPreferences.compactCornerRadiusFlow.collectAsState()
    // Pure-black Canvas + BlurMaskFilter draw phase: zero per-frame Compose recomposition or relayout.
    Canvas(modifier = Modifier.fillMaxSize()) {
        val p = progressState.value
        val frame = calculateLaunchMorphFrame(
            startBounds = request.sourceBounds,
            screenWidthPx = playback.screenWidthPx,
            screenHeightPx = playback.screenHeightPx,
            startCornerRadiusPx = request.startCornerRadiusPx,
            displayCornerRadiusPx = playback.displayCornerRadiusPx,
            progress = p,
        )
        if (frame.surfaceAlpha <= 0.001f) return@Canvas

        val fillAlpha = ((0.96f - 0.24f * p) * frame.surfaceAlpha).coerceIn(0f, 1f)
        drawIntoCanvas { canvas ->
            fillPaint.maskFilter = edgeMaskFilters.maskFilterForDp(frame.blurRadiusDp)
            fillPaint.color = CompactIslandBackgroundColor.copy(alpha = fillAlpha).toArgb()
            val nativeCanvas = canvas.nativeCanvas
            val attachedEdge = request.attachedEdge
            if (attachedEdge == null) {
                nativeCanvas.drawRoundRect(
                    frame.leftPx,
                    frame.topPx,
                    frame.leftPx + frame.widthPx,
                    frame.topPx + frame.heightPx,
                    frame.cornerRadiusPx,
                    frame.cornerRadiusPx,
                    fillPaint,
                )
            } else {
                val edgeGap = when (attachedEdge) {
                    CutoutEdge.TOP -> frame.topPx
                    CutoutEdge.BOTTOM -> playback.screenHeightPx - frame.topPx - frame.heightPx
                    CutoutEdge.LEFT -> frame.leftPx
                    CutoutEdge.RIGHT -> playback.screenWidthPx - frame.leftPx - frame.widthPx
                }.coerceAtLeast(0f)
                val shape = attachedIslandShape(
                    edge = attachedEdge,
                    extensionPx = edgeGap,
                    radiusPx = frame.cornerRadiusPx,
                    teardrop = request.teardrop,
                    compactDepthPx = playback.compactDepthPx,
                    compactRadiusPx = if (request.fromExpanded) compactRadius.dp.toPx() else request.startCornerRadiusPx,
                )
                val outline = shape.createOutline(Size(frame.widthPx, frame.heightPx), layoutDirection, this) as Outline.Generic
                val checkpoint = nativeCanvas.save()
                try {
                    nativeCanvas.translate(frame.leftPx, frame.topPx)
                    nativeCanvas.drawPath(outline.path.asAndroidPath(), fillPaint)
                } finally {
                    nativeCanvas.restoreToCount(checkpoint)
                }
            }
        }
    }
}

/**
 * Manages a reusable, pre-warmed non-touchable full-screen overlay window that smoothly expands
 * a pure-black island, feathers/blurs its edges away, and fades out when launching an app.
 * Kept [View.GONE] when idle so SurfaceFlinger skips compositing it while avoiding cold
 * `ComposeView` + `WindowManager.addView` jank on tap.
 */
internal class IslandLaunchOverlayController(
    private val context: Context,
    private val windowType: Int,
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val _isAnimating = MutableStateFlow(false)
    val isAnimatingFlow: StateFlow<Boolean> = _isAnimating.asStateFlow()
    private val playbackState = MutableStateFlow<LaunchPlayback?>(null)

    private var launchView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var safetyJob: Job? = null
    private var activeGeneration = 0L

    /** Pre-attach the hidden overlay surface so the first tap animates on the very next VSync. */
    @SuppressLint("RtlHardcoded")
    fun attach() {
        ensureAttached()
    }

    @SuppressLint("RtlHardcoded")
    private fun ensureAttached(): ComposeView? {
        launchView?.let { return it }
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return null
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = 0
            y = 0
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
                fitInsetsSides = 0
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val owner = OverlayLifecycleOwner()
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            visibility = View.GONE
            setContent {
                LarpDotTheme(darkTheme = true) {
                    IslandLaunchOverlayRoot(
                        playbackFlow = playbackState,
                        onFinished = { finishedId ->
                            if (activeGeneration == finishedId) {
                                cancel()
                            }
                        },
                    )
                }
            }
        }
        owner.attach(view)
        owner.onCreate()
        return try {
            wm.addView(view, params)
            launchView = view
            lifecycleOwner = owner
            view
        } catch (e: Exception) {
            owner.onDestroy()
            e.printStackTrace()
            null
        }
    }

    @SuppressLint("RtlHardcoded")
    fun play(
        request: IslandLaunchRequest,
        cutout: CutoutInfo,
        windowOffsetX: Int = 0,
        windowOffsetY: Int = 0,
    ) {
        val view = ensureAttached() ?: return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val (screenW, screenH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().toFloat() to bounds.height().toFloat()
        } else {
            val dm = context.resources.displayMetrics
            dm.widthPixels.toFloat() to dm.heightPixels.toFloat()
        }
        val translatedRequest = request.copy(
            sourceBounds = request.sourceBounds.translate(windowOffsetX.toFloat(), windowOffsetY.toFloat()),
        )
        val horizontalEdge = request.attachedEdge == CutoutEdge.TOP || request.attachedEdge == CutoutEdge.BOTTOM
        val density = context.resources.displayMetrics.density
        val cameraDepth = islandCameraGeometry(cutout.radiusPx, density).thickness * density
        val cutoutDepth = cutout.boundingRect?.let { if (horizontalEdge) it.height() else it.width() } ?: 0
        val compactDepthPx = if (request.fromExpanded) maxOf(cameraDepth, cutoutDepth.toFloat())
        else if (horizontalEdge) request.sourceBounds.height else request.sourceBounds.width
        safetyJob?.cancel()
        val generation = ++activeGeneration
        playbackState.value = LaunchPlayback(
            id = generation,
            request = translatedRequest,
            screenWidthPx = screenW,
            screenHeightPx = screenH,
            displayCornerRadiusPx = cutout.displayCornerRadiusPx,
            compactDepthPx = compactDepthPx,
        )
        if (view.visibility != View.VISIBLE) {
            view.visibility = View.VISIBLE
        }
        _isAnimating.value = true
        safetyJob = scope.launch {
            delay(SAFETY_TIMEOUT_MS)
            if (activeGeneration == generation) {
                cancel()
            }
        }
    }

    /** Stop the active morph and hide the window for instant reuse on the next tap. */
    fun cancel() {
        activeGeneration++
        safetyJob?.cancel()
        safetyJob = null
        playbackState.value = null
        launchView?.let { view ->
            if (view.visibility != View.GONE) {
                view.visibility = View.GONE
            }
        }
        _isAnimating.value = false
    }

    /** Permanently detach and dispose the overlay window when the service tears down. */
    fun destroy() {
        cancel()
        val view = launchView
        val owner = lifecycleOwner
        launchView = null
        lifecycleOwner = null
        if (view != null) {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            runCatching { wm?.removeViewImmediate(view) }
        }
        owner?.onDestroy()
    }

    companion object {
        private const val SAFETY_TIMEOUT_MS = 1_500L
    }
}
