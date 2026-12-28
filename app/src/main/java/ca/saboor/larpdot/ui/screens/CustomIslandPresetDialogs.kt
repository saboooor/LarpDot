@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCatalogClient
import ca.saboor.larpdot.service.CustomIslandImportResult
import ca.saboor.larpdot.service.CustomIslandPreset
import ca.saboor.larpdot.service.CustomIslandPresetBundle
import ca.saboor.larpdot.service.CustomIslandPresetCodec
import ca.saboor.larpdot.service.LARPDOT_CATALOG_BASE_URL
import ca.saboor.larpdot.service.availableWidgetPresets
import ca.saboor.larpdot.service.modeLabel
import ca.saboor.larpdot.ui.components.LarpAppIcon
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AppCategoryHeader(
    packageName: String?,
    appName: String,
    count: Int,
    modifier: Modifier = Modifier,
    onShareBundle: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LarpAppIcon(
            packageName = packageName,
            contentDescription = appName,
            size = 24.dp,
            cornerRadius = 6.dp,
            fallbackIcon = LarpIcons.Apps,
        )
        Text(
            text = appName,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onShareBundle != null) {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onShareBundle) {
                Icon(LarpIcons.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (count > 1) "Share bundle" else "Share")
            }
        }
    }
}

@Composable
private fun PresetDetailsFields(
    nameLabel: String,
    name: String,
    description: String,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = name,
        onValueChange = { onNameChange(it.take(48)) },
        label = { Text(nameLabel) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = description,
        onValueChange = { onDescriptionChange(it.take(160)) },
        label = { Text("Description (optional)") },
        maxLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun ShareBundleDialog(
    appPackage: String?,
    appName: String,
    sourcePresets: List<CustomIslandPreset>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by rememberSaveable(appPackage) { mutableStateOf(appName.take(48)) }
    var description by rememberSaveable(appPackage) { mutableStateOf("") }
    // A refreshed group must not select new or previously excluded layouts.
    var selectedIds by rememberSaveable(appPackage) { mutableStateOf(sourcePresets.map { it.id }.toSet()) }

    val captures = remember(sourcePresets, selectedIds) {
        sourcePresets.filter { it.id in selectedIds }.map { preset ->
            val (portable, omittedWidgets) = CustomIslandPresetCodec.captureWidgetProviders(preset.island)
            preset.copy(island = portable) to omittedWidgets
        }
    }
    val chosenPresets = remember(captures) { captures.map { it.first } }
    val omittedWidgets = captures.sumOf { it.second }
    val currentBundle = remember(name, description, appPackage, appName, chosenPresets) {
        CustomIslandPresetBundle(
            name = name.trim().ifBlank { appName.ifBlank { "App Bundle" } },
            description = description.trim(),
            appPackage = appPackage,
            appName = appName,
            presets = chosenPresets,
        )
    }

    val document = remember(currentBundle) { CustomIslandPresetCodec.document(currentBundle) }
    val canShare = chosenPresets.isNotEmpty() && omittedWidgets == 0
    val exportFileLauncher = rememberJsonExportLauncher(
        successMessage = "Bundle exported",
        failureMessage = "Could not export bundle",
        enabled = canShare,
        buildJson = document::exportJson,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share $appName Bundle") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PresetDetailsFields(
                    nameLabel = "Bundle name",
                    name = name,
                    description = description,
                    onNameChange = { name = it },
                    onDescriptionChange = { description = it },
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    sourcePresets.forEach { preset ->
                        val checked = preset.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedIds = if (checked) selectedIds - preset.id else selectedIds + preset.id
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedIds = if (isChecked) selectedIds + preset.id else selectedIds - preset.id
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = preset.island.modeLabel(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (omittedWidgets > 0) {
                    Text(
                        "One or more widget providers are unavailable.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                PresetShareActionsRow(
                    document = document,
                    enabled = canShare,
                    onShare = { shareBundleViaIntent(context, currentBundle, it) },
                    onCopyCode = { code ->
                        copyTextAndNotify(context, currentBundle.name, code, R.string.bundle_code_copied)
                    },
                    onExportJson = {
                        val filename = "${slugifyFilename(currentBundle.name, "custom-islands")}-bundle.json"
                        exportFileLauncher.launchDocumentPicker(context, filename)
                    },
                    onPublish = { openWebCatalogSubmit(context, currentBundle.name, it) },
                )
            }
        },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
internal fun SharePresetDialog(
    sourceIsland: CustomIsland,
    initialName: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by rememberSaveable(sourceIsland.id, initialName) { mutableStateOf(initialName.take(48)) }
    var description by rememberSaveable(sourceIsland.id) { mutableStateOf("") }
    val (portableIsland, omittedWidgets) = remember(sourceIsland) {
        CustomIslandPresetCodec.captureWidgetProviders(sourceIsland)
    }
    val currentPreset = remember(name, description, portableIsland) {
        CustomIslandPreset(
            name = name.trim().ifBlank { "Custom Island" },
            description = description.trim(),
            island = portableIsland.copy(name = name.trim().ifBlank { "Custom Island" }),
        )
    }
    val document = remember(currentPreset) { CustomIslandPresetCodec.document(currentPreset) }
    val exportFileLauncher = rememberJsonExportLauncher(
        successMessage = "Preset exported",
        failureMessage = "Could not export preset",
        enabled = omittedWidgets == 0,
        buildJson = document::exportJson,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share Preset") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PresetDetailsFields(
                    nameLabel = "Preset name",
                    name = name,
                    description = description,
                    onNameChange = { name = it },
                    onDescriptionChange = { description = it },
                )
                if (omittedWidgets > 0) {
                    Text(
                        "One or more widget providers are unavailable.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                PresetShareActionsRow(
                    document = document,
                    enabled = omittedWidgets == 0,
                    onShare = { sharePresetViaIntent(context, currentPreset, it) },
                    onCopyCode = { code ->
                        copyTextAndNotify(context, currentPreset.name, code, R.string.share_code_copied)
                    },
                    onExportJson = {
                        val filename = "${slugifyFilename(currentPreset.name, "custom-island")}-preset.json"
                        exportFileLauncher.launchDocumentPicker(context, filename)
                    },
                    onPublish = { openWebCatalogSubmit(context, currentPreset.name, it) },
                )
            }
        },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Done") } },
    )
}

internal class PresetPreview(val result: CustomIslandImportResult?, val availableIds: Set<String>)

internal suspend fun loadPresetPreview(text: String): PresetPreview = withContext(Dispatchers.Default) {
    val result = CustomIslandPresetCodec.fromAnyShareInput(text)
    PresetPreview(result, availableWidgetPresets(result?.presets.orEmpty()).mapTo(hashSetOf()) { it.id })
}

// maxLines limits the field's height, but Compose still lays out the entire document.
private const val INLINE_IMPORT_CHARS = 8 * 1024

@Composable
internal fun ImportPresetDialog(
    onDismiss: () -> Unit,
    onImportAndAddIslands: (List<CustomIslandPreset>) -> Unit,
    loadPreview: suspend (String) -> PresetPreview = ::loadPresetPreview,
    catalogPreview: PresetPreview? = null,
) {
    val context = LocalContext.current
    var rawInput by rememberSaveable { mutableStateOf("") }
    var inputTooLarge by rememberSaveable { mutableStateOf(false) }
    var compactInput by rememberSaveable { mutableStateOf(false) }
    var inputRevision by remember { mutableIntStateOf(0) }
    fun replaceInput(value: String, fromField: Boolean = false) {
        inputRevision++
        // Keep the editable draft on overflow, but never offer to add the old preview.
        inputTooLarge = value.length > CustomIslandPresetCodec.MAX_SHARE_INPUT_CHARS
        if (!inputTooLarge) {
            // Collapse a large paste or file, never interrupt ordinary typing.
            val inserted = if (fromField) value.length - rawInput.length else value.length
            compactInput = inserted > INLINE_IMPORT_CHARS
            rawInput = value
        }
    }
    val draft = rawInput
    // A replacement needs a fresh, disabled preview while the new input decodes.
    val preview = catalogPreview ?: if (inputTooLarge || draft.isEmpty()) null else key(draft) {
        produceState<PresetPreview?>(null) { value = loadPreview(draft) }.value
    }
    val parsed = preview?.result
    val availableIds = preview?.availableIds.orEmpty()
    // Decoding assigns fresh IDs. Positions stay stable across rotation, even for identical names.
    var excluded by rememberSaveable(draft, catalogPreview) { mutableStateOf(emptySet<Int>()) }
    val selected = remember(preview, excluded) {
        parsed?.presets?.filterIndexed { index, preset -> index !in excluded && preset.id in availableIds }.orEmpty()
    }
    val error = when {
        inputTooLarge -> "Preset or bundle is too large"
        preview != null && parsed == null && draft.isNotBlank() -> "Not a valid LarpDot preset or bundle"
        else -> null
    }

    val scope = rememberCoroutineScope()
    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            // A new selection invalidates the previous preview even if the read fails.
            replaceInput("")
            val revision = inputRevision
            scope.launch {
                val result = readImportDocument(context, uri, CustomIslandPresetCodec.MAX_SHARE_INPUT_CHARS) { it }
                if (inputRevision != revision) return@launch
                val loaded = result.getOrNull()
                if (loaded != null) {
                    replaceInput(loaded)
                } else {
                    val reason = if (result.exceptionOrNull() is ImportTooLarge) "Preset or bundle is too large"
                    else "Could not read file"
                    Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (catalogPreview == null) "Import Preset or Bundle" else "Choose islands") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (catalogPreview == null) {
                    val keyboard = LocalSoftwareKeyboardController.current
                    LaunchedEffect(parsed) {
                        if (parsed != null && parsed.presets.size > 1) keyboard?.hide()
                    }
                    if (compactInput) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("%,d characters".format(rawInput.length), modifier = Modifier.weight(1f))
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = { compactInput = false }) {
                                Text("Edit text")
                            }
                            IconButton(onClick = { replaceInput("") }) {
                                Icon(LarpIcons.Clear, contentDescription = "Clear input")
                            }
                        }
                        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                    } else {
                        OutlinedTextField(
                            value = rawInput,
                            // A rejected edit can echo the previous value back from the IME.
                            onValueChange = { if (it != rawInput) replaceInput(it, fromField = true) },
                            label = { Text("Paste share code or JSON") },
                            isError = error != null,
                            supportingText = if (error != null) { { Text(error) } } else null,
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = {
                            pasteTextOrNotify(context)?.let { replaceInput(it) }
                        }) {
                            Icon(LarpIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Paste")
                        }
                        OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = {
                            importFileLauncher.launchDocumentPicker(context, arrayOf("application/json", "text/*"))
                        }) {
                            Icon(LarpIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open .json")
                        }
                    }
                }
                if (parsed != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(parsed.bundleName, style = MaterialTheme.typography.titleSmall)
                            if (parsed.description.isNotBlank()) {
                                Text(
                                    parsed.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (parsed.presets.size > 1) {
                                BundleChoices(
                                    presets = parsed.presets,
                                    availableIds = availableIds,
                                    selectedCount = selected.size,
                                    excluded = excluded,
                                    onExclude = { excluded = it },
                                )
                            } else {
                                if (parsed.isBundle) Text(parsed.presets.first().name)
                                Text(
                                    parsed.presets.first().island.modeLabel(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            val missing = parsed.presets.size - availableIds.size
                            if (missing > 0) {
                                Text(
                                    if (missing > 1) "$missing islands require widgets that aren’t installed."
                                    else if (parsed.isBundle) "1 island requires a widget that isn’t installed."
                                    else "This island requires a widget that isn’t installed.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            if (parsed.omittedWidgets > 0) {
                                Text(
                                    "This export omitted ${parsed.omittedWidgets} app widget${if (parsed.omittedWidgets == 1) "" else "s"}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                shapes = ButtonDefaults.shapes(),
                enabled = selected.isNotEmpty(),
                onClick = {
                    onImportAndAddIslands(selected)
                    onDismiss()
                },
            ) {
                Icon(LarpIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (parsed?.isBundle == true) "Add Islands" else "Add Island")
            }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun BundleChoices(
    presets: List<CustomIslandPreset>,
    availableIds: Set<String>,
    selectedCount: Int,
    excluded: Set<Int>,
    onExclude: (Set<Int>) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$selectedCount of ${presets.size} selected",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (availableIds.isNotEmpty()) {
            val all = selectedCount == availableIds.size
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { onExclude(if (all) presets.indices.toSet() else emptySet()) },
            ) { Text(if (all) "Clear" else "Select all") }
        }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
        itemsIndexed(presets) { index, preset ->
            val available = preset.id in availableIds
            val checked = available && index !in excluded
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                    value = checked, enabled = available, role = Role.Checkbox,
                    onValueChange = { onExclude(if (it) excluded - index else excluded + index) },
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Checkbox(checked = checked, onCheckedChange = null, enabled = available)
                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                    Text(preset.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val mode = preset.island.modeLabel()
                    Text(
                        when {
                            !available -> "Missing widget"
                            preset.description.isBlank() -> mode
                            else -> "$mode · ${preset.description}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (available) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private val SLUG_INVALID_REGEX = Regex("[^a-z0-9]+")

private fun slugifyFilename(name: String, fallback: String): String =
    name.lowercase().replace(SLUG_INVALID_REGEX, "-").trim('-').ifBlank { fallback }

@Composable
private fun PresetShareActionsRow(
    document: CustomIslandPresetCodec.ShareDocument,
    enabled: Boolean,
    onShare: (String) -> Unit,
    onCopyCode: (String) -> Unit,
    onExportJson: () -> Unit,
    onPublish: (String) -> Unit,
) {
    // Never carry a previous selection's result over to the new document.
    val fits by key(document) {
        produceState<Boolean?>(null) {
            value = withContext(Dispatchers.Default) { document.fits }
        }
    }
    if (fits == false) {
        Text(
            "This layout exceeds the 256 KiB import limit. Remove components or split the bundle.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    var request by remember(document, enabled) { mutableStateOf<((String) -> Unit)?>(null) }
    request?.let { action ->
        LaunchedEffect(document, action) {
            val code = withContext(Dispatchers.Default) { document.code }
            request = null
            action(code)
        }
    }
    val ready = enabled && fits == true && request == null
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(shapes = ButtonDefaults.shapes(), enabled = ready, onClick = { request = onShare }) {
            Icon(LarpIcons.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share")
        }
        OutlinedButton(shapes = ButtonDefaults.shapes(), enabled = ready, onClick = { request = onCopyCode }) {
            Icon(LarpIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Copy Code")
        }
        OutlinedButton(shapes = ButtonDefaults.shapes(), enabled = ready, onClick = onExportJson) {
            Icon(LarpIcons.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Export .json")
        }
        OutlinedButton(shapes = ButtonDefaults.shapes(), enabled = ready, onClick = { request = onPublish }) {
            Icon(LarpIcons.OpenInFull, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Publish")
        }
    }
}

private fun shareTextViaIntent(
    context: Context,
    subject: String,
    chooserTitle: String,
    header: String,
    description: String,
    code: String,
) {
    val shareText = buildString {
        append(header)
        if (description.isNotBlank()) {
            append('\n')
            append(description)
        }
        append("\n\n")
        append(code)
    }
    sharePlainText(context, subject, chooserTitle, shareText)
}

internal fun sharePlainText(context: Context, subject: String, chooserTitle: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }.onFailure {
        Toast.makeText(context, R.string.error_open_sharing, Toast.LENGTH_SHORT).show()
    }
}

private fun sharePresetViaIntent(context: Context, preset: CustomIslandPreset, code: String) {
    shareTextViaIntent(
        context = context,
        subject = "LarpDot Preset: ${preset.name}",
        chooserTitle = "Share preset",
        header = "LarpDot Custom Island Preset: ${preset.name}",
        description = preset.description,
        code = code,
    )
}

private fun shareBundleViaIntent(context: Context, bundle: CustomIslandPresetBundle, code: String) {
    shareTextViaIntent(
        context = context,
        subject = "LarpDot Bundle: ${bundle.name}",
        chooserTitle = "Share bundle",
        header = "LarpDot Island Bundle: ${bundle.name} (${bundle.presets.size} island${if (bundle.presets.size == 1) "" else "s"})",
        description = bundle.description,
        code = code,
    )
}

internal fun openWebCatalogSubmit(context: Context, title: String, shareCode: String) {
    val copied = copyTextToClipboard(context, title, shareCode)
    val uri = CustomIslandCatalogClient.buildWebSubmitUrl(shareCode).toUri()
    // Long codes are omitted from the URL and must be pasted into the form.
    val launched = (copied || uri.getQueryParameter("code") != null) && runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }.isSuccess
    val message = when {
        launched && copied -> context.getString(R.string.catalog_submit_copied)
        launched -> context.getString(R.string.catalog_submit_opening)
        copied -> context.getString(R.string.catalog_submit_manually, LARPDOT_CATALOG_BASE_URL)
        else -> context.getString(R.string.catalog_submit_failed)
    }
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}
