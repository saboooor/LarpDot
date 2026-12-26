package ca.saboor.larpdot.ui.overlay

import android.os.SystemClock
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.launch
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion

/** Common interaction contract for every island, regardless of content or stack slot. */
data class IslandModel(
    val type: IslandType,
    val onActivate: () -> Unit,
    val onHold: () -> Unit = onActivate,
    val presentation: IslandPresentation = IslandPresentation(),
) {
    fun tap(tapToExpand: Boolean, expand: () -> Unit) {
        if (tapToExpand) expand() else onActivate()
    }

    fun hold(tapToExpand: Boolean, expand: () -> Unit) {
        if (tapToExpand) onHold() else expand()
    }
}

/** Runs an island's single-tap action, falling back to expanding the island if no tap action exists. */
internal fun activateOrExpand(action: () -> Boolean, expand: () -> Unit) {
    if (!action()) expand()
}

/**
 * Resolves the next secondary mini-pill visibility after a horizontal swipe.
 * Swiping right shows right-side info; when already shown, swiping left (or right again) hides it.
 */
internal fun nextSecondaryMiniPillState(
    isMiniPill: Boolean,
    canShowMiniPill: Boolean,
    swipeRight: Boolean,
): Boolean? = when {
    !isMiniPill && canShowMiniPill && swipeRight -> true
    isMiniPill -> false
    else -> null
}

/** True when horizontal swipes on a secondary bubble should skip music tracks instead of toggling mini-pill info. */
internal fun shouldUseMusicSwipeOnSecondaryBubble(
    type: IslandType,
    isMusicActive: Boolean,
    overrideEnabled: Boolean,
): Boolean = type == IslandType.MEDIA && isMusicActive && overrideEnabled

/** True when the user configured this island to always display its right-side info in a secondary bubble. */
internal fun isSlotAlwaysShowingSecondaryInfo(
    slot: IslandSlot,
    activity: ca.saboor.larpdot.notification.NotificationActivityInfo?,
    customIsland: ca.saboor.larpdot.service.CustomIsland?,
    musicAlwaysShow: Boolean,
    flashlightAlwaysShow: Boolean,
    activitySettings: ca.saboor.larpdot.notification.NotificationActivitySettings,
): Boolean = when (slot.type) {
    IslandType.MEDIA -> musicAlwaysShow
    IslandType.FLASHLIGHT -> flashlightAlwaysShow
    IslandType.NOTIFICATION_ACTIVITY -> activity != null && activitySettings.alwaysShowsSecondaryInfo(activity)
    IslandType.CUSTOM -> customIsland?.alwaysShowSecondaryInfo == true
}

/** True when this island's right-wing content is considered non-essential and may collapse for secondary bubbles. */
internal fun isIslandRightWingCollapsible(
    type: IslandType,
    activity: ca.saboor.larpdot.notification.NotificationActivityInfo?,
    customIsland: ca.saboor.larpdot.service.CustomIsland?,
    musicCollapseRightWing: Boolean,
    flashlightCollapseRightWing: Boolean,
    activitySettings: ca.saboor.larpdot.notification.NotificationActivitySettings,
): Boolean = when (type) {
    IslandType.MEDIA -> musicCollapseRightWing
    IslandType.FLASHLIGHT -> flashlightCollapseRightWing
    IslandType.NOTIFICATION_ACTIVITY -> activity != null && activitySettings.collapsesRightWing(activity)
    IslandType.CUSTOM -> customIsland?.collapseRightWing == true
}

