package ca.saboor.larpdot.ui.overlay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

/**
 * Android's velocity estimate can miss a flick with only one MOVE, or none at all.
 * Use the stroke's speed as a floor only for a short, uninterrupted downward motion.
 */
internal class SwipeDownFlick {
    private var startMs = 0L
    private var startY = 0f
    private var furthestY = 0f
    private var furthestMs = 0L

    fun start(timeMs: Long, y: Float = 0f) {
        startMs = timeMs
        startY = y
        furthestY = y
        furthestMs = timeMs
    }

    fun move(timeMs: Long, y: Float) {
        if (y > furthestY) {
            furthestY = y
            furthestMs = timeMs
        }
    }

    fun releaseVelocity(timeMs: Long, y: Float, tracked: Float, density: Float): Float {
        val duration = timeMs - startMs
        val distance = y - startY
        if (duration !in 1L..120L || distance < 6f * density ||
            furthestY - y > 2f * density || tracked < -100f * density
        ) return tracked
        // The top-edge window can delay UP by several frames. Keep the speed
        // at the last downward MOVE for a brief lift, never for a held drag.
        val movingMs = furthestMs - startMs
        val beforeLift = if (movingMs > 0L && timeMs - furthestMs in 0L..70L && furthestY - startY >= 6f * density) {
            (furthestY - startY) * 1000f / movingMs
        } else 0f
        return maxOf(tracked, distance * 1000f / duration, beforeLift)
    }
}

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
