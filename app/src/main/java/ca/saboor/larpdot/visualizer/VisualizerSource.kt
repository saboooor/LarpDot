package ca.saboor.larpdot.visualizer

internal enum class VisualizerSource(val label: String) {
    PHONE_AUDIO("Phone Audio"), PREVIEW("Preview"), BPM("BPM"), SIMULATED("Simulated"),
}

internal fun shouldTryBpm(
    capture: LiveAudioVisualizer.Status,
    previewEnabled: Boolean,
    preview: ExtractionState,
    bpmEnabled: Boolean,
): Boolean = capture.useFallbacks && bpmEnabled && (!previewEnabled || preview is ExtractionState.Failed)

internal fun visualizerSource(
    capture: LiveAudioVisualizer.Status,
    previewEnabled: Boolean,
    preview: ExtractionState,
    bpmEnabled: Boolean,
    bpm: Float?,
): VisualizerSource = when {
    capture.capturing -> VisualizerSource.PHONE_AUDIO
    capture.useFallbacks && previewEnabled && preview is ExtractionState.Success -> VisualizerSource.PREVIEW
    shouldTryBpm(capture, previewEnabled, preview, bpmEnabled) &&
        bpm != null && bpm.isFinite() && bpm > 0f -> VisualizerSource.BPM
    else -> VisualizerSource.SIMULATED
}

// Validate once when decoding or loading the cache, never in a waveform draw pass.
internal fun FloatArray.isUsablePreview(bands: Int): Boolean =
    bands > 0 && size % bands == 0 && all { it.isFinite() } && any { it > 0f }

/** A short quiet passage or a paused song must not cause a source change. */
internal class VisualizerSilenceTimeout {
    private var silentSince: Long? = null

    fun expired(nowMs: Long, playbackActive: Boolean, hasSignal: Boolean): Boolean {
        if (!playbackActive || hasSignal) {
            silentSince = null
            return false
        }
        val start = silentSince ?: nowMs.also { silentSince = it }
        return nowMs - start >= 2_500L
    }
}
