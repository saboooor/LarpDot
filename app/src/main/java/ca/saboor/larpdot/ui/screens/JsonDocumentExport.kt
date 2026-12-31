package ca.saboor.larpdot.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ca.saboor.larpdot.R
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun <I> ManagedActivityResultLauncher<I, Uri?>.launchDocumentPicker(context: Context, input: I) {
    val message = try {
        launch(input)
        return
    } catch (_: ActivityNotFoundException) {
        R.string.error_no_document_picker
    } catch (_: SecurityException) {
        R.string.error_document_picker_blocked
    }
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

internal class ExportTooLarge : IOException()

internal fun writeJsonDocument(json: String, maxChars: Int, open: (mode: String) -> OutputStream?) {
    // Finish validation before opening a destination that may already contain a backup.
    if (json.length > maxChars) throw ExportTooLarge()
    val bytes = json.encodeToByteArray(throwOnInvalidSequence = true)
    // Some providers keep the tail of the previous file when opened with just "w".
    val stream = open("wt") ?: throw IOException("Document provider unavailable")
    stream.use { it.write(bytes) }
}

@Composable
internal fun rememberJsonExportLauncher(
    successMessage: String,
    failureMessage: String,
    enabled: Boolean = true,
    maxChars: Int = Int.MAX_VALUE,
    buildJson: () -> String,
): ManagedActivityResultLauncher<String, Uri?> {
    val context = LocalContext.current
    val tooLargeMessage = stringResource(R.string.error_export_too_large)
    val scope = rememberCoroutineScope()
    return rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null || !enabled) return@rememberLauncherForActivityResult
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                runCatching {
                    writeJsonDocument(buildJson(), maxChars) { mode ->
                        context.contentResolver.openOutputStream(uri, mode)
                    }
                }.exceptionOrNull()
            }
            val message = when (error) {
                null -> successMessage
                is ExportTooLarge -> tooLargeMessage
                else -> failureMessage
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}
