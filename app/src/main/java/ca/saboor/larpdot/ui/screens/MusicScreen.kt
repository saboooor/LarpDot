package ca.saboor.larpdot.ui.screens

import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.service.AudioCaptureService
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.supportedExpandedArtworkStyle
import ca.saboor.larpdot.ui.overlay.rememberMinimizedArtworkStyle
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.appTourTarget
import ca.saboor.larpdot.ui.components.LocalAppTour
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.IslandPreview
import ca.saboor.larpdot.ui.components.IslandPreviewType
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSliderRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.MusicPreviewElement
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.motionItem
import ca.saboor.larpdot.visualizer.AudioPreviewExtractor
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.LiveAudioVisualizer
import ca.saboor.larpdot.visualizer.PreviewAudioPlayer

private enum class MusicSettingsSection(val label: String) {
    LAYOUT("Layout"), BEHAVIOUR("Behaviour"),
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicScreen(
    cutoutInfo: CutoutInfo,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var settingsSection by rememberSaveable { mutableStateOf<MusicSettingsSection?>(MusicSettingsSection.LAYOUT) }
    val showMinimizedProgressOutline by OverlayPreferences.showMinimizedProgressOutlineFlow.collectAsState()
    val showExpandedProgressOutline by OverlayPreferences.showExpandedProgressOutlineFlow.collectAsState()
    val musicPauseTimeoutSeconds by OverlayPreferences.musicPauseTimeoutSecondsFlow.collectAsState()
    val musicQuickSeekSeconds by OverlayPreferences.musicQuickSeekSecondsFlow.collectAsState()
    val musicSecondaryBubbleSwipeControl by OverlayPreferences.musicSecondaryBubbleSwipeControlFlow.collectAsState()
    val musicAlwaysShowSecondaryInfo by OverlayPreferences.musicAlwaysShowSecondaryInfoFlow.collectAsState()
    val musicCollapseRightWing by OverlayPreferences.musicCollapseRightWingFlow.collectAsState()

    val songChangeAlertMode by OverlayPreferences.songChangeAlertModeFlow.collectAsState()
    val minimizedStyle = rememberMinimizedArtworkStyle()
    val expandedStyle = supportedExpandedArtworkStyle(OverlayPreferences.expandedAlbumArtStyleFlow.collectAsState().value)
    val showExpandedAlbumArt by OverlayPreferences.showExpandedAlbumArtFlow.collectAsState()
    val albumArtGlow by OverlayPreferences.albumArtGlowFlow.collectAsState()
    val expandedPlayerLayout by OverlayPreferences.expandedPlayerLayoutFlow.collectAsState()
    val showProgressSquiggles by OverlayPreferences.showProgressSquigglesFlow.collectAsState()
    val progressBarAccentColor by OverlayPreferences.progressBarAccentColorFlow.collectAsState()
    val playbackControlsStyle by OverlayPreferences.playbackControlsStyleFlow.collectAsState()
    val trackInfoStyle by OverlayPreferences.trackInfoStyleFlow.collectAsState()
    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
    val minimizedShape by OverlayPreferences.minimizedAlbumArtShapeFlow.collectAsState()
    val expandedShape by OverlayPreferences.expandedAlbumArtShapeFlow.collectAsState()
    val minimizedRotation by OverlayPreferences.minimizedAlbumArtRotationFlow.collectAsState()
    val expandedRotation by OverlayPreferences.expandedAlbumArtRotationFlow.collectAsState()
    val showMinimizedDominantGlow by OverlayPreferences.showMinimizedDominantColorGlowFlow.collectAsState()
    val showExpandedDominantGlow by OverlayPreferences.showExpandedDominantColorGlowFlow.collectAsState()
    val expandedGlowSides by OverlayPreferences.expandedGlowSidesFlow.collectAsState()
    val minimizedBpmPulseEnabled by OverlayPreferences.minimizedBpmPulseEnabledFlow.collectAsState()
    val expandedBpmPulseEnabled by OverlayPreferences.expandedBpmPulseEnabledFlow.collectAsState()
    val pulseEntireIslandEnabled by OverlayPreferences.pulseEntireIslandEnabledFlow.collectAsState()
    val waveformBandCount by OverlayPreferences.waveformBandCountFlow.collectAsState()
    val waveformBarWidth by OverlayPreferences.waveformBarWidthFlow.collectAsState()
    val waveformBarSpacing by OverlayPreferences.waveformBarSpacingFlow.collectAsState()
    val visualizerMode by OverlayPreferences.visualizerModeFlow.collectAsState()
    val currentBpm by BpmDetector.currentBpm.collectAsState()
    val isBpmResolved by BpmDetector.isResolved.collectAsState()
    val detectedBpmTrack by BpmDetector.detectedTrack.collectAsState()
    val detectedSource by BpmDetector.detectedSource.collectAsState()
    val isBpmDetecting by BpmDetector.isDetecting.collectAsState()
    var showHqWarningDialog by remember { mutableStateOf(false) }
    var selectedPreviewElement by remember { mutableStateOf<MusicPreviewElement?>(null) }
    val extractionState by AudioPreviewExtractor.extractionState.collectAsState()
    val isPreviewPlaying by PreviewAudioPlayer.isPlaying.collectAsState()
    val previewPositionMs by PreviewAudioPlayer.currentPositionMs.collectAsState()
    val previewDurationMs by PreviewAudioPlayer.durationMs.collectAsState()
    val previewSource by OverlayPreferences.previewAudioSourceFlow.collectAsState()
    val pulseAmount by OverlayPreferences.pulseAmountFlow.collectAsState()
    val liveAmplitudes by LiveAudioVisualizer.liveAmplitudes.collectAsState()
    val isLiveCapturing by LiveAudioVisualizer.isCapturing.collectAsState()
    val liveErrorMessage by LiveAudioVisualizer.errorMessage.collectAsState()
    val mediaProjectionManager = remember {
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            OverlayPreferences.setVisualizerMode(context, OverlayPreferences.VisualizerMode.DEVICE_AUDIO)
            PreviewAudioPlayer.stop()
            AudioCaptureService.start(context, result.resultCode, result.data!!, waveformBandCount)
        }
    }

