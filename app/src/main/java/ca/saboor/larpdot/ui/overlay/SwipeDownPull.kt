package ca.saboor.larpdot.ui.overlay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

/** One pull, from recognition until the forwarding window receives UP or CANCEL. */
internal class SwipeDownPull(
    initialDyPx: Float,
    private val triggerRangePx: Float,
    private val caughtProgress: Float = 0f,
) {
    private var lastDyPx = initialDyPx
    // When catching a closing card the movement up to recognition is touch
    // slop. Start at its last visible sample, then add only fresh travel.
    private var distancePx = if (caughtProgress > 0f) caughtProgress * triggerRangePx else initialDyPx
    private var measuredTravelPx: Float? = null
    private val travelPx get() = measuredTravelPx ?: triggerRangePx

    var progress by mutableFloatStateOf(interactivePullProgress(distancePx, triggerRangePx))
        private set

    // The slot height is only an estimate. A feed or widget can make the actual
    // bottom edge travel much farther. Keep the pixels already dragged on remeasure.
    fun measureTravel(pixels: Float) {
        if (pixels <= 0f || measuredTravelPx == pixels) return
        if (measuredTravelPx == null && caughtProgress > 0f) {
            distancePx = (distancePx + caughtProgress * (pixels - triggerRangePx)).coerceAtLeast(0f)
        }
        measuredTravelPx = pixels
        progress = interactivePullProgress(distancePx, pixels)
    }

    fun reanchor() {
        lastDyPx = 0f
    }

    fun dragTo(dyPx: Float) {
        val delta = dyPx - lastDyPx
        lastDyPx = dyPx
        // On the return trip start from the visible edge. Otherwise the user
        // has to undo all the resisted travel before the card starts closing.
        distancePx = if (delta < 0f && progress > 1f && measuredTravelPx != null) {
            interactivePullDistance(progress + delta / travelPx, travelPx)
        } else if (caughtProgress > 0f && measuredTravelPx == null) {
            // A short estimated range can cross zero before the real edge does.
            distancePx + delta
        } else (distancePx + delta).coerceAtLeast(0f)
        progress = interactivePullProgress(distancePx, travelPx)
    }

    // Keep the user's release threshold independent of the measured content.
    val commitProgress get() = interactivePullProgress(distancePx, triggerRangePx)

    fun releaseVelocity(pixelsPerSecond: Float) = islandSwipeProgressVelocity(pixelsPerSecond, travelPx)
}
