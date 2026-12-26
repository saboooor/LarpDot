@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.overlay

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.media.DominantColorExtractor
import ca.saboor.larpdot.R
import ca.saboor.larpdot.notification.ActivityProgressStyleData
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.notification.reuseUnchangedNotificationBitmap
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.CustomIslandNotifications
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ScreenStateTracker
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.service.CustomNotification
import ca.saboor.larpdot.service.isVisibleOnLockScreen
import ca.saboor.larpdot.ui.components.RollingCounterText
import ca.saboor.larpdot.ui.components.RollingText
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlinx.coroutines.delay

private val LEADING_BATTERY_PERCENT_REGEX = Regex("""^\d+%(?:\s+remaining|\s+reached)?\s*•\s*""", RegexOption.IGNORE_CASE)
private val PURE_PERCENT_REGEX = Regex("""^\d+%$""")

private val earbudTitleMinWidth = 56.dp

private fun expandedActivityGaugeDiameter(spanIconLeftOfCutout: Boolean): Dp =
    if (spanIconLeftOfCutout) 44.dp else 42.dp

private fun earbudCardChrome(spanIconLeftOfCutout: Boolean): Dp =
    if (spanIconLeftOfCutout) 116.dp else 90.dp

private fun shouldStackEarbudGauges(cardWidth: Dp, spanIconLeftOfCutout: Boolean): Boolean {
    val diameter = expandedActivityGaugeDiameter(spanIconLeftOfCutout)
    return cardWidth < earbudCardChrome(spanIconLeftOfCutout) +
        expandedEarbudPairSize(diameter, stacked = false).width + earbudTitleMinWidth
}

internal fun activitySubtitle(
    activity: NotificationActivityInfo,
    callAudioStatus: String? = null,
): String {
    if (activity.kind == NotificationActivityKind.BLUETOOTH) {
        val isDisconnected = activity.text?.contains("Disconnected", ignoreCase = true) == true
        if (isDisconnected) return "Disconnected"
        val parts = buildList {
            val levels = activity.earbudBatteryLevels
            levels?.case?.let { casePct ->
                add(if (levels.caseCharging) "Case $casePct% ⚡" else "Case $casePct%")
            }
            if (levels != null && (levels.leftCharging || levels.rightCharging)) {
                add(
                    when {
                        levels.leftCharging && levels.rightCharging -> "Charging"
                        levels.leftCharging -> "Left charging"
                        else -> "Right charging"
                    },
                )
            }
            activity.bluetoothCodec?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            val deviceType = activity.bluetoothDeviceType
                ?.takeIf {
                    it.isNotBlank() &&
                        !it.equals("Bluetooth", ignoreCase = true) &&
                        !it.equals("Earbuds", ignoreCase = true) &&
                        !it.equals("Audio", ignoreCase = true)
                }
            if (deviceType != null) add(deviceType)
        }
        return parts.joinToString(" • ")
    }
    val raw = activity.text?.takeIf { it.isNotBlank() } ?: activity.appName
    if (activity.kind == NotificationActivityKind.LIVE_UPDATE) {
        return NotificationActivityState.appendDistinctSubText(raw, activity.title, activity.shortCriticalText) ?: raw
    }
    if (activity.kind == NotificationActivityKind.CALL && !callAudioStatus.isNullOrBlank()) {
        return if (raw.contains(callAudioStatus, ignoreCase = true)) raw else "$raw • $callAudioStatus"
    }
    if (batteryPercentOf(activity) != null) {
        val stripped = raw.replace(LEADING_BATTERY_PERCENT_REGEX, "").trim()
        if (PURE_PERCENT_REGEX.matches(stripped)) return ""
        return stripped
    }
    return raw
}

private val NAV_DISTANCE_REGEX = Regex("""\b(\d+(?:\.\d+)?)\s*(mi|miles?|km|ft|yd)\b""", RegexOption.IGNORE_CASE)
private val NAV_CLOCK_TIME_REGEX = Regex("""\b(\d{1,2}:\d{2}\s*(?:AM|PM))\b""", RegexOption.IGNORE_CASE)

internal fun extractNavigationSecondaryDetail(
    title: String?,
    text: String?,
    primaryEta: String?,
): String? {
    val combined = listOfNotNull(title, text).joinToString(" ")
    if (combined.isBlank()) return null
    val normalizedPrimary = primaryEta?.trim()?.lowercase().orEmpty()
    val distance = NAV_DISTANCE_REGEX.find(combined)?.let { match ->
        val num = match.groupValues[1]
        val unit = match.groupValues[2].lowercase().let { if (it.startsWith("mile")) "mi" else it }
        "$num $unit"
    }?.takeIf { it.lowercase() != normalizedPrimary && it.replace(" ", "").lowercase() != normalizedPrimary }
    val clockTime = NAV_CLOCK_TIME_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()
        ?.takeIf { it.lowercase() != normalizedPrimary }
    return listOfNotNull(distance, clockTime).joinToString(" • ").takeIf { it.isNotEmpty() }
}

internal fun formatCallAudioStatus(isMuted: Boolean, routeLabel: String?): String? {
    val parts = buildList {
        if (isMuted) add("Muted")
        routeLabel?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
    }
    return parts.joinToString(" • ").takeIf { it.isNotEmpty() }
}

private fun readCurrentCallAudioStatus(context: Context): String? {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
    val isMuted = runCatching { am.isMicrophoneMute }.getOrDefault(false)
    val route = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (am.communicationDevice?.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                -> "Bluetooth"
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                -> "Headset"
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
                else -> null
            }
        } else {
            @Suppress("DEPRECATION")
            when {
                am.isSpeakerphoneOn -> "Speaker"
                am.isBluetoothScoOn -> "Bluetooth"
                else -> "Earpiece"
            }
        }
    }.getOrNull()
    return formatCallAudioStatus(isMuted = isMuted, routeLabel = route)
}

@Composable
private fun rememberCallAudioStatus(enabled: Boolean): String? {
    val context = LocalContext.current
    val ambientTime = LocalAmbientTime.current
    if (ambientTime != null) return remember(enabled, ambientTime) { if (enabled) readCurrentCallAudioStatus(context) else null }
    var status by remember(enabled) { mutableStateOf(if (enabled) readCurrentCallAudioStatus(context) else null) }
    LaunchedEffect(enabled) {
        if (!enabled) {
            status = null
            return@LaunchedEffect
        }
        while (true) {
            status = readCurrentCallAudioStatus(context)
            delay(1_000L)
        }
    }
    return status
}

internal fun activityButtonContentColor(containerColor: Color): Color =
    if (containerColor.luminance() > 0.42f) Color(0xFF141416) else Color.White

@Composable
internal fun activityTextStyle(title: Boolean): TextStyle {
    return MaterialTheme.typography.bodyMedium.copy(
        fontWeight = if (title) FontWeight.SemiBold else FontWeight.Normal,
        fontSize = if (title) 20.sp else 12.sp,
        lineHeight = if (title) 25.sp else 17.sp,
    )
}

