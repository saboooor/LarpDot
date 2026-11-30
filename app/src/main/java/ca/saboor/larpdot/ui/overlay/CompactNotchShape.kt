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
): Shape =
    GenericShape { size, _ ->
        val horizontal = edge == CutoutEdge.TOP || edge == CutoutEdge.BOTTOM
        val span = if (horizontal) size.width else size.height
        val bodyDepth = if (horizontal) size.height else size.width
        val extension = extensionPx * attachment
        val depth = bodyDepth + extension
        val radius = radiusPx.coerceIn(0f, minOf(span / 2f, bodyDepth / 2f))
        val capDepth = minOf(bodyDepth, compactDepthPx ?: bodyDepth)
        val capRadius = compactRadiusPx.coerceIn(0f, minOf(span / 2f, capDepth / 2f))
        val shoulder = (if (teardrop) maxOf(capRadius, capDepth * 0.55f) else capRadius * 0.65f)
            .coerceAtMost(shoulderLimitPx)
        val shoulderDepth = if (teardrop) {
            (extension + capDepth * 0.32f).coerceAtMost(depth - radius)
        } else minOf(shoulder, depth - radius)
        val edgeInset = lerp(radius, -shoulder, attachment)
        val edgeDepth = lerp(radius, shoulderDepth, attachment)
        val controlInset = radius * 0.45f * (1f - attachment)
        val controlDepth = edgeDepth * lerp(0.45f, 0.55f, attachment)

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

        val start = point(edgeInset, 0f)
        moveTo(start.x, start.y)
        line(span - edgeInset, 0f)
        curve(span - controlInset, 0f, span, controlDepth, span, edgeDepth)
        line(span, depth - radius)
        curve(span, depth - radius * 0.45f, span - radius * 0.45f, depth, span - radius, depth)
        line(radius, depth)
        curve(radius * 0.45f, depth, 0f, depth - radius * 0.45f, 0f, depth - radius)
        line(0f, edgeDepth)
        curve(0f, controlDepth, controlInset, 0f, edgeInset, 0f)
        close()
    }

// Draw past the content bounds so the cap reaches the display edge without moving the other bubbles.
internal fun Modifier.drawAttachedIsland(shape: Shape, fill: Color): Modifier =
    drawWithCache {
        val path = (shape.createOutline(size, layoutDirection, this) as Outline.Generic).path
        onDrawBehind { drawPath(path, color = fill) }
    }
