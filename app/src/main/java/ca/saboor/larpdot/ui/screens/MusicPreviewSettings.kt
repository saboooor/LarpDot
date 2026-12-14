package ca.saboor.larpdot.ui.screens

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.rememberMinimizedArtworkStyle
import ca.saboor.larpdot.ui.overlay.supportedMinimizedArtworkStyle
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.appTourTarget
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.IslandPreviewInspectorHeader
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSliderRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.MusicPreviewElement
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.visualizer.AudioPreviewExtractor
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.LiveAudioVisualizer
import ca.saboor.larpdot.visualizer.PreviewAudioPlayer
import kotlin.math.roundToInt

private val MINIMIZED_ALBUM_ART_STYLES = listOf(
    OverlayPreferences.AlbumArtStyle.BASIC_FADED,
    OverlayPreferences.AlbumArtStyle.BLENDED,
    OverlayPreferences.AlbumArtStyle.NESTED,
)

@Composable
internal fun MusicPreviewInspectorCard(
    element: MusicPreviewElement,
    onDismiss: () -> Unit,
    onWidthChanged: () -> Unit,
    mediaProjectionManager: MediaProjectionManager?,
    screenCaptureLauncher: ActivityResultLauncher<Intent>,
    onRequestAudioPreviewWarning: () -> Unit,
) {
    val context = LocalContext.current
    val minimizedLeftSide by OverlayPreferences.minimizedMusicLeftSideFlow.collectAsState()
    val minimizedRightSide by OverlayPreferences.minimizedMusicRightSideFlow.collectAsState()
    fun sideIcon(side: OverlayPreferences.MinimizedMusicSideContent) = when (side) {
        OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART -> LarpIcons.PhotoSizeSelectSmall
        OverlayPreferences.MinimizedMusicSideContent.VISUALIZER -> LarpIcons.GraphicEq
        OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE -> LarpIcons.MusicNote
        OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT,
        OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED,
        -> LarpIcons.Timer
    }
    val (title, icon) = when (element) {
        MusicPreviewElement.MINIMIZED_ALBUM_ART -> "Minimized Left Side" to sideIcon(minimizedLeftSide)
        MusicPreviewElement.EXPANDED_ALBUM_ART -> "Expanded Album Art" to LarpIcons.Palette
        MusicPreviewElement.EXPANDED_BACKGROUND -> "Expanded Background" to LarpIcons.Palette
        MusicPreviewElement.MINIMIZED_RIGHT_SIDE -> "Minimized Right Side" to sideIcon(minimizedRightSide)
        MusicPreviewElement.VISUALIZER -> "Visualizer" to LarpIcons.GraphicEq
        MusicPreviewElement.PROGRESS_BAR -> "Progress Bar" to LarpIcons.Tune
        MusicPreviewElement.PLAYBACK_CONTROLS -> "Playback Controls" to LarpIcons.PlayArrow
        MusicPreviewElement.AUDIO_OUTPUT -> "Playing On" to LarpIcons.Speaker
        MusicPreviewElement.TRACK_INFO -> "Track Info" to LarpIcons.MusicNote
        MusicPreviewElement.LYRICS -> "Lyrics" to LarpIcons.Mic
        MusicPreviewElement.BPM_CHIP -> "BPM Chip" to LarpIcons.Speed
        MusicPreviewElement.APP_ACTIONS -> "App Actions" to LarpIcons.Apps
        MusicPreviewElement.PLAYBACK_SPEED -> "Playback Speed" to LarpIcons.Speed
        MusicPreviewElement.SESSION_SWITCHER -> "Session Switcher" to LarpIcons.Layers
        MusicPreviewElement.UP_NEXT -> "Up Next" to LarpIcons.SkipNext
        MusicPreviewElement.MISC -> "Misc" to LarpIcons.Tune
    }

    val tourTarget = when (element) {
        MusicPreviewElement.MINIMIZED_ALBUM_ART, MusicPreviewElement.MINIMIZED_RIGHT_SIDE -> AppTourStep.MUSIC_WING_SETTINGS
        MusicPreviewElement.TRACK_INFO -> AppTourStep.MUSIC_TRACK_SETTINGS
        MusicPreviewElement.PLAYBACK_CONTROLS -> AppTourStep.MUSIC_PLAYBACK_SETTINGS
        else -> null
    }
    LarpCard(if (tourTarget != null) Modifier.appTourTarget(tourTarget) else Modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IslandPreviewInspectorHeader(title, icon, onDismiss)

            when (element) {
                MusicPreviewElement.MINIMIZED_ALBUM_ART, MusicPreviewElement.MINIMIZED_RIGHT_SIDE -> {
                    val isLeft = element == MusicPreviewElement.MINIMIZED_ALBUM_ART
                    val selectedSide = if (isLeft) minimizedLeftSide else minimizedRightSide
                    LarpConnectedButtons(
                        options = OverlayPreferences.MinimizedMusicSideContent.entries.map { option ->
                            LarpButtonOption(option.label, checked = selectedSide == option) {
                                if (isLeft) OverlayPreferences.setMinimizedMusicLeftSide(context, option)
                                else OverlayPreferences.setMinimizedMusicRightSide(context, option)
                            }
                        },
                        maxButtonsPerRow = 3,
                    )
                    if (!isLeft) {
                        val showDominantGlow by OverlayPreferences.showMinimizedDominantColorGlowFlow.collectAsState()
                        LarpDivider()
                        LarpSwitchRow(
                            title = "Dominant Color Glow",
                            checked = showDominantGlow,
                            onCheckedChange = { OverlayPreferences.setShowMinimizedDominantColorGlowEnabled(context, it) },
                        )
                    }
                    when (selectedSide) {
                        OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART -> {
                            MinimizedAlbumArtSettingsContent(context = context)
                        }
                        OverlayPreferences.MinimizedMusicSideContent.VISUALIZER -> {
                            MusicVisualizerSettingsHost(
                                context = context,
                                mediaProjectionManager = mediaProjectionManager,
                                screenCaptureLauncher = screenCaptureLauncher,
                                onRequestAudioPreviewWarning = onRequestAudioPreviewWarning,
                            )
                        }
                        else -> Unit
                    }
                }
                MusicPreviewElement.MISC -> MusicMiscSettings(onWidthChanged)
                MusicPreviewElement.EXPANDED_ALBUM_ART -> {
                    ExpandedAlbumArtSettingsContent(context = context)
                }
                MusicPreviewElement.EXPANDED_BACKGROUND -> {
                    ExpandedBackgroundSettingsContent(context = context)
                }
                MusicPreviewElement.VISUALIZER -> {
                    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
                    LarpSwitchRow(
                        title = "Show Visualizer",
                        checked = expandedElementVisibility.visualizer,
                        onCheckedChange = { enabled ->
                            OverlayPreferences.setExpandedElementVisibility(
                                context,
                                expandedElementVisibility.copy(visualizer = enabled),
                            )
                        },
                    )
                    val visualizerStyle by OverlayPreferences.expandedVisualizerStyleFlow.collectAsState()
                    val visualizerPosition by OverlayPreferences.expandedVisualizerPositionFlow.collectAsState()
                    MusicOptionRow(
                        "Expanded bar style", OverlayPreferences.ExpandedVisualizerStyle.entries, visualizerStyle,
                        label = { it.label },
                        icon = { if (it == OverlayPreferences.ExpandedVisualizerStyle.SLIM) LarpIcons.MoreHoriz else LarpIcons.GraphicEq },
                        onSelected = { OverlayPreferences.setExpandedVisualizerStyle(context, it) },
                    )
                    MusicOptionRow(
                        title = "Visualizer position",
                        options = OverlayPreferences.ExpandedVisualizerPosition.entries,
                        selected = visualizerPosition,
                        label = { it.label },
                        icon = {
                            when (it) {
                                OverlayPreferences.ExpandedVisualizerPosition.HEADER -> LarpIcons.GraphicEq
                                OverlayPreferences.ExpandedVisualizerPosition.TOP_LEFT -> LarpIcons.KeyboardArrowUp
                                OverlayPreferences.ExpandedVisualizerPosition.TOP_RIGHT -> LarpIcons.KeyboardArrowUp
                                OverlayPreferences.ExpandedVisualizerPosition.BESIDE_ARTIST -> LarpIcons.KeyboardArrowDown
                                OverlayPreferences.ExpandedVisualizerPosition.BESIDE_PLAYBACK -> LarpIcons.PlayArrow
                                OverlayPreferences.ExpandedVisualizerPosition.BESIDE_APP_ACTIONS -> LarpIcons.Apps
                            }
                        },
                        onSelected = { OverlayPreferences.setExpandedVisualizerPosition(context, it) },
                        maxButtonsPerRow = 2,
                    )
                    LarpDivider()
                    MusicVisualizerSettingsHost(
                        context = context,
                        mediaProjectionManager = mediaProjectionManager,
                        screenCaptureLauncher = screenCaptureLauncher,
                        onRequestAudioPreviewWarning = onRequestAudioPreviewWarning,
                    )
                }
                MusicPreviewElement.PROGRESS_BAR -> {
                    ProgressBarSettingsContent(context = context)
                }
                MusicPreviewElement.PLAYBACK_CONTROLS -> {
                    PlaybackControlsSettingsContent(context = context)
                }
                MusicPreviewElement.AUDIO_OUTPUT -> {
                    val style by OverlayPreferences.audioOutputStyleFlow.collectAsState()
                    val position by OverlayPreferences.expandedAudioOutputPositionFlow.collectAsState()
                    val showBackground by OverlayPreferences.audioOutputBackgroundFlow.collectAsState()
                    MusicOptionRow(
                        title = "Playing on style",
                        options = OverlayPreferences.AudioOutputStyle.entries,
                        selected = style,
                        label = { it.label },
                        icon = {
                            if (it == OverlayPreferences.AudioOutputStyle.CHIP) LarpIcons.Layers else LarpIcons.Speaker
                        },
                        onSelected = { OverlayPreferences.setAudioOutputStyle(context, it) },
                    )
                    LarpSwitchRow(
                        title = "Show Background",
                        subtitle = "Show a translucent pill behind the Playing on indicator",
                        checked = showBackground,
                        onCheckedChange = { OverlayPreferences.setAudioOutputBackgroundEnabled(context, it) },
                    )
                    MusicOptionRow(
                        title = "Playing on position",
                        options = OverlayPreferences.ExpandedAudioOutputPosition.entries,
                        selected = position,
                        label = { it.label },
                        icon = {
                            when (it) {
                                OverlayPreferences.ExpandedAudioOutputPosition.TOP_LEFT -> LarpIcons.KeyboardArrowUp
                                OverlayPreferences.ExpandedAudioOutputPosition.TOP_RIGHT -> LarpIcons.KeyboardArrowUp
                                OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_ARTIST -> LarpIcons.KeyboardArrowDown
                                OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_APP_ACTIONS -> LarpIcons.Apps
                            }
                        },
                        onSelected = { OverlayPreferences.setExpandedAudioOutputPosition(context, it) },
                        maxButtonsPerRow = 2,
                    )
                }
                MusicPreviewElement.TRACK_INFO -> {
                    TrackInfoSettingsContent(context = context)
                }
                MusicPreviewElement.LYRICS -> {
                    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
                    val position by OverlayPreferences.expandedLyricsPositionFlow.collectAsState()
                    LarpSwitchRow(
                        title = "Synced lyrics",
                        subtitle = "Look up synced lyrics on LRCLIB using the song title, artist, album and duration.",
                        checked = expandedElementVisibility.syncedLyrics,
                        onCheckedChange = { enabled ->
                            OverlayPreferences.setExpandedElementVisibility(context, expandedElementVisibility.copy(syncedLyrics = enabled))
                        },
                    )
                    MusicOptionRow(
                        title = "Lyrics position",
                        options = OverlayPreferences.ExpandedLyricsPosition.entries,
                        selected = position,
                        label = { it.label },
                        icon = {
                            when (it) {
                                OverlayPreferences.ExpandedLyricsPosition.TOP_LEFT,
                                OverlayPreferences.ExpandedLyricsPosition.TOP_RIGHT -> LarpIcons.KeyboardArrowUp
                                OverlayPreferences.ExpandedLyricsPosition.BELOW_PLAYER,
                                OverlayPreferences.ExpandedLyricsPosition.BESIDE_ARTIST -> LarpIcons.KeyboardArrowDown
                                OverlayPreferences.ExpandedLyricsPosition.BESIDE_APP_ACTIONS -> LarpIcons.Apps
                            }
                        },
                        onSelected = { OverlayPreferences.setExpandedLyricsPosition(context, it) },
                        maxButtonsPerRow = 2,
                    )
                }
                MusicPreviewElement.BPM_CHIP -> {
                    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
                    val position by OverlayPreferences.expandedBpmPositionFlow.collectAsState()
                    val showBackground by OverlayPreferences.bpmChipBackgroundFlow.collectAsState()
                    LarpSwitchRow(
                        title = "Show BPM Chip",
                        subtitle = "Display the detected track tempo in the expanded player",
                        checked = expandedElementVisibility.bpm,
                        onCheckedChange = { enabled ->
                            OverlayPreferences.setExpandedElementVisibility(
                                context,
                                expandedElementVisibility.copy(bpm = enabled),
                            )
                        },
                    )
                    LarpSwitchRow(
                        title = "Show Background",
                        subtitle = "Show a translucent pill behind the BPM label",
                        checked = showBackground,
                        onCheckedChange = { OverlayPreferences.setBpmChipBackgroundEnabled(context, it) },
                    )
                    MusicOptionRow(
                        title = "BPM position",
                        options = OverlayPreferences.ExpandedBpmPosition.entries,
                        selected = position,
                        label = { it.label },
                        icon = {
                            when (it) {
                                OverlayPreferences.ExpandedBpmPosition.TOP_LEFT -> LarpIcons.KeyboardArrowUp
                                OverlayPreferences.ExpandedBpmPosition.TOP_RIGHT -> LarpIcons.KeyboardArrowUp
                                OverlayPreferences.ExpandedBpmPosition.BESIDE_ARTIST -> LarpIcons.KeyboardArrowDown
                                OverlayPreferences.ExpandedBpmPosition.BESIDE_APP_ACTIONS -> LarpIcons.Apps
                            }
                        },
                        onSelected = { OverlayPreferences.setExpandedBpmPosition(context, it) },
                        maxButtonsPerRow = 2,
                    )
                }
                MusicPreviewElement.APP_ACTIONS -> {
                    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
                    val position by OverlayPreferences.expandedAppActionsPositionFlow.collectAsState()
                    LarpSwitchRow(
                        title = "Show App Actions",
                        subtitle = "Show extra action buttons provided by the media app (like Favorite or Shuffle)",
                        checked = expandedElementVisibility.appActions,
                        onCheckedChange = { enabled ->
                            OverlayPreferences.setExpandedElementVisibility(
                                context,
                                expandedElementVisibility.copy(appActions = enabled),
                            )
                        },
                    )
                    MusicOptionRow(
                        "App actions position", OverlayPreferences.ExpandedAppActionsPosition.entries, position,
                        label = { it.label },
                        icon = {
                            when (it) {
                                OverlayPreferences.ExpandedAppActionsPosition.BELOW -> LarpIcons.KeyboardArrowDown
                                OverlayPreferences.ExpandedAppActionsPosition.BESIDE -> LarpIcons.PlayArrow
                                OverlayPreferences.ExpandedAppActionsPosition.BESIDE_PROGRESS -> LarpIcons.Tune
                            }
                        },
                        onSelected = { OverlayPreferences.setExpandedAppActionsPosition(context, it) },
                    )
                }
                MusicPreviewElement.PLAYBACK_SPEED -> {
                    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
                    LarpSwitchRow(
                        title = "Show Playback Speed",
                        subtitle = "Shown next to app actions only when the player supports changing speed",
                        checked = expandedElementVisibility.playbackSpeed,
                        onCheckedChange = { enabled ->
                            OverlayPreferences.setExpandedElementVisibility(
                                context,
                                expandedElementVisibility.copy(playbackSpeed = enabled),
                            )
                        },
                    )
                }
                MusicPreviewElement.SESSION_SWITCHER -> {
                    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
                    LarpSwitchRow(
                        title = "Show Session Switcher",
                        subtitle = "Show a thin peeking island beside the player to slide between active media apps",
                        checked = expandedElementVisibility.sessionSwitcher,
                        onCheckedChange = { enabled ->
                            OverlayPreferences.setExpandedElementVisibility(
                                context,
                                expandedElementVisibility.copy(sessionSwitcher = enabled),
                            )
                        },
                    )
                }
                MusicPreviewElement.UP_NEXT -> {
                    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
                    LarpSwitchRow(
                        title = "Show Up Next",
                        subtitle = "Display the next queued song with artwork and artist when provided by the player",
                        checked = expandedElementVisibility.upNext,
                        onCheckedChange = { enabled ->
                            OverlayPreferences.setExpandedElementVisibility(
                                context,
                                expandedElementVisibility.copy(upNext = enabled),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicVisualizerSettingsHost(
    context: Context,
    mediaProjectionManager: MediaProjectionManager?,
    screenCaptureLauncher: ActivityResultLauncher<Intent>,
    onRequestAudioPreviewWarning: () -> Unit,
) {
    val waveformBandCount by OverlayPreferences.waveformBandCountFlow.collectAsState()
    val waveformBarWidth by OverlayPreferences.waveformBarWidthFlow.collectAsState()
    val waveformBarSpacing by OverlayPreferences.waveformBarSpacingFlow.collectAsState()
    val visualizerMode by OverlayPreferences.visualizerModeFlow.collectAsState()
    val previewSource by OverlayPreferences.previewAudioSourceFlow.collectAsState()
    val extractionState by AudioPreviewExtractor.extractionState.collectAsState()
    val isPreviewPlaying by PreviewAudioPlayer.isPlaying.collectAsState()
    val currentBpm by BpmDetector.currentBpm.collectAsState()
    val isBpmResolved by BpmDetector.isResolved.collectAsState()
    val isBpmDetecting by BpmDetector.isDetecting.collectAsState()
    val detectedBpmTrack by BpmDetector.detectedTrack.collectAsState()
    val isLiveCapturing by LiveAudioVisualizer.isCapturing.collectAsState()
    val liveErrorMessage by LiveAudioVisualizer.errorMessage.collectAsState()

    VisualizerSettingsContent(
        context = context,
        waveformBandCount = waveformBandCount,
        waveformBarWidth = waveformBarWidth,
        waveformBarSpacing = waveformBarSpacing,
        visualizerMode = visualizerMode,
        previewSource = previewSource,
        extractionState = extractionState,
        isPreviewPlaying = isPreviewPlaying,
        currentBpm = currentBpm,
        isBpmResolved = isBpmResolved,
        isBpmDetecting = isBpmDetecting,
        detectedBpmTrack = detectedBpmTrack,
        isLiveCapturing = isLiveCapturing,
        liveErrorMessage = liveErrorMessage,
        mediaProjectionManager = mediaProjectionManager,
        screenCaptureLauncher = screenCaptureLauncher,
        onRequestAudioPreviewWarning = onRequestAudioPreviewWarning,
    )
}

@Composable
private fun ExpandedBackgroundSettingsContent(context: Context) {
    val background by OverlayPreferences.musicExpandedBackgroundFlow.collectAsState()
    val showExpandedDominantGlow by OverlayPreferences.showExpandedDominantColorGlowFlow.collectAsState()
    val expandedGlowSides by OverlayPreferences.expandedGlowSidesFlow.collectAsState()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExpandedBackgroundPicker(
            includeParticles = true, style = background.artworkStyle, color = background.solidColor, sourceLabel = "Album Color",
            onStyle = { OverlayPreferences.setMusicExpandedBackground(context, background.copy(artworkStyle = it)) },
            onColor = { OverlayPreferences.setMusicExpandedBackground(context, background.copy(
                artworkStyle = OverlayPreferences.ExpandedBackgroundStyle.NONE, solidColor = it,
            )) },
        )

        LarpDivider()

        LarpSwitchRow(
            title = "Dominant Color Glow",
            checked = showExpandedDominantGlow,
            onCheckedChange = { OverlayPreferences.setShowExpandedDominantColorGlowEnabled(context, it) },
        )

        AnimatedVisibility(
            visible = showExpandedDominantGlow,
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Glow Sides",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LarpConnectedButtons(
                    options = listOf(
                        LarpButtonOption(
                            checked = expandedGlowSides.left,
                            label = "Left",
                            onCheckedChange = {
                                OverlayPreferences.setExpandedGlowSides(context, expandedGlowSides.copy(left = it))
                            },
                        ),
                        LarpButtonOption(
                            checked = expandedGlowSides.right,
                            label = "Right",
                            onCheckedChange = {
                                OverlayPreferences.setExpandedGlowSides(context, expandedGlowSides.copy(right = it))
                            },
                        ),
                        LarpButtonOption(
                            checked = expandedGlowSides.bottom,
                            label = "Bottom",
                            onCheckedChange = {
                                OverlayPreferences.setExpandedGlowSides(context, expandedGlowSides.copy(bottom = it))
                            },
                        ),
                        LarpButtonOption(
                            checked = expandedGlowSides.top,
                            label = "Top",
                            onCheckedChange = {
                                OverlayPreferences.setExpandedGlowSides(context, expandedGlowSides.copy(top = it))
                            },
                        ),
                    ),
                    singleSelection = false,
                )
            }
        }
    }
}

@Composable
private fun TrackInfoSettingsContent(context: Context) {
    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
    val style by OverlayPreferences.trackInfoStyleFlow.collectAsState()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LarpSwitchRow(
            title = "Show Track Info",
            checked = expandedElementVisibility.trackInfo,
            onCheckedChange = { enabled ->
                OverlayPreferences.setExpandedElementVisibility(context, expandedElementVisibility.copy(trackInfo = enabled))
            },
        )
        LarpDivider()
        val textSize by OverlayPreferences.expandedTrackTextSizeFlow.collectAsState()
        MusicOptionRow(
            "Track text size", OverlayPreferences.ExpandedTrackTextSize.entries, textSize,
            label = { it.label },
            icon = { LarpIcons.FormatSize },
            onSelected = { OverlayPreferences.setExpandedTrackTextSize(context, it) },
        )
        LarpDivider()
        LarpSwitchRow(
            title = "Show Title",
            checked = style.showTitle,
            onCheckedChange = { enabled ->
                OverlayPreferences.setTrackInfoStyle(context, style.copy(showTitle = enabled))
            },
        )
        LarpDivider()
        MusicColorOptions("Title color", style.titleColorMode) {
            OverlayPreferences.setTrackInfoStyle(context, style.copy(titleColorMode = it))
        }
        MusicColorOptions("Artist and album color", style.detailsColorMode) {
            OverlayPreferences.setTrackInfoStyle(context, style.copy(detailsColorMode = it))
        }
        LarpDivider()
        LarpSwitchRow(
            title = "Show Artist",
            checked = style.showArtist,
            onCheckedChange = { enabled ->
                OverlayPreferences.setTrackInfoStyle(context, style.copy(showArtist = enabled))
            },
        )
        LarpDivider()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Show Album", style = MaterialTheme.typography.titleMedium)
            val options = listOf(
                Triple("Off", LarpIcons.Close, style.copy(showAlbum = false)),
                Triple("Below", LarpIcons.KeyboardArrowDown, style.copy(showAlbum = true, albumBesideArtist = false)),
                Triple("Beside", LarpIcons.MoreHoriz, style.copy(showAlbum = true, albumBesideArtist = true)),
            )
            LarpConnectedButtons(
                options = options.map { (label, icon, option) ->
                    LarpButtonOption(
                        label = label,
                        checked = style == option,
                        icon = icon,
                        onCheckedChange = { OverlayPreferences.setTrackInfoStyle(context, option) },
                    )
                },
            )
        }
    }
}

@Composable
private fun PlaybackControlsSettingsContent(context: Context) {
    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
    val style by OverlayPreferences.playbackControlsStyleFlow.collectAsState()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LarpSwitchRow(
            title = "Show Playback Controls",
            checked = expandedElementVisibility.mainControls,
            onCheckedChange = { enabled ->
                OverlayPreferences.setExpandedElementVisibility(context, expandedElementVisibility.copy(mainControls = enabled))
            },
        )
        AnimatedVisibility(
            visible = expandedElementVisibility.mainControls,
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LarpSwitchRow(
                    title = "Skip Previous",
                    icon = LarpIcons.SkipPrevious,
                    checked = expandedElementVisibility.skipPrevious,
                    onCheckedChange = { enabled ->
                        OverlayPreferences.setExpandedElementVisibility(
                            context,
                            expandedElementVisibility.copy(skipPrevious = enabled),
                        )
                    },
                )
                LarpSwitchRow(
                    title = "Play / Pause",
                    icon = LarpIcons.PlayArrow,
                    checked = expandedElementVisibility.playPause,
                    onCheckedChange = { enabled ->
                        OverlayPreferences.setExpandedElementVisibility(
                            context,
                            expandedElementVisibility.copy(playPause = enabled),
                        )
                    },
                )
                LarpSwitchRow(
                    title = "Skip Next",
                    icon = LarpIcons.SkipNext,
                    checked = expandedElementVisibility.skipNext,
                    onCheckedChange = { enabled ->
                        OverlayPreferences.setExpandedElementVisibility(
                            context,
                            expandedElementVisibility.copy(skipNext = enabled),
                        )
                    },
                )
            }
        }
        LarpDivider()
        val playPausePosition by OverlayPreferences.expandedPlayPausePositionFlow.collectAsState()
        val skipPosition by OverlayPreferences.expandedSkipPositionFlow.collectAsState()
        val smallestWidth = LocalConfiguration.current.smallestScreenWidthDp
        MusicOptionRow(
            "Play/Pause position", OverlayPreferences.ExpandedPlayPausePosition.entries, playPausePosition,
            label = { it.label },
            icon = {
                when (it) {
                    OverlayPreferences.ExpandedPlayPausePosition.AUTO -> LarpIcons.Settings
                    OverlayPreferences.ExpandedPlayPausePosition.HEADER -> LarpIcons.MusicNote
                    OverlayPreferences.ExpandedPlayPausePosition.PLAYBACK_ROW -> LarpIcons.PlayArrow
                }
            },
            onSelected = { OverlayPreferences.setExpandedPlayPausePosition(context, it) },
            subtitle = if (playPausePosition == OverlayPreferences.ExpandedPlayPausePosition.AUTO) {
                "Auto uses ${playPausePosition.resolve(smallestWidth).label.lowercase()} on this screen"
            } else null,
        )
        MusicOptionRow(
            "Skip buttons position", OverlayPreferences.ExpandedSkipPosition.entries, skipPosition,
            label = { it.label },
            icon = {
                when (it) {
                    OverlayPreferences.ExpandedSkipPosition.AUTO -> LarpIcons.Settings
                    OverlayPreferences.ExpandedSkipPosition.BESIDE_PROGRESS -> LarpIcons.Tune
                    OverlayPreferences.ExpandedSkipPosition.PLAYBACK_ROW -> LarpIcons.PlayArrow
                }
            },
            onSelected = { OverlayPreferences.setExpandedSkipPosition(context, it) },
            subtitle = if (skipPosition == OverlayPreferences.ExpandedSkipPosition.AUTO) {
                "Auto uses ${skipPosition.resolve(smallestWidth).label.lowercase()} on this screen"
            } else null,
        )
        LarpDivider()
        val playPauseColorMode by OverlayPreferences.playPauseColorModeFlow.collectAsState()
        PlaybackButtonStyleSettings(
            style,
            playPauseColorOptions = {
                MusicColorOptions("Play/Pause color", playPauseColorMode) {
                    OverlayPreferences.setPlayPauseColorMode(context, it)
                }
            },
        ) { OverlayPreferences.setPlaybackControlsStyle(context, it) }
    }
}

