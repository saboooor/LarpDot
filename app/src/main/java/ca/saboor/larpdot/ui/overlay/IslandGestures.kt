package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.service.OverlayPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion

/** Providers supply actions; the common recognizer owns thresholds, cancellation and stretch. */
internal data class IslandDragActions(
    val onStart: () -> Unit = {},
    val onHorizontal: ((Float) -> Unit)? = null,
    val onSwipe: ((Boolean, Float) -> Unit)? = null,
    val onSwipePull: ((Float) -> Unit)? = null,
    val onSwipeRelease: ((Float) -> Unit)? = null,
    val stretchOnSwipe: Boolean = onSwipePull == null,
    val canSwipeLeft: Boolean = true,
    val onDown: (() -> Unit)? = null,
    val onUp: (() -> Unit)? = null,
    val onFinish: () -> Unit = {},
    val accessibilityActions: List<CustomAccessibilityAction> = emptyList(),
)

internal enum class IslandSwipeAxis { HORIZONTAL, VERTICAL }

internal const val COMPACT_SIDE_SWIPE_THRESHOLD_DP = 28f

internal fun islandSwipeAxis(dx: Float, dy: Float, slop: Float): IslandSwipeAxis? {
    val horizontal = abs(dx)
    val vertical = abs(dy)
    return when {
        // A sideways thumb swipe commonly arcs down, so give the horizontal axis some leeway.
        maxOf(horizontal, vertical) >= slop && vertical <= horizontal * 1.35f -> IslandSwipeAxis.HORIZONTAL
        vertical >= slop && vertical > horizontal * 1.35f -> IslandSwipeAxis.VERTICAL
        else -> null
    }
}

internal fun compactIslandSwipeAxis(
    dx: Float,
    dy: Float,
    slop: Float,
    canSwipeDown: Boolean,
): IslandSwipeAxis? {
    if (dy <= 0f) return islandSwipeAxis(dx, dy, slop)
    val sideways = abs(dx)
    val diagonalLimit = sideways * 1.75f
    return when {
        sideways >= slop && (!canSwipeDown || dy <= diagonalLimit) -> IslandSwipeAxis.HORIZONTAL
        // Wait past initial thumb drift before claiming a downward action over a sideways one.
        canSwipeDown && dy >= 2f * slop && dy > diagonalLimit -> IslandSwipeAxis.VERTICAL
        else -> null
    }
}

internal fun flashlightDragActions(
    scope: CoroutineScope,
    density: Float,
    feedback: () -> Unit,
): IslandDragActions {
    if (FlashlightController.maxStrength.value <= 1) return IslandDragActions()
    var applied = 1
    var adjusting = false
    val repeater = FlashlightSwipeRepeater(scope, 24f * density, 120f * density) { direction, levels ->
        val next = (applied + direction * levels).coerceIn(1, FlashlightController.maxStrength.value)
        if (next == applied) false else {
            applied = next
            FlashlightController.setStrength(next)
            feedback()
            true
        }
    }
    fun adjustBrightness(direction: Int): Boolean {
        val current = FlashlightController.torchStrength.value
        val next = (current + direction).coerceIn(1, FlashlightController.maxStrength.value)
        if (current == next) return false
        FlashlightController.flushStrength(next)
        feedback()
        return true
    }
    return IslandDragActions(
        accessibilityActions = listOf(
            CustomAccessibilityAction("Increase brightness") { adjustBrightness(1) },
            CustomAccessibilityAction("Decrease brightness") { adjustBrightness(-1) },
        ),
        onStart = { applied = FlashlightController.torchStrength.value },
        onHorizontal = { distance ->
            if (!adjusting) {
                adjusting = true
                repeater.start(distance)
            } else repeater.update(distance)
        },
        onFinish = {
            if (adjusting) {
                repeater.stop()
                FlashlightController.flushStrength(applied)
                adjusting = false
            }
        },
    )
}