internal fun shouldSpanActivityIconLeftOfCutout(
    isLandscape: Boolean,
    topInsetDp: Float,
    cutoutCenterXDp: Float,
    cutoutDiameterDp: Float,
): Boolean {
    if (isLandscape || topInsetDp <= 0f) return false
    val cutoutLeftOnScreen = cutoutCenterXDp - (cutoutDiameterDp / 2f)
    return cutoutLeftOnScreen >= 88f
}

internal fun inlineNavigationAction(activity: NotificationActivityInfo): NotificationActivityAction? {
    if (activity.kind != NotificationActivityKind.NAVIGATION || activity.actions.isEmpty()) return null
    return activity.actions.firstOrNull { action ->
        val t = action.title
        t.contains("end", ignoreCase = true) ||
            t.contains("exit", ignoreCase = true) ||
            t.contains("stop", ignoreCase = true)
    } ?: activity.actions.first()
}

internal data class ExpandedActivitySize(val width: Dp, val height: Dp, val actionsInHeader: Boolean = false)

internal fun NotificationActivityInfo.hasExpandableActions(actionsInHeader: Boolean): Boolean =
    (!actionsInHeader && actions.isNotEmpty()) || replyAction != null

private val actionButtonGap = 8.dp
private val actionButtonHorizontalPadding = 12.dp
private val actionButtonVerticalPadding = 6.dp
private fun headerGap(spanIcon: Boolean) = if (spanIcon) 14.dp else 10.dp

// Keep the whole group together. A partial fit leaves all buttons in the swipe-down row.
private fun Density.fittingHeaderActions(
    actions: List<NotificationActivityAction>,
    availableWidth: Dp,
    gap: Dp,
    measurer: TextMeasurer,
    style: TextStyle,
): DpSize? {
    if (actions.isEmpty() || availableWidth <= gap) return null
    var width = gap.roundToPx()
    var height = 48.dp.roundToPx()
    for ((index, action) in actions.withIndex()) {
        val label = measurer.measure(action.title, style, softWrap = false)
        if (label.lineCount > 1) return null
        if (index > 0) width += actionButtonGap.roundToPx()
        width += maxOf(ButtonDefaults.MinWidth.roundToPx(), label.size.width + 2 * actionButtonHorizontalPadding.roundToPx())
        if (width > availableWidth.roundToPx()) return null
        height = maxOf(height, label.size.height + 2 * actionButtonVerticalPadding.roundToPx())
    }
    return DpSize(width.toDp(), height.toDp())
}

private data class ExpandedActivityLayoutModel(
    val subtitle: String,
    val isNavigation: Boolean,
    val radialProgress: Pair<Int, Color>?,
    val hasRadialGauge: Boolean,
    val navigationEta: String?,
    val navigationSecondary: String?,
    val navigationMetrics: NavigationTripMetrics,
    val showNavigationStrip: Boolean,
    val hasNavRightContent: Boolean,
    val isSoundMode: Boolean,
    val isBatteryDashboard: Boolean,
    val isBluetoothPanel: Boolean,
    val hasBluetoothPods: Boolean,
    val isCallPanel: Boolean,
    val isTimerHero: Boolean,
    val isScreenRecordingPanel: Boolean,
    val isDndPanel: Boolean,
    val isSystemStatusPanel: Boolean,
    val showProgressBar: Boolean,
    val showIndeterminateProgress: Boolean,
    val segmentedProgress: ActivityProgressStyleData?,
    val hasFooter: Boolean,
) {
    val bottomPadding: Dp get() = if (isNavigation) 16.dp else 20.dp
}

private fun buildExpandedActivityLayoutModel(
    activity: NotificationActivityInfo,
    progressOutlineEnabled: Boolean,
    primaryColor: Color,
    callAudioStatus: String?,
    compactHeader: Boolean,
    ambient: Boolean,
): ExpandedActivityLayoutModel {
    val isNavigation = activity.kind == NotificationActivityKind.NAVIGATION
    val isSoundMode = !ambient && activity.kind == NotificationActivityKind.SOUND_MODE
    val isBatteryDashboard = (
        activity.kind == NotificationActivityKind.BATTERY_CHARGING ||
            activity.kind == NotificationActivityKind.BATTERY_LOW
        ) && activity.progressFraction != null
    val isBluetooth = activity.kind == NotificationActivityKind.BLUETOOTH
    val hasBluetoothPods = isBluetooth && activity.earbudBatteryLevels?.let {
        it.left != null || it.right != null || it.case != null
    } == true
    val isBluetoothPanel = isBluetooth && (hasBluetoothPods || !ambient ||
        !activity.bluetoothCodec.isNullOrBlank() || !activity.bluetoothDeviceType.isNullOrBlank())
    val isCallPanel = activity.kind == NotificationActivityKind.CALL
    val isTimerHero = activity.kind == NotificationActivityKind.TIMER && activity.chronometerBaseElapsedRealtime != null
    val isScreenRecordingPanel = activity.kind == NotificationActivityKind.SCREEN_RECORDING
    val isDndPanel = !ambient && activity.kind == NotificationActivityKind.DND
    val isSystemStatusPanel = activity.kind == NotificationActivityKind.SYSTEM_STATUS
    val segmentedProgress = activity.progressStyle?.takeIf {
        it.max > 0 && (it.segments.size > 1 || it.points.isNotEmpty())
    }
    val radialProgress = if (segmentedProgress != null || hasBluetoothPods || compactHeader) null
    else activityRadialProgress(activity, progressOutlineEnabled, primaryColor)
    val hasRadialGauge = radialProgress != null
    val navigationEta = if (isNavigation) compactStatusFallback(activity).takeIf { it.isNotBlank() } else null
    val navigationSecondary = if (isNavigation) {
        extractNavigationSecondaryDetail(activity.title, activity.text, navigationEta)
    } else null
    val navigationMetrics = if (isNavigation) {
        parseNavigationTripMetrics(activity.title, activity.text, navigationEta)
    } else NavigationTripMetrics(null, null, null)
    val showNavigationStrip = isNavigation && navigationMetrics.hasAny
    val showProgressBar = !isNavigation && !isBatteryDashboard && segmentedProgress == null &&
        activity.progressFraction != null && !hasRadialGauge
    val showIndeterminateProgress = !isNavigation && !isBatteryDashboard && segmentedProgress == null &&
        !showProgressBar && activity.progressIndeterminate && !hasRadialGauge
    val hasFooter = showProgressBar || showIndeterminateProgress || segmentedProgress != null ||
        isSoundMode || isBatteryDashboard || isBluetoothPanel || (isCallPanel && !ambient) || isScreenRecordingPanel ||
        showNavigationStrip || isDndPanel || isSystemStatusPanel
    return ExpandedActivityLayoutModel(
        subtitle = activitySubtitle(activity, callAudioStatus),
        isNavigation = isNavigation,
        radialProgress = radialProgress,
        hasRadialGauge = hasRadialGauge,
        navigationEta = navigationEta,
        navigationSecondary = navigationSecondary,
        navigationMetrics = navigationMetrics,
        showNavigationStrip = showNavigationStrip,
        hasNavRightContent = !showNavigationStrip && (navigationEta != null || navigationSecondary != null),
        isSoundMode = isSoundMode,
        isBatteryDashboard = isBatteryDashboard,
        isBluetoothPanel = isBluetoothPanel,
        hasBluetoothPods = hasBluetoothPods,
        isCallPanel = isCallPanel,
        isTimerHero = isTimerHero,
        isScreenRecordingPanel = isScreenRecordingPanel,
        isDndPanel = isDndPanel,
        isSystemStatusPanel = isSystemStatusPanel,
        showProgressBar = showProgressBar,
        showIndeterminateProgress = showIndeterminateProgress,
        segmentedProgress = segmentedProgress,
        hasFooter = hasFooter,
    )
}

