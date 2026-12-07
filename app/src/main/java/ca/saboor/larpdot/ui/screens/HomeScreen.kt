package ca.saboor.larpdot.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.service.BreadcrumbTracker
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.DotAccessibilityService
import ca.saboor.larpdot.service.ForegroundAppTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ShizukuBatteryStatus
import ca.saboor.larpdot.service.ShizukuEarbudBattery
import ca.saboor.larpdot.service.customIslandDisplayInfo
import ca.saboor.larpdot.ui.components.BindSubPageTopBar
import ca.saboor.larpdot.ui.components.LarpAppIcon
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.LarpNudgeSliderRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.islandPriorityOrderWithCustom
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class HomeSubPage {
    NONE,
    ISLAND_PRIORITY,
    APP_BLACKLIST,
}

private val AUTO_COLLAPSE_OPTIONS = listOf(
    0 to "Off",
    5 to "5s",
    10 to "10s",
    15 to "15s",
    30 to "30s",
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    onStartTour: () -> Unit,
    resetTick: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    var activeSubPage by rememberSaveable { mutableStateOf(HomeSubPage.NONE) }
    var handledResetTick by rememberSaveable { mutableIntStateOf(resetTick) }
    val slideTravel = with(density) { 18.dp.roundToPx() }

    LaunchedEffect(resetTick) {
        if (resetTick != handledResetTick) {
            handledResetTick = resetTick
            activeSubPage = HomeSubPage.NONE
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        ForegroundAppTracker.refreshUsageAccess(context)
        ShizukuEarbudBattery.refreshStatus()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ForegroundAppTracker.refreshUsageAccess(context)
                ShizukuEarbudBattery.refreshStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        FlashlightController.init(context)
    }

    val hardwareCutout = remember(configuration) { CutoutDetector.detectHardwareCutout(context) }
    val defaultDiameterDp = with(density) { (hardwareCutout.radiusPx * 2f).toDp() }.value.roundToInt()

    AnimatedContent(
        targetState = activeSubPage,
        modifier = modifier.fillMaxSize().clipToBounds(),
        label = "home_subpage",
        transitionSpec = {
            val direction = if (targetState != HomeSubPage.NONE) 1 else -1
            LarpMotion.horizontalSlideTransition(direction, slideTravel)
        },
    ) { page ->
        when (page) {
            HomeSubPage.APP_BLACKLIST -> {
                AppBlacklistScreen(
                    onBack = { activeSubPage = HomeSubPage.NONE },
                )
            }
            HomeSubPage.ISLAND_PRIORITY -> {
                val islandPriorityOrder by OverlayPreferences.islandPriorityOrderFlow.collectAsState()
                val customIslandSettings by CustomIslandStore.settings.collectAsState()
                val priorityOrder = remember(islandPriorityOrder, customIslandSettings.islands) {
                    islandPriorityOrderWithCustom(islandPriorityOrder, customIslandSettings.islands)
                }
                val defaultPriorityOrder = remember(customIslandSettings.islands) {
                    islandPriorityOrderWithCustom(emptyList(), customIslandSettings.islands)
                }
                IslandPriorityScreen(
                    order = priorityOrder,
                    defaultOrder = defaultPriorityOrder,
                    customIslands = customIslandSettings.islands,
                    activeCustomIslandIds = customIslandSettings.activeIds,
                    onOrderChange = { OverlayPreferences.setIslandPriorityOrder(context, it) },
                    onReset = { OverlayPreferences.setIslandPriorityOrder(context, defaultPriorityOrder) },
                    onBack = { activeSubPage = HomeSubPage.NONE },
                )
            }
            HomeSubPage.NONE -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "tour") {
                        LarpCard {
                            HomeSubPageRow(
                                title = "Take a tour",
                                subtitle = "Learn where to tap as you use the app",
                                icon = LarpIcons.TouchApp,
                                onClick = onStartTour,
                            )
                        }
                    }
                    item(key = "cutout") {
                        SectionHeader(title = "Cutout Alignment")
                        CutoutAlignmentCard(defaultDiameterDp = defaultDiameterDp)
                    }
                    item(key = "priority_and_blacklist") {
                        SectionHeader(title = "Island Priority")
                        PriorityAndBlacklistHomeCard(
                            onOpenPriority = { activeSubPage = HomeSubPage.ISLAND_PRIORITY },
                            onOpenBlacklist = { activeSubPage = HomeSubPage.APP_BLACKLIST },
                        )
                    }
                    item(key = "behavior") {
                        SectionHeader(title = "Behavior")
                        IslandBehaviorCard()
                    }
                    item(key = "additional_features") {
                        SectionHeader(title = "Additional Features")
                        AdditionalFeaturesCard()
                    }
                }
            }
        }
    }
}

