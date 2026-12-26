@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.media.ArtworkColors
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaSessionAction
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.media.UpNextTrackInfo
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.MusicColorMode
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.appTourTarget
import ca.saboor.larpdot.ui.components.AudioOutputButton
import ca.saboor.larpdot.ui.components.AudioOutputChip
import ca.saboor.larpdot.ui.components.RollingCounterText
import ca.saboor.larpdot.ui.components.RollingMarqueeText
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.visualizer.BpmChip
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.rememberBpmPulse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Expanded Dynamic Island card content following mtisland's layout:
 * Top Row: Large rounded album art (54dp) on left, center hole punch clearance, right animated equalizer.
 * Middle: Track title & artist with single-line ellipsis and 1-tap player launch.
 * Scrubber: Interactive drag & tap scrub bar, elapsed time on left, remaining time (-M:SS) on right.
 * Controls: Apple-style Previous, Circular Play/Pause, and Next buttons.
 */
@Composable
internal fun ExpandedIslandContent(
    mediaInfo: MediaTrackInfo,
    cutoutDiameterDp: Dp,
    isExpanded: Boolean,
    onCollapse: () -> Unit,
    cardWidth: Dp,
    cutoutCenterX: Dp,
    cutoutCenterY: Dp,
    modifier: Modifier = Modifier,
    lyrics: (@Composable () -> Unit)? = null,
    lyricsPosition: OverlayPreferences.ExpandedLyricsPosition = OverlayPreferences.ExpandedLyricsPosition.BELOW_PLAYER,
    topContentInset: Dp = 0.dp,
    albumArtStyle: OverlayPreferences.ExpandedBackgroundStyle = OverlayPreferences.musicExpandedBackgroundFlow.collectAsState().value.artworkStyle,
    showAlbumArt: Boolean = OverlayPreferences.showExpandedAlbumArtFlow.collectAsState().value,
    artworkAnchor: ArtworkAnchor? = null,
    visualizerAnchor: IslandElementAnchor? = null,
    showProgressSquiggles: Boolean = OverlayPreferences.showProgressSquigglesFlow.collectAsState().value,
    progressBarColorMode: MusicColorMode = OverlayPreferences.progressBarColorModeFlow.collectAsState().value,
    timestampPlacement: OverlayPreferences.ProgressTimestampPlacement = OverlayPreferences.progressTimestampPlacementFlow.collectAsState().value,
    playbackControlsStyle: OverlayPreferences.PlaybackControlsStyle = OverlayPreferences.playbackControlsStyleFlow.collectAsState().value,
    trackInfoStyle: OverlayPreferences.TrackInfoStyle = OverlayPreferences.trackInfoStyleFlow.collectAsState().value,
    elementVisibility: OverlayPreferences.ExpandedElementVisibility = OverlayPreferences.expandedElementVisibilityFlow.collectAsState().value,
    nestedShape: OverlayPreferences.NestedAlbumArtShape = OverlayPreferences.expandedAlbumArtShapeFlow.collectAsState().value,
    nestedRotation: Float = OverlayPreferences.expandedAlbumArtRotationFlow.collectAsState().value,
    showDominantGlow: Boolean = OverlayPreferences.showExpandedDominantColorGlowFlow.collectAsState().value,
    glowSides: OverlayPreferences.ExpandedGlowSides = OverlayPreferences.expandedGlowSidesFlow.collectAsState().value,
    cameraCoverStyle: OverlayPreferences.CameraCoverStyle = OverlayPreferences.cameraCoverStyleFlow.collectAsState().value,
    backgroundOpacity: Float = rememberExpandedBackgroundOpacity(),
    backgroundShape: Shape = RectangleShape,
    expandedCutoutSpan: Dp = cutoutDiameterDp,
    waveformBandCount: Int = OverlayPreferences.waveformBandCountFlow.collectAsState().value,
    bpmPulseEnabled: Boolean = OverlayPreferences.expandedBpmPulseEnabledFlow.collectAsState().value,
    pulseAmount: Float = OverlayPreferences.pulseAmountFlow.collectAsState().value,
    showExpandedProgressRing: Boolean = OverlayPreferences.showExpandedProgressOutlineFlow.collectAsState().value,
    progressProvider: (() -> Float)? = null,
    onAlbumArtClick: (() -> Unit)? = null,
    onVisualizerClick: (() -> Unit)? = null,
    onProgressBarClick: (() -> Unit)? = null,
    onPlaybackControlsClick: (() -> Unit)? = null,
    onTrackInfoClick: (() -> Unit)? = null,
    onAudioOutputClick: (() -> Unit)? = null,
    onBpmChipClick: (() -> Unit)? = null,
    onAppActionsClick: (() -> Unit)? = null,
    onPlaybackSpeedClick: (() -> Unit)? = null,
    highlightAlbumArt: Boolean = false,
    highlightVisualizer: Boolean = false,
    highlightProgressBar: Boolean = false,
    highlightPlaybackControls: Boolean = false,
    highlightTrackInfo: Boolean = false,
    highlightAudioOutput: Boolean = false,
    highlightBpmChip: Boolean = false,
    highlightAppActions: Boolean = false,
    highlightPlaybackSpeed: Boolean = false,
    showHiddenElements: Boolean = false,
    drawBackground: Boolean = true,
    drawCameraCover: Boolean = true,
) {
    val context = LocalContext.current
    val artworkPosition by OverlayPreferences.expandedArtworkPositionFlow.collectAsState()
    val artworkAbove = artworkPosition == OverlayPreferences.ExpandedArtworkPosition.ABOVE
    val artworkShape = nestedAlbumArtShape(nestedShape, nestedRotation)
    val density = LocalDensity.current
    val hapticFeedback = LocalHapticFeedback.current
    val rawMusicColors = musicArtworkColors(mediaInfo)
    val animatedPrimaryColor by animateIslandColor(rawMusicColors.primary, label = "music_primary_color")
    val animatedSecondaryColor by animateIslandColor(rawMusicColors.secondary, label = "music_secondary_color")
    val musicColors = ArtworkColors(animatedPrimaryColor, animatedSecondaryColor)
    val accentColor = animatedPrimaryColor

    val currentBpm by BpmDetector.currentBpm.collectAsState()
    val audioOutputStyle by OverlayPreferences.audioOutputStyleFlow.collectAsState()
    val audioOutputPosition by OverlayPreferences.expandedAudioOutputPositionFlow.collectAsState()
    val audioOutputBackground by OverlayPreferences.audioOutputBackgroundFlow.collectAsState()
    val bpmChipBackground by OverlayPreferences.bpmChipBackgroundFlow.collectAsState()
    val quickSeekSeconds by OverlayPreferences.musicQuickSeekSecondsFlow.collectAsState()
    val ambient = LocalAmbientTime.current != null
    val showControls = listControlsVisible
    val needsTempo = !ambient && (bpmPulseEnabled || elementVisibility.bpm)
    LaunchedEffect(mediaInfo.title, mediaInfo.artist, needsTempo) {
        if (needsTempo && mediaInfo.title.isNotBlank()) {
            BpmDetector.syncTrack(mediaInfo.title, mediaInfo.artist)
        }
    }
    val livePositionMs = rememberLiveMediaPositionMs(mediaInfo, useLiveStream = progressProvider == null)
    val bpmPulseState = rememberBpmPulse(
        bpm = currentBpm,
        positionMsProvider = { livePositionMs.value },
        isPlaying = mediaInfo.isPlaying,
        enabled = bpmPulseEnabled,
    )

    val albumArtPlaybackScaleState = animateIslandFloat(
        targetValue = if (mediaInfo.isPlaying) 1f else 0.86f,
        animationSpec = LarpMotion.fade(260),
        label = "album_art_playback_scale",
    )
    val albumArtPlaybackAlphaState = animateIslandFloat(
        targetValue = if (mediaInfo.isPlaying) 1f else 0.55f,
        animationSpec = LarpMotion.fade(260),
        label = "album_art_playback_alpha",
    )

    // Interactive scrub state
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val activeFractionProvider: () -> Float = {
        if (isDragging) {
            dragFraction
        } else if (progressProvider != null) {
            progressProvider()
        } else if (mediaInfo.durationMs > 0) {
            (livePositionMs.value.toFloat() / mediaInfo.durationMs).coerceIn(0f, 1f)
        } else {
            0f
        }
    }
    val expandedArtProgressProvider = if (showExpandedProgressRing && mediaInfo.hasMedia && mediaInfo.durationMs > 0L) {
        activeFractionProvider
    } else null

    val canSwipeTracks = isExpanded && mediaInfo.hasMedia && progressProvider == null
    val artworkSwipe = rememberTrackArtworkSwipe(
        mediaInfo,
        enabled = canSwipeTracks && (showAlbumArt || elementVisibility.trackInfo),
        slideTrackInfo = elementVisibility.trackInfo,
    )

    fun swipeTrack(direction: Int, velocity: Float) {
        artworkSwipe?.commit(mediaInfo, direction, velocity)
        hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
        if (direction < 0) MediaPlaybackState.skipNext() else MediaPlaybackState.skipPrevious()
    }

    val scrubCallbacks = remember(mediaInfo.durationMs) {
        ScrubCallbacks(
            onDragStart = { fraction ->
                isDragging = true
                dragFraction = fraction
            },
            onDragChange = { fraction -> dragFraction = fraction },
            onDragEnd = { fraction ->
                if (mediaInfo.durationMs > 0) {
                    MediaPlaybackState.seekTo((fraction * mediaInfo.durationMs).toLong())
                }
                isDragging = false
            },
            onDragCancel = { isDragging = false },
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .islandSideSwipe(
                identity = mediaInfo.hasMedia,
                onSwipeLeft = if (canSwipeTracks) ({ swipeTrack(-1, it) }) else null,
                onSwipeRight = if (canSwipeTracks) ({ swipeTrack(1, it) }) else null,
                threshold = 32.dp,
                onPull = { distance -> artworkSwipe?.drag(distance ?: 0f) },
                onRelease = { velocity -> artworkSwipe?.release(velocity) },
            )
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onCollapse() })
            }
    ) {
        if (drawBackground) {
            ExpandedImageBackground(
                bitmap = mediaInfo.albumArt,
                particleColor = musicColors.primary,
                style = albumArtStyle,
                isVertical = artworkAbove,
                backgroundOpacity = backgroundOpacity,
                modifier = Modifier.matchParentSize().clip(backgroundShape),
            )
        }

        if (drawCameraCover) {
            CameraCover(
                style = cameraCoverStyle,
                centerX = cutoutCenterX,
                centerY = cutoutCenterY,
                diameter = cutoutDiameterDp,
                modifier = Modifier.matchParentSize().clip(backgroundShape),
            )
        }

        if (drawBackground && showDominantGlow && (glowSides.left || glowSides.right || glowSides.bottom || glowSides.top)) {
            ExpandedDominantGlowLayer(
                accentColor = accentColor,
                glowSides = glowSides,
                modifier = Modifier.matchParentSize().clip(backgroundShape).listDecorationMotion(),
                glowAlphaProvider = {
                    if (bpmPulseEnabled && mediaInfo.isPlaying) {
                        0.16f + (0.22f * bpmPulseState.value * pulseAmount)
                    } else {
                        0.25f
                    }
                },
            )
        }

        val bpmPulseScale: () -> Float = {
            if (bpmPulseEnabled && mediaInfo.isPlaying) 1f + (0.08f * bpmPulseState.value * pulseAmount) else 1f
        }
        val cutoutFromStart = if (LocalLayoutDirection.current == LayoutDirection.Ltr) cutoutCenterX else cardWidth - cutoutCenterX
        val layoutParams = ExpandedLayoutParams(
            context = context,
            hapticFeedback = hapticFeedback,
            mediaInfo = mediaInfo,
            livePositionMs = livePositionMs,
            topContentInset = topContentInset,
            cardWidth = cardWidth,
            cutoutStart = cutoutFromStart - expandedCutoutSpan / 2f,
            cutoutSpan = expandedCutoutSpan,
            showAlbumArt = showAlbumArt,
            artworkAnchor = artworkAnchor,
            visualizerAnchor = visualizerAnchor,
            artworkShape = artworkShape,
            artworkSwipe = artworkSwipe,
            albumArtPlaybackScaleState = albumArtPlaybackScaleState,
            albumArtPlaybackAlphaState = albumArtPlaybackAlphaState,
            expandedArtProgressProvider = expandedArtProgressProvider,
            accentColor = accentColor,
            musicColors = musicColors,
            currentBpm = currentBpm,
            audioOutputStyle = audioOutputStyle,
            audioOutputPosition = audioOutputPosition.takeIf { showControls },
            audioOutputBackground = audioOutputBackground,
            bpmChipBackground = bpmChipBackground,
            quickSeekStepMs = quickSeekSeconds.coerceIn(5, 60) * 1000L,
            trackInfoStyle = trackInfoStyle,
            elementVisibility = if (showControls) elementVisibility else elementVisibility.copy(
                mainControls = false, appActions = false, playbackSpeed = false,
            ),
            waveformBandCount = waveformBandCount,
            playbackControlsStyle = playbackControlsStyle,
            progressBarColorMode = progressBarColorMode,
            timestampPlacement = timestampPlacement,
            showProgressSquiggles = showProgressSquiggles,
            activeFractionProvider = activeFractionProvider,
            scrubCallbacks = scrubCallbacks,
            bpmPulseScale = bpmPulseScale,
            onCollapse = onCollapse,
            onAlbumArtClick = onAlbumArtClick,
            onTrackInfoClick = onTrackInfoClick,
            onAudioOutputClick = onAudioOutputClick,
            onVisualizerClick = onVisualizerClick,
            onProgressBarClick = onProgressBarClick,
            onPlaybackControlsClick = onPlaybackControlsClick,
            onBpmChipClick = onBpmChipClick,
            onAppActionsClick = onAppActionsClick,
            onPlaybackSpeedClick = onPlaybackSpeedClick,
            highlightAlbumArt = highlightAlbumArt,
            highlightTrackInfo = highlightTrackInfo,
            highlightAudioOutput = highlightAudioOutput,
            highlightVisualizer = highlightVisualizer,
            highlightProgressBar = highlightProgressBar,
            highlightPlaybackControls = highlightPlaybackControls,
            highlightBpmChip = highlightBpmChip,
            highlightAppActions = highlightAppActions,
            highlightPlaybackSpeed = highlightPlaybackSpeed,
            showHiddenElements = showHiddenElements,
        )

        ExpandedPlayerLayout(layoutParams, artworkAbove, lyrics, lyricsPosition)
    }
}

