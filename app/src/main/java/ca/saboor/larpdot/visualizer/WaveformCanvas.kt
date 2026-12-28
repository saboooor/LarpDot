package ca.saboor.larpdot.visualizer

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

@Composable
internal fun WaveformCanvas(
    modifier: Modifier,
    startColor: Color,
    endColor: Color,
    widthPx: Float,
    onDraw: DrawScope.(Brush) -> Unit,
) {
    Spacer(
        modifier.drawWithCache {
            val fit = (size.width / widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val gradient = size.musicGradientBrush(startColor, endColor, widthPx, fit)
            onDrawBehind {
                scale(scaleX = fit, scaleY = 1f) { onDraw(gradient) }
            }
        },
    )
}

internal class VisualizerBarMetrics(
    val barCount: Int,
    val barWidthPx: Float,
    val barSpacingPx: Float,
    val maxHeightPx: Float,
    val minHeightPx: Float,
    val cornerRadius: CornerRadius,
    val totalWidthPx: Float,
    val weights: FloatArray,
    val ballisticHeights: FloatArray,
) {
    val heightSpanPx: Float = maxHeightPx - minHeightPx
}

@Composable
internal fun rememberVisualizerBarMetrics(
    barCount: Int,
    barWidth: Dp,
    barSpacing: Dp,
    maxHeight: Dp,
    minHeight: Dp,
): VisualizerBarMetrics {
    val density = LocalDensity.current
    val safeCount = barCount.coerceAtLeast(1)
    val weights = remember(barCount) { acousticBandWeights(barCount) }
    val ballisticHeights = remember(safeCount) { FloatArray(safeCount) }
    return remember(density, barCount, barWidth, barSpacing, maxHeight, minHeight, weights, ballisticHeights) {
        val barWidthPx = with(density) { barWidth.toPx() }
        val barSpacingPx = with(density) { barSpacing.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val minHeightPx = with(density) { minHeight.toPx() }
        val radius = barWidthPx / 2f
        VisualizerBarMetrics(
            barCount = barCount,
            barWidthPx = barWidthPx,
            barSpacingPx = barSpacingPx,
            maxHeightPx = maxHeightPx,
            minHeightPx = minHeightPx,
            cornerRadius = CornerRadius(radius, radius),
            totalWidthPx = (barCount * barWidthPx) + ((barCount - 1) * barSpacingPx),
            weights = weights,
            ballisticHeights = ballisticHeights,
        )
    }
}

@Composable
internal fun rememberVsyncClock(active: Boolean): State<Long> {
    val clock = remember { mutableLongStateOf(0L) }
    LaunchedEffect(active) {
        while (active) {
            withInfiniteAnimationFrameNanos { nanos -> clock.longValue = nanos }
        }
    }
    return clock
}

internal fun DrawScope.drawRestingBars(
    metrics: VisualizerBarMetrics,
    brush: Brush,
    alpha: Float,
) {
    var currentX = (size.width - metrics.totalWidthPx) / 2f
    val top = (size.height - metrics.minHeightPx) / 2f
    val step = metrics.barWidthPx + metrics.barSpacingPx
    val barSize = Size(metrics.barWidthPx, metrics.minHeightPx)
    for (i in 0 until metrics.barCount) {
        drawRoundRect(
            brush = brush,
            alpha = alpha,
            topLeft = Offset(currentX, top),
            size = barSize,
            cornerRadius = metrics.cornerRadius,
        )
        currentX += step
    }
}

internal inline fun DrawScope.drawAnimatedBars(
    metrics: VisualizerBarMetrics,
    brush: Brush,
    alpha: Float,
    playProgress: Float,
    rawTargetForBand: (index: Int, normalizedPos: Float) -> Float,
) {
    val barCount = metrics.barCount
    var currentX = (size.width - metrics.totalWidthPx) / 2f
    val centerY = size.height / 2f
    val step = metrics.barWidthPx + metrics.barSpacingPx
    val weights = metrics.weights
    val ballistic = metrics.ballisticHeights
    for (i in 0 until barCount) {
        val normalizedPos = if (barCount > 1) i.toFloat() / (barCount - 1) else 0.5f
        val rawTarget = rawTargetForBand(i, normalizedPos)
        val w = weights.getOrElse(i) { 1.0f }
        val targetHeight = (rawTarget * w).coerceIn(0.0f, 1.0f)
        val filteredHeight = stepBandBallistics(ballistic[i], targetHeight, normalizedPos)
        ballistic[i] = filteredHeight

        val activeHeightPx = metrics.minHeightPx + (metrics.heightSpanPx * filteredHeight)
        val barH = (metrics.minHeightPx + (activeHeightPx - metrics.minHeightPx) * playProgress)
            .coerceIn(metrics.minHeightPx, metrics.maxHeightPx)
        drawRoundRect(
            brush = brush,
            alpha = alpha,
            topLeft = Offset(currentX, centerY - (barH / 2f)),
            size = Size(metrics.barWidthPx, barH),
            cornerRadius = metrics.cornerRadius,
        )
        currentX += step
    }
}

internal fun Size.musicGradientBrush(
    startColor: Color,
    endColor: Color,
    naturalWidth: Float = width,
    horizontalScale: Float = 1f,
): Brush {
    if (startColor == endColor) return SolidColor(startColor)
    // Compensate for squeezed waveform bars so the visible gradient stays at 45 degrees.
    val span = (naturalWidth * horizontalScale + height).coerceAtLeast(1f) /
        (2f * (1f + horizontalScale * horizontalScale))
    val diagonal = Offset(horizontalScale * span, -span)
    val center = Offset(width / 2f, height / 2f)
    return Brush.linearGradient(
        colors = listOf(lerp(startColor, endColor, 0.29f), lerp(endColor, startColor, 0.29f)),
        start = center - diagonal,
        end = center + diagonal,
    )
}
