package ca.saboor.larpdot.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.DominantColorExtractor
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import ca.saboor.larpdot.ui.overlay.drawCameraCutoutOutline
import ca.saboor.larpdot.ui.overlay.islandCutoutMode
import kotlin.math.roundToInt

@Composable
internal fun rememberConfigurationPreviewTrack(): MediaTrackInfo {
    val nowPlaying by MediaPlaybackState.currentTrack.collectAsState()
    val sampleTrack = remember {
        MediaTrackInfo(
            title = "Now playing",
            albumArt = DominantColorExtractor.createArtworkPlaceholder(),
            positionMs = 42_000L,
            durationMs = 180_000L,
        )
    }
    return nowPlaying.takeIf { it.hasMedia } ?: sampleTrack
}

@Composable
internal fun LarpConfigurationPreview(cutout: CutoutInfo) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val viewport = LocalWindowInfo.current.containerSize
    val viewportWidth = viewport.width.takeIf { it > 0 }
        ?: with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceAtLeast(1)
    val viewportHeight = viewport.height.takeIf { it > 0 }
        ?: with(density) { configuration.screenHeightDp.dp.roundToPx() }.coerceAtLeast(1)
    val cutoutMode = islandCutoutMode(cutout)
    val previewTrack = rememberConfigurationPreviewTrack()
    val sampleActivity = remember {
        NotificationActivityInfo(
            key = "configuration_preview_download",
            packageName = "android",
            appName = "Downloads",
            title = "Downloading",
            text = null,
            kind = NotificationActivityKind.PROGRESS,
            progress = 60,
            progressMax = 100,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = false,
            postedAtMillis = 0L,
            contentIntent = null,
            actions = emptyList(),
        )
    }
    val stack = remember(sampleActivity) {
        builtInIslandSlots(
            music = true,
            flashlight = true,
            activity = sampleActivity,
            shortTerms = emptyList(),
            priorityOrder = listOf(IslandPriorityItem.MEDIA, IslandPriorityItem.LIVE_ACTIVITIES, IslandPriorityItem.FLASHLIGHT),
        )
    }
    val distanceFromEdge = if (cutout.edge == CutoutEdge.BOTTOM) viewportHeight - cutout.centerY else cutout.centerY
    val halfDepth = if (cutoutMode.attachesToEdge) {
        maxOf(cutout.radiusPx, (cutout.boundingRect?.height() ?: 0) / 2f)
    } else cutout.radiusPx
    val stripHeight = with(density) {
        when (cutout.edge) {
            CutoutEdge.LEFT, CutoutEdge.RIGHT -> viewportHeight
            else -> maxOf(80.dp.roundToPx(), (distanceFromEdge + halfDepth + 12.dp.toPx()).roundToInt())
                .coerceAtMost(viewportHeight)
        }
    }

    Layout(
        modifier = Modifier.fillMaxWidth()
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clearAndSetSemantics { contentDescription = "Compact island preview" },
        content = {
            CompactIslandOverlay(
                cutoutInfo = cutout,
                mediaInfo = previewTrack,
                visibleStack = stack,
                eligibleActivities = listOf(sampleActivity),
                notificationActivity = sampleActivity,
                onExpand = { _, _, _ -> },
                onExitStateChanged = {},
                preview = true,
            )
            Canvas(Modifier.fillMaxSize()) { drawCameraCutoutOutline(cutout, cutoutMode) }
        },
    ) { measurables, constraints ->
        // Lay out at device size so scaling the preview cannot change the wing or bubble placement.
        val width = constraints.maxWidth
        val scale = width.toFloat() / viewportWidth
        val height = constraints.constrainHeight((stripHeight * scale).roundToInt())
        val viewportConstraints = Constraints.fixed(viewportWidth, viewportHeight)
        val layers = measurables.map { it.measure(viewportConstraints) }
        val top = if (cutout.edge == CutoutEdge.BOTTOM) height - (viewportHeight * scale).roundToInt() else 0
        layout(width, height) {
            layers.forEach { layer ->
                layer.placeWithLayer(0, top) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
    }
}
