package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.visualizer.AudioPreviewExtractor
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.BpmVisualizer
import ca.saboor.larpdot.visualizer.ExtractionState
import ca.saboor.larpdot.visualizer.LiveAudioVisualizer
import ca.saboor.larpdot.visualizer.LiveTrackVisualizer
import ca.saboor.larpdot.visualizer.PreviewAudioPlayer
import ca.saboor.larpdot.visualizer.TrackVisualizer
import ca.saboor.larpdot.visualizer.VisualizerSource
import ca.saboor.larpdot.visualizer.WaveformCanvas
import ca.saboor.larpdot.visualizer.shouldTryBpm
import ca.saboor.larpdot.visualizer.visualizerSource
import ca.saboor.larpdot.visualizer.rememberVsyncClock

@Composable
internal fun FittedEqualizerWaveform(
    mediaInfo: MediaTrackInfo,
    maxHeightDp: Float,
    barCount: Int,
    barWidth: Float,
    barSpacing: Float,
    visualizerAnchor: IslandElementAnchor?,
    modifier: Modifier = Modifier,
    minHeight: Dp = 2.8.dp,
    barCornerRadius: Dp = Dp.Infinity,
    contentAlignment: Alignment = Alignment.Center,
) {
    val naturalWidth = compactVisualizerWidthDp(true, barCount, barWidth, barSpacing)
    BoxWithConstraints(modifier, contentAlignment = contentAlignment) {
        if (naturalWidth <= 0f || maxWidth <= 0.dp) return@BoxWithConstraints
        val fit = (maxWidth.value / naturalWidth).coerceAtMost(1f)
        val renderedBarWidth = (barWidth * fit).dp
        EqualizerWaveform(
            mediaInfo = mediaInfo,
            maxHeightDp = maxHeightDp,
            barCount = barCount,
            barWidth = renderedBarWidth,
            barSpacing = (barSpacing * fit).dp,
            minHeight = minHeight,
            barCornerRadius = minOf(barCornerRadius, renderedBarWidth / 2f),
            visualizerAnchor = visualizerAnchor,
        )
    }
}