@Composable
internal fun rememberActivityNotification(activity: NotificationActivityInfo?): CustomNotification? {
    if (activity == null || activity.isSystemActivity) return null
    val activeNotifications by CustomIslandNotifications.active.collectAsState()
    val locked by ScreenStateTracker.isDeviceLocked.collectAsState()
    val policy by ScreenStateTracker.lockScreenNotificationPolicy.collectAsState()
    return activeNotifications[activity.key]?.takeIf { !locked || it.isVisibleOnLockScreen(policy) }
}

internal data class ExpandedActivityArtwork(val bitmap: Bitmap, val isThumbnail: Boolean) {
    fun height(contentWidth: Dp): Dp {
        if (isThumbnail) return 64.dp
        return (contentWidth * (bitmap.height.toFloat() / bitmap.width)).coerceIn(64.dp, 160.dp)
    }
}

internal fun loadExpandedActivityArtwork(
    context: Context,
    notification: CustomNotification,
    includeLargeIcon: Boolean,
): ExpandedActivityArtwork? {
    val artwork = notification.artwork ?: return null
    artwork.copy(largeIcon = null).load(context)?.let {
        return ExpandedActivityArtwork(it, isThumbnail = false)
    }
    if (!includeLargeIcon || notification.customContentView != null) return null
    return artwork.copy(picture = null, pictureIcon = null, attachmentUri = null).load(context)
        ?.let { ExpandedActivityArtwork(it, isThumbnail = true) }
}

@Composable
internal fun rememberActivityArtwork(
    notification: CustomNotification?,
    includeLargeIcon: Boolean,
): ExpandedActivityArtwork? {
    if (notification?.artwork == null) return null
    val context = LocalContext.current
    val hasCustomContent = notification.customContentView != null
    return key(context, notification.key) {
        val image by produceState<ExpandedActivityArtwork?>(null, notification.artwork, includeLargeIcon, hasCustomContent) {
            val previous = value
            value = withContext(Dispatchers.IO) {
                val updated = runCatching { loadExpandedActivityArtwork(context, notification, includeLargeIcon) }.getOrNull()
                val bitmap = reuseUnchangedNotificationBitmap(previous?.bitmap, updated?.bitmap)
                if (updated != null && bitmap != null) updated.copy(bitmap = bitmap) else null
            }
        }
        image
    }
}

@Composable
private fun rememberMeasuredRemoteViewHeightDp(
    remoteViews: RemoteViews?,
    contentWidthDp: Dp,
): Dp {
    if (remoteViews == null || contentWidthDp <= 0.dp) return 0.dp
    val context = LocalContext.current
    val density = LocalDensity.current
    val widthPx = with(density) { contentWidthDp.roundToPx().coerceAtLeast(1) }
    return remember(remoteViews, widthPx, context) {
        val measuredPx = runCatching {
            val themed = darkNotificationViewContext(context)
            val container = FrameLayout(themed)
            val inflated = remoteViews.apply(themed, container) ?: return@runCatching 0
            val lp = inflated.layoutParams
            val heightSpec = if (lp != null && lp.height > 0) {
                View.MeasureSpec.makeMeasureSpec(lp.height, View.MeasureSpec.EXACTLY)
            } else {
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            }
            inflated.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                heightSpec,
            )
            inflated.measuredHeight
        }.getOrDefault(0)
        if (measuredPx > 0) with(density) { measuredPx.toDp() }.coerceIn(40.dp, 260.dp)
        else 112.dp
    }
}

