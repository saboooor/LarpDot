@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ca.saboor.larpdot.R
import ca.saboor.larpdot.service.BreadcrumbTracker
import ca.saboor.larpdot.service.DotAccessibilityService
import ca.saboor.larpdot.service.ExpandedIslandListMode
import ca.saboor.larpdot.service.ForegroundAppTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.components.withFloatingNavigationPadding
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlinx.coroutines.delay

@Composable
internal fun MiscScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        ForegroundAppTracker.refreshUsageAccess(context)
    }

    var priorityOpen by rememberSaveable { mutableStateOf(false) }
    val state = rememberSaveableStateHolder()
    val travel = with(LocalDensity.current) { 20.dp.roundToPx() }
    AnimatedContent(
        targetState = priorityOpen,
        modifier = modifier.fillMaxSize().clipToBounds(),
        transitionSpec = { LarpMotion.horizontalSlideTransition(if (targetState) 1 else -1, travel) },
        label = "misc_page",
    ) { showPriority ->
        if (showPriority) {
            IslandPriorityScreen(active = priorityOpen, expandedList = true, onBack = { priorityOpen = false })
        } else {
            state.SaveableStateProvider("settings") { MiscSettings(onPriority = { priorityOpen = true }) }
        }
    }
}

@Composable
private fun MiscSettings(onPriority: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp).withFloatingNavigationPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "expanded_island_list") {
            SectionHeader(title = "Expanded Island List")
            ExpandedIslandListCard(onPriority)
        }
        item(key = "additional_features") {
            SectionHeader(title = "Additional Features")
            AdditionalFeaturesCard()
        }
    }
}

@Composable
private fun ExpandedIslandListCard(onPriority: () -> Unit) {
    val context = LocalContext.current
    val expandedList by OverlayPreferences.expandedIslandListFlow.collectAsState()
    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    LarpListItem(
                        title = "List priority",
                        subtitle = "Reorder cards on the lock screen and AOD",
                        subtitleMaxLines = 2,
                        icon = LarpIcons.Layers,
                        onClick = onPriority,
                        trailing = { Icon(LarpIcons.ArrowForwardIos, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    )
                    ExpandedListSettings(expandedList)
                }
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
                            Text(stringResource(R.string.action_reset))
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
            title = stringResource(R.string.automation_intents_title),
            subtitle = stringResource(R.string.automation_intents_subtitle),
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
