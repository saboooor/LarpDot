package ca.saboor.larpdot.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Zero restored islands can mean either a successful clear or a failed write.
internal class BackupRestoreResult(val summary: BackupRestoreSummary, val islandsFailed: Boolean)

/** The dialog and the actual restore use the same selection. Null keeps existing data, empty clears it. */
internal class BackupRestorePlan(
    val config: IslandBackupConfig,
    includeCutout: Boolean,
    includeCustomIslands: Boolean,
    includeBlacklist: Boolean,
) {
    val profiles = config.cutoutProfiles?.takeIf { includeCutout && it.isNotEmpty() }
    val manualCutoutEnabled = config.cutoutManualEnabled?.takeIf { includeCutout && profiles == null }
    val blacklistEnabled = config.appBlacklistEnabled?.takeIf { includeBlacklist }
    val blacklistedPackages = config.blacklistedPackages?.takeIf { includeBlacklist }
    val mutedChannels = config.mutedNotificationChannels?.takeIf { includeBlacklist }
    val customIslands = config.customIslandsJson?.takeIf { includeCustomIslands && it.isNotBlank() }?.let {
        runCatching { CustomIslandJsonCodec.decodeSettings(it) }.getOrNull()
    }
}

internal suspend fun prepareBackupRestore(
    includeCutout: Boolean,
    includeCustomIslands: Boolean,
    includeBlacklist: Boolean,
    readConfig: () -> IslandBackupConfig?,
): BackupRestorePlan? = withContext(Dispatchers.Default) {
    val config = readConfig() ?: return@withContext null
    val plan = BackupRestorePlan(config, includeCutout, includeCustomIslands, includeBlacklist)
    plan.takeUnless { includeCustomIslands && !config.customIslandsJson.isNullOrBlank() && it.customIslands == null }
}
