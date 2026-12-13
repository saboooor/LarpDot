@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.service.NotificationAccessService
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ShizukuLiveUpdateStatus
import ca.saboor.larpdot.service.ShizukuLiveUpdateSuppressor
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSliderRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.LiveActivitiesPreview
import ca.saboor.larpdot.ui.components.LiveActivityPreviewSample
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlin.math.roundToInt

private data class ActivityListItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val checked: Boolean,
    val onCheckedChange: (Boolean) -> Unit,
    val autoExpand: AutoAlertMode,
    val onAutoExpandChange: (AutoAlertMode) -> Unit,
    val announceUpdates: Boolean? = null,
    val onAnnounceUpdatesChange: ((Boolean) -> Unit)? = null,
    val permanent: Boolean? = null,
    val onPermanentChange: ((Boolean) -> Unit)? = null,
    val extraContent: (@Composable () -> Unit)? = null,
)

@Composable
fun LiveActivitiesScreen(
    cutoutInfo: CutoutInfo,
    modifier: Modifier = Modifier,
    showBehaviour: Boolean = false,
    onDismissBehaviour: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    var hasBluetoothPermission by remember { mutableStateOf(SystemEventManager.hasBluetoothPermission(context)) }
    var expandedRowId by rememberSaveable { mutableStateOf<String?>(null) }

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasBluetoothPermission = granted || SystemEventManager.hasBluetoothPermission(context)
        if (hasBluetoothPermission) SystemEventManager.syncConnectedBluetoothDevices(context)
    }

    LaunchedEffect(Unit) {
        OverlayPreferences.getNotificationActivitySettings(context)
        hasBluetoothPermission = SystemEventManager.hasBluetoothPermission(context)
        if (ShizukuLiveUpdateSuppressor.isSupportedApi()) {
            ShizukuLiveUpdateSuppressor.initialize(context)
            ShizukuLiveUpdateSuppressor.refreshStatus()
        }
    }

    fun updateSettings(transform: NotificationActivitySettings.() -> NotificationActivitySettings) {
        OverlayPreferences.setNotificationActivitySettings(context, settings.transform())
    }

    val ongoingItems = remember(settings) {
        listOf(
            ActivityListItem(
                id = "live_updates",
                title = "Live Updates",
                subtitle = "Android live activities",
                icon = LarpIcons.NotificationsActive,
                checked = settings.liveUpdates,
                onCheckedChange = { updateSettings { copy(liveUpdates = it) } },
                autoExpand = settings.autoExpandLiveUpdates,
                onAutoExpandChange = { updateSettings { copy(autoExpandLiveUpdates = it) } },
                announceUpdates = settings.announceLiveUpdateChanges,
                onAnnounceUpdatesChange = { announce ->
                    val mode = if (announce) AutoAlertMode.ANNOUNCE else AutoAlertMode.OFF
                    updateSettings { copy(autoExpandLiveUpdatesOnChange = mode) }
                },
            ),
            ActivityListItem(
                id = "progress",
                title = "Progress",
                subtitle = "Downloads & installs",
                icon = LarpIcons.Download,
                checked = settings.progress,
                onCheckedChange = { updateSettings { copy(progress = it) } },
                autoExpand = settings.autoExpandProgress,
                onAutoExpandChange = { updateSettings { copy(autoExpandProgress = it) } },
            ),
            ActivityListItem(
                id = "navigation",
                title = "Navigation",
                subtitle = "Turn-by-turn trips",
                icon = LarpIcons.Navigation,
                checked = settings.navigation,
                onCheckedChange = { updateSettings { copy(navigation = it) } },
                autoExpand = settings.autoExpandNavigation,
                onAutoExpandChange = { updateSettings { copy(autoExpandNavigation = it) } },
            ),
            ActivityListItem(
                id = "calls",
                title = "Calls",
                subtitle = "Active call status",
                icon = LarpIcons.Call,
                checked = settings.calls,
                onCheckedChange = { updateSettings { copy(calls = it) } },
                autoExpand = settings.autoExpandCalls,
                onAutoExpandChange = { updateSettings { copy(autoExpandCalls = it) } },
            ),
            ActivityListItem(
                id = "timers",
                title = "Timers",
                subtitle = "Countdowns & timers",
                icon = LarpIcons.Timer,
                checked = settings.timers,
                onCheckedChange = { updateSettings { copy(timers = it) } },
                autoExpand = settings.autoExpandTimers,
                onAutoExpandChange = { updateSettings { copy(autoExpandTimers = it) } },
            ),
            ActivityListItem(
                id = "screen_recording",
                title = "Screen Recording & Cast",
                subtitle = "Live timer & quick stop",
                icon = LarpIcons.Videocam,
                checked = settings.screenRecording,
                onCheckedChange = { updateSettings { copy(screenRecording = it) } },
                autoExpand = settings.autoExpandScreenRecording,
                onAutoExpandChange = { updateSettings { copy(autoExpandScreenRecording = it) } },
            ),
            ActivityListItem(
                id = "messages",
                title = "Messages (Quick Reply)",
                subtitle = "Inline reply & smart replies",
                icon = LarpIcons.ChatBubble,
                checked = settings.messages,
                onCheckedChange = { updateSettings { copy(messages = it) } },
                autoExpand = settings.autoExpandMessages,
                onAutoExpandChange = { updateSettings { copy(autoExpandMessages = it) } },
            ),
        )
    }

    val shortTermItems = remember(settings) {
        listOf(
            ActivityListItem(
                id = "charging",
                title = "Charging",
                subtitle = "Watts & time left",
                icon = LarpIcons.BatteryChargingFull,
                checked = settings.batteryCharging,
                onCheckedChange = { updateSettings { copy(batteryCharging = it) } },
                autoExpand = settings.autoExpandCharging,
                onAutoExpandChange = { updateSettings { copy(autoExpandCharging = it) } },
                permanent = settings.permanentCharging,
                onPermanentChange = { updateSettings { copy(permanentCharging = it) } },
            ),
            ActivityListItem(
                id = "low_battery",
                title = "Low Battery",
                subtitle = "At ${settings.lowBatteryThresholdPercent}%",
                icon = LarpIcons.BatteryAlert,
                checked = settings.batteryLow,
                onCheckedChange = { updateSettings { copy(batteryLow = it) } },
                autoExpand = settings.autoExpandLowBattery,
                onAutoExpandChange = { updateSettings { copy(autoExpandLowBattery = it) } },
                permanent = settings.permanentLowBattery,
                onPermanentChange = { updateSettings { copy(permanentLowBattery = it) } },
                extraContent = {
                    LarpSliderRow(
                        title = "Low battery alert threshold",
                        valueLabel = "${settings.lowBatteryThresholdPercent}%",
                        value = settings.lowBatteryThresholdPercent.toFloat(),
                        valueRange = 10f..30f,
                        steps = 3,
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(10, 30)
                            updateSettings { copy(lowBatteryThresholdPercent = snapped) }
                        },
                    )
                },
            ),
            ActivityListItem(
                id = "charge_limit",
                title = "Charge Limit",
                subtitle = "At ${settings.chargeLimitPercent}%",
                icon = LarpIcons.BatterySaver,
                checked = settings.chargeLimitAlert,
                onCheckedChange = { updateSettings { copy(chargeLimitAlert = it) } },
                autoExpand = settings.autoExpandChargeLimit,
                onAutoExpandChange = { updateSettings { copy(autoExpandChargeLimit = it) } },
                extraContent = {
                    LarpSliderRow(
                        title = "Charge limit target",
                        valueLabel = "${settings.chargeLimitPercent}%",
                        value = settings.chargeLimitPercent.toFloat(),
                        valueRange = 70f..100f,
                        steps = 5,
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(70, 100)
                            updateSettings { copy(chargeLimitPercent = snapped) }
                        },
                    )
                },
            ),
            ActivityListItem(
                id = "sound_mode",
                title = "Sound Mode",
                subtitle = "Ring, vibrate, silent",
                icon = LarpIcons.VolumeUp,
                checked = settings.soundMode,
                onCheckedChange = { updateSettings { copy(soundMode = it) } },
                autoExpand = settings.autoExpandSoundMode,
                onAutoExpandChange = { updateSettings { copy(autoExpandSoundMode = it) } },
                permanent = settings.permanentSoundMode,
                onPermanentChange = { updateSettings { copy(permanentSoundMode = it) } },
            ),
            ActivityListItem(
                id = "dnd",
                title = "Do Not Disturb",
                subtitle = "Silence state",
                icon = LarpIcons.DoNotDisturbOn,
                checked = settings.dnd,
                onCheckedChange = { updateSettings { copy(dnd = it) } },
                autoExpand = settings.autoExpandDnd,
                onAutoExpandChange = { updateSettings { copy(autoExpandDnd = it) } },
                permanent = settings.permanentDnd,
                onPermanentChange = { updateSettings { copy(permanentDnd = it) } },
            ),
            ActivityListItem(
                id = "bluetooth",
                title = "Bluetooth",
                subtitle = "Watch & earbuds",
                icon = LarpIcons.Bluetooth,
                checked = settings.bluetooth,
                onCheckedChange = { updateSettings { copy(bluetooth = it) } },
                autoExpand = settings.autoExpandBluetooth,
                onAutoExpandChange = { updateSettings { copy(autoExpandBluetooth = it) } },
                permanent = settings.permanentBluetooth,
                onPermanentChange = { updateSettings { copy(permanentBluetooth = it) } },
            ),
            ActivityListItem(
                id = "audio_output",
                title = "Audio Output",
                subtitle = "Playback device",
                icon = LarpIcons.Headphones,
                checked = settings.audioOutput,
                onCheckedChange = { updateSettings { copy(audioOutput = it) } },
                autoExpand = settings.autoExpandAudioOutput,
                onAutoExpandChange = { updateSettings { copy(autoExpandAudioOutput = it) } },
                permanent = settings.permanentAudioOutput,
                onPermanentChange = { updateSettings { copy(permanentAudioOutput = it) } },
            ),
            ActivityListItem(
                id = "system_status",
                title = "System & Hardware",
                subtitle = "VPN, Hotspot, Airplane, USB, Display, Thermal",
                icon = LarpIcons.Security,
                checked = settings.systemStatus,
                onCheckedChange = { updateSettings { copy(systemStatus = it) } },
                autoExpand = settings.autoExpandSystemStatus,
                onAutoExpandChange = { updateSettings { copy(autoExpandSystemStatus = it) } },
                permanent = settings.permanentSystemStatus,
                onPermanentChange = { updateSettings { copy(permanentSystemStatus = it) } },
            ),
        )
    }

    var previewSample by rememberSaveable { mutableStateOf(LiveActivityPreviewSample.LIVE_UPDATE) }
    IslandPreviewSettingsList(
        modifier = modifier,
        preview = { LiveActivitiesPreview(cutoutInfo = cutoutInfo, selectedSample = previewSample) },
        previewControls = {
            LarpConnectedButtons(
                options = LiveActivityPreviewSample.entries.map { sample ->
                    LarpButtonOption(
                        checked = sample == previewSample,
                        label = sample.label,
                        onCheckedChange = { previewSample = sample },
                    )
                },
                maxButtonsPerRow = 4,
            )
        },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            SectionHeader(title = "Appearance")
            LarpCard {
                val backgroundColor by OverlayPreferences.activityExpandedBackgroundColorFlow.collectAsState()
                ExpandedBackgroundColorSettings(
                    setting = backgroundColor,
                    onChange = { OverlayPreferences.setActivityExpandedBackgroundColor(context, it) },
                    sourceLabel = "App Color",
                )
                LarpDivider()
                LarpSwitchRow(
                    title = "Radial Progress",
                    subtitle = "Ring around progress",
                    icon = LarpIcons.DonutLarge,
                    checked = settings.progressOutline,
                    onCheckedChange = {
                        OverlayPreferences.setNotificationActivitySettings(context, settings.copy(progressOutline = it))
                    },
                )
                LarpDivider()
                LarpSwitchRow(
                    title = "App Icon Color",
                    subtitle = "Use app color on icons",
                    icon = LarpIcons.Palette,
                    checked = settings.useAppColorForIcons,
                    onCheckedChange = {
                        OverlayPreferences.setNotificationActivitySettings(
                            context,
                            settings.copy(useAppColorForIcons = it),
                        )
                    },
                )
                LarpDivider()
                LarpSwitchRow(
                    title = "Ambient Accent Glow",
                    subtitle = "Tint expanded activity islands with a soft accent glow",
                    icon = LarpIcons.WbSunny,
                    checked = settings.ambientGlow,
                    onCheckedChange = {
                        OverlayPreferences.setNotificationActivitySettings(
                            context,
                            settings.copy(ambientGlow = it),
                        )
                    },
                )
                LarpDivider()
                Text("Buttons", style = MaterialTheme.typography.titleMedium)
                PlaybackButtonStyleSettings(
                    style = settings.buttonStyle,
                    forPlayback = false,
                ) { updatedStyle ->
                    OverlayPreferences.setNotificationActivitySettings(
                        context,
                        settings.copy(buttonStyle = updatedStyle),
                    )
                }
            }
        }
    }
    if (showBehaviour) {
        IslandBehaviourDialog("Live Activities behaviour", onDismiss = onDismissBehaviour) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    SectionHeader(title = "Live Activities")
                    LarpCard {
                        ActivityList(
                            items = ongoingItems,
                            expandedRowId = expandedRowId,
                            alwaysShowSecondaryInfoIds = settings.alwaysShowSecondaryInfoIds,
                            collapseRightWingIds = settings.collapseRightWingIds,
                            onAlwaysShowSecondaryInfoChange = { id, enabled ->
                                updateSettings { withAlwaysShowSecondaryInfo(id, enabled) }
                            },
                            onCollapseRightWingChange = { id, enabled ->
                                updateSettings { withCollapseRightWing(id, enabled) }
                            },
                            onToggleExpandRow = { id -> expandedRowId = id.takeUnless { expandedRowId == id } },
                        )
                        if (ShizukuLiveUpdateSuppressor.isSupportedApi()) {
                            LarpDivider()
                            ShizukuLiveUpdateSuppressionSection(settings = settings, onUpdateSettings = ::updateSettings)
                        }
                    }
                }

                if (settings.bluetooth && !hasBluetoothPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    item {
                        LarpCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = LarpIcons.Bluetooth,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Nearby Devices permission",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = "Needed for Bluetooth connections and battery levels.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            FilledTonalButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = { bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(LarpIcons.Bluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Allow Nearby Devices")
                            }
                        }
                    }
                }

                item {
                    SectionHeader(title = "Status Alerts")
                    LarpCard {
                        ActivityList(
                            items = shortTermItems,
                            expandedRowId = expandedRowId,
                            alwaysShowSecondaryInfoIds = settings.alwaysShowSecondaryInfoIds,
                            collapseRightWingIds = settings.collapseRightWingIds,
                            onAlwaysShowSecondaryInfoChange = { id, enabled ->
                                OverlayPreferences.setNotificationActivitySettings(
                                    context,
                                    settings.withAlwaysShowSecondaryInfo(id, enabled),
                                )
                            },
                            onCollapseRightWingChange = { id, enabled ->
                                OverlayPreferences.setNotificationActivitySettings(
                                    context,
                                    settings.withCollapseRightWing(id, enabled),
                                )
                            },
                            onToggleExpandRow = { id ->
                                expandedRowId = if (expandedRowId == id) null else id
                            },
                        )
                    }
                }

                item {
                    MutedActivitiesCard()
                }

            }
        }
    }
}

