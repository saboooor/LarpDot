@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.customIslandDisplayInfo
import ca.saboor.larpdot.ui.components.BindSubPageTopBar
import ca.saboor.larpdot.ui.components.LarpAppIcon
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.withFloatingNavigationPadding
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.islandPriorityOrderWithCustom
import ca.saboor.larpdot.ui.theme.LarpIcons

@Composable
internal fun IslandPriorityListItem(
    customIslands: List<CustomIsland>,
    installed: List<ca.saboor.larpdot.service.IslandProviders.Provider>?,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val islandPriorityOrder by OverlayPreferences.islandPriorityOrderFlow.collectAsState()
    val revision by ca.saboor.larpdot.service.IslandProviders.revision.collectAsState()
    val topLabel = remember(islandPriorityOrder, customIslands, installed, revision, context) {
        val approved = installed.orEmpty().filter { ca.saboor.larpdot.service.IslandProviders.approved(context, it) }
            .associate { IslandPriorityItem.Provider(it.component.flattenToString()) to it.label }
        val topPriority = islandPriorityOrderWithCustom(islandPriorityOrder, customIslands).firstOrNull { it !is IslandPriorityItem.Provider || it in approved }
        val custom = customIslands.firstOrNull { it.id == (topPriority as? IslandPriorityItem.Custom)?.islandId }
        custom?.let { island ->
            customIslandDisplayInfo(
                island = island,
                resolveAppName = { pkg -> resolveAppLabel(context, pkg) },
                resolveWidgetPackage = { widgetId -> CustomIslandWidgets.info(widgetId)?.provider?.packageName },
            ) { widgetId -> CustomIslandWidgets.widgetLabels(context, widgetId) }.title
        } ?: (topPriority as? IslandPriorityItem.Provider)?.let(approved::get) ?: topPriority?.label ?: "Default"
    }
    LarpListItem(
        title = "Island Priority",
        subtitle = "Top: $topLabel",
        icon = LarpIcons.Layers,
        onClick = onClick,
        trailing = {
            Icon(
                imageVector = LarpIcons.ArrowForwardIos,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
        },
    )
}

@Composable
internal fun IslandPriorityScreen(active: Boolean, onBack: () -> Unit, expandedList: Boolean = false) {
    val context = LocalContext.current
    val priority by if (expandedList) OverlayPreferences.expandedListPriorityOrderFlow.collectAsState()
        else OverlayPreferences.islandPriorityOrderFlow.collectAsState()
    fun saveOrder(order: List<IslandPriorityItem>) {
        if (expandedList) OverlayPreferences.setExpandedListPriorityOrder(context, order)
        else OverlayPreferences.setIslandPriorityOrder(context, order)
    }
    val customIslandSettings by CustomIslandStore.settings.collectAsState()
    val islands = remember(customIslandSettings.islands, expandedList) {
        if (expandedList) customIslandSettings.islands.filter { it.hasExpandedContent }
        else customIslandSettings.islands
    }
    // Third-party providers only run while unlocked.
    val installed = if (expandedList) null else rememberInstalledIslandProviders()
    val revision by ca.saboor.larpdot.service.IslandProviders.revision.collectAsState()
    val providers = remember(installed, revision) {
        installed.orEmpty().filter { ca.saboor.larpdot.service.IslandProviders.approved(context, it) }
            .associate { IslandPriorityItem.Provider(it.component.flattenToString()) to it.label }
    }
    val order = remember(priority, islands, providers) {
        (islandPriorityOrderWithCustom(priority, islands) + providers.keys).distinct()
            .filter { it !is IslandPriorityItem.Provider || it in providers }
    }
    val defaultOrder = remember(islands, providers) {
        islandPriorityOrderWithCustom(emptyList(), islands) + providers.keys
    }
    if (active) {
        BackHandler(onBack = onBack)
        BindSubPageTopBar(
            key = if (expandedList) "expanded_list_priority" else "island_priority",
            title = if (expandedList) "List priority" else "Island Priority",
            subtitle = if (expandedList) "Top cards appear first on the lock screen and AOD"
                else "Higher entries take the main island first",
            onBack = onBack,
            actions = if (order != defaultOrder) {
                {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { saveOrder(defaultOrder) },
                    ) {
                        Icon(LarpIcons.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
            } else null,
        )
    }
    val scroll = rememberLazyListState()
    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp).withFloatingNavigationPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            IslandPriorityCard(
                scroll = scroll,
                order = order,
                providerLabels = providers,
                customIslands = islands,
                activeCustomIslandIds = customIslandSettings.activeIds,
                onOrderChange = ::saveOrder,
            )
        }
    }
}

