package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.NetworkSpeed
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class NetworkSpeedTest {
    @Test fun calculatesBytesPerSecondUsingActualElapsedTimeAndKeepsAnImmutableWindow() {
        val sampler = NetworkSpeedSampler(false)
        assertTrue(sampler.sample(0, 500, 400).isEmpty())
        val first = sampler.sample(2_500, 1_000_500, 25_400)
        repeat(20) { sampler.sample(3_000L + it * 2_000, 1_000_500, 25_400) }
        assertEquals(listOf(NetworkSpeed(400_000, 10_000)), first)
        assertEquals(List(SPEED_SAMPLES) { NetworkSpeed(0, 0) }, sampler.sample(43_000, 1_000_500, 25_400))
    }

    @Test fun counterResetsUnsupportedReadsAndLongPausesRequireAFreshBaseline() {
        val sampler = NetworkSpeedSampler(false)
        sampler.sample(0, 10, 20)
        assertTrue(sampler.sample(2_000, 5, 70).isEmpty())
        assertTrue(sampler.sample(4_000, 11, 1).isEmpty())
        assertTrue(sampler.sample(4_000, 40, 50).isEmpty())
        assertTrue(sampler.sample(6_000, -1, -1).isEmpty())
        assertTrue(sampler.sample(8_000, 20_000, 30_000).isEmpty())
        assertTrue(sampler.sample(20_000, 90_000, 90_000).isEmpty())
        assertEquals(NetworkSpeed(10, 5), sampler.sample(22_000, 90_020, 90_010).single())
    }

    @Test fun eitherDirectionCanStartATransferAndShortGapsKeepItVisible() {
        val sampler = NetworkSpeedSampler(true)
        sampler.sample(0, 0, 0)
        assertTrue(sampler.sample(2_000, 199_999, 0).isEmpty())
        assertFalse(sampler.sample(4_000, 200_000, 200_000).isEmpty())
        assertFalse(sampler.sample(8_000, 200_000, 200_000).isEmpty())
        assertTrue(sampler.sample(10_000, 200_000, 200_000).isEmpty())
        assertFalse(sampler.sample(12_000, 400_000, 200_000).isEmpty())
    }

    @Test fun ratesStayReadableAcrossDecimalUnitBoundaries() {
        assertEquals("995 B/s", formatNetworkSpeed(995, Locale.US))
        assertEquals("1.5 kB/s", formatNetworkSpeed(1_500, Locale.US))
        assertEquals("999 kB/s", formatNetworkSpeed(999_499, Locale.US))
        assertEquals("1.0 MB/s", formatNetworkSpeed(999_500, Locale.US))
        assertEquals("2,5 MB/s", formatNetworkSpeed(2_500_000, Locale.FRANCE))
        assertEquals("1.0 GB/s", formatNetworkSpeed(999_500_000, Locale.US))
    }

    @Test fun compactRateFollowsTheFasterDirectionAndLeavesMusicInFront() {
        assertNull(networkSpeedGlance(emptyList()))
        val card = checkNotNull(networkSpeedGlance(listOf(NetworkSpeed(400, 800))))
        assertEquals("800 B/s", card.shortCriticalText)
        assertTrue(NotificationActivitySettings().alwaysShowsSecondaryInfo(card))
        val slots = builtInIslandSlots(true, false, card, emptyList()).ordered
        assertEquals(listOf(null, card.key), slots.map { it.content.activityKey })
        assertTrue(builtInIslandSlots(false, false, null, emptyList(), eligibleActivities = listOf(card),
            deviceLocked = true).ordered.isEmpty())
    }

    @Test fun backupRoundTripsBothOptionsAndStartsDisabledForOlderBackups() {
        val defaults = checkNotNull(IslandConfigurationBackup.fromJson("""{"activityWeakSignal":true}"""))
        assertFalse(defaults.activityNetworkSpeed)
        assertTrue(defaults.activitySpeedTransfersOnly)
        val json = IslandConfigurationBackup.toJson(IslandBackupConfig(activityNetworkSpeed = true, activitySpeedTransfersOnly = false))
        val restored = checkNotNull(IslandConfigurationBackup.fromJson(json))
        assertTrue(restored.activityNetworkSpeed)
        assertFalse(restored.activitySpeedTransfersOnly)
    }
}