@Composable
internal fun Modifier.islandDragGestures(
    identity: Any,
    enabled: Boolean,
    stretch: Animatable<Float, AnimationVector1D>,
    maxStretchPx: Float,
    verticalPull: IslandPull,
    density: Float,
    actions: IslandDragActions,
): Modifier {
    val currentActions by rememberUpdatedState(actions)
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalIslandReducedMotion.current
    val scope = rememberCoroutineScope()
    val accessible = if (enabled && actions.accessibilityActions.isNotEmpty()) {
        semantics { customActions = actions.accessibilityActions }
    } else this
    return accessible.pointerInput(identity, enabled, reducedMotion) {
        if (!enabled) return@pointerInput
        var session = currentActions
        var x = 0f
        var y = 0f
        var direction = Offset.Zero
        var axis: IslandSwipeAxis? = null
        var dragging = false
        var ticked = false
        val tracker = VelocityTracker()
        fun canSwipe() = axis == IslandSwipeAxis.HORIZONTAL && session.onSwipe != null &&
            (x > 0f || session.canSwipeLeft) && abs(x) > COMPACT_SIDE_SWIPE_THRESHOLD_DP * density
        fun canSwipeDown() = axis == IslandSwipeAxis.VERTICAL && session.onDown != null &&
            isCameraDotSwipeDown(0f, y, density, OverlayPreferences.swipeDownSensitivityFlow.value)
        fun canDismiss() = axis == IslandSwipeAxis.VERTICAL && session.onUp != null && y < -20f * density
        fun finish(velocity: Velocity = Velocity.Zero) {
            if (!dragging) return
            dragging = false
            if (axis == IslandSwipeAxis.HORIZONTAL) session.onSwipeRelease?.invoke(velocity.x)
            session.onFinish()
            verticalPull.release(velocity.y)
            val stretchVelocity = if (stretch.value != 0f && abs(x * 0.24f) < maxStretchPx) velocity.x * 0.24f else 0f
            scope.launch {
                stretch.animateTo(0f, LarpMotion.islandSettleSpring(), initialVelocity = stretchVelocity)
            }
        }
        try {
            detectDragGestures(
                orientationLock = null,
                onDragStart = { down, slopChange, overSlop ->
                    tracker.resetTracking()
                    tracker.addPointerInputChange(down)
                    session = currentActions
                    x = 0f
                    y = 0f
                    direction = slopChange.position - down.position - overSlop
                    axis = null
                    dragging = true
                    ticked = false
                    session.onStart()
                },
                onDragEnd = { up ->
                    tracker.addPointerInputChange(up)
                    val velocity = tracker.calculateVelocity()
                    when {
                        canSwipe() ->
                            session.onSwipe?.invoke(x > 0f, velocity.x)
                        canSwipeDown() -> session.onDown?.invoke()
                        canDismiss() -> session.onUp?.invoke()
                    }
                    finish(velocity)
                },
                onDragCancel = { finish() },
                onDrag = { change, amount ->
                    tracker.addPointerInputChange(change)
                    x += amount.x
                    y += amount.y
                    direction += amount
                    if (axis == null) {
                        axis = compactIslandSwipeAxis(
                            direction.x, direction.y, viewConfiguration.touchSlop,
                            canSwipeDown = session.onDown != null,
                        )
                    }
                    val horizontal = axis == IslandSwipeAxis.HORIZONTAL
                    if (!ticked && OverlayPreferences.hapticModeFlow.value == OverlayPreferences.HapticMode.PLAYFUL &&
                        (canSwipe() || canSwipeDown() || canDismiss())
                    ) {
                        ticked = true
                        haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                    }
                    if (!reducedMotion) {
                        val stretchPx = if (horizontal && session.stretchOnSwipe) {
                            (x * 0.24f).coerceIn(-maxStretchPx, maxStretchPx)
                        } else 0f
                        scope.launch { stretch.snapTo(stretchPx) }
                        if (horizontal) session.onSwipePull?.invoke(x)
                        val vertical = axis == IslandSwipeAxis.VERTICAL
                        val supported = (y < 0f && session.onUp != null) || (y > 0f && session.onDown != null)
                        verticalPull.drag(if (vertical && supported) y else 0f)
                    }
                    if (horizontal) {
                        change.consume()
                        session.onHorizontal?.invoke(x)
                    }
                },
            )
        } finally {
            finish()
        }
    }
}

internal val expandedIslandSwipeThreshold = 24.dp

/** Travel is cumulative since touch slop, measured from the frame caught by the finger. */
internal fun islandSwipeReveal(start: Float, revealTravel: Float, fullTravel: Float): Float =
    (start + revealTravel / fullTravel.coerceAtLeast(1f)).coerceIn(0f, 1f)

internal fun islandSwipeProgressVelocity(velocity: Float, travel: Float): Float =
    (velocity / travel.coerceAtLeast(1f)).coerceIn(-8f, 8f)

