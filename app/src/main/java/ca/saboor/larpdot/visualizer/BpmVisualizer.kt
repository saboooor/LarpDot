package ca.saboor.larpdot.visualizer

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

private val BpmChipShape = RoundedCornerShape(8.dp)

private fun interpolatedTrackTimeMs(
    anchorPosAndTime: LongArray,
    livePos: Long,
    now: Long,
    isPlaying: Boolean,
): Long {
    if (anchorPosAndTime[0] < 0L) {
        anchorPosAndTime[0] = livePos
        anchorPosAndTime[1] = now
    } else {
        val expectedAnchorMs = anchorPosAndTime[0] + if (isPlaying) (now - anchorPosAndTime[1]).coerceAtLeast(0L) else 0L
        if (abs(livePos - expectedAnchorMs) > 600L) {
            anchorPosAndTime[0] = livePos
            anchorPosAndTime[1] = now
        }
    }
    val elapsed = if (isPlaying) (now - anchorPosAndTime[1]).coerceAtLeast(0L) else 0L
    return (anchorPosAndTime[0] + elapsed).coerceAtLeast(0L)
}

/**
 * Lightweight, zero-battery BPM-synchronized visualizer.
 * Reads playback position inside the draw phase so callers do not recompose on every position tick.
 */
@Composable
fun BpmVisualizer(
    bpm: Float?,
    positionMsProvider: () -> Long,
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
    val latestPositionProvider by rememberUpdatedState(positionMsProvider)

    val isBpmActive = isPlaying && bpm != null && bpm > 0f
    val playback = rememberVisualizerPlaybackStates(isBpmActive, labelPrefix = "bpm")
    val vsyncClock = rememberVsyncClock(isBpmActive)

    // [0] = lastReportedPos, [1] = lastReportedTime; updated strictly inside DrawScope.
    val anchorPosAndTime = remember { longArrayOf(-1L, 0L) }
    val beatDurationMs = 60_000.0 / (bpm ?: 0f).toDouble().coerceIn(60.0, 240.0)

    WaveformCanvas(modifier, accentColor, secondaryColor, metrics.totalWidthPx) { gradient ->
        vsyncClock.value
        val playProgress = playback.playProgress.value
        val playAlpha = playback.playAlpha.value

        val exactMs = interpolatedTrackTimeMs(
            anchorPosAndTime = anchorPosAndTime,
            livePos = latestPositionProvider(),
            now = SystemClock.elapsedRealtime(),
            isPlaying = isPlaying,
        )
        val currentBeatExact = exactMs.toDouble() / beatDurationMs
        val beatIndex = currentBeatExact.toInt()
        val beatPhase = (currentBeatExact - beatIndex).coerceIn(0.0, 1.0)
        val measureBeat = ((beatIndex % 4) + 4) % 4

        // Acoustic musical drum envelopes:
        val kickAccent = if (measureBeat == 0 || measureBeat == 2) 1.0 else 0.20
        val kickEnv = kickAccent * exp(-6.5 * beatPhase)
        val snareAccent = if (measureBeat == 1 || measureBeat == 3) 1.0 else 0.18
        val snareEnv = snareAccent * exp(-5.0 * beatPhase)
        val hatPhase = (beatPhase * 2.0) % 1.0
        val hatEnv = exp(-9.0 * hatPhase)
        val melodySway = (sin((currentBeatExact / 4.0) * 2.0 * PI) * 0.15 + 0.15).coerceIn(0.0, 0.3)

        drawAnimatedBars(metrics, gradient, playAlpha, playProgress) { i, normalizedCol ->
            val rawTarget = if (barCount <= 7) {
                when (i) {
                    0 -> (kickEnv * 0.96 + 0.04).toFloat()
                    1 -> (kickEnv * 0.40 + melodySway * 0.80 + 0.05).toFloat()
                    2 -> (snareEnv * 0.96 + 0.04).toFloat()
                    3 -> (snareEnv * 0.35 + hatEnv * 0.55 + 0.05).toFloat()
                    4 -> (hatEnv * 0.94 + 0.06).toFloat()
                    5 -> (hatEnv * 0.70 + 0.05).toFloat()
                    else -> (hatEnv * 0.50 + 0.05).toFloat()
                }
            } else {
                when {
                    normalizedCol < 0.25f -> (kickEnv * (0.95 - normalizedCol * 1.5) + melodySway * 0.25 + 0.04).toFloat()
                    normalizedCol < 0.60f -> (snareEnv * 0.85 + melodySway * 0.45 + hatEnv * 0.25 + 0.05).toFloat()
                    else -> (hatEnv * (0.92 - (normalizedCol - 0.60) * 0.50) + 0.05).toFloat()
                }
            }
            rawTarget.coerceIn(0.0f, 1.0f)
        }
    }
}