@Composable
internal fun PlaybackButtonStyleSettings(
    style: OverlayPreferences.PlaybackControlsStyle,
    forPlayback: Boolean = true,
    playPauseColorOptions: (@Composable () -> Unit)? = null,
    onChange: (OverlayPreferences.PlaybackControlsStyle) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (forPlayback) {
            LarpSwitchRow(
                title = "Play/Pause Background",
                checked = style.playPauseBackground,
                onCheckedChange = { onChange(style.copy(playPauseBackground = it)) },
            )
            if (playPauseColorOptions != null) {
                playPauseColorOptions()
            } else {
                LarpSwitchRow(
                    title = "Play/Pause Accent Color",
                    checked = style.playPauseAccentColor,
                    onCheckedChange = { onChange(style.copy(playPauseAccentColor = it)) },
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Button Color", style = MaterialTheme.typography.titleMedium)
                LarpConnectedButtons(
                    options = OverlayPreferences.ButtonColorMode.entries.map { mode ->
                        LarpButtonOption(
                            label = mode.label,
                            checked = style.buttonColorMode == mode,
                            onCheckedChange = {
                                val enableBg = mode != OverlayPreferences.ButtonColorMode.DEFAULT &&
                                    style.buttonColorMode == OverlayPreferences.ButtonColorMode.DEFAULT
                                onChange(
                                    style.copy(
                                        buttonColorMode = mode,
                                        skipBackground = if (enableBg) true else style.skipBackground,
                                    ),
                                )
                            },
                        )
                    },
                )
            }
        }
        LarpSwitchRow(
            title = if (forPlayback) "Skip/Previous Background" else "Button Background",
            checked = style.skipBackground,
            onCheckedChange = { onChange(style.copy(skipBackground = it)) },
        )
        LarpSwitchRow(
            title = "Material 3 Button Group",
            checked = style.material3ButtonGroup,
            onCheckedChange = { enabled ->
                onChange(if (enabled) {
                    style.copy(material3ButtonGroup = true, playPauseBackground = true, skipBackground = true)
                } else style.copy(material3ButtonGroup = false))
            },
        )
        LarpSliderRow(
            title = "Corner Radius",
            valueLabel = "${style.cornerRadiusDp.roundToInt()} dp",
            value = style.cornerRadiusDp,
            valueRange = 0f..32f,
            onValueChange = { onChange(style.copy(cornerRadiusDp = it.roundToInt().toFloat())) },
        )
    }
}

