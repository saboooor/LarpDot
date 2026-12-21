package ca.saboor.larpdot.ui.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CampfireMotionTest {
    @Test fun indexKeepsProfileCopiesAndReusesAlphabeticalOrderWithinRanks() {
        val apps = listOf("Road-Maps", "Maps", "Dreamap", "Pro_map", "Mapping", "Maps", "Weather")
        var reads = 0
        val index = CampfireSearchIndex(apps.indices.toList()) {
            reads++
            apps[it]
        }
        assertEquals(listOf(4, 1, 5, 3, 0, 2), index.matches("  MaP "))
        assertEquals(listOf(1, 5, 0), index.matches("MAPS"))
        assertTrue(index.matches("  ").isEmpty())
        assertTrue(index.matches("missing").isEmpty())
        assertEquals(apps.size, reads)
    }

    @Test fun indexedNamesKeepCaseInsensitivePrefixesWordsAndSubstrings() {
        val apps = listOf("My İstanbul", "İstanbul", "ΟΔΟΣ", "Οδός", "𐐀𐐁𐐂", "Daily-İzmir")
        val index = CampfireSearchIndex(apps) { it }
        assertEquals(listOf("İstanbul", "My İstanbul"), index.matches("is"))
        assertEquals(listOf("Daily-İzmir"), index.matches("ız"))
        assertEquals(listOf("ΟΔΟΣ"), index.matches("οσ"))
        assertEquals(listOf("𐐀𐐁𐐂"), index.matches("𐐨𐐩"))
    }

    @Test fun newPullCatchesTheClosingFrameThenTracksOnlyFreshPixels() {
        val pull = SwipeDownPull(initialDyPx = 14f, triggerRangePx = 125f, caughtProgress = .42f)
        assertEquals(.42f, pull.progress, .0001f)
        pull.dragTo(24f)
        pull.measureTravel(250f)
        assertEquals(.46f, pull.progress, .0001f)
        pull.dragTo(14f)
        assertEquals(.42f, pull.progress, .0001f)
        pull.measureTravel(350f)
        assertEquals(.3f, pull.progress, .0001f)
        pull.dragTo(-91f)
        assertEquals(0f, pull.progress, .0001f)
        assertEquals(0f, pull.commitProgress, .0001f)

        val earlyReverse = SwipeDownPull(initialDyPx = 14f, triggerRangePx = 100f, caughtProgress = .20f)
        earlyReverse.dragTo(-16f)
        earlyReverse.measureTravel(300f)
        assertEquals(.10f, earlyReverse.progress, .0001f)
    }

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
