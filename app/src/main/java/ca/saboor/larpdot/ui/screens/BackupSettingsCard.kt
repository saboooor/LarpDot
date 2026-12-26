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
    var includeCustomIslands by remember { mutableStateOf(true) }
    var includeBlacklist by remember { mutableStateOf(true) }
    var includeCutout by remember { mutableStateOf(true) }
    var readingBackup by remember { mutableStateOf(false) }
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
        if (uri == null || readingBackup) return@rememberLauncherForActivityResult
        readingBackup = true
        scope.launch {
            val config = withContext(Dispatchers.IO) {
                runCatching {
                    val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: return@runCatching null
                    IslandConfigurationBackup.fromJson(json)
                }.getOrNull()
            }
            reviewBackup("Invalid backup file") { config }
        }.invokeOnCompletion { readingBackup = false }
    }

    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LarpSwitchRow(
                title = "Include custom islands",
                subtitle = "Backs up portable custom islands (device widgets excluded)",
                checked = includeCustomIslands,
                onCheckedChange = { includeCustomIslands = it },
            )
            LarpSwitchRow(
                title = "Include blacklist & muted channels",
                subtitle = "Includes hidden apps and muted notification channels",
                checked = includeBlacklist,
                onCheckedChange = { includeBlacklist = it },
            )
            LarpSwitchRow(
                title = "Include display cutout profiles",
                subtitle = "Includes saved manual cutout offsets per screen size",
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
                    label = "Export",
                    onClick = { exportBackupLauncher.launch("larpdot-backup.json") },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
                LarpIconOutlinedButton(
                    icon = LarpIcons.Download,
                    label = "Import",
                    onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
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
                    label = "Copy",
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
                    label = "Paste",
                    onClick = {
                        if (readingBackup) return@LarpIconOutlinedButton
                        val pasted = runCatching { readTextFromClipboard(context) }.getOrDefault("")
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
                label = "Reset to Defaults",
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
            title = { Text("Reset settings?") },
            text = {
                Text(
                    "This restores default appearance, music, flashlight, and priority settings. Your camera cutout calibration and custom islands will be kept.",
                )
            },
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
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