private val singleAlbumSuffix = Regex("""\s*[-–—]\s*Single$""", RegexOption.IGNORE_CASE)

private fun displayTrackAlbum(title: String, album: String): String {
    val albumName = album.trim()
    val trackTitle = title.trim()
    return if (albumName.equals(trackTitle, ignoreCase = true) ||
        singleAlbumSuffix.replace(albumName, "").trimEnd().equals(trackTitle, ignoreCase = true)
    ) "" else album
}

private val MediaTrackInfo.displayAlbum get() = displayTrackAlbum(title, album)

private class ExpandedLayoutParams(
    val context: Context,
    val hapticFeedback: HapticFeedback,
    val mediaInfo: MediaTrackInfo,
    val livePositionMs: State<Long>,
    val topContentInset: Dp,
    val cardWidth: Dp,
    val cutoutStart: Dp,
    val cutoutSpan: Dp,
    val showAlbumArt: Boolean,
    val artworkAnchor: ArtworkAnchor?,
    val visualizerAnchor: IslandElementAnchor?,
    val artworkShape: Shape,
    val artworkSwipe: TrackArtworkSwipe?,
    val albumArtPlaybackScaleState: State<Float>,
    val albumArtPlaybackAlphaState: State<Float>,
    val expandedArtProgressProvider: (() -> Float)?,
    val accentColor: Color,
    val musicColors: ArtworkColors,
    val currentBpm: Float?,
    val audioOutputStyle: OverlayPreferences.AudioOutputStyle,
    val audioOutputPosition: OverlayPreferences.ExpandedAudioOutputPosition?,
    val audioOutputBackground: Boolean,
    val bpmChipBackground: Boolean,
    val quickSeekStepMs: Long,
    val trackInfoStyle: OverlayPreferences.TrackInfoStyle,
    val elementVisibility: OverlayPreferences.ExpandedElementVisibility,
    val waveformBandCount: Int,
    val playbackControlsStyle: OverlayPreferences.PlaybackControlsStyle,
    val progressBarColorMode: MusicColorMode,
    val timestampPlacement: OverlayPreferences.ProgressTimestampPlacement,
    val showProgressSquiggles: Boolean,
    val activeFractionProvider: () -> Float,
    val scrubCallbacks: ScrubCallbacks,
    val bpmPulseScale: () -> Float,
    val onCollapse: () -> Unit,
    val onAlbumArtClick: (() -> Unit)?,
    val onTrackInfoClick: (() -> Unit)?,
    val onAudioOutputClick: (() -> Unit)?,
    val onVisualizerClick: (() -> Unit)?,
    val onProgressBarClick: (() -> Unit)?,
    val onPlaybackControlsClick: (() -> Unit)?,
    val onBpmChipClick: (() -> Unit)?,
    val onAppActionsClick: (() -> Unit)?,
    val onPlaybackSpeedClick: (() -> Unit)?,
    val highlightAlbumArt: Boolean,
    val highlightTrackInfo: Boolean,
    val highlightAudioOutput: Boolean,
    val highlightVisualizer: Boolean,
    val highlightProgressBar: Boolean,
    val highlightPlaybackControls: Boolean,
    val highlightBpmChip: Boolean,
    val highlightAppActions: Boolean,
    val highlightPlaybackSpeed: Boolean,
    val showHiddenElements: Boolean,
) {
    val isArtworkHidden get() = !showAlbumArt
    val showsArtwork get() = (showAlbumArt || showHiddenElements) && mediaInfo.albumArt != null
    val isTrackInfoHidden get() = !elementVisibility.trackInfo
    val visibleTrackInfoStyle: OverlayPreferences.TrackInfoStyle
        get() = when {
            elementVisibility.trackInfo -> trackInfoStyle
            showHiddenElements -> if (
                trackInfoStyle.showTitle ||
                (trackInfoStyle.showArtist && mediaInfo.artist.isNotBlank()) ||
                (trackInfoStyle.showAlbum && mediaInfo.displayAlbum.isNotBlank())
            ) trackInfoStyle else trackInfoStyle.copy(showTitle = true)
            else -> trackInfoStyle.copy(showTitle = false, showArtist = false, showAlbum = false)
        }
    val showsTrackText get() = (elementVisibility.trackInfo || showHiddenElements) &&
        (visibleTrackInfoStyle.showTitle || (visibleTrackInfoStyle.showArtist && mediaInfo.artist.isNotBlank()) ||
            (visibleTrackInfoStyle.showAlbum && mediaInfo.displayAlbum.isNotBlank()))
    val showsAudioOutputChip get() = audioOutputStyle == OverlayPreferences.AudioOutputStyle.CHIP
    val showsAudioOutputButton get() = audioOutputStyle == OverlayPreferences.AudioOutputStyle.BUTTON
    val audioOutputInTrackInfo get() = audioOutputPosition == OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_ARTIST
    val displayBpm: Float? get() = currentBpm ?: if (showHiddenElements) 120f else null
    val isBpmHidden get() = !elementVisibility.bpm
    val showsBpm get() = (elementVisibility.bpm || showHiddenElements) && displayBpm != null
    val showsInlineBpm get() = showsBpm
    val isVisualizerHidden get() = !elementVisibility.visualizer
    val showsVisualizer get() = elementVisibility.visualizer || showHiddenElements
    val isProgressHidden get() = !elementVisibility.progress
    val showsProgress get() = elementVisibility.progress || showHiddenElements
    val isMainControlsHidden get() = !elementVisibility.mainControls
    val showsMainControls get() = elementVisibility.mainControls || showHiddenElements
    val isPreviousHidden get() = !elementVisibility.mainControls || !elementVisibility.skipPrevious
    val showsPrevious get() = (elementVisibility.mainControls && elementVisibility.skipPrevious) || showHiddenElements
    val isPlayPauseHidden get() = !elementVisibility.mainControls || !elementVisibility.playPause
    val showsPlayPause get() = (elementVisibility.mainControls && elementVisibility.playPause) || showHiddenElements
    val isNextHidden get() = !elementVisibility.mainControls || !elementVisibility.skipNext
    val showsNext get() = (elementVisibility.mainControls && elementVisibility.skipNext) || showHiddenElements
    val isPlaybackSpeedHidden get() = !elementVisibility.playbackSpeed
    val showsPlaybackSpeed get() = if (showHiddenElements) true else (mediaInfo.canSetPlaybackSpeed && elementVisibility.playbackSpeed)
    val isAppActionsHidden get() = !elementVisibility.appActions
    private val realSessionActions get() = mediaInfo.visibleSessionActions()
    val sessionActions get() = if (elementVisibility.appActions || showHiddenElements) realSessionActions else emptyList()
    val showsPlaceholderAppActions get() = showHiddenElements && realSessionActions.isEmpty()
}

private class ScrubCallbacks(
    val onDragStart: (Float) -> Unit,
    val onDragChange: (Float) -> Unit,
    val onDragEnd: (Float) -> Unit,
    val onDragCancel: () -> Unit,
)

private val ExpandedHighlightShape8 = RoundedCornerShape(8.dp)
private val ExpandedHighlightShape10 = RoundedCornerShape(10.dp)

// Interpolate the two finished insets. Reapplying the player's minimum and maximum
// padding at each intermediate width makes the artwork change speed mid-move.
private inline fun MeasureScope.playerSpacing(
    list: ListMotion?, initial: Dp, spacing: (Float) -> Float,
): Int {
    val morph = list?.morph ?: return initial.roundToPx()
    val endWidth = morph.widthAt(1f, ambientInset.roundToPx()).toDp().value
    return androidx.compose.ui.util.lerp(initial.roundToPx(), spacing(endWidth).dp.roundToPx(), list.progress(isLookingAhead))
}

