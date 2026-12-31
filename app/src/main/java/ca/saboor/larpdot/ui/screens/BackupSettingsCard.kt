@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.service.BackupRestoreSummary
import ca.saboor.larpdot.service.BackupRestorePlan
import ca.saboor.larpdot.service.IslandBackupConfig
import ca.saboor.larpdot.service.IslandConfigurationBackup
import ca.saboor.larpdot.service.prepareBackupRestore
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpIconOutlinedButton
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BackupSettingsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showResetDialog by remember { mutableStateOf(false) }
    // The file picker can return to a recreated activity. Keep the user's exclusions.
    val (includeCustomIslands, setIncludeCustomIslands) = rememberSaveable { mutableStateOf(true) }
    val (includeBlacklist, setIncludeBlacklist) = rememberSaveable { mutableStateOf(true) }
    val (includeCutout, setIncludeCutout) = rememberSaveable { mutableStateOf(true) }
    var readingBackup by remember { mutableStateOf(false) }
    var copyingBackup by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<BackupRestorePlan?>(null) }

    suspend fun reviewBackup(invalidMessage: String, readConfig: () -> IslandBackupConfig?) {
        val plan = prepareBackupRestore(includeCutout, includeCustomIslands, includeBlacklist, readConfig)
        if (plan != null) pendingRestore = plan
        else Toast.makeText(context, invalidMessage, Toast.LENGTH_SHORT).show()
    }

    fun formatRestoreMessage(summary: BackupRestoreSummary): String {
        val extras = buildList {
            if (summary.restoredCustomIslands > 0) add("${summary.restoredCustomIslands} custom islands")
            if (summary.restoredBlacklistedApps > 0) add("${summary.restoredBlacklistedApps} blacklisted apps")
            if (summary.restoredMutedChannels > 0) add("${summary.restoredMutedChannels} muted channels")
            if (summary.restoredCutoutProfiles > 1) add("${summary.restoredCutoutProfiles} display profiles")
        }
        return if (extras.isEmpty()) "Backup imported" else "Backup imported (${extras.joinToString(", ")})"
    }

    // Capture the selected sections before the background read starts.
    val buildBackup = {
        IslandConfigurationBackup.exportFromPreferences(
            context = context,
            includeCustomIslands = includeCustomIslands,
            includeBlacklist = includeBlacklist,
            includeCutout = includeCutout,
        )
    }

    val exportBackupLauncher = rememberJsonExportLauncher(
        successMessage = "Backup exported",
        failureMessage = "Failed to export backup",
        maxChars = MAX_BACKUP_FILE_CHARS,
        buildJson = buildBackup,
    )

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null || readingBackup) return@rememberLauncherForActivityResult
        readingBackup = true
        scope.launch {
            val config = readImportDocument(
                context, uri, MAX_BACKUP_FILE_CHARS, IslandConfigurationBackup::fromJson,
            ).getOrElse { error ->
                val reason = if (error is ImportTooLarge) "Backup file is too large" else "Could not read backup file"
                Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
                return@launch
            }
            reviewBackup("Invalid backup file") { config }
        }.invokeOnCompletion { readingBackup = false }
    }

    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LarpSwitchRow(
                title = stringResource(R.string.backup_include_custom_islands),
                subtitle = stringResource(R.string.backup_include_custom_islands_subtitle),
                checked = includeCustomIslands,
                onCheckedChange = setIncludeCustomIslands,
            )
            LarpSwitchRow(
                title = stringResource(R.string.backup_include_blacklist),
                subtitle = stringResource(R.string.backup_include_blacklist_subtitle),
                checked = includeBlacklist,
                onCheckedChange = setIncludeBlacklist,
            )
            LarpSwitchRow(
                title = stringResource(R.string.backup_include_cutout),
                subtitle = stringResource(R.string.backup_include_cutout_subtitle),
                checked = includeCutout,
                onCheckedChange = setIncludeCutout,
            )
            LarpDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LarpIconOutlinedButton(
                    icon = LarpIcons.Upload,
                    label = stringResource(R.string.action_export),
                    onClick = { exportBackupLauncher.launchDocumentPicker(context, "larpdot-backup.json") },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
                LarpIconOutlinedButton(
                    icon = LarpIcons.Download,
                    label = stringResource(R.string.action_import),
                    onClick = {
                        importBackupLauncher.launchDocumentPicker(context, arrayOf("application/json", "text/plain", "*/*"))
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !readingBackup,
                    iconSize = 16.dp,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LarpIconOutlinedButton(
                    icon = LarpIcons.ContentCopy,
                    label = stringResource(R.string.action_copy),
                    enabled = !copyingBackup,
                    onClick = {
                        if (copyingBackup) return@LarpIconOutlinedButton
                        copyingBackup = true
                        scope.launch {
                            val json = withContext(Dispatchers.IO) { runCatching(buildBackup).getOrNull() }
                            if (json == null) Toast.makeText(context, R.string.error_copy_clipboard, Toast.LENGTH_SHORT).show()
                            else copyTextAndNotify(context, "LarpDot Backup", json, R.string.backup_copied)
                        }.invokeOnCompletion { copyingBackup = false }
                    },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
                LarpIconOutlinedButton(
                    icon = LarpIcons.Download,
                    label = stringResource(R.string.action_paste),
                    onClick = {
                        if (readingBackup) return@LarpIconOutlinedButton
                        val pasted = pasteTextOrNotify(context) ?: return@LarpIconOutlinedButton
                        readingBackup = true
                        scope.launch {
                            reviewBackup("Invalid backup data") { IslandConfigurationBackup.fromJson(pasted) }
                        }.invokeOnCompletion { readingBackup = false }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !readingBackup,
                    iconSize = 16.dp,
                )
            }
            LarpIconOutlinedButton(
                icon = LarpIcons.RestartAlt,
                label = stringResource(R.string.action_reset_to_defaults),
                onClick = { showResetDialog = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = !readingBackup,
                iconSize = 16.dp,
            )
        }
    }

    pendingRestore?.let { plan ->
        BackupRestoreDialog(
            plan = plan,
            onRestore = {
                if (pendingRestore === plan) {
                    pendingRestore = null
                    val result = IslandConfigurationBackup.applyToPreferences(context, plan)
                    if (result.islandsFailed) {
                        Toast.makeText(context, R.string.backup_restore_islands_failed, Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, formatRestoreMessage(result.summary), Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { pendingRestore = null },
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            icon = { Icon(LarpIcons.RestartAlt, contentDescription = null) },
            title = { Text(stringResource(R.string.backup_reset_title)) },
            text = { Text(stringResource(R.string.backup_reset_message)) },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        IslandConfigurationBackup.applyToPreferences(
                            context = context,
                            config = IslandBackupConfig(),
                            includeCutout = false,
                            includeCustomIslands = false,
                            includeBlacklist = false,
                        )
                        showResetDialog = false
                        Toast.makeText(context, "Reset to defaults", Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text(stringResource(R.string.action_reset))
                }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