/** Observe without consuming events, so buttons, sliders and swipes keep their own gestures. */
@Composable
internal fun rememberIslandPressFeedback(
    identity: Any,
    enabled: Boolean = true,
    pressedScale: Float,
    pressDurationMs: Int,
    idlePulseScale: () -> ScaleFactor = { ScaleFactor(1f, 1f) },
    maxLeanX: Float = 2.2f,
    maxLeanY: Float = 1.4f,
): IslandPressFeedback {
    val animatePress = enabled && !LocalIslandReducedMotion.current
    var pressStart by remember(identity, animatePress) { mutableStateOf<Long?>(null) }
    val pressed = pressStart != null
    val livePulse by rememberUpdatedState(idlePulseScale)
    var pulseAtDown by remember(identity, animatePress) { mutableStateOf(ScaleFactor(1f, 1f)) }
    var targetNormX by remember(identity, animatePress) { mutableFloatStateOf(0f) }
    var targetNormY by remember(identity, animatePress) { mutableFloatStateOf(0f) }
    val scaleAnim = remember(identity) { Animatable(1f) }
    val leanXAnim = remember(identity) { Animatable(0f) }
    val leanYAnim = remember(identity) { Animatable(0f) }
    val touchNormXAnim = remember(identity) { Animatable(0f) }
    val touchNormYAnim = remember(identity) { Animatable(0f) }

    LaunchedEffect(pressStart, pressDurationMs, pressedScale, animatePress) {
        val startedAt = pressStart
        if (!animatePress) {
            scaleAnim.snapTo(1f)
            leanXAnim.snapTo(0f)
            leanYAnim.snapTo(0f)
            touchNormXAnim.snapTo(0f)
            touchNormYAnim.snapTo(0f)
        } else if (startedAt != null) {
            // The gesture timeout uses elapsed time. A late first frame should catch up.
            val initialScale = scaleAnim.value
            var progress: Float
            do {
                progress = withFrameNanos {
                    ((SystemClock.uptimeMillis() - startedAt).toFloat() / pressDurationMs.coerceAtLeast(1))
                        .coerceIn(0f, 1f)
                }
                scaleAnim.snapTo(androidx.compose.ui.util.lerp(initialScale, pressedScale, progress))
            } while (progress < 1f)
        } else {
            scaleAnim.animateTo(targetValue = 1f, animationSpec = LarpMotion.islandSettleSpring())
        }
    }

    LaunchedEffect(pressed, targetNormX, targetNormY, maxLeanX, maxLeanY, animatePress) {
        if (!animatePress) return@LaunchedEffect
        val goalX = if (pressed) targetNormX * maxLeanX else 0f
        val goalY = if (pressed) targetNormY * maxLeanY else 0f
        val goalNormX = if (pressed) targetNormX else 0f
        val goalNormY = if (pressed) targetNormY else 0f
        val spec = if (pressed) LarpMotion.press else LarpMotion.islandSettleSpring()
        launch { leanXAnim.animateTo(goalX, spec) }
        launch { leanYAnim.animateTo(goalY, spec) }
        launch { touchNormXAnim.animateTo(goalNormX, spec) }
        launch { touchNormYAnim.animateTo(goalNormY, spec) }
    }

    val modifier = Modifier.pointerInput(identity, animatePress) {
        if (animatePress) awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val initialNorm = computeTouchLeanNormalized(down.position, size)
            targetNormX = initialNorm.x
            targetNormY = initialNorm.y
            pulseAtDown = livePulse()
            pressStart = SystemClock.uptimeMillis()
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val movedNorm = computeTouchLeanNormalized(change.position, size)
                    targetNormX = movedNorm.x
                    targetNormY = movedNorm.y
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                } while (event.changes.any { it.pressed })
            } finally {
                pressStart = null
            }
        }
    }
    val scaleState = remember(scaleAnim) { scaleAnim.asState() }
    val leanXState = remember(leanXAnim) { leanXAnim.asState() }
    val leanYState = remember(leanYAnim) { leanYAnim.asState() }
    val touchNormXState = remember(touchNormXAnim) { touchNormXAnim.asState() }
    val touchNormYState = remember(touchNormYAnim) { touchNormYAnim.asState() }
    return remember(scaleState, leanXState, leanYState, touchNormXState, touchNormYState, modifier, pressedScale) {
        IslandPressFeedback(
            scaleState = scaleState,
            // Freeze the current beat on touch-down. Blend its contribution out as
            // the hold grows, so the final scale exactly matches the expansion.
            renderedScale = {
                val scale = scaleState.value
                val pulse = if (pressStart != null) pulseAtDown else livePulse()
                val weight = if (pressedScale > 1f) {
                    ((pressedScale - scale) / (pressedScale - 1f)).coerceIn(0f, 1f)
                } else 0f
                ScaleFactor(
                    scale + (pulse.scaleX - 1f) * weight,
                    scale + (pulse.scaleY - 1f) * weight,
                )
            },
            modifier = modifier,
            leanXState = leanXState,
            leanYState = leanYState,
            touchNormXState = touchNormXState,
            touchNormYState = touchNormYState,
        )
    }
}

internal data class IslandPressFeedback(
    val scaleState: State<Float>,
    val renderedScale: () -> ScaleFactor,
    val modifier: Modifier,
    val leanXState: State<Float> = mutableFloatStateOf(0f),
    val leanYState: State<Float> = mutableFloatStateOf(0f),
    val touchNormXState: State<Float> = mutableFloatStateOf(0f),
    val touchNormYState: State<Float> = mutableFloatStateOf(0f),
)

internal enum class IslandPressOutcome {
    NONE,
    TAP,
    HOLD,
}

/**
 * Classifies a compact island / secondary bubble press.
 * - Reaching [holdDurationMs] (by timeout or pointer event timestamp) always produces [IslandPressOutcome.HOLD].
 * - Releasing near the hold threshold (when [holdDurationMs] >= 260ms) cancels instead of misfiring [IslandPressOutcome.TAP].
 */