@Composable
internal fun rememberIslandPanelReveal(
    open: Boolean,
    pullDistance: Float?,
    fullTravel: Float,
    releaseVelocity: Float,
): Float {
    val target = if (open) 1f else 0f
    val progress = remember { Animatable(target) }
    val reducedMotion = LocalIslandReducedMotion.current
    // Follow the pointer directly. Keep the last displayed sample until the
    // release spring has taken ownership, even if the gesture was interrupted.
    var lastPull by remember { mutableStateOf<Float?>(null) }
    var displayed by remember { mutableFloatStateOf(target) }
    val pulled = pullDistance?.let { distance ->
        // The spring can already be one frame ahead when the new pull is composed.
        val start = remember { displayed }
        islandSwipeReveal(start, distance, fullTravel)
    }
    val reveal = (pulled ?: lastPull ?: progress.value).coerceIn(0f, 1f)
    SideEffect {
        displayed = reveal
        if (pulled != null) lastPull = pulled
    }
    LaunchedEffect(target, pulled != null, reducedMotion) {
        if (pulled != null) return@LaunchedEffect
        val start = lastPull
        if (start != null) progress.snapTo(start)
        lastPull = null
        if (reducedMotion) progress.snapTo(target)
        else if (progress.value != target) {
            val velocity = if (start != null) islandSwipeProgressVelocity(releaseVelocity, fullTravel) else progress.velocity
            progress.animateTo(target, LarpMotion.islandResize(), initialVelocity = velocity)
        }
    }
    return reveal
}

internal fun compactSwipeScaleY(travel: Float, height: Float, attachedEdge: CutoutEdge?): Float {
    val stretch = when (attachedEdge) {
        CutoutEdge.TOP -> travel
        CutoutEdge.BOTTOM -> -travel
        else -> abs(travel)
    }
    return (1f + stretch / height.coerceAtLeast(1f)).coerceAtLeast(0.65f)
}

internal fun compactSwipePivotY(
    travel: Float,
    height: Float,
    edgeExtension: Float = 0f,
    attachedEdge: CutoutEdge? = null,
): Float = when (attachedEdge) {
    CutoutEdge.TOP -> -edgeExtension / height.coerceAtLeast(1f)
    CutoutEdge.BOTTOM -> 1f + edgeExtension / height.coerceAtLeast(1f)
    else -> if (travel > 0f) 0f else 1f
}

private const val compactSwipePivotThreshold = 0.01f

private fun compactSwipePivotX(horizontal: Float): Float = when {
    horizontal > compactSwipePivotThreshold -> 0f
    horizontal < -compactSwipePivotThreshold -> 1f
    else -> 0.5f
}

internal fun compactSwipeWingOffset(width: Float, horizontal: Float, strength: Float, rightEdge: Boolean): Float {
    val edge = if (rightEdge) 1f else 0f
    return (edge - compactSwipePivotX(horizontal)) * width * abs(horizontal) * strength
}

internal val LocalCompactWingSwipeOffset = staticCompositionLocalOf<((rightEdge: Boolean) -> Float)?> { null }

@Composable
internal fun Modifier.swipeAnchoredWing(
    placement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    trailing: Boolean,
): Modifier {
    val offset = LocalCompactWingSwipeOffset.current ?: return islandSpread()
    val usesEndEdge = when (placement) {
        CompactWingPlacement.SPLIT -> trailing
        CompactWingPlacement.LEADING -> false
        CompactWingPlacement.TRAILING -> true
    }
    val rightEdge = usesEndEdge == (LocalLayoutDirection.current == LayoutDirection.Ltr)
    return graphicsLayer { translationX = offset(rightEdge) }
}

@Composable
internal fun Modifier.swipeAnchoredBubbleCenter(): Modifier {
    val offset = LocalCompactWingSwipeOffset.current ?: return this
    return graphicsLayer { translationX = (offset(false) + offset(true)) / 2f }
}

