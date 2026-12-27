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
import ca.saboor.larpdot.R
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

@Composable
internal fun rememberJsonExportLauncher(
    successMessage: String,
    failureMessage: String,
    enabled: Boolean = true,
    buildJson: () -> String,
): ManagedActivityResultLauncher<String, Uri?> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null || !enabled) return@rememberLauncherForActivityResult
        scope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val json = buildJson()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }.getOrNull() != null
            }
            Toast.makeText(context, if (written) successMessage else failureMessage, Toast.LENGTH_SHORT).show()
        }
    }
}