/** Uses the same automatic audio source for compact, expanded and editor waveforms. */
@Composable
internal fun EqualizerWaveform(
    mediaInfo: MediaTrackInfo,
    maxHeightDp: Float,
    modifier: Modifier = Modifier,
    barCount: Int = OverlayPreferences.DEFAULT_WAVEFORM_BAND_COUNT,
    barWidth: Dp = 2.2.dp,
    barSpacing: Dp = 2.dp,
    minHeight: Dp = 2.8.dp,
    barCornerRadius: Dp = barWidth / 2f,
    visualizerAnchor: IslandElementAnchor? = null,
) {
    if (barCount <= 0) return

    val colorMode by OverlayPreferences.visualizerColorModeFlow.collectAsState()
    val colors = musicArtworkColors(mediaInfo).forMusicElement(colorMode)
    val totalWidth = barWidth * barCount + barSpacing * (barCount - 1)
    val maxHeight = maxHeightDp.dp
    val waveformModifier = modifier.width(totalWidth).height(maxHeight).morphingElement(visualizerAnchor)

    if (isAmbientListAtRest) {
        // Keep the resting bars without subscribing to audio sources or creating a clock per bar.
        val width = with(LocalDensity.current) { totalWidth.toPx() }
        WaveformCanvas(waveformModifier, colors.primary, colors.secondary, width) { gradient ->
            val bar = Size(barWidth.toPx(), minHeight.toPx())
            val step = bar.width + barSpacing.toPx()
            val top = (size.height - bar.height) / 2f
            val left = (size.width - width) / 2f
            repeat(barCount) { index ->
                drawRoundRect(
                    brush = gradient, alpha = 0.5f, topLeft = Offset(left + index * step, top),
                    size = bar, cornerRadius = CornerRadius(barCornerRadius.toPx()),
                )
            }
        }
        return
    }

    val gradientStart by animateColorAsState(colors.primary, LarpMotion.fade(260), label = "waveform_start")
    val gradientEnd by animateColorAsState(colors.secondary, LarpMotion.fade(260), label = "waveform_end")
    // Observe source changes only. Live frequency samples are read in the draw phase.
    val capture by LiveAudioVisualizer.status.collectAsState()
    val previewEnabled by OverlayPreferences.visualizerPreviewFallbackFlow.collectAsState()
    val bpmEnabled by OverlayPreferences.visualizerBpmFallbackFlow.collectAsState()
    val preview = if (previewEnabled && capture.useFallbacks) {
        AudioPreviewExtractor.extractionState.collectAsState().value
    } else ExtractionState.Idle
    val bpm = if (shouldTryBpm(capture, previewEnabled, preview, bpmEnabled)) {
        BpmDetector.currentBpm.collectAsState().value
    } else null
    val source = visualizerSource(capture, previewEnabled, preview, bpmEnabled, bpm)
    val isPreviewPlaying = source == VisualizerSource.PREVIEW && PreviewAudioPlayer.isPlaying.collectAsState().value

    val effectiveIsPlaying = !ca.saboor.larpdot.ui.theme.LocalIslandStill.current && !LocalIslandReducedMotion.current && (isPreviewPlaying || mediaInfo.isPlaying)
    val positionMsProvider: () -> Long = {
        if (isPreviewPlaying) PreviewAudioPlayer.currentPositionMs.value
        else if (mediaInfo.hasMedia) MediaPlaybackState.positionMs.value
        else mediaInfo.positionMs
    }

    if (source == VisualizerSource.PHONE_AUDIO) {
        LiveTrackVisualizer(
            amplitudesProvider = { LiveAudioVisualizer.liveAmplitudes.value },
            isPlaying = effectiveIsPlaying,
            accentColor = gradientStart,
            secondaryColor = gradientEnd,
            modifier = waveformModifier,
            barCount = barCount,
            barWidth = barWidth,
            barSpacing = barSpacing,
            maxHeight = maxHeight,
            minHeight = minHeight,
        )
        return
    }

    if (source == VisualizerSource.PREVIEW && preview is ExtractionState.Success) {
        TrackVisualizer(
            amplitudes = preview.amplitudes,
            fps = preview.fps,
            positionMsProvider = positionMsProvider,
            isPlaying = effectiveIsPlaying,
            accentColor = gradientStart,
            secondaryColor = gradientEnd,
            modifier = waveformModifier,
            barCount = barCount,
            barWidth = barWidth,
            barSpacing = barSpacing,
            maxHeight = maxHeight,
            minHeight = minHeight,
        )
        return
    }

    if (source == VisualizerSource.BPM) {
        BpmVisualizer(
            bpm = bpm,
            positionMsProvider = positionMsProvider,
            isPlaying = effectiveIsPlaying,
            accentColor = gradientStart,
            secondaryColor = gradientEnd,
            modifier = waveformModifier,
            barCount = barCount,
            barWidth = barWidth,
            barSpacing = barSpacing,
            maxHeight = maxHeight,
            minHeight = minHeight,
        )
        return
    }
    // Both ends of a morph use the same frame timestamp. When paused the
    // clock holds its last sample while each bar settles to its resting height.
    val clock = rememberVsyncClock(effectiveIsPlaying)

    // Soft opacity transition: vibrant full color during playback, gently subdued when paused.
    // Kept as State<Float> and read strictly inside WaveformCanvas draw phase to avoid per-frame recompositions.
    val playAlphaState = animateFloatAsState(
        targetValue = if (effectiveIsPlaying) 1.0f else 0.50f,
        animationSpec = LarpMotion.timing(durationMillis = 350, easing = FastOutSlowInEasing),
        label = "eq_alpha",
    )

    val normalizedBarCount = barCount.coerceAtLeast(0)
    val restingFraction = (minHeight.value / maxHeightDp).coerceIn(0.10f, 0.35f)
    val periods = remember(normalizedBarCount) {
        LongArray(normalizedBarCount) { index ->
            LarpMotion.timing<Float>(540 + ((index * 137) % 460)).durationMillis * 1_000_000L
        }
    }
    val playProgressStates = (0 until normalizedBarCount).map { index ->
        val normalizedIndex = index.toFloat() / normalizedBarCount.coerceAtLeast(2).toFloat()
        animateFloatAsState(
            targetValue = if (effectiveIsPlaying) 1f else 0f,
            animationSpec = if (effectiveIsPlaying) {
                LarpMotion.quickSpring(
                    dampingRatio = 0.58f + (normalizedIndex * 0.12f),
                    stiffness = Spring.StiffnessMediumLow,
                )
            } else {
                LarpMotion.quickSpring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                )
            },
            label = "play_$index",
        )
    }

    val widthPx = with(LocalDensity.current) { totalWidth.toPx() }
    WaveformCanvas(waveformModifier, gradientStart, gradientEnd, widthPx) { gradient ->
        val barWidthPx = barWidth.toPx()
        val stepPx = barWidthPx + barSpacing.toPx()
        val left = (size.width - widthPx) / 2f
        val playAlpha = playAlphaState.value
        val cornerRadiusPx = barCornerRadius.toPx()
        val frame = clock.value
        for (index in 0 until normalizedBarCount) {
            val period = periods[index]
            val phase = (frame % (2 * period)).toFloat() / period
            val t = FastOutSlowInEasing.transform(if (phase > 1f) 2f - phase else phase)
            val low = (0.18f + (index * 0.037f % 0.18f)).coerceIn(0.18f, 0.35f)
            val high = (0.56f + ((index * 0.173f) % 0.44f)).coerceIn(0.56f, 1f)
            val animatedFraction = low + (high - low) * t
            val playProgress = playProgressStates[index].value.coerceAtLeast(0f)
            val fraction = restingFraction + (animatedFraction - restingFraction) * playProgress
            val heightPx = (maxHeightDp * fraction).dp.coerceAtLeast(minHeight).toPx()
            drawRoundRect(
                brush = gradient,
                alpha = playAlpha,
                topLeft = Offset(left + index * stepPx, (size.height - heightPx) / 2f),
                size = Size(barWidthPx, heightPx),
                cornerRadius = CornerRadius(cornerRadiusPx),
            )
        }
    }
}
