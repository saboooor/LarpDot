@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.service.BreadcrumbTracker
import ca.saboor.larpdot.service.DotAccessibilityService
import ca.saboor.larpdot.service.ExpandedIslandListMode
import ca.saboor.larpdot.service.ForegroundAppTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ShizukuBatteryStatus
import ca.saboor.larpdot.service.ShizukuEarbudBattery
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpNudgeSliderRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.components.withFloatingNavigationPadding
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class HomeSubPage {
    NONE,
    APP_BLACKLIST,
}

private val AUTO_COLLAPSE_OPTIONS = listOf(
    0 to "Off",
    5 to "5s",
    10 to "10s",
    15 to "15s",
    30 to "30s",
)

@Composable
fun HomeScreen(
    resetTick: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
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
            HomeSubPage.NONE -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp).withFloatingNavigationPadding(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (hasGithubUpdates) {
                        item(key = "github_updates") { GithubUpdateSettings() }
                    }
                    item(key = "text_size") {
                        val textSizePercent by OverlayPreferences.textSizePercentFlow.collectAsState()
                        SectionHeader(title = "Text Size")
                        LarpCard {
                            CutoutSliderRow(
                                label = "Text scale",
                                value = textSizePercent,
                                valueRange = OverlayPreferences.MIN_TEXT_SIZE_PERCENT..OverlayPreferences.MAX_TEXT_SIZE_PERCENT,
                                unit = "%",
                                onValueChange = { OverlayPreferences.setTextSizePercent(context, it.roundToInt().toFloat()) },
                                onNudge = { OverlayPreferences.setTextSizePercent(context, textSizePercent + it) },
                            )
                            Text(
                                text = "Applies to LarpDot settings and islands",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item(key = "app_blacklist") {
                        AppBlacklistHomeCard(onOpenBlacklist = { activeSubPage = HomeSubPage.APP_BLACKLIST })
                    }
                    item(key = "behavior") {
                        SectionHeader(title = "Behavior")
                        IslandBehaviorCard()
                    }
                    item(key = "additional_features") {
                        SectionHeader(title = "Additional Features")
                        AdditionalFeaturesCard()
                    }
                    item(key = "backup") {
                        SectionHeader(title = "Backup")
                        BackupSettingsCard()
                    }
                }
            }
        }
    }
}

@Composable
private fun AppBlacklistHomeCard(onOpenBlacklist: () -> Unit) {
    val appBlacklistEnabled by OverlayPreferences.appBlacklistEnabledFlow.collectAsState()
    val blacklistedPackages by OverlayPreferences.blacklistedPackagesFlow.collectAsState()
    val blacklistStatus = when {
        !appBlacklistEnabled -> "Off"
        blacklistedPackages.isEmpty() -> "No apps blocked"
        else -> "${blacklistedPackages.size} app${if (blacklistedPackages.size == 1) "" else "s"} blocked"
    }

    LarpCard {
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
private fun IslandBehaviorCard() {
    val context = LocalContext.current
    val minimizedMaxWidth by OverlayPreferences.minimizedMaxWidthPercent.collectAsState()
    val tapToExpand by OverlayPreferences.tapToExpandFlow.collectAsState()
    val hapticsEnabled by OverlayPreferences.hapticsEnabledFlow.collectAsState()
    val expandedAutoCollapseSeconds by OverlayPreferences.expandedAutoCollapseSecondsFlow.collectAsState()
    val animationSpeed by OverlayPreferences.animationSpeedFlow.collectAsState()
    val holdToExpandDurationMs by OverlayPreferences.holdToExpandDurationMsFlow.collectAsState()
    val expandedList by OverlayPreferences.expandedIslandListFlow.collectAsState()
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

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Animation speed", style = MaterialTheme.typography.titleMedium)
            LarpConnectedButtons(
                options = OverlayPreferences.AnimationSpeed.entries.map { option ->
                    LarpButtonOption(
                        label = option.label,
                        checked = animationSpeed == option,
                        onCheckedChange = { OverlayPreferences.setAnimationSpeed(context, option) },
                    )
                },
                scrollable = true,
            )
            Text(
                text = animationSpeed.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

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

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Expanded island list", style = MaterialTheme.typography.titleMedium)
            LarpConnectedButtons(
                options = ExpandedIslandListMode.entries.map { mode ->
                    LarpButtonOption(
                        checked = expandedList == mode,
                        label = mode.label,
                        onCheckedChange = { OverlayPreferences.setExpandedIslandList(context, mode) },
                    )
                },
                scrollable = true,
            )
            Text(
                text = "Show active islands as expanded cards in priority order. Scroll on the lock screen. " +
                    "The always-on display (AOD) shows a read-only list on supported devices.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AnimatedVisibility(
                visible = expandedList != ExpandedIslandListMode.OFF,
                enter = LarpMotion.reveal,
                exit = LarpMotion.conceal,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Anyone can see these cards, including custom widgets. Notifications follow your lock screen privacy settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ExpandedListSettings(expandedList)
                }
            }
        }

        if (!expandedList.alwaysOn) {
            LarpDivider()
            LarpSwitchRow(
                title = "Hide When Screen Is Off",
                icon = LarpIcons.PowerSettingsNew,
                checked = hideWhenScreenOff,
                onCheckedChange = { OverlayPreferences.setHideWhenScreenOffEnabled(context, it) },
            )
        }

        if (!expandedList.lockScreen) {
            LarpDivider()
            LarpSwitchRow(
                title = "Hide on Lock Screen",
                icon = LarpIcons.Lock,
                checked = hideOnLockScreen,
                onCheckedChange = { OverlayPreferences.setHideOnLockScreenEnabled(context, it) },
            )
        }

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
            UsageAccessPrompt()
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
                shapes = ButtonDefaults.shapes(),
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
private fun UsageAccessPrompt() {
    val context = LocalContext.current
    Text(
        text = "Allow usage access to detect which app is currently open.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(shapes = ButtonDefaults.shapes(), onClick = { ForegroundAppTracker.openUsageAccessSettings(context) }) {
        Icon(LarpIcons.Security, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Grant usage access")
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
                        shapes = ButtonDefaults.shapes(),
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
                            shapes = ButtonDefaults.shapes(),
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
            UsageAccessPrompt()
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
                        shapes = ButtonDefaults.shapes(),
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
                        shapes = ButtonDefaults.shapes(),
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