internal fun classifyIslandPressOutcome(
    pressDurationMs: Long,
    holdDurationMs: Long,
    timedOut: Boolean,
    cancelled: Boolean,
): IslandPressOutcome {
    if (cancelled) return IslandPressOutcome.NONE
    val safeHoldMs = holdDurationMs.coerceAtLeast(1L)
    if (timedOut || pressDurationMs >= safeHoldMs) return IslandPressOutcome.HOLD
    val maxTapMs = if (safeHoldMs >= 260L) {
        minOf(safeHoldMs - 1L, maxOf(190L, (safeHoldMs * 0.68f).toLong()))
    } else {
        safeHoldMs - 1L
    }
    return if (pressDurationMs <= maxTapMs) IslandPressOutcome.TAP else IslandPressOutcome.NONE
}

/** One tap/hold implementation for every slot. Single-coroutine timeout ensures a hold never races with tap. */
@Composable
internal fun Modifier.islandTapGestures(
    identity: Any,
    enabled: Boolean,
    tapToExpand: Boolean,
    holdDurationMs: Int = OverlayPreferences.DEFAULT_HOLD_TO_EXPAND_DURATION_MS,
    model: IslandModel,
    onExpand: () -> Unit,
    onHoldExpand: () -> Unit = onExpand,
    onPress: () -> Unit = {},
    activateLabel: String = when (model.type) {
        IslandType.MEDIA -> "Open music player"
        IslandType.FLASHLIGHT -> "Toggle flashlight"
        IslandType.NOTIFICATION_ACTIVITY -> "Open activity"
        IslandType.CUSTOM -> "Run island action"
    },
    expandLabel: String = "Expand island",
): Modifier {
    val view = LocalView.current
    val hapticMode by OverlayPreferences.hapticModeFlow.collectAsState()
    val currentModel by rememberUpdatedState(model)
    val currentExpand by rememberUpdatedState(onExpand)
    val currentHoldExpand by rememberUpdatedState(onHoldExpand)
    val feedback by rememberUpdatedState(LocalHapticFeedback.current)
    val currentPress by rememberUpdatedState(onPress)
    val currentHoldDurationMs by rememberUpdatedState(holdDurationMs)
    val accessible = if (enabled) semantics(mergeDescendants = true) {
        onClick(label = if (tapToExpand) expandLabel else activateLabel) {
            currentModel.tap(tapToExpand, currentExpand)
            true
        }
        onLongClick(label = if (tapToExpand) activateLabel else expandLabel) {
            currentModel.hold(tapToExpand, currentExpand)
            true
        }
    } else this
    return accessible.pointerInput(identity, enabled, tapToExpand, hapticMode) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true)
            down.consume()
            val holdTimeoutMs = currentHoldDurationMs.toLong().coerceAtLeast(1L)
            val deadline = SystemClock.uptimeMillis() + holdTimeoutMs
            currentPress()
            var timedOut = false
            var cancelled = false
            val stopRamp = if (hapticMode == OverlayPreferences.HapticMode.PLAYFUL) {
                view.startPlayfulHold(deadline)
            } else null
            fun tick() {
                if (stopRamp == null) feedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
            }
            val up = try {
                // Motor setup and the gesture share the same hold budget.
                val remaining = if (stopRamp == null) holdTimeoutMs else (deadline - SystemClock.uptimeMillis()).coerceAtLeast(1L)
                withTimeout(remaining) {
                    waitForUpOrCancellation().also { if (it == null) cancelled = true }
                }
            } catch (_: PointerEventTimeoutCancellationException) {
                timedOut = true
                null
            } finally {
                stopRamp?.invoke()
            }
            val pressDurationMs = if (up != null) {
                (up.uptimeMillis - down.uptimeMillis).coerceAtLeast(0L)
            } else {
                holdTimeoutMs
            }
            when (
                classifyIslandPressOutcome(
                    pressDurationMs = pressDurationMs,
                    holdDurationMs = holdTimeoutMs,
                    timedOut = timedOut,
                    cancelled = cancelled,
                )
            ) {
                IslandPressOutcome.HOLD -> {
                    up?.consume()
                    if (!tapToExpand || currentModel.type != IslandType.FLASHLIGHT) tick()
                    currentModel.hold(tapToExpand, currentHoldExpand)
                    if (timedOut) {
                        waitForUpOrCancellation()?.consume()
                    }
                }
                IslandPressOutcome.TAP -> {
                    up?.consume()
                    if (tapToExpand || currentModel.type != IslandType.FLASHLIGHT) tick()
                    currentModel.tap(tapToExpand, currentExpand)
                }
                IslandPressOutcome.NONE -> Unit
            }
        }
    }
}
