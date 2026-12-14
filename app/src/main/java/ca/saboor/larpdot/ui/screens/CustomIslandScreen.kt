@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.CustomComponentKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandComponent
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandDisplayInfo
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandPosition
import ca.saboor.larpdot.service.CustomIslandCatalogClient
import ca.saboor.larpdot.service.CustomIslandPreset
import ca.saboor.larpdot.service.addSharedIsland
import ca.saboor.larpdot.service.availableWidgetPresets
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.customIslandDisplayInfo
import ca.saboor.larpdot.service.groupByApp
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.LocalAppTour
import ca.saboor.larpdot.ui.components.appTourTarget
import ca.saboor.larpdot.ui.overlay.IslandPageNavigation
import ca.saboor.larpdot.ui.components.CustomIslandPreview
import ca.saboor.larpdot.ui.components.IslandPreviewInspectorHeader
import ca.saboor.larpdot.ui.components.IslandElementGrid
import ca.saboor.larpdot.ui.components.IslandElementTile
import androidx.compose.ui.graphics.vector.ImageVector
import ca.saboor.larpdot.ui.components.LarpColorPickerButton
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.LarpSliderRow
import ca.saboor.larpdot.ui.overlay.SwipeDownSensitivity
import ca.saboor.larpdot.ui.overlay.CUSTOM_ISLAND_SYSTEM_PLACEHOLDERS
import ca.saboor.larpdot.ui.overlay.customIslandPlaceholders
import ca.saboor.larpdot.ui.overlay.image
import ca.saboor.larpdot.ui.overlay.rememberCustomIslandDominantColor
import ca.saboor.larpdot.ui.components.BindSubPageTopBar
import ca.saboor.larpdot.ui.components.WidgetProviderPreview
import ca.saboor.larpdot.ui.components.withFloatingNavigationPadding
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val SORTED_CUSTOM_ISLAND_ICONS = CustomIslandIcon.entries.sortedBy { it.label }

private enum class CustomIslandSettingsSection(val label: String, val icon: ImageVector) {
    LAYOUT("Layout", LarpIcons.Tune),
    BACKGROUND("Expanded background", LarpIcons.Palette),
    VISIBILITY("Visibility", LarpIcons.Layers),
    CONDITION("Condition", LarpIcons.NotificationsActive),
    BEHAVIOR("Behavior", LarpIcons.TouchApp),
}

private sealed interface IslandsPage {
    data object List : IslandsPage
    data object Catalog : IslandsPage
    data object Priority : IslandsPage
    data class Editor(val islandId: String) : IslandsPage
}

private data class BundleShareRequest(
    val appPackage: String?,
    val appName: String,
    val presets: List<CustomIslandPreset>,
)