    DisposableEffect(Unit) {
        AudioPreviewExtractor.setDemoPreviewVisible(true)
        onDispose {
            AudioPreviewExtractor.setDemoPreviewVisible(false)
            PreviewAudioPlayer.stop()
        }
    }

    val nowPlaying by MediaPlaybackState.currentTrack.collectAsState()

    LaunchedEffect(
        nowPlaying.title,
        nowPlaying.artist,
        visualizerMode,
        minimizedBpmPulseEnabled,
        expandedBpmPulseEnabled,
        pulseEntireIslandEnabled,
    ) {
        val title = if (nowPlaying.hasMedia) nowPlaying.title else "Starboy"
        val artist = if (nowPlaying.hasMedia) nowPlaying.artist else "The Weeknd"
        if (visualizerMode == OverlayPreferences.VisualizerMode.BPM || minimizedBpmPulseEnabled || expandedBpmPulseEnabled || pulseEntireIslandEnabled) {
            BpmDetector.syncTrack(title, artist)
        }
    }

    LaunchedEffect(Unit) {
        OverlayPreferences.initializeMusicSettings(context)
    }

    val scrollState = rememberLazyListState()
    val tour = LocalAppTour.current
    LaunchedEffect(tour?.step) {
        when (tour?.step) {
            AppTourStep.MUSIC_LAYOUT -> {
                settingsSection = MusicSettingsSection.LAYOUT
                scrollState.requestScrollToItem(0)
            }
            AppTourStep.MUSIC_WING_PREVIEW, AppTourStep.MUSIC_TRACK_PREVIEW, AppTourStep.MUSIC_PLAYBACK_PREVIEW -> {
                settingsSection = MusicSettingsSection.LAYOUT
                scrollState.requestScrollToItem(2)
            }
            else -> Unit
        }
    }
    val inspectorHeaderHeight = with(LocalDensity.current) { 56.dp.roundToPx() }
    LaunchedEffect(selectedPreviewElement) {
        val element = selectedPreviewElement ?: return@LaunchedEffect
        withFrameNanos { }
        val layout = scrollState.layoutInfo
        val inspector = layout.visibleItemsInfo.firstOrNull { it.key == "preview_inspector_${element.name}" }
        if (inspector == null) {
            val preview = layout.visibleItemsInfo.firstOrNull { it.key == "preview" }
            if (preview != null) scrollState.animateScrollToItem(preview.index + 1)
        } else if (layout.viewportEndOffset - inspector.offset < inspectorHeaderHeight) {
            scrollState.animateScrollToItem(inspector.index)
        }
    }

