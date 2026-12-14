package ca.saboor.larpdot.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import ca.saboor.larpdot.service.WidgetColorKey
import kotlin.math.abs

@Composable
internal fun rememberWidgetCrop(key: WidgetColorKey?): WidgetColorKeyCrop? =
    remember(key) { if (key != null && Build.VERSION.SDK_INT >= 33) WidgetColorKeyCrop() else null }

/** The host keeps its provider dimensions and touch coordinates while the island measures the visible region. */
internal class WidgetColorKeyCrop {
    private data class Frame(val width: Int, val height: Int, val bounds: IntRect)
    private var frame by mutableStateOf<Frame?>(null)

    fun update(width: Int, height: Int, bounds: IntRect?) {
        frame = bounds?.let { Frame(width, height, it) }
    }

    fun viewport(widget: Modifier): Modifier = Modifier.clipToBounds().layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val bounds = frame?.takeIf { it.width == child.width && it.height == child.height }?.bounds
        if (bounds == null) {
            layout(child.width, child.height) { child.place(0, 0) }
        } else {
            val width = constraints.constrainWidth(bounds.width)
            val height = constraints.constrainHeight(bounds.height)
            layout(width, height) {
                child.place((width - bounds.width) / 2 - bounds.left, (height - bounds.height) / 2 - bounds.top)
            }
        }
    }.then(widget)
}

internal fun keyedWidgetBounds(bitmap: Bitmap, key: WidgetColorKey, row: IntArray): IntRect {
    val r = key.rgb shr 16 and 255
    val g = key.rgb shr 8 and 255
    val b = key.rgb and 255
    val threshold = key.tolerancePercent * 2.55f
    fun visible(pixel: Int): Boolean {
        val alpha = pixel ushr 24
        if (alpha == 0) return false
        val delta = maxOf(abs((pixel shr 16 and 255) - r), abs((pixel shr 8 and 255) - g), abs((pixel and 255) - b))
        // Match the shader's smoothstep and retain even faint antialiased edges.
        if (delta <= threshold) return false
        if (delta >= threshold + 255f * .06f) return true
        val t = (delta - threshold) / (255f * .06f)
        return alpha * t * t * (3f - 2f * t) >= .5f
    }
    var left = bitmap.width
    var top = bitmap.height
    var right = 0
    var bottom = 0
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        var x = 0
        while (x < bitmap.width && !visible(row[x])) x++
        if (x == bitmap.width) continue
        left = minOf(left, x)
        top = minOf(top, y)
        bottom = y + 1
        var end = bitmap.width
        while (end > right && !visible(row[end - 1])) end--
        right = maxOf(right, end)
    }
    return if (right == 0) IntRect.Zero else IntRect(left, top, right, bottom)
}
