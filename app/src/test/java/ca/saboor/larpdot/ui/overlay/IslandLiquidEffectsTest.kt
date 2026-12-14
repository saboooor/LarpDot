package ca.saboor.larpdot.ui.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import ca.saboor.larpdot.ui.theme.LarpMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class IslandLiquidEffectsTest {

    @Test
    fun computeMitosisActivity_isZeroAtRestAndPeaksMidSplit() {
        assertEquals(0f, computeMitosisActivity(emptyList()), 1e-5f)
        assertEquals(0f, computeMitosisActivity(listOf(0f, 1f)), 1e-5f)
        assertEquals(0f, computeMitosisActivity(listOf(1.04f, -0.02f)), 1e-5f)
        assertEquals(1f, computeMitosisActivity(listOf(0.5f)), 1e-4f)
        assertEquals(1f, computeMitosisActivity(listOf(0.2f, 0.5f, 1.0f)), 1e-4f)
        assertTrue(computeMitosisActivity(listOf(0.25f)) in 0.65f..0.75f)
    }

    @Test
    fun asymmetricRubberbandOffset_resistsCompressionStifferThanStretch() {
        val maxTravel = 36f
        assertEquals(0f, asymmetricRubberbandOffset(0f, maxTravel), 1e-5f)

        val pullDown = asymmetricRubberbandOffset(24f, maxTravel, compressNegative = true)
        val pushUp = asymmetricRubberbandOffset(-24f, maxTravel, compressNegative = true)
        assertTrue(pullDown > 0f && pullDown < maxTravel)
        assertTrue(pushUp < 0f && abs(pushUp) < maxTravel * APPLE_Y_RUBBERBAND_COMPRESS)
        assertTrue(
            "Upward compression should resist much stiffer than downward stretch",
            abs(pushUp) < pullDown * 0.55f,
        )

        // Velocity derivative stays in (0, 1] and decays smoothly with drag distance
        val v0 = asymmetricRubberbandVelocityRatio(0f, maxTravel)
        val vFar = asymmetricRubberbandVelocityRatio(100f, maxTravel)
        assertEquals(1f, v0, 1e-5f)
        assertTrue(vFar in 0f..0.2f)
    }

    @Test
    fun incompressibleCrossAxisScale_preservesFluidVolumeWithinSafeBounds() {
        assertEquals(1f, incompressibleCrossAxisScale(1f), 1e-5f)
        val narrowed = incompressibleCrossAxisScale(1.22f)
        assertTrue("Horizontal stretch should gently narrow vertical axis", narrowed in 0.88f..0.99f)
        val widened = incompressibleCrossAxisScale(0.80f)
        assertTrue("Compression should gently widen cross axis", widened in 1.01f..1.08f)
    }

    @Test
    fun dragStretchBlurFraction_isZeroNearRestAndCapped() {
        assertEquals(0f, dragStretchBlurFraction(0f, 0f, 24f), 1e-5f)
        assertEquals(0f, dragStretchBlurFraction(0.10f, 0f, 24f), 1e-5f)
        val mid = dragStretchBlurFraction(0.60f, 0f, 24f)
        val max = dragStretchBlurFraction(1.0f, 24f, 24f)
        assertTrue(mid in 0.1f..0.5f)
        assertEquals(0.72f, max, 1e-4f)
    }

    @Test
    fun touchLeanAndPivot_mapCenterToNeutralAndClampEdges() {
        val size = IntSize(200, 40)
        assertEquals(Offset.Zero, computeTouchLeanNormalized(Offset(100f, 20f), size))
        assertEquals(Offset(-1f, -1f), computeTouchLeanNormalized(Offset(-50f, -10f), size))
        assertEquals(Offset(1f, 1f), computeTouchLeanNormalized(Offset(300f, 90f), size))
        assertEquals(0.5f, touchBiasPivot(0f), 1e-5f)
        assertTrue(touchBiasPivot(1f) > 0.6f)
        assertTrue(touchBiasPivot(-1f) < 0.4f)
    }

    @Test
    fun larpMotionAppleSprings_preserveAsymmetricDampingAndContextScaling() {
        val present = LarpMotion.islandPresentSpring<Float>(speedMultiplier = 1f)
        val dismiss = LarpMotion.islandDismissSpring<Float>(speedMultiplier = 1f)
        assertEquals(0.816f, present.dampingRatio, 1e-4f)
        assertEquals(1.0f, dismiss.dampingRatio, 1e-4f)
        assertTrue("Dismiss should be stiffer/snappier than present", dismiss.stiffness > present.stiffness)

        val arrival = LarpMotion.islandSecondaryRevealSpring<Float>(entering = true, speedMultiplier = 1f)
        val departure = LarpMotion.islandSecondaryRevealSpring<Float>(entering = false, speedMultiplier = 1f)
        assertTrue("Departure should be critically damped", departure.dampingRatio == 1.0f)
        assertTrue("Departure should be faster than arrival", departure.stiffness > arrival.stiffness)

        val baseResize = LarpMotion.islandResize<Float>(speedMultiplier = 1f)
        val replacementResize = LarpMotion.islandResize<Float>(
            speedMultiplier = 1f,
            responseScale = LarpMotion.EXPANDED_REPLACEMENT_RESPONSE_SCALE,
        )
        assertTrue("Expanded replacement should be faster than base resize", replacementResize.stiffness > baseResize.stiffness)
    }
}
