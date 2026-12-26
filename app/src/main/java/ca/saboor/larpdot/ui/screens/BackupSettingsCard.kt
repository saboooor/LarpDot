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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.service.BackupRestoreSummary
import ca.saboor.larpdot.service.IslandBackupConfig
import ca.saboor.larpdot.service.IslandConfigurationBackup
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
    var includeCustomIslands by remember { mutableStateOf(true) }
    var includeBlacklist by remember { mutableStateOf(true) }
    var includeCutout by remember { mutableStateOf(true) }

    fun formatRestoreMessage(summary: BackupRestoreSummary): String {
        val extras = buildList {
            if (summary.restoredCustomIslands > 0) add("${summary.restoredCustomIslands} custom islands")
            if (summary.restoredBlacklistedApps > 0) add("${summary.restoredBlacklistedApps} blacklisted apps")
            if (summary.restoredMutedChannels > 0) add("${summary.restoredMutedChannels} muted channels")
            if (summary.restoredCutoutProfiles > 1) add("${summary.restoredCutoutProfiles} display profiles")
        }
        return if (extras.isEmpty()) "Backup imported" else "Backup imported (${extras.joinToString(", ")})"
    }

    val exportBackupLauncher = rememberJsonExportLauncher(
        successMessage = "Backup exported",
        failureMessage = "Failed to export backup",
    ) {
        IslandConfigurationBackup.exportFromPreferences(
            context = context,
            includeCustomIslands = includeCustomIslands,
            includeBlacklist = includeBlacklist,
            includeCutout = includeCutout,
        )
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val config = withContext(Dispatchers.IO) {
                runCatching {
                    val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: return@runCatching null
                    IslandConfigurationBackup.fromJson(json)
                }.getOrNull()
            }
            val message = if (config != null) {
                val summary = IslandConfigurationBackup.applyToPreferences(
                    context = context,
                    config = config,
                    includeCutout = includeCutout,
                    includeCustomIslands = includeCustomIslands,
                    includeBlacklist = includeBlacklist,
                )
                formatRestoreMessage(summary)
            } else {
                "Invalid backup file"
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LarpSwitchRow(
                title = stringResource(R.string.backup_include_custom_islands),
                subtitle = stringResource(R.string.backup_include_custom_islands_subtitle),
                checked = includeCustomIslands,
                onCheckedChange = { includeCustomIslands = it },
            )
            LarpSwitchRow(
                title = stringResource(R.string.backup_include_blacklist),
                subtitle = stringResource(R.string.backup_include_blacklist_subtitle),
                checked = includeBlacklist,
                onCheckedChange = { includeBlacklist = it },
            )
            LarpSwitchRow(
                title = stringResource(R.string.backup_include_cutout),
                subtitle = stringResource(R.string.backup_include_cutout_subtitle),
                checked = includeCutout,
                onCheckedChange = { includeCutout = it },
            )
            LarpDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LarpIconOutlinedButton(
                    icon = LarpIcons.Upload,
                    label = stringResource(R.string.action_export),
                    onClick = { exportBackupLauncher.launch("larpdot-backup.json") },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
                LarpIconOutlinedButton(
                    icon = LarpIcons.Download,
                    label = stringResource(R.string.action_import),
                    onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.weight(1f),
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
                    onClick = {
                        val json = IslandConfigurationBackup.exportFromPreferences(
                            context = context,
                            includeCustomIslands = includeCustomIslands,
                            includeBlacklist = includeBlacklist,
                            includeCutout = includeCutout,
                        )
                        copyTextToClipboard(context, "LarpDot Backup", json)
                        Toast.makeText(context, "Backup copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
                LarpIconOutlinedButton(
                    icon = LarpIcons.Download,
                    label = stringResource(R.string.action_paste),
                    onClick = {
                        val pasted = readTextFromClipboard(context)
                        val config = IslandConfigurationBackup.fromJson(pasted)
                        if (config != null) {
                            val summary = IslandConfigurationBackup.applyToPreferences(
                                context = context,
                                config = config,
                                includeCutout = includeCutout,
                                includeCustomIslands = includeCustomIslands,
                                includeBlacklist = includeBlacklist,
                            )
                            Toast.makeText(context, formatRestoreMessage(summary), Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Invalid backup data", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
            }
            LarpIconOutlinedButton(
                icon = LarpIcons.RestartAlt,
                label = stringResource(R.string.action_reset_to_defaults),
                onClick = { showResetDialog = true },
                modifier = Modifier.fillMaxWidth(),
                iconSize = 16.dp,
            )
        }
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