@Composable
private fun ExpandedMusicHeader(
    p: ExpandedLayoutParams,
    titleStyle: TextStyle,
    artistStyle: TextStyle,
    availableWidth: Dp,
    showsInlineBpm: Boolean,
    showsHeaderVisualizer: Boolean,
    artworkAbove: Boolean,
    artworkTop: Dp,
    infoTop: Dp,
    artworkGap: Dp,
    controlsGap: Dp,
    cornerTop: Dp,
    artworkBase: Dp,
    controlsOnly: Boolean,
    leftControl: @Composable () -> Unit,
    audioOnlyRight: Boolean,
    artwork: @Composable () -> Unit,
    info: @Composable () -> Unit,
    controls: @Composable (visualizerMaxWidth: Dp) -> Unit,
    corner: @Composable () -> Unit,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val trackStyle = p.visibleTrackInfoStyle
    val albumTextStyle = MaterialTheme.typography.bodySmall
    val titleText = p.mediaInfo.title.ifEmpty { "No Media Playing" }
    val artist = p.mediaInfo.artist.takeIf { trackStyle.showArtist && it.isNotBlank() }
    val album = p.mediaInfo.displayAlbum.takeIf { trackStyle.showAlbum && it.isNotBlank() }
    val inlineAlbum = trackStyle.albumBesideArtist && artist != null && album != null
    val desiredTrackWidth = remember(
        textMeasurer, density, showsHeaderVisualizer, trackStyle.showTitle, titleText, titleStyle,
        artist, album, inlineAlbum, artistStyle, albumTextStyle, showsInlineBpm, p.audioOutputInTrackInfo, p.showsAudioOutputChip,
    ) {
        if (!showsHeaderVisualizer) return@remember 0.dp
        fun textWidth(text: String, style: TextStyle): Dp = with(density) {
            textMeasurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp()
        }
        val audioWidth = if (p.audioOutputInTrackInfo) (if (p.showsAudioOutputChip) 84.dp else 34.dp) else 0.dp
        val bpmWidth = if (showsInlineBpm) 64.dp else 0.dp
        val footerWidth = audioWidth + bpmWidth + (if (p.audioOutputInTrackInfo && showsInlineBpm) 6.dp else 0.dp)
        maxOf(
            if (trackStyle.showTitle) textWidth(titleText, titleStyle) else 0.dp,
            if (artist != null) textWidth(if (inlineAlbum) "$artist • $album" else artist, artistStyle) else 0.dp,
            if (album != null && !inlineAlbum) textWidth(album, albumTextStyle) else 0.dp,
            footerWidth,
        )
    }
    val list = LocalListMotion.current
    val sides = remember { ListElementSize() }
    val infoTops = remember { ListElementSize() }
    val visualizerMaxWidth = (availableWidth - desiredTrackWidth).coerceIn(minOf(22.dp, availableWidth), availableWidth)
    // Measure the corner in the same pass as its neighbors. A new BPM or audio
    // route should never change the size of the cover or add padding to the whole card.
    Layout(
        contents = listOf(artwork, info, { controls(visualizerMaxWidth) }, corner, leftControl),
        modifier = Modifier.fillMaxWidth(),
    ) { (artSlot, infoSlot, controlsSlot, cornerSlot, leftSlot), constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = 6.dp.roundToPx()
        val progress = list?.progress(isLookingAhead) ?: 0f
        val controlsFraction = if (controlsOnly) 1f - progress else 1f
        val rightGap = (controlsGap.toPx() * controlsFraction).roundToInt()
        val beside = artSlot.isNotEmpty() && !artworkAbove
        // In the list, the header is clear of the camera. Size the square artwork from
        // the actual labels, including the shrinking output chip, in the same measure pass.
        val listGap = if (artworkGap > 0.dp) playerSpacing(list, artworkGap, ::musicArtworkGapDp) else 0
        val sizeToLabels = beside && list != null
        val fixedArt = if (sizeToLabels) null else artSlot.singleOrNull()?.measure(loose)
        val reserved = fixedArt?.width ?: sides.size(list, isLookingAhead) ?: artworkBase.roundToPx()
        val infoX = if (beside) reserved + listGap else 0
        val buttons = controlsSlot.singleOrNull()?.measure(loose.copy(maxWidth = (width - infoX).coerceAtLeast(0)))
        val buttonsX = width - (buttons?.width ?: 0)
        val infoEnd = (buttonsX - rightGap).coerceAtLeast(infoX)
        val labels = infoSlot.singleOrNull()?.measure(loose.copy(maxWidth = infoEnd - infoX))
        val art = if (sizeToLabels) {
            val minText = if (labels == null) 0 else 96.dp.roundToPx()
            val maxSide = (infoEnd - listGap - minText).coerceAtLeast(32.dp.roundToPx())
            val desired = maxOf(artworkBase.roundToPx(), labels?.height ?: 0).coerceAtMost(maxSide)
            val side = sides.resolve(list, isLookingAhead, desired)
            artSlot.single().measure(Constraints.fixed(side, side))
        } else fixedArt
        val artWidth = art?.width ?: 0
        val artX = if (artworkAbove) (width - artWidth) / 2 else 0
        val cornerSpace = if (beside) (width - artWidth - gap).coerceAtLeast(0) else width
        val chips = cornerSlot.singleOrNull()?.measure(loose.copy(maxWidth = cornerSpace))
        val chipX = width - (chips?.width ?: 0)
        val chipY = cornerTop.roundToPx()
        val cornerFraction = if (audioOnlyRight) 1f - progress else 1f
        val chipBottom = if (chips != null) (chipY * cornerFraction).roundToInt() + chips.height else 0
        fun clearCorner(end: Int, top: Int) =
            if (chips != null && end + gap > chipX) maxOf(top, chipBottom + (gap * cornerFraction).roundToInt()) else top

        // A lone output control above the artwork disappears on AOD. Keep any
        // opposite chip in its corner and release only the space below the control.
        val left = leftSlot.singleOrNull()?.measure(loose)
        val leftHeight = maxOf(left?.height ?: 0, (32.dp.toPx() * (1f - progress)).roundToInt())
        val inset = when {
            list == null -> artworkTop.roundToPx()
            left != null -> leftHeight + playerSpacing(list, 22.dp, ::musicPlayerInsetDp)
            artworkTop == 0.dp -> 0
            else -> playerSpacing(list, musicPlayerInsetDp(p.cardWidth.value).dp, ::musicPlayerInsetDp)
        }
        val labelTop = when {
            list == null -> infoTop.roundToPx()
            artworkAbove -> 0
            !beside -> if (left != null || infoTop > 0.dp) inset else 0
            else -> inset + ((artWidth - (labels?.height ?: 0)) / 2).coerceAtLeast(0)
        }
        val artY = clearCorner(artX + artWidth, inset)
        val artBottom = if (art == null) 0 else artY + art.height
        val belowArt = if (artworkAbove) artBottom + 12.dp.roundToPx() else 0
        val labelsY = infoTops.resolve(list, isLookingAhead, clearCorner(infoEnd, belowArt + labelTop))
        val labelsBottom = if (labels == null) 0 else labelsY + labels.height
        val controlsTop = if (beside) artY else belowArt + labelTop
        val controlsHeight = if (beside) artBottom - artY else labels?.height ?: 0
        val centeredTop = controlsTop + ((controlsHeight - (buttons?.height ?: 0)) / 2).coerceAtLeast(0)
        val buttonsY = clearCorner(width, centeredTop)
        val buttonsBottom = if (buttons == null || buttons.height == 0) 0 else buttonsY + buttons.height
        val height = maxOf(artBottom, labelsBottom, buttonsBottom, chipBottom)
        layout(width, constraints.constrainHeight(height)) {
            art?.placeRelative(artX, artY)
            labels?.placeRelative(infoX, labelsY)
            buttons?.placeRelative(buttonsX, buttonsY)
            chips?.placeRelative(chipX, chipY)
            left?.placeRelative(0, chipY + (leftHeight - left.height) / 2)
        }
    }
}

@Composable
private fun ExpandedVisualizerSlot(
    mediaInfo: MediaTrackInfo,
    waveformBandCount: Int,
    minHeight: Dp,
    highlight: Boolean,
    onClick: (() -> Unit)?,
    visualizerAnchor: IslandElementAnchor?,
    modifier: Modifier = Modifier,
    barCornerRadius: Dp = 1.5.dp,
    contentAlignment: Alignment = Alignment.Center,
    hidden: Boolean = false,
) {
    val barWidth by OverlayPreferences.waveformBarWidthFlow.collectAsState()
    val barSpacing by OverlayPreferences.waveformBarSpacingFlow.collectAsState()
    FittedEqualizerWaveform(
        mediaInfo = mediaInfo,
        maxHeightDp = 20f,
        barCount = waveformBandCount,
        barWidth = barWidth,
        barSpacing = barSpacing,
        visualizerAnchor = visualizerAnchor,
        modifier = modifier.islandSpread()
            .then(
                if (highlight) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, ExpandedHighlightShape8)
                else Modifier
            )
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick)
                else Modifier
            )
            .hiddenPreview(hidden),
        contentAlignment = contentAlignment,
        minHeight = minHeight,
        barCornerRadius = barCornerRadius,
    )
}

@Composable
private fun ExpandedSpeedChip(p: ExpandedLayoutParams) {
    val speed = p.mediaInfo.playbackSpeed
    val canSet = p.mediaInfo.canSetPlaybackSpeed
    val label = MediaPlaybackState.formatPlaybackSpeedLabel(speed)
    val highlightedSpeed = kotlin.math.abs(speed - 1.0f) > 0.01f
    Box(
        modifier = Modifier.islandSpread()
            .islandSpringPress(enabled = p.onPlaybackSpeedClick != null || (canSet && p.onPlaybackControlsClick == null))
            .clip(RoundedCornerShape(50))
            .background(
                if (highlightedSpeed) p.accentColor.copy(alpha = 0.22f)
                else Color.White.copy(alpha = 0.12f),
            )
            .then(
                if (p.highlightPlaybackSpeed) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                } else {
                    Modifier
                }
            )
            .then(
                when {
                    p.onPlaybackSpeedClick != null -> Modifier.clickable(onClick = p.onPlaybackSpeedClick)
                    canSet && p.onPlaybackControlsClick == null -> Modifier.clickable {
                        p.hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                        MediaPlaybackState.cyclePlaybackSpeed()
                    }
                    else -> Modifier
                }
            )
            .hiddenPreview(p.isPlaybackSpeedHidden)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        RollingCounterText(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (highlightedSpeed) p.accentColor else Color.White.copy(alpha = 0.88f),
        )
    }
}

internal val SESSION_PEEK_WIDTH_DP = 36.dp
internal val SESSION_PEEK_GAP_DP = 8.dp
internal val SESSION_PEEK_SLOT_DP = SESSION_PEEK_WIDTH_DP + SESSION_PEEK_GAP_DP

internal data class SessionPeekLayout(
    val mainWidthDp: Float,
    val mainCenterShiftDp: Float,
    val hasLeftPeek: Boolean,
    val hasRightPeek: Boolean,
)

internal fun computeSessionPeekLayout(
    totalWidthDp: Float,
    hasLeftPeek: Boolean,
    hasRightPeek: Boolean,
    peekSlotDp: Float = SESSION_PEEK_SLOT_DP.value,
    minMainWidthDp: Float = 180f,
): SessionPeekLayout {
    val leftReserve = if (hasLeftPeek) peekSlotDp else 0f
    val rightReserve = if (hasRightPeek) peekSlotDp else 0f
    val mainWidth = (totalWidthDp - leftReserve - rightReserve).coerceAtLeast(minOf(minMainWidthDp, totalWidthDp))
    val actualExtra = (totalWidthDp - mainWidth).coerceAtLeast(0f)
    val actualLeft = when {
        hasLeftPeek && hasRightPeek -> actualExtra / 2f
        hasLeftPeek -> actualExtra
        else -> 0f
    }
    val actualRight = (actualExtra - actualLeft).coerceAtLeast(0f)
    return SessionPeekLayout(
        mainWidthDp = mainWidth,
        mainCenterShiftDp = (actualLeft - actualRight) / 2f,
        hasLeftPeek = hasLeftPeek && actualLeft > 0f,
        hasRightPeek = hasRightPeek && actualRight > 0f,
    )
}

internal fun computeSessionPeekHeightDp(
    mainHeightDp: Float,
    mainCornerRadiusDp: Float,
): Float {
    val safeMain = mainHeightDp.coerceAtLeast(0f)
    if (safeMain <= 0f) return 0f
    // Shorter than the main island so it tucks cleanly inside the main card's rounded corners.
    val verticalInset = maxOf(14f, mainCornerRadiusDp * 0.55f).coerceAtMost(24f)
    val minHeight = minOf(safeMain, 56f)
    return (safeMain - verticalInset * 2f).coerceAtLeast(minHeight)
}

