package ca.saboor.larpdot.service

import android.media.AudioManager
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
    fun monitorsProximitySensorOnlyDuringCallsOrCommunicationAudio() {
        // Normal unlocked usage with no call -> sensor stays unregistered to save battery.
        assertFalse(
            shouldMonitorProximitySensor(
                enabled = true,
                screenOn = true,
                locked = false,
                audioMode = AudioManager.MODE_NORMAL,
                hasActiveCallActivity = false,
            ),
        )

        // Active phone call / VoIP audio mode -> sensor registers.
        assertTrue(
            shouldMonitorProximitySensor(
                enabled = true,
                screenOn = true,
                locked = false,
                audioMode = AudioManager.MODE_IN_CALL,
                hasActiveCallActivity = false,
            ),
        )
        assertTrue(
            shouldMonitorProximitySensor(
                enabled = true,
                screenOn = true,
                locked = false,
                audioMode = AudioManager.MODE_IN_COMMUNICATION,
                hasActiveCallActivity = false,
            ),
        )
        assertTrue(
            shouldMonitorProximitySensor(
                enabled = true,
                screenOn = true,
                locked = false,
                audioMode = AudioManager.MODE_RINGTONE,
                hasActiveCallActivity = false,
            ),
        )

        // Active call Live Activity even before audio mode switches -> sensor registers.
        assertTrue(
            shouldMonitorProximitySensor(
                enabled = true,
                screenOn = true,
                locked = false,
                audioMode = AudioManager.MODE_NORMAL,
                hasActiveCallActivity = true,
            ),
        )

        // Disabled, screen off, or locked -> never registers.
        assertFalse(
            shouldMonitorProximitySensor(
                enabled = false,
                screenOn = true,
                locked = false,
                audioMode = AudioManager.MODE_IN_CALL,
                hasActiveCallActivity = true,
            ),
        )
        assertFalse(
            shouldMonitorProximitySensor(
                enabled = true,
                screenOn = false,
                locked = false,
                audioMode = AudioManager.MODE_IN_CALL,
                hasActiveCallActivity = true,
            ),
        )
        assertFalse(
            shouldMonitorProximitySensor(
                enabled = true,
                screenOn = true,
                locked = true,
                audioMode = AudioManager.MODE_IN_CALL,
                hasActiveCallActivity = true,
            ),
        )
    }
}
