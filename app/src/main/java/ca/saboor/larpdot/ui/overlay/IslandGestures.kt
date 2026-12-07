package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.service.OverlayPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion

/** Providers supply actions; the common recognizer owns thresholds, cancellation and stretch. */
internal data class IslandDragActions(
    val onStart: () -> Unit = {},
    val onHorizontal: ((Float) -> Unit)? = null,
    val onSwipe: ((Boolean) -> Unit)? = null,
    val onDown: (() -> Unit)? = null,
    val onUp: (() -> Unit)? = null,
    val onFinish: () -> Unit = {},
    val accessibilityActions: List<CustomAccessibilityAction> = emptyList(),
)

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
    density: Float,
    actions: IslandDragActions,
): Modifier {
    val currentActions by rememberUpdatedState(actions)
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
        var triggered = false
        fun finish() {
            session.onFinish()
            scope.launch { stretch.animateTo(0f, LarpMotion.release) }
        }
        try {
            detectDragGestures(
                onDragStart = {
                    session = currentActions
                    x = 0f
                    y = 0f
                    triggered = false
                    session.onStart()
                },
                onDragEnd = { finish() },
                onDragCancel = { finish() },
                onDrag = { change, amount ->
                    x += amount.x
                    y += amount.y
                    if (!reducedMotion && abs(x) > abs(y)) {
                        val damped = (x * 0.10f).coerceIn(-maxStretchPx, maxStretchPx)
                        scope.launch { stretch.snapTo(damped) }
                    }
                    if (abs(x) > abs(y) * 1.3f) {
                        change.consume()
                        if (!triggered) {
                            session.onHorizontal?.invoke(x)
                            if (session.onSwipe != null && abs(x) > 28f * density) {
                                triggered = true
                                session.onSwipe?.invoke(x > 0f)
                            }
                        }
                    } else if (!triggered && isCameraDotSwipeDown(x, y, density, OverlayPreferences.swipeDownSensitivityFlow.value) && session.onDown != null) {
                        triggered = true
                        change.consume()
                        session.onDown?.invoke()
                    } else if (!triggered && y < -20f * density && -y > abs(x) * 1.3f && session.onUp != null) {
                        triggered = true
                        change.consume()
                        session.onUp?.invoke()
                    }
                },
            )
        } finally {
            finish()
        }
    }
}

internal val expandedIslandSwipeThreshold = 24.dp

/** Commit on release so pulling back inside the threshold cancels the gesture. */
@Composable
internal fun Modifier.expandedIslandVerticalGestures(
    identity: Any,
    enabled: Boolean,
    onCollapse: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    onPull: ((Float) -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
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
        detectVerticalDragGestures(
            onDragStart = { totalDragY = 0f },
            onDragEnd = {
                when {
                    totalDragY <= -thresholdPx -> currentCollapse?.invoke()
                    totalDragY >= thresholdPx -> currentSwipeDown?.invoke()
                }
                currentRelease?.invoke()
            },
            onDragCancel = { currentRelease?.invoke() },
            onVerticalDrag = { _, dragAmount ->
                totalDragY += dragAmount
                val supported = if (totalDragY > 0f) currentSwipeDown != null else currentCollapse != null
                currentPull?.invoke(if (supported) totalDragY else 0f)
            },
        )
    }
}

@Composable
internal fun rememberVerticalIslandPull(identity: Any): VerticalIslandPull {
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalIslandReducedMotion.current
    val maxTravel = with(LocalDensity.current) { 36.dp.toPx() }
    return remember(identity, scope, reducedMotion, maxTravel) {
        VerticalIslandPull(scope, maxTravel, reducedMotion)
    }
}

internal class VerticalIslandPull(
    private val scope: CoroutineScope,
    private val maxTravel: Float,
    private val reducedMotion: Boolean,
) {
    private var offset by mutableFloatStateOf(0f)
    private var settleJob: Job? = null
    val pixels: Float get() = offset

    fun drag(distance: Float) {
        if (reducedMotion) return
        settleJob?.cancel()
        // Increase resistance as the shell moves farther from its resting size.
        offset = maxTravel * distance / (maxTravel + abs(distance))
    }

    fun release() {
        if (offset == 0f) return
        settleJob?.cancel()
        settleJob = scope.launch {
            Animatable(offset).animateTo(0f, LarpMotion.release) { offset = value }
        }
    }
}


@Composable
internal fun Modifier.activitySideSwipe(
    identity: Any?,
    onReveal: (() -> Unit)?,
    onHide: (() -> Unit)?,
): Modifier {
    val reveal by rememberUpdatedState(onReveal)
    val hide by rememberUpdatedState(onHide)
    return pointerInput(identity, onReveal != null, onHide != null) {
        if (reveal == null && hide == null) return@pointerInput
        val threshold = 24.dp.toPx()
        var travel = 0f
        detectHorizontalDragGestures(
            onDragStart = { travel = 0f },
            onDragEnd = {
                if (travel <= -threshold) reveal?.invoke()
                if (travel >= threshold) hide?.invoke()
            },
            onHorizontalDrag = { _, distance -> travel += distance },
        )
    }
}
