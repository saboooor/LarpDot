package ca.saboor.larpdot.ui.overlay

import ca.saboor.larpdot.ui.theme.CompactIslandBackgroundColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/** The gap already follows the slot's spring. Draw into it without changing either touch target. */
internal fun Modifier.liquidBubbleBridge(vertical: Boolean, reveal: Float, alpha: Float,
    edgeOffsets: DrawScope.() -> Offset,
): Modifier {
    if (reveal <= 0f) return this
    // The bridge overlaps both shells, including the sibling placed before this gap.
    return zIndex(-1f).drawBehind {
        val gap = if (vertical) size.height else size.width
        val thickness = if (vertical) size.width else size.height
        val edges = if (vertical) Offset.Zero else edgeOffsets()
        val visualGap = gap + edges.y - edges.x
        val proximity = (1f - visualGap / 14.dp.toPx()).coerceIn(0f, 1f)
        val motion = maxOf(1f - reveal, ((gap - visualGap) / 6.dp.toPx()).coerceIn(0f, 1f))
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
