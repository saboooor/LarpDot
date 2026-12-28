@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.service.CatalogFilterKind
import ca.saboor.larpdot.service.CatalogPage
import ca.saboor.larpdot.service.CatalogPresetEntry
import ca.saboor.larpdot.service.CatalogSortOption
import ca.saboor.larpdot.service.CustomIslandCatalogClient
import ca.saboor.larpdot.service.CustomIslandPreset
import ca.saboor.larpdot.service.CustomIslandPresetCodec
import ca.saboor.larpdot.service.LARPDOT_CATALOG_BASE_URL
import ca.saboor.larpdot.ui.components.BindSubPageTopBar
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.withFloatingNavigationPadding
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.delay

@Composable
internal fun CommunityCatalogScreen(
    active: Boolean,
    onBack: () -> Unit,
    onAdd: (List<CustomIslandPreset>, String) -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    if (active) {
        BackHandler(onBack = onBack)
        BindSubPageTopBar(
            key = "community_catalog",
            title = "Community Catalog",
            subtitle = "",
            onBack = onBack,
            showBottomNavigation = false,
            actions = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    runCatching { uriHandler.openUri("$LARPDOT_CATALOG_BASE_URL/presets") }
                }) {
                    Text("Open website")
                }
            },
        )
    }

    var search by rememberSaveable { mutableStateOf("") }
    var debouncedSearch by rememberSaveable { mutableStateOf(search.trim()) }
    var filter by rememberSaveable { mutableStateOf(CatalogFilterKind.ALL) }
    var sort by rememberSaveable { mutableStateOf(CatalogSortOption.POPULAR) }
    var generalOnly by rememberSaveable { mutableStateOf(false) }
    var requestPage by remember(debouncedSearch, filter, sort, generalOnly) { mutableIntStateOf(1) }
    var retryCount by remember { mutableIntStateOf(0) }
    var loading by remember(debouncedSearch, filter, sort, generalOnly) { mutableStateOf(true) }
    var error by remember(debouncedSearch, filter, sort, generalOnly) { mutableStateOf<String?>(null) }
    var currentPage by remember(debouncedSearch, filter, sort, generalOnly) { mutableStateOf<CatalogPage?>(null) }
    var entries by remember(debouncedSearch, filter, sort, generalOnly) { mutableStateOf(emptyList<CatalogPresetEntry>()) }

    LaunchedEffect(search) {
        delay(280)
        debouncedSearch = search.trim()
    }
    LaunchedEffect(active, debouncedSearch, filter, sort, generalOnly, requestPage, retryCount) {
        if (!active) return@LaunchedEffect
        loading = true
        error = null
        val result = CustomIslandCatalogClient.fetchCatalog(
            search = debouncedSearch,
            kind = filter,
            sort = sort,
            page = requestPage,
            generalOnly = generalOnly,
        )
        result.onSuccess { page ->
            entries = if (requestPage == 1) page.items else (entries + page.items).distinctBy { it.slug }
            currentPage = page
        }.onFailure { failure ->
            error = failure.message ?: "Could not load catalog"
        }
        loading = false
    }

    // Keep the selected version even if the catalog refreshes during rotation.
    var pending by rememberSaveable(active) { mutableStateOf<Pair<String, String>?>(null) }
    if (active) pending?.let { (slug, code) ->
        CatalogImport(code, onAdd = { onAdd(it, slug) }, onDismiss = { pending = null })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp).withFloatingNavigationPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "catalog_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it.take(80) },
                    label = { Text("Search presets or apps") },
                    singleLine = true,
                    trailingIcon = if (search.isNotEmpty()) {
                        {
                            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { search = "" }) {
                                Icon(LarpIcons.Clear, contentDescription = "Clear search")
                            }
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                )
                LarpConnectedButtons(
                    options = CatalogFilterKind.entries.map { option ->
                        LarpButtonOption(label = option.label, checked = filter == option, onCheckedChange = { filter = option })
                    },
                )
                LarpConnectedButtons(
                    options = CatalogSortOption.entries.map { option ->
                        LarpButtonOption(label = option.label, checked = sort == option, onCheckedChange = { sort = option })
                    },
                )
                LarpListItem(
                    title = "General layouts only",
                    subtitle = "Show islands and bundles with no linked app.",
                    subtitleMaxLines = 2,
                    modifier = Modifier.toggleable(
                        value = generalOnly,
                        role = Role.Switch,
                        onValueChange = { generalOnly = it },
                    ),
                ) {
                    Switch(checked = generalOnly, onCheckedChange = null)
                }
            }
        }

        items(entries, key = { "preset:${it.slug}" }) { entry ->
            CatalogEntryCard(entry, addEnabled = active && pending == null, onAdd = {
                if (active && pending == null) {
                    if (entry.shareCode.length > CustomIslandPresetCodec.MAX_SHARE_INPUT_CHARS - entry.slug.length) {
                        Toast.makeText(context, "Preset or bundle is too large", Toast.LENGTH_SHORT).show()
                    } else {
                        pending = entry.slug to entry.shareCode
                    }
                }
            })
        }

        val hasMore = currentPage?.hasMore == true
        when {
            loading -> item(key = "catalog_loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator(modifier = Modifier.size(28.dp))
                }
            }
            error != null -> item(key = "catalog_error") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { retryCount++ }) {
                        Icon(LarpIcons.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
            }
            entries.isEmpty() && !hasMore -> item(key = "catalog_empty") {
                Text(
                    text = when {
                        debouncedSearch.isNotBlank() -> "No presets matching \"$debouncedSearch\"."
                        generalOnly || filter != CatalogFilterKind.ALL -> "No presets match these filters."
                        else -> "No community presets yet."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            hasMore -> item(key = "catalog_more") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { currentPage?.let { requestPage = it.page + 1 } }) {
                        Text("Load more")
                    }
                }
            }
        }
    }
}

