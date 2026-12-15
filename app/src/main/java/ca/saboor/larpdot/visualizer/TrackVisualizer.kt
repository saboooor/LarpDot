package ca.saboor.larpdot.visualizer

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * High-performance hardware-vsync multi-band audio visualizer.
 * Reads live position inside DrawScope so callers do not recompose on every playback tick.
 */
@Composable
fun TrackVisualizer(
    amplitudes: FloatArray,
    positionMsProvider: () -> Long,
    isPlaying: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    fps: Int = 60,
    barCount: Int = 5,
    barWidth: Dp = 2.4.dp,
    barSpacing: Dp = 2.dp,
    maxHeight: Dp = 15.dp,
    minHeight: Dp = 2.8.dp,
    secondaryColor: Color = accentColor,
) {
    val metrics = rememberVisualizerBarMetrics(barCount, barWidth, barSpacing, maxHeight, minHeight)
    val latestPositionProvider by rememberUpdatedState(positionMsProvider)
    val playback = rememberVisualizerPlaybackStates(isPlaying, labelPrefix = "tv")
    val vsyncClock = rememberVsyncClock(isPlaying)

    // [0] = lastReportedPos, [1] = lastReportedTime; updated strictly inside DrawScope.
    val anchorPosAndTime = remember(isPlaying, amplitudes) { longArrayOf(-1L, 0L) }
    val frameAmps = remember(barCount.coerceAtLeast(1)) { FloatArray(barCount.coerceAtLeast(1)) }
    val bandsInArray = remember(amplitudes, barCount) {
        if (barCount > 0 && amplitudes.isNotEmpty() && amplitudes.size % barCount == 0) {
            barCount
        } else {
            (3..32).firstOrNull { amplitudes.size % it == 0 } ?: 5
        }
    }
    val totalFrames = remember(amplitudes, bandsInArray) { amplitudes.size / bandsInArray }

    WaveformCanvas(modifier, accentColor, secondaryColor, metrics.totalWidthPx) { gradient ->
        vsyncClock.value
        val playProgress = playback.playProgress.value
        val playAlpha = playback.playAlpha.value

        if (totalFrames <= 0) {
            drawRestingBars(metrics, gradient, playAlpha)
            return@WaveformCanvas
        }

        // Exact playback time interpolated from hardware clock
        val now = SystemClock.elapsedRealtime()
        val livePos = latestPositionProvider()
        if (anchorPosAndTime[0] != livePos) {
            anchorPosAndTime[0] = livePos
            anchorPosAndTime[1] = now
        }
        val elapsed = if (isPlaying) (now - anchorPosAndTime[1]).coerceIn(0L, 1000L) else 0L
        val exactMs = (anchorPosAndTime[0] + elapsed).coerceAtLeast(0L)

        // Deterministic frame calculation
        val exactFrame = (exactMs.toFloat() / 1000f) * fps.toFloat()
        val baseIndex = exactFrame.toInt()
        val frameFraction = (exactFrame - baseIndex).coerceIn(0f, 1f)

        val f0 = ((baseIndex % totalFrames) + totalFrames) % totalFrames
        val f1 = (f0 + 1) % totalFrames

        // Step 1: Extract all frequency bands for this frame and compute the frame mean
        var frameSum = 0f
        for (i in 0 until barCount) {
            val targetBand = if (bandsInArray == barCount) {
                i
            } else {
                ((i.toFloat() / barCount.coerceAtLeast(1)) * bandsInArray).toInt().coerceIn(0, bandsInArray - 1)
            }
            val raw0 = amplitudes.getOrElse((f0 * bandsInArray) + targetBand) { 0.05f }
            val raw1 = amplitudes.getOrElse((f1 * bandsInArray) + targetBand) { 0.05f }
            val amp = (raw0 + (raw1 - raw0) * frameFraction).coerceIn(0.0f, 1.0f)
            frameAmps[i] = amp
            frameSum += amp
        }
        val frameMean = frameSum / barCount.coerceAtLeast(1)

        // Step 2: Render each bar with spectral contrast and per-band ballistics
        drawAnimatedBars(metrics, gradient, playAlpha, playProgress) { i, _ ->
            val amp = frameAmps[i]
            (amp + (amp - frameMean) * 1.10f).coerceIn(0.04f, 1.0f)
        }
    }
}

/**
 * Lambda-backed live visualizer that polls live device audio amplitudes inside DrawScope
 * on hardware vsync without triggering per-frame recompositions.
 */
@Composable
fun LiveTrackVisualizer(
    amplitudesProvider: () -> FloatArray?,
    isPlaying: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    barCount: Int = 5,
    barWidth: Dp = 2.4.dp,
    barSpacing: Dp = 2.dp,
    maxHeight: Dp = 15.dp,
    minHeight: Dp = 2.8.dp,
    secondaryColor: Color = accentColor,
) {
    val metrics = rememberVisualizerBarMetrics(barCount, barWidth, barSpacing, maxHeight, minHeight)
    val latestAmplitudesProvider by rememberUpdatedState(amplitudesProvider)
    val playback = rememberVisualizerPlaybackStates(isPlaying, labelPrefix = "live")
    val vsyncClock = rememberVsyncClock(isPlaying)

    WaveformCanvas(modifier, accentColor, secondaryColor, metrics.totalWidthPx) { gradient ->
        vsyncClock.value
        val playProgress = playback.playProgress.value
        val playAlpha = playback.playAlpha.value

        val live = if (isPlaying) latestAmplitudesProvider() else null
        if (live == null || live.isEmpty()) {
            // A missing sample or pause should decay from the last drawn heights.
            if (playProgress > 0f) drawAnimatedBars(metrics, gradient, playAlpha, playProgress) { _, _ -> 0f }
            else drawRestingBars(metrics, gradient, playAlpha)
            return@WaveformCanvas
        }

        var frameSum = 0f
        for (i in 0 until barCount) {
            frameSum += live.getOrElse(i) { 0.05f }
        }
        val frameMean = frameSum / barCount.coerceAtLeast(1)

        drawAnimatedBars(metrics, gradient, playAlpha, playProgress) { i, _ ->
            val rawAmp = live.getOrElse(i) { 0.05f }
            (rawAmp + (rawAmp - frameMean) * 1.10f).coerceIn(0.04f, 1.0f)
        }
    }
}

