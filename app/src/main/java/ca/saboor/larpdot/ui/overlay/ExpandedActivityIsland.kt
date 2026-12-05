package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.media.DominantColorExtractor
import ca.saboor.larpdot.notification.ActivityProgressStyleData
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.CustomIslandNotifications
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ScreenStateTracker
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.service.findAppCustomNotificationContent
import ca.saboor.larpdot.ui.theme.LarpIcons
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

private data class ExpandedActivityLayoutModel(
    val subtitle: String,
    val isNavigation: Boolean,
    val radialProgress: Pair<Int, Color>?,
    val hasRadialGauge: Boolean,
    val navigationEta: String?,
    val navigationSecondary: String?,
    val navigationMetrics: NavigationTripMetrics,
    val showNavigationStrip: Boolean,
    val inlineAction: NotificationActivityAction?,
    val footerActions: List<NotificationActivityAction>,
    val hasNavRightContent: Boolean,
    val isSoundMode: Boolean,
    val isBatteryDashboard: Boolean,
    val isBluetoothPanel: Boolean,
    val hasBluetoothPods: Boolean,
    val isCallPanel: Boolean,
    val isTimerHero: Boolean,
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
    callAudioStatus: String? = null,
): ExpandedActivityLayoutModel {
    val isNavigation = activity.kind == NotificationActivityKind.NAVIGATION
    val isSoundMode = activity.kind == NotificationActivityKind.SOUND_MODE
    val isBatteryDashboard = (
        activity.kind == NotificationActivityKind.BATTERY_CHARGING ||
            activity.kind == NotificationActivityKind.BATTERY_LOW
        ) && activity.progressFraction != null
    val isBluetoothPanel = activity.kind == NotificationActivityKind.BLUETOOTH
    val hasBluetoothPods = isBluetoothPanel && activity.earbudBatteryLevels?.let {
        it.left != null || it.right != null || it.case != null
    } == true
    val isCallPanel = activity.kind == NotificationActivityKind.CALL
    val isTimerHero = activity.kind == NotificationActivityKind.TIMER && activity.chronometerBaseElapsedRealtime != null
    val isDndPanel = activity.kind == NotificationActivityKind.DND
    val isSystemStatusPanel = activity.kind == NotificationActivityKind.SYSTEM_STATUS
    val segmentedProgress = activity.progressStyle?.takeIf {
        it.max > 0 && (it.segments.size > 1 || it.points.isNotEmpty())
    }
    val radialProgress = if (segmentedProgress != null || hasBluetoothPods) null
    else activityRadialProgress(activity, progressOutlineEnabled, primaryColor)
    val hasRadialGauge = radialProgress != null
    val navigationEta = if (isNavigation) compactStatusFallback(activity).takeIf { it.isNotBlank() } else null
    val navigationSecondary = if (isNavigation) {
        extractNavigationSecondaryDetail(activity.title, activity.text, navigationEta)
    } else null
    val navigationMetrics = if (isNavigation) {
        parseNavigationTripMetrics(activity.title, activity.text, navigationEta)
    } else NavigationTripMetrics(null, null, null)
    val inlineAction = inlineNavigationAction(activity)
    val showNavigationStrip = isNavigation && (navigationMetrics.hasAny || inlineAction != null)
    val footerActions = if (inlineAction != null) {
        activity.actions.filterNot { it == inlineAction }.take(3)
    } else {
        activity.actions.take(3)
    }
    val showProgressBar = !isNavigation && !isBatteryDashboard && segmentedProgress == null &&
        activity.progressFraction != null && !hasRadialGauge
    val showIndeterminateProgress = !isNavigation && !isBatteryDashboard && segmentedProgress == null &&
        !showProgressBar && activity.progressIndeterminate && !hasRadialGauge
    val hasFooter = showProgressBar || showIndeterminateProgress || segmentedProgress != null ||
        isSoundMode || isBatteryDashboard || isBluetoothPanel || isCallPanel ||
        showNavigationStrip || isDndPanel || isSystemStatusPanel || footerActions.isNotEmpty()
    return ExpandedActivityLayoutModel(
        subtitle = activitySubtitle(activity, callAudioStatus),
        isNavigation = isNavigation,
        radialProgress = radialProgress,
        hasRadialGauge = hasRadialGauge,
        navigationEta = navigationEta,
        navigationSecondary = navigationSecondary,
        navigationMetrics = navigationMetrics,
        showNavigationStrip = showNavigationStrip,
        inlineAction = inlineAction,
        footerActions = footerActions,
        hasNavRightContent = !showNavigationStrip && (navigationEta != null || navigationSecondary != null || inlineAction != null),
        isSoundMode = isSoundMode,
        isBatteryDashboard = isBatteryDashboard,
        isBluetoothPanel = isBluetoothPanel,
        hasBluetoothPods = hasBluetoothPods,
        isCallPanel = isCallPanel,
        isTimerHero = isTimerHero,
        isDndPanel = isDndPanel,
        isSystemStatusPanel = isSystemStatusPanel,
        showProgressBar = showProgressBar,
        showIndeterminateProgress = showIndeterminateProgress,
        segmentedProgress = segmentedProgress,
        hasFooter = hasFooter,
    )
}