@Composable
private fun ActivityList(
    items: List<ActivityListItem>,
    expandedRowId: String?,
    alwaysShowSecondaryInfoIds: Set<String>,
    collapseRightWingIds: Set<String>,
    onAlwaysShowSecondaryInfoChange: (String, Boolean) -> Unit,
    onCollapseRightWingChange: (String, Boolean) -> Unit,
    onToggleExpandRow: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            ActivityListRow(
                item = item,
                expanded = expandedRowId == item.id,
                alwaysShowSecondaryInfo = item.id in alwaysShowSecondaryInfoIds,
                collapseRightWing = item.id in collapseRightWingIds,
                onAlwaysShowSecondaryInfoChange = { enabled ->
                    onAlwaysShowSecondaryInfoChange(item.id, enabled)
                },
                onCollapseRightWingChange = { enabled ->
                    onCollapseRightWingChange(item.id, enabled)
                },
                onToggleExpanded = { onToggleExpandRow(item.id) },
            )
        }
    }
}

@Composable
private fun ActivityListRow(
    item: ActivityListItem,
    expanded: Boolean,
    alwaysShowSecondaryInfo: Boolean,
    collapseRightWing: Boolean,
    onAlwaysShowSecondaryInfoChange: (Boolean) -> Unit,
    onCollapseRightWingChange: (Boolean) -> Unit,
    onToggleExpanded: () -> Unit,
) {
    val containerColor = if (item.checked) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val dynamicSubtitle = remember(
        item.subtitle,
        item.checked,
        item.permanent,
        item.autoExpand,
        item.announceUpdates,
        alwaysShowSecondaryInfo,
        collapseRightWing,
    ) {
        if (!item.checked) {
            item.subtitle
        } else {
            buildList {
                add(item.subtitle)
                if (item.permanent == true) add("Pinned")
                when (item.autoExpand) {
                    AutoAlertMode.EXPAND -> add("Auto-expand")
                    AutoAlertMode.ANNOUNCE -> add("Announce")
                    AutoAlertMode.OFF -> Unit
                }
                if (item.announceUpdates == true) add("Announce on updates")
                if (alwaysShowSecondaryInfo) add("Secondary info")
                if (collapseRightWing) add("Collapse right wing")
            }.joinToString(" · ")
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = if (item.checked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = dynamicSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (item.permanent != null && item.onPermanentChange != null) {
                        ActivityQuickIconToggle(
                            icon = LarpIcons.PushPin,
                            checked = item.permanent,
                            enabled = item.checked,
                            contentDescription = "Keep ${item.title} pinned",
                            onCheckedChange = item.onPermanentChange,
                        )
                    }
                    if (item.announceUpdates != null && item.onAnnounceUpdatesChange != null) {
                        val announce = item.announceUpdates
                        ActivityQuickIconToggle(
                            icon = LarpIcons.NotificationsActive,
                            checked = announce,
                            enabled = item.checked,
                            contentDescription = "${item.title} announcements on updates",
                            stateLabel = if (announce) "On" else "Off",
                            onClick = { item.onAnnounceUpdatesChange.invoke(!announce) },
                        )
                    }
                    ActivityQuickIconToggle(
                        icon = if (item.autoExpand == AutoAlertMode.ANNOUNCE) {
                            LarpIcons.NotificationsActive
                        } else {
                            LarpIcons.OpenInFull
                        },
                        checked = item.autoExpand != AutoAlertMode.OFF,
                        enabled = item.checked,
                        contentDescription = "${item.title} alert mode: ${item.autoExpand.label}",
                        stateLabel = item.autoExpand.label,
                        onClick = { item.onAutoExpandChange(item.autoExpand.next()) },
                    )
                    Spacer(Modifier.width(2.dp))
                    Switch(
                        checked = item.checked,
                        onCheckedChange = item.onCheckedChange,
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = LarpMotion.reveal,
                exit = LarpMotion.conceal,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LarpDivider()
                    AutoAlertModeSelectorRow(
                        title = "When started",
                        subtitle = "Briefly expand or announce in the pill when this activity starts",
                        mode = item.autoExpand,
                        enabled = item.checked,
                        onModeChange = item.onAutoExpandChange,
                    )
                    if (item.announceUpdates != null && item.onAnnounceUpdatesChange != null) {
                        LarpSwitchRow(
                            title = "Announce on updates",
                            subtitle = "Briefly show changes in the compact island",
                            checked = item.announceUpdates,
                            enabled = item.checked,
                            onCheckedChange = item.onAnnounceUpdatesChange,
                        )
                    }
                    if (item.permanent != null && item.onPermanentChange != null) {
                        LarpSwitchRow(
                            title = "Keep pinned",
                            subtitle = "Stay in the island instead of auto-dismissing",
                            icon = LarpIcons.PushPin,
                            checked = item.permanent,
                            enabled = item.checked,
                            onCheckedChange = item.onPermanentChange,
                        )
                    }
                    SecondaryBubbleBehaviorSwitches(
                        alwaysShowSecondaryInfo = alwaysShowSecondaryInfo,
                        collapseRightWing = collapseRightWing,
                        secondaryInfoSubtitle = "Keep right-side info visible when in a secondary dot",
                        onAlwaysShowSecondaryInfoChange = onAlwaysShowSecondaryInfoChange,
                        onCollapseRightWingChange = onCollapseRightWingChange,
                        enabled = item.checked,
                    )
                    if (item.extraContent != null) {
                        LarpDivider()
                        item.extraContent.invoke()
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuLiveUpdateSuppressionSection(
    settings: NotificationActivitySettings,
    onUpdateSettings: (NotificationActivitySettings.() -> NotificationActivitySettings) -> Unit,
) {
    val context = LocalContext.current
    val shizukuLiveUpdateStatus by ShizukuLiveUpdateSuppressor.status.collectAsState()
    val shizukuSuppressedCount by ShizukuLiveUpdateSuppressor.suppressedCount.collectAsState()
    val shizukuLastError by ShizukuLiveUpdateSuppressor.lastError.collectAsState()
    val needsShizuku = settings.hideStatusBarLiveUpdates &&
        shizukuLiveUpdateStatus != ShizukuLiveUpdateStatus.READY

    LarpSwitchRow(
        title = "Hide Status Bar Live Updates",
        subtitle = when {
            !settings.hideStatusBarLiveUpdates ->
                "Temporarily revoke Android Live Updates via Shizuku while active"
            shizukuLiveUpdateStatus == ShizukuLiveUpdateStatus.READY && !shizukuLastError.isNullOrBlank() ->
                "Shizuku error: $shizukuLastError"
            shizukuLiveUpdateStatus == ShizukuLiveUpdateStatus.READY && shizukuSuppressedCount > 0 ->
                "Suppressing $shizukuSuppressedCount active Live Update app${if (shizukuSuppressedCount == 1) "" else "s"}"
            shizukuLiveUpdateStatus == ShizukuLiveUpdateStatus.READY ->
                "Revokes promotion on live update and restores it when dismissed"
            shizukuLiveUpdateStatus == ShizukuLiveUpdateStatus.NEEDS_PERMISSION ->
                "Allow LarpDot in Shizuku to manage Live Updates"
            shizukuLiveUpdateStatus == ShizukuLiveUpdateStatus.PERMISSION_DENIED ->
                "Shizuku permission denied — enable LarpDot in Shizuku"
            else -> "Start Shizuku to manage Android Live Updates"
        },
        icon = LarpIcons.Block,
        checked = settings.hideStatusBarLiveUpdates,
        onCheckedChange = { enabled ->
            onUpdateSettings { copy(hideStatusBarLiveUpdates = enabled) }
            if (!enabled) {
                ShizukuLiveUpdateSuppressor.restoreAll(context)
            } else if (shizukuLiveUpdateStatus == ShizukuLiveUpdateStatus.NEEDS_PERMISSION) {
                ShizukuLiveUpdateSuppressor.requestPermission()
            } else if (shizukuLiveUpdateStatus == ShizukuLiveUpdateStatus.READY) {
                NotificationAccessService.reconcileLiveUpdates()
            }
        },
    )
    AnimatedVisibility(
        visible = settings.hideStatusBarLiveUpdates,
        enter = LarpMotion.reveal,
        exit = LarpMotion.conceal,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LarpSwitchRow(
                title = "Silence Notification",
                subtitle = "Set the notification channel to silent until the live update ends so its status bar icon stays hidden without collapsing it",
                icon = LarpIcons.VolumeOff,
                checked = settings.minimizeStatusBarLiveUpdates,
                onCheckedChange = { minimize ->
                    onUpdateSettings { copy(minimizeStatusBarLiveUpdates = minimize) }
                    if (!minimize) {
                        ShizukuLiveUpdateSuppressor.restoreMinimizedChannels(context)
                    } else if (shizukuLiveUpdateStatus == ShizukuLiveUpdateStatus.READY) {
                        NotificationAccessService.reconcileLiveUpdates()
                    }
                },
            )
            AnimatedVisibility(
                visible = settings.minimizeStatusBarLiveUpdates,
                enter = LarpMotion.reveal,
                exit = LarpMotion.conceal,
            ) {
                LarpSwitchRow(
                    title = "Only When Unlocked",
                    subtitle = "Restore while locked so it still shows on the lock screen while hiding the status bar icon",
                    icon = LarpIcons.Lock,
                    checked = settings.minimizeStatusBarLiveUpdatesOnlyWhenUnlocked,
                    onCheckedChange = { onlyWhenUnlocked ->
                        onUpdateSettings { copy(minimizeStatusBarLiveUpdatesOnlyWhenUnlocked = onlyWhenUnlocked) }
                        if (shizukuLiveUpdateStatus == ShizukuLiveUpdateStatus.READY) {
                            NotificationAccessService.reconcileLiveUpdates()
                        }
                    },
                )
            }
        }
    }
    if (needsShizuku) {
        ShizukuLiveUpdateActionButton(status = shizukuLiveUpdateStatus)
    }
}

@Composable
private fun MutedActivitiesCard() {
    val context = LocalContext.current
    val mutedChannels by ca.saboor.larpdot.service.ActivityMuteStore.mutedChannelsFlow.collectAsState()
    val snoozedKeys by ca.saboor.larpdot.service.ActivityMuteStore.activeSnoozedKeysFlow.collectAsState()
    if (mutedChannels.isEmpty() && snoozedKeys.isEmpty()) return

    SectionHeader(title = "Muted & Snoozed")
    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (snoozedKeys.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${snoozedKeys.size} snoozed ${if (snoozedKeys.size == 1) "activity" else "activities"}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Temporarily hidden from the island",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    androidx.compose.material3.TextButton(
                        onClick = { ca.saboor.larpdot.service.ActivityMuteStore.clearAllSnoozes() },
                    ) {
                        Text("Restore")
                    }
                }
            }
            if (snoozedKeys.isNotEmpty() && mutedChannels.isNotEmpty()) {
                LarpDivider()
            }
            mutedChannels.sorted().forEach { entry ->
                val parsed = ca.saboor.larpdot.service.ActivityMuteStore.parseChannelKey(entry)
                val appLabel = parsed?.first?.let { pkg ->
                    runCatching {
                        val info = context.packageManager.getApplicationInfo(pkg, 0)
                        context.packageManager.getApplicationLabel(info).toString()
                    }.getOrNull() ?: pkg
                } ?: entry
                val channelLabel = parsed?.second ?: ""
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = LarpIcons.VolumeOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = appLabel,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (channelLabel.isNotBlank()) {
                            Text(
                                text = "Channel: $channelLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    androidx.compose.material3.TextButton(
                        onClick = { ca.saboor.larpdot.service.ActivityMuteStore.unmuteChannel(context, entry) },
                    ) {
                        Text("Unmute")
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityQuickIconToggle(
    icon: ImageVector,
    checked: Boolean,
    enabled: Boolean,
    contentDescription: String,
    stateLabel: String = if (checked) "On" else "Off",
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val active = checked && enabled
    Surface(
        onClick = { onClick?.invoke() ?: onCheckedChange?.invoke(!checked) },
        enabled = enabled,
        shape = CircleShape,
        color = if (active) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
        },
        contentColor = if (active) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier
            .size(32.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .semantics {
                this.contentDescription = contentDescription
                this.stateDescription = stateLabel
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