/** Measure the same text styles and wrapping limits used by the activity card. */
@Composable
internal fun expandedActivitySize(
    activity: NotificationActivityInfo?,
    maxWidth: Dp,
    maxHeight: Dp,
    topInset: Dp,
    cutoutDiameterDp: Dp = 26.dp,
    spanIconLeftOfCutout: Boolean = false,
    artwork: ExpandedActivityArtwork? = null,
    compactHeader: Boolean = false,
    preview: Boolean = false,
    fillWidth: Boolean = false,
    ambient: Boolean = LocalAmbientTime.current != null,
): ExpandedActivitySize {
    if (activity == null) return ExpandedActivitySize(maxWidth, 80.dp)
    if (activity.kind == NotificationActivityKind.GLANCE) {
        val height = when {
            activity.providerHeightDp > 0 && android.os.Build.VERSION.SDK_INT >= 30 -> activity.providerHeightDp.dp + topInset.coerceAtLeast(22.dp) + 12.dp
            activity.key == ca.saboor.larpdot.service.IslandGlances.CALENDAR && !activity.calendarDescription.isNullOrBlank() -> {
                val density = LocalDensity.current
                val measure = rememberTextMeasurer()
                val body = MaterialTheme.typography.bodyLarge
                val width = (minOf(maxWidth, 336.dp) - 36.dp).coerceAtLeast(1.dp)
                val description = measure.measure(activity.calendarDescription, body,
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = with(density) { width.roundToPx() }))
                188.dp + with(density) { description.size.height.toDp() }
            }
            else -> 188.dp
        }
        return ExpandedActivitySize(if (fillWidth) maxWidth else minOf(maxWidth, 336.dp), minOf(maxHeight, height))
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val primaryColor = MaterialTheme.colorScheme.primary
    val titleStyle = activityTextStyle(true)
    val subtitleStyle = activityTextStyle(false)
    val actionStyle = MaterialTheme.typography.labelLarge
    val callAudioStatus = rememberCallAudioStatus(!preview && activity.kind == NotificationActivityKind.CALL)
    val notification = rememberActivityNotification(activity.takeUnless { preview || ambient })
    val appCustomContentView = notification?.customContentView
    val horizontalPadding = if (spanIconLeftOfCutout) 38.dp else 44.dp
    val contentWidth = if (fillWidth) maxWidth else maxOf(280.dp, maxWidth * 0.85f).coerceAtMost(maxWidth)
    val customContentWidth = (contentWidth - horizontalPadding).coerceAtLeast(120.dp)
    val customContentHeight = rememberMeasuredRemoteViewHeightDp(appCustomContentView, customContentWidth)
    return remember(
        activity, maxWidth, maxHeight, topInset, cutoutDiameterDp, spanIconLeftOfCutout,
        activitySettings.progressOutline, primaryColor, titleStyle, subtitleStyle, actionStyle,
        density, measurer, callAudioStatus, customContentHeight, artwork, compactHeader, fillWidth, ambient,
    ) {
        val model = buildExpandedActivityLayoutModel(
            activity, activitySettings.progressOutline, primaryColor, callAudioStatus, compactHeader, ambient,
        )
        val etaStyle = subtitleStyle.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
        val navSecondaryStyle = subtitleStyle.copy(fontSize = 11.sp, lineHeight = 14.sp)
        val hasEarbudLevels = activity.pairedEarbudBatteryLevels != null && !model.hasBluetoothPods
        val stackEarbudGauges = hasEarbudLevels && shouldStackEarbudGauges(maxWidth, spanIconLeftOfCutout)
        val gaugeDiameter = expandedActivityGaugeDiameter(spanIconLeftOfCutout)
        val earbudLevelsSize = if (hasEarbudLevels) expandedEarbudPairSize(gaugeDiameter, stackEarbudGauges) else DpSize.Zero
        val hasHeroChronometer = (model.isCallPanel || model.isTimerHero || model.isScreenRecordingPanel) &&
            activity.chronometerBaseElapsedRealtime != null
        val heroChronoWidth = if (hasHeroChronometer) 84.dp * density.fontScale.coerceAtLeast(1f) else 0.dp
        with(density) {
            val titleNatural = measurer.measure(activity.title, titleStyle, softWrap = false).size.width.toDp()
            val subtitleNatural = if (model.subtitle.isNotEmpty()) {
                measurer.measure(model.subtitle, subtitleStyle, softWrap = false).size.width.toDp()
            } else 0.dp
            val etaWidth = if (model.hasNavRightContent) {
                model.navigationEta?.let {
                    measurer.measure(it, etaStyle, softWrap = false).size.width.toDp()
                } ?: 0.dp
            } else 0.dp
            val navSecondaryWidth = if (model.hasNavRightContent) {
                model.navigationSecondary?.let {
                    measurer.measure(it, navSecondaryStyle, softWrap = false).size.width.toDp()
                } ?: 0.dp
            } else 0.dp
            val navRightWidth = maxOf(etaWidth, navSecondaryWidth)
            val etaHeight = if (model.hasNavRightContent) {
                model.navigationEta?.let {
                    measurer.measure(it, etaStyle, maxLines = 1).size.height.toDp()
                } ?: 0.dp
            } else 0.dp
            val navSecondaryHeight = if (model.hasNavRightContent) {
                model.navigationSecondary?.let {
                    measurer.measure(it, navSecondaryStyle, maxLines = 1).size.height.toDp()
                } ?: 0.dp
            } else 0.dp
            val navTextHeight = etaHeight + navSecondaryHeight +
                (if (etaHeight > 0.dp && navSecondaryHeight > 0.dp) 2.dp else 0.dp)
            val navRightHeight = navTextHeight +
                (if (spanIconLeftOfCutout && model.hasNavRightContent) 16.dp else 0.dp)
            val horizontalChrome = when {
                hasEarbudLevels -> earbudCardChrome(spanIconLeftOfCutout) + earbudLevelsSize.width
                spanIconLeftOfCutout && model.hasRadialGauge -> 160.dp
                spanIconLeftOfCutout && hasHeroChronometer -> 118.dp + heroChronoWidth
                spanIconLeftOfCutout && navRightWidth > 0.dp -> 116.dp + navRightWidth
                spanIconLeftOfCutout -> 100.dp
                model.hasRadialGauge -> 142.dp
                hasHeroChronometer -> 92.dp + heroChronoWidth
                navRightWidth > 0.dp -> 92.dp + navRightWidth
                else -> 78.dp
            }
            val minCardWidth = if (spanIconLeftOfCutout) {
                maxOf(184.dp, 152.dp + cutoutDiameterDp)
            } else {
                160.dp
            }
            val rightSlotHeight = maxOf(navRightHeight, earbudLevelsSize.height)
            val textNaturalWidth = maxOf(titleNatural, subtitleNatural, if (hasEarbudLevels) earbudTitleMinWidth else 0.dp)
            val richPanelMinWidth = when {
                model.showNavigationStrip -> 304.dp
                model.isCallPanel -> 300.dp
                model.isScreenRecordingPanel -> 296.dp
                model.isBluetoothPanel -> 292.dp
                model.isBatteryDashboard -> 288.dp
                model.isSoundMode || model.isDndPanel || model.isSystemStatusPanel || customContentHeight > 0.dp || artwork?.isThumbnail == false -> 280.dp
                else -> 0.dp
            }
            val naturalWidth = textNaturalWidth + horizontalChrome
            val headerActions = if (ambient) null else fittingHeaderActions(
                activity.actions, maxWidth - naturalWidth, headerGap(spanIconLeftOfCutout), measurer, actionStyle,
            )
            val reserved = headerActions?.width ?: 0.dp
            val width = if (fillWidth) maxWidth else maxOf(minCardWidth, richPanelMinWidth, naturalWidth + reserved)
                .coerceAtMost(maxWidth)
            val textWidthPx = (width - horizontalChrome - reserved).coerceAtLeast(1.dp).roundToPx()
            val titleMaxLines = if (model.isNavigation) 3 else 2
            val titleHeight = measurer.measure(
                activity.title,
                titleStyle,
                maxLines = titleMaxLines,
                constraints = Constraints(maxWidth = textWidthPx),
            ).size.height.toDp()
            val subtitleHeight = if (model.subtitle.isNotEmpty()) {
                measurer.measure(
                    model.subtitle,
                    subtitleStyle,
                    maxLines = 8,
                    constraints = Constraints(maxWidth = textWidthPx),
                ).size.height.toDp()
            } else 0.dp
            val textHeight = maxOf(titleHeight + subtitleHeight, headerActions?.height ?: 0.dp)
            val soundModeSectionHeight = if (model.isSoundMode) 54.dp else 0.dp
            val batteryPillsCount = if (model.isBatteryDashboard) buildBatteryStatPills(activity).size else 0
            val batteryDashboardHeight = if (model.isBatteryDashboard) {
                12.dp + 14.dp + (if (batteryPillsCount > 0) 38.dp else 0.dp)
            } else 0.dp
            val bluetoothPanelHeight = if (model.isBluetoothPanel) {
                12.dp + (if (model.hasBluetoothPods) 86.dp else 0.dp) + 36.dp
            } else 0.dp
            val callControlsHeight = if (model.isCallPanel && !ambient) 48.dp else 0.dp
            val screenRecordingHeight = if (model.isScreenRecordingPanel) 50.dp else 0.dp
            val navStripHeight = if (model.showNavigationStrip) 66.dp else 0.dp
            val dndSectionHeight = if (model.isDndPanel) 52.dp else 0.dp
            val systemStatusHeight = if (model.isSystemStatusPanel) {
                val isThermal = activity.key == "system_status_thermal"
                12.dp + (if (isThermal) 16.dp else 0.dp) + 34.dp
            } else 0.dp
            val bottomPadding = model.bottomPadding
            val hasFooter = model.hasFooter || artwork != null || customContentHeight > 0.dp
            val headerBlockHeight = if (spanIconLeftOfCutout) {
                maxOf(
                    if (hasFooter) 0.dp else 64.dp,
                    rightSlotHeight,
                    topInset + maxOf(if (model.isCallPanel) 50.dp else 44.dp, textHeight) +
                        (if (hasFooter) 0.dp else bottomPadding),
                ) + (if (hasFooter) bottomPadding else 0.dp)
            } else {
                (if (topInset > 0.dp) topInset else 16.dp) + maxOf(
                    if (model.hasRadialGauge) 44.dp else 24.dp,
                    rightSlotHeight,
                    textHeight,
                ) + bottomPadding
            }
            val customContentSectionHeight = if (customContentHeight > 0.dp) 12.dp + customContentHeight else 0.dp
            val height = headerBlockHeight +
                (if (model.showProgressBar || model.showIndeterminateProgress) 28.dp else 0.dp) +
                (if (model.segmentedProgress != null) 24.dp else 0.dp) +
                batteryDashboardHeight +
                bluetoothPanelHeight +
                callControlsHeight +
                screenRecordingHeight +
                navStripHeight +
                dndSectionHeight +
                systemStatusHeight +
                customContentSectionHeight +
                (artwork?.let { 12.dp + it.height(width - horizontalPadding) } ?: 0.dp) +
                soundModeSectionHeight
            ExpandedActivitySize(width, height.coerceAtMost(maxHeight), actionsInHeader = headerActions != null)
        }
    }
}

