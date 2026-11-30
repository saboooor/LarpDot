package ca.saboor.larpdot.ui.overlay

import ca.saboor.larpdot.cutout.CutoutInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickShadeSwipeOverlayTest {

    @Test
    fun boundsCoverGenerousTopRightStatusBarAndClearCutout() {
        val density = 3f
        val centerCutout = CutoutInfo(
            centerX = 540f,
            centerY = 72f,
            radiusPx = 39f,
            isAutoDetected = true,
            displayCornerRadiusPx = 108f,
        )
        val bounds = calculateRightShadeSwipeBounds(
            cutout = centerCutout,
            screenWidthPx = 1080,
            statusBarHeightPx = 108,
            density = density,
        )
        assertEquals((1080 * 0.58f).toInt(), bounds.xPx)
        assertEquals(1080, bounds.xPx + bounds.widthPx)
        assertEquals(0, bounds.yPx)
        // Includes minimal downward forgiveness past the status bar height
        assertEquals(108 + (2f * density).toInt(), bounds.heightPx)

        // Right-placed cutout pushes the zone further right so it never overlaps the camera.
        val rightCutout = centerCutout.copy(centerX = 800f, radiusPx = 40f)
        val rightBounds = calculateRightShadeSwipeBounds(
            cutout = rightCutout,
            screenWidthPx = 1080,
            statusBarHeightPx = 108,
            density = density,
        )
        assertTrue(rightBounds.xPx >= (800f + 40f + 14f * density).toInt())
        assertTrue(rightBounds.widthPx > 0)

        // Active compact island + right secondary bubble pushes the swipe zone strictly past the bubble.
        val bubbleClearBounds = calculateRightShadeSwipeBounds(
            cutout = centerCutout,
            screenWidthPx = 1080,
            statusBarHeightPx = 108,
            density = density,
            islandRightEdgePx = 820f,
        )
        assertEquals((820f + 10f * density).toInt(), bubbleClearBounds.xPx)
        assertEquals(1080 - bubbleClearBounds.xPx, bubbleClearBounds.widthPx)

        // When the island/announcement extends near the right screen edge, disable the strip cleanly.
        val fullWidthBounds = calculateRightShadeSwipeBounds(
            cutout = centerCutout,
            screenWidthPx = 1080,
            statusBarHeightPx = 108,
            density = density,
            islandRightEdgePx = 1030f,
        )
        assertEquals(0, fullWidthBounds.widthPx)
    }

    @Test
    fun swipeClassifierHandlesCurvedThumbFastFlicksAndSystemCancel() {
        val density = 3f
        // Normal downward swipe (and natural inward-angled thumb swipe)
        assertTrue(shouldTriggerRightShadeSwipe(dxPx = -18f, dyPx = 27f, density = density))
        // Fast short flick on move or release
        assertTrue(shouldTriggerRightShadeSwipe(dxPx = -6f, dyPx = 14f, density = density, velocityYPxPerSec = 750f))
        assertTrue(shouldTriggerRightShadeSwipe(dxPx = -6f, dyPx = 12f, density = density, velocityYPxPerSec = 500f, gestureEnded = true))
        // SystemUI pilfers top-bezel swipe early and sends ACTION_CANCEL
        assertTrue(shouldTriggerRightShadeSwipe(dxPx = -6f, dyPx = 12f, density = density, cancelled = true))
        // Tiny tap jitter does not trigger
        assertFalse(shouldTriggerRightShadeSwipe(dxPx = 2f, dyPx = 3f, density = density, gestureEnded = true))
        // Horizontal back-like swipe does not trigger
        assertFalse(shouldTriggerRightShadeSwipe(dxPx = -80f, dyPx = 24f, density = density))
        // Upward swipe does not trigger
        assertFalse(shouldTriggerRightShadeSwipe(dxPx = 0f, dyPx = -40f, density = density))

        // Tap detection identifies quick stationary taps for pass-through replay and rejects swipes/long-presses.
        assertTrue(isTapWithoutSwipe(dxPx = 4f, dyPx = 5f, durationMs = 120L, density = density))
        assertFalse(isTapWithoutSwipe(dxPx = 35f, dyPx = 5f, durationMs = 120L, density = density))
        assertFalse(isTapWithoutSwipe(dxPx = 2f, dyPx = 40f, durationMs = 120L, density = density))
        assertFalse(isTapWithoutSwipe(dxPx = 2f, dyPx = 2f, durationMs = 500L, density = density))
    }
}
