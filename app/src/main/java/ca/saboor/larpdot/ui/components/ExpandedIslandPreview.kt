@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.rememberBpmPulse
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.AdjacentMediaSession
import ca.saboor.larpdot.media.DominantColorExtractor
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.AdjacentSessionPeekIsland
import ca.saboor.larpdot.ui.overlay.MusicLyricLine
import ca.saboor.larpdot.ui.overlay.ExpandedUpNextIsland
import ca.saboor.larpdot.ui.overlay.SESSION_PEEK_GAP_DP
import ca.saboor.larpdot.ui.overlay.SESSION_PEEK_WIDTH_DP
import ca.saboor.larpdot.ui.overlay.UP_NEXT_ISLAND_GAP_DP
import ca.saboor.larpdot.ui.overlay.computeSessionPeekHeightDp
import ca.saboor.larpdot.ui.overlay.computeSessionPeekLayout
import ca.saboor.larpdot.ui.overlay.computeUpNextWidthDp
import ca.saboor.larpdot.ui.overlay.resolvePreviewUpNextTrack
import ca.saboor.larpdot.ui.overlay.rememberMinimizedArtworkStyle
import ca.saboor.larpdot.ui.overlay.CompactIslandContent
import ca.saboor.larpdot.ui.overlay.ExpandedIslandContent
import ca.saboor.larpdot.ui.overlay.compactMediaBaseExtraDp
import ca.saboor.larpdot.ui.overlay.compactVisualizerWidthDp
import ca.saboor.larpdot.ui.overlay.configuredCompactMediaWings
import ca.saboor.larpdot.ui.overlay.expandedMediaCardMaxHeight
import ca.saboor.larpdot.ui.overlay.expandedMediaCardWidth
import ca.saboor.larpdot.ui.overlay.fitCompactMediaWings
import ca.saboor.larpdot.ui.overlay.islandFluidProgressBorder
import ca.saboor.larpdot.ui.overlay.rememberLiveMediaPositionMs
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import kotlinx.coroutines.delay
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.rememberExpandedIslandColor

enum class MusicPreviewElement {
    MINIMIZED_ALBUM_ART,
    MINIMIZED_RIGHT_SIDE,
    EXPANDED_ALBUM_ART,
    EXPANDED_BACKGROUND,
    TRACK_INFO,
    LYRICS,
    AUDIO_OUTPUT,
    VISUALIZER,
    PROGRESS_BAR,
    PLAYBACK_CONTROLS,
    BPM_CHIP,
    APP_ACTIONS,
    PLAYBACK_SPEED,
    SESSION_SWITCHER,
    UP_NEXT,
    MISC,
}

/**
 * Authentic live preview of the Dynamic Island (both minimized pill and expanded card)
 * directly inside the app, accurately replicating island dimensions, hole-punch alignment,
 * dynamic styles, and fluid progress outlines.
 */
