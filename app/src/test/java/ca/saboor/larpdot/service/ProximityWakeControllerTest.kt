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
                msSinceDisplayOff = 5_000L,
            ),
        )
    }

    @Test
    fun monitorsProximitySensorWheneverEnabledAndUnlocked() {
        assertTrue(shouldMonitorProximitySensor(enabled = true, screenOn = true, locked = false))
        assertFalse(shouldMonitorProximitySensor(enabled = false, screenOn = true, locked = false))
        assertFalse(shouldMonitorProximitySensor(enabled = true, screenOn = false, locked = false))
        assertFalse(shouldMonitorProximitySensor(enabled = true, screenOn = true, locked = true))
    }
}
