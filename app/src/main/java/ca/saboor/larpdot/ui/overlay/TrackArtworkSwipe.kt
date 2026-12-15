package ca.saboor.larpdot.ui.overlay

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min

@Composable
internal fun rememberTrackArtworkSwipe(
    media: MediaTrackInfo,
    enabled: Boolean,
    referenceWidth: Dp = Dp.Unspecified,
    slideTrackInfo: Boolean = false,
): TrackArtworkSwipe? {
    if (!enabled || LocalIslandReducedMotion.current) return null

    val identity = media.playerPackageName.orEmpty()
    val pull = rememberIslandPull(identity, if (referenceWidth == Dp.Unspecified) 64.dp else referenceWidth)
    val referenceWidthPx = with(LocalDensity.current) {
        if (referenceWidth == Dp.Unspecified) null else referenceWidth.toPx()
    }
    val swipe = remember(pull, referenceWidthPx, slideTrackInfo) { TrackArtworkSwipe(pull, referenceWidthPx, slideTrackInfo) }
    val change = swipe.change
    val artworkChanged by rememberUpdatedState(change?.incomingArtwork(media.albumArt) != null)
    val trackChanged by rememberUpdatedState(change?.incomingTrack(SwipeTrackInfo.from(media)) != null)
    LaunchedEffect(change) {
        if (change == null) return@LaunchedEffect
        // The artwork can arrive before the metadata used by the sliding labels.
        fun incomingReady() = if (change.outgoingTrack != null) trackChanged else artworkChanged
        suspend fun awaitIncomingMedia() = incomingReady() || withTimeoutOrNull(900) {
            snapshotFlow { incomingReady() }.first { it }
        } == true || artworkChanged

        val hasPreview = change.queued != null || change.queuedTrack != null
        var velocity = change.velocity
        if (!hasPreview && !incomingReady()) {
            // Keep coasting while the player resolves the previous/next track.
            // Keep part of the current track visible until the replacement arrives.
            val start = change.position.value
            val coast = launch {
                change.position.animateTo(
                    start + (change.direction - start) * 0.25f,
                    LarpMotion.islandDismissSpring(),
                    initialVelocity = change.velocity,
                )
            }
            val ready = awaitIncomingMedia()
            velocity = change.position.velocity
            coast.cancelAndJoin()
            if (!ready) {
                change.position.animateTo(0f, LarpMotion.release, initialVelocity = velocity)
                swipe.finish(trackChanged = false)
                return@LaunchedEffect
            }
        }
        change.position.animateTo(
            change.direction.toFloat(),
            LarpMotion.islandSpring(dampingRatio = 0.9f, stiffness = 300f),
            initialVelocity = velocity,
        )
        val confirmed = !hasPreview || awaitIncomingMedia()
        if (!confirmed) change.position.animateTo(0f, LarpMotion.release)
        swipe.finish(trackChanged = confirmed && trackChanged)
    }
    return swipe
}

