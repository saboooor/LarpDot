package ca.saboor.larpdot.ui.overlay

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.media.ArtworkColors
import ca.saboor.larpdot.service.OutlineSampleRegion
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.canSampleIslandOutline
import ca.saboor.larpdot.service.computePerimeterSamplePoints
import ca.saboor.larpdot.service.dynamicIslandOutlineStrength
import ca.saboor.larpdot.service.resolveIslandOutlineStrength
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandPresentationTest {
    @Test fun musicColorsResolveToTheSamePaletteAcrossElements() {
        val artwork = ArtworkColors(Color.Red, Color.Blue)
        assertEquals(artwork, artwork.forMusicElement(OverlayPreferences.MusicColorMode.GRADIENT))
        assertEquals(ArtworkColors(Color.Red, Color.Red), artwork.forMusicElement(OverlayPreferences.MusicColorMode.SOLID))
        assertEquals(ArtworkColors(Color.White, Color.White), artwork.forMusicElement(OverlayPreferences.MusicColorMode.WHITE))
    }

    @Test fun allProvidersUseTheSameOrientationRules() {
        for (type in IslandType.entries) {
            val model = IslandModel(type, {}, presentation = IslandPresentation(compactExtra = 80.dp, landscapeExtra = 60.dp))
            assertEquals(104.dp, model.presentation.width(24.dp, 28.dp, false))
            assertEquals(28.dp, model.presentation.height(24.dp, 28.dp, false))
            assertEquals(28.dp, model.presentation.width(24.dp, 28.dp, true))
            assertEquals(84.dp, model.presentation.height(24.dp, 28.dp, true))
        }
    }

    @Test fun asymmetricMediaWingsOverrideCompactExtraOnlyInPortrait() {
        val presentation = IslandPresentation(compactExtra = 80.dp)
        assertEquals(144.dp, presentation.width(24.dp, 28.dp, false, 120.dp))
        assertEquals(28.dp, presentation.width(24.dp, 28.dp, true, 120.dp))
    }

    @Test fun expandedMusicWidthsFitNarrowPortraitWindows() {
        val compact = 0f
        val full = 1f
        assertEquals(232.dp, expandedMediaCardWidth(compact, 280.dp, 16.dp))
        assertEquals(232.dp, expandedMediaCardWidth(compact, 320.dp, 16.dp))
        assertEquals(248.dp, expandedMediaCardWidth(compact, 360.dp, 16.dp))
        assertEquals(248.dp, expandedMediaCardWidth(compact, 448.dp, 16.dp))
        assertEquals(260.dp, expandedMediaCardWidth(0.5f, 320.dp, 16.dp))
        assertEquals(288.dp, expandedMediaCardWidth(full, 320.dp, 16.dp))
    }

    @Test fun islandOutlineFadesWithVisibility() {
        assertEquals(0f, islandOutlineColor(0f).alpha, 0f)
        assertEquals(19f / 255f, islandOutlineColor(0.4f).alpha, 0.0001f)
        assertEquals(48f / 255f, islandOutlineColor(1f).alpha, 0.0001f)
        assertEquals(0f, islandOutlineColor(1f, enabled = false).alpha, 0f)
        assertEquals(Color(0x1300FF00), islandOutlineColor(0.4f, color = Color.Green))
    }

    @Test fun dynamicIslandOutlineFadesAcrossNearBlackBackgrounds() {
        fun uniform(argb: Int) = dynamicIslandOutlineStrength(List(20) { argb })
        assertEquals(1f, uniform(0xFF000000.toInt()), 0f)
        assertEquals(2f / 3f, uniform(0xFF060606.toInt()), 0.001f)
        assertEquals(1f / 3f, uniform(0xFF0C0C0C.toInt()), 0.001f)
        assertEquals(0f, uniform(0xFF141218.toInt()), 0f)
        assertEquals(0f, dynamicIslandOutlineStrength(emptyList()), 0f)

        val blackWithIcons = List(16) { 0xFF000000.toInt() } + List(4) { 0xFFFFFFFF.toInt() }
        assertEquals(1f, dynamicIslandOutlineStrength(blackWithIcons), 0f)
        val darkPatchOnBrightBackground = List(4) { 0xFF000000.toInt() } + List(16) { 0xFFFFFFFF.toInt() }
        assertEquals(0f, dynamicIslandOutlineStrength(darkPatchOnBrightBackground), 0f)

        assertEquals(0f, resolveIslandOutlineStrength(OverlayPreferences.IslandOutlineMode.OFF, 1f), 0f)
        assertEquals(1f, resolveIslandOutlineStrength(OverlayPreferences.IslandOutlineMode.ON, 0f), 0f)
        assertEquals(0.4f, resolveIslandOutlineStrength(OverlayPreferences.IslandOutlineMode.DYNAMIC, 0.4f), 0f)
    }

    @Test fun outlineSamplingOnlyRunsOnTheSettledCompactIsland() {
        assertFalse(canSampleIslandOutline(isExpanded = true, isMorphing = true))
        assertFalse(canSampleIslandOutline(isExpanded = true, isMorphing = false))
        // The compact touch target becomes active before the expanded surface finishes collapsing.
        assertFalse(canSampleIslandOutline(isExpanded = false, isMorphing = true))
        assertTrue(canSampleIslandOutline(isExpanded = false, isMorphing = false))
    }

    @Test fun quickCollapseCanOnlyReuseTheSameRecentOutlineReading() {
        val sample = OutlineSampleRegion(Rect(400f, 18f, 680f, 90f), listOf(Rect(696f, 18f, 768f, 90f)))
        val restored = sample.copy()
        assertFalse(restored.needsSample(previous = null, sampled = sample, sampleAgeMs = 1200))
        assertTrue(restored.needsSample(previous = null, sampled = sample, sampleAgeMs = 5000))
        // The underlying app or window changed during the expansion.
        assertTrue(restored.needsSample(previous = null, sampled = null, sampleAgeMs = 1200))
        assertTrue(restored.copy(excluded = emptyList()).needsSample(null, sample, 1200))
        assertTrue(restored.copy(primary = sample.primary.translate(6f, 0f)).needsSample(null, sample, 1200))
    }

    @Test fun smallLayoutStepsCompareAgainstTheLastSampledPosition() {
        val start = OutlineSampleRegion(Rect(400f, 18f, 680f, 90f), emptyList())
        val middle = start.copy(primary = start.primary.translate(15f, 0f))
        val end = middle.copy(primary = middle.primary.translate(15f, 0f))
        assertFalse(middle.needsSample(start, start, 50))
        assertTrue(end.needsSample(middle, start, 100))
    }

    @Test fun onlyWindowsCoveringTheOutlineOrItsSampleMarginAffectTheReading() {
        val area = OutlineSampleRegion(Rect(400f, 18f, 680f, 90f), emptyList())
        assertTrue(area.overlapsWindow(0, 0, 1080, 2400))
        assertTrue(area.overlapsWindow(0, 0, 1080, 80))
        assertTrue(area.overlapsWindow(0, 98, 1080, 2400))
        assertFalse(area.overlapsWindow(0, 99, 1080, 2400))
        assertFalse(area.overlapsWindow(0, 1400, 1080, 2400))
        assertFalse(area.overlapsWindow(0, 0, 392, 2400))
        assertFalse(area.overlapsWindow(689, 0, 1080, 2400))
    }

    @Test fun outlineSamplesStayOutsideTheIslandAndSecondaryBubbles() {
        // Sample points stay outside both the main pill and any secondary bubbles
        val pill = Rect(400f, 18f, 680f, 90f)
        val secondary = Rect(696f, 18f, 768f, 90f)
        val points = computePerimeterSamplePoints(pill, listOf(secondary), screenWidth = 1080, screenHeight = 2400)
        assertTrue(points.isNotEmpty())
        assertTrue(points.none { (x, y) -> x.toFloat() in pill.left..pill.right && y.toFloat() in pill.top..pill.bottom })
        assertTrue(points.none { (x, y) -> x.toFloat() in secondary.left..secondary.right && y.toFloat() in secondary.top..secondary.bottom })
    }
}
