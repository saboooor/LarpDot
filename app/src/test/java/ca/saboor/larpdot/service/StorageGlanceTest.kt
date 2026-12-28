package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.NotificationActivitySettings
import org.junit.Assert.*
import org.junit.Test

class StorageGlanceTest {
    private fun reading(available: Long, total: Long, threshold: Int) =
        storageGlance(available, total, threshold) { "$it B" }

    @Test fun onlyPublishesValidReadingsAtOrBelowTheSelectedThreshold() {
        assertNull(reading(0, 100, 0))
        assertNull(reading(4, 100, 6))
        assertNull(reading(-1, 100, 10))
        assertNull(reading(0, 0, 100))
        assertNull(reading(101, 100, 100))
        assertNull(reading(11, 109, 10))
        val card = checkNotNull(reading(5, 100, 5))
        assertTrue(NotificationActivitySettings().alwaysShowsSecondaryInfo(card))
        assertEquals("5 B", card.shortCriticalText)
        assertEquals("5 B free", card.title)
        assertEquals("95 B of 100 B used", card.text)
        assertEquals(.95f, card.storageUsedFraction!!, .001f)
        assertNull(card.progressFraction)
    }

    @Test fun aSingleFreedByteCanEndTheAlertEvenOnALargeVolume() {
        val cutoff = Long.MAX_VALUE / 10
        assertNotNull(reading(cutoff, Long.MAX_VALUE, 10))
        assertNull(reading(cutoff + 1, Long.MAX_VALUE, 10))
        assertEquals(1f, reading(0, Long.MAX_VALUE, 5)?.storageUsedFraction)
        assertEquals(0f, reading(Long.MAX_VALUE, Long.MAX_VALUE, 100)?.storageUsedFraction)
    }

    @Test fun backupKeepsTheThresholdAndDefaultsUnsupportedValuesToOff() {
        for (limit in storageThresholds) {
            val json = IslandConfigurationBackup.toJson(IslandBackupConfig(activityStorageThresholdPercent = limit))
            assertEquals(limit, IslandConfigurationBackup.fromJson(json)?.activityStorageThresholdPercent)
        }
        for (invalid in listOf(-1, 101, 42)) {
            assertEquals(0, IslandConfigurationBackup.fromJson(
                """{"activityStorageThresholdPercent":$invalid}""")?.activityStorageThresholdPercent)
        }
    }
}
