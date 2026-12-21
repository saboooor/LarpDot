package ca.saboor.larpdot.visualizer

import kotlin.math.max
import kotlin.math.sqrt

internal class VisualizerSpectrum(bandCount: Int, captureSize: Int, sampleRateHz: Float) {
    private val cutoffs = crossoverCutoffs(bandCount)
    private val bins = IntArray(captureSize / 2) { bin ->
        val frequency = bin * sampleRateHz / captureSize
        cutoffs.indexOfFirst { frequency < it }.takeIf { it >= 0 } ?: cutoffs.size
    }
    private val energies = FloatArray(cutoffs.size + 1)
    private val peaks = FloatArray(energies.size) { 8f }

    fun amplitudes(fft: ByteArray): FloatArray {
        energies.fill(0f)
        // Android packs DC and Nyquist into the first two bytes, followed by complex bins.
        for (bin in 1 until bins.size) {
            val real = fft[2 * bin].toInt()
            val imaginary = fft[2 * bin + 1].toInt()
            val band = bins[bin]
            energies[band] += (real * real + imaginary * imaginary).toFloat()
        }
        return FloatArray(energies.size) { band ->
            val magnitude = sqrt(energies[band])
            peaks[band] = max(8f, max(peaks[band] * 0.985f, magnitude))
            magnitude / peaks[band]
        }
    }
}