/**
 * Remembers a real-time 0f..1f beat pulse state synchronized to the track's BPM.
 * Reads live position inside frame callbacks without recomposing the caller.
 */
@Composable
fun rememberBpmPulse(
    bpm: Float?,
    positionMsProvider: () -> Long,
    isPlaying: Boolean,
    enabled: Boolean = true,
): State<Float> {
    val reducedMotion = LocalIslandReducedMotion.current || LocalIslandStill.current
    val pulseState = remember { mutableFloatStateOf(0f) }
    val latestPositionProvider by rememberUpdatedState(positionMsProvider)

    LaunchedEffect(isPlaying, enabled, bpm, reducedMotion) {
        if (reducedMotion || !isPlaying || !enabled || bpm == null || bpm <= 0f) {
            pulseState.floatValue = 0f
            return@LaunchedEffect
        }
        val anchorPosAndTime = longArrayOf(latestPositionProvider(), SystemClock.elapsedRealtime())
        val beatDurationMs = 60_000.0 / bpm.toDouble().coerceIn(60.0, 240.0)

        while (isActive && isPlaying && enabled) {
            withFrameNanos {
                val exactMs = interpolatedTrackTimeMs(
                    anchorPosAndTime = anchorPosAndTime,
                    livePos = latestPositionProvider(),
                    now = SystemClock.elapsedRealtime(),
                    isPlaying = true,
                )
                val currentBeatExact = exactMs.toDouble() / beatDurationMs
                val beatIndex = currentBeatExact.toInt()
                val beatPhase = (currentBeatExact - beatIndex).coerceIn(0.0, 1.0)
                val measureBeat = ((beatIndex % 4) + 4) % 4

                // Downbeats get full punch, other beats keep a solid musical pulse
                val beatAccent = when (measureBeat) {
                    0 -> 1.0
                    2 -> 0.92
                    else -> 0.84
                }
                pulseState.floatValue = (beatAccent * exp(-5.0 * beatPhase)).toFloat().coerceIn(0f, 1f)
            }
        }
        pulseState.floatValue = 0f
    }

    return pulseState
}

/**
 * Compact BPM Pill badge for display in expanded music player cards.
 */
@Composable
fun BpmChip(
    bpm: Float?,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.White.copy(alpha = 0.16f),
    contentColor: Color = Color.White.copy(alpha = 0.95f),
    showBackground: Boolean = true,
) {
    if (bpm == null || bpm <= 0f) return

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .then(
                if (showBackground) {
                    Modifier.background(containerColor, BpmChipShape).padding(horizontal = 7.dp, vertical = 3.dp)
                } else {
                    Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                },
            ),
    ) {
        Icon(
            imageVector = LarpIcons.Speed,
            contentDescription = null,
            tint = contentColor.copy(alpha = 0.88f),
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(4.dp))
        ca.saboor.larpdot.ui.components.RollingCounterText(
            text = "${bpm.toInt()} BPM",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
        )
    }
}