@Composable
internal fun AdjacentSessionPeekIsland(
    session: ca.saboor.larpdot.media.AdjacentMediaSession,
    shape: Shape,
    backgroundColor: Color,
    backgroundAlpha: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    hidden: Boolean = false,
) {
    val artwork = session.albumArt?.takeUnless(Bitmap::isRecycled)
    val fallbackBrush = remember(session.dominantColor) {
        Brush.verticalGradient(
            colors = listOf(
                session.dominantColor.copy(alpha = 0.48f),
                Color.Black.copy(alpha = 0.82f),
            ),
        )
    }
    Box(
        modifier = modifier
            .islandSpringPress(pressedScale = 0.92f)
            .clip(shape)
            .background(backgroundColor.copy(alpha = backgroundAlpha), shape)
            .then(
                if (highlighted) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier
            )
            .clickable(onClick = onClick)
            .hiddenPreview(hidden),
        contentAlignment = Alignment.Center,
    ) {
        if (artwork != null) {
            Image(
                bitmap = remember(artwork) { artwork.asImageBitmap() },
                contentDescription = session.title.ifBlank { session.appName ?: "Switch media session" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f)),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(fallbackBrush),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = LarpIcons.MusicNote,
                    contentDescription = session.title.ifBlank { session.appName ?: "Switch media session" },
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ExpandedBpmChip(p: ExpandedLayoutParams) {
    val bpm = p.displayBpm ?: return
    BpmChip(
        bpm = bpm,
        showBackground = p.bpmChipBackground,
        modifier = Modifier.islandSpread()
            .islandSpringPress(enabled = p.onBpmChipClick != null)
            .then(
                if (p.highlightBpmChip) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, ExpandedHighlightShape8)
                else Modifier
            )
            .then(
                if (p.onBpmChipClick != null) Modifier.clickable(onClick = p.onBpmChipClick)
                else Modifier
            )
            .hiddenPreview(p.isBpmHidden),
    )
}

private fun MediaTrackInfo.visibleSessionActions() = sessionActions.filter {
    it.iconResourceId != 0 && it.iconPackageName != null
}.take(3)

internal val LocalSessionActionIcons = compositionLocalOf { emptyMap<Pair<String?, Int>, ImageBitmap?>() }

// Keep only the current player's buttons warm while the compact island is on screen.
@Composable
internal fun rememberSessionActionIcons(track: MediaTrackInfo): Map<Pair<String?, Int>, ImageBitmap?> {
    val visible by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
    if (!visible.appActions) return emptyMap()
    val context = LocalContext.current
    val keys = remember(track.sessionActions) {
        track.visibleSessionActions().map { it.iconPackageName to it.iconResourceId }
    }
    if (keys.isEmpty()) return emptyMap()
    return produceState(emptyMap<Pair<String?, Int>, ImageBitmap?>(), keys, LocalConfiguration.current) {
        value = withContext(Dispatchers.IO) {
            keys.associateWith { (pkg, id) -> loadMediaSessionActionIcon(context, pkg, id)?.asImageBitmap() }
        }
    }.value
}

@Composable
private fun ExpandedSessionActionButton(
    context: Context,
    action: MediaSessionAction,
    accentColor: Color,
    buttonSize: Dp,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    inactiveAlpha: Float = 0.82f,
    hapticFeedback: HapticFeedback? = null,
    onPreviewClick: (() -> Unit)? = null,
    highlight: Boolean = false,
    hidden: Boolean = false,
) {
    val icons = LocalSessionActionIcons.current
    val iconKey = action.iconPackageName to action.iconResourceId
    // Previews and a newly switched session may not have a prepared icon yet.
    val appIcon = if (iconKey in icons) icons[iconKey] else remember(iconKey, LocalConfiguration.current) {
        loadMediaSessionActionIcon(context, action.iconPackageName, action.iconResourceId)?.asImageBitmap()
    }
    if (appIcon == null) return
    val animatedTint by animateIslandColor(
        targetColor = if (action.active) accentColor else Color.White.copy(alpha = inactiveAlpha),
        baseDurationMs = 220,
        label = "session_action_tint",
    )
    IconButton(
        shapes = IconButtonDefaults.shapes(),
        onClick = {
            if (onPreviewClick != null) {
                onPreviewClick()
            } else {
                hapticFeedback?.performIslandHaptic(HapticFeedbackType.LongPress)
                MediaPlaybackState.performSessionAction(action)
            }
        },
        modifier = modifier.islandSpread()
            .islandSpringPress(pressedScale = 0.90f)
            .size(buttonSize)
            .then(
                if (highlight) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, ExpandedHighlightShape10)
                else Modifier
            )
            .hiddenPreview(hidden),
    ) {
        Image(
            bitmap = appIcon,
            contentDescription = action.label,
            colorFilter = ColorFilter.tint(animatedTint),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun ExpandedPlaceholderActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    buttonSize: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    highlight: Boolean,
    hidden: Boolean,
    modifier: Modifier = Modifier,
    inactiveAlpha: Float = 0.82f,
) {
    IconButton(
        shapes = IconButtonDefaults.shapes(),
        onClick = onClick,
        modifier = modifier.islandSpread()
            .size(buttonSize)
            .then(
                if (highlight) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, ExpandedHighlightShape10)
                else Modifier
            )
            .hiddenPreview(hidden),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = inactiveAlpha),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun ExpandedTrackProgress(
    p: ExpandedLayoutParams,
    padded: Boolean,
    persistentChips: Boolean,
    previous: @Composable () -> Unit,
    following: @Composable () -> Unit,
) {
    MusicProgressRow(p.timestampPlacement, padded, persistentChips, previous, following, wavy = p.showProgressSquiggles, bar = {
        ExpandedMusicProgressBar(
            durationMs = p.mediaInfo.durationMs,
            isPlaying = p.mediaInfo.isPlaying,
            activeFractionProvider = p.activeFractionProvider,
            colors = p.musicColors,
            colorMode = p.progressBarColorMode,
            showSquiggles = p.showProgressSquiggles,
            onDragStart = p.scrubCallbacks.onDragStart,
            onDragChange = p.scrubCallbacks.onDragChange,
            onDragEnd = p.scrubCallbacks.onDragEnd,
            onDragCancel = p.scrubCallbacks.onDragCancel,
            onProgressBarClick = p.onProgressBarClick,
            highlight = p.highlightProgressBar,
            hidden = p.isProgressHidden,
            modifier = Modifier.islandSpread(contractWidth = true),
        )
    }, times = {
        if (p.timestampPlacement == OverlayPreferences.ProgressTimestampPlacement.HIDDEN) return@MusicProgressRow
        val timeTextStyle = MaterialTheme.typography.labelSmall
        var showTotalDuration by remember { mutableStateOf(false) }
        Box(Modifier.islandSpread().hiddenPreview(p.isProgressHidden)) {
            MediaTimeLabel(
                positionState = p.livePositionMs,
                modifier = Modifier.morphingIslandText(SharedIslandText.ELAPSED_TIME),
                style = timeTextStyle,
                onClick = p.onProgressBarClick,
            )
        }
        Box(Modifier.islandSpread().hiddenPreview(p.isProgressHidden)) {
            MediaTimeLabel(
                positionState = p.livePositionMs,
                display = if (showTotalDuration) MediaTimeDisplay.TOTAL else MediaTimeDisplay.REMAINING,
                durationMs = p.mediaInfo.durationMs,
                style = timeTextStyle,
                modifier = Modifier.morphingIslandText(SharedIslandText.REMAINING_TIME.takeUnless { showTotalDuration }),
                onClick = p.onProgressBarClick ?: {
                    p.hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                    showTotalDuration = !showTotalDuration
                },
            )
        }
    })
}

private fun quickSeekHandler(p: ExpandedLayoutParams, deltaMs: Long): (() -> Unit)? =
    if (p.onPlaybackControlsClick == null && p.mediaInfo.durationMs > 0L) {
        {
            p.hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
            MediaPlaybackState.seekBy(deltaMs)
        }
    } else null

@OptIn(ExperimentalFoundationApi::class)
internal data class ExpandedTopChipSlots(
    val leftSlotWidthDp: Float,
    val centerGapDp: Float,
    val rightSlotWidthDp: Float,
    val belowCamera: Boolean,
)

internal fun computeExpandedTopChipSlots(
    cardWidthDp: Float,
    horizontalPaddingDp: Float,
    topContentInsetDp: Float,
    cutoutStartDp: Float,
    cutoutSpanDp: Float,
    hasTopLeft: Boolean,
    hasTopRight: Boolean,
    cameraMarginDp: Float = 8f,
    minChipSlotDp: Float = 60f,
): ExpandedTopChipSlots {
    val innerWidth = (cardWidthDp - horizontalPaddingDp * 2f).coerceAtLeast(0f)
    if (innerWidth <= 0f) {
        return ExpandedTopChipSlots(0f, 0f, 0f, belowCamera = false)
    }
    val hasCutout = topContentInsetDp > 0f && cutoutSpanDp > 0f
    if (hasCutout) {
        val cutoutEndDp = cutoutStartDp + cutoutSpanDp
        val leftRoom = (cutoutStartDp - horizontalPaddingDp - cameraMarginDp).coerceIn(0f, innerWidth)
        val rightRoom = ((cardWidthDp - horizontalPaddingDp) - (cutoutEndDp + cameraMarginDp)).coerceIn(0f, innerWidth)
        val leftFits = !hasTopLeft || leftRoom >= minChipSlotDp
        val rightFits = !hasTopRight || rightRoom >= minChipSlotDp
        if (leftFits && rightFits && leftRoom + rightRoom <= innerWidth) {
            return ExpandedTopChipSlots(
                leftSlotWidthDp = leftRoom,
                centerGapDp = (innerWidth - leftRoom - rightRoom).coerceAtLeast(0f),
                rightSlotWidthDp = rightRoom,
                belowCamera = false,
            )
        }
        // The requested chips do not fit beside the cutout. Use the full row below it.
    }
    val gap = if (hasTopLeft && hasTopRight) 8f else 0f
    val left = when {
        hasTopLeft && hasTopRight -> ((innerWidth - gap) / 2f).coerceAtLeast(0f)
        hasTopLeft -> innerWidth
        else -> 0f
    }
    val right = when {
        hasTopLeft && hasTopRight -> (innerWidth - gap - left).coerceAtLeast(0f)
        hasTopRight -> innerWidth
        else -> 0f
    }
    return ExpandedTopChipSlots(
        leftSlotWidthDp = left,
        centerGapDp = (innerWidth - left - right).coerceAtLeast(0f),
        rightSlotWidthDp = right,
        belowCamera = hasCutout,
    )
}

@Composable
private fun ExpandedAudioOutputControl(
    p: ExpandedLayoutParams,
    modifier: Modifier = Modifier,
    compactButtonSize: Dp = 36.dp,
    maxChipWidth: Dp = 132.dp,
) {
    val onClick = p.onAudioOutputClick ?: {
        AudioOutputTracker.openOutputSwitcher(p.context, p.mediaInfo.playerPackageName)
        p.onCollapse()
    }
    val moving = modifier.listControlMotion(horizontal = true)
    if (p.showsAudioOutputChip) {
        AudioOutputChip(
            onClick = onClick,
            modifier = moving.islandSpread(),
            highlighted = p.highlightAudioOutput,
            showBackground = p.audioOutputBackground,
            maxWidth = maxChipWidth,
        )
    } else {
        AudioOutputButton(
            onClick = onClick,
            highlighted = p.highlightAudioOutput,
            modifier = moving.islandSpread(),
            showBackground = p.audioOutputBackground,
            buttonSize = compactButtonSize,
        )
    }
}

@Composable
private fun rememberEstimatedTrackInfoHeightDp(
    p: ExpandedLayoutParams,
    titleTextStyle: TextStyle,
    artistTextStyle: TextStyle,
    titleArtistSpacing: Dp,
    showFooterRow: Boolean,
): Dp {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val trackStyle = p.visibleTrackInfoStyle
    val albumTextStyle = MaterialTheme.typography.bodySmall
    val chipTextStyle = MaterialTheme.typography.labelSmall
    val showTitle = trackStyle.showTitle
    val showArtist = trackStyle.showArtist && p.mediaInfo.artist.isNotBlank()
    val showAlbum = trackStyle.showAlbum && p.mediaInfo.displayAlbum.isNotBlank()
    val inlineAlbum = trackStyle.albumBesideArtist && showArtist && showAlbum
    return remember(
        textMeasurer, density, titleTextStyle, artistTextStyle, albumTextStyle, chipTextStyle,
        titleArtistSpacing, showTitle, showArtist, showAlbum, inlineAlbum,
        showFooterRow, p.highlightTrackInfo,
    ) {
        fun lineHeightDp(style: TextStyle): Dp = with(density) {
            textMeasurer.measure("Ag", style, maxLines = 1, softWrap = false).size.height.toDp()
        }
        var total = 0.dp
        if (showTitle) {
            total += lineHeightDp(titleTextStyle)
        }
        if (showArtist) {
            if (showTitle) total += titleArtistSpacing
            total += lineHeightDp(artistTextStyle)
        }
        if (showAlbum && !inlineAlbum) {
            if (showTitle || showArtist) total += 2.dp
            total += lineHeightDp(albumTextStyle)
        }
        if (showFooterRow) {
            if (showTitle || showArtist || (showAlbum && !inlineAlbum)) total += 6.dp
            total += maxOf(13.dp, lineHeightDp(chipTextStyle)) + 6.dp
        }
        if (p.highlightTrackInfo && total > 0.dp) total += 8.dp
        total
    }
}

@Composable
private fun ExpandedPlayerArtwork(
    p: ExpandedLayoutParams,
    artworkSize: Dp,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val artwork = p.mediaInfo.albumArt ?: return
    val shape = p.artworkShape
    ExpandedArtwork(
        artwork = artwork,
        swipe = p.artworkSwipe,
        queuedArtwork = p.mediaInfo.upNext?.albumArt,
        trackChanged = p.artworkSwipe?.change?.incomingTrack(SwipeTrackInfo.from(p.mediaInfo)) != null,
        anchor = p.artworkAnchor,
        shape = shape,
        opacity = { p.albumArtPlaybackAlphaState.value },
        progressProvider = p.expandedArtProgressProvider,
        progressColor = p.accentColor,
        progressStrokeWidth = if (large) 3.5.dp else 2.5.dp,
        progressGap = if (large) 3.dp else 2.dp,
        modifier = modifier
            .size(artworkSize).islandSpread()
            .then(if (p.highlightAlbumArt) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .then(
                if (p.onAlbumArtClick != null || large) Modifier.clickable {
                    p.onAlbumArtClick?.invoke() ?: openPlayerApp(p.context, p.mediaInfo)
                } else Modifier,
            )
            .hiddenPreview(p.isArtworkHidden)
            .graphicsLayer {
                val scale = p.albumArtPlaybackScaleState.value
                scaleX = scale
                scaleY = scale
                alpha = p.albumArtPlaybackAlphaState.value
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
    )
}

@Composable
private fun ExpandedVisualizerChip(
    p: ExpandedLayoutParams,
    roundedBars: Boolean,
    maxWidth: Dp,
    height: Dp = 20.dp,
    contentAlignment: Alignment = if (roundedBars) Alignment.Center else Alignment.CenterEnd,
    modifier: Modifier = Modifier,
) {
    ExpandedVisualizerSlot(
        mediaInfo = p.mediaInfo,
        waveformBandCount = p.waveformBandCount,
        minHeight = if (roundedBars) 4.dp else 3.dp,
        barCornerRadius = if (roundedBars) 2.dp else 1.5.dp,
        highlight = p.highlightVisualizer,
        onClick = p.onVisualizerClick,
        visualizerAnchor = p.visualizerAnchor,
        contentAlignment = contentAlignment,
        hidden = p.isVisualizerHidden,
        modifier = modifier.widthIn(max = maxWidth).height(height),
    )
}

@Composable
private fun ExpandedPlayerLayout(
    p: ExpandedLayoutParams,
    artworkAbove: Boolean,
    lyrics: (@Composable () -> Unit)?,
    lyricsPosition: OverlayPreferences.ExpandedLyricsPosition,
) {
    val density = LocalDensity.current
    val artworkSizeOption by OverlayPreferences.expandedArtworkSizeFlow.collectAsState()
    val playPausePosition by OverlayPreferences.expandedPlayPausePositionFlow.collectAsState()
    val bpmPosition by OverlayPreferences.expandedBpmPositionFlow.collectAsState()
    val trackTextSize by OverlayPreferences.expandedTrackTextSizeFlow.collectAsState()
    val visualizerStyle by OverlayPreferences.expandedVisualizerStyleFlow.collectAsState()
    val visualizerPosition by OverlayPreferences.expandedVisualizerPositionFlow.collectAsState()
    val artworkOnTop = p.showsArtwork && artworkAbove
    val artworkBeside = p.showsArtwork && !artworkAbove
    val smallArtwork = artworkSizeOption == OverlayPreferences.ExpandedArtworkSize.SMALL
    val headerPosition = playPausePosition.resolve(LocalConfiguration.current.smallestScreenWidthDp) ==
        OverlayPreferences.ExpandedPlayPausePosition.HEADER
    val playInHeader = p.showsPlayPause && headerPosition

    val inlineBpm = bpmPosition == OverlayPreferences.ExpandedBpmPosition.BESIDE_ARTIST && p.showsInlineBpm
    val bpmTopLeft = p.showsBpm && bpmPosition == OverlayPreferences.ExpandedBpmPosition.TOP_LEFT
    val bpmTopRight = p.showsBpm && bpmPosition == OverlayPreferences.ExpandedBpmPosition.TOP_RIGHT
    val bpmWithActions = p.showsBpm && bpmPosition == OverlayPreferences.ExpandedBpmPosition.BESIDE_APP_ACTIONS

    val audioTopLeft = p.audioOutputPosition == OverlayPreferences.ExpandedAudioOutputPosition.TOP_LEFT
    val audioTopRight = p.audioOutputPosition == OverlayPreferences.ExpandedAudioOutputPosition.TOP_RIGHT
    val audioInTrackInfo = p.audioOutputInTrackInfo
    val audioWithActions = p.audioOutputPosition == OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_APP_ACTIONS

    val visualizerInHeader = p.showsVisualizer && visualizerPosition == OverlayPreferences.ExpandedVisualizerPosition.HEADER
    val visualizerTopLeft = p.showsVisualizer && visualizerPosition == OverlayPreferences.ExpandedVisualizerPosition.TOP_LEFT
    val visualizerTopRight = p.showsVisualizer && visualizerPosition == OverlayPreferences.ExpandedVisualizerPosition.TOP_RIGHT
    val visualizerInTrackInfo = p.showsVisualizer && visualizerPosition == OverlayPreferences.ExpandedVisualizerPosition.BESIDE_ARTIST
    val visualizerBesideHeaderPlay = p.showsVisualizer &&
        visualizerPosition == OverlayPreferences.ExpandedVisualizerPosition.BESIDE_PLAYBACK &&
        (playInHeader || (LocalListMotion.current != null && headerPosition))
    val visualizerBesidePlaybackRow = p.showsVisualizer &&
        visualizerPosition == OverlayPreferences.ExpandedVisualizerPosition.BESIDE_PLAYBACK &&
        !visualizerBesideHeaderPlay
    val visualizerWithActions = p.showsVisualizer &&
        visualizerPosition == OverlayPreferences.ExpandedVisualizerPosition.BESIDE_APP_ACTIONS

    val lyricsTopLeft = lyrics != null && lyricsPosition == OverlayPreferences.ExpandedLyricsPosition.TOP_LEFT
    val lyricsTopRight = lyrics != null && lyricsPosition == OverlayPreferences.ExpandedLyricsPosition.TOP_RIGHT
    val hasTopRight = lyricsTopRight || bpmTopRight || audioTopRight || visualizerTopRight
    val list = LocalListMotion.current
    val audioOnlyLeft = list != null && audioTopLeft && !lyricsTopLeft && !bpmTopLeft && !visualizerTopLeft
    val hasTopLeft = lyricsTopLeft || bpmTopLeft || (audioTopLeft && !audioOnlyLeft) || visualizerTopLeft
    val audioOnlyRight = audioTopRight && !lyricsTopRight && !bpmTopRight && !visualizerTopRight
    val largeText = trackTextSize == OverlayPreferences.ExpandedTrackTextSize.LARGE
    val roundedBars = visualizerStyle == OverlayPreferences.ExpandedVisualizerStyle.ROUNDED
    val titleStyle = if (largeText) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge
    val artistStyle = if (largeText) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
    val titleArtistSpacing = if (largeText) 4.dp else 3.dp
    val startPadding = musicPlayerInsetDp(p.cardWidth.value).dp
    val hasTrackInfo = p.showsTrackText || audioInTrackInfo || inlineBpm || visualizerInTrackInfo
    val hasRightColumn = visualizerInHeader || visualizerBesideHeaderPlay || playInHeader
    val hasHeader = p.showsArtwork || hasTrackInfo || hasRightColumn || (hasTopRight && !hasTopLeft) || audioOnlyLeft
    val topChipSlots = computeExpandedTopChipSlots(
        cardWidthDp = p.cardWidth.value,
        horizontalPaddingDp = startPadding.value,
        topContentInsetDp = p.topContentInset.value,
        cutoutStartDp = p.cutoutStart.value,
        cutoutSpanDp = p.cutoutSpan.value,
        hasTopLeft = hasTopLeft || audioOnlyLeft,
        hasTopRight = hasTopRight,
    )
    val cornerTop = if (topChipSlots.belowCamera) maxOf(p.topContentInset, 10.dp) else 10.dp
    val estimatedInfoHeight = if (hasTrackInfo) {
        rememberEstimatedTrackInfoHeightDp(
            p = p,
            titleTextStyle = titleStyle,
            artistTextStyle = artistStyle,
            titleArtistSpacing = titleArtistSpacing,
            showFooterRow = audioInTrackInfo || inlineBpm || visualizerInTrackInfo,
        )
    } else 0.dp
    var measuredInfoHeight by remember(
        p.visibleTrackInfoStyle,
        p.mediaInfo.artist.isNotBlank(),
        p.mediaInfo.displayAlbum.isNotBlank(),
        audioInTrackInfo,
        p.audioOutputStyle,
        inlineBpm,
        visualizerInTrackInfo,
        trackTextSize,
        p.highlightTrackInfo,
    ) { mutableStateOf<Dp?>(null) }
    val infoHeight = if (hasTrackInfo) (measuredInfoHeight ?: estimatedInfoHeight) else 0.dp
    val utilityWidth = if (visualizerInHeader) 22.dp else 0.dp
    val headerPlayWidth = if (playInHeader) {
        (if (p.highlightPlaybackControls) 70.dp else 64.dp) + (if (visualizerBesideHeaderPlay) 48.dp else 0.dp)
    } else 0.dp
    val rightMinWidth = maxOf(utilityWidth, headerPlayWidth)
    val artInfoGap = if (artworkBeside && hasTrackInfo) musicArtworkGapDp(p.cardWidth.value).dp else 0.dp
    val infoRightGap = if (hasTrackInfo && hasRightColumn) 12.dp else 0.dp
    val minTrackInfoWidth = if (hasTrackInfo) 96.dp else 0.dp
    val maxWidthForArtwork = (p.cardWidth - startPadding * 2 - rightMinWidth - artInfoGap - infoRightGap - minTrackInfoWidth)
        .coerceAtLeast(32.dp)
    val headerLayout = expandedHeaderArtworkLayout(
        startPaddingDp = startPadding.value,
        topContentInsetDp = if (hasTopLeft) 0f else p.topContentInset.value,
        cutoutStartDp = p.cutoutStart.value,
        baseArtworkSizeDp = if (smallArtwork) 56f else 64f,
        infoHeightDp = infoHeight.value,
        maxWidthForArtworkDp = maxWidthForArtwork.value,
        topPaddingDp = if (hasTopLeft) 0f
            else musicArtworkTopPaddingDp(startPadding.value, p.topContentInset.value),
    )
    val artworkTop = when {
        hasTopLeft -> 0.dp
        artworkOnTop -> maxOf(startPadding, p.topContentInset)
        else -> headerLayout.artworkTopDp.dp
    }
    val artworkSize = if (artworkOnTop) {
        minOf(if (smallArtwork) 124.dp else 140.dp, (p.cardWidth - startPadding * 2).coerceAtLeast(1.dp) * 0.64f)
    } else headerLayout.artworkSizeDp.dp
    val infoTop = when {
        artworkBeside -> headerLayout.infoTopDp.dp
        artworkOnTop || hasTopLeft -> 0.dp
        else -> maxOf(startPadding, p.topContentInset)
    }
    val maxCornerLyricsWidth = (p.cardWidth - startPadding * 2) / 2
    val rightSlotWidth = topChipSlots.rightSlotWidthDp.dp
    val rightCorner: @Composable () -> Unit = {
        if (hasTopRight && rightSlotWidth > 0.dp) {
            Column(Modifier.widthIn(max = rightSlotWidth), horizontalAlignment = Alignment.End) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (visualizerTopRight) ExpandedVisualizerChip(
                        p = p,
                        roundedBars = roundedBars,
                        maxWidth = minOf(rightSlotWidth, 56.dp),
                        height = 18.dp,
                        contentAlignment = Alignment.CenterEnd,
                    )
                    if (bpmTopRight) ExpandedBpmChip(p)
                    if (audioTopRight) ExpandedAudioOutputControl(
                        p, compactButtonSize = 28.dp, maxChipWidth = minOf(rightSlotWidth, 132.dp),
                    )
                }
                if (lyricsTopRight) Box(Modifier.widthIn(max = maxCornerLyricsWidth)) { lyrics() }
            }
        }
    }
    val topLeftRow: @Composable () -> Unit = {
        val leftSlotWidth = topChipSlots.leftSlotWidthDp.dp
        val centerGapWidth = topChipSlots.centerGapDp.dp
        val leftMaxChipWidth = minOf(leftSlotWidth, 132.dp)
        val topRowHeight = if (topChipSlots.belowCamera) 32.dp else maxOf(32.dp, p.topContentInset)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = topRowHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leftSlotWidth > 0.dp) {
                Column(Modifier.width(leftSlotWidth)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.Start),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (audioTopLeft) ExpandedAudioOutputControl(
                            p,
                            modifier = Modifier.weight(1f, fill = false),
                            compactButtonSize = 28.dp,
                            maxChipWidth = leftMaxChipWidth,
                        )
                        if (bpmTopLeft) ExpandedBpmChip(p)
                        if (visualizerTopLeft) ExpandedVisualizerChip(
                            p = p,
                            roundedBars = roundedBars,
                            maxWidth = minOf(leftSlotWidth, 56.dp),
                            height = 18.dp,
                            contentAlignment = Alignment.CenterStart,
                        )
                    }
                    if (lyricsTopLeft) Box(Modifier.widthIn(max = maxCornerLyricsWidth)) { lyrics() }
                }
            }
            if (centerGapWidth > 0.dp) {
                Spacer(Modifier.width(centerGapWidth))
            }
            if (hasTopRight) Box(Modifier.width(rightSlotWidth), contentAlignment = Alignment.CenterEnd) { rightCorner() }
        }
    }
    val columnTopPadding = when {
        hasTopLeft -> when {
            topChipSlots.belowCamera -> maxOf(p.topContentInset, 10.dp)
            p.topContentInset > 0.dp -> 0.dp
            else -> 10.dp
        }
        hasHeader -> 0.dp
        else -> maxOf(startPadding, p.topContentInset)
    }
    val contentModifier = if (list == null) {
        Modifier.padding(start = startPadding, end = startPadding, top = columnTopPadding, bottom = 18.dp)
    } else Modifier.layout { measurable, constraints ->
        val margin = playerSpacing(list, startPadding, ::musicPlayerInsetDp)
        val top = columnTopPadding.roundToPx()
        val bottom = 18.dp.roundToPx()
        val child = measurable.measure(constraints.offset(-margin * 2, -top - bottom))
        layout(child.width + 2 * margin, child.height + top + bottom) { child.placeRelative(margin, top) }
    }
    ListControlColumn(Modifier.fillMaxWidth().then(contentModifier), 12.dp) {
        if (hasTopLeft) topLeftRow()

        if (hasHeader) ExpandedMusicHeader(
            p, titleStyle, artistStyle,
            availableWidth = (p.cardWidth - startPadding * 2 - infoRightGap -
                (if (artworkBeside) artworkSize + artInfoGap else 0.dp)).coerceAtLeast(0.dp),
            showsInlineBpm = inlineBpm,
            showsHeaderVisualizer = visualizerInHeader || visualizerBesideHeaderPlay,
            artworkAbove = artworkOnTop,
            artworkTop = artworkTop,
            infoTop = infoTop,
            artworkGap = artInfoGap,
            controlsGap = infoRightGap,
            cornerTop = cornerTop,
            artworkBase = if (smallArtwork) 56.dp else 64.dp,
            controlsOnly = playInHeader && !visualizerInHeader && !visualizerBesideHeaderPlay,
            leftControl = {
                if (audioOnlyLeft) ExpandedAudioOutputControl(
                    p, compactButtonSize = 28.dp, maxChipWidth = minOf(topChipSlots.leftSlotWidthDp.dp, 132.dp),
                )
            },
            audioOnlyRight = audioOnlyRight,
            corner = { if (!hasTopLeft) rightCorner() },
            artwork = { if (p.showsArtwork) ExpandedPlayerArtwork(p, artworkSize, large = artworkOnTop) },
            info = {
                if (hasTrackInfo) ExpandedTrackInfoColumn(
                    mediaInfo = p.mediaInfo,
                    swipe = p.artworkSwipe,
                    measureSwipe = !p.showsArtwork,
                    trackInfoStyle = p.visibleTrackInfoStyle,
                    musicColors = p.musicColors,
                    titleTextStyle = titleStyle,
                    artistTextStyle = artistStyle,
                    artistAlpha = if (largeText) 0.80f else 0.62f,
                    titleArtistSpacing = titleArtistSpacing,
                    footerIsControl = audioInTrackInfo && !inlineBpm && !visualizerInTrackInfo,
                    footerContent = if (audioInTrackInfo || inlineBpm || visualizerInTrackInfo) {
                        {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (audioInTrackInfo) {
                                    ExpandedAudioOutputControl(
                                        p,
                                        modifier = Modifier.weight(1f, fill = false),
                                        compactButtonSize = 30.dp,
                                    )
                                }
                                if (inlineBpm) {
                                    ExpandedBpmChip(p)
                                }
                                if (visualizerInTrackInfo) {
                                    ExpandedVisualizerChip(
                                        p = p,
                                        roundedBars = roundedBars,
                                        maxWidth = 52.dp,
                                        height = 18.dp,
                                        contentAlignment = Alignment.CenterStart,
                                    )
                                }
                            }
                        }
                    } else null,
                    onClick = { p.onTrackInfoClick?.invoke() ?: openPlayerApp(p.context, p.mediaInfo) },
                    highlight = p.highlightTrackInfo,
                    textHidden = p.isTrackInfoHidden,
                    modifier = if (list != null) Modifier else Modifier.onSizeChanged { size ->
                        val h = with(density) { size.height.toDp() }
                        if (h > 0.dp && measuredInfoHeight != h) measuredInfoHeight = h
                    },
                )
            },
            controls = { visualizerMaxWidth ->
                if (hasRightColumn) {
                    if (visualizerBesideHeaderPlay) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExpandedVisualizerChip(
                                p = p,
                                roundedBars = roundedBars,
                                maxWidth = minOf(visualizerMaxWidth, 44.dp),
                                height = 20.dp,
                                contentAlignment = Alignment.Center,
                            )
                            if (playInHeader) Box(Modifier.listControlMotion(horizontal = true).padding(start = 8.dp)) {
                                ExpandedPlayerButtons(p, showPlay = true, showPrev = false, showNext = false, header = true)
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            if (visualizerInHeader) {
                                ExpandedVisualizerChip(
                                    p = p,
                                    roundedBars = roundedBars,
                                    maxWidth = visualizerMaxWidth,
                                    height = 20.dp,
                                )
                            }
                            if (playInHeader) Box(Modifier.listControlMotion(horizontal = true)
                                .padding(top = if (visualizerInHeader) 8.dp else 0.dp)) {
                                ExpandedPlayerButtons(p, showPlay = true, showPrev = false, showNext = false, header = true)
                            }
                        }
                    }
                }
            },
        )

        if (lyricsPosition == OverlayPreferences.ExpandedLyricsPosition.BESIDE_ARTIST) lyrics?.invoke()
        ExpandedPlayerControls(
            lyricsWithActions = lyrics.takeIf { lyricsPosition == OverlayPreferences.ExpandedLyricsPosition.BESIDE_APP_ACTIONS },
            p = p,
            playInHeader = playInHeader,
            contentWidth = p.cardWidth - startPadding * 2,
            roundedBars = roundedBars,
            bpmWithActions = bpmWithActions,
            audioWithActions = audioWithActions,
            visualizerBesidePlayback = visualizerBesidePlaybackRow,
            visualizerWithActions = visualizerWithActions,
        )
    }
}