internal class TrackArtworkSwipe(
    private val pull: IslandPull,
    private val referenceWidthPx: Float?,
    private val slideTrackInfo: Boolean,
) {
    private var measuredWidthPx = 0f
    private val widthPx get() = referenceWidthPx ?: measuredWidthPx
    var change by mutableStateOf<TrackArtworkChange?>(null)
        private set
    var trackLabelRevision by mutableIntStateOf(0)
        private set
    val fraction: Float
        get() = change?.position?.value ?: (pull.pixels / widthPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
    val sliding by derivedStateOf { change != null || fraction != 0f }

    fun measure(width: Int) {
        measuredWidthPx = width.toFloat()
    }

    fun drag(distance: Float) {
        change = null
        pull.drag(distance)
    }

    fun commit(media: MediaTrackInfo, direction: Int, velocity: Float) {
        val outgoing = media.albumArt?.takeUnless(Bitmap::isRecycled)
        if (widthPx <= 0f || (outgoing == null && !slideTrackInfo)) return
        change = TrackArtworkChange(
            outgoing = outgoing,
            queued = media.upNext?.albumArt?.takeUnless { direction > 0 || it.isRecycled },
            outgoingTrack = SwipeTrackInfo.from(media).takeIf { slideTrackInfo },
            queuedTrack = SwipeTrackInfo.queued(media).takeIf { slideTrackInfo && direction < 0 },
            direction = direction,
            position = Animatable(fraction),
            velocity = islandSwipeProgressVelocity(pull.resistedVelocity(velocity), widthPx),
        )
    }

    fun release(velocity: Float) {
        if (change == null) pull.release(velocity)
    }

    fun finish(trackChanged: Boolean) {
        if (trackChanged) trackLabelRevision++
        pull.drag(0f)
        change = null
    }
}

internal data class SwipeTrackInfo(val title: String, val artist: String, val album: String = "") {
    companion object {
        fun from(media: MediaTrackInfo) = SwipeTrackInfo(media.title, media.artist, media.album)
        fun queued(media: MediaTrackInfo) = media.upNext?.let { SwipeTrackInfo(it.title, it.artist) }
    }
}

internal class TrackArtworkChange(
    val outgoing: Bitmap?,
    val queued: Bitmap?,
    val outgoingTrack: SwipeTrackInfo?,
    val queuedTrack: SwipeTrackInfo?,
    val direction: Int,
    val position: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    val velocity: Float,
) {
    fun incomingArtwork(artwork: Bitmap?) = artwork?.takeUnless { it === outgoing || it.isRecycled }
    fun incomingTrack(track: SwipeTrackInfo) = track.takeIf { outgoingTrack != null && it != outgoingTrack && it.title.isNotBlank() }
}

@Composable
internal fun SwipeableTrackArtwork(
    artwork: Bitmap,
    queuedArtwork: Bitmap?,
    swipe: TrackArtworkSwipe?,
    modifier: Modifier,
    fadeArtworkUpdates: Boolean = false,
    trackChanged: Boolean = false,
    render: @Composable (Bitmap, Modifier, current: Boolean) -> Unit,
) {
    val change = swipe?.change
    val sliding = swipe?.sliding == true
    if (!sliding && !fadeArtworkUpdates) {
        if (!artwork.isRecycled) render(artwork, modifier, true)
        return
    }

    Box(modifier.then(if (sliding) Modifier.clipToBounds() else Modifier)) {
        if (swipe != null && sliding) {
            val incoming = if (change != null) {
                change.incomingArtwork(artwork) ?: change.queued ?: artwork.takeIf { trackChanged }
            } else queuedArtwork
            val direction = change?.direction ?: -1
            if (change == null || direction > 0 && incoming == null) {
                PreviousTrackSwipePlaceholder(swipe, Modifier.matchParentSize(), fillBackground = true)
            }
            if (incoming != null && !incoming.isRecycled) {
                render(
                    incoming,
                    Modifier.matchParentSize().graphicsLayer {
                        translationX = (swipe.fraction.coerceIn(-1f, 1f) - direction) * size.width
                    },
                    false,
                )
            }
            val outgoing = change?.outgoing ?: artwork
            if (!outgoing.isRecycled) {
                render(
                    outgoing,
                    Modifier.matchParentSize().graphicsLayer {
                        translationX = swipe.fraction.coerceIn(-1f, 1f) * size.width
                    },
                    true,
                )
            }
        } else {
            AnimatedContent(
                targetState = artwork,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    (fadeIn(LarpMotion.fade(250)) togetherWith ExitTransition.KeepUntilTransitionsFinished)
                        .apply { targetContentZIndex = 1f }
                },
                label = "album_art",
            ) { bitmap ->
                if (!bitmap.isRecycled) render(bitmap, Modifier.fillMaxSize(), true)
            }
        }
    }
}

@Composable
internal fun PreviousTrackSwipePlaceholder(swipe: TrackArtworkSwipe, modifier: Modifier, fillBackground: Boolean = false) {
    val painter = rememberVectorPainter(LarpIcons.SkipPrevious)
    val background = MaterialTheme.colorScheme.surfaceVariant
    val tint = ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant)
    Canvas(modifier) {
        val gap = (swipe.fraction * size.width).coerceIn(0f, size.width)
        if (gap <= 0f) return@Canvas
        if (fillBackground) drawRect(background, size = Size(gap, size.height))
        val iconSize = min(gap * 0.72f, size.height * 0.45f)
        translate((gap - iconSize) / 2f, (size.height - iconSize) / 2f) {
            with(painter) { draw(Size(iconSize, iconSize), colorFilter = tint) }
        }
    }
}
