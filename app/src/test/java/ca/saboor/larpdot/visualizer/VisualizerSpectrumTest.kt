package ca.saboor.larpdot.visualizer

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VisualizerSpectrumTest {
    @Test
    fun spectrumUsesComplexBinsAndIgnoresPackedDcAndNyquist() {
        val spectrum = VisualizerSpectrum(bandCount = 3, captureSize = 1024, sampleRateHz = 48000f)
        val fft = ByteArray(1024)
        fft[0] = 127
        fft[1] = 127
        assertTrue(spectrum.amplitudes(fft).all { it == 0f })

        fft[2 * 3] = -80 // 141 Hz
        val bass = spectrum.amplitudes(fft)
        assertTrue(bass[0] > 0f)
        assertEquals(0f, bass[1])
        assertEquals(0f, bass[2])

        fft[2 * 3] = 0
        fft[2 * 32 + 1] = 80 // 1500 Hz
        val amplitudes = spectrum.amplitudes(fft)
        assertTrue(amplitudes[1] > 0f)
        assertEquals(0f, amplitudes[0])
        assertEquals(0f, amplitudes[2])
    }
}
