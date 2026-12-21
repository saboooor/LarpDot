package ca.saboor.larpdot.visualizer

import ca.saboor.larpdot.visualizer.LiveAudioVisualizer.Status
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VisualizerSourceTest {
    private val ready = ExtractionState.Success("Song", "Artist", null, null, floatArrayOf(1f), 60, 1)
    private val failed = ExtractionState.Failed("Song", "Preview unavailable")

    @Test fun liveAudioWinsAndPreviewWaitsForBothCaptureAttempts() {
        for (capture in listOf(Status.ANDROID, Status.SHIZUKU)) {
            assertFalse(capture.useFallbacks)
            assertEquals(VisualizerSource.PHONE_AUDIO, visualizerSource(capture, true, ready, true, 120f))
        }
        for (capture in listOf(Status.STARTING, Status.IDLE)) {
            assertFalse(capture.useFallbacks)
            assertEquals(VisualizerSource.SIMULATED, visualizerSource(capture, true, ready, true, 120f))
            assertEquals(VisualizerSource.SIMULATED, visualizerSource(capture, false, failed, true, 120f))
        }
    }

    @Test fun cachedTempoWaitsForAnEnabledPreviewToFail() {
        val capture = Status.UNAVAILABLE
        for (pending in listOf(ExtractionState.Idle, ExtractionState.Processing("Song", "Artist", 1))) {
            assertFalse(shouldTryBpm(capture, true, pending, true))
            assertEquals(VisualizerSource.SIMULATED, visualizerSource(capture, true, pending, true, 120f))
            assertEquals(VisualizerSource.BPM, visualizerSource(capture, false, pending, true, 120f))
        }
        assertFalse(shouldTryBpm(capture, true, failed, false))
        assertEquals(VisualizerSource.SIMULATED, visualizerSource(capture, true, failed, false, 120f))
    }

    @Test fun unavailableAudioUsesTheFirstReadyEnabledFallback() {
        for (capture in listOf(Status.AUDIO_PERMISSION, Status.SHIZUKU_PERMISSION, Status.SHIZUKU_STOPPED, Status.UNAVAILABLE)) {
            assertTrue(capture.useFallbacks)
            assertEquals(VisualizerSource.PREVIEW, visualizerSource(capture, true, ready, true, 120f))
            assertEquals(VisualizerSource.PREVIEW, visualizerSource(capture, true, ready, false, null))
            assertEquals(VisualizerSource.BPM, visualizerSource(capture, true, failed, true, 120f))
            assertEquals(VisualizerSource.BPM, visualizerSource(capture, false, ready, true, 120f))
            assertEquals(VisualizerSource.SIMULATED, visualizerSource(capture, false, ready, false, 120f))
            for (bpm in listOf(null, 0f, Float.NaN, Float.POSITIVE_INFINITY)) {
                assertEquals(VisualizerSource.SIMULATED, visualizerSource(capture, true, failed, true, bpm))
            }
        }
    }

    @Test fun silentOrDamagedPreviewDataCannotBlockLowerFallbacks() {
        assertTrue(floatArrayOf(0f, 0.2f, 0f, 0f).isUsablePreview(2))
        assertFalse(FloatArray(4).isUsablePreview(2))
        assertFalse(floatArrayOf(0.7f, Float.NaN).isUsablePreview(2))
        assertFalse(floatArrayOf(0.7f).isUsablePreview(2))
        assertFalse(floatArrayOf().isUsablePreview(2))
    }

    @Test fun onlySustainedSilenceDuringPlaybackExhaustsCapture() {
        val silence = VisualizerSilenceTimeout()
        assertFalse(silence.expired(0, true, false))
        assertFalse(silence.expired(2_499, true, false))
        assertFalse(silence.expired(2_500, true, true))
        assertFalse(silence.expired(3_000, true, false))
        assertFalse(silence.expired(8_000, false, false))
        assertFalse(silence.expired(9_000, true, false))
        assertFalse(silence.expired(11_499, true, false))
        assertTrue(silence.expired(11_500, true, false))
    }
}