@Composable
private fun PriorityAndBlacklistHomeCard(
    onOpenPriority: () -> Unit,
    onOpenBlacklist: () -> Unit,
) {
    val context = LocalContext.current
    val islandPriorityOrder by OverlayPreferences.islandPriorityOrderFlow.collectAsState()
    val customIslandSettings by CustomIslandStore.settings.collectAsState()
    val appBlacklistEnabled by OverlayPreferences.appBlacklistEnabledFlow.collectAsState()
    val blacklistedPackages by OverlayPreferences.blacklistedPackagesFlow.collectAsState()

    val topLabel = remember(islandPriorityOrder, customIslandSettings.islands, context) {
        val topPriority = islandPriorityOrderWithCustom(islandPriorityOrder, customIslandSettings.islands).firstOrNull()
        when (topPriority) {
            is IslandPriorityItem.Custom -> {
                val custom = customIslandSettings.islands.firstOrNull { it.id == topPriority.islandId }
                custom?.let {
                    customIslandDisplayInfo(
                        island = it,
                        resolveAppName = { pkg -> resolveAppLabel(context, pkg) },
                        resolveWidgetPackage = { widgetId ->
                            CustomIslandWidgets.info(widgetId)?.provider?.packageName
                        },
                    ) { widgetId ->
                        CustomIslandWidgets.widgetLabels(context, widgetId)
                    }.title
                } ?: topPriority.label
            }
            null -> "Default"
            else -> topPriority.label
        }
    }

    val blacklistStatus = when {
        !appBlacklistEnabled -> "Off"
        blacklistedPackages.isEmpty() -> "No apps blocked"
        else -> "${blacklistedPackages.size} app${if (blacklistedPackages.size == 1) "" else "s"} blocked"
    }

    LarpCard {
        HomeSubPageRow(
            title = "Island Priority",
            subtitle = "Top: $topLabel",
            icon = LarpIcons.Layers,
            onClick = onOpenPriority,
        )
        LarpDivider()
        HomeSubPageRow(
            title = "App Blacklist",
            subtitle = blacklistStatus,
            icon = LarpIcons.Block,
            onClick = onOpenBlacklist,
        )
    }
}

