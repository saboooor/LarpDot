package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.media.ArtworkColors
import ca.saboor.larpdot.media.DominantColorExtractor
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaSessionAction
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.MusicColorMode
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.appTourTarget
import ca.saboor.larpdot.ui.components.AudioOutputButton
import ca.saboor.larpdot.ui.components.AudioOutputChip
import ca.saboor.larpdot.ui.components.MarqueeText
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.visualizer.BpmChip
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.rememberBpmPulse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Expanded Dynamic Island card content following mtisland's layout:
 * Top Row: Large rounded album art (54dp) on left, center hole punch clearance, right animated equalizer.
 * Middle: Track title & artist with single-line ellipsis and 1-tap player launch.
 * Scrubber: Interactive drag & tap scrub bar, elapsed time on left, remaining time (-M:SS) on right.
 * Controls: Apple-style Previous, Circular Play/Pause, and Next buttons.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
    topContentInset: Dp = 0.dp,
    albumArtStyle: OverlayPreferences.ExpandedBackgroundStyle = OverlayPreferences.expandedAlbumArtStyleFlow.collectAsState().value,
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
    backgroundOpacity: Float = OverlayPreferences.expandedBackgroundOpacity.collectAsState().value,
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
    onUpNextClick: (() -> Unit)? = null,
    highlightAlbumArt: Boolean = false,
    highlightVisualizer: Boolean = false,
    highlightProgressBar: Boolean = false,
    highlightPlaybackControls: Boolean = false,
    highlightTrackInfo: Boolean = false,
    highlightAudioOutput: Boolean = false,
    highlightBpmChip: Boolean = false,
    highlightAppActions: Boolean = false,
    highlightPlaybackSpeed: Boolean = false,
    highlightUpNext: Boolean = false,
    showHiddenElements: Boolean = false,
    drawBackground: Boolean = true,
    drawCameraCover: Boolean = true,
) {
    val context = LocalContext.current
    val artworkPosition by OverlayPreferences.expandedArtworkPositionFlow.collectAsState()
    val artworkAbove = artworkPosition == OverlayPreferences.ExpandedArtworkPosition.ABOVE
    val artworkShape = nestedAlbumArtShape(nestedShape, nestedRotation)
    val artworkGlow = rememberAlbumArtGlow(
        media = mediaInfo,
        shape = artworkShape,
        shapeKey = AlbumArtGlowShapeKey.of(nestedShape, nestedRotation),
    )
    val density = LocalDensity.current
    val hapticFeedback = LocalHapticFeedback.current
    val musicColors = musicArtworkColors(mediaInfo)
    val accentColor = musicColors.primary

    val currentBpm by BpmDetector.currentBpm.collectAsState()
    val audioOutputStyle by OverlayPreferences.audioOutputStyleFlow.collectAsState()
    val audioOutputPosition by OverlayPreferences.expandedAudioOutputPositionFlow.collectAsState()
    val audioOutputBackground by OverlayPreferences.audioOutputBackgroundFlow.collectAsState()
    val bpmChipBackground by OverlayPreferences.bpmChipBackgroundFlow.collectAsState()
    val quickSeekSeconds by OverlayPreferences.musicQuickSeekSecondsFlow.collectAsState()
    LaunchedEffect(mediaInfo.title, mediaInfo.artist) {
        if (mediaInfo.title.isNotBlank()) {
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

    val albumArtPlaybackScaleState = animateFloatAsState(
        targetValue = if (mediaInfo.isPlaying) 1f else 0.86f,
        animationSpec = LarpMotion.fade(260),
        label = "album_art_playback_scale",
    )
    val albumArtPlaybackAlphaState = animateFloatAsState(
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

    val cardDragOffsetAnim = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()
    val maxCardDragOffsetPx = with(density) { 8.dp.toPx() }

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
            .graphicsLayer {
                // Stretch the side being swiped toward instead of translating
                val stretchMag = cardDragOffsetAnim.value / maxCardDragOffsetPx // -1..1
                val maxStretch = 0.04f // 4% max stretch on expanded card
                scaleX = 1f + kotlin.math.abs(stretchMag) * maxStretch
                transformOrigin = if (stretchMag >= 0f) {
                    TransformOrigin(0f, 0.5f) // swiping right -> pivot left, stretch right
                } else {
                    TransformOrigin(1f, 0.5f) // swiping left -> pivot right, stretch left
                }
            }
            .pointerInput(mediaInfo.hasMedia) {
                if (!mediaInfo.hasMedia) return@pointerInput
                var totalDragX = 0f
                var hasTriggered = false
                val swipeThresholdPx = with(density) { 32.dp.toPx() }
                fun resetDrag() {
                    totalDragX = 0f
                    hasTriggered = false
                    coroutineScope.launch {
                        cardDragOffsetAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = LarpMotion.release,
                        )
                    }
                }

                detectHorizontalDragGestures(
                    onDragStart = {
                        totalDragX = 0f
                        hasTriggered = false
                    },
                    onDragEnd = { resetDrag() },
                    onDragCancel = { resetDrag() },
                    onHorizontalDrag = { change, dragAmount ->
                        totalDragX += dragAmount
                        val damped = (totalDragX * 0.10f).coerceIn(-maxCardDragOffsetPx, maxCardDragOffsetPx)
                        coroutineScope.launch {
                            cardDragOffsetAnim.snapTo(damped)
                        }
                        if (!hasTriggered) {
                            if (totalDragX > swipeThresholdPx) {
                                hasTriggered = true
                                change.consume()
                                hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
                                MediaPlaybackState.skipNext()
                            } else if (totalDragX < -swipeThresholdPx) {
                                hasTriggered = true
                                change.consume()
                                hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
                                MediaPlaybackState.skipPrevious()
                            }
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onCollapse() })
            }
    ) {
        if (drawBackground) {
            ExpandedImageBackground(
                bitmap = mediaInfo.albumArt,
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
                modifier = Modifier.matchParentSize().clip(backgroundShape),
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
            artworkGlow = artworkGlow,
            artworkShape = artworkShape,
            albumArtPlaybackScaleState = albumArtPlaybackScaleState,
            albumArtPlaybackAlphaState = albumArtPlaybackAlphaState,
            expandedArtProgressProvider = expandedArtProgressProvider,
            accentColor = accentColor,
            musicColors = musicColors,
            currentBpm = currentBpm,
            audioOutputStyle = audioOutputStyle,
            audioOutputPosition = audioOutputPosition,
            audioOutputBackground = audioOutputBackground,
            bpmChipBackground = bpmChipBackground,
            quickSeekStepMs = quickSeekSeconds.coerceIn(5, 60) * 1000L,
            trackInfoStyle = trackInfoStyle,
            elementVisibility = elementVisibility,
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
            onUpNextClick = onUpNextClick,
            highlightAlbumArt = highlightAlbumArt,
            highlightTrackInfo = highlightTrackInfo,
            highlightAudioOutput = highlightAudioOutput,
            highlightVisualizer = highlightVisualizer,
            highlightProgressBar = highlightProgressBar,
            highlightPlaybackControls = highlightPlaybackControls,
            highlightBpmChip = highlightBpmChip,
            highlightAppActions = highlightAppActions,
            highlightPlaybackSpeed = highlightPlaybackSpeed,
            highlightUpNext = highlightUpNext,
            showHiddenElements = showHiddenElements,
        )

        ExpandedPlayerLayout(layoutParams, artworkAbove)
    }
}

private val singleAlbumSuffix = Regex("""\s*[-–—]\s*Single$""", RegexOption.IGNORE_CASE)

private val MediaTrackInfo.displayAlbum: String
    get() {
        val albumName = album.trim()
        val trackTitle = title.trim()
        return if (albumName.equals(trackTitle, ignoreCase = true) ||
            singleAlbumSuffix.replace(albumName, "").trimEnd().equals(trackTitle, ignoreCase = true)
        ) "" else album
    }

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
    val artworkGlow: AlbumArtGlowState,
    val artworkShape: Shape,
    val albumArtPlaybackScaleState: State<Float>,
    val albumArtPlaybackAlphaState: State<Float>,
    val expandedArtProgressProvider: (() -> Float)?,
    val accentColor: Color,
    val musicColors: ArtworkColors,
    val currentBpm: Float?,
    val audioOutputStyle: OverlayPreferences.AudioOutputStyle,
    val audioOutputPosition: OverlayPreferences.ExpandedAudioOutputPosition,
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
    val onUpNextClick: (() -> Unit)?,
    val highlightAlbumArt: Boolean,
    val highlightTrackInfo: Boolean,
    val highlightAudioOutput: Boolean,
    val highlightVisualizer: Boolean,
    val highlightProgressBar: Boolean,
    val highlightPlaybackControls: Boolean,
    val highlightBpmChip: Boolean,
    val highlightAppActions: Boolean,
    val highlightPlaybackSpeed: Boolean,
    val highlightUpNext: Boolean,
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
    val displayUpNext: ca.saboor.larpdot.media.UpNextTrackInfo?
        get() = mediaInfo.upNext ?: if (showHiddenElements) {
            ca.saboor.larpdot.media.UpNextTrackInfo(
                title = "Up Next Track",
                artist = "Next Artist",
            )
        } else null
    val isUpNextHidden get() = !elementVisibility.upNext
    val showsUpNext get() = (elementVisibility.upNext || showHiddenElements) && displayUpNext != null
    val isAppActionsHidden get() = !elementVisibility.appActions
    private val realSessionActions get() = mediaInfo.sessionActions.filter { it.iconResourceId != 0 && it.iconPackageName != null }
    val sessionActions get() = if (elementVisibility.appActions || showHiddenElements) realSessionActions else emptyList()
    val showsPlaceholderAppActions get() = showHiddenElements && realSessionActions.isEmpty()
}

private class ScrubCallbacks(
    val onDragStart: (Float) -> Unit,
    val onDragChange: (Float) -> Unit,
    val onDragEnd: (Float) -> Unit,
    val onDragCancel: () -> Unit,
)

@Composable
internal fun ExpandedImageBackground(
    bitmap: Bitmap?,
    style: OverlayPreferences.ExpandedBackgroundStyle,
    isVertical: Boolean = false,
    backgroundOpacity: Float = 1f,
    tint: Color? = null,
    modifier: Modifier = Modifier,
) {
    val supportedStyle = supportedExpandedArtworkStyle(style)
    if (bitmap == null || supportedStyle == OverlayPreferences.ExpandedBackgroundStyle.NONE) return
    val density = LocalDensity.current
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val colorFilter = remember(tint) { tint?.let(androidx.compose.ui.graphics.ColorFilter::tint) }

    Box(modifier.graphicsLayer { alpha = backgroundOpacity }) {
        when (supportedStyle) {
            OverlayPreferences.ExpandedBackgroundStyle.NONE -> Unit
            OverlayPreferences.ExpandedBackgroundStyle.FULL_BACKGROUND,
            OverlayPreferences.ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND -> {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationY = 22.dp.toPx()
                            scaleX = 1.15f
                            scaleY = 1.15f
                        }
                        .then(
                            if (supportedStyle == OverlayPreferences.ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND) {
                                Modifier.blur(24.dp)
                            } else Modifier
                        ),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    colorFilter = colorFilter,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Black.copy(alpha = 0.45f),
                                    0.40f to Color.Black.copy(alpha = 0.58f),
                                    1.00f to Color.Black.copy(alpha = 0.75f),
                                )
                            )
                        )
                )
            }
            OverlayPreferences.ExpandedBackgroundStyle.BASIC_FADED,
            OverlayPreferences.ExpandedBackgroundStyle.BLENDED -> {
                val isBlended = supportedStyle == OverlayPreferences.ExpandedBackgroundStyle.BLENDED
                val side = minOf(imageBitmap.width, imageBitmap.height)
                val cropX = (imageBitmap.width - side) / 2
                val cropY = (imageBitmap.height - side) / 2
                val eighth = (side / 8).coerceAtLeast(1)

                if (isVertical) {
                    val alphaStops = if (isBlended) {
                        ExpandedVerticalBlendedAlphaStops
                    } else {
                        ExpandedVerticalFadedAlphaStops
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithCache {
                                val verticalFade = Brush.verticalGradient(colorStops = alphaStops)
                                onDrawWithContent {
                                    drawContent()
                                    if (isBlended) drawRect(Color.Black.copy(alpha = 0.35f))
                                    drawRect(
                                        brush = verticalFade,
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            },
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (isBlended) {
                                        Modifier.progressiveBlur(
                                            direction = 2,
                                            maxBlurDp = 40.dp,
                                            startFraction = 0.20f,
                                        )
                                    } else Modifier
                                ),
                        ) {
                            drawVerticalAlbumWithReflection(imageBitmap, cropX, cropY, side, eighth, colorFilter)
                        }
                    }
                } else {
                    val realArtHeight = 190.dp
                    val topReflectionHeight = 30.dp
                    val totalArtWidth = if (isBlended) realArtHeight * 1.5f else realArtHeight
                    val topSeamPx = with(density) { topReflectionHeight.toPx() }
                    val realArtPx = with(density) { realArtHeight.toPx() }

                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(totalArtWidth)
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithCache {
                                val fadeBrush = if (isBlended) {
                                    Brush.horizontalGradient(ExpandedHorizontalBlendedColors)
                                } else {
                                    Brush.horizontalGradient(colorStops = ExpandedHorizontalFadedStops)
                                }
                                onDrawWithContent {
                                    drawContent()
                                    if (isBlended) drawRect(Color.Black.copy(alpha = 0.35f))
                                    drawRect(brush = fadeBrush, blendMode = BlendMode.DstIn)
                                }
                            },
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .progressiveBlur(
                                    direction = 3,
                                    maxBlurDp = 48.dp,
                                    topSeamPx = topSeamPx,
                                    rightSeamPx = if (isBlended) realArtPx else 99999f,
                                ),
                        ) {
                            drawHorizontalAlbumWithReflections(
                                bitmap = imageBitmap,
                                cropX = cropX,
                                cropY = cropY,
                                side = side,
                                eighth = eighth,
                                realArtW = if (isBlended) realArtPx else size.width,
                                realArtH = realArtPx,
                                topRefH = topSeamPx,
                                includeRightAndCorner = isBlended,
                                colorFilter = colorFilter,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawVerticalAlbumWithReflection(
    bitmap: ImageBitmap,
    cropX: Int,
    cropY: Int,
    side: Int,
    eighth: Int,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
) {
    val artW = size.width
    val topSpace = size.height - artW
    if (topSpace <= 0f) {
        val visibleFraction = (size.height / artW).coerceIn(0f, 1f)
        val visibleSrcHeight = (side * visibleFraction).roundToInt()
        val srcY = cropY + (side - visibleSrcHeight)
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX, srcY),
            srcSize = IntSize(side, visibleSrcHeight),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(artW.roundToInt(), size.height.roundToInt()),
            colorFilter = colorFilter,
        )
    } else {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX, cropY),
            srcSize = IntSize(side, side),
            dstOffset = IntOffset(0, topSpace.roundToInt()),
            dstSize = IntSize(artW.roundToInt(), artW.roundToInt()),
            colorFilter = colorFilter,
        )
        scale(scaleX = 1f, scaleY = -1f, pivot = Offset(artW / 2f, topSpace / 2f)) {
            drawImage(
                image = bitmap,
                srcOffset = IntOffset(cropX, cropY),
                srcSize = IntSize(side, eighth),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(artW.roundToInt(), topSpace.roundToInt()),
                colorFilter = colorFilter,
            )
        }
    }
}