@Composable
internal fun CustomIslandScreen(
    cutoutInfo: CutoutInfo,
    resetTick: Int = 0,
    builtInItems: LazyListScope.() -> Unit,
) {
    val tour = LocalAppTour.current
    val context = LocalContext.current
    val settings by CustomIslandStore.settings.collectAsState()
    val activity = LocalActivity.current
    val importScope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    val slideTravel = with(LocalDensity.current) { 18.dp.roundToPx() }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var catalogOpen by rememberSaveable { mutableStateOf(false) }
    var priorityOpen by rememberSaveable { mutableStateOf(false) }
    val islandListScroll = rememberLazyListState()
    var handledResetTick by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(resetTick) }
    val editingIsland = settings.islands.firstOrNull { it.id == editingId }
    LaunchedEffect(resetTick) {
        if (resetTick != handledResetTick) {
            handledResetTick = resetTick
            editingId = null
            catalogOpen = false
            priorityOpen = false
        }
    }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var renamingId by rememberSaveable { mutableStateOf<String?>(null) }
    var shareIslandId by rememberSaveable { mutableStateOf<String?>(null) }
    var shareBundleState by remember { mutableStateOf<BundleShareRequest?>(null) }
    var showImportPreset by rememberSaveable { mutableStateOf(false) }
    var widgetPosition by rememberSaveable { mutableStateOf<CustomIslandPosition?>(null) }
    var iconPosition by rememberSaveable { mutableStateOf<CustomIslandPosition?>(null) }
    var editPosition by rememberSaveable(editingIsland?.id) { mutableStateOf<CustomIslandPosition?>(null) }

    var selectedPageId by rememberSaveable(editingIsland?.id) { mutableStateOf("") }
    var editComponentId by rememberSaveable(editingIsland?.id) { mutableStateOf<String?>(null) }
    var settingsSection by rememberSaveable(editingIsland?.id) { mutableStateOf<CustomIslandSettingsSection?>(null) }
    var addingComponent by rememberSaveable(editingIsland?.id) { mutableStateOf(false) }

    fun displayInfo(island: CustomIsland): CustomIslandDisplayInfo =
        customIslandDisplayInfo(island) { widgetId -> CustomIslandWidgets.widgetLabels(context, widgetId) }

    LaunchedEffect(editingIsland?.id, editingIsland?.isSwipeDownOnly) {
        if (editingIsland == null && editingId != null) {
            editingId = null
        } else if (editingIsland?.isSwipeDownOnly == true &&
            (editPosition == CustomIslandPosition.LEFT || editPosition == CustomIslandPosition.RIGHT)
        ) {
            editPosition = null
        }
    }

    fun isIslandActive(island: CustomIsland): Boolean = if (island.isSwipeDownOnly) {
        settings.swipeDownIsland?.id == island.id
    } else {
        settings.isActive(island.id)
    }

    fun setIslandActive(island: CustomIsland, enabled: Boolean) {
        if (island.isSwipeDownOnly) {
            CustomIslandStore.setSwipeDownActive(if (enabled) island.id else null)
        } else {
            CustomIslandStore.setIslandActive(island.id, enabled)
        }
    }

    fun importIslands(presets: List<CustomIslandPreset>, catalogSlug: String? = null) {
        if (importing) return
        importing = true
        importScope.launch {
            try {
                val available = availableWidgetPresets(presets)
                val added = available.mapNotNull { preset -> addSharedIsland(preset, activity) }
                val missing = presets.size - available.size
                val incomplete = available.size - added.size
                val message = buildList {
                    if (added.isNotEmpty()) add("Added ${added.size} ${if (added.size == 1) "island" else "islands"}.")
                    if (missing > 0) add("Skipped $missing because required widgets aren’t installed.")
                    if (incomplete > 0) add("Couldn’t add $incomplete.")
                }.joinToString(" ")
                if (message.isNotEmpty()) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                if (added.size == 1) editingId = added.single()
                if (added.isNotEmpty() && catalogSlug != null) {
                    importScope.launch { CustomIslandCatalogClient.recordCopy(catalogSlug) }
                }
            } finally {
                importing = false
            }
        }
    }

    val page = when {
        catalogOpen -> IslandsPage.Catalog
        priorityOpen -> IslandsPage.Priority
        editingIsland != null -> IslandsPage.Editor(editingIsland.id)
        else -> IslandsPage.List
    }
    AnimatedContent(
        targetState = page,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        label = "custom_island_page",
        transitionSpec = {
            val direction = if (targetState == IslandsPage.List) -1 else 1
            LarpMotion.horizontalSlideTransition(direction, slideTravel)
        },
    ) { visiblePage ->
        if (visiblePage == IslandsPage.Priority) {
            IslandPriorityScreen(active = priorityOpen, onBack = { priorityOpen = false })
            return@AnimatedContent
        }
        if (visiblePage == IslandsPage.Catalog) {
            CommunityCatalogScreen(
                active = catalogOpen,
                onBack = { catalogOpen = false },
                onAdd = { presets, slug ->
                    catalogOpen = false
                    importIslands(presets, slug)
                },
            )
            return@AnimatedContent
        }
        val pageIsland = (visiblePage as? IslandsPage.Editor)?.let { editor ->
            settings.islands.firstOrNull { it.id == editor.islandId }
        }
        if (pageIsland == null) {
            val providers = rememberInstalledIslandProviders()
            val islandGroups = remember(settings.islands, context) {
                groupByApp(
                    items = settings.islands.filterNot { it.isSwipeDownOnly },
                    packageOf = { island ->
                        island.associatedAppPackage { widgetId ->
                            CustomIslandWidgets.info(widgetId)?.provider?.packageName
                        }
                    },
                    resolveAppName = { pkg -> resolveAppLabel(context, pkg) },
                )
            }
            LazyColumn(
                state = islandListScroll,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp).withFloatingNavigationPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "island_actions") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.appTourTarget(AppTourStep.NEW_ISLAND),
                            onClick = {
                                CustomIslandStore.create()?.let { id ->
                                    editingId = id
                                    tour?.activate(AppTourStep.NEW_ISLAND)
                                }
                            },
                        ) {
                            Icon(LarpIcons.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("New Island")
                        }
                        OutlinedButton(shapes = ButtonDefaults.shapes(), enabled = !importing, onClick = { catalogOpen = true }) {
                            Text("Catalog")
                        }
                        OutlinedButton(shapes = ButtonDefaults.shapes(), enabled = !importing, onClick = { showImportPreset = true }) {
                            Text("Import")
                        }
                    }
                }
                item(key = "island_priority") {
                    IslandPriorityListItem(customIslands = settings.islands, installed = providers, onClick = { priorityOpen = true })
                }
                builtInItems()
                item(key = "swipe_down_island") {
                    val swipeDown = settings.existingSwipeDownIsland
                    val enabled = settings.swipeDownIsland != null
                    LarpListItem(
                        title = "Swipe-down island",
                        subtitle = swipeDown?.name?.takeIf(String::isNotBlank) ?: "Open by swiping down from the camera cutout",
                        icon = LarpIcons.KeyboardArrowDown,
                        highlighted = enabled,
                        onClick = { CustomIslandStore.openSwipeDownEditor()?.let { editingId = it } },
                        trailing = {
                            Switch(
                                checked = enabled, enabled = swipeDown?.hasExpandedContent == true,
                                onCheckedChange = { CustomIslandStore.setSwipeDownActive(if (it) swipeDown?.id else null) },
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(LarpIcons.ArrowForwardIos, null, Modifier.padding(end = 4.dp).size(14.dp))
                        },
                    )
                }
                if (!providers.isNullOrEmpty()) {
                    item(key = "island_providers") { IslandProviderSettings(providers) }
                }
                islandGroups.forEach { group ->
                    if (group.packageName != null || group.items.size > 1) {
                        item(key = "custom_group:${group.packageName.orEmpty()}") {
                            AppCategoryHeader(
                                packageName = group.packageName,
                                appName = group.appName,
                                count = group.items.size,
                                onShareBundle = {
                                    shareBundleState = BundleShareRequest(
                                        appPackage = group.packageName,
                                        appName = group.appName,
                                        presets = group.items.map { island ->
                                            val info = displayInfo(island)
                                            CustomIslandPreset(
                                                id = island.id,
                                                name = island.name.ifBlank { info.title },
                                                island = island,
                                            )
                                        },
                                    )
                                },
                            )
                        }
                    }
                    itemsIndexed(group.items, key = { _, island -> "custom_island:${island.id}" }) { index, island ->
                        val active = isIslandActive(island)
                        val info = remember(island) { displayInfo(island) }
                        val itemIcon = island.representativeIcon(
                            fallback = if (island.isSwipeDownOnly) LarpIcons.KeyboardArrowDown else LarpIcons.Apps,
                        )
                        LarpListItem(
                            title = info.title,
                            subtitle = info.subtitle,
                            highlighted = active,
                            icon = itemIcon,
                            subtitleMaxLines = 2,
                            onClick = { editingId = island.id },
                            onMoveUp = if (group.items.size > 1) {
                                {
                                    if (index > 0) CustomIslandStore.swap(island.id, group.items[index - 1].id)
                                }
                            } else null,
                            canMoveUp = index > 0,
                            onMoveDown = if (group.items.size > 1) {
                                {
                                    if (index < group.items.lastIndex) {
                                        CustomIslandStore.swap(island.id, group.items[index + 1].id)
                                    }
                                }
                            } else null,
                            canMoveDown = index < group.items.lastIndex,
                            trailing = {
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = { shareIslandId = island.id },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = LarpIcons.Share,
                                        contentDescription = "Share ${info.title}",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = { deleteId = island.id },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = LarpIcons.DeleteOutline,
                                        contentDescription = "Delete ${info.title}",
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                                Switch(
                                    checked = active,
                                    enabled = island.hasContent || active,
                                    onCheckedChange = { setIslandActive(island, it) },
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = LarpIcons.ArrowForwardIos,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 4.dp).size(14.dp),
                                )
                            },
                        )
                    }
                }
                if (providers.isNullOrEmpty()) {
                    item(key = "island_providers") { IslandProviderSettings(providers) }
                }
            }
        } else {
            val active = isIslandActive(pageIsland)
            val info = remember(pageIsland) { displayInfo(pageIsland) }
            val editorScroll = rememberLazyListState()
            LaunchedEffect(tour?.step) {
                if (tour?.step == AppTourStep.ADD_COMPONENT) editorScroll.requestScrollToItem(0)
            }
            val pageIds = remember(pageIsland.extraPages) { pageIsland.pageIds }
            val pageIndex = pageIds.indexOf(selectedPageId).coerceAtLeast(0)
            val currentPageId = pageIds[pageIndex]
            val pageComponents = pageIsland.componentsOnPage(currentPageId)
            val selectedComponent = pageComponents.firstOrNull { it.id == editComponentId }
            val editingPreview = settingsSection == null
            val activePosition = editPosition.takeIf { editingPreview }
            val activeComponent = selectedComponent.takeIf { editingPreview }
            val inspectorItemKey = activeComponent?.let { "component:${it.id}" }
                ?: activePosition?.let { "${pageIsland.id}/${it.name}" } ?: settingsSection?.name
            ScrollToInspectorEffect(
                scrollState = editorScroll,
                selectedKey = inspectorItemKey,
                inspectorIndex = 0,
            )

            fun showElementGrid() {
                editPosition = null
                editComponentId = null
                settingsSection = null
                editorScroll.requestScrollToItem(0)
            }

            fun selectPage(id: String) {
                selectedPageId = id
                showElementGrid()
            }

            fun selectPosition(position: CustomIslandPosition) {
                if (activePosition == position) {
                    showElementGrid()
                } else {
                    editComponentId = null
                    editPosition = position
                    settingsSection = null
                }
            }

            fun selectComponent(id: String) {
                if (activeComponent?.id == id) {
                    showElementGrid()
                } else {
                    editPosition = null
                    editComponentId = id
                    settingsSection = null
                }
            }

            fun addComponent() {
                addingComponent = true
                tour?.activate(AppTourStep.ADD_COMPONENT)
            }

            if (editingId == pageIsland.id) {
                val navigateBack: () -> Unit = {
                    if (inspectorItemKey != null) showElementGrid() else editingId = null
                }
                BackHandler(onBack = navigateBack)
                BindSubPageTopBar(
                    key = "custom_island:${pageIsland.id}",
                    title = if (pageIsland.isSwipeDownOnly) "Swipe-down island" else info.title,
                    subtitle = info.subtitle,
                    onBack = navigateBack,
                    onTitleClick = if (pageIsland.isSwipeDownOnly) null else ({ renamingId = pageIsland.id }),
                    actions = {
                        if (!pageIsland.isSwipeDownOnly) {
                            IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                                CustomIslandStore.duplicate(pageIsland.id)?.let { newId ->
                                    editingId = newId
                                    Toast.makeText(context, "Island duplicated", Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                Icon(LarpIcons.ContentCopy, contentDescription = "Duplicate island")
                            }
                            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { shareIslandId = pageIsland.id }) {
                                Icon(LarpIcons.Share, contentDescription = "Share preset")
                            }
                        }
                        Switch(
                            checked = active,
                            enabled = pageIsland.hasContent || active,
                            onCheckedChange = { setIslandActive(pageIsland, it) },
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    },
                )
            }

            IslandPreviewSettingsList(
                state = editorScroll,
                allowHiddenElements = true,
                expandPreviewForTour = tour?.step == AppTourStep.ADD_COMPONENT,
                preview = { showHiddenElements ->
                    CustomIslandPreview(
                        configuredIsland = pageIsland,
                        pageId = currentPageId,
                        onPageChange = ::selectPage,
                        cutoutInfo = cutoutInfo,
                        selected = activePosition,
                        selectedComponentId = activeComponent?.id,
                        onSelectComponent = ::selectComponent,
                        onAddComponent = ::addComponent,
                        onSelect = ::selectPosition,
                        showHiddenElements = showHiddenElements,
                    )
                },
            ) {
                val section = settingsSection
                when {
                    section != null -> item(key = section.name) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            IslandPreviewInspectorHeader(section.label, section.icon, ::showElementGrid)
                            when (section) {
                                CustomIslandSettingsSection.LAYOUT -> CustomIslandDimensionSettings(pageIsland)
                                CustomIslandSettingsSection.BACKGROUND -> CustomIslandBackgroundSettings(pageIsland)
                                CustomIslandSettingsSection.VISIBILITY -> CustomIslandVisibilitySettings(pageIsland)
                                CustomIslandSettingsSection.CONDITION -> CustomIslandConditionSettings(pageIsland)
                                CustomIslandSettingsSection.BEHAVIOR -> CustomIslandBehaviorSettings(pageIsland)
                            }
                        }
                    }
                    activePosition != null -> item(key = "${pageIsland.id}/${activePosition.name}") {
                        CustomIslandSlotSettings(
                            pageIsland, activePosition,
                            onDismiss = ::showElementGrid,
                            onChooseWidget = { widgetPosition = activePosition },
                            onChooseIcon = { iconPosition = activePosition },
                        )
                    }
                    activeComponent != null -> item(key = "component:${activeComponent.id}") {
                        CustomIslandComponentInspector(pageIsland, activeComponent, onDismiss = ::showElementGrid, onPageChange = ::selectPage)
                    }
                    else -> item(key = "preview_elements") {
                        val components = pageComponents
                        val kindCounts = components.groupingBy { it.kind }.eachCount()
                        val seenKinds = mutableMapOf<CustomComponentKind, Int>()
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                if (pageIds.size > 1) {
                                    IslandPageNavigation(pageIndex, pageIds.size) { selectPage(pageIds[it]) }
                                } else Text("Page 1", style = MaterialTheme.typography.titleMedium)
                                Row {
                                    if (pageIndex > 0) IconButton(onClick = {
                                        if (CustomIslandStore.removePage(pageIsland.id, currentPageId)) {
                                            selectPage(pageIds[pageIndex - 1])
                                            Toast.makeText(context, "Page removed. Its components are on page $pageIndex.", Toast.LENGTH_SHORT).show()
                                        }
                                    }) { Icon(LarpIcons.DeleteOutline, "Remove page") }
                                    TextButton(onClick = {
                                        CustomIslandStore.addPage(pageIsland.id)?.let(::selectPage)
                                    }) {
                                        Icon(LarpIcons.Add, null, Modifier.size(18.dp))
                                        Text("Add page")
                                    }
                                }
                            }
                            IslandElementGrid(buildList {
                                for (position in CustomIslandPosition.entries) {
                                    if (position == CustomIslandPosition.MAIN || pageIsland.isSwipeDownOnly && !position.isExpandedWing) continue
                                    add(IslandElementTile(position.label, position.editorIcon) { selectPosition(position) })
                                }
                                for (component in components) {
                                    val kind = component.kind
                                    val label = if (kindCounts.getValue(kind) == 1) kind.label else {
                                        val number = (seenKinds[kind] ?: 0) + 1
                                        seenKinds[kind] = number
                                        "${kind.label} $number"
                                    }
                                    add(IslandElementTile(label, kind.editorIcon) { selectComponent(component.id) })
                                }
                                add(IslandElementTile("Add component", LarpIcons.Add, ::addComponent))
                                for (option in CustomIslandSettingsSection.entries) {
                                    if (pageIsland.isSwipeDownOnly && (option == CustomIslandSettingsSection.CONDITION ||
                                            option == CustomIslandSettingsSection.VISIBILITY)) continue
                                    add(IslandElementTile(option.label, option.icon) { settingsSection = option })
                                }
                            })
                        }
                    }
                }
            }
        }
    }

    renamingId?.let { id ->
        val island = settings.islands.firstOrNull { it.id == id }
        if (island != null) {
            val info = remember(island) { displayInfo(island) }
            var draft by rememberSaveable(id) {
                mutableStateOf(
                    island.name.trim().takeUnless { it.equals("Custom island", ignoreCase = true) }.orEmpty(),
                )
            }
            AlertDialog(
                onDismissRequest = { renamingId = null },
                title = { Text("Rename Island") },
                text = {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(48) },
                        label = { Text("Island name") },
                        placeholder = { Text(info.fallbackTitle) },
                        supportingText = { Text("Leave blank to use the automatic name.") },
                        singleLine = true,
                        trailingIcon = if (draft.isNotEmpty()) {
                            {
                                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { draft = "" }) {
                                    Icon(LarpIcons.Clear, contentDescription = "Clear name")
                                }
                            }
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        CustomIslandStore.rename(id, draft)
                        renamingId = null
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { renamingId = null }) { Text("Cancel") } },
            )
        } else {
            renamingId = null
        }
    }

    deleteId?.let { id ->
        val island = settings.islands.firstOrNull { it.id == id }
        if (island != null) {
            val info = remember(island) { displayInfo(island) }
            AlertDialog(
                onDismissRequest = { deleteId = null },
                title = { Text(if (island.hasContent) "Delete ${info.title}?" else "Delete island?") },
                text = { Text("This removes the island and its configured widgets.") },
                confirmButton = {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        if (editingId == id) editingId = null
                        CustomIslandStore.remove(id)
                        deleteId = null
                    }) { Text("Delete") }
                },
                dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { deleteId = null }) { Text("Cancel") } },
            )
        }
    }

    shareIslandId?.let { id ->
        val island = settings.islands.firstOrNull { it.id == id }
        if (island != null) {
            val info = remember(island) { displayInfo(island) }
            SharePresetDialog(
                sourceIsland = island,
                initialName = island.name.ifBlank { info.title },
                onDismiss = { shareIslandId = null },
            )
        } else {
            shareIslandId = null
        }
    }

    shareBundleState?.let { request ->
        ShareBundleDialog(
            appPackage = request.appPackage,
            appName = request.appName,
            sourcePresets = request.presets,
            onDismiss = { shareBundleState = null },
        )
    }

    if (showImportPreset) {
        ImportPresetDialog(
            onDismiss = { showImportPreset = false },
            onImportAndAddIslands = { importIslands(it) },
        )
    }

    if (editingIsland != null && addingComponent) {
        AlertDialog(
            onDismissRequest = { addingComponent = false },
            title = { Text("Add component") },
            text = {
                Column {
                    CustomComponentKind.entries.forEach { kind ->
                        TextButton(
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                addingComponent = false
                                if (kind == CustomComponentKind.WIDGET) {
                                    widgetPosition = CustomIslandPosition.MAIN
                                } else {
                                    val component = CustomIslandComponent(kind = kind, pageId = selectedPageId.takeIf { it in editingIsland.extraPages }.orEmpty())
                                    CustomIslandStore.editComponents(editingIsland.id) { it + component }
                                    editPosition = null
                                    editComponentId = component.id
                                    settingsSection = null
                                }
                            },
                        ) { Text(kind.label) }
                    }
                }
            },
            confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { addingComponent = false }) { Text("Cancel") } },
        )
    }

    val chooseWidget = widgetPosition
    if (editingIsland != null && chooseWidget != null) {
        CustomWidgetPicker(
            onDismiss = { widgetPosition = null },
            onPick = { provider ->
                widgetPosition = null
                activity?.let { CustomIslandWidgets.bind(it, editingIsland.id, chooseWidget, provider, selectedPageId) }
            },
        )
    }

    val chooseIcon = iconPosition
    if (editingIsland != null && chooseIcon != null) {
        val slot = editingIsland.slot(chooseIcon)
        AlertDialog(
            onDismissRequest = { iconPosition = null },
            title = { Text("Choose an Icon") },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(48.dp),
                    modifier = Modifier.heightIn(max = 360.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(SORTED_CUSTOM_ISLAND_ICONS, key = { it.name }) { icon ->
                        val checked = slot.icon == icon
                        Surface(
                            selected = checked,
                            onClick = {
                                CustomIslandStore.configureSlot(
                                    editingIsland.id,
                                    chooseIcon,
                                    slot.copy(icon = icon, widgetId = null, image = null, text = null),
                                )
                                iconPosition = null
                            },
                            shape = CircleShape,
                            color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(icon.image, contentDescription = icon.label, modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { iconPosition = null }) { Text("Cancel") } },
        )
    }
}
