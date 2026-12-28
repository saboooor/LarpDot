package ca.saboor.larpdot.ui.components

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.notification.NetworkSpeed
import ca.saboor.larpdot.notification.WeakSignalInfo
import ca.saboor.larpdot.service.WorldClockInfo
import ca.saboor.larpdot.service.clockZone
import ca.saboor.larpdot.service.worldClockGlance
import ca.saboor.larpdot.service.networkSpeedGlance
import ca.saboor.larpdot.service.storageGlance
import ca.saboor.larpdot.service.weakSignalGlance
import ca.saboor.larpdot.notification.EarbudBatteryLevels
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.CameraCover
import ca.saboor.larpdot.ui.overlay.CompactMediaWings
import ca.saboor.larpdot.ui.overlay.CompactNotificationActivityContent
import ca.saboor.larpdot.ui.overlay.ExpandedActivityAmbientGlow
import ca.saboor.larpdot.ui.overlay.islandSideActions
import ca.saboor.larpdot.ui.overlay.ExpandedIslandSideActions
import ca.saboor.larpdot.ui.overlay.islandDismissGap
import ca.saboor.larpdot.ui.overlay.islandDismissWidth
import ca.saboor.larpdot.ui.overlay.islandSideSwipe
import ca.saboor.larpdot.ui.overlay.rememberIslandPanelReveal
import ca.saboor.larpdot.ui.overlay.ExpandedNotificationActivityContent
import ca.saboor.larpdot.ui.overlay.expandedActivitySize
import ca.saboor.larpdot.ui.overlay.hasExpandableActions
import ca.saboor.larpdot.ui.overlay.expandedIslandVerticalGestures
import ca.saboor.larpdot.ui.overlay.rememberCompactActivityExtraDp
import ca.saboor.larpdot.ui.overlay.rememberActivityAccentColor
import ca.saboor.larpdot.ui.overlay.rememberCompactActivityStatus
import ca.saboor.larpdot.ui.overlay.rememberFittedCompactWings
import ca.saboor.larpdot.ui.overlay.rememberIslandPull
import ca.saboor.larpdot.ui.overlay.rememberActivityActionsReveal
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.rememberExpandedIslandColor

internal enum class LiveActivityPreviewSample(val label: String) {
    LIVE_UPDATE("Live"),
    NAVIGATION("Nav"),
    BLUETOOTH("BT"),
    CHARGING("Charge"),
    PROGRESS("Download"),
    TIMER("Timer"),
    CALL("Call"),
    DND("DND"),
    SIGNAL("Signal"),
    SPEED("Speed"),
    WORLD_CLOCK("World clock"),
    STORAGE("Storage"),
}