@Composable
private fun rememberAppCustomContentView(activity: NotificationActivityInfo?): RemoteViews? {
    if (activity == null || activity.isSystemActivity) return null
    val activeNotifications by CustomIslandNotifications.active.collectAsState()
    val isDeviceLocked by ScreenStateTracker.isDeviceLocked.collectAsState()
    val lockScreenPolicy by ScreenStateTracker.lockScreenNotificationPolicy.collectAsState()
    return remember(activity, activeNotifications, isDeviceLocked, lockScreenPolicy) {
        findAppCustomNotificationContent(
            activity = activity,
            notifications = activeNotifications,
            locked = isDeviceLocked,
            lockScreenPolicy = lockScreenPolicy,
        )?.customContentView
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
): DpSize {
    if (activity == null) return DpSize(maxWidth, 80.dp)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val primaryColor = MaterialTheme.colorScheme.primary
    val titleStyle = activityTextStyle(true)
    val subtitleStyle = activityTextStyle(false)
    val buttonStyle = MaterialTheme.typography.labelLarge
    val callAudioStatus = rememberCallAudioStatus(activity.kind == NotificationActivityKind.CALL)
    val appCustomContentView = rememberAppCustomContentView(activity)
    val horizontalPadding = if (spanIconLeftOfCutout) 38.dp else 44.dp
    val customContentWidth = (maxOf(280.dp, maxWidth * 0.85f).coerceAtMost(maxWidth) - horizontalPadding).coerceAtLeast(120.dp)
    val customContentHeight = rememberMeasuredRemoteViewHeightDp(appCustomContentView, customContentWidth)
    return remember(
        activity, maxWidth, maxHeight, topInset, cutoutDiameterDp, spanIconLeftOfCutout,
        activitySettings.progressOutline, primaryColor, titleStyle, subtitleStyle, buttonStyle,
        density, measurer, callAudioStatus, customContentHeight,
    ) {
        val model = buildExpandedActivityLayoutModel(activity, activitySettings.progressOutline, primaryColor, callAudioStatus)
        val etaStyle = subtitleStyle.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
        val navSecondaryStyle = subtitleStyle.copy(fontSize = 11.sp, lineHeight = 14.sp)
        val hasEarbudLevels = activity.pairedEarbudBatteryLevels != null && !model.hasBluetoothPods
        val stackEarbudGauges = hasEarbudLevels && shouldStackEarbudGauges(maxWidth, spanIconLeftOfCutout)
        val gaugeDiameter = expandedActivityGaugeDiameter(spanIconLeftOfCutout)
        val earbudLevelsSize = if (hasEarbudLevels) expandedEarbudPairSize(gaugeDiameter, stackEarbudGauges) else DpSize.Zero
        val hasHeroChronometer = (model.isCallPanel || model.isTimerHero) && activity.chronometerBaseElapsedRealtime != null
        val heroChronoWidth = if (hasHeroChronometer) 84.dp else 0.dp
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
            val inlineButtonWidth = if (model.hasNavRightContent) {
                model.inlineAction?.let {
                    maxOf(64.dp, measurer.measure(it.title, buttonStyle, softWrap = false).size.width.toDp() + 32.dp)
                } ?: 0.dp
            } else 0.dp
            val navRightWidth = maxOf(etaWidth, navSecondaryWidth, inlineButtonWidth)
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
            val actionHeight = if (model.hasNavRightContent && model.inlineAction != null) {
                maxOf(48.dp, measurer.measure(model.inlineAction.title, buttonStyle, maxLines = 1).size.height.toDp() + 12.dp)
            } else 0.dp
            val navTextHeight = etaHeight + navSecondaryHeight +
                (if (etaHeight > 0.dp && navSecondaryHeight > 0.dp) 2.dp else 0.dp)
            val navRightHeight = navTextHeight + actionHeight +
                (if (navTextHeight > 0.dp && actionHeight > 0.dp) 6.dp else 0.dp) +
                (if (spanIconLeftOfCutout && model.hasNavRightContent) 16.dp else 0.dp)
            val buttonWidths = model.footerActions.map {
                maxOf(64.dp, measurer.measure(it.title, buttonStyle, softWrap = false).size.width.toDp() + 48.dp)
            }
            val actionsWidth = buttonWidths.fold(0.dp) { sum, width -> sum + width } + (8.dp * (buttonWidths.size - 1).coerceAtLeast(0))
            val horizontalChrome = when {
                hasEarbudLevels -> earbudCardChrome(spanIconLeftOfCutout) + earbudLevelsSize.width
                spanIconLeftOfCutout && model.hasRadialGauge -> 160.dp
                spanIconLeftOfCutout && hasHeroChronometer -> 112.dp + heroChronoWidth
                spanIconLeftOfCutout && navRightWidth > 0.dp -> 116.dp + navRightWidth
                spanIconLeftOfCutout -> 100.dp
                model.hasRadialGauge -> 134.dp
                hasHeroChronometer -> 88.dp + heroChronoWidth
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
            val width = maxOf(minCardWidth, textNaturalWidth + horizontalChrome, actionsWidth + 44.dp).coerceAtMost(maxWidth)
            val textWidthPx = (width - horizontalChrome).coerceAtLeast(1.dp).roundToPx()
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
                    maxLines = 4,
                    constraints = Constraints(maxWidth = textWidthPx),
                ).size.height.toDp()
            } else 0.dp
            val textHeight = titleHeight + subtitleHeight
            var rows = if (buttonWidths.isEmpty()) 0 else 1
            var rowWidth = 0.dp
            buttonWidths.forEach { button ->
                val next = if (rowWidth == 0.dp) button else rowWidth + 8.dp + button
                if (rowWidth > 0.dp && next > width - 44.dp) {
                    rows++
                    rowWidth = button
                } else {
                    rowWidth = next
                }
            }
            val soundModeSectionHeight = if (model.isSoundMode) 54.dp else 0.dp
            val batteryPillsCount = if (model.isBatteryDashboard) buildBatteryStatPills(activity).size else 0
            val batteryDashboardHeight = if (model.isBatteryDashboard) {
                12.dp + 14.dp + (if (batteryPillsCount > 0) 38.dp else 0.dp)
            } else 0.dp
            val bluetoothPanelHeight = if (model.isBluetoothPanel) {
                12.dp + (if (model.hasBluetoothPods) 86.dp else 0.dp) + 36.dp
            } else 0.dp
            val callControlsHeight = if (model.isCallPanel) 48.dp else 0.dp
            val navStripHeight = if (model.showNavigationStrip) 66.dp else 0.dp
            val dndSectionHeight = if (model.isDndPanel) 52.dp else 0.dp
            val systemStatusHeight = if (model.isSystemStatusPanel) {
                val isThermal = activity.key == "system_status_thermal"
                12.dp + (if (isThermal) 16.dp else 0.dp) + 34.dp
            } else 0.dp
            val bottomPadding = model.bottomPadding
            val headerBlockHeight = if (spanIconLeftOfCutout) {
                if (model.hasFooter) {
                    maxOf(48.dp, rightSlotHeight, topInset + textHeight) + bottomPadding
                } else {
                    maxOf(64.dp, rightSlotHeight, topInset + textHeight + bottomPadding)
                }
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
                navStripHeight +
                dndSectionHeight +
                systemStatusHeight +
                customContentSectionHeight +
                soundModeSectionHeight +
                (if (rows > 0) 14.dp + 48.dp * rows + 8.dp * (rows - 1) else 0.dp)
            val richPanelMinWidth = when {
                model.showNavigationStrip -> 304.dp
                model.isCallPanel -> 300.dp
                model.isBluetoothPanel -> 292.dp
                model.isBatteryDashboard -> 288.dp
                model.isSoundMode || model.isDndPanel || model.isSystemStatusPanel || customContentHeight > 0.dp -> 280.dp
                else -> 0.dp
            }
            val effectiveWidth = if (richPanelMinWidth > 0.dp) {
                maxOf(width, richPanelMinWidth).coerceAtMost(maxWidth)
            } else {
                width
            }
            DpSize(effectiveWidth, height.coerceAtMost(maxHeight))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExpandedNotificationActivityContent(
    activity: NotificationActivityInfo,
    cardWidth: Dp,
    modifier: Modifier = Modifier,
    onCollapse: () -> Unit = {},
    onAppLaunched: ((packageName: String?) -> Unit)? = null,
    topContentInset: Dp = 0.dp,
    spanIconLeftOfCutout: Boolean = false,
    iconAnchor: IslandElementAnchor? = null,
    progressAnchor: IslandElementAnchor? = null,
    backgroundShape: Shape = RectangleShape,
    drawAmbientGlow: Boolean = true,
) {
    val context = LocalContext.current
    val openApp = {
        val launched = when {
            activity.kind == NotificationActivityKind.AUDIO_OUTPUT || activity.kind == NotificationActivityKind.BLUETOOTH -> {
                AudioOutputTracker.openOutputSwitcher(context)
                true
            }
            activity.kind == NotificationActivityKind.DND -> {
                SystemEventManager.openDoNotDisturbSettings(context)
                true
            }
            activity.kind == NotificationActivityKind.SYSTEM_STATUS -> {
                SystemEventManager.openSystemStatusSettings(context, activity.key)
                true
            }
            else -> NotificationActivityState.open(context, activity)
        }
        if (launched && onAppLaunched != null) {
            onAppLaunched(activity.packageName)
        } else {
            onCollapse()
        }
    }

    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val accentColor = rememberActivityAccentColor(activity)
    val buttonVisuals = resolveActionButtonVisuals(
        style = activitySettings.buttonStyle,
        materialYouPrimary = MaterialTheme.colorScheme.primary,
        appColor = accentColor,
    )
    val actionButtonColors = ButtonDefaults.buttonColors(
        containerColor = buttonVisuals.containerColor,
        contentColor = buttonVisuals.contentColor,
    )
    val callAudioStatus = rememberCallAudioStatus(activity.kind == NotificationActivityKind.CALL)
    val isDeviceLocked by ScreenStateTracker.isDeviceLocked.collectAsState()
    val appCustomContentView = rememberAppCustomContentView(activity)
    val model = buildExpandedActivityLayoutModel(activity, activitySettings.progressOutline, accentColor, callAudioStatus)
    val hasFooterWithCustomContent = model.hasFooter || appCustomContentView != null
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
    Box(modifier = modifier.fillMaxSize()) {
        if (drawAmbientGlow && activitySettings.ambientGlow) {
            ExpandedActivityAmbientGlow(
                accentColor = accentColor,
                modifier = Modifier.matchParentSize().clip(backgroundShape),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState, enabled = scrollState.maxValue > 0)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = openApp,
                )
                .padding(start = startPadding, end = endPadding, top = columnTopPadding, bottom = columnBottomPadding),
        ) {
            ExpandedActivityHeaderRow(
                activity = activity,
                model = model,
                primaryColor = accentColor,
                buttonColors = actionButtonColors,
                buttonVisuals = buttonVisuals,
                topContentInset = topContentInset,
                bottomPadding = bottomPadding,
                spanIconLeftOfCutout = spanIconLeftOfCutout,
                stackEarbudGauges = activity.pairedEarbudBatteryLevels != null && !model.hasBluetoothPods &&
                    shouldStackEarbudGauges(cardWidth, spanIconLeftOfCutout),
                iconAnchor = iconAnchor,
                progressAnchor = progressAnchor,
            )

            model.segmentedProgress?.let { progressStyle ->
                Spacer(Modifier.height(14.dp))
                SegmentedActivityProgressBar(
                    style = progressStyle,
                    fallbackAccent = accentColor,
                    modifier = Modifier.fillMaxWidth().height(10.dp),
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
                Spacer(Modifier.height(12.dp))
                ExpandedBluetoothPodsSection(
                    activity = activity,
                    accentColor = accentColor,
                )
            }

            if (model.isCallPanel) {
                Spacer(Modifier.height(12.dp))
                ExpandedCallControlsSection(accentColor = accentColor)
            }

            if (model.showNavigationStrip) {
                Spacer(Modifier.height(12.dp))
                ExpandedNavigationStrip(
                    metrics = model.navigationMetrics,
                    accentColor = accentColor,
                    inlineAction = model.inlineAction,
                )
            }

            if (model.isDndPanel) {
                Spacer(Modifier.height(12.dp))
                ExpandedDndSection(
                    activity = activity,
                    accentColor = accentColor,
                )
            }

            if (model.isSystemStatusPanel) {
                Spacer(Modifier.height(12.dp))
                ExpandedSystemStatusSection(
                    activity = activity,
                    accentColor = accentColor,
                )
            }

            if (appCustomContentView != null) {
                Spacer(Modifier.height(12.dp))
                CustomNotificationContentView(
                    remoteViews = appCustomContentView,
                    interactive = !isDeviceLocked,
                    preview = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .clip(RoundedCornerShape(12.dp)),
                )
            }

            if (model.isSoundMode) {
                ExpandedSoundModeSection(
                    activity = activity,
                    buttonStyle = activitySettings.buttonStyle,
                    buttonVisuals = buttonVisuals,
                )
            }

            if (model.footerActions.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(buttonVisuals.spacing, Alignment.End),
                ) {
                    model.footerActions.forEachIndexed { index, action ->
                        Button(
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = buttonVisuals.shapeFor(index, model.footerActions.size),
                            colors = semanticActionButtonColors(
                                kind = activity.kind,
                                actionTitle = action.title,
                                defaultColors = actionButtonColors,
                                accentColor = accentColor,
                            ),
                            onClick = { NotificationActivityState.perform(action) },
                        ) {
                            Text(action.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedActivityHeaderRow(
    activity: NotificationActivityInfo,
    model: ExpandedActivityLayoutModel,
    primaryColor: Color,
    buttonColors: ButtonColors,
    buttonVisuals: ActionButtonVisuals,
    topContentInset: Dp,
    bottomPadding: Dp,
    spanIconLeftOfCutout: Boolean,
    stackEarbudGauges: Boolean,
    iconAnchor: IslandElementAnchor?,
    progressAnchor: IslandElementAnchor?,
) {
    val rowModifier = if (spanIconLeftOfCutout) {
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .then(if (!model.hasFooter) Modifier.heightIn(min = 64.dp) else Modifier)
    } else {
        Modifier.fillMaxWidth()
    }
    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.spacedBy(if (spanIconLeftOfCutout) 14.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val earbudLevels = activity.pairedEarbudBatteryLevels.takeUnless { model.hasBluetoothPods }
        val appIconAnchor = if (earbudLevels == null) iconAnchor else null
        if (spanIconLeftOfCutout) {
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .fillMaxHeight(),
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
                modifier = Modifier.size(24.dp).morphingElement(appIconAnchor),
                iconShape = if (model.isCallPanel) CircleShape else RoundedCornerShape(6.dp),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (spanIconLeftOfCutout) {
                        Modifier.padding(
                            top = topContentInset,
                            bottom = if (model.hasFooter) 0.dp else bottomPadding,
                        )
                    } else {
                        Modifier
                    }
                ),
        ) {
            Text(
                text = activity.title,
                color = Color.White,
                style = activityTextStyle(true),
                maxLines = if (model.isNavigation) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (model.subtitle.isNotEmpty()) {
                Text(
                    text = model.subtitle,
                    color = Color.White.copy(alpha = 0.7f),
                    style = activityTextStyle(false),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val gaugeDiameter = expandedActivityGaugeDiameter(spanIconLeftOfCutout)
        val liveChronoText = if (model.isCallPanel || model.isTimerHero) {
            rememberLiveChronometerText(activity.chronometerBaseElapsedRealtime, activity.chronometerCountsDown)
        } else null
        if (earbudLevels != null) {
            ExpandedEarbudBatteryContent(
                levels = earbudLevels,
                diameter = gaugeDiameter,
                stacked = stackEarbudGauges,
                leftAnchor = iconAnchor,
                rightAnchor = progressAnchor,
                modifier = Modifier.padding(start = 2.dp, end = if (spanIconLeftOfCutout) 2.dp else 0.dp),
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
                        modifier = Modifier.morphingElement(progressAnchor),
                    )
                }
            } else {
                Spacer(Modifier.width(2.dp))
                ExpandedActivityGauge(
                    percent = percent,
                    color = ringColor,
                    diameter = gaugeDiameter,
                    modifier = Modifier.morphingElement(progressAnchor),
                )
            }
        } else if (liveChronoText != null) {
            Text(
                text = liveChronoText,
                color = primaryColor,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = if (model.isTimerHero) 22.sp else 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .morphingElement(progressAnchor),
            )
        } else if (model.hasNavRightContent) {
            ExpandedNavigationTrailingSlot(
                navigationEta = model.navigationEta,
                navigationSecondary = model.navigationSecondary,
                inlineAction = model.inlineAction,
                primaryColor = primaryColor,
                buttonColors = buttonColors,
                buttonShape = buttonVisuals.shapeFor(0, 1),
                modifier = if (spanIconLeftOfCutout) {
                    Modifier.fillMaxHeight().padding(vertical = 8.dp)
                } else {
                    Modifier
                },
            )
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
    inlineAction: NotificationActivityAction?,
    primaryColor: Color,
    buttonColors: ButtonColors,
    buttonShape: RoundedCornerShape,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        if (navigationEta != null || navigationSecondary != null) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (navigationEta != null) {
                    Text(
                        text = navigationEta,
                        color = primaryColor,
                        style = activityTextStyle(false).copy(
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (navigationSecondary != null) {
                    Text(
                        text = navigationSecondary,
                        color = Color.White.copy(alpha = 0.7f),
                        style = activityTextStyle(false).copy(
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (inlineAction != null) {
            Button(
                onClick = { NotificationActivityState.perform(inlineAction) },
                shape = buttonShape,
                colors = buttonColors,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 38.dp),
            ) {
                Text(inlineAction.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                shape = buttonVisuals.shapeFor(index, choices.size),
                colors = if (selected) selectedColors else unselectedColors,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 40.dp),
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