private fun DrawScope.drawHorizontalAlbumWithReflections(
    bitmap: ImageBitmap,
    cropX: Int,
    cropY: Int,
    side: Int,
    eighth: Int,
    realArtW: Float,
    realArtH: Float,
    topRefH: Float,
    includeRightAndCorner: Boolean,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
) {
    // 1. Primary 1:1 album art below top reflection
    drawImage(
        image = bitmap,
        srcOffset = IntOffset(cropX, cropY),
        srcSize = IntSize(side, side),
        dstOffset = IntOffset(0, topRefH.roundToInt()),
        dstSize = IntSize(realArtW.roundToInt(), realArtH.roundToInt()),
        colorFilter = colorFilter,
    )
    // 2. Flipped 1/8 top reflection
    scale(scaleX = 1f, scaleY = -1f, pivot = Offset(realArtW / 2f, topRefH / 2f)) {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX, cropY),
            srcSize = IntSize(side, eighth),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(realArtW.roundToInt(), topRefH.roundToInt()),
            colorFilter = colorFilter,
        )
    }
    if (!includeRightAndCorner) return
    val rightRefW = size.width - realArtW
    // 3. Flipped 1/8 right reflection
    scale(scaleX = -1f, scaleY = 1f, pivot = Offset(realArtW + rightRefW / 2f, topRefH + realArtH / 2f)) {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX + side - eighth, cropY),
            srcSize = IntSize(eighth, side),
            dstOffset = IntOffset(realArtW.roundToInt(), topRefH.roundToInt()),
            dstSize = IntSize(rightRefW.roundToInt(), realArtH.roundToInt()),
            colorFilter = colorFilter,
        )
    }
    // 4. Flipped 1/8 corner reflection
    scale(scaleX = -1f, scaleY = -1f, pivot = Offset(realArtW + rightRefW / 2f, topRefH / 2f)) {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX + side - eighth, cropY),
            srcSize = IntSize(eighth, eighth),
            dstOffset = IntOffset(realArtW.roundToInt(), 0),
            dstSize = IntSize(rightRefW.roundToInt(), topRefH.roundToInt()),
            colorFilter = colorFilter,
        )
    }
}

