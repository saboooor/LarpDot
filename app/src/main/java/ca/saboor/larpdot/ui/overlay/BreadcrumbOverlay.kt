package ca.saboor.larpdot.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.TextPaint
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.service.BreadcrumbEntry
import ca.saboor.larpdot.service.BreadcrumbTracker
import ca.saboor.larpdot.service.DotAccessibilityService
import ca.saboor.larpdot.service.OverlayLifecycleOwner
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.theme.LarpDotTheme
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.withLarpDotTextScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val BREADCRUMB_HEIGHT_DP = 34f
private const val BREADCRUMB_MIN_WIDTH_DP = 34f
private val BreadcrumbIconSize = 10.5.dp
private val BreadcrumbSpacing = 2.5.dp
private val BreadcrumbEndPadding = 12.dp
private val BreadcrumbFontSize = 13.sp
private val BreadcrumbLineHeight = 15.sp

/** Screen-space anchor and total width budget for the status-bar breadcrumb above the clock. */
internal data class BreadcrumbLayoutSpec(
    val xPx: Int,
    val yPx: Int,
    val maxWidthDp: Float,
    val touchHeightDp: Float,
)

/**
 * Places the breadcrumb directly above the top-left status bar clock while clearing
 * the display's top-left rounded corner, the camera cutout, and active compact bubbles.
 */
internal fun calculateBreadcrumbLayoutSpec(
    cutout: CutoutInfo,
    screenWidthPx: Int,
    density: Float,
    isLandscape: Boolean,
    offsetXDp: Float = 0f,
    offsetYDp: Float = 0f,
    islandBoundsPx: List<Rect> = emptyList(),
    labelHeightDp: Float = BreadcrumbLineHeight.value,
    desiredWidthDp: Float = 0f,
    attachedCutout: Boolean = false,
): BreadcrumbLayoutSpec {
    val safeDensity = density.coerceAtLeast(0.5f)
    val screenWidthDp = screenWidthPx / safeDensity
    val cornerRadiusDp = cutout.displayCornerRadiusPx / safeDensity
    val cutoutCenterYDp = cutout.centerY / safeDensity
    val cameraBounds = cutout.boundingRect?.let {
        Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat())
    } ?: Rect(
        cutout.centerX - cutout.radiusPx,
        cutout.centerY - cutout.radiusPx,
        cutout.centerX + cutout.radiusPx,
        cutout.centerY + cutout.radiusPx,
    )
    val cutoutLeftDp = cameraBounds.left / safeDensity
    val cutoutRightDp = cameraBounds.right / safeDensity

    val defaultStartDp = if (isLandscape) {
        (cornerRadiusDp * 0.45f).coerceIn(10f, 22f)
    } else {
        (cornerRadiusDp * 0.56f).coerceIn(12f, 26f)
    }

    val cutoutNearTopLeft = !isLandscape && cutoutLeftDp < defaultStartDp + 44f
    val baseStartDp = if (cutoutNearTopLeft) {
        (cutoutRightDp + 6f).coerceAtMost((screenWidthDp * 0.4f).coerceAtLeast(defaultStartDp))
    } else {
        defaultStartDp
    }

    // Position right above the status bar clock (typically centered near cutoutCenterY).
    val baseTopDp = if (isLandscape) {
        1f
    } else {
        (cutoutCenterYDp - 20f).coerceIn(1f, 5f)
    }

    var startDp = (baseStartDp + offsetXDp).coerceIn(0f, (screenWidthDp - 48f).coerceAtLeast(0f))
    val topDp = (baseTopDp + offsetYDp).coerceAtLeast(0f)
    val labelBottomDp = topDp + labelHeightDp
    val canShiftLeft = attachedCutout && desiredWidthDp > 0f
    var earliestStartDp = if (canShiftLeft) minOf(startDp, (cornerRadiusDp * 0.3f).coerceIn(8f, 16f)) else startDp
    val screenEndDp = (screenWidthDp - 8f).coerceAtLeast(0f)
    val obstacles = (islandBoundsPx + cameraBounds)
        .filter { it.bottom > topDp * safeDensity && it.top < labelBottomDp * safeDensity }
        .sortedBy { it.left }
    var endDp = screenEndDp
    for (bounds in obstacles) {
        val right = bounds.right / safeDensity + 4f
        if (right <= startDp) {
            earliestStartDp = maxOf(earliestStartDp, right)
            continue
        }
        val left = bounds.left / safeDensity - 4f
        if (left - earliestStartDp >= BREADCRUMB_MIN_WIDTH_DP) {
            endDp = minOf(endDp, left)
            break
        }
        startDp = right
        earliestStartDp = right
    }
    if (canShiftLeft) {
        val desiredStart = endDp - maxOf(desiredWidthDp, BREADCRUMB_MIN_WIDTH_DP)
        startDp = minOf(startDp, maxOf(earliestStartDp, desiredStart))
    }
    val availableWidth = endDp - startDp
    val maxWidthDp = if (availableWidth >= BREADCRUMB_MIN_WIDTH_DP) availableWidth else 0f
    val preferredTouchHeight = maxOf(BREADCRUMB_HEIGHT_DP, labelHeightDp + 14f)
    // Text can fit above a bubble while its extra touch padding would overlap that bubble.
    val touchHeightDp = islandBoundsPx.fold(preferredTouchHeight) { height, bounds ->
        val obstacleTop = bounds.top / safeDensity
        if (obstacleTop >= labelBottomDp && bounds.right / safeDensity > startDp && bounds.left / safeDensity < endDp) {
            minOf(height, obstacleTop - topDp)
        } else height
    }

    return BreadcrumbLayoutSpec(
        xPx = (startDp * safeDensity).roundToInt().coerceAtLeast(0),
        yPx = (topDp * safeDensity).roundToInt().coerceAtLeast(0),
        maxWidthDp = maxWidthDp,
        touchHeightDp = touchHeightDp,
    )
}

