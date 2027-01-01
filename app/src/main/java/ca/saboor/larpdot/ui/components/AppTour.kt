@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.navigation.Destination
import kotlin.math.roundToInt

internal enum class AppTourStep(val title: String, val hint: String, val tab: Destination? = null) {
    SETUP("Set up LarpDot", "Tap Setup to grant notification and display access."),
    ENABLE("Turn on the island", "Tap the switch to enable LarpDot."),
    ISLANDS("Open Islands", "Tap Islands to customize built-in and custom islands.", Destination.Islands),
    MUSIC("Customize music", "Tap Music to open the player settings."),
    MUSIC_WIDTH("Choose the island width", "Drag the width slider to resize the expanded player."),
    MUSIC_WING_PREVIEW("Edit a minimized wing", "Tap the left or right side of the minimized island."),
    MUSIC_WING_SETTINGS("Choose what the wing shows", "Pick album art, the song title, or the visualizer for this side."),
    MUSIC_TRACK_PREVIEW("Edit track info", "Tap the song title or artist in the expanded preview."),
    MUSIC_TRACK_SETTINGS("Choose which details appear", "Use these toggles to show or hide the title, artist, and album."),
    MUSIC_PLAYBACK_PREVIEW("Edit playback controls", "Tap Play/Pause in the expanded preview to open its settings."),
    MUSIC_PLAYBACK_SETTINGS("Style the playback buttons", "Change which buttons have backgrounds, group them, or adjust their corner radius."),
    NEW_ISLAND("Create an island", "Tap New Island to open the editor."),
    ADD_COMPONENT("Add a component", "Tap the plus button in the expanded preview to add text, a button, or a widget.");

    val isMusicInspector get() = this == MUSIC_WING_SETTINGS || this == MUSIC_TRACK_SETTINGS || this == MUSIC_PLAYBACK_SETTINGS
    val isExpandedMusicPreview get() = this == MUSIC_TRACK_PREVIEW || this == MUSIC_PLAYBACK_PREVIEW
}

internal class AppTourState {
    var step by mutableStateOf<AppTourStep?>(null)
        private set
    var bounds by mutableStateOf<Rect?>(null)
        private set
    private var owner: Any? = null

    fun start() = goTo(AppTourStep.SETUP)

    fun finish() = goTo(null)

    fun activate(target: AppTourStep) {
        if (step == target) goTo(AppTourStep.entries.getOrNull(target.ordinal + 1))
    }

    fun next(openTab: (Destination) -> Unit) {
        val active = step ?: return
        when (active) {
            AppTourStep.NEW_ISLAND -> finish()
            AppTourStep.MUSIC_WING_PREVIEW -> goTo(AppTourStep.MUSIC_TRACK_PREVIEW)
            AppTourStep.MUSIC_TRACK_PREVIEW -> goTo(AppTourStep.MUSIC_PLAYBACK_PREVIEW)
            AppTourStep.MUSIC_PLAYBACK_PREVIEW -> goTo(AppTourStep.NEW_ISLAND)
            else -> {
                active.tab?.let(openTab)
                activate(active)
            }
        }
    }

    fun updateBounds(target: AppTourStep, owner: Any, rect: Rect) {
        if (step == target) {
            this.owner = owner
            bounds = rect.takeIf { it.width > 0f && it.height > 0f }
        }
    }

    fun clearBounds(owner: Any) {
        if (this.owner === owner) {
            this.owner = null
            bounds = null
        }
    }

    private fun goTo(step: AppTourStep?) {
        bounds = null
        owner = null
        this.step = step
    }
}

internal val LocalAppTour = staticCompositionLocalOf<AppTourState?> { null }

@Composable
internal fun Modifier.appTourTarget(target: AppTourStep): Modifier {
    val tour = LocalAppTour.current ?: return this
    if (tour.step != target) return this
    val owner = remember { Any() }
    val requester = remember { BringIntoViewRequester() }
    DisposableEffect(tour, target, owner) {
        onDispose { tour.clearBounds(owner) }
    }
    LaunchedEffect(requester) {
        withFrameNanos { }
        requester.bringIntoView()
    }
    return bringIntoViewRequester(requester).onGloballyPositioned {
        tour.updateBounds(target, owner, it.boundsInRoot())
    }
}

