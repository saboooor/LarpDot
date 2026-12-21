package ca.saboor.larpdot.ui.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CampfireMotionTest {
    @Test fun liveContentYieldsGraduallyAsTheNewLayoutGrows() {
        assertEquals(1f, CampfireMotion.compactAlpha(0f), 0f)
        assertTrue(CampfireMotion.compactAlpha(.10f) > .8f)
        assertTrue(CampfireMotion.compactAlpha(.22f) in 0.4f..0.6f)
        assertEquals(0f, CampfireMotion.compactAlpha(.4f), 0f)
    }

    @Test fun sidesLeadTheBottomEdgeLikeTheRecordedSpotlightOpening() {
        // Normalized against the 420 x 78 and 1040 x 212 reference frames,
        // excluding the free spring at the end of the opening.
        val frames = listOf(543 to 95, 683 to 116, 751 to 128, 869 to 148, 955 to 168, 987 to 174)
        for ((width, height) in frames) {
            val travel = (height - 78) / 134f
            assertEquals((width - 420) / 620f, CampfireMotion.width(travel), .025f)
        }
    }

    @Test fun pageScaleFollowsTheVisibleWidthAndKeepsItsInsets() {
        val compact = CampfireViewport.fit(180, 34, 34, 400, 200, 30)
        val midway = CampfireViewport.fit(300, 117, 32, 400, 200, 30)
        val open = CampfireViewport.fit(400, 200, 30, 400, 200, 30)
        assertEquals(0f, compact.availableHeight, 0f)
        assertEquals(.75f, midway.scale, 0f)
        assertEquals(32f, 30f * midway.scale + midway.offsetY, .001f)
        assertEquals(85f, midway.availableHeight * midway.scale, .001f)
        assertEquals(1f, open.scale, 0f)
        assertEquals(0f, open.offsetY, 0f)
        assertEquals(0f, open.headerCompression(156, 56), 0f)
        assertEquals(56f, compact.headerCompression(156, 56), 0f)
    }

    @Test fun aShortScrollableCardKeepsNormalSpacingWhenOpen() {
        val open = CampfireViewport.fit(400, 126, 30, 400, 126, 30)
        assertEquals(0f, open.headerCompression(156, 56), 0f)
    }

    @Test fun theSamePullRetracesBothLayersOnReversal() {
        val samples = (0..100).map { it / 100f }
        val widths = samples.map(CampfireMotion::width)
        val wings = samples.map(CampfireMotion::compactAlpha)
        assertEquals(0f, CampfireMotion.width(-.1f), 0f)
        assertEquals(1f, CampfireMotion.width(1.15f), 0f)
        assertTrue(widths.zipWithNext().all { (a, b) -> a <= b })
        assertTrue(wings.zipWithNext().all { (a, b) -> a >= b })
        assertEquals(widths.reversed(), samples.reversed().map(CampfireMotion::width))
        assertEquals(wings.reversed(), samples.reversed().map(CampfireMotion::compactAlpha))
    }
}