@Composable
private fun HomeSubPageRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = LarpIcons.ArrowForwardIos,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun IslandPriorityScreen(
    order: List<IslandPriorityItem>,
    defaultOrder: List<IslandPriorityItem>,
    customIslands: List<CustomIsland>,
    activeCustomIslandIds: Set<String>,
    onOrderChange: (List<IslandPriorityItem>) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    BindSubPageTopBar(
        key = "island_priority",
        title = "Island Priority",
        subtitle = "Higher entries take the main island first",
        onBack = onBack,
        actions = if (order != defaultOrder) {
            {
                TextButton(onClick = onReset) {
                    Icon(LarpIcons.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
            }
        } else null,
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            IslandPriorityCard(
                order = order,
                customIslands = customIslands,
                activeCustomIslandIds = activeCustomIslandIds,
                onOrderChange = onOrderChange,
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

@Composable
private fun IslandBehaviorCard() {
    val context = LocalContext.current
    val minimizedMaxWidth by OverlayPreferences.minimizedMaxWidthPercent.collectAsState()
    val tapToExpand by OverlayPreferences.tapToExpandFlow.collectAsState()
    val hapticsEnabled by OverlayPreferences.hapticsEnabledFlow.collectAsState()
    val expandedAutoCollapseSeconds by OverlayPreferences.expandedAutoCollapseSecondsFlow.collectAsState()
    val holdToExpandDurationMs by OverlayPreferences.holdToExpandDurationMsFlow.collectAsState()
    val hideWhenScreenOff by OverlayPreferences.hideWhenScreenOffFlow.collectAsState()
    val hideOnLockScreen by OverlayPreferences.hideOnLockScreenFlow.collectAsState()
    val hideInFullscreen by OverlayPreferences.hideInFullscreenFlow.collectAsState()
    val hideInLandscape by OverlayPreferences.hideInLandscapeFlow.collectAsState()
    val hideInDnd by OverlayPreferences.hideInDndFlow.collectAsState()
    val hideInRelatedApp by OverlayPreferences.hideInRelatedAppFlow.collectAsState()
    val wakeOnProximityBlackout by OverlayPreferences.wakeOnProximityBlackoutFlow.collectAsState()
    val shizukuStatus by ShizukuEarbudBattery.status.collectAsState()
    val usageAccessGranted by ForegroundAppTracker.hasUsageAccess.collectAsState()

    LarpCard {
        CutoutSliderRow(
            label = "Max minimized width",
            value = minimizedMaxWidth,
            valueRange = 40f..100f,
            unit = "%",
            onValueChange = { OverlayPreferences.setMinimizedMaxWidthPercent(context, it) },
            onNudge = { OverlayPreferences.setMinimizedMaxWidthPercent(context, minimizedMaxWidth + it) },
        )

        LarpDivider()

        LarpSwitchRow(
            title = "Tap to Expand",
            subtitle = "Tap expands island, hold opens app",
            icon = LarpIcons.TouchApp,
            checked = tapToExpand,
            onCheckedChange = { OverlayPreferences.setTapToExpandEnabled(context, it) },
        )

        CutoutSliderRow(
            label = "Hold duration",
            value = holdToExpandDurationMs.toFloat(),
            valueRange = OverlayPreferences.MIN_HOLD_TO_EXPAND_DURATION_MS.toFloat()..OverlayPreferences.MAX_HOLD_TO_EXPAND_DURATION_MS.toFloat(),
            unit = "ms",
            onValueChange = { raw ->
                val snapped = ((raw / 25f).roundToInt() * 25)
                OverlayPreferences.setHoldToExpandDurationMs(context, snapped)
            },
            onNudge = { delta ->
                OverlayPreferences.setHoldToExpandDurationMs(context, holdToExpandDurationMs + delta * 25)
            },
        )

        LarpDivider()

        LarpSwitchRow(
            title = "Haptic Feedback",
            icon = LarpIcons.Vibration,
            checked = hapticsEnabled,
            onCheckedChange = { OverlayPreferences.setHapticsEnabled(context, it) },
        )

        LarpDivider()

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Auto-Collapse",
                style = MaterialTheme.typography.titleMedium,
            )
            LarpConnectedButtons(
                options = AUTO_COLLAPSE_OPTIONS.map { (seconds, label) ->
                    LarpButtonOption(
                        checked = expandedAutoCollapseSeconds == seconds,
                        label = label,
                        onCheckedChange = {
                            OverlayPreferences.setExpandedAutoCollapseSeconds(context, seconds)
                        },
                    )
                },
            )
        }

        LarpDivider()

        LarpSwitchRow(
            title = "Hide When Screen Is Off",
            icon = LarpIcons.PowerSettingsNew,
            checked = hideWhenScreenOff,
            onCheckedChange = { OverlayPreferences.setHideWhenScreenOffEnabled(context, it) },
        )

        LarpDivider()

        LarpSwitchRow(
            title = "Hide on Lock Screen",
            icon = LarpIcons.Lock,
            checked = hideOnLockScreen,
            onCheckedChange = { OverlayPreferences.setHideOnLockScreenEnabled(context, it) },
        )

        LarpDivider()

        LarpSwitchRow(
            title = "Hide in Fullscreen",
            subtitle = "Requires Accessibility",
            icon = LarpIcons.Fullscreen,
            checked = hideInFullscreen,
            onCheckedChange = { OverlayPreferences.setHideInFullscreenEnabled(context, it) },
        )

        LarpDivider()

        LarpSwitchRow(
            title = "Hide in Landscape",
            icon = LarpIcons.ScreenRotation,
            checked = hideInLandscape,
            onCheckedChange = { OverlayPreferences.setHideInLandscapeEnabled(context, it) },
        )

        LarpDivider()

        LarpSwitchRow(
            title = "Hide in Do Not Disturb",
            icon = LarpIcons.DoNotDisturbOn,
            checked = hideInDnd,
            onCheckedChange = { OverlayPreferences.setHideInDndEnabled(context, it) },
        )

        LarpDivider()

        LarpSwitchRow(
            title = "Hide in Related App",
            subtitle = "Hide music, live activities, and custom islands while their app is open",
            icon = LarpIcons.Apps,
            checked = hideInRelatedApp,
            onCheckedChange = { OverlayPreferences.setHideInRelatedAppEnabled(context, it) },
        )

        if (hideInRelatedApp && !usageAccessGranted) {
            Text(
                text = "Allow usage access to detect which app is currently open.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { ForegroundAppTracker.openUsageAccessSettings(context) }) {
                Icon(LarpIcons.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Grant usage access")
            }
        }

        LarpDivider()

        LarpSwitchRow(
            title = "Wake on Proximity Blackout",
            subtitle = "Immediately wake the screen via Shizuku if the proximity sensor blanks it during a call",
            icon = LarpIcons.Call,
            checked = wakeOnProximityBlackout,
            onCheckedChange = { OverlayPreferences.setWakeOnProximityBlackoutEnabled(context, it) },
        )

        if (wakeOnProximityBlackout && shizukuStatus != ShizukuBatteryStatus.READY) {
            Text(
                text = when (shizukuStatus) {
                    ShizukuBatteryStatus.NEEDS_PERMISSION ->
                        "Allow LarpDot in Shizuku so it can wake the screen out of proximity blackouts."
                    else ->
                        "Start Shizuku and grant LarpDot access to wake the screen out of proximity blackouts."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = {
                    if (shizukuStatus == ShizukuBatteryStatus.NEEDS_PERMISSION) {
                        ShizukuEarbudBattery.requestPermission()
                    } else {
                        ShizukuEarbudBattery.managerLaunchIntent(context)?.let {
                            runCatching { context.startActivity(it) }
                        }
                    }
                },
            ) {
                Icon(LarpIcons.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    if (shizukuStatus == ShizukuBatteryStatus.NEEDS_PERMISSION) {
                        "Allow Shizuku"
                    } else {
                        "Open Shizuku"
                    },
                )
            }
        }
    }
}

@Composable
private fun AdditionalFeaturesCard() {
    val context = LocalContext.current
    val breadcrumbsEnabled by OverlayPreferences.breadcrumbsEnabledFlow.collectAsState()
    val breadcrumbOffsetXDp by OverlayPreferences.breadcrumbOffsetXDpFlow.collectAsState()
    val breadcrumbOffsetYDp by OverlayPreferences.breadcrumbOffsetYDpFlow.collectAsState()
    val rightSwipeFullShade by OverlayPreferences.rightSwipeFullShadeEnabledFlow.collectAsState()
    val usageAccessGranted by ForegroundAppTracker.hasUsageAccess.collectAsState()
    val isAccessibilityConnected by DotAccessibilityService.isServiceConnected.collectAsState()

    LarpCard {
        LarpSwitchRow(
            title = "Breadcrumbs",
            subtitle = "Show a back link above the clock to return to the previous app after a redirect",
            icon = LarpIcons.ArrowBack,
            checked = breadcrumbsEnabled,
            onCheckedChange = {
                OverlayPreferences.setBreadcrumbsEnabled(context, it)
                if (!it) BreadcrumbTracker.setPositionPreviewActive(false)
            },
        )

        var previewTick by remember { mutableIntStateOf(0) }
        val isPreviewActive by BreadcrumbTracker.positionPreviewActive.collectAsState()
        DisposableEffect(Unit) {
            onDispose { BreadcrumbTracker.setPositionPreviewActive(false) }
        }
        LaunchedEffect(previewTick) {
            if (previewTick > 0) {
                BreadcrumbTracker.setPositionPreviewActive(true)
                delay(2_200L)
                BreadcrumbTracker.setPositionPreviewActive(false)
            }
        }

        AnimatedVisibility(
            visible = breadcrumbsEnabled,
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CutoutSliderRow(
                    label = "Horizontal position",
                    value = breadcrumbOffsetXDp,
                    valueRange = -30f..160f,
                    unit = "dp",
                    onValueChange = {
                        OverlayPreferences.setBreadcrumbOffsetXDp(context, it)
                        previewTick++
                    },
                    onNudge = { delta ->
                        OverlayPreferences.setBreadcrumbOffsetXDp(context, (breadcrumbOffsetXDp + delta).coerceIn(-30f, 160f))
                        previewTick++
                    },
                )
                CutoutSliderRow(
                    label = "Vertical position",
                    value = breadcrumbOffsetYDp,
                    valueRange = -10f..60f,
                    unit = "dp",
                    onValueChange = {
                        OverlayPreferences.setBreadcrumbOffsetYDp(context, it)
                        previewTick++
                    },
                    onNudge = { delta ->
                        OverlayPreferences.setBreadcrumbOffsetYDp(context, (breadcrumbOffsetYDp + delta).coerceIn(-10f, 60f))
                        previewTick++
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            if (isPreviewActive) {
                                BreadcrumbTracker.setPositionPreviewActive(false)
                            } else {
                                previewTick++
                            }
                        },
                    ) {
                        Text(if (isPreviewActive) "Hide preview" else "Preview")
                    }
                    if (breadcrumbOffsetXDp != 0f || breadcrumbOffsetYDp != 0f) {
                        TextButton(
                            onClick = {
                                OverlayPreferences.setBreadcrumbOffsetXDp(context, 0f)
                                OverlayPreferences.setBreadcrumbOffsetYDp(context, 0f)
                                previewTick++
                            },
                        ) {
                            Icon(LarpIcons.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }
                }
            }
        }

        if (breadcrumbsEnabled && !isAccessibilityConnected && !usageAccessGranted) {
            Text(
                text = "Allow usage access to detect which app is currently open.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { ForegroundAppTracker.openUsageAccessSettings(context) }) {
                Icon(LarpIcons.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Grant usage access")
            }
        }

        LarpDivider()

        LarpSwitchRow(
            title = "Right-Side Full Shade Swipe",
            subtitle = "Swipe down from the top-right status bar to open the full Quick Settings shade in one swipe",
            icon = LarpIcons.KeyboardArrowDown,
            checked = rightSwipeFullShade,
            onCheckedChange = { OverlayPreferences.setRightSwipeFullShadeEnabled(context, it) },
        )

        LarpDivider()

        val automationEnabled by OverlayPreferences.automationIntentsEnabledFlow.collectAsState()
        LarpSwitchRow(
            title = "Automation & Tasker Intents",
            subtitle = "Allow Tasker, MacroDroid, or ADB broadcasts to show, update, or dismiss islands",
            icon = LarpIcons.Settings,
            checked = automationEnabled,
            onCheckedChange = { OverlayPreferences.setAutomationIntentsEnabled(context, it) },
        )
        AnimatedVisibility(
            visible = automationEnabled,
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Action: ca.saboor.larpdot.ACTION_SHOW_ISLAND\nExtras: id, title, subtitle, badge, progress, progress_max, accent (#RRGGBB), duration_ms\nDismiss: ca.saboor.larpdot.ACTION_DISMISS_ISLAND (id)\nToggle overlay: ca.saboor.larpdot.ACTION_SET_OVERLAY_ENABLED (enabled)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val sample = ca.saboor.larpdot.service.AutomationBroadcastReceiver.parseShowFields(
                                id = "test_demo",
                                title = "Automation Connected",
                                subtitle = "Triggered via Tasker broadcast API",
                                badge = "OK",
                                progress = 72,
                                progressMax = 100,
                                accentHex = "#4CAF50",
                                accentInt = null,
                                durationMs = 8_000L,
                            )
                            if (sample != null) {
                                ca.saboor.larpdot.service.AutomationIslandController.show(sample)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Test Island")
                    }
                    OutlinedButton(
                        onClick = {
                            val snippet =
                                "Action: ca.saboor.larpdot.ACTION_SHOW_ISLAND\n" +
                                    "Extras: id=demo, title=Hello, subtitle=From Tasker, badge=OK, progress=50, progress_max=100, accent=#4CAF50, duration_ms=10000"
                            copyTextToClipboard(context, "LarpDot Automation Intent", snippet)
                            android.widget.Toast.makeText(context, "Intent template copied", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Copy Spec")
                    }
                }
            }
        }
    }
}

@Composable
private fun CutoutAlignmentCard(
    defaultDiameterDp: Int,
) {
    val context = LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    LaunchedEffect(configuration.screenWidthDp, configuration.screenHeightDp, configuration.orientation) {
        OverlayPreferences.syncCutoutProfileForDisplay(context)
    }
    val config by OverlayPreferences.cutoutConfigFlow.collectAsState()
    val activeProfileKey by OverlayPreferences.activeCutoutProfileKeyFlow.collectAsState()
    val savedProfiles by OverlayPreferences.cutoutProfilesFlow.collectAsState()
    val onConfigChange: (OverlayPreferences.CutoutConfig) -> Unit = { newConfig ->
        OverlayPreferences.setCutoutConfig(context, newConfig)
    }

    LarpCard {
        LarpSwitchRow(
            title = "Manual Alignment",
            subtitle = activeProfileKey.takeIf { it.isNotBlank() }?.let { key ->
                val base = "Display: ${OverlayPreferences.formatDisplayProfileLabel(key)}"
                if (savedProfiles.size > 1) "$base • ${savedProfiles.size} profiles saved" else base
            },
            icon = LarpIcons.Tune,
            checked = config.isManualEnabled,
            onCheckedChange = { onConfigChange(config.copy(isManualEnabled = it)) },
        )

        LarpDivider()

        val isDebugMode by OverlayPreferences.isDebugModeFlow.collectAsState()
        LarpSwitchRow(
            title = "Show Cutout Outline",
            icon = LarpIcons.BugReport,
            checked = isDebugMode,
            onCheckedChange = { OverlayPreferences.setDebugModeEnabled(context, it) },
        )

        AnimatedVisibility(
            visible = config.isManualEnabled,
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CutoutSliderRow(
                    label = "Horizontal Offset",
                    value = config.offsetX,
                    valueRange = -80f..80f,
                    unit = "dp",
                    onValueChange = { onConfigChange(config.copy(offsetX = it)) },
                    onNudge = { delta ->
                        val newX = (config.offsetX + delta).coerceIn(-80f, 80f)
                        onConfigChange(config.copy(offsetX = newX))
                    },
                )

                CutoutSliderRow(
                    label = "Vertical Offset",
                    value = config.offsetY,
                    valueRange = -40f..60f,
                    unit = "dp",
                    onValueChange = { onConfigChange(config.copy(offsetY = it)) },
                    onNudge = { delta ->
                        val newY = (config.offsetY + delta).coerceIn(-40f, 60f)
                        onConfigChange(config.copy(offsetY = newY))
                    },
                )

                val currentDiameter = if (config.customDiameterDp > 0f) config.customDiameterDp else defaultDiameterDp.toFloat()
                CutoutSliderRow(
                    label = "Cutout Diameter",
                    value = currentDiameter,
                    valueRange = 16f..40f,
                    unit = "dp",
                    onValueChange = { onConfigChange(config.copy(customDiameterDp = it)) },
                    onNudge = { delta ->
                        val newDiameter = (currentDiameter + delta).coerceIn(16f, 40f)
                        onConfigChange(config.copy(customDiameterDp = newDiameter))
                    },
                )

                OutlinedButton(
                    onClick = {
                        onConfigChange(
                            OverlayPreferences.CutoutConfig(
                                isManualEnabled = true,
                                offsetX = 0f,
                                offsetY = 0f,
                                customDiameterDp = defaultDiameterDp.toFloat(),
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = LarpIcons.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Reset to Default")
                }
            }
        }
    }
}

@Composable
internal fun CutoutSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    unit: String,
    onValueChange: (Float) -> Unit,
    onNudge: (Int) -> Unit,
) {
    LarpNudgeSliderRow(
        label = label,
        valueLabel = "${value.roundToInt()} $unit",
        value = value,
        valueRange = valueRange,
        onValueChange = onValueChange,
        onDecrease = { onNudge(-1) },
        onIncrease = { onNudge(1) },
        decreaseDescription = "Decrease",
        increaseDescription = "Increase",
    )
}