@Composable
fun ExpandedIslandPreview(
    cutoutInfo: CutoutInfo,
    modifier: Modifier = Modifier,
    selectedElement: MusicPreviewElement? = null,
    onElementClick: ((MusicPreviewElement) -> Unit)? = null,
    showHiddenElements: Boolean = false,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp.dp
    var measuredPreviewWidth by remember { mutableStateOf<Dp?>(null) }
    val availablePreviewWidth = measuredPreviewWidth ?: (screenWidthDp - 32.dp).coerceAtLeast(1.dp)
    var showMinimizedPreview by rememberSaveable { mutableStateOf(true) }
    var showExpandedPreview by rememberSaveable { mutableStateOf(true) }

    val nowPlaying by MediaPlaybackState.currentTrack.collectAsState()
    val showMinimizedProgressOutline by OverlayPreferences.showMinimizedProgressOutlineFlow.collectAsState()
    val showExpandedProgressOutline by OverlayPreferences.showExpandedProgressOutlineFlow.collectAsState()
    val leftSide by OverlayPreferences.minimizedMusicLeftSideFlow.collectAsState()
    val rightSide by OverlayPreferences.minimizedMusicRightSideFlow.collectAsState()
    val hasMinimizedTitle = leftSide == OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE ||
        rightSide == OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE
    val hasMinimizedVisualizer = leftSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ||
        rightSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
    val waveformBandCount by OverlayPreferences.waveformBandCountFlow.collectAsState()
    val waveformBarWidth by OverlayPreferences.waveformBarWidthFlow.collectAsState()
    val waveformBarSpacing by OverlayPreferences.waveformBarSpacingFlow.collectAsState()
    val minimizedStyle = rememberMinimizedArtworkStyle()
    val isSongAnnouncement by MediaPlaybackState.isSongAnnouncementActive.collectAsState()
    val showSongAnnouncement by OverlayPreferences.showSongAnnouncementFlow.collectAsState()
    val isAnnouncing = isSongAnnouncement && showSongAnnouncement

    val hasNotificationAccess = remember(context) { hasNotificationAccess(context) }

    val emptyPlayer = remember { MediaTrackInfo(albumArt = DominantColorExtractor.createArtworkPlaceholder()) }
    val previewTrack = if (nowPlaying.hasMedia) nowPlaying else emptyPlayer
    val chrome = rememberIslandPreviewChromeState(
        cutoutInfo = cutoutInfo,
        outlineAccent = if (nowPlaying.albumArt != null) nowPlaying.dominantColor else MaterialTheme.colorScheme.primary,
    )
    val cutoutMode = chrome.cutoutMode
    val cutoutDiameterDp = chrome.cutoutDiameterDp
    val cutoutSpan = chrome.cutoutSpan
    val backgroundColor = rememberExpandedIslandColor(IslandType.MEDIA, media = previewTrack)
    val livePositionMsState = rememberLiveMediaPositionMs(previewTrack, useLiveStream = nowPlaying.hasMedia)
    val previewProgressProvider = remember(previewTrack.durationMs, livePositionMsState) {
        {
            if (previewTrack.durationMs > 0L) {
                (livePositionMsState.value.toFloat() / previewTrack.durationMs).coerceIn(0f, 1f)
            } else 0f
        }
    }
    val clickHandlers = remember(onElementClick) {
        if (onElementClick == null) emptyMap()
        else MusicPreviewElement.entries.associateWith { element -> { onElementClick(element) } }
    }
    val pulseEntireIsland by OverlayPreferences.pulseEntireIslandEnabledFlow.collectAsState()
    val pulseAmount by OverlayPreferences.pulseAmountFlow.collectAsState()
    val currentBpm by BpmDetector.currentBpm.collectAsState()
    val isBpmResolved by BpmDetector.isResolved.collectAsState()
    val bpmPulseState = rememberBpmPulse(
        bpm = currentBpm.takeIf { nowPlaying.hasMedia && isBpmResolved },
        positionMsProvider = { livePositionMsState.value },
        isPlaying = previewTrack.isPlaying,
        enabled = pulseEntireIsland,
    )

    val compactExtraDp = compactMediaBaseExtraDp(
        artStyle = minimizedStyle,
        thickness = chrome.compactThickness,
        showOutline = showMinimizedProgressOutline,
    )
    val visualizerWidthDp = compactVisualizerWidthDp(
        showVisualizer = hasMinimizedVisualizer,
        bandCount = waveformBandCount,
        barWidth = waveformBarWidth,
        barSpacing = waveformBarSpacing,
    )
    val requestedMediaWings = configuredCompactMediaWings(
        mediaInfo = previewTrack,
        extraWidthDp = compactExtraDp.value,
        showTitle = hasMinimizedTitle,
        announcing = isAnnouncing,
        visualizerWidthDp = visualizerWidthDp,
        cameraDiameterDp = cutoutSpan.value,
        cameraCenterXPx = cutoutInfo.centerX,
        landscape = false,
    )
    val compactWidthLimit = (availablePreviewWidth - if (cutoutMode.attachesToEdge) 24.dp else 0.dp).coerceAtLeast(1.dp)
    val mediaWings = fitCompactMediaWings(
        requestedMediaWings, cutoutSpan.value, compactWidthLimit.value, compactWidthLimit.value / 2f,
        maxWidthPercent = 100f,
    )
    val targetCompactWidth = (cutoutSpan + mediaWings.widthDp.dp).coerceAtMost(compactWidthLimit)
    val animatedCompactWidth by animateDpAsState(
        targetValue = targetCompactWidth,
        animationSpec = LarpMotion.resize(),
        label = "preview_compact_width",
    )

    val expandedPlayerWidthFraction by OverlayPreferences.expandedPlayerWidthFractionFlow.collectAsState()
    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
    val tourStep = LocalAppTour.current?.step
    val revealHiddenElements = showHiddenElements || tourStep?.isExpandedMusicPreview == true
    val lyricsPosition by OverlayPreferences.expandedLyricsPositionFlow.collectAsState()
    val lyrics: (@Composable () -> Unit)? = if (expandedElementVisibility.syncedLyrics || revealHiddenElements) {
        {
            val editLyrics = clickHandlers[MusicPreviewElement.LYRICS]
            val selected = selectedElement == MusicPreviewElement.LYRICS
            val border = if (selected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier
            val animateSample = selected && !LocalIslandStill.current && !LocalIslandReducedMotion.current
            var nextLine by remember(animateSample) { mutableStateOf(false) }
            if (animateSample) LaunchedEffect(Unit) {
                while (true) {
                    delay(3_000)
                    nextLine = !nextLine
                }
            }
            MusicLyricLine(
                if (nextLine) "Each line follows the music" else "Synced lyrics appear here",
                Modifier.graphicsLayer { alpha = if (expandedElementVisibility.syncedLyrics) 1f else 0.4f }
                    .then(border).then(if (editLyrics != null) Modifier.clickable(onClick = editLyrics) else Modifier),
            )
        }
    } else null
    val placeholderSecondaryColor = MaterialTheme.colorScheme.secondary
    val placeholderSecondSession = remember(placeholderSecondaryColor) {
        AdjacentMediaSession(
            sessionIndex = 1,
            title = "Second Player",
            dominantColor = placeholderSecondaryColor,
        )
    }
    val showSessions = expandedElementVisibility.sessionSwitcher || revealHiddenElements
    val previewLeftSession = previewTrack.previousSession.takeIf { showSessions }
    val previewRightSession = previewTrack.nextSession.takeIf { showSessions }
        ?: placeholderSecondSession.takeIf { revealHiddenElements && previewLeftSession == null }

    val screenHeightDp = configuration.screenHeightDp.dp
    val previewTotalWidth = expandedMediaCardWidth(
        widthFraction = expandedPlayerWidthFraction,
        screenWidthDp = screenWidthDp,
        horizontalMarginDp = 16.dp,
    ).coerceAtMost(availablePreviewWidth)
    val previewPeekLayout = computeSessionPeekLayout(
        totalWidthDp = previewTotalWidth.value,
        hasLeftPeek = previewLeftSession != null,
        hasRightPeek = previewRightSession != null,
    )
    val previewCardWidth = previewPeekLayout.mainWidthDp.dp
    var previewHeight by remember { mutableStateOf(52.dp) }
    val previewLeftShiftDp = if (previewPeekLayout.hasLeftPeek) SESSION_PEEK_WIDTH_DP + SESSION_PEEK_GAP_DP else 0.dp
    val previewHorizontalMarginDp = (screenWidthDp - previewTotalWidth) / 2f + previewLeftShiftDp

    val expandedCornerRadiusDp = chrome.expandedCornerRadiusDp(cutoutInfo, density, previewCardWidth, previewHeight)
    val containerShape = previewCardShape(
        expandedCornerRadiusDp,
        chrome.squircleEnabled,
        cutoutMode,
    )
    val peekCornerRadiusDp = minOf(expandedCornerRadiusDp, SESSION_PEEK_WIDTH_DP / 2f)
    val peekHeightDp = computeSessionPeekHeightDp(previewHeight.value, expandedCornerRadiusDp.value).dp
    val peekShape = RoundedCornerShape(peekCornerRadiusDp)

    @Composable
    fun SessionPeek(session: AdjacentMediaSession) {
        AdjacentSessionPeekIsland(
            session = session,
            shape = peekShape,
            backgroundColor = backgroundColor,
            backgroundAlpha = chrome.backgroundOpacity,
            onClick = {
                clickHandlers[MusicPreviewElement.SESSION_SWITCHER]?.invoke()
                    ?: MediaPlaybackState.switchToSession(session.sessionIndex)
            },
            highlighted = selectedElement == MusicPreviewElement.SESSION_SWITCHER,
            hidden = !expandedElementVisibility.sessionSwitcher,
            modifier = Modifier
                .width(SESSION_PEEK_WIDTH_DP)
                .height(peekHeightDp)
                .islandFluidProgressBorder(
                    progressFraction = 0f,
                    cornerRadius = peekCornerRadiusDp,
                    shape = peekShape,
                    strokeWidth = 0.75.dp,
                    trackColor = chrome.outline,
                    progressColor = Color.Transparent,
                ),
        )
    }

    Column(
        modifier = modifier.fillMaxWidth().onSizeChanged { size ->
            measuredPreviewWidth = with(density) { size.width.toDp() }.coerceAtLeast(1.dp)
        },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!hasNotificationAccess) Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showMinimizedPreview) {
                FilledTonalButton(
                    onClick = { showMinimizedPreview = false },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(shape = CircleShape),
                ) {
                    Icon(LarpIcons.PhotoSizeSelectSmall, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Minimized")
                }
            } else {
                OutlinedButton(
                    onClick = { showMinimizedPreview = true },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(shape = CircleShape),
                ) {
                    Icon(LarpIcons.PhotoSizeSelectSmall, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Minimized")
                }
            }

            if (showExpandedPreview) {
                FilledTonalButton(
                    onClick = { showExpandedPreview = false },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(shape = CircleShape),
                ) {
                    Icon(LarpIcons.OpenInFull, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Expanded")
                }
            } else {
                OutlinedButton(
                    onClick = { showExpandedPreview = true },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(shape = CircleShape),
                ) {
                    Icon(LarpIcons.OpenInFull, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Expanded")
                }
            }
        }

        // Compact Pill Live Preview
        AnimatedVisibility(showMinimizedPreview || tourStep == AppTourStep.MUSIC_WING_PREVIEW, enter = LarpMotion.reveal, exit = LarpMotion.conceal) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                MinimizedIslandPreviewSurface(
                    cutoutInfo = cutoutInfo,
                    cutoutMode = cutoutMode,
                    width = animatedCompactWidth,
                    height = chrome.compactThickness,
                    cornerRadius = chrome.compactCornerRadius,
                    outlineColor = chrome.outline,
                    modifier = Modifier.appTourTarget(AppTourStep.MUSIC_WING_PREVIEW).graphicsLayer {
                        val pulse = bpmPulseState.value * pulseAmount
                        if (pulseEntireIsland && previewTrack.isPlaying && pulse > 0f) {
                            val scale = 1f + 0.035f * pulse
                            scaleX = scale
                            scaleY = scale
                            if (cutoutMode.attachesToEdge) transformOrigin = TransformOrigin(0.5f, 0f)
                        }
                    },
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CompactIslandContent(
                            mediaInfo = previewTrack,
                            cutoutDiameterDp = cutoutDiameterDp,
                            cutoutSpan = cutoutSpan,
                            albumArtStyle = minimizedStyle,
                            waveformBandCount = waveformBandCount,
                            isSongAnnouncement = isAnnouncing,
                            trailingWingFraction = mediaWings.trailingFraction,
                            pulseAmount = pulseAmount,
                            showProgressRing = showMinimizedProgressOutline,
                            progressProvider = previewProgressProvider,
                            onAlbumArtClick = clickHandlers[MusicPreviewElement.MINIMIZED_ALBUM_ART],
                            onRightWingClick = clickHandlers[MusicPreviewElement.MINIMIZED_RIGHT_SIDE],
                            highlightAlbumArt = selectedElement == MusicPreviewElement.MINIMIZED_ALBUM_ART,
                            highlightRightWing = selectedElement == MusicPreviewElement.MINIMIZED_RIGHT_SIDE,
                        )
                        // Hardware camera cutout visualizer centered between wings
                        MinimizedPreviewCutout(cutoutDiameterDp, cutoutMode, cutoutSpan)
                    }
                }
            }
        }

        // Expanded Card Live Preview
        AnimatedVisibility(
            visible = showExpandedPreview || tourStep?.isExpandedMusicPreview == true,
            modifier = Modifier.align(Alignment.CenterHorizontally),
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            val previewUpNext = resolvePreviewUpNextTrack(
                mediaInfo = previewTrack,
                showUpNext = expandedElementVisibility.upNext,
                showHiddenElements = revealHiddenElements,
            )
            val upNextCornerRadiusDp = minOf(expandedCornerRadiusDp, 22.dp)
            val upNextShape = RoundedCornerShape(upNextCornerRadiusDp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(UP_NEXT_ISLAND_GAP_DP),
            ) {
                Row(
                    modifier = Modifier.width(previewTotalWidth),
                    horizontalArrangement = Arrangement.spacedBy(SESSION_PEEK_GAP_DP, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (previewPeekLayout.hasLeftPeek && previewLeftSession != null) {
                        SessionPeek(previewLeftSession)
                    }
                    ExpandedIslandPreviewSurface(
                        modifier = Modifier
                            .width(previewCardWidth)
                            .onSizeChanged { size -> previewHeight = with(density) { size.height.toDp() } }
                            .then(
                                Modifier.islandFluidProgressBorder(
                                    progressFraction = 0f,
                                    cornerRadius = expandedCornerRadiusDp,
                                    shape = containerShape,
                                    strokeWidth = if (selectedElement == MusicPreviewElement.EXPANDED_BACKGROUND) 1.5.dp else 0.75.dp,
                                    trackColor = when {
                                        selectedElement == MusicPreviewElement.EXPANDED_BACKGROUND -> MaterialTheme.colorScheme.primary
                                        else -> chrome.outline
                                    },
                                    progressColor = Color.Transparent,
                                )
                            )
                            .animateContentSize(LarpMotion.resize())
                            .heightIn(max = expandedMediaCardMaxHeight(screenHeightDp)),
                        shape = containerShape,
                        color = backgroundColor.copy(alpha = chrome.backgroundOpacity),
                        attachedToEdge = cutoutMode.attachesToEdge,
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.TopStart,
                        ) {
                            val punchHoleCenterXDp = (with(density) { cutoutInfo.centerX.toDp() } - previewHorizontalMarginDp)
                                .coerceIn(cutoutDiameterDp / 2f, previewCardWidth - (cutoutDiameterDp / 2f))
                            val punchHoleCenterYDp = 18.dp
                            ExpandedIslandContent(
                                mediaInfo = previewTrack,
                                lyrics = lyrics,
                                lyricsPosition = lyricsPosition,
                                cutoutDiameterDp = cutoutDiameterDp,
                                isExpanded = true,
                                onCollapse = clickHandlers[MusicPreviewElement.EXPANDED_BACKGROUND] ?: {},
                                cardWidth = previewCardWidth,
                                cutoutCenterX = punchHoleCenterXDp,
                                cutoutCenterY = punchHoleCenterYDp,
                                topContentInset = punchHoleCenterYDp + cutoutDiameterDp / 2f,
                                backgroundShape = containerShape,
                                waveformBandCount = waveformBandCount,
                                pulseAmount = pulseAmount,
                                showExpandedProgressRing = showExpandedProgressOutline,
                                progressProvider = previewProgressProvider,
                                onAlbumArtClick = clickHandlers[MusicPreviewElement.EXPANDED_ALBUM_ART],
                                onTrackInfoClick = clickHandlers[MusicPreviewElement.TRACK_INFO],
                                onAudioOutputClick = clickHandlers[MusicPreviewElement.AUDIO_OUTPUT],
                                onVisualizerClick = clickHandlers[MusicPreviewElement.VISUALIZER],
                                onProgressBarClick = clickHandlers[MusicPreviewElement.PROGRESS_BAR],
                                onPlaybackControlsClick = clickHandlers[MusicPreviewElement.PLAYBACK_CONTROLS],
                                onBpmChipClick = clickHandlers[MusicPreviewElement.BPM_CHIP],
                                onAppActionsClick = clickHandlers[MusicPreviewElement.APP_ACTIONS],
                                onPlaybackSpeedClick = clickHandlers[MusicPreviewElement.PLAYBACK_SPEED],
                                highlightAlbumArt = selectedElement == MusicPreviewElement.EXPANDED_ALBUM_ART,
                                highlightTrackInfo = selectedElement == MusicPreviewElement.TRACK_INFO,
                                highlightAudioOutput = selectedElement == MusicPreviewElement.AUDIO_OUTPUT,
                                highlightVisualizer = selectedElement == MusicPreviewElement.VISUALIZER,
                                highlightProgressBar = selectedElement == MusicPreviewElement.PROGRESS_BAR,
                                highlightPlaybackControls = selectedElement == MusicPreviewElement.PLAYBACK_CONTROLS,
                                highlightBpmChip = selectedElement == MusicPreviewElement.BPM_CHIP,
                                highlightAppActions = selectedElement == MusicPreviewElement.APP_ACTIONS,
                                highlightPlaybackSpeed = selectedElement == MusicPreviewElement.PLAYBACK_SPEED,
                                showHiddenElements = revealHiddenElements,
                            )

                            Box(Modifier.matchParentSize()) {
                                val markerWidth = cutoutSpan.coerceAtMost(previewCardWidth)
                                PreviewCameraCutout(
                                    diameter = cutoutDiameterDp,
                                    mode = cutoutMode,
                                    span = cutoutSpan,
                                    modifier = Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(
                                        x = (punchHoleCenterXDp - markerWidth / 2f).coerceIn(0.dp, previewCardWidth - markerWidth),
                                        y = if (cutoutMode.attachesToEdge) 0.dp else punchHoleCenterYDp - cutoutDiameterDp / 2f,
                                    ),
                                )
                            }
                        }
                    }
                    if (previewPeekLayout.hasRightPeek && previewRightSession != null) {
                        SessionPeek(previewRightSession)
                    }
                }
                if (lyrics != null && lyricsPosition == OverlayPreferences.ExpandedLyricsPosition.BELOW_PLAYER) {
                    Box(
                        Modifier.width(computeUpNextWidthDp(previewCardWidth.value, expandedCornerRadiusDp.value).dp)
                            .absoluteOffset(x = previewPeekLayout.mainCenterShiftDp.dp)
                            .clip(upNextShape).background(backgroundColor),
                    ) { lyrics() }
                }
                if (previewUpNext != null) {
                    val previewUpNextWidth = computeUpNextWidthDp(previewCardWidth.value, expandedCornerRadiusDp.value).dp
                    ExpandedUpNextIsland(
                        upNext = previewUpNext,
                        shape = upNextShape,
                        backgroundColor = backgroundColor,
                        backgroundAlpha = chrome.backgroundOpacity,
                        onClick = {
                            clickHandlers[MusicPreviewElement.UP_NEXT]?.invoke()
                                ?: MediaPlaybackState.playUpNext()
                        },
                        highlighted = selectedElement == MusicPreviewElement.UP_NEXT,
                        hidden = !expandedElementVisibility.upNext,
                        modifier = Modifier
                            .width(previewUpNextWidth)
                            .absoluteOffset(x = previewPeekLayout.mainCenterShiftDp.dp)
                            .islandFluidProgressBorder(
                                progressFraction = 0f,
                                cornerRadius = upNextCornerRadiusDp,
                                shape = upNextShape,
                                strokeWidth = 0.75.dp,
                                trackColor = chrome.outline,
                                progressColor = Color.Transparent,
                            ),
                    )
                }
            }
        }
        if (onElementClick != null) {
            Text(
                text = "Tap an element or empty space to customize",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}
