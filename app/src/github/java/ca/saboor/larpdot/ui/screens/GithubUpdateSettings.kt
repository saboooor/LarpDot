@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.update.GithubRelease
import ca.saboor.larpdot.update.GithubUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

internal const val hasGithubUpdates = true

@Composable
internal fun GithubUpdateSettings() {
    var open by remember { mutableStateOf(false) }
    LarpCard {
        LarpListItem(
            title = stringResource(R.string.github_update_check),
            subtitle = stringResource(R.string.github_update_source),
            icon = LarpIcons.Download,
            onClick = { open = true },
        )
    }
    if (open) GithubUpdateDialog(onClose = { open = false })
}

private sealed interface UpdateState {
    data object Checking : UpdateState
    data object Unavailable : UpdateState
    data object CheckFailed : UpdateState
    data class Available(val release: GithubRelease, val downloadFailed: Boolean = false) : UpdateState
    data object Downloading : UpdateState
    data class Downloaded(val release: GithubRelease, val apk: File) : UpdateState
}

@Composable
private fun GithubUpdateDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Checking) }
    var checkAttempt by remember { mutableIntStateOf(0) }
    var canInstall by remember { mutableStateOf(context.packageManager.canRequestPackageInstalls()) }
    var installFailed by remember { mutableStateOf(false) }
    val installSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        canInstall = context.packageManager.canRequestPackageInstalls()
    }

    LaunchedEffect(checkAttempt) {
        state = UpdateState.Checking
        state = try {
            GithubUpdater.check(context)?.let { UpdateState.Available(it) } ?: UpdateState.Unavailable
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            UpdateState.CheckFailed
        }
    }

    val current = state
    val message = when (current) {
        UpdateState.Checking -> stringResource(R.string.github_update_checking)
        UpdateState.Unavailable -> stringResource(R.string.github_update_unavailable)
        UpdateState.CheckFailed -> stringResource(R.string.github_update_check_failed)
        is UpdateState.Available -> if (current.downloadFailed) {
            stringResource(R.string.github_update_download_failed)
        } else {
            stringResource(R.string.github_update_available, current.release.versionCode)
        }
        UpdateState.Downloading -> stringResource(R.string.github_update_downloading)
        is UpdateState.Downloaded -> when {
            installFailed -> stringResource(R.string.github_update_install_failed)
            canInstall -> stringResource(R.string.github_update_ready)
            else -> stringResource(R.string.github_update_allow_installs_explanation)
        }
    }
    val busy = current == UpdateState.Checking || current == UpdateState.Downloading

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.github_update_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message)
                if (busy) LinearWavyProgressIndicator()
            }
        },
        confirmButton = {
            when (current) {
                UpdateState.CheckFailed -> TextButton(shapes = ButtonDefaults.shapes(), onClick = { checkAttempt++ }) {
                    Text(stringResource(R.string.github_update_retry))
                }
                is UpdateState.Available -> TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    if (state != current) return@TextButton
                    state = UpdateState.Downloading
                    scope.launch {
                        state = try {
                            UpdateState.Downloaded(current.release, GithubUpdater.download(context, current.release))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            current.copy(downloadFailed = true)
                        }
                    }
                }) {
                    Text(stringResource(R.string.github_update_download))
                }
                is UpdateState.Downloaded -> TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    if (!current.apk.isFile) {
                        state = UpdateState.Available(current.release, downloadFailed = true)
                        return@TextButton
                    }
                    installFailed = false
                    canInstall = context.packageManager.canRequestPackageInstalls()
                    try {
                        if (canInstall) {
                            context.startActivity(GithubUpdater.installIntent(context, current.apk))
                        } else {
                            installSettings.launch(
                                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null)),
                            )
                        }
                    } catch (_: Exception) {
                        installFailed = true
                    }
                }) {
                    val label = if (canInstall) R.string.github_update_install else R.string.github_update_open_settings
                    Text(stringResource(label))
                }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onClose) {
                Text(stringResource(if (busy) android.R.string.cancel else R.string.github_update_close))
            }
        },
    )
}
