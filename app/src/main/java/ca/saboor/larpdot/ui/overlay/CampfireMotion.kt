package ca.saboor.larpdot.ui.overlay

import ca.saboor.larpdot.ui.theme.motionFraction

internal object CampfireMotion {
    // Spotlight's sides lead the bottom edge. In the reference, about 28%, 52%
    // and 72% of vertical travel correspond to 42%, 72% and 91% horizontally.
    // Ease to a stop at full width. The parent spring supplies the overshoot.
    fun width(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return p + p * (1f - p) * (.55f + .45f * p)
    }

    // Retain the live wings through the first part of the pull, in both directions.
    fun compactAlpha(progress: Float) = 1f - motionFraction(islandMorphFraction(progress), .035f, .40f)
}

/** Maps the single, fully measured Campfire page into the island's current bounds. */
internal data class CampfireViewport(
    val scale: Float,
    val offsetY: Float,
    val availableHeight: Float,
    private val openHeight: Int,
) {
    // Work in the page's coordinates. A short, scrollable screen still gets its
    // normal spacing when open, even if the whole header cannot fit at once.
    fun headerCompression(headerHeight: Int, fieldHeight: Int): Float =
        (minOf(headerHeight, openHeight) - availableHeight).coerceIn(0f, fieldHeight.toFloat())

    companion object {
        fun fit(
            width: Int, height: Int, top: Int,
            fullWidth: Int, fullHeight: Int, fullTop: Int,
        ): CampfireViewport {
            // Both axes inherit the same scale so letters and icons keep their shape.
            // The shell itself already carries the press, stretch and spring transforms.
            val scale = width.coerceAtLeast(1).toFloat() / fullWidth.coerceAtLeast(1)
            val visible = (height - top).coerceAtLeast(0)
            return CampfireViewport(
                scale = scale,
                offsetY = top - fullTop * scale,
                availableHeight = visible / scale,
                openHeight = (fullHeight - fullTop).coerceAtLeast(0),
            )
        }
    }
}
