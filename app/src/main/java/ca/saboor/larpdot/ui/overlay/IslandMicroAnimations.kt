package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.ui.theme.islandAnimationDurationMultiplier
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal const val TIMER_URGENCY_THRESHOLD_MS = 10_000L

internal enum class StatusIconMotionKind {
    NONE,
    BELL_SWING,
    CRESCENT_TILT,
    SILENT_SETTLE,
}

internal fun classifyStatusIconMotion(activity: NotificationActivityInfo?): StatusIconMotionKind {
    if (activity == null) return StatusIconMotionKind.NONE
    return when (activity.kind) {
        NotificationActivityKind.SOUND_MODE -> when {
            activity.title.contains("Silent", ignoreCase = true) -> StatusIconMotionKind.SILENT_SETTLE
            activity.title.contains("Vibrate", ignoreCase = true) -> StatusIconMotionKind.NONE
            else -> StatusIconMotionKind.BELL_SWING
        }
        NotificationActivityKind.DND -> {
            if (activity.isDndActive) StatusIconMotionKind.CRESCENT_TILT else StatusIconMotionKind.NONE
        }
        else -> StatusIconMotionKind.NONE
    }
}

internal fun isTimerUrgent(
    chronometerBaseElapsedRealtime: Long?,
    countsDown: Boolean,
    nowElapsedRealtime: Long,
): Boolean {
    if (!countsDown || chronometerBaseElapsedRealtime == null) return false
    val remaining = chronometerBaseElapsedRealtime - nowElapsedRealtime
    return remaining in 1L..TIMER_URGENCY_THRESHOLD_MS
}

/**
 * Computes the Material 3 Expressive corner radius for the Play/Pause button: slightly rounder
 * when paused and crisper rounded-square while playing, anchored to the user's configured radius.
 */
internal fun resolveExpressivePlayCornerDp(
    isPlaying: Boolean,
    configuredRadiusDp: Float,
    buttonHeightDp: Float,
): Float {
    val maxPill = (buttonHeightDp / 2f).coerceAtLeast(8f)
    val base = configuredRadiusDp.coerceIn(0f, maxPill)
    return if (isPlaying) {
        (base * 0.72f).coerceIn(6f, maxPill)
    } else {
        (base * 1.18f).coerceIn(base, maxPill)
    }
}

/**
 * Computes a proximity bloom multiplier for brightness step dots near the active flashlight handle.
 */
internal fun computeStepDotBloomFactor(
    tickFraction: Float,
    activeFraction: Float,
    isFlashlightOn: Boolean,
): Float {
    if (!isFlashlightOn) return 1f
    val distance = abs(tickFraction - activeFraction)
    return when {
        distance <= 0.045f -> 1.65f
        distance <= 0.10f -> 1.25f
        else -> 1f
    }
}

/**
 * Tactile spring press-squash modifier that reads pointer down/up on the initial pass so it
 * composes cleanly alongside Material `Button`, `Surface(onClick)`, and `clickable` without
 * consuming touches or triggering layout passes.
 */
internal fun Modifier.islandSpringPress(
    enabled: Boolean = true,
    pressedScale: Float = 0.93f,
): Modifier = if (!enabled) this else composed {
    if (LocalIslandReducedMotion.current || LocalIslandStill.current) return@composed this
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.52f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "island_spring_press",
    )
    this
        .pointerInput(enabled) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pressed = true
                try {
                    waitForUpOrCancellation(pass = PointerEventPass.Initial)
                } finally {
                    pressed = false
                }
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

// Even a short transition would request many frames for a single ambient update.
// Bypass the animation entirely once the lock screen morph has landed.
@Composable
internal fun animateIslandFloat(
    targetValue: Float,
    animationSpec: AnimationSpec<Float>,
    label: String,
): State<Float> = if (isAmbientListAtRest) rememberUpdatedState(targetValue)
    else animateFloatAsState(targetValue, animationSpec, label = label)

@Composable
internal fun <T> IslandAnimatedContent(
    targetState: T,
    transitionSpec: () -> ContentTransform,
    label: String,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    contentKey: (T) -> Any? = { it },
    content: @Composable (T) -> Unit,
) {
    if (isAmbientListAtRest) {
        Box(modifier, contentAlignment = contentAlignment) { content(targetState) }
    } else {
        AnimatedContent(
            targetState, modifier, transitionSpec = { transitionSpec() }, contentAlignment = contentAlignment,
            label = label, contentKey = contentKey,
        ) { content(it) }
    }
}

