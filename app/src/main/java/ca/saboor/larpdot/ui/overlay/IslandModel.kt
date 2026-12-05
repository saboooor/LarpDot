package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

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
    pressedScale: Float = 1.035f,
    pressDurationMs: Int? = null,
): IslandPressFeedback {
    var pressed by remember(identity, enabled) { mutableStateOf(false) }
    val scaleAnim = remember(identity) { Animatable(1f) }
    LaunchedEffect(pressed, pressDurationMs, pressedScale) {
        if (pressed) {
            if (pressDurationMs != null) {
                // Compensate for system animator scale so press growth matches the real hold timer 1:1.
                val scaleFactor = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                val adjustedMs = if (scaleFactor > 0f) (pressDurationMs / scaleFactor).roundToInt() else 0
                scaleAnim.animateTo(
                    targetValue = pressedScale,
                    animationSpec = tween(durationMillis = adjustedMs.coerceAtLeast(1), easing = LinearEasing),
                )
            } else {
                scaleAnim.animateTo(targetValue = pressedScale, animationSpec = LarpMotion.press)
            }
        } else {
            scaleAnim.animateTo(targetValue = 1f, animationSpec = LarpMotion.release)
        }
    }
    val modifier = Modifier.pointerInput(identity, enabled) {
        if (enabled) awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            pressed = true
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
            } finally {
                pressed = false
            }
        }
    }
    val scaleState = remember(scaleAnim) { scaleAnim.asState() }
    return remember(scaleState, modifier) { IslandPressFeedback(scaleState, modifier) }
}

internal data class IslandPressFeedback(val scaleState: State<Float>, val modifier: Modifier) {
    val scale: Float get() = scaleState.value
}

/** One tap/hold implementation for every slot. A completed hold never also fires a tap. */
@Composable
internal fun Modifier.islandTapGestures(
    identity: Any,
    enabled: Boolean,
    tapToExpand: Boolean,
    holdDurationMs: Int = OverlayPreferences.DEFAULT_HOLD_TO_EXPAND_DURATION_MS,
    model: IslandModel,
    onExpand: () -> Unit,
    onFeedback: () -> Unit,
    onPress: () -> Unit = {},
): Modifier {
    val currentModel by rememberUpdatedState(model)
    val currentExpand by rememberUpdatedState(onExpand)
    val currentFeedback by rememberUpdatedState(onFeedback)
    val currentPress by rememberUpdatedState(onPress)
    val currentHoldDurationMs by rememberUpdatedState(holdDurationMs)
    return pointerInput(identity, enabled, tapToExpand) {
        if (enabled) {
            var held = false
            detectTapGestures(
                onPress = {
                    held = false
                    currentPress()
                    kotlinx.coroutines.coroutineScope {
                        val holdJob = launch {
                            kotlinx.coroutines.delay(currentHoldDurationMs.toLong())
                            held = true
                            currentFeedback()
                            currentModel.hold(tapToExpand, currentExpand)
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            holdJob.cancel()
                        }
                    }
                },
                onTap = {
                    if (!held) {
                        currentFeedback()
                        currentModel.tap(tapToExpand, currentExpand)
                    }
                },
            )
        }
    }
}