internal fun openExpandedActivity(
    context: Context, activity: NotificationActivityInfo, launchOptions: ActivityOptions? = null,
): Boolean {
    when (activity.kind) {
        NotificationActivityKind.AUDIO_OUTPUT, NotificationActivityKind.BLUETOOTH ->
            AudioOutputTracker.openOutputSwitcher(context, launchOptions = launchOptions)
        NotificationActivityKind.DND -> SystemEventManager.openDoNotDisturbSettings(context, launchOptions)
        NotificationActivityKind.SYSTEM_STATUS -> SystemEventManager.openSystemStatusSettings(context, activity.key, launchOptions)
        NotificationActivityKind.SOUND_MODE -> SystemEventManager.openSoundSettings(context, launchOptions)
        NotificationActivityKind.BATTERY_CHARGING, NotificationActivityKind.BATTERY_LOW -> {
            if (!activity.isSystemActivity) return NotificationActivityState.open(context, activity, launchOptions)
            return runCatching {
                context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), launchOptions?.toBundle())
            }.isSuccess
        }
        else -> return NotificationActivityState.open(context, activity, launchOptions)
    }
    return true
}

@Composable
internal fun ExpandedNotificationActivityContent(
    activity: NotificationActivityInfo,
    cardWidth: Dp,
    modifier: Modifier = Modifier,
    onCollapse: () -> Unit = {},
    launchOptions: () -> ActivityOptions? = { null },
    onAppLaunched: ((String?) -> Unit)? = null,
    topContentInset: Dp = 0.dp,
    spanIconLeftOfCutout: Boolean = false,
    iconAnchor: IslandElementAnchor? = null,
    progressAnchor: IslandElementAnchor? = null,
    backgroundShape: Shape = RectangleShape,
    drawAmbientGlow: Boolean = true,
    artwork: ExpandedActivityArtwork? = null,
    compactHeader: Boolean = false,
    onRevealActions: (() -> Unit)? = null,
    actionPull: IslandPull? = null,
    actionsReveal: Float = 0f,
    actionsEnabled: Boolean = false,
    actionsInHeader: Boolean = false,
    onActionsHeightChanged: (Int) -> Unit = {},
    onRequestKeyboardFocus: (Boolean) -> Unit = {},
    onNotificationAction: (NotificationActivityAction) -> Unit = {},
    onShowIslandControls: (() -> Unit)? = null,
    preview: Boolean = false,
    providerLive: Boolean = false,
    onCardClick: (() -> Unit)? = null,
    ambientNotification: CustomNotification? = null,
) {
    val context = LocalContext.current
    if (activity.kind == NotificationActivityKind.GLANCE) {
        GlancePanel(activity, topContentInset, modifier, providerLive, preview)
        return
    }
    val openApp = {
        val launched = openExpandedActivity(context, activity, launchOptions())
        if (launched && onAppLaunched != null) {
            onAppLaunched(activity.packageName)
        } else {
            onCollapse()
        }
    }

    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val accentColor by animateIslandColor(
        targetColor = rememberActivityAccentColor(activity),
        label = "expanded_activity_accent",
    )
    val buttonVisuals = resolveActionButtonVisuals(
        style = activitySettings.buttonStyle,
        materialYouPrimary = MaterialTheme.colorScheme.primary,
        appColor = accentColor,
    )
    val callAudioStatus = rememberCallAudioStatus(!preview && activity.kind == NotificationActivityKind.CALL)
    val ambient = LocalAmbientTime.current != null
    val showControls = listControlsVisible
    val notification = if (ambient) ambientNotification else rememberActivityNotification(activity.takeUnless { preview })
    val appCustomContentView = notification?.customContentView
    val model = buildExpandedActivityLayoutModel(
        activity, activitySettings.progressOutline, accentColor, callAudioStatus, compactHeader, !showControls,
    )
    val hasFooterWithCustomContent = model.hasFooter || appCustomContentView != null || artwork != null
    val startPadding = if (spanIconLeftOfCutout) 18.dp else 22.dp
    val hasTrailingContent = model.hasRadialGauge || model.hasNavRightContent || activity.pairedEarbudBatteryLevels != null
    val endPadding = if (spanIconLeftOfCutout) (if (hasTrailingContent) 18.dp else 20.dp) else 22.dp
    val bottomPadding = model.bottomPadding
    val columnTopPadding = when {
        spanIconLeftOfCutout -> 0.dp
        topContentInset > 0.dp -> topContentInset
        else -> 16.dp
    }
    val columnBottomPadding = if (spanIconLeftOfCutout && !hasFooterWithCustomContent) 0.dp else bottomPadding

    val scrollState = rememberScrollState()
    val currentRevealActions by rememberUpdatedState(onRevealActions)
    val thresholdPx = with(LocalDensity.current) { expandedIslandSwipeThreshold.toPx() }
    // Once scrolling reaches the top, track the remaining pull without stealing normal scrolls.
    val revealAtScrollEdge = remember(activity.key, actionPull, thresholdPx) {
        object : NestedScrollConnection {
            private var distance = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || distance <= 0f || available.y >= 0f) return Offset.Zero
                val consumed = maxOf(available.y, -distance)
                distance += consumed
                actionPull?.drag(distance)
                return Offset(0f, consumed)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f || currentRevealActions == null) {
                    return Offset.Zero
                }
                distance += available.y
                actionPull?.drag(distance)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (distance <= 0f) return Velocity.Zero
                val commit = distance >= thresholdPx
                distance = 0f
                actionPull?.release(available.y)
                if (commit) currentRevealActions?.invoke()
                return Velocity(0f, available.y)
            }
        }
    }
    Box(modifier = if (preview || ambient) modifier.fillMaxWidth() else modifier.fillMaxSize()) {
        if (drawAmbientGlow && activitySettings.ambientGlow) {
            ExpandedActivityAmbientGlow(
                accentColor = accentColor,
                modifier = Modifier.matchParentSize().clip(backgroundShape).listDecorationMotion(),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (preview || ambient) Modifier else Modifier
                        .then(if (onCardClick != null) Modifier.fillMaxSize() else Modifier)
                        .nestedScroll(revealAtScrollEdge)
                        .verticalScroll(scrollState, enabled = scrollState.maxValue > 0)
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onCardClick ?: openApp,
                            onLongClickLabel = stringResource(R.string.island_show_controls),
                            onLongClick = onShowIslandControls,
                        ),
                )
                .semantics {
                    if (onRevealActions != null) {
                        customActions = listOf(CustomAccessibilityAction("Show actions") {
                            onRevealActions()
                            true
                        })
                    }
                }
                .padding(start = startPadding, end = endPadding, top = columnTopPadding, bottom = columnBottomPadding),
        ) {
            ExpandedActivityHeaderRow(
                activity = activity,
                model = model.copy(hasFooter = hasFooterWithCustomContent),
                primaryColor = accentColor,
                topContentInset = topContentInset,
                bottomPadding = bottomPadding,
                spanIconLeftOfCutout = spanIconLeftOfCutout,
                stackEarbudGauges = activity.pairedEarbudBatteryLevels != null && !model.hasBluetoothPods &&
                    shouldStackEarbudGauges(cardWidth, spanIconLeftOfCutout),
                iconAnchor = iconAnchor,
                progressAnchor = progressAnchor,
                headerActions = if (actionsInHeader && showControls) {
                    { modifier -> ActivityActionButtons(activity, actionsEnabled, onNotificationAction, modifier) }
                } else null,
            )

            model.segmentedProgress?.let { progressStyle ->
                Spacer(Modifier.height(14.dp))
                SegmentedActivityProgressBar(
                    style = progressStyle,
                    fallbackAccent = accentColor,
                    modifier = Modifier.fillMaxWidth().height(10.dp).fitFingerprintProgress().islandSpread(),
                )
            } ?: if (model.showProgressBar || model.showIndeterminateProgress) {
                Spacer(Modifier.height(14.dp))
                ExpandedExpressiveProgressSection(
                    progressFraction = activity.progressFraction,
                    indeterminate = model.showIndeterminateProgress,
                    accentColor = accentColor,
                )
            } else Unit

            if (model.isBatteryDashboard) {
                Spacer(Modifier.height(12.dp))
                ExpandedBatteryDashboard(
                    activity = activity,
                    accentColor = accentColor,
                )
            }

            if (model.isBluetoothPanel) {
                val outputOnly = !model.hasBluetoothPods && activity.bluetoothCodec.isNullOrBlank() &&
                    activity.bluetoothDeviceType.isNullOrBlank()
                Spacer((if (outputOnly) Modifier.listControlGap() else Modifier).height(12.dp))
                ExpandedBluetoothPodsSection(
                    activity = activity,
                    accentColor = accentColor,
                    preview = preview,
                )
            }

            if (model.isCallPanel && showControls) {
                ExpandedCallControlsSection(
                    accentColor = accentColor, preview = preview,
                    modifier = Modifier.listControlMotion().padding(top = 12.dp),
                )
            }

            if (model.isScreenRecordingPanel) {
                Spacer(Modifier.height(12.dp))
                ExpandedScreenRecordingSection(activity = activity)
            }

            if (model.showNavigationStrip) {
                Spacer(Modifier.height(12.dp))
                ExpandedNavigationStrip(
                    metrics = model.navigationMetrics,
                    accentColor = accentColor,
                )
            }

            if (model.isDndPanel) {
                ExpandedDndSection(
                    modifier = Modifier.listControlMotion().padding(top = 12.dp),
                    activity = activity,
                    accentColor = accentColor,
                    preview = preview,
                )
            }

            if (model.isSystemStatusPanel) {
                Spacer(Modifier.height(12.dp))
                ExpandedSystemStatusSection(
                    activity = activity,
                    accentColor = accentColor,
                )
            }

            artwork?.takeUnless { it.bitmap.isRecycled }?.let { image ->
                Spacer(Modifier.height(12.dp))
                Image(
                    bitmap = remember(image.bitmap) { image.bitmap.asImageBitmap() },
                    contentDescription = "Notification image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().islandSpread()
                        .height(image.height(cardWidth - startPadding - endPadding))
                        .clip(RoundedCornerShape(12.dp)),
                )
            }
            if (appCustomContentView != null) {
                Spacer(Modifier.height(12.dp))
                CustomNotificationContentView(
                    remoteViews = appCustomContentView,
                    interactive = !ambient && onCardClick == null,
                    preview = false,
                    ambientFallback = ambientNotification?.text?.takeUnless {
                        it == activity.title || model.subtitle.contains(it)
                    }.orEmpty(),
                    modifier = Modifier
                        .fillMaxWidth().islandSpread()
                        .wrapContentHeight()
                        .clip(RoundedCornerShape(12.dp)),
                )
            }

            if (model.isSoundMode) {
                Column(Modifier.listControlMotion()) {
                    ExpandedSoundModeSection(
                        activity = activity,
                        buttonStyle = activitySettings.buttonStyle,
                        buttonVisuals = buttonVisuals,
                    )
                }
            }

            if (!ambient && actionsReveal > 0f && activity.hasExpandableActions(actionsInHeader)) {
                ExpandedActivityActions(
                    activity = activity,
                    includeButtons = !actionsInHeader,
                    reveal = actionsReveal,
                    enabled = actionsEnabled,
                    onHeightChanged = onActionsHeightChanged,
                    onRequestKeyboardFocus = onRequestKeyboardFocus,
                    onAction = onNotificationAction,
                )
            }
        }
    }
}