internal fun GraphicsLayerScope.applyCompactSwipeStretch(
    horizontal: Float,
    horizontalStrength: Float,
    vertical: Float,
    edge: CutoutEdge?,
    edgeExtension: Dp,
    pinToEdge: Boolean = false,
    baseScale: ScaleFactor = ScaleFactor(1f, 1f),
    inverse: Boolean = false,
    leanPivotX: Float = 0.5f,
    leanPivotY: Float = 0.5f,
) {
    val primarySwipeScaleX = 1f + abs(horizontal) * horizontalStrength
    val primarySwipeScaleY = compactSwipeScaleY(vertical, size.height, edge)
    // Incompressible fluid volume conservation: stretching one axis gently narrows the perpendicular axis.
    val swipeScaleX = primarySwipeScaleX * incompressibleCrossAxisScale(primarySwipeScaleY, coupling = 0.28f)
    val swipeScaleY = primarySwipeScaleY * incompressibleCrossAxisScale(primarySwipeScaleX, coupling = 0.34f)
    scaleX = if (inverse) 1f / swipeScaleX else baseScale.scaleX * swipeScaleX
    scaleY = if (inverse) 1f / swipeScaleY else baseScale.scaleY * swipeScaleY
    val extension = edgeExtension.toPx()
    val pivot = when {
        abs(horizontal) > compactSwipePivotThreshold -> TransformOrigin(compactSwipePivotX(horizontal), 0.5f)
        vertical != 0f -> TransformOrigin(
            0.5f, compactSwipePivotY(vertical, size.height, extension, edge.takeUnless { pinToEdge }),
        )
        else -> TransformOrigin(leanPivotX, leanPivotY)
    }
    transformOrigin = if (pinToEdge) when (edge) {
        CutoutEdge.TOP -> TransformOrigin(pivot.pivotFractionX, -extension / size.height.coerceAtLeast(1f))
        CutoutEdge.BOTTOM -> TransformOrigin(pivot.pivotFractionX, 1f + extension / size.height.coerceAtLeast(1f))
        CutoutEdge.LEFT -> TransformOrigin(-extension / size.width.coerceAtLeast(1f), pivot.pivotFractionY)
        CutoutEdge.RIGHT -> TransformOrigin(1f + extension / size.width.coerceAtLeast(1f), pivot.pivotFractionY)
        null -> pivot
    } else pivot
}

/** Commit on release so pulling back inside the threshold cancels the gesture. */
@Composable
internal fun Modifier.expandedIslandVerticalGestures(
    identity: Any,
    enabled: Boolean,
    onCollapse: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    onPull: ((Float) -> Unit)? = null,
    onRelease: ((collapsed: Boolean, velocity: Float) -> Unit)? = null,
): Modifier {
    val currentCollapse by rememberUpdatedState(onCollapse)
    val currentSwipeDown by rememberUpdatedState(onSwipeDown)
    val currentPull by rememberUpdatedState(onPull)
    val currentRelease by rememberUpdatedState(onRelease)
    val density = LocalDensity.current.density
    val canSwipe = enabled && (onCollapse != null || onSwipeDown != null)
    return pointerInput(identity, canSwipe, density) {
        if (!canSwipe) return@pointerInput
        var totalDragY = 0f
        val thresholdPx = expandedIslandSwipeThreshold.toPx()
        detectIslandAxisDrag(
            axis = IslandSwipeAxis.VERTICAL,
            onStart = { totalDragY = 0f },
            onEnd = { velocity ->
                val collapse = currentCollapse.takeIf { totalDragY <= -thresholdPx }
                when {
                    collapse != null -> collapse()
                    totalDragY >= thresholdPx -> currentSwipeDown?.invoke()
                }
                currentRelease?.invoke(collapse != null, velocity)
            },
            onCancel = { currentRelease?.invoke(false, 0f) },
            onDrag = { distance ->
                totalDragY += distance
                val supported = if (totalDragY > 0f) currentSwipeDown != null else currentCollapse != null
                currentPull?.invoke(if (supported) totalDragY else 0f)
            },
        )
    }
}

@Composable
internal fun rememberIslandPull(
    identity: Any,
    maxTravel: Dp = 36.dp,
    compressNegative: Boolean = true,
): IslandPull {
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalIslandReducedMotion.current
    val maxTravelPx = with(LocalDensity.current) { maxTravel.toPx() }
    return remember(identity, scope, reducedMotion, maxTravelPx, compressNegative) {
        IslandPull(scope, maxTravelPx, reducedMotion, compressNegative)
    }
}