/** True when a downward drag/flick on the top-left breadcrumb should open the notification shade. */
internal fun shouldTriggerBreadcrumbShadeSwipe(
    dxPx: Float,
    dyPx: Float,
    density: Float,
    velocityYPxPerSec: Float = 0f,
    gestureEnded: Boolean = false,
    cancelled: Boolean = false,
): Boolean = shouldTriggerRightShadeSwipe(
    dxPx = dxPx,
    dyPx = dyPx,
    density = density,
    velocityYPxPerSec = velocityYPxPerSec,
    gestureEnded = gestureEnded,
    cancelled = cancelled,
)

@Composable
internal fun BreadcrumbChip(
    entry: BreadcrumbEntry?,
    maxWidth: Dp,
    touchHeight: Dp,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    onSwipeDown: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnSwipeDown by rememberUpdatedState(onSwipeDown)
    var lastEntry by remember { mutableStateOf(entry) }
    if (entry != null) lastEntry = entry

    AnimatedVisibility(
        visible = entry != null,
        enter = fadeIn(LarpMotion.fade(160)) + slideInHorizontally(LarpMotion.fade(180)) { -it / 3 },
        exit = fadeOut(LarpMotion.fade(140)) + slideOutHorizontally(LarpMotion.fade(140)) { -it / 3 },
        modifier = modifier,
    ) {
        val visibleEntry = lastEntry ?: return@AnimatedVisibility
        Box(
            modifier = Modifier
                .widthIn(min = minOf(60.dp, maxWidth), max = maxWidth)
                .height(touchHeight)
                .pointerInput(density) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        val downTime = down.uptimeMillis
                        val slop = viewConfiguration.touchSlop
                        val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(downTime, downPos)

                        var movedPastSlop = false
                        var shadeOpened = false
                        var longPressed = false

                        while (true) {
                            val elapsed = SystemClock.uptimeMillis() - downTime
                            val waitMs = if (!movedPastSlop && !longPressed && !shadeOpened) {
                                (longPressTimeoutMs - elapsed).coerceAtLeast(1L)
                            } else {
                                null
                            }
                            val event = if (waitMs != null) {
                                withTimeoutOrNull(waitMs) { awaitPointerEvent() }
                            } else {
                                awaitPointerEvent()
                            }
                            if (event == null) {
                                longPressed = true
                                haptic.performIslandHaptic(HapticFeedbackType.LongPress)
                                currentOnDismiss()
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            val pos = change.position
                            velocityTracker.addPosition(change.uptimeMillis, pos)

                            val dx = pos.x - downPos.x
                            val dy = pos.y - downPos.y
                            if (!movedPastSlop && (abs(dx) > slop || abs(dy) > slop)) {
                                movedPastSlop = true
                            }

                            if (change.changedToUpIgnoreConsumed()) {
                                change.consume()
                                if (!shadeOpened && !longPressed) {
                                    val vy = velocityTracker.calculateVelocity().y
                                    if (shouldTriggerBreadcrumbShadeSwipe(dx, dy, density, vy, gestureEnded = true)) {
                                        shadeOpened = true
                                        haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                                        currentOnSwipeDown()
                                    } else if (!movedPastSlop) {
                                        haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                                        currentOnClick()
                                    }
                                }
                                break
                            }

                            if (!change.pressed) {
                                if (!shadeOpened && !longPressed) {
                                    val vy = velocityTracker.calculateVelocity().y
                                    if (shouldTriggerBreadcrumbShadeSwipe(dx, dy, density, vy, cancelled = true)) {
                                        shadeOpened = true
                                        currentOnSwipeDown()
                                    }
                                }
                                break
                            }

                            if (!shadeOpened && !longPressed) {
                                val vy = velocityTracker.calculateVelocity().y
                                if (shouldTriggerBreadcrumbShadeSwipe(dx, dy, density, vy)) {
                                    shadeOpened = true
                                    change.consume()
                                    haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                                    currentOnSwipeDown()
                                }
                            }
                        }
                    }
                }
                .padding(end = BreadcrumbEndPadding),
            contentAlignment = Alignment.TopStart,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BreadcrumbSpacing),
            ) {
                Icon(
                    imageVector = LarpIcons.ArrowForwardIos,
                    contentDescription = "Back to ${visibleEntry.appLabel}",
                    tint = Color.White,
                    modifier = Modifier
                        .size(BreadcrumbIconSize)
                        .rotate(180f),
                )
                Text(
                    text = visibleEntry.appLabel,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontSize = BreadcrumbFontSize,
                        lineHeight = BreadcrumbLineHeight,
                        fontWeight = FontWeight.Bold,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.65f),
                            offset = Offset(0f, 1f),
                            blurRadius = 3f,
                        ),
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        }
    }
}