@Composable
private fun ProgressBarSettingsContent(context: Context) {
    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
    val showProgressSquiggles by OverlayPreferences.showProgressSquigglesFlow.collectAsState()
    val timestampPlacement by OverlayPreferences.progressTimestampPlacementFlow.collectAsState()
    val progressBarColorMode by OverlayPreferences.progressBarColorModeFlow.collectAsState()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LarpSwitchRow(
            title = "Show Progress Bar",
            checked = expandedElementVisibility.progress,
            onCheckedChange = { enabled ->
                OverlayPreferences.setExpandedElementVisibility(context, expandedElementVisibility.copy(progress = enabled))
            },
        )
        LarpDivider()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Timestamps", style = MaterialTheme.typography.titleMedium)
            LarpConnectedButtons(
                options = OverlayPreferences.ProgressTimestampPlacement.entries.map { placement ->
                    LarpButtonOption(
                        label = placement.label,
                        checked = timestampPlacement == placement,
                        icon = when (placement) {
                            OverlayPreferences.ProgressTimestampPlacement.HIDDEN -> LarpIcons.Close
                            OverlayPreferences.ProgressTimestampPlacement.BELOW -> LarpIcons.KeyboardArrowDown
                            OverlayPreferences.ProgressTimestampPlacement.BESIDE -> LarpIcons.MoreHoriz
                        },
                        onCheckedChange = { OverlayPreferences.setProgressTimestampPlacement(context, placement) },
                    )
                },
            )
        }
        LarpDivider()
        LarpSwitchRow(
            title = "Progress Squiggles",
            checked = showProgressSquiggles,
            onCheckedChange = { OverlayPreferences.setShowProgressSquigglesEnabled(context, it) },
        )
        LarpDivider()
        MusicColorOptions("Progress bar color", progressBarColorMode) {
            OverlayPreferences.setProgressBarColorMode(context, it)
        }
    }
}

