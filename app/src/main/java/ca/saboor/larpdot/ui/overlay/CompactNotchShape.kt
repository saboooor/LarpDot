package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.util.lerp
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.service.OverlayPreferences

@Composable
internal fun islandCutoutMode(cutoutInfo: CutoutInfo): IslandCutoutMode {
    val mode = OverlayPreferences.islandCutoutModeFlow.collectAsState().value
    return if (mode == IslandCutoutMode.AUTO) cutoutInfo.detectedMode else mode
}

/** Coordinates run along the display edge and then inward, regardless of display rotation. */
internal fun attachedIslandShape(
    edge: CutoutEdge,
    extensionPx: Float,
    radiusPx: Float,
    teardrop: Boolean,
    compactDepthPx: Float? = null,
    compactRadiusPx: Float = radiusPx,
    shoulderLimitPx: Float = Float.POSITIVE_INFINITY,
    attachment: Float = 1f,
    endShoulderLimitPx: Float = shoulderLimitPx,
): Shape =
    GenericShape { size, _ ->
        val horizontal = edge == CutoutEdge.TOP || edge == CutoutEdge.BOTTOM
        val span = if (horizontal) size.width else size.height
        val bodyDepth = if (horizontal) size.height else size.width
        val extension = extensionPx * attachment
        val depth = bodyDepth + extension
        val radiusLimit = islandBodyCornerLimit(span, bodyDepth, teardrop = false)
        val attachedRadiusLimit = islandBodyCornerLimit(span, bodyDepth, teardrop)
        val radius = radiusPx.coerceIn(0f, lerp(radiusLimit, attachedRadiusLimit, attachment))
        val capDepth = minOf(bodyDepth, compactDepthPx ?: bodyDepth)
        val capRadius = compactRadiusPx.coerceIn(0f, islandBodyCornerLimit(span, capDepth, teardrop))
        val shoulder = if (teardrop) maxOf(capRadius, capDepth * 0.55f) else capRadius * 0.65f
        val startShoulder = minOf(shoulder, shoulderLimitPx)
        val endShoulder = minOf(shoulder, endShoulderLimitPx)
        fun edgeDepth(shoulderWidth: Float): Float {
            val shoulderDepth = if (teardrop) extension + capDepth * 0.32f else shoulderWidth
            return lerp(radius, minOf(shoulderDepth, depth - radius), attachment)
        }
        val startInset = lerp(radius, -startShoulder, attachment)
        val endInset = lerp(radius, -endShoulder, attachment)
        val startDepth = edgeDepth(startShoulder)
        val endDepth = edgeDepth(endShoulder)
        val controlInset = radius * 0.45f * (1f - attachment)
        val controlDepthScale = lerp(0.45f, 0.55f, attachment)

        fun point(along: Float, inward: Float): Offset = when (edge) {
            CutoutEdge.TOP -> Offset(along, inward - extension)
            CutoutEdge.BOTTOM -> Offset(along, size.height + extension - inward)
            CutoutEdge.LEFT -> Offset(inward - extension, along)
            CutoutEdge.RIGHT -> Offset(size.width + extension - inward, along)
        }
        fun line(along: Float, inward: Float) {
            val p = point(along, inward)
            lineTo(p.x, p.y)
        }
        fun curve(a: Float, b: Float, c: Float, d: Float, x: Float, y: Float) {
            val first = point(a, b)
            val second = point(c, d)
            val end = point(x, y)
            cubicTo(first.x, first.y, second.x, second.y, end.x, end.y)
        }

        val start = point(startInset, 0f)
        moveTo(start.x, start.y)
        line(span - endInset, 0f)
        curve(span - controlInset, 0f, span, endDepth * controlDepthScale, span, endDepth)
        line(span, depth - radius)
        curve(span, depth - radius * 0.45f, span - radius * 0.45f, depth, span - radius, depth)
        line(radius, depth)
        curve(radius * 0.45f, depth, 0f, depth - radius * 0.45f, 0f, depth - radius)
        line(0f, startDepth)
        curve(0f, startDepth * controlDepthScale, controlInset, 0f, startInset, 0f)
        close()
    }

// Draw past the content bounds so the cap reaches the display edge without moving the other bubbles.
internal fun Modifier.drawAttachedIsland(shape: Shape, fill: Color): Modifier =
    drawWithCache {
        val path = (shape.createOutline(size, layoutDirection, this) as Outline.Generic).path
        onDrawBehind { drawPath(path, color = fill) }
    }
