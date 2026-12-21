package ca.saboor.larpdot.service

import kotlin.math.roundToInt

/** Zero keeps all eligible cards. Positions are independent of display density. */
data class ExpandedListLayout(
    val maxCards: Int = 0,
    val topPercent: Int = 21,
    val horizontalPercent: Int = 50,
    val widthPercent: Int = 100,
    val heightPercent: Int = 49,
    val anchorBottom: Boolean = false,
    val bottomPercent: Int = 12,
    val blackWithOutline: Boolean = false,
) {
    internal val distancePercent get() = if (anchorBottom) bottomPercent else topPercent

    internal fun withDistancePercent(value: Int) =
        if (anchorBottom) copy(bottomPercent = value) else copy(topPercent = value)

    internal fun normalized() = copy(
        maxCards = maxCards.coerceIn(0, MAX_CARDS),
        topPercent = topPercent.coerceIn(4, 80),
        bottomPercent = bottomPercent.coerceIn(7, 80),
        horizontalPercent = horizontalPercent.coerceIn(0, 100),
        widthPercent = widthPercent.coerceIn(60, 100),
        heightPercent = heightPercent.coerceIn(15, 80),
    )

    internal fun bounds(screenWidth: Int, screenHeight: Int, density: Float): ExpandedListBounds {
        val side = minOf((16 * density).roundToInt(), screenWidth / 4)
        val available = (screenWidth - 2 * side).coerceAtLeast(1)
        val widest = minOf(available, (420 * density).roundToInt().coerceAtLeast(1))
        val width = (widest * widthPercent / 100f).roundToInt()
            .coerceIn(minOf(widest, (260 * density).roundToInt()), widest)
        val travel = available - width
        val left = side + (travel * horizontalPercent / 100f).roundToInt()
        // Keep the unlock gesture clear and leave room for a compact card.
        val bottom = (screenHeight - maxOf(40 * density, screenHeight * .07f)).roundToInt().coerceAtLeast(1)
        val minimum = minOf(bottom, (84 * density).roundToInt())
        val safeTop = minOf((screenHeight * .04f).roundToInt(), bottom - minimum)
        val nearInset = if (anchorBottom) screenHeight - bottom else safeTop
        val farLimit = if (anchorBottom) screenHeight - safeTop else bottom
        val offset = (screenHeight * distancePercent / 100f).roundToInt().coerceIn(nearInset, farLimit - minimum)
        val height = (screenHeight * heightPercent / 100f).roundToInt().coerceIn(minimum, farLimit - offset)
        val top = if (anchorBottom) screenHeight - offset - height else offset
        return ExpandedListBounds(left, top, width, height, travel, offset)
    }

    companion object {
        const val MAX_CARDS = 10
    }
}

internal data class ExpandedListBounds(
    val left: Int, val top: Int, val width: Int, val height: Int, val horizontalTravel: Int,
    val edgeOffset: Int,
)