@Composable
internal fun animateIslandColor(
    targetColor: Color,
    baseDurationMs: Int = 340,
    label: String = "island_color",
): State<Color> {
    if (isAmbientListAtRest) return rememberUpdatedState(targetColor)
    val animationDurationMultiplier = islandAnimationDurationMultiplier()
    val durationMs = (baseDurationMs * animationDurationMultiplier.coerceIn(0.45f, 2.0f))
        .roundToInt()
        .coerceAtLeast(100)
    return animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
        label = label,
    )
}

/**
 * Provides a snappy directional horizontal kick offset (in dp) for Next/Previous skip icons.
 */
@Composable
internal fun rememberDirectionalIconKick(direction: Int): Pair<State<Float>, () -> Unit> {
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalIslandReducedMotion.current || LocalIslandStill.current
    val offset = remember { Animatable(0f) }
    val trigger = remember(direction, reducedMotion) {
        {
            if (!reducedMotion) scope.launch {
                offset.snapTo(0f)
                offset.animateTo(
                    targetValue = 5.5f * if (direction >= 0) 1f else -1f,
                    animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
                )
                offset.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.45f,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
            Unit
        }
    }
    return offset.asState() to trigger
}

/**
 * Expressive one-shot rotation animation for status alert icons (bell pendulum swing on Ring,
 * crescent tilt on Do Not Disturb, subtle tilt settle on Silent).
 */
@Composable
internal fun rememberStatusIconRotation(activity: NotificationActivityInfo?): State<Float> {
    val rotation = remember { Animatable(0f) }
    val motionKind = if (LocalIslandReducedMotion.current || LocalIslandStill.current) StatusIconMotionKind.NONE else classifyStatusIconMotion(activity)
    LaunchedEffect(activity?.key, activity?.postedAtMillis, activity?.title, motionKind) {
        when (motionKind) {
            StatusIconMotionKind.BELL_SWING -> {
                rotation.snapTo(0f)
                for (angle in listOf(16f, -14f, 9f, -5f, 0f)) {
                    rotation.animateTo(
                        targetValue = angle,
                        animationSpec = tween(durationMillis = 72, easing = FastOutSlowInEasing),
                    )
                }
            }
            StatusIconMotionKind.CRESCENT_TILT -> {
                rotation.snapTo(-20f)
                rotation.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.50f,
                        stiffness = Spring.StiffnessLow,
                    ),
                )
            }
            StatusIconMotionKind.SILENT_SETTLE -> {
                rotation.snapTo(-10f)
                rotation.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.55f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
            StatusIconMotionKind.NONE -> {
                if (rotation.value != 0f) rotation.snapTo(0f)
            }
        }
    }
    return rotation.asState()
}

/**
 * Smooth scale + fade transition for swapping island icons and artwork cleanly.
 */
internal fun islandIconSwapTransition(durationMs: Int = 200): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(tween(durationMs, easing = FastOutSlowInEasing)) +
        scaleIn(
            initialScale = 0.78f,
            animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        ),
    initialContentExit = fadeOut(tween((durationMs * 0.7f).roundToInt().coerceAtLeast(60), easing = FastOutSlowInEasing)) +
        scaleOut(targetScale = 0.82f, animationSpec = tween((durationMs * 0.7f).roundToInt().coerceAtLeast(60))),
)

/**
 * Directional slide + scale + fade transition for turn-by-turn navigation maneuver arrows.
 */
internal fun navigationManeuverTransition(durationMs: Int = 230): ContentTransform = ContentTransform(
    targetContentEnter = slideInHorizontally(
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        initialOffsetX = { (it * 0.45f).roundToInt() },
    ) + fadeIn(tween(durationMs, easing = FastOutSlowInEasing)) +
        scaleIn(initialScale = 0.84f, animationSpec = tween(durationMs)),
    initialContentExit = slideOutHorizontally(
        animationSpec = tween((durationMs * 0.75f).roundToInt().coerceAtLeast(70), easing = FastOutSlowInEasing),
        targetOffsetX = { (-it * 0.35f).roundToInt() },
    ) + fadeOut(tween((durationMs * 0.65f).roundToInt().coerceAtLeast(60))),
)
