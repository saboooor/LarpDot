package ca.saboor.larpdot.ui.overlay

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import ca.saboor.larpdot.ui.theme.CompactIslandBackgroundColor
import ca.saboor.larpdot.ui.theme.motionFraction
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** All phases follow one reversible spring, including a removal interrupted by a new arrival. */
internal data class BubbleMorph(
    val extent: Float,
    val gap: Float,
    val pinch: Float,
    val contentAlpha: Float,
    val connection: Float,
)

internal fun bubbleMorph(reveal: Float, liquid: Boolean): BubbleMorph {
    val p = reveal.coerceIn(0f, 1f)
    if (!liquid) return BubbleMorph(p, p, 1f, motionFraction(p, 0f, 0.55f), 0f)
    return BubbleMorph(
        extent = motionFraction(p, 0f, 0.80f),
        gap = motionFraction(p, 0.45f, 1f),
        pinch = motionFraction(p, 0.35f, 0.90f),
        contentAlpha = motionFraction(p, 0.46f, 0.82f),
        connection = motionFraction(p, 0f, 0.12f) * (1f - motionFraction(p, 0.82f, 0.90f)),
    )
}

/**
 * Continue the neighboring shell's rounded end through this slot, then pull the two
 * tangents inward until the neck closes. The same contour works on every Android version.
 * Local x points out from the island and y=0 runs through its center.
 */
internal fun Modifier.liquidBubbleMorph(
    vertical: Boolean,
    leading: Boolean,
    morph: BubbleMorph,
    gap: Dp,
    neighborThickness: Dp,
    neighborRadius: Dp,
    alpha: Float,
): Modifier {
    if (morph.connection <= 0f || alpha <= 0f) return this
    return drawBehind {
        val span = if (vertical) size.height else size.width
        val half = (if (vertical) size.width else size.height) / 2f
        if (span <= 0f || half <= 0f) return@drawBehind
        val hostHalf = neighborThickness.roundToPx() / 2f
        val hostRadius = neighborRadius.toPx().coerceIn(0f, hostHalf)
        val distance = gap.roundToPx().toFloat()
        val grow = motionFraction(morph.extent, 0f, 0.45f)
        val depth = lerp(hostHalf, half, grow)
        val radius = lerp(hostRadius, half, grow).coerceAtMost(minOf(depth, hostRadius + span))
        val outer = span - radius
        val inner = minOf(radius, outer)
        val angle = morph.pinch * PI / 2
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        val degrees = morph.pinch * 90f
        val startX = -distance - hostRadius * (1f - dy)
        val startY = hostHalf * dx
        val endX = inner - radius * dy
        val endY = depth - radius * (1f - dx)
        val handle = minOf((endX - startX).coerceAtLeast(0f) * 0.42f, minOf(startY, endY))
        val tx = dx * handle
        val ty = dy * handle
        val path = Path().apply {
            moveTo(startX, -startY)
            cubicTo(startX + tx, -startY + ty, endX - tx, -endY + ty, endX, -endY)
            if (degrees > 0f) arcTo(Rect(Offset(inner, radius - depth), radius), 270f - degrees, degrees, false)
            lineTo(outer, -depth)
            arcTo(Rect(Offset(outer, radius - depth), radius), 270f, 90f, false)
            lineTo(span, depth - radius)
            arcTo(Rect(Offset(outer, depth - radius), radius), 0f, 90f, false)
            lineTo(inner, depth)
            if (degrees > 0f) arcTo(Rect(Offset(inner, depth - radius), radius), 90f, degrees, false)
            cubicTo(endX - tx, endY - ty, startX + tx, startY - ty, startX, startY)
            close()
        }
        val rotation = when {
            vertical -> if (leading) -90f else 90f
            leading -> 180f
            else -> 0f
        }
        withTransform({
            rotate(rotation, center)
            translate(center.x - span / 2f, center.y)
        }) {
            drawPath(path, CompactIslandBackgroundColor, alpha = alpha * morph.connection)
        }
    }
}

/** Preserve the small liquid connection when a swipe brings two settled shells together. */
internal fun Modifier.liquidBubbleBridge(
    vertical: Boolean,
    alpha: Float,
    edgeOffsets: DrawScope.() -> Offset,
): Modifier {
    // The bridge overlaps both shells, including the sibling placed before this gap.
    return zIndex(-1f).drawBehind {
        val gap = if (vertical) size.height else size.width
        val thickness = if (vertical) size.width else size.height
        val edges = if (vertical) Offset.Zero else edgeOffsets()
        val visualGap = gap + edges.y - edges.x
        val proximity = (1f - visualGap / 14.dp.toPx()).coerceIn(0f, 1f)
        val motion = ((gap - visualGap) / 6.dp.toPx()).coerceIn(0f, 1f)
        val waist = thickness * .22f * proximity * motion
        if (waist < .5f) return@drawBehind
        val shoulder = waist * 2
        val overlap = shoulder * .65f
        val left = center.x - gap / 2 - overlap + edges.x
        val right = center.x + gap / 2 + overlap + edges.y
        if (right <= left) return@drawBehind
        val middle = (left + right) / 2
        val y = center.y
        val path = Path().apply {
            moveTo(left, y - shoulder)
            cubicTo(middle, y - waist, middle, y - waist, right, y - shoulder)
            lineTo(right, y + shoulder)
            cubicTo(middle, y + waist, middle, y + waist, left, y + shoulder)
            close()
        }
        rotate(if (vertical) 90f else 0f) { drawPath(path, CompactIslandBackgroundColor, alpha = alpha) }
    }
}