internal val UP_NEXT_ISLAND_GAP_DP = 8.dp
internal val UP_NEXT_ISLAND_DEFAULT_HEIGHT_DP = 58.dp

internal fun computeUpNextWidthDp(
    mainWidthDp: Float,
    mainCornerRadiusDp: Float,
): Float {
    val safeMain = mainWidthDp.coerceAtLeast(0f)
    if (safeMain <= 0f) return 0f
    // Narrower than the main island so it tucks cleanly inside the main card's rounded corners.
    val horizontalInset = maxOf(16f, mainCornerRadiusDp * 0.65f).coerceAtMost(28f)
    val minWidth = minOf(safeMain, 160f)
    return (safeMain - horizontalInset * 2f).coerceAtLeast(minWidth)
}

internal fun resolvePreviewUpNextTrack(
    mediaInfo: MediaTrackInfo,
    showUpNext: Boolean,
    showHiddenElements: Boolean,
): ca.saboor.larpdot.media.UpNextTrackInfo? = when {
    mediaInfo.upNext != null && (showUpNext || showHiddenElements) -> mediaInfo.upNext
    showHiddenElements -> ca.saboor.larpdot.media.UpNextTrackInfo(
        title = "Up Next Track",
        artist = "Next Artist",
    )
    else -> null
}

