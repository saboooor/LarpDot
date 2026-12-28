package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class WorldClockGlanceTest {
    private fun clock(local: String, city: String) =
        WorldClockInfo(ZonedDateTime.parse(local), ZoneId.of(city), use24Hour = true)

    @Test fun compareDifferentDatesAndFractionalOffsetsInEitherDirection() {
        val kathmandu = clock("2026-12-31T20:10Z", "Asia/Kathmandu")
        assertEquals("5 h 45 min ahead", kathmandu.difference())
        assertEquals("01:55", kathmandu.time(kathmandu.remote, Locale.US))
        assertEquals("1:55 AM", kathmandu.copy(use24Hour = false).time(kathmandu.remote, Locale.US))
        assertEquals(2027, kathmandu.remote.year)
        val west = clock("2026-01-01T01:00Z", "America/St_Johns")
        assertEquals("3 h 30 min behind", west.difference())
        assertEquals(2025, west.remote.year)
        assertEquals("Same time", clock("2026-01-01T01:00Z", "Europe/London").difference())
    }

    @Test fun oneElapsedHourCanSkipOrRepeatALocalHour() {
        val before = clock("2026-03-08T06:30Z", "America/Toronto")
        assertEquals(1, before.remote.hour)
        assertEquals(3, before.shifted(1).remote.hour)
        assertEquals("4 h behind", before.shifted(1).difference())
        assertEquals(before, before.shifted(1).shifted(-1))
        val ending = clock("2026-11-01T01:30-04:00[America/Toronto]", "UTC")
        assertEquals(1, ending.shifted(1).local.hour)
        assertEquals(6, ending.shifted(1).remote.hour)
        assertEquals("5 h ahead", ending.shifted(1).difference())
    }

    @Test fun clockKeepsItsTimeVisibleBesideMusic() {
        val comparison = clock("2026-01-01T20:10Z", "America/New_York")
        val card = worldClockGlance(comparison)
        assertEquals("New York", card.title)
        assertEquals(comparison.time(comparison.remote), card.shortCriticalText)
        assertTrue(NotificationActivitySettings().alwaysShowsSecondaryInfo(card))
        val slots = builtInIslandSlots(true, false, card, emptyList()).ordered
        assertEquals(listOf(null, card.key), slots.map { it.content.activityKey })
    }

    @Test fun zoneSelectionSurvivesBackupButUnknownZonesStayOff() {
        for (enabled in listOf(false, true)) {
            val json = IslandConfigurationBackup.toJson(IslandBackupConfig(
                activityWorldClockZone = "Australia/Adelaide", activityWorldClockEnabled = enabled,
            ))
            val restored = checkNotNull(IslandConfigurationBackup.fromJson(json))
            assertEquals(enabled, restored.activityWorldClockEnabled)
            assertEquals("Australia/Adelaide", restored.activityWorldClockZone)
        }
        val invalid = checkNotNull(IslandConfigurationBackup.fromJson(
            """{"activityWorldClockZone":"Not/A_City","activityWorldClockEnabled":true}"""))
        assertEquals("", invalid.activityWorldClockZone)
        assertFalse(invalid.activityWorldClockEnabled)
        assertNull(clockZone(null))
        assertNull(clockZone(""))
        assertNotNull(clockZone("UTC"))
    }
}
