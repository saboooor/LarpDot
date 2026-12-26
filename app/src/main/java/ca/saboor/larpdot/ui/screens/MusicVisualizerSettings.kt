@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.ui.overlay.formatTime
import ca.saboor.larpdot.ui.overlay.forMusicElement
import ca.saboor.larpdot.ui.overlay.musicArtworkColors
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ShizukuCompat
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSliderRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.visualizer.AudioPreviewExtractor
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.ExtractionState
import ca.saboor.larpdot.visualizer.LiveAudioVisualizer
import ca.saboor.larpdot.visualizer.LiveTrackVisualizer
import ca.saboor.larpdot.visualizer.PreviewAudioPlayer
import ca.saboor.larpdot.visualizer.shouldTryBpm
import ca.saboor.larpdot.visualizer.visualizerSource
import kotlin.math.roundToInt

@Composable
internal fun VisualizerSettingsContent(context: Context) {
    val waveformBandCount by OverlayPreferences.waveformBandCountFlow.collectAsState()
    val waveformBarWidth by OverlayPreferences.waveformBarWidthFlow.collectAsState()
    val waveformBarSpacing by OverlayPreferences.waveformBarSpacingFlow.collectAsState()
    val previewEnabled by OverlayPreferences.visualizerPreviewFallbackFlow.collectAsState()
    val bpmEnabled by OverlayPreferences.visualizerBpmFallbackFlow.collectAsState()
    val extraction by AudioPreviewExtractor.extractionState.collectAsState()
    val bpm by BpmDetector.currentBpm.collectAsState()
    val colorMode by OverlayPreferences.visualizerColorModeFlow.collectAsState()
    val captureStatus by LiveAudioVisualizer.status.collectAsState()
    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        LiveAudioVisualizer.retryCapture()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (captureStatus == LiveAudioVisualizer.Status.AUDIO_PERMISSION &&
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) LiveAudioVisualizer.retryCapture()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MusicColorOptions("Visualizer color", colorMode) { OverlayPreferences.setVisualizerColorMode(context, it) }

        LarpSliderRow(
            title = "Waveform Bands",
            valueLabel = if (waveformBandCount == 0) "Off" else "$waveformBandCount",
            value = waveformBandCount.toFloat(),
            valueRange = 0f..30f,
            steps = 29,
            onValueChange = { OverlayPreferences.setWaveformBandCount(context, it.roundToInt()) },
        )

        LarpSliderRow(
            title = "Bar Width",
            valueLabel = "${"%.1f".format(waveformBarWidth)} dp",
            value = waveformBarWidth,
            valueRange = 0.5f..6f,
            onValueChange = { OverlayPreferences.setWaveformBarWidth(context, (it * 10f).roundToInt() / 10f) },
        )

        LarpSliderRow(
            title = "Bar Spacing",
            valueLabel = "${"%.1f".format(waveformBarSpacing)} dp",
            value = waveformBarSpacing,
            valueRange = 0f..8f,
            onValueChange = { OverlayPreferences.setWaveformBarSpacing(context, (it * 10f).roundToInt() / 10f) },
        )

        LarpDivider()

        Text("Automatic source", style = MaterialTheme.typography.titleMedium)
        Text(
            "Phone Audio tries Android first, then Shizuku. If neither works, the visualizer uses the first available fallback.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DeviceAudioCaptureCard(
            status = captureStatus,
            waveformBandCount = waveformBandCount,
            colorMode = colorMode,
            onRequestAudioPermission = { audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        )
        if (waveformBandCount > 0 && captureStatus.useFallbacks) {
            val source = visualizerSource(captureStatus, previewEnabled, extraction, bpmEnabled, bpm)
            Text("Using ${source.label}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }

        LarpSwitchRow(
            title = "Preview",
            subtitle = "Analyze a short clip from Deezer or iTunes. Uses data and extra battery.",
            icon = LarpIcons.MusicNote,
            checked = previewEnabled,
            onCheckedChange = {
                if (!it) PreviewAudioPlayer.stop()
                OverlayPreferences.setVisualizerPreviewFallbackEnabled(context, it)
            },
        )
        AnimatedVisibility(visible = previewEnabled, enter = LarpMotion.reveal, exit = LarpMotion.conceal) {
            AudioPreviewStatusCard(context, extraction)
        }
        LarpSwitchRow(
            title = "BPM",
            subtitle = "Use the song’s tempo if Preview is off or unavailable.",
            icon = LarpIcons.Speed,
            checked = bpmEnabled,
            onCheckedChange = { OverlayPreferences.setVisualizerBpmFallbackEnabled(context, it) },
        )
        AnimatedVisibility(
            visible = shouldTryBpm(captureStatus, previewEnabled, extraction, bpmEnabled),
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            BpmVisualizerStatusCard(bpm)
        }
        Text(
            "Simulated bars are used when no other source is available.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VisualizerInfoCard(
    verticalSpacing: androidx.compose.ui.unit.Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content,
        )
    }
}

@Composable
private fun BpmVisualizerStatusCard(currentBpm: Float?) {
    val isBpmResolved by BpmDetector.isResolved.collectAsState()
    val isBpmDetecting by BpmDetector.isDetecting.collectAsState()
    val detectedBpmTrack by BpmDetector.detectedTrack.collectAsState()
    VisualizerInfoCard(verticalSpacing = 8.dp) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = LarpIcons.Speed,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBpmResolved && currentBpm != null) {
                        "${currentBpm.toInt()} BPM"
                    } else {
                        "No BPM detected"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = when {
                        isBpmDetecting -> "Detecting tempo…"
                        isBpmResolved && currentBpm != null -> detectedBpmTrack ?: "Current track"
                        else -> "Play a song to detect tempo"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isBpmDetecting) {
                LoadingIndicator(modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun DeviceAudioCaptureCard(
    status: LiveAudioVisualizer.Status,
    waveformBandCount: Int,
    colorMode: OverlayPreferences.MusicColorMode,
    onRequestAudioPermission: () -> Unit,
) {
    val isCapturing = status.capturing
    VisualizerInfoCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = LarpIcons.GraphicEq,
                contentDescription = null,
                tint = if (isCapturing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("Phone Audio", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = if (waveformBandCount == 0) "Turn on waveform bands to visualize audio" else status.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isCapturing) {
                val media by MediaPlaybackState.currentTrack.collectAsState()
                val colors = musicArtworkColors(media).forMusicElement(colorMode)
                LiveTrackVisualizer(
                    amplitudesProvider = { LiveAudioVisualizer.liveAmplitudes.value },
                    isPlaying = true,
                    accentColor = colors.primary,
                    secondaryColor = colors.secondary,
                    modifier = Modifier.size(width = 44.dp, height = 24.dp),
                    barCount = waveformBandCount,
                )
            }
        }

        val action: Pair<String, () -> Unit>? = when (status) {
            LiveAudioVisualizer.Status.AUDIO_PERMISSION -> "Allow audio access" to onRequestAudioPermission
            LiveAudioVisualizer.Status.SHIZUKU_PERMISSION -> "Allow Shizuku" to ShizukuCompat::requestPermission
            LiveAudioVisualizer.Status.SHIZUKU_STOPPED, LiveAudioVisualizer.Status.UNAVAILABLE ->
                "Retry" to LiveAudioVisualizer::retryCapture
            else -> null
        }
        if (action != null) {
            Button(shapes = ButtonDefaults.shapes(), onClick = action.second, modifier = Modifier.fillMaxWidth()) {
                Text(action.first)
            }
        }
    }
}

@Composable
private fun AudioPreviewStatusCard(context: Context, extractionState: ExtractionState) {
    val previewSource by OverlayPreferences.previewAudioSourceFlow.collectAsState()
    val isPreviewPlaying by PreviewAudioPlayer.isPlaying.collectAsState()
    VisualizerInfoCard(verticalSpacing = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Preview Source",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            LarpConnectedButtons(
                options = OverlayPreferences.PreviewAudioSource.entries.map { source ->
                    LarpButtonOption(
                        checked = previewSource == source,
                        label = source.title,
                        onCheckedChange = {
                            OverlayPreferences.setPreviewAudioSource(context, source)
                            PreviewAudioPlayer.stop()
                        },
                    )
                },
            )
        }

        if (extractionState !is ExtractionState.Idle) LarpDivider()
        when (extractionState) {
            is ExtractionState.Idle -> Unit
            is ExtractionState.Processing -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LoadingIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text(
                            text = extractionState.trackTitle,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Analyzing audio…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            is ExtractionState.Success -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = LarpIcons.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = extractionState.trackTitle,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = extractionState.sourceName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                val audioSource = extractionState.audioFilePath ?: extractionState.previewUrl
                if (audioSource != null) {
                    LarpDivider()
                    AudioPreviewPlaybackBar(
                        context = context,
                        audioSource = audioSource,
                        isPreviewPlaying = isPreviewPlaying,
                    )
                }
            }
            is ExtractionState.Failed -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = LarpIcons.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = extractionState.trackTitle,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = extractionState.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioPreviewPlaybackBar(
    context: Context,
    audioSource: String,
    isPreviewPlaying: Boolean,
) {
    // A route change can bring Phone Audio back while a sample is playing.
    DisposableEffect(audioSource) {
        onDispose { PreviewAudioPlayer.stop() }
    }
    val previewPositionMs by PreviewAudioPlayer.currentPositionMs.collectAsState()
    val previewDurationMs by PreviewAudioPlayer.durationMs.collectAsState()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            FilledTonalIconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = { PreviewAudioPlayer.togglePlayback(context, audioSource) },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = if (isPreviewPlaying) LarpIcons.Pause else LarpIcons.PlayArrow,
                    contentDescription = if (isPreviewPlaying) "Pause Preview" else "Play Preview",
                    modifier = Modifier.size(20.dp),
                )
            }
            Column {
                Text(
                    text = "Audio Preview",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "${formatTime(previewPositionMs)} / ${formatTime(previewDurationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = LarpIcons.VolumeUp,
            contentDescription = null,
            tint = if (isPreviewPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp),
        )
    }

    LinearWavyProgressIndicator(
        progress = {
            if (previewDurationMs > 0) (previewPositionMs.toFloat() / previewDurationMs).coerceIn(0f, 1f) else 0f
        },
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
    )
}