    LazyColumn(
        state = scrollState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings_sections") {
            LarpConnectedButtons(
                options = MusicSettingsSection.entries.map { section ->
                    LarpButtonOption(section.label, checked = settingsSection == section) { checked ->
                        settingsSection = section.takeIf { checked }
                    }
                },
                singleSelection = false,
            )
        }
        val section = settingsSection
        if (section == MusicSettingsSection.LAYOUT) {
            item(key = "player_layout") {
                LarpConnectedButtons(
                    modifier = Modifier.appTourTarget(AppTourStep.MUSIC_LAYOUT),
                    options = OverlayPreferences.ExpandedPlayerLayout.entries.map { layout ->
                        LarpButtonOption(
                            checked = expandedPlayerLayout == layout,
                            label = layout.label,
                            onCheckedChange = {
                                OverlayPreferences.setExpandedPlayerLayout(context, layout)
                                tour?.activate(AppTourStep.MUSIC_LAYOUT)
                            },
                        )
                    },
                )
            }
        } else if (section != null) {
            musicSettingsItems(
                section = section,
                context = context,
                songChangeAlertMode = songChangeAlertMode,
                pulseEntireIslandEnabled = pulseEntireIslandEnabled,
                musicPauseTimeoutSeconds = musicPauseTimeoutSeconds,
                musicQuickSeekSeconds = musicQuickSeekSeconds,
                musicSecondaryBubbleSwipeControl = musicSecondaryBubbleSwipeControl,
                musicAlwaysShowSecondaryInfo = musicAlwaysShowSecondaryInfo,
                musicCollapseRightWing = musicCollapseRightWing,
                pulseAmount = pulseAmount,
            )
        }

        item(key = "preview") {
            IslandPreview(
                cutoutInfo = cutoutInfo,
                type = IslandPreviewType.MUSIC,
                selectedMusicElement = selectedPreviewElement,
                onMusicElementClick = { element ->
                    val target = when (element) {
                        MusicPreviewElement.MINIMIZED_ALBUM_ART, MusicPreviewElement.MINIMIZED_RIGHT_SIDE -> AppTourStep.MUSIC_WING_PREVIEW
                        MusicPreviewElement.TRACK_INFO -> AppTourStep.MUSIC_TRACK_PREVIEW
                        MusicPreviewElement.PLAYBACK_CONTROLS -> AppTourStep.MUSIC_PLAYBACK_PREVIEW
                        else -> null
                    }
                    val followingTour = target != null && tour?.step == target
                    selectedPreviewElement = if (selectedPreviewElement == element && !followingTour) null else element
                    if (followingTour && target != null) tour?.activate(target)
                },
            )
        }