@Composable
internal fun CatalogImport(
    code: String,
    onAdd: (List<CustomIslandPreset>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val preview = key(code) {
        produceState<PresetPreview?>(null) { value = loadPresetPreview(code) }.value
    } ?: return
    // Use the actual payload, even if the listing describes it as a single island.
    if (preview.result?.isBundle == true) {
        ImportPresetDialog(onDismiss, onAdd, catalogPreview = preview)
    } else {
        LaunchedEffect(preview) {
            when {
                preview.result == null -> Toast.makeText(context, "Could not decode preset", Toast.LENGTH_SHORT).show()
                preview.availableIds.isEmpty() -> Toast.makeText(context, "Required widgets aren’t installed.", Toast.LENGTH_LONG).show()
                else -> onAdd(preview.result.presets)
            }
            onDismiss()
        }
    }
}

@Composable
internal fun CatalogEntryCard(entry: CatalogPresetEntry, onAdd: () -> Unit, addEnabled: Boolean = true) {
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.action_share_link)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (entry.isBundle) "${entry.islandCount} islands" else entry.visibility.lowercase().replace('_', ' '),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            val meta = buildList {
                entry.appName?.let(::add)
                add("by ${entry.author}")
                if (entry.copies > 0) add("${entry.copies} copies")
            }.joinToString(" • ")
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.description.isNotBlank()) {
                Text(
                    text = entry.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Button(shapes = ButtonDefaults.shapes(), onClick = onAdd, enabled = addEnabled) {
                    Icon(LarpIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (entry.isBundle) "Add Islands" else "Add Island")
                }
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = {
                        sharePlainText(
                            context = context,
                            subject = entry.name,
                            chooserTitle = shareTitle,
                            text = CustomIslandCatalogClient.buildPresetWebUrl(entry.slug),
                        )
                    },
                ) {
                    Icon(LarpIcons.Share, contentDescription = stringResource(R.string.catalog_share_link, entry.name))
                }
            }
        }
    }
}
