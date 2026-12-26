package ca.saboor.larpdot.ui.screens

import android.os.Build
import android.view.Surface
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.ExpandedIslandListMode
import ca.saboor.larpdot.service.LockScreenNotificationPolicy
import ca.saboor.larpdot.service.ExpandedListLayout
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpNudgeSliderRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.LiveActivityPreviewSample
import ca.saboor.larpdot.ui.components.rememberActivityPreviewSample
import ca.saboor.larpdot.ui.overlay.ExpandedIslandList
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import ca.saboor.larpdot.ui.overlay.expandedListScreenSize
import ca.saboor.larpdot.ui.overlay.withDriftSpace
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlin.math.roundToInt

@Composable
internal fun ExpandedListSettings(mode: ExpandedIslandListMode) {
    var editAmbient by rememberSaveable { mutableStateOf(false) }
    val ambient = mode.alwaysOn && (!mode.lockScreen || editAmbient)
    if (mode == ExpandedIslandListMode.BOTH) {
        LarpConnectedButtons(listOf(
            LarpButtonOption("Lock screen layout", !ambient) { editAmbient = false },
            LarpButtonOption("AOD layout", ambient) { editAmbient = true },
        ))
    }
    val travel = with(LocalDensity.current) { 20.dp.roundToPx() }
    AnimatedContent(
        targetState = ambient,
        transitionSpec = { LarpMotion.horizontalSlideTransition(if (targetState) 1 else -1, travel) },
        label = "list_display",
    ) { display ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { ExpandedListLayoutEditor(display) }
    }
    if (Build.VERSION.SDK_INT >= 33) {
        val context = LocalContext.current
        val opening by OverlayPreferences.fingerprintOpeningFlow.collectAsState()
        LarpSwitchRow(
            title = "Fingerprint opening",
            subtitle = "Leave a circle clear for the system fingerprint reader on the lock screen and AOD.",
            checked = opening.enabled,
            onCheckedChange = { OverlayPreferences.setFingerprintOpening(context, opening.copy(enabled = it)) },
        )
        if (opening.enabled) {
            fun move(value: Float) = OverlayPreferences.setFingerprintOpening(context,
                opening.copy(bottomPercent = (value * 10).roundToInt() / 10f))
            LarpNudgeSliderRow(
                label = "Sensor height from bottom",
                valueLabel = "%.1f%%".format(opening.bottomPercent),
                value = opening.bottomPercent, valueRange = 5f..50f,
                onValueChange = ::move,
                onDecrease = { move(opening.bottomPercent - .1f) },
                onIncrease = { move(opening.bottomPercent + .1f) },
            )
        }
    }
}

