package ca.saboor.larpdot.service

import android.view.Display
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityWakeControllerTest {

    @Test
    fun triggersOnlyOnInteractiveProximityBlackoutNotPowerButtonOrPocket() {
        // Call proximity blackout: display turns OFF while device remains interactive and sensor is near.
        assertTrue(
            shouldTriggerProximityWake(
                previousDisplayState = Display.STATE_ON,
                currentDisplayState = Display.STATE_OFF,
                isInteractive = true,
                isProximityNear = true,
                msSinceProximityNear = 100L,
                msSinceLastWake = 5_000L,
                alreadyWokeForCurrentCover = false,
            ),
        )

        // Power button press: isInteractive becomes false -> must NOT wake.
        assertFalse(
            shouldTriggerProximityWake(
                previousDisplayState = Display.STATE_ON,
                currentDisplayState = Display.STATE_OFF,
                isInteractive = false,
                isProximityNear = true,
                msSinceProximityNear = 100L,
                msSinceLastWake = 5_000L,
                alreadyWokeForCurrentCover = false,
            ),
        )

        // Sensor not covered -> must NOT wake.
        assertFalse(
            shouldTriggerProximityWake(
                previousDisplayState = Display.STATE_ON,
                currentDisplayState = Display.STATE_OFF,
                isInteractive = true,
                isProximityNear = false,
                msSinceProximityNear = 10_000L,
                msSinceLastWake = 5_000L,
                alreadyWokeForCurrentCover = false,
            ),
        )

        // Already woke for the same cover cycle -> must NOT loop.
        assertFalse(
            shouldTriggerProximityWake(
                previousDisplayState = Display.STATE_ON,
                currentDisplayState = Display.STATE_OFF,
                isInteractive = true,
                isProximityNear = true,
                msSinceProximityNear = 100L,
                msSinceLastWake = 5_000L,
                alreadyWokeForCurrentCover = true,
            ),
        )

        // Within cooldown window -> must NOT re-trigger.
        assertFalse(
            shouldTriggerProximityWake(
                previousDisplayState = Display.STATE_ON,
                currentDisplayState = Display.STATE_OFF,
                isInteractive = true,
                isProximityNear = true,
                msSinceProximityNear = 100L,
                msSinceLastWake = 500L,
                alreadyWokeForCurrentCover = false,
            ),
        )

        // Display turned OFF slightly before sensor callback delivered near=true -> must still wake.
        assertTrue(
            shouldTriggerProximityWake(
                previousDisplayState = Display.STATE_OFF,
                currentDisplayState = Display.STATE_OFF,
                isInteractive = true,
                isProximityNear = true,
                msSinceProximityNear = 0L,
                msSinceLastWake = 5_000L,
                alreadyWokeForCurrentCover = false,
                msSinceDisplayOff = 40L,
            ),
        )

        // Display has been OFF for a long time (not a fresh blackout) -> must NOT wake.
        assertFalse(
            shouldTriggerProximityWake(
                previousDisplayState = Display.STATE_OFF,
                currentDisplayState = Display.STATE_OFF,
                isInteractive = true,
                isProximityNear = true,
                msSinceProximityNear = 0L,
                msSinceLastWake = 5_000L,
                alreadyWokeForCurrentCover = false,
                msSinceDisplayOff = 5_000L,
            ),
        )
    }
}
