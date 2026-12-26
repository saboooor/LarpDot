package ca.saboor.larpdot.ui.overlay

import androidx.compose.ui.unit.IntRect
import ca.saboor.larpdot.service.ExpandedListLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FingerprintDodgeTest {
    private val sensor = IntRect(150, 550, 250, 650)
    private val viewport = IntRect(20, 400, 380, 800)

    private fun offset(vararg lines: IntRange, top: Int = 40, bottom: Int = 960) =
        fingerprintListOffset(sensor, viewport, lines.toList(), top, bottom, clearance = 4)

    @Test fun onlyMoveWhenTextCrossesTheOpening() {
        assertEquals(0, offset())
        assertEquals(0, offset(30..146, 254..290))
        assertEquals(0, fingerprintListOffset(sensor, IntRect(260, 400, 380, 800), listOf(180..220), 40, 960, 4))
    }

    @Test fun moveTheShortestDistanceInEitherDirection() {
        assertEquals(-24, offset(140..170))
        assertEquals(24, offset(230..270))
        assertEquals(-54, offset(140..170, 180..200))
    }

    @Test fun protectNeighboringTextAndRespectScreenEdges() {
        // A 44px shift up would cover the second label. Both fit below the sensor.
        assertEquals(94, offset(160..190, 260..290))
        assertEquals(94, offset(160..190, top = 395))
        assertEquals(-94, offset(210..240, bottom = 805))
        assertEquals(0, offset(170..230, top = 400, bottom = 800))
    }

    @Test fun aPartialOverlapAtTheSideUsesTheCircularEdge() {
        // At 30px from the center a 50px circle extends 40px vertically.
        assertEquals(-10, fingerprintListOffset(sensor, IntRect(230, 400, 380, 800), listOf(140..170), 40, 960, 0))
    }

    @Test fun powerButtonTransitionUsesOnlyTheActualOffsets() {
        val bounds = ExpandedListLayout().bounds(480, 1000, 1f)
        val movement = ExpandedListMorph(bounds, bounds, false, false, 1f)
        assertTrue(movement.inPlace)
        movement.offsets.lock = -32
        assertFalse(movement.inPlace)
        assertEquals(bounds.top - 32, movement.area.top)
        assertEquals(bounds.height + 32, movement.area.height)
        movement.offsets.ambient = -32
        assertTrue(movement.inPlace)
        assertEquals(bounds.height, movement.area.height)
    }
}
