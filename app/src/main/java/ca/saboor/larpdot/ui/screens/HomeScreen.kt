package ca.saboor.larpdot.ui.screens

import ca.saboor.larpdot.ui.theme.LarpIcons

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.BreadcrumbTracker
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.ForegroundAppTracker
import ca.saboor.larpdot.service.customIslandDisplayInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.LocalAppTour
import ca.saboor.larpdot.ui.components.appTourTarget
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSubPageTopBar
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.image
import ca.saboor.larpdot.ui.overlay.islandPriorityOrderWithCustom
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class HomeSubPage {
    NONE,
    ISLAND_PRIORITY,
    APP_BLACKLIST,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    cutoutInfo: CutoutInfo,
    isEnabled: Boolean,
    onStartTour: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val density = LocalDensity.current
    val config by OverlayPreferences.cutoutConfigFlow.collectAsState()
    val tapToExpand by OverlayPreferences.tapToExpandFlow.collectAsState()
    val hapticsEnabled by OverlayPreferences.hapticsEnabledFlow.collectAsState()
    val expandedAutoCollapseSeconds by OverlayPreferences.expandedAutoCollapseSecondsFlow.collectAsState()
    val holdToExpandDurationMs by OverlayPreferences.holdToExpandDurationMsFlow.collectAsState()
    val minimizedMaxWidth by OverlayPreferences.minimizedMaxWidthPercent.collectAsState()
    val hideWhenScreenOff by OverlayPreferences.hideWhenScreenOffFlow.collectAsState()
    val hideOnLockScreen by OverlayPreferences.hideOnLockScreenFlow.collectAsState()
    val hideInFullscreen by OverlayPreferences.hideInFullscreenFlow.collectAsState()
    val hideInLandscape by OverlayPreferences.hideInLandscapeFlow.collectAsState()
    val hideInDnd by OverlayPreferences.hideInDndFlow.collectAsState()
    val hideInRelatedApp by OverlayPreferences.hideInRelatedAppFlow.collectAsState()
    val breadcrumbsEnabled by OverlayPreferences.breadcrumbsEnabledFlow.collectAsState()
    val breadcrumbOffsetXDp by OverlayPreferences.breadcrumbOffsetXDpFlow.collectAsState()
    val breadcrumbOffsetYDp by OverlayPreferences.breadcrumbOffsetYDpFlow.collectAsState()
    val rightSwipeFullShade by OverlayPreferences.rightSwipeFullShadeEnabledFlow.collectAsState()
    val wakeOnProximityBlackout by OverlayPreferences.wakeOnProximityBlackoutFlow.collectAsState()
    val shizukuStatus by ca.saboor.larpdot.service.ShizukuEarbudBattery.status.collectAsState()
    val usageAccessGranted by ForegroundAppTracker.hasUsageAccess.collectAsState()
    val isAccessibilityConnected by ca.saboor.larpdot.service.DotAccessibilityService.isServiceConnected.collectAsState()
    val islandPriorityOrder by OverlayPreferences.islandPriorityOrderFlow.collectAsState()
    val customIslandSettings by CustomIslandStore.settings.collectAsState()
    val appBlacklistEnabled by OverlayPreferences.appBlacklistEnabledFlow.collectAsState()
    val blacklistedPackages by OverlayPreferences.blacklistedPackagesFlow.collectAsState()
    var activeSubPage by rememberSaveable { mutableStateOf(HomeSubPage.NONE) }
    val slideTravel = with(density) { 18.dp.roundToPx() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        ForegroundAppTracker.refreshUsageAccess(context)
        ca.saboor.larpdot.service.ShizukuEarbudBattery.refreshStatus()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ForegroundAppTracker.refreshUsageAccess(context)
                ca.saboor.larpdot.service.ShizukuEarbudBattery.refreshStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        OverlayPreferences.isTapToExpandEnabled(context)
        OverlayPreferences.getHoldToExpandDurationMs(context)
        OverlayPreferences.loadIslandAppearance(context)
        OverlayPreferences.isDebugModeEnabled(context)
        OverlayPreferences.isAppBlacklistEnabled(context)
        OverlayPreferences.getBlacklistedPackages(context)
        OverlayPreferences.isHideWhenScreenOffEnabled(context)
        OverlayPreferences.isHideOnLockScreenEnabled(context)
        OverlayPreferences.isHideInFullscreenEnabled(context)
        OverlayPreferences.isHideInLandscapeEnabled(context)
        OverlayPreferences.isHideInDndEnabled(context)
        OverlayPreferences.isHideInRelatedAppEnabled(context)
        OverlayPreferences.isBreadcrumbsEnabled(context)
        OverlayPreferences.getBreadcrumbOffsetXDp(context)
        OverlayPreferences.getBreadcrumbOffsetYDp(context)
        OverlayPreferences.isRightSwipeFullShadeEnabled(context)
        OverlayPreferences.isWakeOnProximityBlackoutEnabled(context)
        OverlayPreferences.getIslandPriorityOrder(context)
        FlashlightController.init(context)
    }

    val hardwareCutout = remember(configuration) { CutoutDetector.detectHardwareCutout(context) }
    val defaultDiameterDp = with(density) { (hardwareCutout.radiusPx * 2f).toDp() }.value.roundToInt()
    val priorityOrder = islandPriorityOrderWithCustom(islandPriorityOrder, customIslandSettings.islands)
    val defaultPriorityOrder = islandPriorityOrderWithCustom(emptyList(), customIslandSettings.islands)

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
                val listState = rememberLazyListState()
                val tourStep = LocalAppTour.current?.step
                LaunchedEffect(tourStep) {
                    if (tourStep == AppTourStep.TAP_TO_EXPAND) listState.scrollToItem(3)
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        LarpCard {
                            HomeSubPageRow(
                                title = "Take a tour",
                                subtitle = "Learn where to tap as you use the app",
                                icon = LarpIcons.TouchApp,
                                onClick = onStartTour,
                            )
                        }
                    }
                    item {
                        SectionHeader(title = "Cutout Alignment")
                        CutoutAlignmentCard(
                            config = config,
                            defaultDiameterDp = defaultDiameterDp,
                            onConfigChange = { newConfig ->
                                OverlayPreferences.setCutoutConfig(context, newConfig)
                            },
                        )
                    }
                    item {
                        val topPriority = priorityOrder.firstOrNull()
                        val topLabel = when (topPriority) {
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
                        SectionHeader(title = "Island Priority")
                        LarpCard {
                            HomeSubPageRow(
                                title = "Island Priority",
                                subtitle = "Top: $topLabel",
                                icon = LarpIcons.Layers,
                                onClick = { activeSubPage = HomeSubPage.ISLAND_PRIORITY },
                            )
                            LarpDivider()
                            val blacklistStatus = when {
                                !appBlacklistEnabled -> "Off"
                                blacklistedPackages.isEmpty() -> "No apps blocked"
                                else -> "${blacklistedPackages.size} app${if (blacklistedPackages.size == 1) "" else "s"} blocked"
                            }
                            HomeSubPageRow(
                                title = "App Blacklist",
                                subtitle = blacklistStatus,
                                icon = LarpIcons.Block,
                                onClick = { activeSubPage = HomeSubPage.APP_BLACKLIST },
                            )
                        }
                    }
                    item {
                        SectionHeader(title = "Behavior")
                        IslandBehaviorCard(
                            minimizedMaxWidth = minimizedMaxWidth,
                            tapToExpand = tapToExpand,
                            hapticsEnabled = hapticsEnabled,
                            expandedAutoCollapseSeconds = expandedAutoCollapseSeconds,
                            holdToExpandDurationMs = holdToExpandDurationMs,
                            hideWhenScreenOff = hideWhenScreenOff,
                            hideOnLockScreen = hideOnLockScreen,
                            hideInFullscreen = hideInFullscreen,
                            hideInLandscape = hideInLandscape,
                            hideInDnd = hideInDnd,
                            hideInRelatedApp = hideInRelatedApp,
                            wakeOnProximityBlackout = wakeOnProximityBlackout,
                            shizukuStatus = shizukuStatus,
                            usageAccessGranted = usageAccessGranted,
                        )
                    }
                    item {
                        SectionHeader(title = "Additional Features")
                        AdditionalFeaturesCard(
                            breadcrumbsEnabled = breadcrumbsEnabled,
                            breadcrumbOffsetXDp = breadcrumbOffsetXDp,
                            breadcrumbOffsetYDp = breadcrumbOffsetYDp,
                            rightSwipeFullShade = rightSwipeFullShade,
                            usageAccessGranted = usageAccessGranted,
                            isAccessibilityConnected = isAccessibilityConnected,
                        )
                    }
                }
            }
        }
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
    Column(modifier = Modifier.fillMaxSize()) {
        LarpSubPageTopBar(
            title = "Island Priority",
            subtitle = "Higher entries take the main island first",
            onBack = onBack,
            trailing = if (order != defaultOrder) {
                {
                    TextButton(onClick = onReset) {
                        Text("Reset")
                    }
                }
            } else null,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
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
                    is IslandPriorityItem.Custom -> customIsland?.left?.icon?.image
                        ?: customIsland?.right?.icon?.image
                        ?: customIsland?.expandedLeft?.icon?.image
                        ?: customIsland?.expandedRight?.icon?.image
                        ?: LarpIcons.Apps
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
                            PriorityCustomAppIcon(
                                packageName = customAppPackage,
                                contentDescription = label,
                                fallbackIcon = itemIcon,
                                highlighted = isTop,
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
private fun PriorityCustomAppIcon(
    packageName: String,
    contentDescription: String,
    fallbackIcon: ImageVector,
    highlighted: Boolean,
) {
    val context = LocalContext.current
    val appIcon by produceState<Bitmap?>(null, context, packageName) {
        value = withContext(Dispatchers.IO) {
            NotificationActivityState.getOrLoadAppIcon(context, packageName)
        }
    }
    val iconBitmap = appIcon?.takeUnless(Bitmap::isRecycled)
    if (iconBitmap != null) {
        val imageBitmap = remember(iconBitmap) { iconBitmap.asImageBitmap() }
        Image(
            bitmap = imageBitmap,
            contentDescription = contentDescription,
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp)),
        )
    } else {
        Icon(
            imageVector = fallbackIcon,
            contentDescription = null,
            tint = if (highlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun IslandBehaviorCard(
    minimizedMaxWidth: Float,
    tapToExpand: Boolean,
    hapticsEnabled: Boolean,
    expandedAutoCollapseSeconds: Int,
    holdToExpandDurationMs: Int,
    hideWhenScreenOff: Boolean,
    hideOnLockScreen: Boolean,
    hideInFullscreen: Boolean,
    hideInLandscape: Boolean,
    hideInDnd: Boolean,
    hideInRelatedApp: Boolean,
    wakeOnProximityBlackout: Boolean,
    shizukuStatus: ca.saboor.larpdot.service.ShizukuBatteryStatus,
    usageAccessGranted: Boolean,
) {
    val context = LocalContext.current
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

        val tour = LocalAppTour.current
        LarpSwitchRow(
            modifier = Modifier.appTourTarget(AppTourStep.TAP_TO_EXPAND),
            title = "Tap to Expand",
            subtitle = "Tap expands island, hold opens app",
            icon = LarpIcons.TouchApp,
            checked = tapToExpand,
            onCheckedChange = {
                OverlayPreferences.setTapToExpandEnabled(context, it)
                tour?.activate(AppTourStep.TAP_TO_EXPAND)
            },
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
            val autoCollapseOptions = listOf(
                0 to "Off",
                5 to "5s",
                10 to "10s",
                15 to "15s",
                30 to "30s",
            )
            LarpConnectedButtons(
                options = autoCollapseOptions.map { (seconds, label) ->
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

        if (wakeOnProximityBlackout && shizukuStatus != ca.saboor.larpdot.service.ShizukuBatteryStatus.READY) {
            Text(
                text = when (shizukuStatus) {
                    ca.saboor.larpdot.service.ShizukuBatteryStatus.NEEDS_PERMISSION ->
                        "Allow LarpDot in Shizuku so it can wake the screen out of proximity blackouts."
                    else ->
                        "Start Shizuku and grant LarpDot access to wake the screen out of proximity blackouts."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = {
                    if (shizukuStatus == ca.saboor.larpdot.service.ShizukuBatteryStatus.NEEDS_PERMISSION) {
                        ca.saboor.larpdot.service.ShizukuEarbudBattery.requestPermission()
                    } else {
                        ca.saboor.larpdot.service.ShizukuEarbudBattery.managerLaunchIntent(context)?.let {
                            runCatching { context.startActivity(it) }
                        }
                    }
                },
            ) {
                Text(
                    if (shizukuStatus == ca.saboor.larpdot.service.ShizukuBatteryStatus.NEEDS_PERMISSION) {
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
private fun AdditionalFeaturesCard(
    breadcrumbsEnabled: Boolean,
    breadcrumbOffsetXDp: Float,
    breadcrumbOffsetYDp: Float,
    rightSwipeFullShade: Boolean,
    usageAccessGranted: Boolean,
    isAccessibilityConnected: Boolean,
) {
    val context = LocalContext.current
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

        var previewTick by remember { mutableStateOf(0) }
        val isPreviewActive by BreadcrumbTracker.positionPreviewActive.collectAsState()
        DisposableEffect(Unit) {
            onDispose { BreadcrumbTracker.setPositionPreviewActive(false) }
        }
        LaunchedEffect(previewTick) {
            if (previewTick > 0) {
                BreadcrumbTracker.setPositionPreviewActive(true)
                kotlinx.coroutines.delay(2_200L)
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
    }
}

@Composable
private fun CutoutAlignmentCard(
    config: OverlayPreferences.CutoutConfig,
    defaultDiameterDp: Int,
    onConfigChange: (OverlayPreferences.CutoutConfig) -> Unit,
) {
    val context = LocalContext.current
    LarpCard {
        LarpSwitchRow(
            title = "Manual Alignment",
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
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "${value.roundToInt()} $unit",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalIconButton(
                onClick = { onNudge(-1) },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(LarpIcons.Remove, contentDescription = "Decrease", modifier = Modifier.size(16.dp))
            }

            val sliderState = remember(valueRange) {
                SliderState(
                    value = value,
                    trackRange = valueRange,
                )
            }
            sliderState.value = value
            Slider(
                state = sliderState,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
            )

            FilledTonalIconButton(
                onClick = { onNudge(1) },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(LarpIcons.Add, contentDescription = "Increase", modifier = Modifier.size(16.dp))
            }
        }
    }
}
