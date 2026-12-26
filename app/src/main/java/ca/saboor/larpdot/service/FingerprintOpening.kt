package ca.saboor.larpdot.service

import android.os.Build
import android.view.Surface
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** The sensor is fixed to the panel, independent of both list anchors and display density. */
data class FingerprintOpening(
    val enabled: Boolean = Build.DEVICE == "kodiak",
    // Pixel 11 Pro XL reports (672, 2225) on a 1344 x 2992 panel.
    val bottomPercent: Float = 25.64f,
) {
    internal fun normalized() = copy(
        bottomPercent = if (bottomPercent.isFinite()) bottomPercent.coerceIn(5f, 50f) else FingerprintOpening().bottomPercent,
    )

    internal fun bounds(screen: IntSize, rotation: Int): IntRect {
        val width = screen.width
        val height = screen.height
        val bottom = bottomPercent / 100f
        val x = when (rotation) {
            Surface.ROTATION_90 -> width * (1f - bottom)
            Surface.ROTATION_270 -> width * bottom
            else -> width / 2f
        }.roundToInt()
        val y = when (rotation) {
            Surface.ROTATION_0 -> height * (1f - bottom)
            Surface.ROTATION_180 -> height * bottom
            else -> height / 2f
        }.roundToInt()
        // Leave clearance around the 115 px sensor radius and its system affordance.
        val radius = (minOf(width, height) * .1f).roundToInt()
        return IntRect(x - radius, y - radius, x + radius, y + radius)
    }
}