@Composable
internal fun rememberActivityPreviewSample(
    selectedSample: LiveActivityPreviewSample,
    clockZoneId: String = "",
): NotificationActivityInfo {
    val context = LocalContext.current
    val noopPendingIntent = remember(context) {
        PendingIntent.getBroadcast(
            context,
            0,
            Intent("${context.packageName}.PREVIEW_NOOP").setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
    val nowElapsed = remember(selectedSample) { SystemClock.elapsedRealtime() }
    return remember(selectedSample, nowElapsed, noopPendingIntent, clockZoneId) {
        when (selectedSample) {
            LiveActivityPreviewSample.STORAGE -> requireNotNull(storageGlance(
                available = 6_000_000_000L, total = 128_000_000_000L, threshold = 5, open = noopPendingIntent,
            ) { android.text.format.Formatter.formatShortFileSize(context, it) })
            LiveActivityPreviewSample.WORLD_CLOCK -> worldClockGlance(WorldClockInfo(
                java.time.ZonedDateTime.now(), clockZone(clockZoneId) ?: java.time.ZoneId.of("Asia/Tokyo"),
                android.text.format.DateFormat.is24HourFormat(context),
            ))
            LiveActivityPreviewSample.SPEED -> requireNotNull(networkSpeedGlance(
                listOf(1, 3, 2, 6, 5, 8, 4, 3, 1, 4, 3, 7, 6, 8, 5).mapIndexed { index, down ->
                    NetworkSpeed(down * 1_000_000L, (1 + (index * 5) % 8) * 400_000L)
                }, noopPendingIntent,
            ))
            LiveActivityPreviewSample.SIGNAL -> requireNotNull(weakSignalGlance(
                WeakSignalInfo(true, 1, -84, 12, "Internet available"), noopPendingIntent,
            ))
            LiveActivityPreviewSample.LIVE_UPDATE -> NotificationActivityInfo(
                key = "preview_live_update",
                channelId = "preview",
                packageName = "com.ubercab",
                appName = "Uber",
                title = "Driver arriving",
                text = "Silver Camry • 2 min away",
                kind = NotificationActivityKind.LIVE_UPDATE,
                progress = 74,
                progressMax = 100,
                progressIndeterminate = false,
                chronometerBaseElapsedRealtime = null,
                chronometerCountsDown = false,
                postedAtMillis = 1L,
                contentIntent = null,
                actions = listOf(NotificationActivityAction("Message", noopPendingIntent)),
                notificationColor = 0xFF276EF1.toInt(),
                shortCriticalText = "2 min",
            )
            LiveActivityPreviewSample.NAVIGATION -> NotificationActivityInfo(
                key = "preview_nav",
                channelId = "preview",
                packageName = "com.google.android.apps.maps",
                appName = "Maps",
                title = "Turn right on Main St",
                text = "15 min • 4.2 mi • 10:45 AM",
                kind = NotificationActivityKind.NAVIGATION,
                progress = 42,
                progressMax = 100,
                progressIndeterminate = false,
                chronometerBaseElapsedRealtime = null,
                chronometerCountsDown = false,
                postedAtMillis = 1L,
                contentIntent = null,
                actions = listOf(NotificationActivityAction("End trip", noopPendingIntent)),
                notificationColor = 0xFF0F9D58.toInt(),
            )
            LiveActivityPreviewSample.BLUETOOTH -> NotificationActivityInfo(
                key = "preview_bt",
                packageName = "android",
                appName = "System",
                title = "Wireless Earbuds",
                text = "Earbuds • Connected",
                kind = NotificationActivityKind.BLUETOOTH,
                progress = null,
                progressMax = null,
                progressIndeterminate = false,
                chronometerBaseElapsedRealtime = null,
                chronometerCountsDown = false,
                postedAtMillis = 1L,
                contentIntent = null,
                actions = emptyList(),
                bluetoothDeviceType = "Earbuds",
                bluetoothCodec = "LDAC",
                earbudBatteryLevels = EarbudBatteryLevels(left = 84, right = 76, case = 92, caseCharging = true),
            )
            LiveActivityPreviewSample.CHARGING -> NotificationActivityInfo(
                key = "preview_charging",
                packageName = "android",
                appName = "System",
                title = "Fast Charging",
                text = "76% • 27W • 18m left",
                kind = NotificationActivityKind.BATTERY_CHARGING,
                progress = 76,
                progressMax = 100,
                progressIndeterminate = false,
                chronometerBaseElapsedRealtime = null,
                chronometerCountsDown = false,
                postedAtMillis = 1L,
                contentIntent = null,
                actions = emptyList(),
                batteryWatts = 27f,
                batteryTempC = 34f,
                batteryTimeRemainingMs = 18 * 60_000L,
                batteryChargeLimitPercent = 80,
            )
            LiveActivityPreviewSample.PROGRESS -> NotificationActivityInfo(
                key = "preview_progress",
                channelId = "preview",
                packageName = "com.android.providers.downloads",
                appName = "Downloads",
                title = "Downloading update",
                text = "68% • 142 MB of 210 MB",
                kind = NotificationActivityKind.PROGRESS,
                progress = 68,
                progressMax = 100,
                progressIndeterminate = false,
                chronometerBaseElapsedRealtime = null,
                chronometerCountsDown = false,
                postedAtMillis = 1L,
                contentIntent = null,
                actions = emptyList(),
            )
            LiveActivityPreviewSample.TIMER -> NotificationActivityInfo(
                key = "preview_timer",
                channelId = "preview",
                packageName = "com.google.android.deskclock",
                appName = "Clock",
                title = "Pasta Timer",
                text = "Counting down",
                kind = NotificationActivityKind.TIMER,
                progress = null,
                progressMax = null,
                progressIndeterminate = false,
                chronometerBaseElapsedRealtime = nowElapsed + 4 * 60_000L + 32_000L,
                chronometerCountsDown = true,
                postedAtMillis = 1L,
                contentIntent = null,
                actions = listOf(
                    NotificationActivityAction("Pause", noopPendingIntent),
                    NotificationActivityAction("+1:00", noopPendingIntent),
                    NotificationActivityAction("Stop", noopPendingIntent),
                ),
            )
            LiveActivityPreviewSample.CALL -> NotificationActivityInfo(
                key = "preview_call",
                channelId = "preview",
                packageName = "com.google.android.dialer",
                appName = "Phone",
                title = "Alex Rivera",
                text = "Mobile",
                kind = NotificationActivityKind.CALL,
                progress = null,
                progressMax = null,
                progressIndeterminate = false,
                chronometerBaseElapsedRealtime = nowElapsed - 2 * 60_000L - 14_000L,
                chronometerCountsDown = false,
                postedAtMillis = 1L,
                contentIntent = null,
                actions = listOf(
                    NotificationActivityAction("Hang up", noopPendingIntent),
                ),
            )
            LiveActivityPreviewSample.DND -> NotificationActivityInfo(
                key = "preview_dnd",
                packageName = "android",
                appName = "System",
                title = "Do Not Disturb",
                text = "Priority interruptions only",
                kind = NotificationActivityKind.DND,
                progress = null,
                progressMax = null,
                progressIndeterminate = false,
                chronometerBaseElapsedRealtime = null,
                chronometerCountsDown = false,
                postedAtMillis = 1L,
                contentIntent = null,
                actions = emptyList(),
                isDndActive = true,
            )
        }
    }
}

@Composable
internal fun LiveActivitiesPreview(
    cutoutInfo: CutoutInfo,
    selectedSample: LiveActivityPreviewSample,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val sampleActivity = rememberActivityPreviewSample(selectedSample, activitySettings.worldClockZone)
    val cameraCoverStyle by OverlayPreferences.cameraCoverStyleFlow.collectAsState()
    val accentColor = rememberActivityAccentColor(sampleActivity)
    val backgroundColor = rememberExpandedIslandColor(IslandType.NOTIFICATION_ACTIVITY, activity = sampleActivity)
    val chrome = rememberIslandPreviewChromeState(
        cutoutInfo = cutoutInfo,
        outlineAccent = accentColor,
    )
    val cutoutMode = chrome.cutoutMode
    val cutoutDiameterDp = chrome.cutoutDiameterDp
    val cutoutSpan = chrome.cutoutSpan

    val compactStatus = rememberCompactActivityStatus(sampleActivity)
    val targetCompactExtra = rememberCompactActivityExtraDp(
        sampleActivity, compactStatus, cutoutDiameterDp, activitySettings.progressOutline,
    )
    val wing = targetCompactExtra.value / 2f
    // The preview centers its camera even on devices with a corner cutout.
    val previewCenterX = LocalWindowInfo.current.containerSize.width / 2f
    val fittedWings = rememberFittedCompactWings(CompactMediaWings(wing, wing), cutoutSpan.value, previewCenterX)
    val animatedCompactWidth by animateDpAsState(
        targetValue = cutoutSpan + fittedWings.widthDp.dp,
        animationSpec = LarpMotion.resize(),
        label = "activity_preview_compact_width",
    )

    var actionsOpen by remember(sampleActivity.key) { mutableStateOf(false) }
    val reducedMotion = LocalIslandReducedMotion.current
    val verticalPull = rememberIslandPull(sampleActivity.key)
    var actionsHeight by remember(sampleActivity.key) { mutableIntStateOf(0) }
    var showDismiss by remember(sampleActivity.key) { mutableStateOf(false) }
    var sideDrag by remember(sampleActivity.key) { mutableStateOf<Float?>(null) }
    var sideVelocity by remember(sampleActivity.key) { mutableStateOf(0f) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Compact Pill Preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .semantics { contentDescription = "Minimized live activity preview" },
            contentAlignment = Alignment.Center,
        ) {
            MinimizedIslandPreviewSurface(
                cutoutInfo = cutoutInfo,
                cutoutMode = cutoutMode,
                width = animatedCompactWidth,
                height = chrome.compactThickness,
                cornerRadius = chrome.compactCornerRadius,
                outlineColor = chrome.outline,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CompactNotificationActivityContent(
                        activity = sampleActivity,
                        cutoutDiameterDp = cutoutDiameterDp,
                        cutoutSpan = cutoutSpan,
                    )
                    val leadingWidthDp = (animatedCompactWidth - cutoutDiameterDp) / 2f
                    PreviewCameraCutout(
                        diameter = cutoutDiameterDp,
                        mode = cutoutMode,
                        span = cutoutSpan,
                        modifier = if (cutoutMode.attachesToEdge) Modifier.align(Alignment.TopCenter) else {
                            Modifier.align(Alignment.CenterStart).offset(x = leadingWidthDp)
                        },
                        minimized = true,
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val topInset = cutoutDiameterDp + 8.dp
            val cameraTop = if (cutoutMode.attachesToEdge) 0.dp else 6.dp
            val sideWidth = islandDismissWidth(maxWidth)
            val sideSlot = sideWidth + islandDismissGap
            val reveal = rememberIslandPanelReveal(
                showDismiss, sideDrag?.let { -it }, with(density) { sideSlot.toPx() }, -sideVelocity,
            )
            val expandedSize = expandedActivitySize(
                activity = sampleActivity,
                maxWidth = maxWidth,
                maxHeight = 260.dp,
                topInset = topInset,
                cutoutDiameterDp = cutoutDiameterDp,
                spanIconLeftOfCutout = true,
                preview = true,
            )
            val canReveal = sampleActivity.hasExpandableActions(expandedSize.actionsInHeader)
            val showActions = canReveal && actionsOpen
            val revealActions: (() -> Unit)? = if (canReveal && !showActions) {
                { actionsOpen = true }
            } else null
            val actionsPull = verticalPull.distance.takeIf { revealActions != null && it > 0f }
            val inlineReveal = rememberActivityActionsReveal(showActions, actionsPull, actionsHeight, verticalPull.releaseVelocity)
            val animatedCardWidth by animateDpAsState(
                targetValue = expandedSize.width,
                animationSpec = LarpMotion.resize(),
                label = "activity_preview_expanded_width",
            )
            val cardWidth = animatedCardWidth.coerceAtMost(maxWidth)
            val expandedCornerRadiusDp = chrome.expandedCornerRadiusDp(cutoutInfo, density, cardWidth, expandedSize.height)
            val containerShape = previewCardShape(expandedCornerRadiusDp, chrome.squircleEnabled, cutoutMode)
            ExpandedIslandPreviewSurface(
                modifier = Modifier
                    .width(cardWidth)
                    .absoluteOffset(x = -sideSlot * reveal)
                    .semantics { contentDescription = "Expanded live activity preview" },
                shape = containerShape,
                color = backgroundColor.copy(alpha = chrome.backgroundOpacity),
                attachedToEdge = cutoutMode.attachesToEdge,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .islandSideSwipe(
                            identity = sampleActivity.key,
                            onSwipeLeft = if (!showDismiss) ({ showDismiss = true }) else null,
                            onSwipeRight = if (showDismiss) ({ showDismiss = false }) else null,
                            prioritizeOverVerticalScroll = true,
                            onPull = { if (!reducedMotion) sideDrag = it },
                            onRelease = {
                                sideVelocity = it
                                sideDrag = null
                            },
                        )
                        .expandedIslandVerticalGestures(
                            identity = sampleActivity.key,
                            enabled = revealActions != null,
                            onSwipeDown = revealActions,
                            onPull = verticalPull::drag,
                            onRelease = { _, velocity -> verticalPull.release(velocity) },
                        ),
                    contentAlignment = Alignment.TopStart,
                ) {
                    if (activitySettings.ambientGlow) {
                        ExpandedActivityAmbientGlow(
                            accentColor = accentColor,
                            modifier = Modifier.matchParentSize().clip(containerShape),
                        )
                    }
                    CameraCover(
                        style = cameraCoverStyle,
                        centerX = cardWidth / 2f,
                        centerY = cameraTop + cutoutDiameterDp / 2f,
                        diameter = cutoutDiameterDp,
                        modifier = Modifier.matchParentSize().clip(containerShape),
                    )
                    ExpandedNotificationActivityContent(
                        activity = sampleActivity,
                        cardWidth = cardWidth,
                        topContentInset = topInset,
                        modifier = if (sampleActivity.kind == NotificationActivityKind.GLANCE) Modifier.height(expandedSize.height) else Modifier,
                        spanIconLeftOfCutout = true,
                        backgroundShape = containerShape,
                        drawAmbientGlow = false,
                        onRevealActions = revealActions,
                        actionPull = verticalPull,
                        actionsReveal = inlineReveal,
                        actionsInHeader = expandedSize.actionsInHeader,
                        actionsEnabled = expandedSize.actionsInHeader || showActions,
                        onActionsHeightChanged = { actionsHeight = it },
                        onNotificationAction = { actionsOpen = false },
                        preview = true,
                    )
                    PreviewCameraCutout(
                        diameter = cutoutDiameterDp,
                        mode = cutoutMode,
                        span = cutoutSpan,
                        modifier = Modifier.align(Alignment.TopCenter)
                            .offset(y = cameraTop),
                    )
                }
            }
            if (reveal > 0.01f) {
                val visibleWidth = sideWidth * reveal
                val close = { showDismiss = false; actionsOpen = false }
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.TopCenter) {
                    ExpandedIslandSideActions(
                        actions = islandSideActions(
                            sampleActivity.takeIf { it.channelId != null }, close, close, preview = true,
                        ),
                        enabled = showDismiss,
                        modifier = Modifier
                            .absoluteOffset(x = (cardWidth - visibleWidth) / 2f)
                            .width(visibleWidth)
                            .clipToBounds()
                            .graphicsLayer { alpha = reveal }
                            .wrapContentWidth(Alignment.Start, unbounded = true)
                            .width(sideWidth)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}