@Composable
internal fun ExpandedDominantGlowLayer(
    accentColor: Color,
    glowSides: OverlayPreferences.ExpandedGlowSides,
    glowAlphaProvider: () -> Float,
    modifier: Modifier,
) {
    Box(
        modifier = modifier.drawWithCache {
            val leftGradient = Brush.horizontalGradient(
                colorStops = arrayOf(0.00f to accentColor, 0.40f to Color.Transparent)
            )
            val rightGradient = Brush.horizontalGradient(
                colorStops = arrayOf(0.60f to Color.Transparent, 1.00f to accentColor)
            )
            val bottomGradient = Brush.verticalGradient(
                colorStops = arrayOf(0.40f to Color.Transparent, 1.00f to accentColor)
            )
            val topGradient = Brush.verticalGradient(
                colorStops = arrayOf(0.00f to accentColor, 0.40f to Color.Transparent)
            )
            onDrawBehind {
                val alpha = glowAlphaProvider()
                if (glowSides.left) drawRect(leftGradient, alpha = alpha)
                if (glowSides.right) drawRect(rightGradient, alpha = alpha)
                if (glowSides.bottom) drawRect(bottomGradient, alpha = alpha)
                if (glowSides.top) drawRect(topGradient, alpha = alpha)
            }
        }
    )
}