/**
 * Hosts a tiny, self-contained touchable overlay window positioned above the status bar clock.
 * Detached from WindowManager whenever no breadcrumb is active so it uses zero touch area or GPU overhead.
 */
class BreadcrumbOverlayController(
    private val context: Context,
    private val windowType: Int,
    private val isIslandExpandedFlow: StateFlow<Boolean>,
    private val compactIslandBoundsPxFlow: StateFlow<List<Rect>>,
) {
    private var windowManager: WindowManager? = null
    private var breadcrumbView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var isWindowAttached = false
    private var isVisibleAllowed = false
    private var hardwareCutout: CutoutInfo? = null
    private var screenWidthPx = 0

    private var controllerJob = SupervisorJob()
    private var controllerScope = CoroutineScope(Dispatchers.Main + controllerJob)

    private var activeEntry by mutableStateOf<BreadcrumbEntry?>(null)
    private var maxWidthDp by mutableStateOf(96.dp)
    private var touchHeightDp by mutableStateOf(BREADCRUMB_HEIGHT_DP.dp)
    private val labelPaint = TextPaint().apply { typeface = Typeface.DEFAULT_BOLD }

    fun show() {
        if (isVisibleAllowed) return
        isVisibleAllowed = true
        windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        OverlayPreferences.getCutoutConfig(context)
        updateDisplayGeometry()

        controllerJob.cancel()
        controllerJob = SupervisorJob()
        controllerScope = CoroutineScope(Dispatchers.Main + controllerJob)

        controllerScope.launch {
            val visibleEntryFlow = combine(
                OverlayPreferences.breadcrumbsEnabledFlow,
                BreadcrumbTracker.currentBreadcrumb,
                BreadcrumbTracker.positionPreviewActive,
                isIslandExpandedFlow,
                DotAccessibilityService.isNotificationShadeOpenFlow,
            ) { enabled, entry, previewActive, islandExpanded, shadeOpen ->
                if (!enabled || islandExpanded || shadeOpen) null
                else entry ?: if (previewActive) PREVIEW_BREADCRUMB else null
            }
            combine(
                visibleEntryFlow,
                OverlayPreferences.breadcrumbOffsetXDpFlow,
                OverlayPreferences.breadcrumbOffsetYDpFlow,
                compactIslandBoundsPxFlow,
                OverlayPreferences.cutoutConfigFlow,
            ) { visibleEntry, _, _, _, _ ->
                visibleEntry
            }.combine(OverlayPreferences.textSizePercentFlow) { visibleEntry, _ -> visibleEntry }
                .combine(OverlayPreferences.islandCutoutModeFlow) { visibleEntry, _ -> visibleEntry }
                .collectLatest { visibleEntry ->
                    activeEntry = visibleEntry
                    if (visibleEntry != null) {
                        attachOrUpdateWindow()
                    } else {
                        detachWindow()
                    }
                }
        }
    }

    fun onConfigurationChanged(@Suppress("UNUSED_PARAMETER") newConfig: Configuration) {
        if (!isVisibleAllowed) return
        updateDisplayGeometry()
        if (activeEntry != null) attachOrUpdateWindow()
    }

    private fun updateDisplayGeometry() {
        hardwareCutout = CutoutDetector.detectHardwareCutout(context)
        screenWidthPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager?.currentWindowMetrics?.bounds?.width() ?: context.resources.displayMetrics.widthPixels
        } else {
            context.resources.displayMetrics.widthPixels
        }
    }

    fun hide() {
        if (!isVisibleAllowed) return
        isVisibleAllowed = false
        controllerJob.cancel()
        activeEntry = null
        detachWindow()
    }

    fun destroy() {
        hide()
    }

    @SuppressLint("RtlHardcoded")
    private fun attachOrUpdateWindow() {
        if (!isVisibleAllowed) return
        val wm = windowManager ?: return
        val hardware = hardwareCutout ?: return
        val density = context.resources.displayMetrics.density
        val configuration = context.resources.configuration
        val cutout = CutoutDetector.applyManualCutoutConfig(hardware, OverlayPreferences.cutoutConfigFlow.value, density)
        val mode = OverlayPreferences.islandCutoutModeFlow.value
        val attachedCutout = (if (mode == IslandCutoutMode.AUTO) cutout.detectedMode else mode).attachesToEdge
        val textDensity = Density(density, configuration.fontScale)
            .withLarpDotTextScale(OverlayPreferences.textSizePercentFlow.value)
        val labelHeight = with(textDensity) { maxOf(BreadcrumbIconSize, BreadcrumbLineHeight.toDp()) }
        val desiredWidth = if (attachedCutout) with(textDensity) {
            labelPaint.textSize = BreadcrumbFontSize.toPx()
            ceil(labelPaint.measureText(activeEntry?.appLabel.orEmpty())).toDp() +
                BreadcrumbIconSize + BreadcrumbSpacing + BreadcrumbEndPadding
        } else 0.dp
        val spec = calculateBreadcrumbLayoutSpec(
            cutout = cutout,
            screenWidthPx = screenWidthPx,
            density = density,
            isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
            offsetXDp = OverlayPreferences.breadcrumbOffsetXDpFlow.value,
            offsetYDp = OverlayPreferences.breadcrumbOffsetYDpFlow.value,
            islandBoundsPx = compactIslandBoundsPxFlow.value,
            labelHeightDp = labelHeight.value,
            desiredWidthDp = desiredWidth.value,
            attachedCutout = attachedCutout,
        )
        if (spec.maxWidthDp <= 0f) {
            detachWindow()
            return
        }
        maxWidthDp = spec.maxWidthDp.dp
        touchHeightDp = spec.touchHeightDp.dp

        val params = createOverlayWindowParams(
            width = WindowManager.LayoutParams.WRAP_CONTENT,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            windowType = windowType,
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            x = spec.xPx,
            y = spec.yPx,
        )

        val existing = breadcrumbView
        if (existing != null && isWindowAttached) {
            val prev = windowParams
            if (prev == null || prev.x != params.x || prev.y != params.y) {
                windowParams = params
                runCatching { wm.updateViewLayout(existing, params) }
            }
            return
        }

        val owner = OverlayLifecycleOwner()
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setContent {
                LarpDotTheme(darkTheme = true) {
                    BreadcrumbChip(
                        entry = activeEntry,
                        maxWidth = maxWidthDp,
                        touchHeight = touchHeightDp,
                        onClick = {
                            if (activeEntry?.packageName.isNullOrEmpty()) {
                                BreadcrumbTracker.setPositionPreviewActive(false)
                            } else {
                                BreadcrumbTracker.navigateBack(context)
                            }
                        },
                        onDismiss = {
                            if (activeEntry?.packageName.isNullOrEmpty()) {
                                BreadcrumbTracker.setPositionPreviewActive(false)
                            } else {
                                BreadcrumbTracker.dismiss()
                            }
                        },
                        onSwipeDown = {
                            DotAccessibilityService.openNotificationShade(context)
                        },
                    )
                }
            }
        }
        owner.attach(view)
        owner.onCreate()
        try {
            wm.addView(view, params)
            lifecycleOwner = owner
            breadcrumbView = view
            windowParams = params
            isWindowAttached = true
        } catch (e: Exception) {
            owner.onDestroy()
            e.printStackTrace()
        }
    }

    private fun detachWindow() {
        val view = breadcrumbView
        val owner = lifecycleOwner
        breadcrumbView = null
        lifecycleOwner = null
        windowParams = null
        if (view != null && isWindowAttached) {
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        owner?.onDestroy()
        isWindowAttached = false
    }

    companion object {
        private val PREVIEW_BREADCRUMB = BreadcrumbEntry(packageName = "", appLabel = "Previous")
    }
}