internal class IslandPull(
    private val scope: CoroutineScope,
    private val maxTravel: Float,
    private val reducedMotion: Boolean,
    private val compressNegative: Boolean = true,
) {
    private var offset by mutableFloatStateOf(0f)
    private var settleJob: Job? = null
    val pixels: Float get() = offset
    val maxTravelPx: Float get() = maxTravel
    var releaseVelocity by mutableFloatStateOf(0f)
        private set
    var distance by mutableFloatStateOf(0f)
        private set

    fun drag(distance: Float) {
        if (reducedMotion) return
        this.distance = distance
        releaseVelocity = 0f
        settleJob?.cancel()
        // Apple Pan physics: compressing toward the bezel resists ~4x stiffer than stretching outward.
        offset = asymmetricRubberbandOffset(distance, maxTravel, compressNegative)
    }

    fun resistedVelocity(velocity: Float): Float {
        // A resisted offset moves less than the pointer itself near the travel limit.
        return velocity * asymmetricRubberbandVelocityRatio(distance, maxTravel, compressNegative)
    }

    fun release(velocity: Float = 0f) {
        releaseVelocity = velocity
        val initialVelocity = resistedVelocity(velocity)
        distance = 0f
        if (offset == 0f) return
        settleJob?.cancel()
        settleJob = scope.launch {
            Animatable(offset).animateTo(0f, LarpMotion.islandSettleSpring(), initialVelocity = initialVelocity) { offset = value }
        }
    }
}


@Composable
internal fun Modifier.islandSideSwipe(
    identity: Any?,
    onSwipeLeft: ((Float) -> Unit)?,
    onSwipeRight: ((Float) -> Unit)?,
    threshold: Dp = expandedIslandSwipeThreshold,
    prioritizeOverVerticalScroll: Boolean = false,
    passUnsupportedDirection: Boolean = false,
    onPull: ((Float?) -> Unit)? = null,
    onRelease: ((Float) -> Unit)? = null,
): Modifier {
    val swipeLeft by rememberUpdatedState(onSwipeLeft)
    val swipeRight by rememberUpdatedState(onSwipeRight)
    val pull by rememberUpdatedState(onPull)
    val release by rememberUpdatedState(onRelease)
    return pointerInput(identity, onSwipeLeft != null, onSwipeRight != null, threshold, prioritizeOverVerticalScroll, passUnsupportedDirection) {
        if (swipeLeft == null && swipeRight == null) return@pointerInput
        val thresholdPx = threshold.toPx()
        var travel = 0f
        detectIslandAxisDrag(
            axis = IslandSwipeAxis.HORIZONTAL,
            pass = if (prioritizeOverVerticalScroll) PointerEventPass.Initial else PointerEventPass.Main,
            canStart = { distance -> !passUnsupportedDirection || if (distance < 0) swipeLeft != null else swipeRight != null },
            onStart = { travel = 0f },
            onEnd = { velocity ->
                if (travel <= -thresholdPx) swipeLeft?.invoke(velocity)
                if (travel >= thresholdPx) swipeRight?.invoke(velocity)
                release?.invoke(velocity)
            },
            onCancel = { release?.invoke(0f) },
            onDrag = { distance ->
                travel += distance
                val supported = if (travel < 0f) swipeLeft != null else swipeRight != null
                pull?.invoke(travel.takeIf { supported })
            },
        )
    }
}

/** Both axes use the same slop decision before consuming movement. */
private suspend fun PointerInputScope.detectIslandAxisDrag(
    axis: IslandSwipeAxis,
    pass: PointerEventPass = PointerEventPass.Main,
    canStart: (Float) -> Boolean = { true },
    onStart: () -> Unit,
    onEnd: (Float) -> Unit,
    onCancel: () -> Unit,
    onDrag: (Float) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = pass)
    val slop = viewConfiguration.touchSlop
    val tracker = VelocityTracker()
    tracker.addPointerInputChange(down)
    var travel = Offset.Zero
    var dragging = false
    fun Offset.alongAxis() = if (axis == IslandSwipeAxis.HORIZONTAL) x else y
    try {
        while (true) {
            val change = awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id } ?: break
            if (change.isConsumed) break
            tracker.addPointerInputChange(change)
            if (!change.pressed) {
                if (dragging) {
                    dragging = false
                    val velocity = tracker.calculateVelocity()
                    onEnd(if (axis == IslandSwipeAxis.HORIZONTAL) velocity.x else velocity.y)
                }
                break
            }
            val delta = change.positionChange()
            if (dragging) {
                change.consume()
                if (delta.alongAxis() != 0f) onDrag(delta.alongAxis())
                continue
            }
            travel += delta
            val startedAxis = islandSwipeAxis(travel.x, travel.y, slop) ?: continue
            if (startedAxis != axis || !canStart(travel.alongAxis())) break
            dragging = true
            change.consume()
            onStart()
            val distance = travel.alongAxis()
            onDrag(distance.sign * (abs(distance) - slop).coerceAtLeast(0f))
        }
    } finally {
        if (dragging) onCancel()
    }
}