private val ExpandedVerticalBlendedAlphaStops = arrayOf(
    0.00f to Color.Transparent,
    0.20f to Color.Transparent,
    0.50f to Color.White.copy(alpha = 0.45f),
    0.80f to Color.White.copy(alpha = 0.85f),
    1.00f to Color.White,
)
private val ExpandedVerticalFadedAlphaStops = arrayOf(
    0.00f to Color.Transparent,
    0.20f to Color.Transparent,
    0.50f to Color.White.copy(alpha = 0.30f),
    0.80f to Color.White.copy(alpha = 0.65f),
    1.00f to Color.White.copy(alpha = 0.70f),
)
private val ExpandedHorizontalBlendedColors = listOf(Color.White, Color.Transparent)
private val ExpandedHorizontalFadedStops = arrayOf(
    0.00f to Color.White.copy(alpha = 0.65f),
    1.00f to Color.Transparent,
)
private val ExpandedHighlightShape8 = RoundedCornerShape(8.dp)
private val ExpandedHighlightShape10 = RoundedCornerShape(10.dp)

@Composable
private fun ExpandedMusicHeader(
    p: ExpandedLayoutParams,
    titleStyle: TextStyle,
    artistStyle: TextStyle,
    fixedWidth: Dp,
    showsInlineBpm: Boolean = p.showsInlineBpm,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable RowScope.(visualizerMaxWidth: Dp) -> Unit,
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
        textMeasurer, density, p.showsVisualizer, trackStyle.showTitle, titleText, titleStyle,
        artist, album, inlineAlbum, artistStyle, albumTextStyle, showsInlineBpm, p.audioOutputInTrackInfo, p.showsAudioOutputChip,
    ) {
        if (!p.showsVisualizer) return@remember 0.dp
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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidth = (maxWidth - fixedWidth).coerceAtLeast(0.dp)
        val visualizerMaxWidth = (availableWidth - desiredTrackWidth).coerceIn(minOf(22.dp, availableWidth), availableWidth)
        Row(Modifier.fillMaxWidth(), verticalAlignment = verticalAlignment) {
            content(visualizerMaxWidth)
        }
        overlay?.invoke(this)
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
        modifier = modifier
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
        modifier = Modifier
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
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (highlightedSpeed) p.accentColor else Color.White.copy(alpha = 0.88f),
            maxLines = 1,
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
        modifier = Modifier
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
    val appIcon = remember(action.iconPackageName, action.iconResourceId) {
        loadMediaSessionActionIcon(context, action.iconPackageName, action.iconResourceId)?.asImageBitmap()
    } ?: return
    IconButton(
        onClick = {
            if (onPreviewClick != null) {
                onPreviewClick()
            } else {
                hapticFeedback?.performIslandHaptic(HapticFeedbackType.LongPress)
                MediaPlaybackState.performSessionAction(action)
            }
        },
        modifier = modifier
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
            colorFilter = ColorFilter.tint(
                if (action.active) accentColor else Color.White.copy(alpha = inactiveAlpha)
            ),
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
        onClick = onClick,
        modifier = modifier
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
private fun ExpandedTrackProgress(p: ExpandedLayoutParams, modifier: Modifier = Modifier) {
    val bar: @Composable (Modifier) -> Unit = { barModifier ->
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
            modifier = barModifier.layout { measurable, constraints ->
                val bar = measurable.measure(constraints)
                layout(bar.width, bar.height, mapOf(ScrubberCenter to bar.height / 2)) {
                    bar.placeRelative(0, 0)
                }
            },
        )
    }
    if (p.timestampPlacement == OverlayPreferences.ProgressTimestampPlacement.HIDDEN) {
        bar(modifier)
        return
    }

    val timeTextStyle = MaterialTheme.typography.labelSmall
    var showTotalDuration by remember { mutableStateOf(false) }
    val elapsed: @Composable () -> Unit = {
        Box(Modifier.hiddenPreview(p.isProgressHidden)) {
            MediaTimeLabel(
                positionState = p.livePositionMs,
                format = ::formatTime,
                style = timeTextStyle,
                onClick = p.onProgressBarClick,
            )
        }
    }
    val trailingTime: @Composable () -> Unit = {
        Box(Modifier.hiddenPreview(p.isProgressHidden)) {
            MediaTimeLabel(
                positionState = p.livePositionMs,
                format = { position ->
                    if (showTotalDuration) formatTotalDuration(p.mediaInfo.durationMs)
                    else formatRemainingTime(position, p.mediaInfo.durationMs)
                },
                style = timeTextStyle,
                onClick = p.onProgressBarClick ?: {
                    p.hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                    showTotalDuration = !showTotalDuration
                },
            )
        }
    }

    if (p.timestampPlacement == OverlayPreferences.ProgressTimestampPlacement.BESIDE) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            elapsed()
            bar(Modifier.weight(1f))
            trailingTime()
        }
    } else {
        Column(modifier = modifier) {
            bar(Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                elapsed()
                trailingTime()
            }
        }
    }
}

private val ScrubberCenter = HorizontalAlignmentLine(::minOf)

