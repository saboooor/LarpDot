package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import ca.saboor.larpdot.ui.theme.LarpMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class IslandLiquidEffectsTest {

    @Test
    fun liquidSplitAndMergeFollowTheSameCurveAtHalfSpeed() {
        for (entering in listOf(true, false)) {
            for (speed in listOf(0.5f, 0.72f, 1f, 1.32f, 2f)) {
                fun animation(liquid: Boolean) = TargetBasedAnimation(
                    animationSpec = LarpMotion.islandSecondaryRevealSpring(
                        entering = entering,
                        speedMultiplier = if (liquid) speed else speed * 1.2f,
                        visibilityThreshold = 0.0005f,
                        liquid = liquid,
                    ),
                    typeConverter = Float.VectorConverter,
                    initialValue = if (entering) 0f else 1f,
                    targetValue = if (entering) 1f else 0f,
                )
                val original = animation(liquid = false)
                val slowed = animation(liquid = true)
                for (ms in 16L..320L step 16L) {
                    val time = ms * 1_000_000L
                    assertEquals(original.getValueFromNanos(time), slowed.getValueFromNanos(2 * time), 0.001f)
                }
            }
        }
    }

    @Test
    fun bubbleGrowsFromShellBeforeGapOpensAndIconAppears() {
        val growing = bubbleMorph(0.35f, liquid = true)
        assertTrue(growing.extent > 0f)
        assertEquals(1f, growing.connection, 0f)
        assertEquals(0f, growing.gap, 0f)
        assertEquals(0f, growing.contentAlpha, 0f)
        val separating = bubbleMorph(0.65f, liquid = true)
        assertTrue(separating.pinch in 0.1f..0.9f)
        assertTrue(separating.gap > 0f)
        assertTrue(separating.contentAlpha in 0.1f..0.9f)
        assertEquals(1f, separating.connection, 0f)
    }

    @Test
    fun bubbleRemainsInItsSlotAndSettlesWithoutAConnection() {
        val frames = (-5..105).map { bubbleMorph(it / 100f, liquid = true) }
        assertEquals(BubbleMorph(0f, 0f, 0f, 0f, 0f), frames.first())
        assertEquals(BubbleMorph(1f, 1f, 1f, 1f, 0f), frames.last())
        frames.zipWithNext().forEach { (a, b) ->
            assertTrue(a.extent <= b.extent && a.gap <= b.gap && a.pinch <= b.pinch)
            assertTrue(a.contentAlpha <= b.contentAlpha)
            if (b.gap > 0f && b.connection == 0f) {
                assertEquals(1f, b.extent, 0f)
                assertEquals(1f, b.contentAlpha, 0f)
            }
        }
    }

    @Test
    fun disablingLiquidMotionNeverJoinsTheShells() {
        for (frame in 0..100) {
            val morph = bubbleMorph(frame / 100f, liquid = false)
            assertEquals(0f, morph.connection, 0f)
            assertEquals(morph.extent, morph.gap, 0f)
        }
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
    fun verticalPullBlurFraction_isZeroNearRestAndCapped() {
        assertEquals(0f, verticalPullBlurFraction(0f, 24f), 1e-5f)
        assertEquals(0f, verticalPullBlurFraction(2.4f, 24f), 1e-5f)
        val mid = verticalPullBlurFraction(14.4f, 24f)
        val max = verticalPullBlurFraction(24f, 24f)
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