@Composable
private fun ExpandedActivityHeaderRow(
    activity: NotificationActivityInfo,
    model: ExpandedActivityLayoutModel,
    primaryColor: Color,
    topContentInset: Dp,
    bottomPadding: Dp,
    spanIconLeftOfCutout: Boolean,
    stackEarbudGauges: Boolean,
    iconAnchor: IslandElementAnchor?,
    progressAnchor: IslandElementAnchor?,
    headerActions: (@Composable (Modifier) -> Unit)?,
) {
    val rowModifier = if (spanIconLeftOfCutout) {
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .then(if (!model.hasFooter) Modifier.heightIn(min = 64.dp) else Modifier)
    } else {
        Modifier.fillMaxWidth()
    }
    val gap = headerGap(spanIconLeftOfCutout)
    val headerPadding = if (spanIconLeftOfCutout) {
        Modifier.padding(
            top = topContentInset,
            bottom = if (model.hasFooter) 0.dp else bottomPadding,
        )
    } else Modifier
    val header: @Composable RowScope.() -> Unit = {
        val earbudLevels = activity.pairedEarbudBatteryLevels.takeUnless { model.hasBluetoothPods }
        val appIconAnchor = if (earbudLevels == null) iconAnchor else null
        if (spanIconLeftOfCutout) {
            Box(
                modifier = Modifier
                    .width(48.dp).islandSpread()
                    .then(headerPadding),
                contentAlignment = Alignment.Center,
            ) {
                if (model.isCallPanel) {
                    CallAvatarPulseRing(
                        accentColor = primaryColor,
                        modifier = Modifier.size(50.dp),
                    ) {
                        ActivityIcon(
                            activity = activity,
                            modifier = Modifier.size(42.dp).morphingElement(appIconAnchor),
                            iconShape = CircleShape,
                        )
                    }
                } else {
                    ActivityIcon(
                        activity = activity,
                        modifier = Modifier.size(44.dp).morphingElement(appIconAnchor),
                        iconShape = RoundedCornerShape(12.dp),
                    )
                }
            }
        } else {
            ActivityIcon(
                activity = activity,
                modifier = Modifier.size(24.dp).islandSpread().morphingElement(appIconAnchor),
                iconShape = if (model.isCallPanel) CircleShape else RoundedCornerShape(6.dp),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .then(headerPadding),
        ) {
            RollingText(
                text = activity.title,
                modifier = Modifier.islandSpread().morphingIslandText(activity.title),
                color = Color.White,
                style = activityTextStyle(true),
                maxLines = if (model.isNavigation) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (model.subtitle.isNotEmpty()) {
                RollingText(
                    text = model.subtitle,
                    modifier = Modifier.islandSpread().morphingIslandText(model.subtitle),
                    color = Color.White.copy(alpha = 0.7f),
                    style = activityTextStyle(false),
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val gaugeDiameter = expandedActivityGaugeDiameter(spanIconLeftOfCutout)
        val liveChronoText = if (model.isCallPanel || model.isTimerHero || model.isScreenRecordingPanel) {
            LocalIslandChronometer.current ?: rememberLiveChronometerText(
                activity.chronometerBaseElapsedRealtime, activity.chronometerCountsDown,
            )
        } else null
        if (earbudLevels != null) {
            ExpandedEarbudBatteryContent(
                levels = earbudLevels,
                diameter = gaugeDiameter,
                stacked = stackEarbudGauges,
                leftAnchor = iconAnchor,
                rightAnchor = progressAnchor,
                modifier = Modifier.padding(start = 2.dp, end = if (spanIconLeftOfCutout) 2.dp else 0.dp).islandSpread(),
            )
        } else if (model.radialProgress != null) {
            val (percent, ringColor) = model.radialProgress
            if (spanIconLeftOfCutout) {
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpandedActivityGauge(
                        percent = percent,
                        color = ringColor,
                        diameter = gaugeDiameter,
                        modifier = Modifier.islandSpread().morphingElement(progressAnchor),
                    )
                }
            } else {
                Spacer(Modifier.width(2.dp))
                ExpandedActivityGauge(
                    percent = percent,
                    color = ringColor,
                    diameter = gaugeDiameter,
                    modifier = Modifier.islandSpread().morphingElement(progressAnchor),
                )
            }
        } else if (liveChronoText != null) {
            val timerUrgent = model.isTimerHero && rememberIsTimerUrgent(
                baseElapsedRealtime = activity.chronometerBaseElapsedRealtime,
                countsDown = activity.chronometerCountsDown,
            )
            val chronoColor by animateIslandColor(
                targetColor = if (timerUrgent) Color(0xFFFF5252) else primaryColor,
                baseDurationMs = 240,
                label = "hero_chrono_color",
            )
            val pulseScaleState = if (timerUrgent && !LocalIslandReducedMotion.current) {
                val pulseTransition = rememberInfiniteTransition(label = "timer_urgent_pulse")
                pulseTransition.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.07f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 460, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "timer_urgent_scale",
                )
            } else null
            RollingCounterText(
                text = liveChronoText,
                color = chronoColor,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = if (model.isTimerHero) 22.sp else 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                forcedDirection = if (activity.chronometerCountsDown) -1 else 1,
                modifier = Modifier
                    .padding(start = 4.dp).islandSpread()
                    .graphicsLayer {
                        val s = pulseScaleState?.value ?: 1f
                        scaleX = s
                        scaleY = s
                    }
                    .morphingIslandText(SharedIslandText.CHRONOMETER),
            )
        } else if (model.hasNavRightContent) {
            ExpandedNavigationTrailingSlot(
                navigationEta = model.navigationEta,
                navigationSecondary = model.navigationSecondary,
                primaryColor = primaryColor,
                modifier = if (spanIconLeftOfCutout) {
                    Modifier.fillMaxHeight().padding(vertical = 8.dp)
                } else {
                    Modifier
                },
            )
        }
    }
    if (LocalListMotion.current == null) {
        Row(rowModifier, Arrangement.spacedBy(gap), Alignment.CenterVertically) {
            header()
            headerActions?.invoke(headerPadding)
        }
    } else {
        // The trailing gap belongs to the action slot. Let it collapse with the
        // buttons, so long titles don't get an extra 10 dp only on the last frame.
        Row(rowModifier.listRowMotion(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), Arrangement.spacedBy(gap), Alignment.CenterVertically, header)
            headerActions?.invoke(Modifier.listControlMotion(horizontal = true).padding(start = gap).then(headerPadding))
        }
    }
}

@Composable
private fun SegmentedActivityProgressBar(
    style: ActivityProgressStyleData,
    fallbackAccent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val totalMax = style.max.coerceAtLeast(1).toFloat()
        val barHeight = 6.dp.toPx()
        val barTop = (size.height - barHeight) / 2f
        val cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f)
        val gapPx = 2.dp.toPx()

        val segments = style.segments.ifEmpty { listOf(ca.saboor.larpdot.notification.ActivityProgressSegment(style.max)) }
        val totalSegLength = segments.sumOf { it.length }.coerceAtLeast(1).toFloat()
        val totalGap = gapPx * (segments.size - 1).coerceAtLeast(0)
        val usableWidth = (size.width - totalGap).coerceAtLeast(1f)
        val progressFraction = (style.progress.toFloat() / totalMax).coerceIn(0f, 1f)
        val filledUnits = progressFraction * totalSegLength

        var x = 0f
        var consumedUnits = 0f
        segments.forEach { segment ->
            val segUnits = segment.length.toFloat()
            val segWidth = (segUnits / totalSegLength) * usableWidth
            val segColor = segment.color?.let { Color(DominantColorExtractor.ensureColorVisible(it)) } ?: fallbackAccent
            // Track
            drawRoundRect(
                color = segColor.copy(alpha = 0.24f),
                topLeft = Offset(x, barTop),
                size = Size(segWidth, barHeight),
                cornerRadius = cornerRadius,
            )
            // Filled slice of this segment
            val segFilled = (filledUnits - consumedUnits).coerceIn(0f, segUnits)
            if (segFilled > 0f) {
                val fillWidth = (segFilled / segUnits) * segWidth
                drawRoundRect(
                    color = segColor,
                    topLeft = Offset(x, barTop),
                    size = Size(fillWidth, barHeight),
                    cornerRadius = cornerRadius,
                )
            }
            consumedUnits += segUnits
            x += segWidth + gapPx
        }

        // Milestone points along the progress bar
        val pointRadius = 4.dp.toPx()
        style.points.forEach { point ->
            val fraction = (point.position.toFloat() / totalMax).coerceIn(0f, 1f)
            val cx = (fraction * size.width).coerceIn(pointRadius, (size.width - pointRadius).coerceAtLeast(pointRadius))
            val cy = size.height / 2f
            val dotColor = point.color?.let { Color(DominantColorExtractor.ensureColorVisible(it)) } ?: Color.White
            drawCircle(color = Color.Black.copy(alpha = 0.7f), radius = pointRadius + 1.dp.toPx(), center = Offset(cx, cy))
            drawCircle(color = dotColor, radius = pointRadius, center = Offset(cx, cy))
        }
    }
}