private fun quickSeekHandler(p: ExpandedLayoutParams, deltaMs: Long): (() -> Unit)? =
    if (p.onPlaybackControlsClick == null && p.mediaInfo.durationMs > 0L) {
        {
            p.hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
            MediaPlaybackState.seekBy(deltaMs)
        }
    } else null

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExpandedAudioOutputControl(
    p: ExpandedLayoutParams,
    modifier: Modifier = Modifier,
    compactButtonSize: Dp = 36.dp,
) {
    val onClick = p.onAudioOutputClick ?: {
        AudioOutputTracker.openOutputSwitcher(p.context, p.mediaInfo.playerPackageName)
        p.onCollapse()
    }
    if (p.showsAudioOutputChip) {
        AudioOutputChip(
            onClick = onClick,
            modifier = modifier,
            highlighted = p.highlightAudioOutput,
            showBackground = p.audioOutputBackground,
        )
    } else {
        AudioOutputButton(
            onClick = onClick,
            highlighted = p.highlightAudioOutput,
            modifier = modifier,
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
        anchor = p.artworkAnchor,
        glow = p.artworkGlow,
        shape = shape,
        opacity = { p.albumArtPlaybackAlphaState.value },
        progressProvider = p.expandedArtProgressProvider,
        progressColor = p.accentColor,
        progressStrokeWidth = if (large) 3.5.dp else 2.5.dp,
        progressGap = if (large) 3.dp else 2.dp,
        modifier = modifier
            .size(artworkSize)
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
private fun ExpandedPlayerLayout(p: ExpandedLayoutParams, artworkAbove: Boolean) {
    val density = LocalDensity.current
    val artworkSizeOption by OverlayPreferences.expandedArtworkSizeFlow.collectAsState()
    val playPausePosition by OverlayPreferences.expandedPlayPausePositionFlow.collectAsState()
    val bpmPosition by OverlayPreferences.expandedBpmPositionFlow.collectAsState()
    val trackTextSize by OverlayPreferences.expandedTrackTextSizeFlow.collectAsState()
    val visualizerStyle by OverlayPreferences.expandedVisualizerStyleFlow.collectAsState()
    val artworkOnTop = p.showsArtwork && artworkAbove
    val artworkBeside = p.showsArtwork && !artworkAbove
    val smallArtwork = artworkSizeOption == OverlayPreferences.ExpandedArtworkSize.SMALL
    val playInHeader = p.showsPlayPause && playPausePosition == OverlayPreferences.ExpandedPlayPausePosition.HEADER

    val inlineBpm = bpmPosition == OverlayPreferences.ExpandedBpmPosition.BESIDE_ARTIST && p.showsInlineBpm
    val bpmTopLeft = p.showsBpm && bpmPosition == OverlayPreferences.ExpandedBpmPosition.TOP_LEFT
    val bpmTopRight = p.showsBpm && bpmPosition == OverlayPreferences.ExpandedBpmPosition.TOP_RIGHT
    val bpmWithActions = p.showsBpm && bpmPosition == OverlayPreferences.ExpandedBpmPosition.BESIDE_APP_ACTIONS

    val audioTopLeft = p.audioOutputPosition == OverlayPreferences.ExpandedAudioOutputPosition.TOP_LEFT
    val audioTopRight = p.audioOutputPosition == OverlayPreferences.ExpandedAudioOutputPosition.TOP_RIGHT
    val audioInTrackInfo = p.audioOutputInTrackInfo
    val audioWithActions = p.audioOutputPosition == OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_APP_ACTIONS

    val hasTopLeft = bpmTopLeft || audioTopLeft
    val hasTopRight = bpmTopRight || audioTopRight
    val hasTopRow = hasTopLeft || hasTopRight
    val largeText = trackTextSize == OverlayPreferences.ExpandedTrackTextSize.LARGE
    val roundedBars = visualizerStyle == OverlayPreferences.ExpandedVisualizerStyle.ROUNDED
    val titleStyle = if (largeText) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge
    val artistStyle = if (largeText) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
    val titleArtistSpacing = if (largeText) 4.dp else 3.dp
    val startPadding = if (p.cardWidth < 280.dp) 16.dp else 22.dp
    val hasTrackInfo = p.showsTrackText || audioInTrackInfo || inlineBpm
    val hasRightColumn = p.showsVisualizer || playInHeader
    val hasHeader = artworkBeside || hasTrackInfo || hasRightColumn
    val overlaysTopRow = hasTopRow && !hasTopLeft && hasHeader && !artworkOnTop && p.cardWidth >= 280.dp
    val topRowHeight = maxOf(32.dp, p.topContentInset)
    val estimatedInfoHeight = if (hasTrackInfo) {
        rememberEstimatedTrackInfoHeightDp(
            p = p,
            titleTextStyle = titleStyle,
            artistTextStyle = artistStyle,
            titleArtistSpacing = titleArtistSpacing,
            showFooterRow = audioInTrackInfo || inlineBpm,
        )
    } else 0.dp
    var measuredInfoHeight by remember(
        p.visibleTrackInfoStyle,
        p.mediaInfo.artist.isNotBlank(),
        p.mediaInfo.displayAlbum.isNotBlank(),
        audioInTrackInfo,
        p.audioOutputStyle,
        inlineBpm,
        trackTextSize,
        p.highlightTrackInfo,
    ) { mutableStateOf<Dp?>(null) }
    val infoHeight = if (hasTrackInfo) (measuredInfoHeight ?: estimatedInfoHeight) else 0.dp
    val utilityWidth = if (p.showsVisualizer) 22.dp else 0.dp
    val headerPlayWidth = if (playInHeader) {
        if (p.highlightPlaybackControls) 70.dp else 64.dp
    } else 0.dp
    val rightMinWidth = maxOf(utilityWidth, headerPlayWidth)
    val artInfoGap = if (artworkBeside && hasTrackInfo) 14.dp else 0.dp
    val infoRightGap = if (hasTrackInfo && hasRightColumn) 12.dp else 0.dp
    val topRightReserved = (if (bpmTopRight) with(density) { 76.sp.toDp() } else 0.dp) +
        (if (audioTopRight) if (p.showsAudioOutputChip) 96.dp else 34.dp else 0.dp)
    val infoBelowTopRow = overlaysTopRow && rightMinWidth + infoRightGap < topRightReserved
    val minTrackInfoWidth = if (hasTrackInfo) 96.dp else 0.dp
    val maxWidthForArtwork = (p.cardWidth - startPadding * 2 - rightMinWidth - artInfoGap - infoRightGap - minTrackInfoWidth)
        .coerceAtLeast(32.dp)
    val headerLayout = expandedHeaderArtworkLayout(
        startPaddingDp = startPadding.value,
        topContentInsetDp = if (hasTopRow && !overlaysTopRow) 0f else p.topContentInset.value,
        cutoutStartDp = p.cutoutStart.value,
        baseArtworkSizeDp = if (smallArtwork) 56f else 64f,
        infoHeightDp = infoHeight.value,
        maxWidthForArtworkDp = maxWidthForArtwork.value,
        minInfoTopOverrideDp = if (infoBelowTopRow) (topRowHeight + 6.dp).value else 0f,
        topPaddingDp = if (hasTopRow && !overlaysTopRow) 0f else startPadding.value,
    )
    val artworkTop = headerLayout.artworkTopDp.dp
    val artworkSize = headerLayout.artworkSizeDp.dp
    val infoTop = when {
        artworkBeside -> headerLayout.infoTopDp.dp
        artworkOnTop || (hasTopRow && !overlaysTopRow) -> 0.dp
        infoBelowTopRow -> topRowHeight + 6.dp
        else -> maxOf(startPadding, p.topContentInset)
    }
    val rightTop = when {
        overlaysTopRow -> maxOf(artworkTop, topRowHeight + 6.dp)
        artworkBeside -> artworkTop
        else -> infoTop
    }
    val rightMinHeight = if (artworkBeside) (artworkTop + artworkSize - rightTop).coerceAtLeast(0.dp) else infoHeight
    val topChipRow: @Composable () -> Unit = {
        val cutoutClearance = if (hasTopLeft && hasTopRight && p.topContentInset > 0.dp) {
            (p.cutoutSpan + 12.dp).coerceAtMost(((p.cardWidth - startPadding * 2) * 0.35f).coerceAtLeast(8.dp))
        } else 8.dp
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(topRowHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasTopLeft) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.Start),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (audioTopLeft) ExpandedAudioOutputControl(
                        p,
                        modifier = Modifier.weight(1f, fill = false),
                        compactButtonSize = 28.dp,
                    )
                    if (bpmTopLeft) ExpandedBpmChip(p)
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (hasTopLeft && hasTopRight) {
                Spacer(Modifier.width(cutoutClearance))
            }
            if (hasTopRight) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (bpmTopRight) ExpandedBpmChip(p)
                    if (audioTopRight) ExpandedAudioOutputControl(
                        p,
                        modifier = Modifier.weight(1f, fill = false),
                        compactButtonSize = 28.dp,
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
    }
    val columnTopPadding = when {
        hasTopRow -> if (p.topContentInset > 0.dp) 0.dp else 10.dp
        hasHeader && !artworkOnTop -> 0.dp
        else -> maxOf(startPadding, p.topContentInset)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = startPadding,
                end = startPadding,
                top = columnTopPadding,
                bottom = 18.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (hasTopRow && !overlaysTopRow) topChipRow()

        if (artworkOnTop) {
            val maxArtworkSize = if (smallArtwork) 124.dp else 140.dp
            val artworkSize = minOf(maxArtworkSize, (p.cardWidth - startPadding * 2).coerceAtLeast(1.dp) * 0.64f)
            ExpandedPlayerArtwork(p, artworkSize, Modifier.align(Alignment.CenterHorizontally), large = true)
        }

        if (hasHeader) ExpandedMusicHeader(
            p, titleStyle, artistStyle,
            fixedWidth = (if (artworkBeside) artworkSize + artInfoGap else 0.dp) + infoRightGap,
            showsInlineBpm = inlineBpm,
            verticalAlignment = Alignment.Top,
            overlay = if (overlaysTopRow) { { topChipRow() } } else null,
        ) { visualizerMaxWidth ->
            if (artworkBeside) {
                ExpandedPlayerArtwork(p, artworkSize, Modifier.align(Alignment.Top).padding(top = artworkTop))
                if (hasTrackInfo) Spacer(Modifier.width(14.dp))
            }
            if (hasTrackInfo) ExpandedTrackInfoColumn(
                mediaInfo = p.mediaInfo,
                trackInfoStyle = p.visibleTrackInfoStyle,
                musicColors = p.musicColors,
                titleTextStyle = titleStyle,
                artistTextStyle = artistStyle,
                artistAlpha = if (largeText) 0.80f else 0.62f,
                titleArtistSpacing = titleArtistSpacing,
                footerContent = if (audioInTrackInfo || inlineBpm) {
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
                        }
                    }
                } else null,
                onClick = { p.onTrackInfoClick?.invoke() ?: openPlayerApp(p.context, p.mediaInfo) },
                highlight = p.highlightTrackInfo,
                textHidden = p.isTrackInfoHidden,
                modifier = Modifier
                    .weight(1f)
                    .padding(top = infoTop)
                    .onSizeChanged { size ->
                        val h = with(density) { size.height.toDp() }
                        if (h > 0.dp && measuredInfoHeight != h) measuredInfoHeight = h
                    },
            ) else if (hasRightColumn) {
                Spacer(Modifier.weight(1f))
            }
            if (hasTrackInfo && hasRightColumn) {
                Spacer(Modifier.width(12.dp))
            }
            if (hasRightColumn) Column(
                modifier = Modifier.padding(top = rightTop).heightIn(min = rightMinHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                if (p.showsVisualizer) ExpandedVisualizerSlot(
                    mediaInfo = p.mediaInfo,
                    waveformBandCount = p.waveformBandCount,
                    minHeight = if (roundedBars) 4.dp else 3.dp,
                    barCornerRadius = if (roundedBars) 2.dp else 1.5.dp,
                    highlight = p.highlightVisualizer,
                    onClick = p.onVisualizerClick,
                    visualizerAnchor = p.visualizerAnchor,
                    contentAlignment = if (roundedBars) Alignment.Center else Alignment.CenterEnd,
                    hidden = p.isVisualizerHidden,
                    modifier = Modifier.widthIn(max = visualizerMaxWidth).height(20.dp),
                )
                if (playInHeader) ExpandedPlayerButtons(p, showPlay = true, showPrev = false, showNext = false, header = true)
            }
        }

        ExpandedPlayerControls(
            p = p,
            playInHeader = playInHeader,
            contentWidth = p.cardWidth - startPadding * 2,
            bpmWithActions = bpmWithActions,
            audioWithActions = audioWithActions,
        )

        if (p.showsUpNext) {
            p.displayUpNext?.let { upNext ->
                ExpandedUpNextBlock(
                    p = p,
                    upNext = upNext,
                )
            }
        }
    }
}

internal fun resolveUpNextAccentColor(
    upNextColors: ArtworkColors?,
    fallbackAccent: Color,
): Color = upNextColors?.primary ?: fallbackAccent

@Composable
private fun ExpandedUpNextBlock(
    p: ExpandedLayoutParams,
    upNext: ca.saboor.larpdot.media.UpNextTrackInfo,
) {
    val blockShape = RoundedCornerShape(14.dp)
    val artShape = RoundedCornerShape(9.dp)
    val artwork = upNext.albumArt?.takeUnless(Bitmap::isRecycled)
    val extractedColors by produceState(
        initialValue = upNext.artworkColors,
        artwork,
        upNext.artworkColors,
    ) {
        value = upNext.artworkColors ?: artwork?.let { bitmap ->
            withContext(Dispatchers.Default) {
                DominantColorExtractor.extractArtworkColors(bitmap)
            }
        }
    }
    val upNextColors = extractedColors ?: p.musicColors
    val upNextAccent = resolveUpNextAccentColor(extractedColors, p.accentColor)
    val titleColor = upNextColors.forMusicElement(p.visibleTrackInfoStyle.titleColorMode).primary
    val detailColor = upNextColors.forMusicElement(p.visibleTrackInfoStyle.detailsColorMode).primary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(blockShape)
            .background(
                if (artwork != null) Color.Black.copy(alpha = 0.28f)
                else Color.White.copy(alpha = 0.08f)
            )
            .then(
                if (p.highlightUpNext) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, blockShape)
                } else {
                    Modifier
                }
            )
            .then(
                when {
                    p.onUpNextClick != null -> Modifier.clickable(onClick = p.onUpNextClick)
                    p.onPlaybackControlsClick == null -> Modifier.clickable {
                        p.hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                        MediaPlaybackState.playUpNext()
                    }
                    else -> Modifier
                }
            )
            .hiddenPreview(p.isUpNextHidden),
    ) {
        if (artwork != null) {
            if (supportsRenderBlur()) {
                Image(
                    bitmap = remember(artwork) { artwork.asImageBitmap() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            scaleX = 1.45f
                            scaleY = 1.45f
                            alpha = 0.30f
                        }
                        .blur(18.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                )
            } else {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    upNextAccent.copy(alpha = 0.22f),
                                    upNextAccent.copy(alpha = 0.08f),
                                ),
                            ),
                        ),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (artwork != null) {
                Image(
                    bitmap = remember(artwork) { artwork.asImageBitmap() },
                    contentDescription = upNext.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(artShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(artShape)
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = LarpIcons.MusicNote,
                        contentDescription = null,
                        tint = upNextAccent.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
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
                    color = upNextAccent.copy(alpha = 0.92f),
                    maxLines = 1,
                )
                MarqueeText(
                    text = upNext.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = titleColor,
                    textAlign = TextAlign.Start,
                )
                if (upNext.artist.isNotBlank()) {
                    MarqueeText(
                        text = upNext.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = detailColor.copy(alpha = 0.72f),
                        textAlign = TextAlign.Start,
                    )
                }
            }
            Icon(
                imageVector = LarpIcons.SkipNext,
                contentDescription = "Play next track",
                tint = upNextAccent.copy(alpha = 0.75f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ExpandedPlayerControls(
    p: ExpandedLayoutParams,
    playInHeader: Boolean,
    contentWidth: Dp,
    bpmWithActions: Boolean = false,
    audioWithActions: Boolean = false,
) {
    val skipPosition by OverlayPreferences.expandedSkipPositionFlow.collectAsState()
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
    val sessionActions = p.sessionActions.take(3)
    val placeholderActions = if (p.showsPlaceholderAppActions) listOf(LarpIcons.StarBorder, LarpIcons.Shuffle) else emptyList()
    val actionCount = sessionActions.size + placeholderActions.size
    val showSpeedChip = p.showsPlaybackSpeed
    val hasActionsOrUtility = actionCount > 0 || showSpeedChip
    val hasChipsWithActions = bpmWithActions || audioWithActions
    if (!p.showsProgress && !hasPlaybackRow && !hasActionsOrUtility && !hasChipsWithActions) return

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
    val minimumProgressWidth = if (p.timestampPlacement == OverlayPreferences.ProgressTimestampPlacement.BESIDE) 124.dp else 48.dp
    val utilityWidth = if (showSpeedChip) 42.dp else 0.dp
    val actionsWidth = 30.dp * actionCount +
        utilityWidth +
        (if (actionCount > 0 && showSpeedChip) 6.dp else 0.dp)
    val chipsWidth = (if (bpmWithActions) 68.dp else 0.dp) +
        (if (audioWithActions) (if (p.showsAudioOutputChip) 96.dp else 32.dp) else 0.dp) +
        (if (bpmWithActions && audioWithActions) 6.dp else 0.dp)
    val actionsClusterWidth = actionsWidth +
        chipsWidth +
        (if (hasActionsOrUtility && hasChipsWithActions) 6.dp else 0.dp)
    val clusterBesideProgress = p.showsProgress && (hasActionsOrUtility || hasChipsWithActions) &&
        appActionsPosition == OverlayPreferences.ExpandedAppActionsPosition.BESIDE_PROGRESS &&
        contentWidth >= stripButtonsWidth + actionsClusterWidth + minimumProgressWidth
    val actionsBesideProgress = clusterBesideProgress && hasActionsOrUtility
    val chipsBesideProgress = clusterBesideProgress && hasChipsWithActions

    val startSideWidth = if (actionCount >= 1) 34.dp else 0.dp
    val endActionsCount = (actionCount - 1).coerceAtLeast(0)
    val endSideWidth = 34.dp * endActionsCount +
        (if (showSpeedChip) 44.dp else 0.dp) +
        (if (endActionsCount > 0 && showSpeedChip) 4.dp else 0.dp)
    val sideWidth = maxOf(startSideWidth, endSideWidth)
    val minPlaybackWidth = (if (playInRow) 54.dp else 0.dp) +
        (if (skipPrevInRow) 40.dp else 0.dp) +
        (if (skipNextInRow) 40.dp else 0.dp)
    val actionsBesidePlayback = !hasChipsWithActions && hasPlaybackRow && (actionCount > 0 || showSpeedChip) &&
        appActionsPosition == OverlayPreferences.ExpandedAppActionsPosition.BESIDE &&
        contentWidth >= minPlaybackWidth + sideWidth * 2

    if (p.showsProgress) {
        if (anySkipBesideProgress || clusterBesideProgress) Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val visuals = resolvePlaybackButtonVisuals(p.playbackControlsStyle, p.accentColor)
            val inline = Modifier.alignBy { it.measuredHeight / 2 }
            if (skipPrevBesideProgress) ExpandedProgressSkip(p, next = false, visuals = visuals, modifier = inline)
            ExpandedTrackProgress(p, Modifier.weight(1f).alignBy(ScrubberCenter).padding(horizontal = 4.dp))
            if (skipNextBesideProgress) ExpandedProgressSkip(p, next = true, visuals = visuals, modifier = inline)
            if (clusterBesideProgress) Row(
                modifier = inline,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (actionsBesideProgress && actionCount > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        repeat(actionCount) { actionButton(it, 30.dp) }
                    }
                }
                if (actionsBesideProgress && showSpeedChip) ExpandedSpeedChip(p)
                if (bpmWithActions) ExpandedBpmChip(p)
                if (audioWithActions) ExpandedAudioOutputControl(p, compactButtonSize = 30.dp)
            }
        } else {
            ExpandedTrackProgress(p, Modifier.fillMaxWidth())
        }
    }
    if (hasPlaybackRow) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ExpandedPlayerButtons(
            p = p,
            showPlay = playInRow,
            showPrev = skipPrevInRow,
            showNext = skipNextInRow,
            availableWidth = if (actionsBesidePlayback) contentWidth - sideWidth * 2 else contentWidth,
            spacing = if (actionsBesidePlayback) 4.dp else 12.dp,
        )
        if (actionsBesidePlayback) {
            if (actionCount >= 1) {
                Box(Modifier.align(Alignment.CenterStart)) { actionButton(0, 34.dp) }
            }
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (index in 1 until actionCount) actionButton(index, 34.dp)
                if (showSpeedChip) ExpandedSpeedChip(p)
            }
        }
    }
    val showBottomActions = actionCount > 0 && !actionsBesideProgress && !actionsBesidePlayback
    val showBottomSpeed = showSpeedChip && !actionsBesideProgress && !actionsBesidePlayback
    val showBottomChips = hasChipsWithActions && !chipsBesideProgress
    if (showBottomActions || showBottomSpeed || showBottomChips) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (showBottomActions) {
                repeat(actionCount) { actionButton(it, 32.dp) }
            }
            if (showBottomSpeed) {
                ExpandedSpeedChip(p)
            }
            if (showBottomChips && bpmWithActions) {
                ExpandedBpmChip(p)
            }
            if (showBottomChips && audioWithActions) {
                ExpandedAudioOutputControl(
                    p,
                    modifier = Modifier.weight(1f, fill = false),
                    compactButtonSize = 32.dp,
                )
            }
        }
    }
}