@Composable
private fun MinimizedAlbumArtSettingsContent(context: Context) {
    val minimizedStyle = rememberMinimizedArtworkStyle()
    val minimizedShape by OverlayPreferences.minimizedAlbumArtShapeFlow.collectAsState()
    val minimizedRotation by OverlayPreferences.minimizedAlbumArtRotationFlow.collectAsState()
    val showMinimizedProgressOutline by OverlayPreferences.showMinimizedProgressOutlineFlow.collectAsState()
    val minimizedStyles = remember {
        MINIMIZED_ALBUM_ART_STYLES.filter { supportedMinimizedArtworkStyle(it) == it }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Style",
            style = MaterialTheme.typography.titleMedium,
        )

        LarpConnectedButtons(
            options = minimizedStyles.map { style ->
                LarpButtonOption(
                    checked = minimizedStyle == style,
                    label = style.label,
                    onCheckedChange = { OverlayPreferences.setMinimizedAlbumArtStyle(context, style) },
                )
            },
        )

        AnimatedVisibility(
            visible = minimizedStyle == OverlayPreferences.AlbumArtStyle.NESTED,
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            ShapePickerSection(
                title = "Shape",
                selectedShape = minimizedShape,
                rotationDegrees = minimizedRotation,
                onShapeSelected = { OverlayPreferences.setMinimizedAlbumArtShape(context, it) },
                onRotationChanged = { OverlayPreferences.setMinimizedAlbumArtRotation(context, it) },
            )
        }

        LarpDivider()
        LarpSwitchRow(
            title = "Radial Progress",
            checked = showMinimizedProgressOutline,
            onCheckedChange = { OverlayPreferences.setShowMinimizedProgressOutlineEnabled(context, it) },
        )
    }
}