@Composable
private fun ExpandedListLayoutEditor(ambient: Boolean) {
    val context = LocalContext.current
    val layout by OverlayPreferences.expandedListLayoutFlow(ambient).collectAsState()
    val screen = remember(context, LocalConfiguration.current) { expandedListScreenSize(context) }
    val density = LocalDensity.current.density
    val bounds = layout.bounds(screen.width, screen.height, density)
    val update = remember(context, ambient) {
        { value: ExpandedListLayout -> OverlayPreferences.setExpandedListLayout(context, ambient, value) }
    }
    if (ambient) {
        LarpSwitchRow(
            title = "Black background with outline",
            modifier = Modifier.testTag("aod-outline-setting"),
            subtitle = "Use the minimized island’s outline color on a black card.",
            checked = layout.blackWithOutline,
            onCheckedChange = { update(layout.copy(blackWithOutline = it)) },
        )
    }
    val all = ExpandedListLayout.MAX_CARDS + 1
    val count = layout.maxCards.takeIf { it > 0 } ?: all
    fun setCount(n: Int) = update(layout.copy(maxCards = if (n >= all) 0 else n.coerceAtLeast(1)))
    LarpNudgeSliderRow(
        label = "Maximum islands", valueLabel = if (count == all) "All" else count.toString(),
        value = count.toFloat(), valueRange = 1f..all.toFloat(), steps = all - 2,
        onValueChange = { setCount(it.roundToInt()) },
        onDecrease = { setCount(count - 1) }, onIncrease = { setCount(count + 1) },
    )
    Text("Anchor", style = MaterialTheme.typography.labelLarge)
    LarpConnectedButtons(listOf(
        LarpButtonOption("Top", !layout.anchorBottom) { update(layout.copy(anchorBottom = false)) },
        LarpButtonOption("Bottom", layout.anchorBottom) { update(layout.copy(anchorBottom = true)) },
    ))
    fun distanceAt(percent: Int): Int {
        val offset = layout.withDistancePercent(percent).bounds(screen.width, screen.height, density).edgeOffset
        return (offset * 100f / screen.height).roundToInt()
    }
    val distanceRange = distanceAt(0)..distanceAt(80)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ListPlacementPreview(screen, layout, ambient, distanceRange, update)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Drag to position", style = MaterialTheme.typography.titleSmall)
            Text(
                if (ambient) "Move the cards away from your clock. The shaded area shows the maximum list height."
                else "Gray bars show example notifications. Move the cards clear of them or reduce the list height.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { update(ExpandedListLayout()) }) { Text("Reset layout") }
        }
    }
    @Composable
    fun percent(label: String, current: Int, range: IntRange, set: (Int) -> ExpandedListLayout) {
        if (range.first >= range.last) return
        val value = current.coerceIn(range)
        LarpNudgeSliderRow(
            label = label, valueLabel = "$value%", value = value.toFloat(),
            valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChange = { update(set(it.roundToInt())) },
            onDecrease = { update(set((value - 1).coerceIn(range))) },
            onIncrease = { update(set((value + 1).coerceIn(range))) },
        )
    }
    val distanceLabel = if (layout.anchorBottom) "Distance from bottom" else "Distance from top"
    percent(distanceLabel, layout.distancePercent, distanceRange, layout::withDistancePercent)
    fun heightPercent(requested: Int): Int {
        val height = layout.copy(heightPercent = requested).bounds(screen.width, screen.height, density).height
        return (height * 100f / screen.height).roundToInt()
    }
    percent("Maximum height", layout.heightPercent, heightPercent(15)..heightPercent(80)) { layout.copy(heightPercent = it) }
    val full = layout.copy(widthPercent = 100).bounds(screen.width, screen.height, density).width
    val narrow = layout.copy(widthPercent = 60).bounds(screen.width, screen.height, density).width
    val minWidth = (narrow * 100f / full).roundToInt()
    percent("List width", layout.widthPercent, minWidth..100) { layout.copy(widthPercent = it) }
    if (bounds.horizontalTravel > 0) {
        percent("Horizontal position", layout.horizontalPercent, 0..100) { layout.copy(horizontalPercent = it) }
    } else if (minWidth < 100) {
        Text("Reduce the width to move the list sideways.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ListPlacementPreview(
    screen: IntSize,
    layout: ExpandedListLayout,
    ambient: Boolean,
    distanceRange: IntRange,
    onMove: (ExpandedListLayout) -> Unit,
) {
    val density = LocalDensity.current.density
    val top = layout.copy(anchorBottom = false).bounds(screen.width, screen.height, density)
    val bottom = layout.copy(anchorBottom = true).bounds(screen.width, screen.height, density)
    val bounds = if (layout.anchorBottom) bottom else top
    // Animate only anchor changes so dragging still tracks the finger directly.
    val anchor by animateFloatAsState(
        if (layout.anchorBottom) 1f else 0f, LarpMotion.islandResize(), label = "list_anchor",
    )
    val latestLayout by rememberUpdatedState(layout)
    val latestMove by rememberUpdatedState(onMove)
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val cutout = remember(context, screen) { CutoutDetector.detectHardwareCutout(context) }
    val samples = listOf(
        rememberActivityPreviewSample(LiveActivityPreviewSample.LIVE_UPDATE),
        rememberActivityPreviewSample(LiveActivityPreviewSample.PROGRESS),
        rememberActivityPreviewSample(LiveActivityPreviewSample.CHARGING),
        rememberActivityPreviewSample(LiveActivityPreviewSample.NAVIGATION),
        rememberActivityPreviewSample(LiveActivityPreviewSample.BLUETOOTH),
    )
    val priority by OverlayPreferences.expandedListPriorityOrderFlow.collectAsState()
    val stack = remember(samples, priority) {
        builtInIslandSlots(
            music = false, flashlight = false, activity = samples.first(),
            shortTerms = samples.filter { it.kind == NotificationActivityKind.BATTERY_CHARGING || it.kind == NotificationActivityKind.BLUETOOTH },
            priorityOrder = priority,
            eligibleActivities = samples, deviceLocked = true, includeAllActivities = true,
        )
    }
    val aspect = screen.width.toFloat() / screen.height
    var fingerprintOffset by remember { mutableIntStateOf(0) }
    val previewWidth = minOf(214.dp * aspect, 138.dp)
    val background = if (ambient) Brush.verticalGradient(listOf(Color.Black, Color.Black))
        else Brush.verticalGradient(listOf(colors.secondaryContainer, colors.tertiaryContainer))
    Box(
        Modifier.width(previewWidth).aspectRatio(aspect).clip(RoundedCornerShape(15.dp))
            .background(background)
    ) {
        Text("9:41", modifier = Modifier.align(Alignment.TopCenter).padding(top = previewWidth * .08f),
            color = if (ambient) Color.LightGray else colors.onSecondaryContainer,
            style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.matchParentSize()) {
            val scale = size.width / screen.width
            val unit = density * scale
            val radius = CornerRadius(16 * unit)
            if (!ambient) repeat(2) { index ->
                drawRoundRect(Color.Gray.copy(alpha = .5f), Offset(size.width * .05f, size.height * (.21f + .073f * index)),
                    Size(size.width * .9f, size.height * .065f), radius)
            }
            val x = bounds.left * scale
            val y = (top.top + (bottom.top - top.top) * anchor) * scale
            val w = bounds.width * scale
            val h = (top.height + (bottom.height - top.height) * anchor) * scale
            drawRoundRect(colors.primary.copy(alpha = .2f), Offset(x, y), Size(w, h), radius)
        }
        // Measure the real cards at device size, then scale the result into the mini display.
        Box(Modifier.matchParentSize().clearAndSetSemantics {}.layout { measurable, constraints ->
            val scale = constraints.maxWidth.toFloat() / screen.width
            val window = if (ambient) bounds.withDriftSpace(density) else bounds
            val cards = measurable.measure(Constraints.fixedWidth(window.width).copy(maxHeight = bounds.height))
            layout(constraints.maxWidth, constraints.maxHeight) {
                val bottomY = bottom.top + bottom.height - cards.height
                val y = top.top + (bottomY - top.top) * anchor + fingerprintOffset
                cards.placeWithLayer((window.left * scale).roundToInt(), (y * scale).roundToInt()) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                }
            }
        }) {
            ExpandedIslandList(
                stack = stack, media = MediaTrackInfo(), activities = samples, currentActivity = samples.first(),
                customIslands = emptyList(), notifications = emptyMap(), policy = LockScreenNotificationPolicy(),
                ambient = ambient, cornerRadiusPx = cutout.displayCornerRadiusPx, layout = layout, preview = true,
                onFingerprintOffset = { fingerprintOffset = it },
            )
        }
        val opening by OverlayPreferences.fingerprintOpeningFlow.collectAsState()
        if (Build.VERSION.SDK_INT >= 33 && opening.enabled) {
            val sensor = opening.bounds(screen, LocalView.current.display?.rotation ?: Surface.ROTATION_0)
            Canvas(Modifier.matchParentSize()) {
                val scale = size.width / screen.width
                val center = Offset(sensor.center.x * scale, sensor.center.y * scale)
                val radius = sensor.width * scale / 2
                drawCircle(background, radius, center)
                drawCircle(if (ambient) Color.White else colors.primary, radius, center, style = Stroke(1.dp.toPx()))
            }
        }
        // Keep all gestures on the positioning layer, including taps over sample controls.
        Box(Modifier.matchParentSize()
            .semantics { contentDescription = "Island list position preview" }
            .pointerInput(screen, ambient, layout.anchorBottom, bounds.horizontalTravel, distanceRange) {
                var x = 0f
                var y = 0f
                detectDragGestures(onDragStart = {
                    x = latestLayout.horizontalPercent.toFloat()
                    y = latestLayout.distancePercent.coerceIn(distanceRange).toFloat()
                }) { change, delta ->
                    change.consume()
                    if (bounds.horizontalTravel > 0) {
                        x = (x + delta.x * screen.width / size.width / bounds.horizontalTravel * 100f).coerceIn(0f, 100f)
                    }
                    val dy = if (layout.anchorBottom) -delta.y else delta.y
                    y = (y + dy * 100f / size.height).coerceIn(distanceRange.first.toFloat(), distanceRange.last.toFloat())
                    latestMove(latestLayout.withDistancePercent(y.roundToInt()).copy(horizontalPercent = x.roundToInt()))
                }
            }
        )
    }
}
