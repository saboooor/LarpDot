package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ScaleFactor
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.rememberBpmPulse

private val yarisTitle = Regex("""why['’]?s\s+this\s+dealer\s*\??""", RegexOption.IGNORE_CASE)
private const val YARIS_BPM = 135f

internal fun isYarisTrack(title: String): Boolean = yarisTitle.matches(title.trim())

/** Preview samples and outgoing cards must never start a lookup or replace the live track's tempo. */
@Composable
internal fun MusicTempoEffect(track: MediaTrackInfo, enabled: Boolean) {
    LaunchedEffect(track.title, track.artist, enabled) {
        if (!enabled || track.title.isBlank()) return@LaunchedEffect
        val live = MediaPlaybackState.currentTrack.value
        if (track.title == live.title && track.artist == live.artist) {
            BpmDetector.syncTrack(track.title, track.artist)
        }
    }
}

/** Only the music shell moves. The compact press handler freezes this scale on touch-down. */
@Composable
internal fun rememberMusicIslandScale(
    track: MediaTrackInfo,
    active: Boolean,
    expanded: Boolean = false,
): (() -> ScaleFactor)? {
    if (!active || !track.isPlaying || LocalIslandReducedMotion.current || LocalIslandStill.current) return null
    val yaris = remember(track.title) { isYarisTrack(track.title) }
    val bpm = if (yaris) {
        // The original recording's tempo also works offline and before a track lookup finishes.
        YARIS_BPM
    } else {
        if (expanded || !OverlayPreferences.pulseEntireIslandEnabledFlow.collectAsState().value) return null
        if (!BpmDetector.isResolved.collectAsState().value) return null
        BpmDetector.currentBpm.collectAsState().value ?: return null
    }
    val amount by OverlayPreferences.pulseAmountFlow.collectAsState()
    val depth = when {
        !yaris -> 0.035f * amount
        expanded -> -(0.09f * amount).coerceAtMost(0.13f)
        else -> -(0.30f * amount).coerceAtMost(0.42f)
    }
    val beat = rememberBpmPulse(
        bpm = bpm,
        positionMsProvider = { MediaPlaybackState.positionMs.value },
        isPlaying = true,
        smooth = yaris,
        playbackSpeed = track.playbackSpeed,
    )
    return {
        val scale = 1f + depth * beat.value
        ScaleFactor(if (yaris) 1f else scale, scale)
    }
}

/** Keep playback controls stationary under the finger, including during seeks. */
@Composable
internal fun Modifier.expandedMusicBounce(track: MediaTrackInfo, expansion: Float = 1f): Modifier {
    val liveScale = rememberMusicIslandScale(track, active = true, expanded = true) ?: return this
    val scale by rememberUpdatedState(liveScale)
    var held by remember { mutableStateOf<Float?>(null) }
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            held = scale().scaleY
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
            } finally {
                held = null
            }
        }
    }.graphicsLayer {
        scaleY = 1f + ((held ?: scale().scaleY) - 1f) * expansion
        transformOrigin = TransformOrigin(0.5f, 0f)
    }
}