        selectedPreviewElement?.let { activeElement ->
            motionItem(key = "preview_inspector_${activeElement.name}") {
                MusicPreviewInspectorCard(
                    element = activeElement,
                    onDismiss = {
                        selectedPreviewElement = null
                        val step = tour?.step
                        if (step?.isMusicInspector == true) tour.activate(step)
                    },
                    context = context,
                    minimizedStyle = minimizedStyle,
                    minimizedShape = minimizedShape,
                    minimizedRotation = minimizedRotation,
                    showMinimizedProgressOutline = showMinimizedProgressOutline,
                    showExpandedAlbumArt = showExpandedAlbumArt,
                    expandedShape = expandedShape,
                    expandedRotation = expandedRotation,
                    showExpandedProgressOutline = showExpandedProgressOutline,
                    albumArtGlow = albumArtGlow,
                    expandedElementVisibility = expandedElementVisibility,
                    showProgressSquiggles = showProgressSquiggles,
                    progressBarAccentColor = progressBarAccentColor,
                    playbackControlsStyle = playbackControlsStyle,
                    trackInfoStyle = trackInfoStyle,
                    expandedStyle = expandedStyle,
                    showMinimizedDominantGlow = showMinimizedDominantGlow,
                    minimizedBpmPulseEnabled = minimizedBpmPulseEnabled,
                    showExpandedDominantGlow = showExpandedDominantGlow,
                    expandedGlowSides = expandedGlowSides,
                    expandedBpmPulseEnabled = expandedBpmPulseEnabled,
                    waveformBandCount = waveformBandCount,
                    waveformBarWidth = waveformBarWidth,
                    waveformBarSpacing = waveformBarSpacing,
                    visualizerMode = visualizerMode,
                    previewSource = previewSource,
                    extractionState = extractionState,
                    isPreviewPlaying = isPreviewPlaying,
                    previewPositionMs = previewPositionMs,
                    previewDurationMs = previewDurationMs,
                    currentBpm = currentBpm,
                    isBpmResolved = isBpmResolved,
                    isBpmDetecting = isBpmDetecting,
                    detectedBpmTrack = detectedBpmTrack,
                    detectedSource = detectedSource,
                    isLiveCapturing = isLiveCapturing,
                    liveAmplitudes = liveAmplitudes,
                    liveErrorMessage = liveErrorMessage,
                    mediaProjectionManager = mediaProjectionManager,
                    screenCaptureLauncher = screenCaptureLauncher,
                    onRequestAudioPreviewWarning = { showHqWarningDialog = true },
                )
            }
        }
    }

    if (showHqWarningDialog) {
        AlertDialog(
            onDismissRequest = { showHqWarningDialog = false },
            title = {
                Text(
                    text = "Battery Usage",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = "Audio preview analysis decodes song previews on your device and uses more battery.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        OverlayPreferences.setVisualizerMode(context, OverlayPreferences.VisualizerMode.AUDIO_PREVIEW)
                        showHqWarningDialog = false
                    },
                ) {
                    Text("Enable")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showHqWarningDialog = false
                    },
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.musicSettingsItems(
    section: MusicSettingsSection,
    context: Context,
    songChangeAlertMode: ca.saboor.larpdot.notification.AutoAlertMode,
    pulseEntireIslandEnabled: Boolean,
    musicPauseTimeoutSeconds: Int,
    musicQuickSeekSeconds: Int,
    musicSecondaryBubbleSwipeControl: Boolean,
    musicAlwaysShowSecondaryInfo: Boolean,
    musicCollapseRightWing: Boolean,
    pulseAmount: Float,
) {
    when (section) {
        MusicSettingsSection.LAYOUT -> Unit
        MusicSettingsSection.BEHAVIOUR -> {
            motionItem(key = "overview") {
                SectionHeader(title = "Behaviour")
                LarpCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "On Song Change",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            LarpConnectedButtons(
                                options = ca.saboor.larpdot.notification.AutoAlertMode.entries.map { option ->
                                    LarpButtonOption(
                                        label = option.label,
                                        checked = songChangeAlertMode == option,
                                        onCheckedChange = {
                                            OverlayPreferences.setSongChangeAlertMode(context, option)
                                        },
                                    )
                                },
                            )
                        }

                        LarpDivider()

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Pause Timeout",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val timeoutOptions = listOf(
                                5 to "5s",
                                15 to "15s",
                                30 to "30s",
                                60 to "1m",
                                0 to "Always",
                            )
                            LarpConnectedButtons(
                                options = timeoutOptions.map { (seconds, label) ->
                                    LarpButtonOption(
                                        checked = musicPauseTimeoutSeconds == seconds,
                                        label = label,
                                        onCheckedChange = {
                                            OverlayPreferences.setMusicPauseTimeoutSeconds(context, seconds)
                                        },
                                    )
                                },
                            )
                        }

                        LarpDivider()

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Quick Seek Step",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Hold Previous or Next to seek",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val quickSeekOptions = listOf(
                                5 to "5s",
                                10 to "10s",
                                15 to "15s",
                                30 to "30s",
                            )
                            LarpConnectedButtons(
                                options = quickSeekOptions.map { (seconds, label) ->
                                    LarpButtonOption(
                                        checked = musicQuickSeekSeconds == seconds,
                                        label = label,
                                        onCheckedChange = {
                                            OverlayPreferences.setMusicQuickSeekSeconds(context, seconds)
                                        },
                                    )
                                },
                            )
                        }

                        LarpDivider()

                        LarpSwitchRow(
                            title = "Pulse Island",
                            subtitle = "Pulse the minimized music island on the beat",
                            icon = LarpIcons.Vibration,
                            checked = pulseEntireIslandEnabled,
                            onCheckedChange = {
                                OverlayPreferences.setPulseEntireIslandEnabled(context, it)
                            },
                        )

                        LarpSliderRow(
                            title = "Pulse Amount",
                            valueLabel = "%.2fx".format(pulseAmount),
                            value = pulseAmount,
                            valueRange = 0.25f..3.0f,
                            steps = 10,
                            onValueChange = { OverlayPreferences.setPulseAmount(context, it) },
                        )

                        LarpDivider()

                        LarpSwitchRow(
                            title = "Secondary Bubble Track Swipe",
                            subtitle = "Swipe left or right on the Music secondary bubble to skip tracks instead of toggling right-side info",
                            icon = LarpIcons.SkipNext,
                            checked = musicSecondaryBubbleSwipeControl,
                            onCheckedChange = {
                                OverlayPreferences.setMusicSecondaryBubbleSwipeControlEnabled(context, it)
                            },
                        )

                        LarpDivider()

                        LarpSwitchRow(
                            title = "Always Show Secondary Info",
                            subtitle = "Keep right-side info visible when Music is in a secondary dot",
                            icon = LarpIcons.Info,
                            checked = musicAlwaysShowSecondaryInfo,
                            onCheckedChange = {
                                OverlayPreferences.setMusicAlwaysShowSecondaryInfoEnabled(context, it)
                            },
                        )

                        LarpDivider()

                        LarpSwitchRow(
                            title = "Collapse Right Wing for Bubbles",
                            subtitle = "Hide right-side content when secondary bubbles are shown to give them more space",
                            icon = LarpIcons.BubbleChart,
                            checked = musicCollapseRightWing,
                            onCheckedChange = {
                                OverlayPreferences.setMusicCollapseRightWingEnabled(context, it)
                            },
                        )
                    }
                }
            }
        }
    }
}
