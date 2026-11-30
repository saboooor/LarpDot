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
): Shape =
    GenericShape { size, _ ->
        val horizontal = edge == CutoutEdge.TOP || edge == CutoutEdge.BOTTOM
        val span = if (horizontal) size.width else size.height
        val bodyDepth = if (horizontal) size.height else size.width
        val depth = bodyDepth + extensionPx
        val radius = radiusPx.coerceIn(0f, minOf(span / 2f, bodyDepth / 2f))
        val capDepth = minOf(bodyDepth, compactDepthPx ?: bodyDepth)
        val capRadius = compactRadiusPx.coerceIn(0f, minOf(span / 2f, capDepth / 2f))
        val shoulder = if (teardrop) maxOf(capRadius, capDepth * 0.55f) else capRadius * 0.65f
        val shoulderDepth = if (teardrop) {
            (extensionPx + capDepth * 0.32f).coerceAtMost(depth - radius)
        } else minOf(shoulder, depth - radius)

        fun point(along: Float, inward: Float): Offset = when (edge) {
            CutoutEdge.TOP -> Offset(along, inward - extensionPx)
            CutoutEdge.BOTTOM -> Offset(along, size.height + extensionPx - inward)
            CutoutEdge.LEFT -> Offset(inward - extensionPx, along)
            CutoutEdge.RIGHT -> Offset(size.width + extensionPx - inward, along)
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

        val start = point(-shoulder, 0f)
        moveTo(start.x, start.y)
        line(span + shoulder, 0f)
        curve(span, 0f, span, shoulderDepth * 0.55f, span, shoulderDepth)
        line(span, depth - radius)
        curve(span, depth - radius * 0.45f, span - radius * 0.45f, depth, span - radius, depth)
        line(radius, depth)
        curve(radius * 0.45f, depth, 0f, depth - radius * 0.45f, 0f, depth - radius)
        line(0f, shoulderDepth)
        curve(0f, shoulderDepth * 0.55f, 0f, 0f, -shoulder, 0f)
        close()
    }

// Draw past the content bounds so the cap reaches the display edge without moving the other bubbles.
internal fun Modifier.drawAttachedIsland(shape: Shape, fill: Color): Modifier =
    drawWithCache {
        val path = (shape.createOutline(size, layoutDirection, this) as Outline.Generic).path
        onDrawBehind { drawPath(path, color = fill) }
    }