@Composable
private fun ExpandedProgressSkip(p: ExpandedLayoutParams, next: Boolean, visuals: PlaybackButtonVisuals, modifier: Modifier) {
    val shape = if (next) visuals.nextShape else visuals.prevShape
    ExpandedSkipButton(
        next = next,
        visuals = visuals,
        width = 36.dp,
        height = 36.dp,
        iconSize = 24.dp,
        onClick = { p.onPlaybackControlsClick?.invoke() ?: if (next) MediaPlaybackState.skipNext() else MediaPlaybackState.skipPrevious() },
        onLongClick = quickSeekHandler(p, if (next) p.quickSeekStepMs else -p.quickSeekStepMs),
        modifier = modifier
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
        onPlayPause = { p.onPlaybackControlsClick?.invoke() ?: MediaPlaybackState.togglePlayPause() },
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
    footerContent: (@Composable () -> Unit)? = null,
) {
    val titleColor = musicColors.forMusicElement(trackInfoStyle.titleColorMode).primary
    val detailColor = musicColors.forMusicElement(trackInfoStyle.detailsColorMode).primary
    val titleGradient = musicColors.takeIf { trackInfoStyle.titleColorMode == MusicColorMode.GRADIENT }
    val detailGradient = musicColors.takeIf { trackInfoStyle.detailsColorMode == MusicColorMode.GRADIENT }
    val showArtist = trackInfoStyle.showArtist && mediaInfo.artist.isNotBlank()
    val showAlbum = trackInfoStyle.showAlbum && mediaInfo.displayAlbum.isNotBlank()
    val inlineAlbum = trackInfoStyle.albumBesideArtist && showArtist && showAlbum
    val showSeparateAlbum = showAlbum && !inlineAlbum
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
        if (trackInfoStyle.showTitle) {
            MarqueeText(
                text = mediaInfo.title.ifEmpty { "No Media Playing" },
                style = titleTextStyle,
                color = titleColor,
                textAlign = textAlign ?: TextAlign.Start,
                modifier = Modifier.hiddenPreview(textHidden).musicGradientMask(titleGradient),
            )
        }
        if (showArtist) {
            if (trackInfoStyle.showTitle) Spacer(Modifier.height(titleArtistSpacing))
            MarqueeText(
                text = if (inlineAlbum) "${mediaInfo.artist} • ${mediaInfo.displayAlbum}" else mediaInfo.artist,
                style = artistTextStyle,
                color = detailColor.copy(alpha = artistAlpha),
                textAlign = textAlign ?: TextAlign.Start,
                modifier = Modifier.hiddenPreview(textHidden).musicGradientMask(detailGradient),
            )
        }
        if (showSeparateAlbum) {
            if (trackInfoStyle.showTitle || showArtist) Spacer(Modifier.height(2.dp))
            MarqueeText(
                text = mediaInfo.displayAlbum,
                style = MaterialTheme.typography.bodySmall,
                color = detailColor.copy(alpha = 0.58f),
                textAlign = textAlign ?: TextAlign.Start,
                modifier = Modifier.hiddenPreview(textHidden).musicGradientMask(detailGradient),
            )
        }
        if (footerContent != null) {
            if (trackInfoStyle.showTitle || showArtist || showSeparateAlbum) {
                Spacer(Modifier.height(6.dp))
            }
            footerContent()
        }
    }
}


@Composable
private fun ExpandedArtwork(
    artwork: Bitmap,
    anchor: ArtworkAnchor?,
    glow: AlbumArtGlowState,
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
                modifier = Modifier.fillMaxSize(),
            )
        }
        AnimatedContent(
            targetState = artwork,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (progressProvider != null) Modifier.padding(progressStrokeWidth + progressGap)
                    else Modifier
                )
                .albumArtGlow(glow, anchor)
                .clip(shape)
                .artworkTile(anchor, ArtworkStyle(shape), opacity),
            transitionSpec = { fadeOverPrevious(250) },
            label = "album_art",
        ) { bitmap ->
            Image(
                bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                contentDescription = "Album art",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

private fun AnimatedContentTransitionScope<*>.fadeOverPrevious(durationMillis: Int) =
    (fadeIn(LarpMotion.fade(durationMillis)) togetherWith ExitTransition.KeepUntilTransitionsFinished)
        .apply { targetContentZIndex = 1f }
