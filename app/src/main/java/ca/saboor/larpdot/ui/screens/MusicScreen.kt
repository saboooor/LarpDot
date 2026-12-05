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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.service.AudioCaptureService
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.IslandPreview
import ca.saboor.larpdot.ui.components.IslandPreviewType
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSliderRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.LocalAppTour
import ca.saboor.larpdot.ui.components.MusicPreviewElement
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.components.appTourTarget
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.motionItem
import ca.saboor.larpdot.visualizer.AudioPreviewExtractor
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.PreviewAudioPlayer

private enum class MusicSettingsSection(val label: String) {
    PREVIEW("Tap to Edit"), WIDTH("Width"), BEHAVIOUR("Behaviour"),
}

private val MUSIC_PAUSE_TIMEOUT_OPTIONS = listOf(
    5 to "5s",
    15 to "15s",
    30 to "30s",
    60 to "1m",
    0 to "Always",
)

private val MUSIC_QUICK_SEEK_OPTIONS = listOf(
    5 to "5s",
    10 to "10s",
    15 to "15s",
    30 to "30s",
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicScreen(
    cutoutInfo: CutoutInfo,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var settingsSection by rememberSaveable { mutableStateOf(MusicSettingsSection.PREVIEW) }
    var showHqWarningDialog by remember { mutableStateOf(false) }
    var selectedPreviewElement by remember { mutableStateOf<MusicPreviewElement?>(null) }

    val mediaProjectionManager = remember(context) {
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            OverlayPreferences.setVisualizerMode(context, OverlayPreferences.VisualizerMode.DEVICE_AUDIO)
            PreviewAudioPlayer.stop()
            AudioCaptureService.start(
                context,
                result.resultCode,
                result.data!!,
                OverlayPreferences.waveformBandCountFlow.value,
            )
        }
    }

    DisposableEffect(Unit) {
        AudioPreviewExtractor.setDemoPreviewVisible(true)
        onDispose {
            AudioPreviewExtractor.setDemoPreviewVisible(false)
            PreviewAudioPlayer.stop()
        }
    }

    // Keep BPM sync isolated so track changes don't recompose the entire screen.
    MusicBpmSyncEffect()

    LaunchedEffect(Unit) {
        OverlayPreferences.initializeMusicSettings(context)
    }

    val scrollState = rememberLazyListState()
    val tour = LocalAppTour.current
    LaunchedEffect(tour?.step) {
        when (tour?.step) {
            AppTourStep.MUSIC_WIDTH -> {
                settingsSection = MusicSettingsSection.WIDTH
                scrollState.requestScrollToItem(0)
            }
            AppTourStep.MUSIC_WING_PREVIEW, AppTourStep.MUSIC_TRACK_PREVIEW, AppTourStep.MUSIC_PLAYBACK_PREVIEW -> {
                settingsSection = MusicSettingsSection.PREVIEW
                scrollState.requestScrollToItem(1)
            }
            else -> Unit
        }
    }
    ScrollToInspectorEffect(
        scrollState = scrollState,
        selectedKey = selectedPreviewElement,
        inspectorItemKey = selectedPreviewElement?.let { "preview_inspector_${it.name}" },
    )

    LazyColumn(
        state = scrollState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings_sections") {
            LarpConnectedButtons(
                options = MusicSettingsSection.entries.map { section ->
                    val icon = when (section) {
                        MusicSettingsSection.PREVIEW -> LarpIcons.MusicNote
                        MusicSettingsSection.WIDTH -> LarpIcons.Fullscreen
                        MusicSettingsSection.BEHAVIOUR -> LarpIcons.Tune
                    }
                    LarpButtonOption(section.label, checked = settingsSection == section, icon = icon) {
                        settingsSection = section
                    }
                },
            )
        }
        when (settingsSection) {
            MusicSettingsSection.PREVIEW -> Unit
            MusicSettingsSection.WIDTH -> item(key = "player_width") {
                val width by OverlayPreferences.expandedPlayerWidthFlow.collectAsState()
                Column(Modifier.appTourTarget(AppTourStep.MUSIC_WIDTH)) {
                    MusicOptionRow(
                        title = "Expanded island width",
                        options = OverlayPreferences.ExpandedPlayerWidth.entries,
                        selected = width,
                        label = { it.label },
                        icon = { if (it == OverlayPreferences.ExpandedPlayerWidth.COMPACT) LarpIcons.PhotoSizeSelectSmall else LarpIcons.Fullscreen },
                        onSelected = {
                            OverlayPreferences.setExpandedPlayerWidth(context, it)
                            tour?.activate(AppTourStep.MUSIC_WIDTH)
                        },
                    )
                }
            }
            MusicSettingsSection.BEHAVIOUR -> motionItem(key = "overview") {
                MusicBehaviourCard()
            }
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
                    if (followingTour) tour.activate(target)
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
                    onClick = { showHqWarningDialog = false },
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun MusicBpmSyncEffect() {
    val nowPlaying by MediaPlaybackState.currentTrack.collectAsState()
    val visualizerMode by OverlayPreferences.visualizerModeFlow.collectAsState()
    val minimizedBpmPulseEnabled by OverlayPreferences.minimizedBpmPulseEnabledFlow.collectAsState()
    val expandedBpmPulseEnabled by OverlayPreferences.expandedBpmPulseEnabledFlow.collectAsState()
    val pulseEntireIslandEnabled by OverlayPreferences.pulseEntireIslandEnabledFlow.collectAsState()

    LaunchedEffect(
        nowPlaying.title,
        nowPlaying.artist,
        visualizerMode,
        minimizedBpmPulseEnabled,
        expandedBpmPulseEnabled,
        pulseEntireIslandEnabled,
    ) {
        if (visualizerMode == OverlayPreferences.VisualizerMode.BPM ||
            minimizedBpmPulseEnabled ||
            expandedBpmPulseEnabled ||
            pulseEntireIslandEnabled
        ) {
            BpmDetector.syncTrack(nowPlaying.title, nowPlaying.artist)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MusicBehaviourCard() {
    val context = LocalContext.current
    val showInIsland by OverlayPreferences.showMusicIslandFlow.collectAsState()
    val songChangeAlertMode by OverlayPreferences.songChangeAlertModeFlow.collectAsState()
    val pulseEntireIslandEnabled by OverlayPreferences.pulseEntireIslandEnabledFlow.collectAsState()
    val musicPauseTimeoutSeconds by OverlayPreferences.musicPauseTimeoutSecondsFlow.collectAsState()
    val musicQuickSeekSeconds by OverlayPreferences.musicQuickSeekSecondsFlow.collectAsState()
    val musicSecondaryBubbleSwipeControl by OverlayPreferences.musicSecondaryBubbleSwipeControlFlow.collectAsState()
    val musicAlwaysShowSecondaryInfo by OverlayPreferences.musicAlwaysShowSecondaryInfoFlow.collectAsState()
    val musicCollapseRightWing by OverlayPreferences.musicCollapseRightWingFlow.collectAsState()
    val pulseAmount by OverlayPreferences.pulseAmountFlow.collectAsState()

    SectionHeader(title = "Behaviour")
    LarpCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LarpSwitchRow(
                title = "Show in Island",
                icon = LarpIcons.MusicNote,
                checked = showInIsland,
                onCheckedChange = { OverlayPreferences.setShowMusicIslandEnabled(context, it) },
            )

            LarpDivider()

            AutoAlertModeSelectorRow(
                title = "On Song Change",
                mode = songChangeAlertMode,
                onModeChange = { OverlayPreferences.setSongChangeAlertMode(context, it) },
                useMediumTitle = true,
            )

            LarpDivider()

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Pause Timeout",
                    style = MaterialTheme.typography.titleMedium,
                )
                LarpConnectedButtons(
                    options = MUSIC_PAUSE_TIMEOUT_OPTIONS.map { (seconds, label) ->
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
                LarpConnectedButtons(
                    options = MUSIC_QUICK_SEEK_OPTIONS.map { (seconds, label) ->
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

            SecondaryBubbleBehaviorSwitches(
                alwaysShowSecondaryInfo = musicAlwaysShowSecondaryInfo,
                collapseRightWing = musicCollapseRightWing,
                secondaryInfoSubtitle = "Keep right-side info visible when Music is in a secondary dot",
                onAlwaysShowSecondaryInfoChange = {
                    OverlayPreferences.setMusicAlwaysShowSecondaryInfoEnabled(context, it)
                },
                onCollapseRightWingChange = {
                    OverlayPreferences.setMusicCollapseRightWingEnabled(context, it)
                },
                showDividerBetween = true,
                titleCase = true,
            )
        }
    }
}
