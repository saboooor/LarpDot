package ca.saboor.larpdot.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.abs

data class ArtworkColors(val primary: Color, val secondary: Color)

/**
 * High-performance dominant color extraction based on hilight-studio's MediaTracker algorithm.
 * Uses 15-bit color quantization (5 bits per RGB channel) and perceptual diversity filtering,
 * with HSV brightness and saturation clamping so colors pop brilliantly against the black Dynamic Island.
 */
object DominantColorExtractor {

    val defaultColors = ArtworkColors(Color(0xFFA5C8FF), Color(0xFFD6C5FF))

    fun extractArtworkColors(bitmap: Bitmap): ArtworkColors {
        val size = 48
        val readable = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return defaultColors
        } else bitmap
        val scaled = if (readable.width != size || readable.height != size) {
            runCatching { readable.scale(size, size) }.getOrDefault(readable)
        } else readable

        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        if (scaled !== readable && scaled !== bitmap && !scaled.isRecycled) {
            scaled.recycle()
        }
        if (readable !== bitmap && !readable.isRecycled) {
            readable.recycle()
        }
        return artworkColorsFromPixels(pixels)
    }

    internal fun artworkColorsFromPixels(pixels: IntArray): ArtworkColors {
        val colors = extractColorsFromPixels(pixels)
        val primary = colors.firstOrNull() ?: return defaultColors
        val secondary = colors.firstOrNull { it != primary } ?: run {
            val neutral = if (primary.luminance() > 0.65f) Color(0xFF7F7F7F) else Color.White
            lerp(primary, neutral, 0.36f)
        }
        return ArtworkColors(primary, secondary)
    }

    private data class ColorCandidate(val color: Int, val count: Int)

    private class QuantizationScratch {
        val histogram = IntArray(32768)
        val sumR = IntArray(32768)
        val sumG = IntArray(32768)
        val sumB = IntArray(32768)
        var touchedBins = IntArray(2304)
        val hsv = FloatArray(3)
    }

    private val scratchLocal = object : ThreadLocal<QuantizationScratch>() {
        override fun initialValue(): QuantizationScratch = QuantizationScratch()
    }

    private fun extractColorsFromPixels(pixels: IntArray): List<Color> {
        if (pixels.isEmpty()) return emptyList()

        // 15-bit color quantization: 5 bits per channel (32 x 32 x 32 = 32,768 bins)
        val scratch = scratchLocal.get()!!
        val histogram = scratch.histogram
        val sumR = scratch.sumR
        val sumG = scratch.sumG
        val sumB = scratch.sumB
        var touchedBins = scratch.touchedBins
        var touchedCount = 0

        var validPixels = 0
        for (pixel in pixels) {
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 128) continue

            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF

            val bin = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
            if (histogram[bin] == 0) {
                if (touchedCount == touchedBins.size) {
                    touchedBins = touchedBins.copyOf(touchedBins.size * 2)
                    scratch.touchedBins = touchedBins
                }
                touchedBins[touchedCount++] = bin
            }
            histogram[bin]++
            sumR[bin] += r
            sumG[bin] += g
            sumB[bin] += b
            validPixels++
        }

        if (validPixels == 0) return emptyList()

        // Score each touched bin by frequency × saturation × brightness — this down-weights dark
        // backgrounds and washed-out areas so the winning color is genuinely chromatic.
        val candidates = ArrayList<ColorCandidate>(touchedCount)
        val hsv = scratch.hsv
        for (i in 0 until touchedCount) {
            val bin = touchedBins[i]
            val count = histogram[bin]
            val r = sumR[bin] / count
            val g = sumG[bin] / count
            val b = sumB[bin] / count
            // Clear touched slot immediately so scratch buffers stay zeroed for the next call
            histogram[bin] = 0
            sumR[bin] = 0
            sumG[bin] = 0
            sumB[bin] = 0

            val c = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

            // Compute HSV saturation and value for weighting
            colorToHsv(c, hsv)
            val s = hsv[1]
            val v = hsv[2]
            // Discard near-black (dark backgrounds) and near-white (overexposed)
            if (v < 0.15f || (s < 0.10f && v > 0.90f)) continue
            // Weight: prefer saturated, mid-brightness colors; penalise greys
            val weight = (count * (0.25f + s * 0.50f + v * 0.25f)).toInt().coerceAtLeast(count)
            candidates.add(ColorCandidate(c, weight))
        }

        // Order candidates by weighted score (most prominent first)
        candidates.sortByDescending { it.count }

        // Filter for perceptual color diversity — higher threshold keeps palette tighter
        val distinctColors = ArrayList<Int>(6)
        val minDistanceSq = 3200 // ~57 distance in weighted RGB space

        for (cand in candidates) {
            val c = cand.color
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF

            var isTooClose = false
            for (accepted in distinctColors) {
                val ar = (accepted ushr 16) and 0xFF
                val ag = (accepted ushr 8) and 0xFF
                val ab = accepted and 0xFF
                val dr = r - ar
                val dg = g - ag
                val db = b - ab
                val distSq = 2 * dr * dr + 4 * dg * dg + 3 * db * db
                if (distSq < minDistanceSq) {
                    isTooClose = true
                    break
                }
            }

            if (!isTooClose) {
                distinctColors.add(c)
                if (distinctColors.size >= 6) break
            }
        }

        if (distinctColors.isEmpty() && candidates.isNotEmpty()) {
            distinctColors.add(candidates.first().color)
        }

        return distinctColors.map { Color(ensureColorVisible(it, hsv)) }
    }


    /**
     * Ensures extracted colors are legible on the black island background without boosting them
     * into neon territory. Strategy:
     * - Near-black (V < 0.20): lift brightness to 0.55 so it's visible
     * - Achromatic (S < 0.12): return a neutral white-ish grey
     * - Low-saturation chromatic (S < 0.35): gently lift S to 0.40, keep V as-is clamped ≥0.55
     * - Fully chromatic: keep V clamped to 0.55–0.90 and S clamped to 0.45–0.72
     *   (0.72 max saturation avoids neon while still being clearly coloured)
     */
    fun ensureColorVisible(color: Int): Int = ensureColorVisible(color, scratchLocal.get()!!.hsv)

    private fun ensureColorVisible(color: Int, hsv: FloatArray): Int {
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        val maxChannel = maxOf(r, g, b)

        if (maxChannel == 0) return (0xFF shl 24) or (220 shl 16) or (220 shl 8) or 220

        colorToHsv(color, hsv)
        val h = hsv[0]
        val s = hsv[1]
        val v = hsv[2]

        return when {
            // Very dark: lift brightness, keep hue/saturation
            v < 0.20f -> hsvToColor(h, s.coerceAtLeast(0.30f), 0.55f)
            // Achromatic (grey/white): return a soft neutral
            s < 0.12f -> hsvToColor(h, 0f, v.coerceIn(0.70f, 1.0f))
            // Low-saturation chromatic: nudge saturation up slightly, keep brightness honest
            s < 0.35f -> hsvToColor(h, 0.40f, v.coerceIn(0.55f, 0.88f))
            // Normal chromatic: clamp both channels to avoid neon blowout
            else -> hsvToColor(h, s.coerceIn(0.45f, 0.72f), v.coerceIn(0.55f, 0.90f))
        }
    }

    private fun colorToHsv(color: Int, outHsv: FloatArray) {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        val h = when {
            delta == 0f -> 0f
            max == r -> (60f * ((g - b) / delta) + 360f) % 360f
            max == g -> (60f * ((b - r) / delta) + 120f) % 360f
            else -> (60f * ((r - g) / delta) + 240f) % 360f
        }
        val s = if (max == 0f) 0f else delta / max
        outHsv[0] = h
        outHsv[1] = s
        outHsv[2] = max
    }

    private fun hsvToColor(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1 - abs((h / 60f) % 2 - 1))
        val m = v - c
        val r: Float
        val g: Float
        val b: Float
        when (((h / 60f).toInt()) % 6) {
            0 -> { r = c; g = x; b = 0f }
            1 -> { r = x; g = c; b = 0f }
            2 -> { r = 0f; g = c; b = x }
            3 -> { r = 0f; g = x; b = c }
            4 -> { r = x; g = 0f; b = c }
            else -> { r = c; g = 0f; b = x }
        }
        return (0xFF shl 24) or
            (((r + m) * 255f).toInt().coerceIn(0, 255) shl 16) or
            (((g + m) * 255f).toInt().coerceIn(0, 255) shl 8) or
            ((b + m) * 255f).toInt().coerceIn(0, 255)
    }

    fun createArtworkPlaceholder(): Bitmap {
        val bitmap = createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF292C33.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC2C7D3.toInt() }
        canvas.drawOval(48f, 91f, 83f, 118f, paint)
        canvas.drawRect(73f, 43f, 83f, 105f, paint)
        canvas.drawRoundRect(73f, 43f, 114f, 57f, 4f, 4f, paint)
        return bitmap
    }
}
