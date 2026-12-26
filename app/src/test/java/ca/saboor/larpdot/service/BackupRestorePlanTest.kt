package ca.saboor.larpdot.service

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRestorePlanTest {
    private val config = IslandBackupConfig(
        customIslandsJson = """{"islands":[{"id":"sample","name":"Travel"}]}""",
        appBlacklistEnabled = false,
        blacklistedPackages = emptySet(),
        mutedNotificationChannels = setOf("example|trip"),
        cutoutProfiles = mapOf("1080x2400" to OverlayPreferences.CutoutConfig()),
        cutoutManualEnabled = true,
    )

    @Test fun selectedValuesIncludeEmptyListsAndFullProfilesTakePriority() {
        val plan = BackupRestorePlan(config, includeCutout = true, includeCustomIslands = true, includeBlacklist = true)
        assertEquals("Travel", plan.customIslands?.islands?.single()?.name)
        assertEquals(false, plan.blacklistEnabled)
        assertEquals(emptySet<String>(), plan.blacklistedPackages)
        assertEquals(config.mutedNotificationChannels, plan.mutedChannels)
        assertEquals(config.cutoutProfiles, plan.profiles)
        assertNull(plan.manualCutoutEnabled)
    }

    @Test fun excludedOrAbsentGroupsLeaveCurrentDataAlone() {
        val excluded = BackupRestorePlan(config, includeCutout = false, includeCustomIslands = false, includeBlacklist = false)
        val missing = BackupRestorePlan(IslandBackupConfig(), includeCutout = true, includeCustomIslands = true, includeBlacklist = true)
        for (plan in listOf(excluded, missing)) {
            assertNull(plan.customIslands)
            assertNull(plan.blacklistEnabled)
            assertNull(plan.blacklistedPackages)
            assertNull(plan.mutedChannels)
            assertNull(plan.profiles)
            assertNull(plan.manualCutoutEnabled)
        }
    }

    @Test fun legacyAlignmentAndEmptyIslandListsAreStillChanges() {
        val legacy = config.copy(cutoutProfiles = emptyMap(), customIslandsJson = """{"islands":[]}""")
        val plan = BackupRestorePlan(legacy, includeCutout = true, includeCustomIslands = true, includeBlacklist = false)
        assertTrue(checkNotNull(plan.customIslands).islands.isEmpty())
        assertNull(plan.profiles)
        assertEquals(true, plan.manualCutoutEnabled)
    }

    @Test fun unreadableSelectedIslandsCannotBeConfirmed() = runBlocking {
        val broken = config.copy(customIslandsJson = """{"unexpected":true}""")
        assertNull(prepareBackupRestore(true, true, true) { broken })
        assertNull(prepareBackupRestore(true, true, true) { null })
    }
}