@Composable
internal fun AppTourOverlay(tour: AppTourState, onOpenTab: (Destination) -> Unit) {
    val step = tour.step ?: return
    val dismiss = rememberBackProgress(step, enabled = true, onBack = tour::finish)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val safeInsets = WindowInsets.safeDrawing
    val haloPadding = with(density) { 5.dp.toPx() }
    val target = tour.bounds?.inflate(haloPadding)
    val borderColor = MaterialTheme.colorScheme.inversePrimary

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - dismiss.value }) {
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val corner = CornerRadius(14.dp.toPx())
                    val stroke = Stroke(2.dp.toPx())
                    val hole = target?.let { Path().apply { addRoundRect(RoundRect(it, corner)) } }
                    val topLeft = target?.let { Offset(it.left, it.top) }
                    val targetSize = target?.let { Size(it.width, it.height) }
                    onDrawBehind {
                        if (hole == null || topLeft == null || targetSize == null) {
                            drawRect(Color.Black.copy(alpha = 0.56f))
                        } else {
                            clipPath(hole, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.72f)) }
                            drawRoundRect(
                                color = borderColor,
                                topLeft = topLeft,
                                size = targetSize,
                                cornerRadius = corner,
                                style = stroke,
                            )
                        }
                    }
                },
        )
        if (target != null && !step.isMusicInspector) TourTouchShield(target)
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Surface(
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 8.dp,
                ) {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(step.title, style = MaterialTheme.typography.titleMedium)
                        Text(step.hint, style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = tour::finish) { Text("Exit tour") }
                            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { tour.next(onOpenTab) }) {
                                Text(
                                    when (step) {
                                        AppTourStep.NEW_ISLAND, AppTourStep.ADD_COMPONENT -> "Done"
                                        else -> if (step.tab != null || step == AppTourStep.MUSIC || step.isMusicInspector) "Next" else "Skip step"
                                    },
                                )
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val margin = 12.dp.roundToPx()
            val left = safeInsets.getLeft(this, direction) + margin
            val right = (constraints.maxWidth - safeInsets.getRight(this, direction) - margin).coerceAtLeast(left)
            val top = safeInsets.getTop(this) + margin
            val bottom = (constraints.maxHeight - safeInsets.getBottom(this) - margin).coerceAtLeast(top)
            val targetTop = target?.top?.roundToInt() ?: top
            val targetBottom = target?.bottom?.roundToInt() ?: top - margin
            val above = (targetTop - top - margin).coerceAtLeast(0)
            val below = (bottom - targetBottom - margin).coerceAtLeast(0)
            val placeBelow = below >= above
            val width = minOf(344.dp.roundToPx(), right - left)
            val available = maxOf(above, below)
            val fitsBesideTarget = available >= 144.dp.roundToPx()
            val cardHeightLimit = if (fitsBesideTarget) available else bottom - top
            val card = measurables.single().measure(
                Constraints(maxWidth = width, minWidth = width, maxHeight = cardHeightLimit.coerceAtMost(bottom - top)),
            )
            val centerX = target?.center?.x?.roundToInt() ?: (left + right) / 2
            val x = (centerX - card.width / 2).coerceIn(left, (right - card.width).coerceAtLeast(left))
            val y = if (!fitsBesideTarget) {
                // Keep the controls reachable when the target fills most of the screen.
                if (placeBelow) bottom - card.height else top
            } else if (placeBelow) targetBottom + margin else targetTop - margin - card.height
            layout(constraints.maxWidth, constraints.maxHeight) {
                card.place(x, y.coerceIn(top, (bottom - card.height).coerceAtLeast(top)))
            }
        }
    }
}

@Composable
private fun TourTouchShield(target: Rect) {
    Layout(modifier = Modifier.fillMaxSize(), content = {
        repeat(4) {
            Box(Modifier.pointerInput(Unit) { detectTapGestures(onTap = {}) })
        }
    }) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val left = target.left.roundToInt().coerceIn(0, width)
        val right = target.right.roundToInt().coerceIn(left, width)
        val top = target.top.roundToInt().coerceIn(0, height)
        val bottom = target.bottom.roundToInt().coerceIn(top, height)
        val topBlock = measurables[0].measure(Constraints.fixed(width, top))
        val bottomBlock = measurables[1].measure(Constraints.fixed(width, height - bottom))
        val leftBlock = measurables[2].measure(Constraints.fixed(left, bottom - top))
        val rightBlock = measurables[3].measure(Constraints.fixed(width - right, bottom - top))
        layout(width, height) {
            topBlock.place(0, 0)
            bottomBlock.place(0, bottom)
            leftBlock.place(0, top)
            rightBlock.place(right, top)
        }
    }
}