@Composable
internal fun ExpandedUpNextIsland(
    upNext: UpNextTrackInfo,
    shape: Shape,
    backgroundColor: Color,
    backgroundAlpha: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    hidden: Boolean = false,
    backdropBlur: (@Composable BoxScope.() -> Unit)? = null,
    contentWidth: Dp = Dp.Unspecified,
) {
    Box(
        modifier = modifier
            .islandSpringPress(pressedScale = 0.965f)
            .clip(shape)
            .then(
                if (highlighted) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .hiddenPreview(hidden),
    ) {
        backdropBlur?.invoke(this)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(backgroundColor.copy(alpha = backgroundAlpha), shape),
        )
        UpNextContent(upNext, contentWidth)
    }
}

// The shell changes size and color every frame. Keep the track and its artwork independent.
@Composable
private fun BoxScope.UpNextContent(upNext: UpNextTrackInfo, contentWidth: Dp) {
    val artShape = RoundedCornerShape(10.dp)
    val artwork = upNext.albumArt?.takeUnless(Bitmap::isRecycled)
    val sidePadding = 12.dp
    val gap = 10.dp
    val artSize = 40.dp
    val skipSize = 18.dp
    if (artwork != null && supportsRenderBlur()) {
        Image(
            bitmap = remember(artwork) { artwork.asImageBitmap() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .matchParentSize()
                .then(if (contentWidth == Dp.Unspecified) Modifier else
                    Modifier.wrapContentWidth(unbounded = true).requiredWidth(contentWidth))
                .graphicsLayer {
                    scaleX = 1.45f
                    scaleY = 1.45f
                    alpha = 0.30f
                }
                .blurredArtwork(18.dp),
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = sidePadding, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        IslandAnimatedContent(
            targetState = artwork,
            transitionSpec = { islandIconSwapTransition(220) },
            label = "up_next_artwork",
        ) { currentArtwork ->
            if (currentArtwork != null) {
                Image(
                    bitmap = remember(currentArtwork) { currentArtwork.asImageBitmap() },
                    contentDescription = upNext.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(artSize)
                        .clip(artShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(artSize)
                        .clip(artShape)
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = LarpIcons.MusicNote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        // Move the art and skip icon with the edges while revealing the labels
        // at their final width so they never reflow as the card opens.
        val labels = if (contentWidth == Dp.Unspecified) Modifier else {
            val width = contentWidth - (sidePadding + gap) * 2 - artSize - skipSize
            Modifier.clipToBounds().wrapContentWidth(Alignment.Start, unbounded = true)
                .requiredWidth(width.coerceAtLeast(1.dp))
        }
        Column(
            modifier = Modifier.weight(1f).then(labels),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = "UP NEXT",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    letterSpacing = 0.6.sp,
                ),
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.65f),
                maxLines = 1,
            )
            RollingMarqueeText(
                text = upNext.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                textAlign = TextAlign.Start,
            )
            if (upNext.artist.isNotBlank()) {
                RollingMarqueeText(
                    text = upNext.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Start,
                )
            }
        }
        Icon(
            imageVector = LarpIcons.SkipNext,
            contentDescription = "Play next track",
            tint = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.size(skipSize),
        )
    }
}

@Composable
private fun ExpandedPlayerControls(
    p: ExpandedLayoutParams,
    playInHeader: Boolean,
    contentWidth: Dp,
    roundedBars: Boolean,
    lyricsWithActions: (@Composable () -> Unit)?,
    bpmWithActions: Boolean = false,
    audioWithActions: Boolean = false,
    visualizerBesidePlayback: Boolean = false,
    visualizerWithActions: Boolean = false,
) {
    val list = LocalListMotion.current
    val skipPreference by OverlayPreferences.expandedSkipPositionFlow.collectAsState()
    val skipPosition = skipPreference.resolve(LocalConfiguration.current.smallestScreenWidthDp)
    val appActionsPosition by OverlayPreferences.expandedAppActionsPositionFlow.collectAsState()
    val skipPrevBesideProgress = p.showsPrevious && p.showsProgress &&
        skipPosition == OverlayPreferences.ExpandedSkipPosition.BESIDE_PROGRESS
    val skipNextBesideProgress = p.showsNext && p.showsProgress &&
        skipPosition == OverlayPreferences.ExpandedSkipPosition.BESIDE_PROGRESS
    val anySkipBesideProgress = skipPrevBesideProgress || skipNextBesideProgress
    val playInRow = p.showsPlayPause && !playInHeader
    val skipPrevInRow = p.showsPrevious && !skipPrevBesideProgress
    val skipNextInRow = p.showsNext && !skipNextBesideProgress
    val hasPlaybackRow = playInRow || skipPrevInRow || skipNextInRow
    val visualizerInPlaybackRow = visualizerBesidePlayback && (hasPlaybackRow || list != null)
    val effectiveVisualizerWithActions = visualizerWithActions || (visualizerBesidePlayback && !visualizerInPlaybackRow)
    val sessionActions = p.sessionActions
    val placeholderActions = if (p.showsPlaceholderAppActions) listOf(LarpIcons.StarBorder, LarpIcons.Shuffle) else emptyList()
    val actionCount = sessionActions.size + placeholderActions.size
    val showSpeedChip = p.showsPlaybackSpeed
    val hasActionsOrUtility = actionCount > 0 || showSpeedChip
    val hasChipsWithActions = bpmWithActions || audioWithActions || effectiveVisualizerWithActions
    if (!p.showsProgress && !hasPlaybackRow && !visualizerInPlaybackRow && !hasActionsOrUtility && !hasChipsWithActions && lyricsWithActions == null) return

    val actionButton: @Composable (Int, Dp) -> Unit = { index, size ->
        val action = sessionActions.getOrNull(index)
        if (action != null) {
            ExpandedSessionActionButton(
                context = p.context,
                action = action,
                accentColor = p.accentColor,
                buttonSize = size,
                iconSize = 18.dp,
                hapticFeedback = p.hapticFeedback,
                onPreviewClick = p.onAppActionsClick,
                highlight = p.highlightAppActions,
                hidden = p.isAppActionsHidden,
            )
        } else {
            ExpandedPlaceholderActionButton(
                icon = placeholderActions[index],
                contentDescription = "App actions",
                buttonSize = size,
                iconSize = 18.dp,
                onClick = { p.onAppActionsClick?.invoke() },
                highlight = p.highlightAppActions,
                hidden = p.isAppActionsHidden,
            )
        }
    }

    val stripButtonsWidth = (if (skipPrevBesideProgress) 36.dp else 0.dp) +
        (if (skipNextBesideProgress) 36.dp else 0.dp)
    // The timestamps can share a line below the track before moving actions to another row.
    val minimumProgressWidth = if (p.timestampPlacement == OverlayPreferences.ProgressTimestampPlacement.HIDDEN) 64.dp else 88.dp
    val utilityWidth = if (showSpeedChip) 42.dp else 0.dp
    val actionsWidth = 30.dp * actionCount +
        utilityWidth +
        (if (actionCount > 0 && showSpeedChip) 6.dp else 0.dp)
    val chipSlotCount = (if (bpmWithActions) 1 else 0) +
        (if (audioWithActions) 1 else 0) +
        (if (effectiveVisualizerWithActions) 1 else 0)
    val chipsWidth = (if (bpmWithActions) 68.dp else 0.dp) +
        (if (audioWithActions) (if (p.showsAudioOutputChip) 96.dp else 32.dp) else 0.dp) +
        (if (effectiveVisualizerWithActions) 52.dp else 0.dp) +
        (if (chipSlotCount > 1) 6.dp * (chipSlotCount - 1) else 0.dp)
    val actionsClusterWidth = actionsWidth +
        chipsWidth +
        (if (hasActionsOrUtility && hasChipsWithActions) 6.dp else 0.dp)
    val minimumLyricsWidth = 112.dp
    val inlineLyricsWidth = if (lyricsWithActions != null) minimumLyricsWidth + 6.dp else 0.dp
    val clusterBesideProgress = p.showsProgress && (hasActionsOrUtility || hasChipsWithActions) &&
        appActionsPosition == OverlayPreferences.ExpandedAppActionsPosition.BESIDE_PROGRESS &&
        contentWidth >= stripButtonsWidth + actionsClusterWidth + minimumProgressWidth + inlineLyricsWidth
    val actionsBesideProgress = clusterBesideProgress && hasActionsOrUtility
    // A persistent visualizer or BPM must not jump from below the player into the
    // progress strip just because actions disappeared. Reserve its slot independently.
    val sharedChipsFit = list != null && p.showsProgress && (bpmWithActions || effectiveVisualizerWithActions) &&
        appActionsPosition == OverlayPreferences.ExpandedAppActionsPosition.BESIDE_PROGRESS &&
        contentWidth >= minimumProgressWidth + chipsWidth
    val chipsBesideProgress = (clusterBesideProgress || sharedChipsFit) && hasChipsWithActions

    val startSideWidth = if (actionCount >= 1) 34.dp else 0.dp
    val endActionsCount = (actionCount - 1).coerceAtLeast(0)
    val endSideWidth = 34.dp * endActionsCount +
        (if (showSpeedChip) 44.dp else 0.dp) +
        (if (endActionsCount > 0 && showSpeedChip) 4.dp else 0.dp)
    val sideWidth = maxOf(startSideWidth, endSideWidth)
    val playbackVizReserve = if (visualizerInPlaybackRow) 58.dp else 0.dp
    val minPlaybackWidth = (if (playInRow) 54.dp else 0.dp) +
        (if (skipPrevInRow) 40.dp else 0.dp) +
        (if (skipNextInRow) 40.dp else 0.dp) +
        playbackVizReserve
    val actionsBesidePlayback = lyricsWithActions == null && !hasChipsWithActions && hasPlaybackRow && (actionCount > 0 || showSpeedChip) &&
        appActionsPosition == OverlayPreferences.ExpandedAppActionsPosition.BESIDE &&
        contentWidth >= minPlaybackWidth + sideWidth * 2

    if (p.showsProgress) {
        val visuals = resolvePlaybackButtonVisuals(p.playbackControlsStyle, p.accentColor)
        ExpandedTrackProgress(
            p = p,
            padded = anySkipBesideProgress || clusterBesideProgress || chipsBesideProgress,
            persistentChips = chipsBesideProgress && (bpmWithActions || effectiveVisualizerWithActions),
            previous = {
                if (skipPrevBesideProgress) ExpandedProgressSkip(p, next = false, visuals = visuals)
            },
        ) {
            if (skipNextBesideProgress) ExpandedProgressSkip(p, next = true, visuals = visuals)
            if (clusterBesideProgress || chipsBesideProgress) {
                if (lyricsWithActions != null) Box(Modifier.padding(end = 6.dp).width(minimumLyricsWidth)) { lyricsWithActions() }
                if (actionsBesideProgress) {
                    Row(
                        modifier = Modifier.listControlMotion(horizontal = true)
                            .padding(end = if (hasChipsWithActions) 6.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(actionCount) { actionButton(it, 30.dp) }
                        if (showSpeedChip) {
                            if (actionCount > 0) Spacer(Modifier.width(6.dp))
                            ExpandedSpeedChip(p)
                        }
                    }
                }
                if (bpmWithActions) ExpandedBpmChip(p)
                if (audioWithActions) {
                    if (bpmWithActions) Spacer(Modifier.listControlGap(horizontal = true).width(6.dp))
                    ExpandedAudioOutputControl(p, compactButtonSize = 30.dp)
                }
                if (effectiveVisualizerWithActions && bpmWithActions) Spacer(Modifier.width(6.dp))
                else if (effectiveVisualizerWithActions && audioWithActions) Spacer(Modifier.listControlGap(horizontal = true).width(6.dp))
                if (effectiveVisualizerWithActions) ExpandedVisualizerChip(
                    p = p,
                    roundedBars = roundedBars,
                    maxWidth = 48.dp,
                    height = 18.dp,
                    contentAlignment = Alignment.Center,
                )
            }
        }
    }
    if (hasPlaybackRow || visualizerInPlaybackRow) {
        val keepVisualizer = list != null && visualizerInPlaybackRow
        val row = if (keepVisualizer) Modifier.listRowMotion() else Modifier.listControlMotion()
        Box(row.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val playbackAvailableWidth =
                (if (actionsBesidePlayback) contentWidth - sideWidth * 2 else contentWidth) - playbackVizReserve
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hasPlaybackRow) {
                    val buttons = if (keepVisualizer) Modifier.listControlMotion(horizontal = true) else Modifier
                    Box(buttons.padding(end = if (visualizerInPlaybackRow) 10.dp else 0.dp)) {
                        ExpandedPlayerButtons(
                            p = p,
                            showPlay = playInRow,
                            showPrev = skipPrevInRow,
                            showNext = skipNextInRow,
                            availableWidth = playbackAvailableWidth.coerceAtLeast(1.dp),
                            spacing = if (actionsBesidePlayback) 4.dp else 12.dp,
                        )
                    }
                }
                if (visualizerInPlaybackRow) {
                    ExpandedVisualizerChip(
                        p = p,
                        roundedBars = roundedBars,
                        maxWidth = 48.dp,
                        height = 20.dp,
                        contentAlignment = Alignment.Center,
                    )
                }
            }
            if (actionsBesidePlayback) {
                val side = if (keepVisualizer) Modifier.listControlMotion(horizontal = true) else Modifier
                if (actionCount >= 1) {
                    Box(side.align(Alignment.CenterStart)) { actionButton(0, 34.dp) }
                }
                Row(
                    modifier = side.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (index in 1 until actionCount) actionButton(index, 34.dp)
                    if (showSpeedChip) ExpandedSpeedChip(p)
                }
            }
        }
    }
    val showBottomActions = actionCount > 0 && !actionsBesideProgress && !actionsBesidePlayback
    val showBottomSpeed = showSpeedChip && !actionsBesideProgress && !actionsBesidePlayback
    val showBottomChips = hasChipsWithActions && !chipsBesideProgress
    val hasBottomControls = showBottomActions || showBottomSpeed || showBottomChips
    // Keep a readable line width when several controls share the action row.
    val lyricsFitBesideActions = hasBottomControls && contentWidth >= actionsClusterWidth + 8.dp * actionCount + minimumLyricsWidth
    if (hasBottomControls) {
        val persistent = showBottomChips && (bpmWithActions || effectiveVisualizerWithActions)
        Row(
            modifier = Modifier.fillMaxWidth().listRowMotion(controlsOnly = !persistent),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (lyricsFitBesideActions && lyricsWithActions != null) {
                Box(Modifier.weight(1f).padding(end = 8.dp)) { lyricsWithActions() }
            }
            if (showBottomActions || showBottomSpeed) Row(
                modifier = Modifier.listControlMotion(horizontal = true)
                    .padding(end = if (showBottomChips) 8.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showBottomActions) repeat(actionCount) { actionButton(it, 32.dp) }
                if (showBottomSpeed) ExpandedSpeedChip(p)
            }
            if (showBottomChips && bpmWithActions) ExpandedBpmChip(p)
            if (showBottomChips && audioWithActions) {
                if (bpmWithActions) Spacer(Modifier.listControlGap(horizontal = true).width(8.dp))
                ExpandedAudioOutputControl(
                    p,
                    modifier = Modifier.weight(1f, fill = false),
                    compactButtonSize = 32.dp,
                )
            }
            if (showBottomChips && effectiveVisualizerWithActions) {
                if (bpmWithActions) Spacer(Modifier.width(8.dp))
                else if (audioWithActions) Spacer(Modifier.listControlGap(horizontal = true).width(8.dp))
                ExpandedVisualizerChip(
                    p = p,
                    roundedBars = roundedBars,
                    maxWidth = 52.dp,
                    height = 18.dp,
                    contentAlignment = Alignment.Center,
                )
            }
        }
    }
    if (!clusterBesideProgress && !lyricsFitBesideActions) lyricsWithActions?.invoke()
}

@Composable
private fun ExpandedProgressSkip(p: ExpandedLayoutParams, next: Boolean, visuals: PlaybackButtonVisuals) {
    val shape = if (next) visuals.nextShape else visuals.prevShape
    ExpandedSkipButton(
        next = next,
        visuals = visuals,
        width = 36.dp,
        height = 36.dp,
        iconSize = 24.dp,
        onClick = { p.onPlaybackControlsClick?.invoke() ?: if (next) MediaPlaybackState.skipNext() else MediaPlaybackState.skipPrevious() },
        onLongClick = quickSeekHandler(p, if (next) p.quickSeekStepMs else -p.quickSeekStepMs),
        modifier = Modifier.listControlMotion(horizontal = true)
            .then(if (p.highlightPlaybackControls) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .hiddenPreview(if (next) p.isNextHidden else p.isPreviousHidden),
    )
}

@Composable
private fun ExpandedPlayerButtons(
    p: ExpandedLayoutParams,
    showPlay: Boolean,
    showPrev: Boolean,
    showNext: Boolean,
    availableWidth: Dp = p.cardWidth,
    spacing: Dp = 12.dp,
    header: Boolean = false,
) {
    val buttonCount = (if (showPlay) 1 else 0) + (if (showPrev) 1 else 0) + (if (showNext) 1 else 0)
    if (buttonCount == 0) return
    val controlActions = LocalIslandControlFeedback.current
    val colorMode by OverlayPreferences.playPauseColorModeFlow.collectAsState()
    val style = p.playbackControlsStyle.copy(playPauseAccentColor = colorMode != MusicColorMode.WHITE)
    val gradient = p.musicColors.takeIf { colorMode == MusicColorMode.GRADIENT }
    val playColor = if (gradient != null) lerp(gradient.primary, gradient.secondary, 0.5f) else p.accentColor
    val skipWidth = if (style.material3ButtonGroup || style.skipBackground) 44.dp else 38.dp
    val playWidth = if (header) 64.dp else if (style.material3ButtonGroup || style.playPauseBackground) 52.dp else 46.dp
    val groupSpacing = if (style.material3ButtonGroup) 3.dp else spacing
    val highlightPadding = if (p.highlightPlaybackControls && !header) 6.dp else 0.dp
    val buttonWidth = (availableWidth - groupSpacing * (buttonCount - 1) - highlightPadding).coerceAtLeast(1.dp)
    val requestedWidth = (if (showPlay) playWidth else 0.dp) +
        (if (showPrev) skipWidth else 0.dp) +
        (if (showNext) skipWidth else 0.dp)
    val scale = (buttonWidth / requestedWidth).coerceAtMost(1f)
    ExpandedPlaybackControlsRow(
        isPlaying = p.mediaInfo.isPlaying,
        accentColor = playColor,
        style = style,
        skipWidth = skipWidth * scale,
        skipHeight = 40.dp,
        skipIconSize = 25.dp,
        playWidth = playWidth * scale,
        playHeight = 46.dp,
        playIconSize = if (header) 26.dp else 30.dp,
        defaultSpacing = spacing,
        bpmPulseScale = p.bpmPulseScale,
        onPrevious = { p.onPlaybackControlsClick?.invoke() ?: MediaPlaybackState.skipPrevious() },
        onPlayPause = {
            when {
                p.onPlaybackControlsClick != null -> p.onPlaybackControlsClick.invoke()
                controlActions != null -> controlActions.togglePlayback()
                else -> MediaPlaybackState.togglePlayPause()
            }
        },
        onNext = { p.onPlaybackControlsClick?.invoke() ?: MediaPlaybackState.skipNext() },
        onLongPressPrevious = quickSeekHandler(p, -p.quickSeekStepMs),
        onLongPressNext = quickSeekHandler(p, p.quickSeekStepMs),
        highlight = p.highlightPlaybackControls,
        hidden = p.isMainControlsHidden,
        showPlayPause = showPlay,
        showPrevious = showPrev,
        showNext = showNext,
        previousHidden = p.isPreviousHidden,
        playPauseHidden = p.isPlayPauseHidden,
        nextHidden = p.isNextHidden,
        playPauseGradient = gradient,
        isBuffering = p.mediaInfo.isBuffering,
        modifier = if (showPlay) Modifier.appTourTarget(AppTourStep.MUSIC_PLAYBACK_PREVIEW) else Modifier,
    )
}

@Composable
private fun ExpandedTrackInfoColumn(
    mediaInfo: MediaTrackInfo,
    swipe: TrackArtworkSwipe?,
    measureSwipe: Boolean,
    trackInfoStyle: OverlayPreferences.TrackInfoStyle,
    musicColors: ArtworkColors,
    titleTextStyle: androidx.compose.ui.text.TextStyle,
    artistTextStyle: androidx.compose.ui.text.TextStyle,
    artistAlpha: Float,
    titleArtistSpacing: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    textHidden: Boolean = false,
    textAlign: TextAlign? = null,
    footerIsControl: Boolean = false,
    footerContent: (@Composable () -> Unit)? = null,
) {
    val titleColor = musicColors.forMusicElement(trackInfoStyle.titleColorMode).primary
    val detailColor = musicColors.forMusicElement(trackInfoStyle.detailsColorMode).primary
    val titleGradient = musicColors.takeIf { trackInfoStyle.titleColorMode == MusicColorMode.GRADIENT }
    val detailGradient = musicColors.takeIf { trackInfoStyle.detailsColorMode == MusicColorMode.GRADIENT }
    val track = SwipeTrackInfo.from(mediaInfo)
    val change = swipe?.change
    val outgoing = change?.outgoingTrack ?: track
    val activeSwipe = swipe?.takeIf { !textHidden && it.sliding }
    val listMove = LocalListMotion.current?.morph
    // The track labels are one line each. Reveal their full layout through the moving
    // slot instead of restarting the marquee and text measurement for every pixel.
    val labelWindow = if (listMove == null) Modifier else Modifier.clipToBounds().layout { measurable, bounds ->
        val width = maxOf(listMove.lock.width, listMove.ambient.width)
        val labels = measurable.measure(bounds.copy(minWidth = width, maxWidth = width))
        layout(bounds.maxWidth, labels.height) { labels.placeRelative(0, 0) }
    }
    val incoming = when {
        activeSwipe == null -> null
        change == null -> SwipeTrackInfo.queued(mediaInfo)
        else -> change.incomingTrack(track) ?: change.queuedTrack
            ?: track.takeIf { change.incomingArtwork(mediaInfo.albumArt) != null }
    }

    @Composable
    fun TrackLabels(info: SwipeTrackInfo, modifier: Modifier) {
        val album = displayTrackAlbum(info.title, info.album)
        val showArtist = trackInfoStyle.showArtist && info.artist.isNotBlank()
        val showAlbum = trackInfoStyle.showAlbum && album.isNotBlank()
        val inlineAlbum = trackInfoStyle.albumBesideArtist && showArtist && showAlbum
        Column(modifier) {
            if (trackInfoStyle.showTitle) {
                RollingMarqueeText(
                    text = info.title.ifEmpty { "No Media Playing" },
                    style = titleTextStyle,
                    color = titleColor,
                    textAlign = textAlign ?: TextAlign.Start,
                    fillWidth = LocalIslandTextMotion.current == null,
                    modifier = Modifier.islandSpread()
                        .morphingIslandText(SharedIslandText.TRACK_TITLE.takeIf { activeSwipe == null && !textHidden && info.title.isNotBlank() })
                        .hiddenPreview(textHidden)
                        .musicGradientMask(titleGradient),
                )
            }
            if (showArtist) {
                if (trackInfoStyle.showTitle) Spacer(Modifier.height(titleArtistSpacing))
                RollingMarqueeText(
                    text = if (inlineAlbum) "${info.artist} • $album" else info.artist,
                    style = artistTextStyle,
                    color = detailColor.copy(alpha = artistAlpha),
                    textAlign = textAlign ?: TextAlign.Start,
                    fillWidth = LocalIslandTextMotion.current == null || inlineAlbum,
                    modifier = Modifier.islandSpread()
                        .morphingIslandText(SharedIslandText.TRACK_ARTIST.takeIf { !inlineAlbum && activeSwipe == null && !textHidden })
                        .hiddenPreview(textHidden)
                        .musicGradientMask(detailGradient),
                )
            }
            if (showAlbum && !inlineAlbum) {
                if (trackInfoStyle.showTitle || showArtist) Spacer(Modifier.height(2.dp))
                RollingMarqueeText(
                    text = album,
                    style = MaterialTheme.typography.bodySmall,
                    color = detailColor.copy(alpha = 0.58f),
                    textAlign = textAlign ?: TextAlign.Start,
                    modifier = Modifier.islandSpread().hiddenPreview(textHidden).musicGradientMask(detailGradient),
                )
            }
        }
    }
    Column(
        modifier = modifier
            .then(
                if (highlight) Modifier
                    .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                else Modifier
            )
            .appTourTarget(AppTourStep.MUSIC_TRACK_PREVIEW)
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier.fillMaxWidth().then(labelWindow)
                .then(if (measureSwipe) Modifier.onSizeChanged { swipe?.measure(it.width) } else Modifier)
                .then(if (activeSwipe != null) Modifier.clipToBounds() else Modifier),
        ) {
            if (activeSwipe != null) {
                val direction = change?.direction ?: -1
                if (change == null || direction > 0 && incoming == null) {
                    PreviousTrackSwipePlaceholder(activeSwipe, Modifier.matchParentSize())
                }
                if (incoming != null) {
                    key(incoming) {
                        TrackLabels(
                            incoming,
                            Modifier.matchParentSize().clearAndSetSemantics {}.graphicsLayer {
                                translationX = (activeSwipe.fraction.coerceIn(-1f, 1f) - direction) * size.width
                            },
                        )
                    }
                }
            }
            // A completed swipe already animated these labels into place.
            key(swipe?.trackLabelRevision) {
                TrackLabels(
                    outgoing,
                    Modifier.fillMaxWidth().then(
                        if (activeSwipe != null) Modifier.graphicsLayer {
                            translationX = activeSwipe.fraction.coerceIn(-1f, 1f) * size.width
                        } else Modifier,
                    ),
                )
            }
        }
        if (footerContent != null) {
            if (trackInfoStyle.showTitle ||
                trackInfoStyle.showArtist && outgoing.artist.isNotBlank() ||
                trackInfoStyle.showAlbum && displayTrackAlbum(outgoing.title, outgoing.album).isNotBlank()
            ) {
                Spacer((if (footerIsControl) Modifier.listControlGap() else Modifier).height(6.dp))
            }
            footerContent()
        }
    }
}


@Composable
private fun ExpandedArtwork(
    artwork: Bitmap,
    swipe: TrackArtworkSwipe?,
    queuedArtwork: Bitmap?,
    trackChanged: Boolean,
    anchor: ArtworkAnchor?,
    shape: Shape,
    opacity: () -> Float,
    modifier: Modifier = Modifier,
    progressProvider: (() -> Float)? = null,
    progressColor: Color = Color.White,
    progressStrokeWidth: Dp = 3.dp,
    progressGap: Dp = 2.dp,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        if (progressProvider != null) {
            RadialProgressRing(
                progressProvider = progressProvider,
                color = progressColor,
                trackColor = Color.White.copy(alpha = 0.28f),
                strokeWidth = progressStrokeWidth,
                shape = shape,
                modifier = Modifier.fillMaxSize().morphingElement(anchor?.progressRing),
            )
        }
        SwipeableTrackArtwork(
            artwork = artwork,
            queuedArtwork = queuedArtwork,
            swipe = swipe,
            fadeArtworkUpdates = !isAmbientListAtRest,
            trackChanged = trackChanged,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (progressProvider != null) Modifier.padding(progressStrokeWidth + progressGap)
                    else Modifier
                )
                .clip(shape)
                .onSizeChanged { swipe?.measure(it.width) }
                .artworkTile(anchor, ArtworkStyle(shape), opacity),
        ) { bitmap, tileModifier, current ->
            Image(
                bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                contentDescription = if (current) "Album art" else null,
                modifier = tileModifier,
                contentScale = ContentScale.Crop,
            )
        }
    }
}
