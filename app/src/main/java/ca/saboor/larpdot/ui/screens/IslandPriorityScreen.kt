@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import androidx.activity.compose.BackHandler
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
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val islandPriorityOrder by OverlayPreferences.islandPriorityOrderFlow.collectAsState()
    val topLabel = remember(islandPriorityOrder, customIslands, context) {
        val topPriority = islandPriorityOrderWithCustom(islandPriorityOrder, customIslands).firstOrNull()
        val custom = customIslands.firstOrNull { it.id == (topPriority as? IslandPriorityItem.Custom)?.islandId }
        custom?.let { island ->
            customIslandDisplayInfo(
                island = island,
                resolveAppName = { pkg -> resolveAppLabel(context, pkg) },
                resolveWidgetPackage = { widgetId -> CustomIslandWidgets.info(widgetId)?.provider?.packageName },
            ) { widgetId -> CustomIslandWidgets.widgetLabels(context, widgetId) }.title
        } ?: topPriority?.label ?: "Default"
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
internal fun IslandPriorityScreen(active: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val islandPriorityOrder by OverlayPreferences.islandPriorityOrderFlow.collectAsState()
    val customIslandSettings by CustomIslandStore.settings.collectAsState()
    val order = remember(islandPriorityOrder, customIslandSettings.islands) {
        islandPriorityOrderWithCustom(islandPriorityOrder, customIslandSettings.islands)
    }
    val defaultOrder = remember(customIslandSettings.islands) {
        islandPriorityOrderWithCustom(emptyList(), customIslandSettings.islands)
    }
    if (active) {
        BackHandler(onBack = onBack)
        BindSubPageTopBar(
            key = "island_priority",
            title = "Island Priority",
            subtitle = "Higher entries take the main island first",
            onBack = onBack,
            actions = if (order != defaultOrder) {
                {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { OverlayPreferences.setIslandPriorityOrder(context, defaultOrder) },
                    ) {
                        Icon(LarpIcons.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
            } else null,
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp).withFloatingNavigationPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            IslandPriorityCard(
                order = order,
                customIslands = customIslandSettings.islands,
                activeCustomIslandIds = customIslandSettings.activeIds,
                onOrderChange = { OverlayPreferences.setIslandPriorityOrder(context, it) },
            )
        }
    }
}

@Composable
private fun IslandPriorityCard(
    order: List<IslandPriorityItem>,
    customIslands: List<CustomIsland>,
    activeCustomIslandIds: Set<String>,
    onOrderChange: (List<IslandPriorityItem>) -> Unit,
) {
    LarpCard {
        val context = LocalContext.current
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
                val label = customDisplayInfo?.title ?: item.label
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
                    is IslandPriorityItem.Custom -> customIsland?.representativeIcon(LarpIcons.Apps) ?: LarpIcons.Apps
                }
                LarpListItem(
                    title = label,
                    subtitle = subtitle,
                    highlighted = isTop,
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