@Composable
private fun IslandPriorityCard(
    scroll: LazyListState,
    order: List<IslandPriorityItem>,
    providerLabels: Map<IslandPriorityItem.Provider, String>,
    customIslands: List<CustomIsland>,
    activeCustomIslandIds: Set<String>,
    onOrderChange: (List<IslandPriorityItem>) -> Unit,
) {
    LarpCard {
        val context = LocalContext.current
        val coordinates = remember { mutableMapOf<IslandPriorityItem, LayoutCoordinates>() }
        val currentOrder by rememberUpdatedState(order)
        var dropTarget by remember { mutableStateOf<IslandPriorityItem?>(null) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            order.forEachIndexed { index, item ->
                val isTop = index == 0
                val customIsland = if (item is IslandPriorityItem.Custom) {
                    customIslands.firstOrNull { it.id == item.islandId }
                } else null
                val customDisplayInfo = remember(customIsland) {
                    customIsland?.let { island ->
                        customIslandDisplayInfo(
                            island = island,
                            resolveAppName = { pkg -> resolveAppLabel(context, pkg) },
                            resolveWidgetPackage = { widgetId ->
                                CustomIslandWidgets.info(widgetId)?.provider?.packageName
                            },
                        ) { widgetId ->
                            CustomIslandWidgets.widgetLabels(context, widgetId)
                        }
                    }
                }
                val customAppPackage = remember(customIsland) {
                    customIsland?.associatedAppPackage { widgetId ->
                        CustomIslandWidgets.info(widgetId)?.provider?.packageName
                    }
                }
                val label = customDisplayInfo?.title ?: (item as? IslandPriorityItem.Provider)?.let(providerLabels::get) ?: item.label
                val subtitle = customDisplayInfo?.subtitle ?: item.subtitle
                val badge = if (customIsland != null) {
                    if (customIsland.id in activeCustomIslandIds) "Custom" else "Custom · Off"
                } else null
                val itemIcon = when (item) {
                    IslandPriorityItem.SHORT_TERM_ALERTS -> LarpIcons.BatteryChargingFull
                    IslandPriorityItem.LIVE_ACTIVITIES -> LarpIcons.NotificationsActive
                    IslandPriorityItem.MEDIA -> LarpIcons.MusicNote
                    IslandPriorityItem.PINNED_SHORT_TERM -> LarpIcons.PushPin
                    IslandPriorityItem.NAVIGATION -> LarpIcons.Navigation
                    IslandPriorityItem.FLASHLIGHT -> LarpIcons.FlashlightOn
                    is IslandPriorityItem.Provider -> LarpIcons.Apps
                    is IslandPriorityItem.Custom -> customIsland?.representativeIcon(LarpIcons.Apps) ?: LarpIcons.Apps
                }
                LarpListItem(
                    title = label,
                    modifier = Modifier.onGloballyPositioned { coordinates[item] = it }.pointerInput(item) {
                        fun center(row: IslandPriorityItem): Float? = coordinates[row]?.takeIf { it.isAttached }?.let {
                            it.positionInRoot().y + it.size.height / 2f
                        }
                        detectDragGesturesAfterLongPress(
                            onDragStart = { dropTarget = item },
                            onDragEnd = {
                                val from = currentOrder.indexOf(item)
                                val to = currentOrder.indexOf(dropTarget)
                                if (from >= 0 && to >= 0 && from != to) {
                                    val moved = currentOrder.toMutableList()
                                    moved.add(to, moved.removeAt(from))
                                    onOrderChange(moved)
                                }
                                dropTarget = null
                            },
                            onDragCancel = { dropTarget = null },
                        ) { change, delta ->
                            val row = coordinates[item]?.takeIf { it.isAttached } ?: return@detectDragGesturesAfterLongPress
                            change.consume()
                            val y = row.positionInRoot().y + change.position.y
                            dropTarget = currentOrder.minByOrNull { candidate -> center(candidate)?.let { kotlin.math.abs(it - y) } ?: Float.MAX_VALUE }
                            if (change.position.y !in 0f..row.size.height.toFloat()) scroll.dispatchRawDelta(delta.y)
                        }
                    },
                    subtitle = subtitle,
                    highlighted = dropTarget?.let { it == item } ?: isTop,
                    badge = badge,
                    rank = index + 1,
                    icon = if (customAppPackage == null) itemIcon else null,
                    leading = if (customAppPackage != null) {
                        {
                            LarpAppIcon(
                                packageName = customAppPackage,
                                contentDescription = label,
                                size = 22.dp,
                                cornerRadius = 6.dp,
                                fallbackIcon = itemIcon,
                                fallbackTint = if (isTop) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    } else null,
                    subtitleMaxLines = if (customIsland != null) 2 else 1,
                    onMoveUp = {
                        if (index > 0) {
                            val updated = order.toMutableList()
                            updated.add(index - 1, updated.removeAt(index))
                            onOrderChange(updated)
                        }
                    },
                    canMoveUp = index > 0,
                    onMoveDown = {
                        if (index < order.lastIndex) {
                            val updated = order.toMutableList()
                            updated.add(index + 1, updated.removeAt(index))
                            onOrderChange(updated)
                        }
                    },
                    canMoveDown = index < order.lastIndex,
                )
            }
        }
    }
}