@Composable
private fun ExpandedAlbumArtSettingsContent(context: Context) {
    val showExpandedAlbumArt by OverlayPreferences.showExpandedAlbumArtFlow.collectAsState()
    val expandedShape by OverlayPreferences.expandedAlbumArtShapeFlow.collectAsState()
    val expandedRotation by OverlayPreferences.expandedAlbumArtRotationFlow.collectAsState()
    val showExpandedProgressOutline by OverlayPreferences.showExpandedProgressOutlineFlow.collectAsState()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LarpSwitchRow(
            title = "Show Album Art",
            checked = showExpandedAlbumArt,
            onCheckedChange = { OverlayPreferences.setShowExpandedAlbumArtEnabled(context, it) },
        )

        val artworkPosition by OverlayPreferences.expandedArtworkPositionFlow.collectAsState()
        val artworkSize by OverlayPreferences.expandedArtworkSizeFlow.collectAsState()
        MusicOptionRow(
            "Album art position", OverlayPreferences.ExpandedArtworkPosition.entries, artworkPosition,
            label = { it.label },
            icon = { if (it == OverlayPreferences.ExpandedArtworkPosition.ABOVE) LarpIcons.KeyboardArrowUp else LarpIcons.ArrowForwardIos },
            onSelected = { OverlayPreferences.setExpandedArtworkPosition(context, it) },
        )
        MusicOptionRow(
            "Album art size", OverlayPreferences.ExpandedArtworkSize.entries, artworkSize,
            label = { it.label },
            icon = { if (it == OverlayPreferences.ExpandedArtworkSize.SMALL) LarpIcons.PhotoSizeSelectSmall else LarpIcons.PhotoLibrary },
            onSelected = { OverlayPreferences.setExpandedArtworkSize(context, it) },
        )

        AnimatedVisibility(
            visible = showExpandedAlbumArt,
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            ShapePickerSection(
                title = "Shape",
                selectedShape = expandedShape,
                rotationDegrees = expandedRotation,
                onShapeSelected = { OverlayPreferences.setExpandedAlbumArtShape(context, it) },
                onRotationChanged = { OverlayPreferences.setExpandedAlbumArtRotation(context, it) },
            )
        }

        LarpDivider()
        LarpSwitchRow(
            title = "Radial Progress",
            checked = showExpandedProgressOutline,
            onCheckedChange = { OverlayPreferences.setShowExpandedProgressOutlineEnabled(context, it) },
        )
    }
}


