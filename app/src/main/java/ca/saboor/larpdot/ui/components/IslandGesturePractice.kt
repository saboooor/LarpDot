package ca.saboor.larpdot.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalSlider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.IslandModel
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.expandedIslandVerticalGestures
import ca.saboor.larpdot.ui.overlay.islandTapGestures
import ca.saboor.larpdot.ui.overlay.rememberVerticalIslandPull
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion

@Composable
internal fun IslandGesturePracticeButton(type: IslandType, swipeDownOnly: Boolean = false, customAction: String? = null) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("Practice gestures") }
    if (open) IslandGesturePractice(type, swipeDownOnly, customAction, onDismiss = { open = false })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IslandGesturePractice(
    type: IslandType,
    swipeDownOnly: Boolean,
    customAction: String?,
    onDismiss: () -> Unit,
) {
    val tapToExpandSetting by OverlayPreferences.tapToExpandFlow.collectAsState()
    val holdDuration by OverlayPreferences.holdToExpandDurationMsFlow.collectAsState()
    val orientation by OverlayPreferences.flashlightOrientationFlow.collectAsState()
    val maxStrength by FlashlightController.maxStrength.collectAsState()
    val tapToExpand = type != IslandType.CUSTOM && tapToExpandSetting
    val canSwipeCollapse = type != IslandType.FLASHLIGHT || orientation == OverlayPreferences.FlashlightOrientation.HORIZONTAL
    val reducedMotion = LocalIslandReducedMotion.current
    val pull = rememberVerticalIslandPull(type)

    var expanded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var muteOptions by remember { mutableStateOf(false) }
    var flashlightOn by remember { mutableStateOf(true) }
    var brightness by remember { mutableIntStateOf(50) }
    val expand = {
        message = null
        expanded = true
    }
    val collapse = {
        message = null
        muteOptions = false
        expanded = false
    }
    val activateLabel = when (type) {
        IslandType.MEDIA -> "Open music player"
        IslandType.FLASHLIGHT -> "Toggle flashlight"
        IslandType.NOTIFICATION_ACTIVITY -> "Open notification"
        IslandType.CUSTOM -> customAction ?: "Expand island"
    }
    val activate: () -> Unit = {
        when {
            type == IslandType.FLASHLIGHT -> {
                flashlightOn = !flashlightOn
                message = if (flashlightOn) "Flashlight on" else "Flashlight off"
            }
            type == IslandType.CUSTOM && customAction == null -> expand()
            else -> message = activateLabel
        }
    }
    val showActions = { muteOptions = false; message = "Notification actions shown" }
    val showMuteOptions = { muteOptions = true; message = "Mute options shown" }
    val horizontalAction: ((Boolean) -> Unit)? = when {
        expanded && type == IslandType.NOTIFICATION_ACTIVITY -> { right ->
            if (right) message = null else showActions()
        }
        expanded -> null
        type == IslandType.MEDIA -> { right -> message = if (right) "Next track" else "Previous track" }
        type == IslandType.FLASHLIGHT && maxStrength > 1 -> { right ->
            brightness = (brightness + if (right) 10 else -10).coerceIn(10, 100)
            message = "Brightness $brightness%"
        }
        else -> null
    }
    val currentHorizontalAction by rememberUpdatedState(horizontalAction)
    val gestureHint = when {
        !expanded && swipeDownOnly -> "Swipe down from the camera dot to expand."
        !expanded && tapToExpand -> "Tap to expand. Touch and hold to ${activateLabel.replaceFirstChar { it.lowercase() }}."
        !expanded && type == IslandType.CUSTOM && customAction == null -> "Tap or touch and hold to expand."
        !expanded -> "Touch and hold to expand. Tap to ${activateLabel.replaceFirstChar { it.lowercase() }}."
        type == IslandType.NOTIFICATION_ACTIVITY -> "Swipe left to show actions alongside the island. Touch and hold to open mute options. Swipe up to collapse."
        canSwipeCollapse -> "Swipe up to collapse. Release early to return to the expanded card."
        else -> "Tap outside the island to collapse. Vertical gestures on the beam adjust brightness."
    }
    val swipeDown: (() -> Unit)? = when {
        !expanded && swipeDownOnly -> expand
        expanded && type == IslandType.NOTIFICATION_ACTIVITY -> showActions
        else -> null
    }
    val horizontalHint = when {
        horizontalAction == null || expanded -> null
        type == IslandType.MEDIA -> "Swipe left or right to skip tracks."
        else -> "Swipe left or right to change brightness."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Practice gestures") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(gestureHint)
                horizontalHint?.let { Text(it) }
                BoxWithConstraints(Modifier.fillMaxWidth().height(132.dp), contentAlignment = Alignment.TopCenter) {
                    val width by animateDpAsState(
                        targetValue = if (expanded) maxWidth else minOf(154.dp, maxWidth),
                        animationSpec = if (reducedMotion) snap() else LarpMotion.islandResize(),
                        label = "practice_width",
                    )
                    val height by animateDpAsState(
                        targetValue = if (expanded) 118.dp else 52.dp,
                        animationSpec = if (reducedMotion) snap() else LarpMotion.islandResize(),
                        label = "practice_height",
                    )
                    val touch = when {
                        !expanded && !swipeDownOnly -> Modifier.islandTapGestures(
                            identity = type,
                            enabled = true,
                            tapToExpand = tapToExpand,
                            holdDurationMs = holdDuration,
                            model = IslandModel(type, activate),
                            onExpand = expand,
                            onFeedback = {},
                            activateLabel = activateLabel,
                        )
                        expanded && type == IslandType.NOTIFICATION_ACTIVITY -> Modifier.islandTapGestures(
                            identity = type to true,
                            enabled = true,
                            tapToExpand = false,
                            holdDurationMs = holdDuration,
                            model = IslandModel(type, activate),
                            onExpand = showMuteOptions,
                            onFeedback = {},
                            activateLabel = "Open notification",
                            expandLabel = "Mute options",
                        )
                        else -> Modifier
                    }
                    Surface(
                        modifier = Modifier.width(width).height(height)
                            .semantics {
                                customActions = buildList {
                                    if (expanded) add(CustomAccessibilityAction("Collapse island") { collapse(); true })
                                    if (swipeDown != null) {
                                        add(CustomAccessibilityAction(if (expanded) "Show actions" else "Expand island") {
                                            swipeDown()
                                            true
                                        })
                                    }
                                    if (horizontalAction != null && !expanded) {
                                        listOf(false, true).forEach { right ->
                                            val label = if (type == IslandType.MEDIA) {
                                                if (right) "Next track" else "Previous track"
                                            } else {
                                                if (right) "Increase brightness" else "Decrease brightness"
                                            }
                                            add(CustomAccessibilityAction(label) { horizontalAction(right); true })
                                        }
                                    }
                                }
                            }
                            .expandedIslandVerticalGestures(
                                identity = type,
                                enabled = true,
                                onCollapse = collapse.takeIf { expanded && canSwipeCollapse },
                                onSwipeDown = swipeDown,
                                onPull = pull::drag,
                                onRelease = pull::release,
                            )
                            .pointerInput(horizontalAction != null) {
                                if (horizontalAction == null) return@pointerInput
                                var distance = 0f
                                val threshold = 28.dp.toPx()
                                detectHorizontalDragGestures(
                                    onDragStart = { distance = 0f },
                                    onDragEnd = {
                                        if (distance >= threshold) currentHorizontalAction?.invoke(true)
                                        if (distance <= -threshold) currentHorizontalAction?.invoke(false)
                                    },
                                    onHorizontalDrag = { _, delta -> distance += delta },
                                )
                            }
                            .then(touch)
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0.5f, 0f)
                                scaleY = 1f + pull.pixels / size.height.coerceAtLeast(1f)
                            },
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            if (expanded && type == IslandType.FLASHLIGHT && maxStrength > 1) {
                                val slider = remember { SliderState(value = brightness.toFloat(), trackRange = 10f..100f) }
                                if (canSwipeCollapse) {
                                    Slider(state = slider, onValueChange = { brightness = it.toInt() })
                                } else {
                                    VerticalSlider(
                                        state = slider,
                                        onValueChange = { brightness = it.toInt() },
                                        modifier = Modifier.fillMaxHeight(0.73f),
                                        topToBottom = false,
                                    )
                                }
                                Text("Brightness $brightness%")
                            } else {
                                Text(
                                    when {
                                        muteOptions -> "Snooze · Mute channel"
                                        expanded -> "Expanded island"
                                        else -> "Camera dot"
                                    },
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
                message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                if (expanded && !canSwipeCollapse) {
                    TextButton(onClick = collapse) { Text("Collapse island") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