@Composable
private fun ExpandedNavigationTrailingSlot(
    navigationEta: String?,
    navigationSecondary: String?,
    primaryColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.islandSpread(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        if (navigationEta != null || navigationSecondary != null) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (navigationEta != null) {
                    RollingText(
                        text = navigationEta,
                        modifier = Modifier.morphingIslandText(
                            formatCompactActivityDisplayStatus(NotificationActivityKind.NAVIGATION, navigationEta),
                        ),
                        color = primaryColor,
                        style = activityTextStyle(false).copy(
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        autoOdometer = true,
                    )
                }
                if (navigationSecondary != null) {
                    RollingText(
                        text = navigationSecondary,
                        modifier = Modifier.morphingIslandText(
                            formatCompactActivityDisplayStatus(NotificationActivityKind.NAVIGATION, navigationSecondary),
                        ),
                        color = Color.White.copy(alpha = 0.7f),
                        style = activityTextStyle(false).copy(
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                        ),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        autoOdometer = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedSoundModeSection(
    activity: NotificationActivityInfo,
    buttonStyle: OverlayPreferences.PlaybackControlsStyle,
    buttonVisuals: ActionButtonVisuals,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val activeMode = parseSoundModeFromTitle(activity.title)
    val choices = listOf(
        Triple(android.media.AudioManager.RINGER_MODE_NORMAL, "Ring", LarpIcons.VolumeUp),
        Triple(android.media.AudioManager.RINGER_MODE_VIBRATE, "Vibrate", LarpIcons.Vibration),
        Triple(android.media.AudioManager.RINGER_MODE_SILENT, "Silent", LarpIcons.VolumeOff),
    )
    val selectedColors = when {
        buttonStyle.buttonColorMode == OverlayPreferences.ButtonColorMode.DEFAULT -> {
            if (buttonStyle.skipBackground) {
                ButtonDefaults.buttonColors(
                    containerColor = Color.White.copy(alpha = 0.92f),
                    contentColor = Color.Black,
                )
            } else {
                ButtonDefaults.buttonColors(
                    containerColor = Color.White.copy(alpha = 0.18f),
                    contentColor = Color.White,
                )
            }
        }
        !buttonStyle.skipBackground -> ButtonDefaults.buttonColors(
            containerColor = buttonVisuals.contentColor.copy(alpha = 0.18f),
            contentColor = buttonVisuals.contentColor,
        )
        else -> ButtonDefaults.buttonColors(
            containerColor = buttonVisuals.containerColor,
            contentColor = buttonVisuals.contentColor,
        )
    }
    val unselectedColors = ButtonDefaults.buttonColors(
        containerColor = if (buttonStyle.skipBackground) Color.White.copy(alpha = 0.14f) else Color.Transparent,
        contentColor = Color.White.copy(alpha = 0.85f),
    )
    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(buttonVisuals.spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        choices.forEachIndexed { index, (mode, label, icon) ->
            val selected = activeMode == mode
            val onClick = {
                haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                SystemEventManager.setRingerMode(context, mode)
                Unit
            }
            Button(
                onClick = onClick,
                shapes = ButtonDefaults.shapes(shape = buttonVisuals.shapeFor(index, choices.size)),
                colors = if (selected) selectedColors else unselectedColors,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f).islandSpread()
                    .islandSpringPress(pressedScale = 0.94f)
                    .heightIn(min = 40.dp),
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

internal fun parseSoundModeFromTitle(title: String): Int = when {
    title.contains("Silent", ignoreCase = true) -> android.media.AudioManager.RINGER_MODE_SILENT
    title.contains("Vibrate", ignoreCase = true) -> android.media.AudioManager.RINGER_MODE_VIBRATE
    else -> android.media.AudioManager.RINGER_MODE_NORMAL
}


internal val islandDismissGap = 8.dp

internal fun islandDismissWidth(availableWidth: Dp): Dp =
    (availableWidth * 0.36f).coerceIn(76.dp, 112.dp)

@Composable
internal fun rememberActivityActionsReveal(
    open: Boolean,
    pullDistance: Float?,
    measuredHeight: Int,
    releaseVelocity: Float,
): Float {
    val fallbackHeight = with(LocalDensity.current) { 64.dp.roundToPx() }
    val height = measuredHeight.takeIf { it > 0 } ?: fallbackHeight
    return rememberIslandPanelReveal(open, pullDistance.takeUnless { open }, height.toFloat(), releaseVelocity)
}

@Composable
private fun ActivityActionButtons(
    activity: NotificationActivityInfo,
    enabled: Boolean,
    onAction: (NotificationActivityAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryAction = inlineNavigationAction(activity)
    val actions = listOfNotNull(primaryAction) + activity.actions.filterNot { it == primaryAction }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(actionButtonGap),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        actions.forEach { action ->
            FilledTonalButton(
                modifier = Modifier.islandSpread(),
                shapes = ButtonDefaults.shapes(),
                onClick = { onAction(action) },
                enabled = enabled,
                colors = semanticActionButtonColors(
                    kind = activity.kind,
                    actionTitle = action.title,
                    defaultColors = ButtonDefaults.filledTonalButtonColors(),
                    accentColor = MaterialTheme.colorScheme.primary,
                ),
                contentPadding = PaddingValues(horizontal = actionButtonHorizontalPadding, vertical = actionButtonVerticalPadding),
            ) {
                Text(action.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ExpandedActivityActions(
    activity: NotificationActivityInfo,
    includeButtons: Boolean,
    reveal: Float,
    enabled: Boolean,
    onHeightChanged: (Int) -> Unit,
    onRequestKeyboardFocus: (Boolean) -> Unit,
    onAction: (NotificationActivityAction) -> Unit,
) {
    val locked by ScreenStateTracker.isDeviceLocked.collectAsState()
    Column(
        modifier = Modifier.fillMaxWidth().clipToBounds()
            .layout { measurable, constraints ->
                val content = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                layout(content.width, (content.height * reveal).toInt().coerceIn(constraints.minHeight, constraints.maxHeight)) {
                    content.placeRelative(0, 0)
                }
            }
            .onSizeChanged { onHeightChanged(it.height) }
            .padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (includeButtons && activity.actions.isNotEmpty()) {
            ActivityActionButtons(activity, enabled, onAction)
        }
        if (activity.replyAction != null) {
            if (!locked) {
                ExpandedQuickReplySection(
                    activity = activity,
                    accentColor = MaterialTheme.colorScheme.primary,
                    onRequestKeyboardFocus = onRequestKeyboardFocus,
                )
            } else {
                val context = LocalContext.current
                FilledTonalButton(modifier = Modifier.islandSpread(), shapes = ButtonDefaults.shapes(), enabled = enabled, onClick = { NotificationActionUnlock.run(context) {} }) {
                    Text(stringResource(R.string.notification_unlock_to_reply))
                }
            }
        }
    }
}
