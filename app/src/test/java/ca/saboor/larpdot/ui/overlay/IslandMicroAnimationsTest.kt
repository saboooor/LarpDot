package ca.saboor.larpdot.ui.overlay

import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandMicroAnimationsTest {

    @Test
    fun yarisMatchesTheWholeTrackTitleWithCommonPunctuation() {
        assertTrue(isYarisTrack("Why's this dealer?"))
        assertTrue(isYarisTrack("  WHY’S THIS DEALER  "))
        assertTrue(isYarisTrack("whys this dealer"))
        assertFalse(isYarisTrack("Why's this dealer? (Remix)"))
        assertFalse(isYarisTrack("Another song about why's this dealer"))
        assertFalse(isYarisTrack(""))
    }

    private fun sampleActivity(
        kind: NotificationActivityKind,
        title: String = "",
        isDndActive: Boolean = false,
    ): NotificationActivityInfo = NotificationActivityInfo(
        key = "test_${kind.name}",
        packageName = "ca.saboor.test",
        appName = "Test",
        title = title,
        text = null,
        kind = kind,
        progress = null,
        progressMax = null,
        progressIndeterminate = false,
        chronometerBaseElapsedRealtime = null,
        chronometerCountsDown = false,
        postedAtMillis = 1_000L,
        contentIntent = null,
        actions = emptyList(),
        isDndActive = isDndActive,
    )

    @Test
    fun classifyStatusIconMotion_mapsSoundModesAndDnd() {
        assertEquals(
            StatusIconMotionKind.BELL_SWING,
            classifyStatusIconMotion(sampleActivity(NotificationActivityKind.SOUND_MODE, title = "Ring")),
        )
        assertEquals(
            StatusIconMotionKind.SILENT_SETTLE,
            classifyStatusIconMotion(sampleActivity(NotificationActivityKind.SOUND_MODE, title = "Silent")),
        )
        assertEquals(
            StatusIconMotionKind.NONE,
            classifyStatusIconMotion(sampleActivity(NotificationActivityKind.SOUND_MODE, title = "Vibrate")),
        )
        assertEquals(
            StatusIconMotionKind.CRESCENT_TILT,
            classifyStatusIconMotion(sampleActivity(NotificationActivityKind.DND, title = "Do Not Disturb", isDndActive = true)),
        )
        assertEquals(
            StatusIconMotionKind.NONE,
            classifyStatusIconMotion(sampleActivity(NotificationActivityKind.DND, title = "DND Off", isDndActive = false)),
        )
        assertEquals(StatusIconMotionKind.NONE, classifyStatusIconMotion(null))
        assertEquals(
            StatusIconMotionKind.NONE,
            classifyStatusIconMotion(sampleActivity(NotificationActivityKind.TIMER, title = "Timer")),
        )
    }

    @Test
    fun isTimerUrgent_detectsFinalTenSecondsOnlyForCountdown() {
        val now = 100_000L
        assertTrue(isTimerUrgent(now + 10_000L, countsDown = true, nowElapsedRealtime = now))
        assertTrue(isTimerUrgent(now + 1L, countsDown = true, nowElapsedRealtime = now))
        assertFalse(isTimerUrgent(now + 10_001L, countsDown = true, nowElapsedRealtime = now))
        assertFalse(isTimerUrgent(now, countsDown = true, nowElapsedRealtime = now))
        assertFalse(isTimerUrgent(now - 5_000L, countsDown = true, nowElapsedRealtime = now))
        assertFalse(isTimerUrgent(now + 5_000L, countsDown = false, nowElapsedRealtime = now))
        assertFalse(isTimerUrgent(null, countsDown = true, nowElapsedRealtime = now))
    }

    @Test
    fun resolveExpressivePlayCornerDp_morphsBetweenPlayingAndPaused() {
        val paused = resolveExpressivePlayCornerDp(isPlaying = false, configuredRadiusDp = 14f, buttonHeightDp = 46f)
        val playing = resolveExpressivePlayCornerDp(isPlaying = true, configuredRadiusDp = 14f, buttonHeightDp = 46f)
        assertTrue("Paused corner ($paused) should be rounder than playing ($playing)", paused > playing)
        assertTrue("Playing corner should stay >= 6dp", playing >= 6f)
        assertTrue("Paused corner should stay <= buttonHeight/2", paused <= 23f)
    }

    @Test
    fun computeStepDotBloomFactor_bloomsNearActiveHandleOnlyWhenOn() {
        assertEquals(1f, computeStepDotBloomFactor(tickFraction = 0.5f, activeFraction = 0.5f, isFlashlightOn = false), 0.001f)
        assertEquals(1.65f, computeStepDotBloomFactor(tickFraction = 0.5f, activeFraction = 0.52f, isFlashlightOn = true), 0.001f)
        assertEquals(1.25f, computeStepDotBloomFactor(tickFraction = 0.5f, activeFraction = 0.58f, isFlashlightOn = true), 0.001f)
        assertEquals(1f, computeStepDotBloomFactor(tickFraction = 0.5f, activeFraction = 0.85f, isFlashlightOn = true), 0.001f)
    }
}
