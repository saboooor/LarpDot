@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.service.BackupRestorePlan

@Composable
internal fun BackupRestoreDialog(
    plan: BackupRestorePlan,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_restore_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.backup_restore_message))
                if (plan.config.automationIntentsEnabled) Text(stringResource(R.string.backup_restore_automation))
                plan.customIslands?.let { settings ->
                    RestoreCount(settings.islands.size, R.string.backup_restore_islands, R.string.backup_clear_islands)
                    Text(stringResource(R.string.backup_restore_widgets))
                }
                plan.blacklistEnabled?.let { enabled ->
                    Text(stringResource(if (enabled) R.string.backup_restore_blacklist_on else R.string.backup_restore_blacklist_off))
                }
                plan.blacklistedPackages?.let { RestoreCount(it.size, R.string.backup_restore_apps, R.string.backup_clear_apps) }
                plan.mutedChannels?.let { RestoreCount(it.size, R.string.backup_restore_channels, R.string.backup_clear_channels) }
                plan.profiles?.let { Text(stringResource(R.string.backup_restore_profiles, it.size)) }
                if (plan.manualCutoutEnabled != null) Text(stringResource(R.string.backup_restore_current_cutout))
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onRestore) { Text(stringResource(R.string.action_restore)) }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun RestoreCount(count: Int, @StringRes replace: Int, @StringRes clear: Int) {
    Text(if (count == 0) stringResource(clear) else stringResource(replace, count))
}