@Composable
internal fun <T> MusicOptionRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    icon: (T) -> ImageVector,
    onSelected: (T) -> Unit,
    maxButtonsPerRow: Int = Int.MAX_VALUE,
    subtitle: String? = null,
) {
    ca.saboor.larpdot.ui.components.LarpOptionGroupRow(
        title = title,
        options = options,
        selected = selected,
        label = label,
        onSelected = onSelected,
        titleStyle = MaterialTheme.typography.titleSmall,
        subtitle = subtitle,
        icon = icon,
        maxButtonsPerRow = maxButtonsPerRow,
    )
}


@Composable
internal fun MusicColorOptions(
    title: String,
    mode: OverlayPreferences.MusicColorMode,
    onSelected: (OverlayPreferences.MusicColorMode) -> Unit,
) {
    MusicOptionRow(
        title = title,
        options = OverlayPreferences.MusicColorMode.entries,
        selected = mode,
        label = { it.label },
        icon = {
            when (it) {
                OverlayPreferences.MusicColorMode.GRADIENT -> LarpIcons.Palette
                OverlayPreferences.MusicColorMode.SOLID -> LarpIcons.Colorize
                OverlayPreferences.MusicColorMode.WHITE -> LarpIcons.WbSunny
            }
        },
        onSelected = onSelected,
    )
}
