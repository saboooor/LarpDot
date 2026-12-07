package ca.saboor.larpdot.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingTextTest {

    @Test
    fun parseRollingNumericValueHandlesClocksPercentagesAndMetrics() {
        assertEquals(84.0, parseRollingNumericValue("1:24")!!, 0.001)
        assertEquals(84.0, parseRollingNumericValue("-1:24")!!, 0.001)
        assertEquals(3665.0, parseRollingNumericValue("1:01:05")!!, 0.001)
        assertEquals(76.0, parseRollingNumericValue("76%")!!, 0.001)
        assertEquals(1.25, parseRollingNumericValue("1.25x")!!, 0.001)
        assertEquals(128.0, parseRollingNumericValue("128 BPM")!!, 0.001)
        assertEquals(27.5, parseRollingNumericValue("27.5W")!!, 0.001)
        assertNull(parseRollingNumericValue("VPN Active"))
        assertNull(parseRollingNumericValue(""))
    }

    @Test
    fun inferRollDirectionMatchesIncreasingDecreasingAndForcedOverrides() {
        // Elapsed timer counting up rolls upward (+1)
        assertEquals(1, inferRollDirection("0:14", "0:15"))
        // Remaining countdown rolling from -1:24 to -1:23 rolls downward (-1)
        assertEquals(-1, inferRollDirection("-1:24", "-1:23"))
        // Battery charging rolls up, discharging rolls down
        assertEquals(1, inferRollDirection("75%", "76%"))
        assertEquals(-1, inferRollDirection("76%", "75%"))
        // Explicit override takes priority
        assertEquals(-1, inferRollDirection("0:14", "0:15", forcedDirection = -1))
        assertEquals(1, inferRollDirection("10", "9", forcedDirection = 1))
        // Non-numeric text defaults to smooth upward roll (+1)
        assertEquals(1, inferRollDirection("Ring", "Vibrate"))
    }

    @Test
    fun counterCandidateClassificationDistinguishesNumbersFromLabels() {
        assertTrue(isRollingCounterCandidate("14:23"))
        assertTrue(isRollingCounterCandidate("-2:05"))
        assertTrue(isRollingCounterCandidate("76%"))
        assertTrue(isRollingCounterCandidate("128 BPM"))
        assertTrue(isRollingCounterCandidate("1.5x"))
        assertTrue(isRollingCounterCandidate("15m"))
        assertTrue(isRollingCounterCandidate("27W"))

        assertFalse(isRollingCounterCandidate("Turn right on Main St"))
        assertFalse(isRollingCounterCandidate("VPN Active"))
        assertFalse(isRollingCounterCandidate("Bohemian Rhapsody"))
        assertFalse(isRollingCounterCandidate(""))
    }

    @Test
    fun rollingDurationScalesWithAnimationSpeedAndClampsMinimum() {
        assertEquals(220, rollingDurationMs(220, 1.0f))
        assertEquals(110, rollingDurationMs(220, 0.5f))
        assertEquals(80, rollingDurationMs(100, 0.2f))
        assertEquals(440, rollingDurationMs(220, 2.5f))
    }
}
