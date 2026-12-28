package ca.saboor.larpdot.ui.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun latinAccentMatchesFollowExistingResultsAndKeepBothProfiles() {
        val names = listOf("Café", "Cafe", "Cafe Cloud", "My Café", "Café", "LaCafe")
        val index = CampfireSearchIndex(names.indices.toList()) { names[it] }
        assertEquals(listOf(1, 2, 5, 0, 4, 3), index.matches("cafe"))
        assertEquals(listOf(0, 4, 3, 1, 2, 5), index.matches("CAFÉ"))
        assertEquals(listOf(1, 2, 0, 4, 5, 3), index.matches("cafe\u0301"))
    }

    @Test fun joinedNamesWorkInEitherDirectionWithoutChangingTheFirstMatch() {
        val names = listOf("Google Play Store", "Play Store", "PlayStore", "Play.Store", "Play‑Store")
        val index = CampfireSearchIndex(names.indices.toList()) { names[it] }
        assertEquals(listOf(2, 1, 3, 4, 0), index.matches("playstore"))
        assertEquals(listOf(1, 0, 3, 2, 4), index.matches("PLAY STORE"))
        assertEquals(listOf(1, 3, 2, 4, 0), index.matches("play_store"))
    }

    @Test fun separatorsAloneNeverMatchEverythingAndMeaningfulMarksStayDistinct() {
        val names = listOf("C++", "C#", "My-App", "ピアノ", "ヒアノ", "Οδός", "Déjà Vu")
        val index = CampfireSearchIndex(names) { it }
        assertEquals(listOf("My-App"), index.matches("-"))
        assertTrue(index.matches(" . ").isEmpty())
        assertEquals(listOf("C++"), index.matches("c++"))
        assertEquals(listOf("ヒアノ"), index.matches("ヒアノ"))
        assertTrue(index.matches("οδοσ").isEmpty())
        assertEquals(listOf("Déjà Vu"), index.matches("dejavu"))
    }

    @Test fun initialsComeAfterExistingMatchesAndPreserveProfileCopies() {
        val names = listOf("WhatsApp", "WA Maps", "My WA", "Away", "W-A", "WhatsApp", "Weather Alerts")
        val index = CampfireSearchIndex(names.indices.toList()) { names[it] }
        assertEquals(listOf(1, 2, 3, 4, 6, 0, 5), index.matches("wa"))
        assertEquals(listOf(4, 1, 3, 2, 6, 0, 5), index.matches("W-A"))
    }

    @Test fun initialsRecognizeMixedCaseWordsAndKeepMeaningfulMarks() {
        val names = listOf("YouTube Music", "Play‑Store", "Google Play Store", "École.Mobile",
            "ピアノ メモ", "ヒアノ メモ", "𐐀𐐁 𐐂", "Explore", "TV")
        val index = CampfireSearchIndex(names) { it }
        assertEquals(listOf("YouTube Music"), index.matches("  YTM "))
        assertEquals(listOf("Play‑Store"), index.matches("ps"))
        assertEquals(listOf("Google Play Store"), index.matches("g.p.s."))
        assertEquals(listOf("YouTube Music", "École.Mobile"), index.matches("em"))
        assertEquals(listOf("ピアノ メモ"), index.matches("ピメ"))
        assertEquals(listOf("ピアノ メモ"), index.matches("ヒ\u309aメ"))
        assertEquals(listOf("𐐀𐐁 𐐂"), index.matches("𐐨𐐪"))
        assertTrue(index.matches("eo").isEmpty())
        assertEquals(listOf("TV"), index.matches("tv"))
    }

    @Test fun fastShortSwipeOpensEvenWhenTheTrackerMissesTheRelease() {
        for (density in listOf(1f, 3f)) {
            val flick = SwipeDownFlick()
            flick.start(1000L)
            val dy = 12f * density
            flick.move(1050L, dy)
            val velocity = flick.releaseVelocity(1050L, dy, 0f, density)
            assertEquals(240f * density, velocity, .01f)
            assertTrue(shouldCommitSwipeDownPull(.09f, velocity, density))
            assertFalse(shouldCommitSwipeDownPull(.09f, velocity, density, SwipeDownSensitivity.TIGHT))
            assertEquals(800f, flick.releaseVelocity(1050L, dy, 800f, density), .01f)
            assertEquals(0f, flick.releaseVelocity(1200L, dy, 0f, density), 0f)
        }
    }

    @Test fun delayedFingerUpKeepsRecentFlickSpeedUntilTheUserPauses() {
        val flick = SwipeDownFlick()
        flick.start(0L)
        flick.move(34L, 27f)
        assertTrue(shouldCommitSwipeDownPull(.10f, flick.releaseVelocity(85L, 39f, 0f, 3f), 3f))
        assertFalse(shouldCommitSwipeDownPull(.10f, flick.releaseVelocity(118L, 39f, 0f, 3f), 3f))
    }

    @Test fun tapsReversalsAndFingerChangesDoNotInheritFlickSpeed() {
        val flick = SwipeDownFlick()
        flick.start(0L)
        assertEquals(0f, flick.releaseVelocity(10L, 3f, 0f, 1f), 0f)
        flick.move(36L, 21f)
        assertEquals(0f, flick.releaseVelocity(48L, 14f, 0f, 1f), 0f)
        assertEquals(-350f, flick.releaseVelocity(48L, 20f, -350f, 1f), 0f)
        flick.start(50L, 21f)
        assertEquals(0f, flick.releaseVelocity(62L, 22f, 0f, 1f), 0f)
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
