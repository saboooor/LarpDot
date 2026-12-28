package ca.saboor.larpdot.ui.overlay

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.service.HotspotUsage
import ca.saboor.larpdot.service.IslandGlances
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import ca.saboor.larpdot.media.DominantColorExtractor
import androidx.core.graphics.get
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.IslandAnnouncement
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.isDndOffTitle
import ca.saboor.larpdot.ui.components.MarqueeText
import ca.saboor.larpdot.ui.components.isRollingCounterCandidate
import ca.saboor.larpdot.ui.components.RollingAnnotatedMarqueeText
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlinx.coroutines.delay
import kotlin.math.absoluteValue

private val DOWNLOAD_KEYWORDS_REGEX = Regex(
    """\b(downloads?|downloading|downloaded)\b""",
    RegexOption.IGNORE_CASE,
)
private val PERCENT_CHAR_REGEX = Regex("%")
private val PERCENT_VALUE_REGEX = Regex("""(\d{1,3})\s*%""")
private val COMPOUND_ETA_REGEX = Regex("""\b(\d{1,2}\s*(?:hr|h)\s*\d{1,2}\s*(?:min|m))\b""", RegexOption.IGNORE_CASE)
private val SHORT_TIME_UNIT_REGEX = Regex("""\b(\d{1,2}\s*(?:min|mins|hr|hrs))\b""", RegexOption.IGNORE_CASE)
private val SHORT_DISTANCE_REGEX = Regex("""\b(?<!\.)(\d+(?:\.\d+)?\s*(?:mi|miles|km))\b""", RegexOption.IGNORE_CASE)
private val CLOCK_TIME_REGEX = Regex("""\b(\d{1,2}:\d{2}(?::\d{2})?)\b""")
private val NAV_COMPOUND_DURATION_REGEX = Regex("""\b(\d+)\s*(?:hrs?|hours?)\s*(\d+)\s*(?:mins?|minutes?)\b""", RegexOption.IGNORE_CASE)
private val NAV_MINUTES_REGEX = Regex("""\b(\d+)\s*(?:mins?|minutes?)\b""", RegexOption.IGNORE_CASE)
private val NAV_HOURS_REGEX = Regex("""\b(\d+)\s*(?:hrs?|hours?)\b""", RegexOption.IGNORE_CASE)
private val NAV_MILES_REGEX = Regex("""\b(\d+(?:\.\d+)?)\s*miles?\b""", RegexOption.IGNORE_CASE)
private val NAV_DISTANCE_SPACE_REGEX = Regex("""\b(\d+(?:\.\d+)?)\s*(mi|km)\b""", RegexOption.IGNORE_CASE)

/**
 * Checks whether an activity is certainly a download rather than a generic progress notification.
 * If true, the download icon is shown. If false, the notification icon tinted with the app color is displayed instead.
 */
internal fun isCertainDownload(activity: NotificationActivityInfo): Boolean {
    if (activity.kind != NotificationActivityKind.PROGRESS) return false

    val pkg = activity.packageName.lowercase()
    if (pkg.contains("download") ||
        pkg == "com.android.providers.downloads" ||
        pkg == "com.google.android.providers.downloads"
    ) {
        return true
    }

    if (DOWNLOAD_KEYWORDS_REGEX.containsMatchIn(activity.title)) {
        return true
    }
    if (activity.text != null && DOWNLOAD_KEYWORDS_REGEX.containsMatchIn(activity.text)) {
        return true
    }

    return false
}

internal fun resolveActivityAppColor(
    activity: NotificationActivityInfo,
    appDominantColor: Color?,
): Color? {
    if (activity.packageName.isBlank() || activity.packageName == "system" || activity.packageName == "android") {
        return null
    }
    activity.notificationColor?.let { raw ->
        return Color(DominantColorExtractor.ensureColorVisible(raw))
    }
    return appDominantColor
}

internal fun resolveActivityIconTint(
    activity: NotificationActivityInfo,
    useAppColor: Boolean,
    appDominantColor: Color?,
    primaryColor: Color,
): Color {
    if (useAppColor || usesAppNotificationStyle(activity)) {
        resolveActivityAppColor(activity, appDominantColor)?.let { return it }
    }
    return when (activity.kind) {
        NotificationActivityKind.SOUND_MODE -> when {
            activity.title.contains("Silent", ignoreCase = true) -> Color(0xFFFF5252)
            activity.title.contains("Vibrate", ignoreCase = true) -> Color(0xFFFFA000)
            else -> Color(0xFF4CAF50)
        }
        NotificationActivityKind.DND -> {
            if (isDndOffTitle(activity.title)) Color(0xFF9E9E9E)
            else Color(0xFF9C7CF8)
        }
        NotificationActivityKind.BLUETOOTH -> {
            val isDisconnected = activity.text?.contains("Disconnected", ignoreCase = true) == true
            if (isDisconnected) primaryColor.copy(alpha = 0.45f) else primaryColor
        }
        NotificationActivityKind.TIMER -> {
            if (isRecordingChronometerActivity(activity)) Color(0xFFFF5252)
            else activityIconTint(activity.kind, primaryColor)
        }
        NotificationActivityKind.SYSTEM_STATUS -> systemStatusActivityTint(activity, primaryColor)
        else -> activityIconTint(activity.kind, primaryColor)
    }
}

private fun isMonochromeBitmap(bitmap: Bitmap): Boolean {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
    val stepX = (bitmap.width / 12).coerceAtLeast(1)
    val stepY = (bitmap.height / 12).coerceAtLeast(1)
    var visiblePixels = 0
    var colorfulPixels = 0
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val pixel = bitmap[x, y]
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha > 40) {
                visiblePixels++
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF
                val spread = maxOf(r, g, b) - minOf(r, g, b)
                if (spread > 32) {
                    colorfulPixels++
                }
            }
            x += stepX
        }
        y += stepY
    }
    return visiblePixels > 0 && colorfulPixels * 10 <= visiblePixels
}

internal fun usesAppNotificationStyle(activity: NotificationActivityInfo): Boolean =
    activity.kind == NotificationActivityKind.LIVE_UPDATE ||
        (activity.kind == NotificationActivityKind.PROGRESS && !isCertainDownload(activity))

internal fun usesNotificationIconBitmap(activity: NotificationActivityInfo): Boolean =
    usesAppNotificationStyle(activity) && activity.notificationIcon != null

internal fun resolveActivityAccentColor(
    activity: NotificationActivityInfo,
    useAppColor: Boolean,
    appDominantColor: Color?,
    primaryColor: Color,
): Color = resolveActivityIconTint(
    activity = activity,
    useAppColor = useAppColor,
    appDominantColor = appDominantColor,
    primaryColor = primaryColor,
)

@Composable
internal fun rememberActivityAccentColor(activity: NotificationActivityInfo?): Color {
    val primaryColor = MaterialTheme.colorScheme.primary
    if (activity == null) return primaryColor
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val useAppColor = activitySettings.useAppColorForIcons
    val needsAppIconColor = (useAppColor || usesAppNotificationStyle(activity)) && activity.notificationColor == null
    val appDominantColor = if (needsAppIconColor) {
        rememberAppDominantColor(activity.packageName, activity.appIcon)
    } else null
    return remember(activity.packageName, activity.kind, activity.title, activity.text, activity.notificationColor, activity.appIcon, useAppColor, appDominantColor, primaryColor) {
        resolveActivityAccentColor(
            activity = activity,
            useAppColor = useAppColor,
            appDominantColor = appDominantColor,
            primaryColor = primaryColor,
        )
    }
}

@Composable
fun ActivityIcon(
    activity: NotificationActivityInfo,
    modifier: Modifier = Modifier,
    iconShape: Shape = RoundedCornerShape(4.dp),
    compact: Boolean = false,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val useAppColor = activitySettings.useAppColorForIcons
    val needsAppIconColor = (useAppColor || usesAppNotificationStyle(activity)) && activity.notificationColor == null
    val appDominantColor = if (needsAppIconColor) {
        rememberAppDominantColor(activity.packageName, activity.appIcon)
    } else null
    val resolvedAppColor = remember(activity.packageName, activity.notificationColor, appDominantColor) {
        resolveActivityAppColor(activity, appDominantColor)
    }
    val maneuver = activity.maneuverIcon
    val callerAvatar = activity.callerAvatar
    val notificationIcon = activity.notificationIcon
    val statusRotationState = rememberStatusIconRotation(activity)

    when {
        activity.kind == NotificationActivityKind.CALL && callerAvatar != null -> {
            Image(
                bitmap = remember(callerAvatar) { callerAvatar.asImageBitmap() },
                contentDescription = activity.title.ifBlank { activity.appName },
                modifier = modifier.clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        }
        activity.kind == NotificationActivityKind.NAVIGATION && maneuver != null -> {
            val maneuverTintColor = if (useAppColor && resolvedAppColor != null) {
                animateIslandColor(resolvedAppColor, baseDurationMs = 260, label = "maneuver_tint").value
            } else null
            AnimatedContent(
                targetState = maneuver,
                transitionSpec = { navigationManeuverTransition() },
                label = "navigation_maneuver_icon",
                modifier = modifier,
            ) { currentManeuver ->
                val maneuverTint = if (maneuverTintColor != null) {
                    val monochrome = remember(currentManeuver) { isMonochromeBitmap(currentManeuver) }
                    if (monochrome) ColorFilter.tint(maneuverTintColor) else null
                } else null
                Image(
                    bitmap = remember(currentManeuver) { currentManeuver.asImageBitmap() },
                    contentDescription = activity.title.ifBlank { activity.appName },
                    modifier = Modifier.fillMaxSize().clip(iconShape),
                    contentScale = ContentScale.Fit,
                    colorFilter = maneuverTint,
                )
            }
        }
        usesNotificationIconBitmap(activity) && notificationIcon != null -> {
            val tint by animateIslandColor(
                targetColor = resolveActivityIconTint(
                    activity = activity,
                    useAppColor = useAppColor,
                    appDominantColor = appDominantColor,
                    primaryColor = primaryColor,
                ),
                baseDurationMs = 260,
                label = "activity_bitmap_tint",
            )
            AnimatedContent(
                targetState = notificationIcon,
                transitionSpec = { islandIconSwapTransition(180) },
                label = "activity_notification_icon",
                modifier = modifier,
            ) { currentIcon ->
                Image(
                    bitmap = remember(currentIcon) { currentIcon.asImageBitmap() },
                    contentDescription = activity.appName,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(tint),
                )
            }
        }
        else -> {
            val tint by animateIslandColor(
                targetColor = resolveActivityIconTint(
                    activity = activity,
                    useAppColor = useAppColor,
                    appDominantColor = appDominantColor,
                    primaryColor = primaryColor,
                ),
                baseDurationMs = 260,
                label = "activity_vector_tint",
            )
            val description = activity.networkSpeeds.lastOrNull()?.let {
                when {
                    it.upload > it.download -> "Upload"
                    it.download > 0 -> "Download"
                    else -> "Network speed"
                }
            } ?: activity.weakSignalInfo?.let { "${it.transport}, ${it.bars} of 4 signal bars" } ?: when (activity.kind) {
                NotificationActivityKind.BLUETOOTH,
                NotificationActivityKind.AUDIO_OUTPUT,
                NotificationActivityKind.DND,
                NotificationActivityKind.SYSTEM_STATUS,
                -> activity.title
                else -> activity.appName
            }
            val vector = activityIcon(activity)
            AnimatedContent(
                targetState = vector,
                transitionSpec = { islandIconSwapTransition(180) },
                label = "activity_vector_icon",
                modifier = modifier.graphicsLayer { rotationZ = statusRotationState.value },
            ) { currentVector ->
                Icon(
                    imageVector = currentVector,
                    contentDescription = description,
                    tint = tint,
                    // The DND disc fills 20 units of the 24-unit vector canvas.
                    modifier = if (compact && currentVector === LarpIcons.DoNotDisturbOn) {
                        Modifier.fillMaxSize().scale(24f / 20f)
                    } else Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * Returns true if the activity has status content to display on the right wing of the minimized island
 * (such as a progress percentage, chronometer countdown, or active call duration).
 */
fun hasCompactStatusContent(activity: NotificationActivityInfo?): Boolean {
    if (activity == null) return false
    if (activity.pairedEarbudBatteryLevels != null) return true
    if (activity.kind == NotificationActivityKind.NAVIGATION) {
        return compactStatusFallback(activity).isNotBlank()
    }
    if (activity.progressFraction != null) return true
    if (activity.chronometerBaseElapsedRealtime != null) return true
    return compactStatusFallback(activity).isNotBlank()
}

/**
 * Formats compact status text, styling '%' with a smaller font size so it does not overpower digits.
 */
fun formatCompactStatus(status: String): AnnotatedString {
    if (!status.contains('%')) {
        return AnnotatedString(status)
    }
    return buildAnnotatedString {
        var lastIndex = 0
        for (match in PERCENT_CHAR_REGEX.findAll(status)) {
            append(status.substring(lastIndex, match.range.first))
            withStyle(SpanStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold)) {
                append("%")
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < status.length) {
            append(status.substring(lastIndex))
        }
    }
}

internal fun compactActivityIconWidth(activity: NotificationActivityInfo?, height: Dp): Dp =
    if (activity != null && usesNotificationIconBitmap(activity)) activity.notificationIcon.compactIconWidth(height)
    else height

internal fun compactActivityIconSize(activity: NotificationActivityInfo?, thickness: Dp): Dp {
    val circular = when (activity?.kind) {
        NotificationActivityKind.CALL -> activity.callerAvatar != null
        NotificationActivityKind.DND -> dndActivityIcon(activity) === LarpIcons.DoNotDisturbOn
        else -> false
    }
    return compactContentSize(thickness, circular)
}

internal fun compactActivityLeadingWidth(activity: NotificationActivityInfo?, thickness: Dp): Dp {
    if (activity?.pairedEarbudBatteryLevels != null) return compactGraphicExtra(thickness, circular = true) / 2
    val size = compactActivityIconSize(activity, thickness)
    return compactActivityIconWidth(activity, size) + compactEndInset(thickness, size)
}

/** Both wings need room for the larger of the icon and the label. */
internal fun calculateActivityCompactExtraDp(statusTextWidth: Dp, thickness: Dp): Dp =
    (maxOf(compactContentSize(thickness), statusTextWidth) + compactOuterInset(thickness)) * 2

internal fun compactNavigationExtraDp(statusTextWidth: Dp, thickness: Dp): Dp =
    calculateActivityCompactExtraDp(statusTextWidth, thickness).coerceAtMost(136.dp)

@Composable
internal fun rememberCompactActivityExtraDp(
    activity: NotificationActivityInfo?,
    status: String?,
    cutoutDiameter: Dp,
    progressOutline: Boolean,
): Dp {
    val isNavigation = activity?.kind == NotificationActivityKind.NAVIGATION
    val hasGauge = activityRadialProgress(activity, progressOutline, MaterialTheme.colorScheme.primary) != null
    val extra = when {
        activity?.pairedEarbudBatteryLevels != null || hasGauge -> compactGraphicExtra(cutoutDiameter, circular = true)
        else -> {
            val textWidth = rememberCompactStatusTextWidthDp(status, cutoutDiameter, compactFontSize = isNavigation)
            if (isNavigation) compactNavigationExtraDp(textWidth, cutoutDiameter)
            else calculateActivityCompactExtraDp(textWidth, cutoutDiameter)
        }
    }
    val maxExtra = (LocalConfiguration.current.screenWidthDp.dp - cutoutDiameter - 32.dp)
        .coerceAtLeast(compactGraphicExtra(cutoutDiameter))
    return extra.coerceAtLeast(compactActivityLeadingWidth(activity, cutoutDiameter) * 2).coerceAtMost(maxExtra)
}

@Composable
internal fun compactActivityStatusStyle(
    status: String, thickness: Dp, compactFontSize: Boolean, isLandscape: Boolean = false,
): TextStyle {
    return MaterialTheme.typography.labelMedium.copy(
        fontSize = when {
            isLandscape -> if (status.contains('%')) 12.5.sp else 13.5.sp
            compactFontSize || status.contains('%') -> 14.sp
            else -> 15.sp
        },
        lineHeight = 16.sp,
        fontWeight = FontWeight.Bold,
    ).forCompactLabel(status, thickness, LocalDensity.current)
}

@Composable
internal fun rememberCompactStatusTextWidthDp(
    status: String?,
    thickness: Dp,
    compactFontSize: Boolean = false,
): Dp {
    if (status.isNullOrEmpty()) return 0.dp
    return rememberStatusWidth(status, compactActivityStatusStyle(status, thickness, compactFontSize))
}

@Composable
internal fun rememberStatusWidth(status: String, style: TextStyle): Dp {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val normalizedStatus = remember(status) {
        status.map { if (it in '0'..'9') '8' else it }.joinToString("")
    }
    return remember(normalizedStatus, density, style, textMeasurer) {
        val width = if (isRollingCounterCandidate(normalizedStatus)) {
            textMeasurer.compactCounterWidthPx(normalizedStatus, style)
        } else {
            textMeasurer.measure(formatCompactStatus(normalizedStatus), style, softWrap = false).size.width
        }
        with(density) { width.toDp() }
    }
}

@Composable
internal fun rememberActivityCornerWings(
    activity: NotificationActivityInfo?,
    status: String?,
    thickness: Dp,
    progressOutline: Boolean,
    placement: CompactWingPlacement,
): CompactMediaWings {
    val ring = compactCircleDiameter(thickness)
    val ringInset = compactEndInset(thickness, ring)
    if (activity?.pairedEarbudBatteryLevels != null) {
        return CompactMediaWings(
            (ring + if (placement == CompactWingPlacement.TRAILING) 0.dp else ringInset).value,
            (ring + if (placement == CompactWingPlacement.LEADING) 0.dp else ringInset).value,
        )
    }
    val text = rememberCompactStatusTextWidthDp(status, thickness, activity?.kind == NotificationActivityKind.NAVIGATION)
    val hasGauge = activityRadialProgress(activity, progressOutline, Color.White) != null
    val size = compactActivityIconSize(activity, thickness)
    val leading = compactActivityIconWidth(activity, size) +
        if (placement == CompactWingPlacement.TRAILING) 0.dp else compactEndInset(thickness, size)
    val trailing = when {
        hasGauge -> ring + if (placement == CompactWingPlacement.LEADING) 0.dp else ringInset
        text > 0.dp -> text + if (placement == CompactWingPlacement.LEADING) 0.dp else compactOuterInset(thickness)
        else -> 0.dp
    }
    return CompactMediaWings(leading.value, trailing.value)
}

@Composable
internal fun CompactNotificationActivityContent(
    activity: NotificationActivityInfo,
    cutoutDiameterDp: Dp,
    modifier: Modifier = Modifier,
    isLandscape: Boolean = false,
    trailingWingFraction: Float = 0.5f,
    iconAnchor: IslandElementAnchor? = null,
    progressAnchor: IslandElementAnchor? = null,
    announcement: IslandAnnouncement? = null,
    cutoutSpan: Dp = cutoutDiameterDp,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    wingGap: Dp = 0.dp,
) {
    activity.pairedEarbudBatteryLevels?.let { levels ->
        CompactEarbudBatteryContent(
            levels = levels,
            thickness = cutoutDiameterDp,
            centerGap = cutoutSpan,
            wingPlacement = wingPlacement,
            wingGap = wingGap,
            isLandscape = isLandscape,
            modifier = modifier,
            trailingWingFraction = trailingWingFraction,
            leftAnchor = iconAnchor,
            rightAnchor = progressAnchor,
        )
        return
    }
    val status = rememberCompactActivityStatus(activity)
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val accentColor = rememberActivityAccentColor(activity)
    val radialProgress = activityRadialProgress(activity, activitySettings.progressOutline, accentColor)
    val announcementAlpha by animateFloatAsState(
        targetValue = if (announcement != null) 1f else 0f,
        animationSpec = LarpMotion.fade(220),
        label = "activity_announcement_alpha",
    )
    var lastAnnouncement by remember(activity.key) { mutableStateOf(announcement) }
    if (announcement != null) lastAnnouncement = announcement
    val activeAnnouncement = announcement ?: lastAnnouncement
    val announcementText = activeAnnouncement?.let { CompactAnnouncementText(it.title, it.subtitle) }
    val showAnnouncement = announcementText != null && announcementAlpha > 0.01f
    val announcementTextStyle = compactMusicWingTextStyle()

    val iconSize = compactActivityIconSize(activity, cutoutDiameterDp)
    val icon = @Composable {
        val width = compactActivityIconWidth(activity, iconSize)
        val rotate = isLandscape && width != iconSize
        ActivityIcon(
            activity = activity,
            compact = true,
            modifier = (if (rotate) Modifier.verticalActivityLabel() else Modifier)
                .size(width, iconSize).morphingElement(iconAnchor),
        )
    }

    val isNavigation = activity.kind == NotificationActivityKind.NAVIGATION
    val statusStyle = compactActivityStatusStyle(status, cutoutDiameterDp, compactFontSize = isNavigation, isLandscape = isLandscape)
    val formattedStatus = remember(status) { formatCompactStatus(status) }
    val statusRollDirection = if (activity.chronometerBaseElapsedRealtime != null) {
        if (activity.chronometerCountsDown) -1 else 1
    } else null

    val sharedStatus = if (activity.chronometerBaseElapsedRealtime != null) SharedIslandText.CHRONOMETER else status
    val summary = @Composable {
        RollingAnnotatedMarqueeText(
            rawText = status,
            annotatedText = formattedStatus,
            color = Color.White,
            style = statusStyle,
            textAlign = TextAlign.End,
            fadeWidth = 6.dp,
            fillWidth = false,
            minFontSize = 10.5.sp,
            forcedDirection = statusRollDirection,
            modifier = Modifier.morphingIslandText(sharedStatus),
        )
    }

    val compactRingDiameter = compactCircleDiameter(cutoutDiameterDp)
    val wingsTogether = wingPlacement != CompactWingPlacement.SPLIT
    val leadingInset = if (wingPlacement == CompactWingPlacement.TRAILING) 0.dp else compactEndInset(cutoutDiameterDp, iconSize)
    val trailingInset = if (wingPlacement == CompactWingPlacement.LEADING) 0.dp
        else compactOuterInset(cutoutDiameterDp, circular = radialProgress != null && !(isLandscape && showAnnouncement))

    if (isLandscape) {
        Column(
            modifier = modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (wingPlacement == CompactWingPlacement.TRAILING) Spacer(modifier = Modifier.height(cutoutSpan))
            Box(
                modifier = Modifier
                    .weight((1f - trailingWingFraction).coerceAtLeast(0.001f))
                    .fillMaxWidth().islandSpread()
                    .padding(top = leadingInset),
                contentAlignment = if (wingsTogether) Alignment.BottomCenter else Alignment.TopCenter,
            ) {
                icon()
            }
            Spacer(Modifier.height(if (wingPlacement == CompactWingPlacement.SPLIT) cutoutSpan else wingGap))
            Box(
                modifier = Modifier
                    .weight(trailingWingFraction.coerceAtLeast(0.001f))
                    .fillMaxWidth().islandSpread()
                    .padding(bottom = trailingInset),
                contentAlignment = if (wingsTogether) Alignment.TopCenter else Alignment.BottomCenter,
            ) {
                if (showAnnouncement) {
                    MarqueeText(
                        text = announcementText.label,
                        color = Color.White,
                        style = statusStyle.copy(fontSize = 13.sp, lineHeight = 16.sp),
                        fadeWidth = 6.dp,
                        fillWidth = false,
                        minFontSize = 10.sp,
                        modifier = Modifier
                            .verticalActivityLabel()
                            .graphicsLayer { alpha = announcementAlpha },
                    )
                } else if (radialProgress != null) {
                    val (percent, ringColor) = radialProgress
                    RadialProgressGauge(
                        progress = percent / 100f,
                        text = percent.toString(),
                        color = ringColor,
                        diameter = compactRingDiameter,
                        modifier = Modifier.morphingElement(progressAnchor),
                    )
                } else if (status.isNotEmpty()) {
                    RollingAnnotatedMarqueeText(
                        rawText = status,
                        annotatedText = formattedStatus,
                        color = Color.White,
                        style = statusStyle,
                        fadeWidth = 6.dp,
                        fillWidth = false,
                        minFontSize = 10.sp,
                        forcedDirection = statusRollDirection,
                        modifier = Modifier.morphingIslandText(sharedStatus).verticalActivityLabel(),
                    )
                }
            }
            if (wingPlacement == CompactWingPlacement.LEADING) Spacer(modifier = Modifier.height(cutoutSpan))
        }
    } else {
        val leadingWeight = (1f - trailingWingFraction).coerceIn(0f, 1f)
        val trailingWeight = trailingWingFraction.coerceIn(0f, 1f)
        val showAnnounceLeading = showAnnouncement && announcementText.leadingText.isNotBlank()
        val showAnnounceTrailing = showAnnouncement && announcementText.trailingText.isNotBlank()
        Row(
            modifier = modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (wingPlacement == CompactWingPlacement.TRAILING) Spacer(modifier = Modifier.width(cutoutSpan))
            if (leadingWeight > 0.001f) {
                Row(
                    modifier = Modifier
                        .weight(leadingWeight)
                        .fillMaxHeight()
                        .swipeAnchoredWing(wingPlacement, trailing = false)
                        .padding(start = leadingInset),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = when {
                        showAnnounceLeading -> Arrangement.spacedBy(4.dp)
                        wingsTogether && trailingWeight > 0.001f -> Arrangement.End
                        else -> Arrangement.Start
                    },
                ) {
                    icon()
                    if (showAnnounceLeading) {
                        MarqueeText(
                            text = announcementText.leadingText,
                            color = if (announcementText.effectiveTitleOnRight) accentColor.copy(alpha = 0.95f) else Color.White,
                            style = announcementTextStyle,
                            textAlign = TextAlign.End,
                            fadeWidth = 6.dp,
                            initialDelayMillis = 600,
                            repeatDelayMillis = 1000,
                            velocity = 35.dp,
                            minFontSize = 10.5.sp,
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer { alpha = announcementAlpha },
                        )
                    }
                }
            }
            Spacer(Modifier.width(if (wingPlacement == CompactWingPlacement.SPLIT) cutoutSpan else wingGap))
            if (trailingWeight > 0.001f) {
                Row(
                    modifier = Modifier
                        .weight(trailingWeight)
                        .fillMaxHeight()
                        .swipeAnchoredWing(wingPlacement, trailing = true)
                        .padding(end = trailingInset),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = when {
                        showAnnounceTrailing -> Arrangement.spacedBy(4.dp)
                        wingsTogether && leadingWeight > 0.001f -> Arrangement.Start
                        else -> Arrangement.End
                    },
                ) {
                    if (showAnnounceTrailing) {
                        MarqueeText(
                            text = announcementText.trailingText,
                            color = if (announcementText.effectiveTitleOnRight) Color.White else accentColor.copy(alpha = 0.95f),
                            style = announcementTextStyle,
                            textAlign = TextAlign.Start,
                            fadeWidth = 6.dp,
                            initialDelayMillis = 600,
                            repeatDelayMillis = 1000,
                            velocity = 35.dp,
                            minFontSize = 10.5.sp,
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer { alpha = announcementAlpha },
                        )
                    }
                    if (radialProgress != null) {
                        val (percent, ringColor) = radialProgress
                        RadialProgressGauge(
                            progress = percent / 100f,
                            text = percent.toString(),
                            color = ringColor,
                            diameter = compactRingDiameter,
                            modifier = Modifier.morphingElement(progressAnchor),
                        )
                    } else if (!showAnnounceTrailing && status.isNotEmpty()) {
                        summary()
                    }
                }
            }
            if (wingPlacement == CompactWingPlacement.LEADING) Spacer(modifier = Modifier.width(cutoutSpan))
        }
    }
}

internal fun activityIcon(kind: NotificationActivityKind): ImageVector = when (kind) {
    NotificationActivityKind.LIVE_UPDATE -> LarpIcons.NotificationsActive
    NotificationActivityKind.PROGRESS -> LarpIcons.Download
    NotificationActivityKind.NAVIGATION -> LarpIcons.Navigation
    NotificationActivityKind.CALL -> LarpIcons.Call
    NotificationActivityKind.TIMER -> LarpIcons.Timer
    NotificationActivityKind.SCREEN_RECORDING -> LarpIcons.Videocam
    NotificationActivityKind.MESSAGE -> LarpIcons.ChatBubble
    NotificationActivityKind.BATTERY_CHARGING -> LarpIcons.BatteryChargingFull
    NotificationActivityKind.BATTERY_LOW -> LarpIcons.BatteryAlert
    NotificationActivityKind.SOUND_MODE -> LarpIcons.VolumeUp
    NotificationActivityKind.DND -> LarpIcons.DoNotDisturbOn
    NotificationActivityKind.BLUETOOTH -> LarpIcons.BluetoothConnected
    NotificationActivityKind.AUDIO_OUTPUT -> LarpIcons.Headphones
    NotificationActivityKind.GLANCE -> LarpIcons.Notifications
    NotificationActivityKind.SYSTEM_STATUS -> LarpIcons.Security
}

internal fun activityIcon(activity: NotificationActivityInfo): ImageVector = when (activity.kind) {
    NotificationActivityKind.PROGRESS -> if (isCertainDownload(activity)) LarpIcons.Download else LarpIcons.Notifications
    NotificationActivityKind.CALL -> if (activity.isVideoCall) LarpIcons.Videocam else LarpIcons.Call
    NotificationActivityKind.TIMER -> timerActivityIcon(activity)
    NotificationActivityKind.SCREEN_RECORDING -> {
        val combined = "${activity.title} ${activity.text.orEmpty()}".lowercase()
        if (combined.contains("cast") || combined.contains("mirror") || combined.contains("sharing")) {
            LarpIcons.Cast
        } else {
            LarpIcons.Videocam
        }
    }
    NotificationActivityKind.SOUND_MODE -> when {
        activity.title.contains("Silent", ignoreCase = true) || activity.text?.contains("Silent", ignoreCase = true) == true -> LarpIcons.VolumeOff
        activity.title.contains("Vibrate", ignoreCase = true) || activity.text?.contains("Vibrate", ignoreCase = true) == true -> LarpIcons.Vibration
        else -> LarpIcons.VolumeUp
    }
    NotificationActivityKind.DND -> dndActivityIcon(activity)
    NotificationActivityKind.BLUETOOTH -> bluetoothDeviceIcon(activity)
    NotificationActivityKind.AUDIO_OUTPUT -> audioOutputActivityIcon(activity)
    NotificationActivityKind.GLANCE -> when (activity.key) {
        "glance:pinned" -> if (activity.shortCriticalText.orEmpty().contains(':')) LarpIcons.Timer else LarpIcons.BatteryChargingFull
        "glance:lock" -> LarpIcons.Lock
        IslandGlances.WORLD_CLOCK -> if (activity.worldClock?.remote?.hour in 6..17) LarpIcons.WbSunny else LarpIcons.Bedtime
        IslandGlances.STORAGE -> LarpIcons.PhoneAndroid
        IslandGlances.ALARM -> LarpIcons.Timer
        "glance:wifi" -> signalIcon(wifi = true, bars = if (activity.title.contains("disconnected", ignoreCase = true)) 0 else 4)
        IslandGlances.SPEED -> activity.networkSpeeds.lastOrNull()?.let {
            when {
                it.upload > it.download -> LarpIcons.Upload
                it.download > 0 -> LarpIcons.Download
                else -> LarpIcons.Speed
            }
        } ?: LarpIcons.Speed
        IslandGlances.SIGNAL -> activity.weakSignalInfo?.let { signalIcon(it.isWifi, it.bars) } ?: signalIcon(false, 0)
        else -> LarpIcons.Notifications
    }
    NotificationActivityKind.SYSTEM_STATUS -> systemStatusActivityIcon(activity)
    else -> activityIcon(activity.kind)
}

internal fun systemStatusActivityIcon(activity: NotificationActivityInfo): ImageVector = when {
    activity.key.contains("airplane", ignoreCase = true) || activity.title.contains("Airplane", ignoreCase = true) ->
        LarpIcons.AirplanemodeActive
    activity.key.contains("hotspot", ignoreCase = true) || activity.title.contains("Hotspot", ignoreCase = true) ->
        LarpIcons.WifiTethering
    activity.key.contains("display", ignoreCase = true) || activity.title.contains("Display", ignoreCase = true) ||
        activity.title.contains("Mirroring", ignoreCase = true) ->
        LarpIcons.Cast
    activity.key.contains("usb", ignoreCase = true) || activity.title.contains("USB", ignoreCase = true) ->
        LarpIcons.Usb
    activity.key.contains("thermal", ignoreCase = true) || activity.title.contains("Overheating", ignoreCase = true) ||
        activity.title.contains("Thermal", ignoreCase = true) || activity.title.contains("Warm", ignoreCase = true) ->
        LarpIcons.Thermostat
    else -> LarpIcons.Security
}

internal fun systemStatusActivityTint(activity: NotificationActivityInfo, fallback: Color): Color {
    val isOff = ca.saboor.larpdot.service.isSystemStatusInactiveTitle(activity.title)
    if (isOff) return Color(0xFF9E9E9E)
    return when {
        activity.key.contains("thermal", ignoreCase = true) || activity.title.contains("Overheating", ignoreCase = true) ||
            activity.title.contains("Thermal", ignoreCase = true) -> Color(0xFFFF5252)
        activity.key.contains("airplane", ignoreCase = true) -> Color(0xFF42A5F5)
        activity.key.contains("hotspot", ignoreCase = true) -> Color(0xFF26A69A)
        activity.key.contains("vpn", ignoreCase = true) -> Color(0xFF66BB6A)
        activity.key.contains("display", ignoreCase = true) -> Color(0xFFAB47BC)
        else -> fallback
    }
}

internal fun isScreenRecordingChronometerActivity(activity: NotificationActivityInfo): Boolean {
    if (activity.chronometerCountsDown) return false
    val combined = "${activity.title} ${activity.text.orEmpty()} ${activity.appName}".lowercase()
    return combined.contains("screen record") ||
        combined.contains("recording screen") ||
        combined.contains("screen cast") ||
        combined.contains("screencast")
}

internal fun isVoiceRecordingChronometerActivity(activity: NotificationActivityInfo): Boolean {
    if (activity.chronometerCountsDown) return false
    val combined = "${activity.title} ${activity.text.orEmpty()} ${activity.appName}".lowercase()
    return combined.contains("recorder") ||
        combined.contains("voice memo") ||
        combined.contains("recording") ||
        combined.contains("dictation") ||
        combined.contains("dictating")
}

internal fun isRecordingChronometerActivity(activity: NotificationActivityInfo): Boolean =
    isScreenRecordingChronometerActivity(activity) || isVoiceRecordingChronometerActivity(activity)

internal fun timerActivityIcon(activity: NotificationActivityInfo): ImageVector = when {
    activity.chronometerCountsDown -> LarpIcons.Timer
    isScreenRecordingChronometerActivity(activity) -> LarpIcons.Videocam
    isVoiceRecordingChronometerActivity(activity) -> LarpIcons.Mic
    else -> LarpIcons.Timer
}

internal fun dndActivityIcon(activity: NotificationActivityInfo): ImageVector {
    val lower = activity.title.lowercase()
    return when {
        lower.contains("bedtime") || lower.contains("sleep") || lower.contains("wind down") || lower.contains("night") ->
            LarpIcons.Bedtime
        lower.contains("driving") || lower.contains("drive") || lower.contains("commute") ->
            LarpIcons.DirectionsCar
        lower.contains("gaming") || lower.contains("game") ->
            LarpIcons.SportsEsports
        else -> LarpIcons.DoNotDisturbOn
    }
}

internal fun bluetoothDeviceIcon(activity: NotificationActivityInfo): ImageVector {
    val type = activity.bluetoothDeviceType.orEmpty().lowercase()
    val name = activity.title.lowercase()
    val disconnected = activity.text?.contains("Disconnected", ignoreCase = true) == true
    val levels = activity.earbudBatteryLevels
    val matched = when {
        !disconnected && levels?.left != null && levels.right == null -> LarpIcons.LeftEarbud
        !disconnected && levels?.right != null && levels.left == null -> LarpIcons.RightEarbud
        type.contains("earbud") ||
            name.contains("buds") || name.contains("airpods") || name.contains("earpod") ||
            name.contains("freebuds") || name.contains("wf-") || name.contains("ear (") -> LarpIcons.Earbuds
        type.contains("headphone") ||
            name.contains("headphone") || name.contains("wh-") || name.contains("quietcomfort") ||
            name.contains("airpods max") || name.contains("beats studio") -> LarpIcons.Headphones
        type.contains("headset") || name.contains("headset") -> LarpIcons.HeadsetMic
        type.contains("watch") || type.contains("wearable") ||
            name.contains("watch") || name.contains("fitbit") || name.contains("garmin") || name.contains("band") -> LarpIcons.Watch
        type.contains("speaker") ||
            name.contains("speaker") || name.contains("jbl") || name.contains("soundlink") ||
            name.contains("sonos") || name.contains("boom") || name.contains("homepod") -> LarpIcons.Speaker
        type.contains("car") ||
            name.contains("car") || name.contains("auto") || name.contains("tesla") ||
            name.contains("honda") || name.contains("toyota") || name.contains("ford") || name.contains("bmw") -> LarpIcons.DirectionsCar
        type.contains("controller") || type.contains("gamepad") ||
            name.contains("controller") || name.contains("dualsense") || name.contains("dualshock") ||
            name.contains("xbox") || name.contains("joy-con") || name.contains("8bitdo") -> LarpIcons.SportsEsports
        type.contains("keyboard") || name.contains("keyboard") || name.contains("keychron") -> LarpIcons.Keyboard
        type.contains("mouse") || name.contains("mouse") || name.contains("trackpad") -> LarpIcons.Mouse
        type.contains("computer") || name.contains("macbook") || name.contains("laptop") -> LarpIcons.Laptop
        type.contains("phone") -> LarpIcons.PhoneAndroid
        type.contains("audio") -> LarpIcons.BluetoothAudio
        else -> null
    }
    return matched ?: if (disconnected) LarpIcons.BluetoothDisabled else LarpIcons.BluetoothConnected
}

private fun audioOutputActivityIcon(activity: NotificationActivityInfo): ImageVector {
    val type = activity.bluetoothDeviceType.orEmpty().lowercase()
    val name = activity.title.lowercase()
    return when {
        type.contains("cast") -> LarpIcons.Cast
        name == "this phone" || type.contains("switched from") -> LarpIcons.PhoneAndroid
        type.contains("usb") -> LarpIcons.Usb
        type.contains("car") -> LarpIcons.DirectionsCar
        type.contains("wired") -> LarpIcons.Headphones
        else -> bluetoothDeviceIcon(activity)
    }
}

internal fun activityIconTint(kind: NotificationActivityKind, fallback: Color): Color = when (kind) {
    NotificationActivityKind.CALL -> Color(0xFF4CAF50)
    NotificationActivityKind.SCREEN_RECORDING -> Color(0xFFFF453A)
    NotificationActivityKind.BATTERY_CHARGING -> Color(0xFF4CAF50)
    NotificationActivityKind.BATTERY_LOW -> Color(0xFFFF5252)
    NotificationActivityKind.SOUND_MODE -> Color(0xFFFFA000)
    NotificationActivityKind.DND -> Color(0xFF9C7CF8)
    NotificationActivityKind.LIVE_UPDATE,
    NotificationActivityKind.TIMER,
    NotificationActivityKind.MESSAGE,
    NotificationActivityKind.NAVIGATION,
    NotificationActivityKind.BLUETOOTH,
    NotificationActivityKind.AUDIO_OUTPUT,
    NotificationActivityKind.GLANCE,
    NotificationActivityKind.SYSTEM_STATUS,
    NotificationActivityKind.PROGRESS,
    -> fallback
}

@Composable
private fun rememberChronometerText(activity: NotificationActivityInfo): String {
    var now by remember(activity.key) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val still = LocalIslandStill.current
    LaunchedEffect(activity.key, activity.chronometerBaseElapsedRealtime, still) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            val delta = (now - (activity.chronometerBaseElapsedRealtime ?: now)).absoluteValue
            delay(if (!still) 1000L else if (activity.chronometerCountsDown) delta % 60_000L + 1 else 60_000L - delta % 60_000L)
        }
    }
    val base = activity.chronometerBaseElapsedRealtime ?: now
    val millis = if (activity.chronometerCountsDown) base - now else now - base
    val seconds = millis.absoluteValue / 1_000L
    if (still) return if (seconds < 60) "<1m" else "${(seconds + if (activity.chronometerCountsDown) 59 else 0) / 60}m"
    return formatChronometerDuration(millis.absoluteValue)
}

internal fun Modifier.verticalActivityLabel(): Modifier = this
    .graphicsLayer { rotationZ = 90f }
    .layout { measurable, constraints ->
        val placeable = measurable.measure(Constraints(
            minWidth = constraints.minHeight,
            maxWidth = constraints.maxHeight,
            minHeight = constraints.minWidth,
            maxHeight = constraints.maxWidth,
        ))
        layout(placeable.height, placeable.width) {
            placeable.placeRelative(
                x = -(placeable.width - placeable.height) / 2,
                y = (placeable.width - placeable.height) / 2,
            )
        }
    }

@Composable
internal fun rememberCompactActivityStatus(activity: NotificationActivityInfo): String {
    if (activity.key == SystemEventManager.SYSTEM_STATUS_HOTSPOT_KEY) {
        val usage by HotspotUsage.summary.collectAsState()
        usage?.let { return it }
    }
    if (activity.concurrentStatuses.isNotEmpty()) return activity.concurrentStatuses.joinToString(" • ")
    val chronometer = activity.chronometerBaseElapsedRealtime?.let {
        LocalIslandChronometer.current ?: rememberChronometerText(activity)
    }
    return remember(activity, chronometer) {
        val raw = chronometer ?: compactStatusFallback(activity)
        formatCompactActivityDisplayStatus(activity.kind, raw)
    }
}

internal fun formatCompactActivityDisplayStatus(
    kind: NotificationActivityKind,
    status: String,
): String {
    if (kind != NotificationActivityKind.NAVIGATION || status.isBlank()) return status
    return status
        .replace(NAV_COMPOUND_DURATION_REGEX, "$1h$2m")
        .replace(NAV_MINUTES_REGEX, "$1m")
        .replace(NAV_HOURS_REGEX, "$1h")
        .replace(NAV_MILES_REGEX, "$1mi")
        .replace(NAV_DISTANCE_SPACE_REGEX, "$1$2")
        .trim()
}

internal fun compactStatusFallback(activity: NotificationActivityInfo): String {
    if (activity.kind == NotificationActivityKind.GLANCE) return activity.shortCriticalText.orEmpty()
    if (activity.kind == NotificationActivityKind.SOUND_MODE || activity.kind == NotificationActivityKind.DND) return ""
    if (activity.kind == NotificationActivityKind.BLUETOOTH) {
        return batteryPercentOf(activity)?.let { "$it%" }.orEmpty()
    }
    if (activity.kind == NotificationActivityKind.LIVE_UPDATE) {
        activity.shortCriticalText?.takeIf(String::isNotBlank)?.let { return it }
    }
    // For navigation: NEVER put percentage on the right.
    if (activity.kind == NotificationActivityKind.NAVIGATION) {
        val shortEta = findShortEta(activity.title) ?: findShortEta(activity.text)
        if (shortEta != null) return shortEta

        val shortTime = findShortTime(activity.title) ?: findShortTime(activity.text)
        if (shortTime != null) return shortTime

        activity.shortCriticalText?.takeIf(String::isNotBlank)?.let { return it }

        return ""
    }

    activity.progressFraction?.let { return "${(it * 100).toInt()}%" }

    findPercentage(activity.title)?.let { return it }
    findPercentage(activity.text)?.let { return it }

    val shortEta = findShortEta(activity.title) ?: findShortEta(activity.text)
    if (shortEta != null) return shortEta

    val shortTime = findShortTime(activity.title) ?: findShortTime(activity.text)
    if (shortTime != null) return shortTime

    return when (activity.kind) {
        NotificationActivityKind.LIVE_UPDATE -> ""
        NotificationActivityKind.CALL -> "Call"
        NotificationActivityKind.SCREEN_RECORDING -> {
            val combined = "${activity.title} ${activity.text.orEmpty()}".lowercase()
            if (combined.contains("cast") || combined.contains("mirror")) "CAST" else "REC"
        }
        NotificationActivityKind.MESSAGE -> ""
        NotificationActivityKind.NAVIGATION -> ""
        NotificationActivityKind.TIMER -> "Timer"
        NotificationActivityKind.PROGRESS -> ""
        NotificationActivityKind.BATTERY_CHARGING -> "Charging"
        NotificationActivityKind.BATTERY_LOW -> "Low"
        NotificationActivityKind.SOUND_MODE -> when {
            activity.title.contains("Silent", ignoreCase = true) || activity.text?.contains("Silent", ignoreCase = true) == true -> "Silent"
            activity.title.contains("Vibrate", ignoreCase = true) || activity.text?.contains("Vibrate", ignoreCase = true) == true -> "Vibrate"
            else -> "Ring"
        }
        NotificationActivityKind.DND -> ""
        NotificationActivityKind.BLUETOOTH -> ""
        NotificationActivityKind.AUDIO_OUTPUT -> activity.title
        NotificationActivityKind.GLANCE -> activity.shortCriticalText.orEmpty()
        NotificationActivityKind.SYSTEM_STATUS -> when {
            ca.saboor.larpdot.service.isSystemStatusInactiveTitle(activity.title) -> "Off"
            activity.key.contains("vpn", ignoreCase = true) -> "VPN"
            activity.key.contains("airplane", ignoreCase = true) -> "Flight"
            activity.key.contains("hotspot", ignoreCase = true) -> "Hotspot"
            activity.key.contains("display", ignoreCase = true) -> "Cast"
            activity.key.contains("usb", ignoreCase = true) -> "USB"
            activity.key.contains("thermal", ignoreCase = true) -> "Hot"
            else -> ""
        }
    }
}

private fun findPercentage(text: CharSequence?): String? {
    if (text.isNullOrBlank()) return null
    val match = PERCENT_VALUE_REGEX.find(text) ?: return null
    val value = match.groupValues[1].toIntOrNull() ?: return null
    return if (value in 0..100) "$value%" else null
}

private fun findShortEta(text: CharSequence?): String? {
    if (text.isNullOrBlank()) return null
    val compoundMatch = COMPOUND_ETA_REGEX.find(text)
    if (compoundMatch != null) return compoundMatch.value.trim()

    val timeMatch = SHORT_TIME_UNIT_REGEX.find(text)
    if (timeMatch != null) return timeMatch.value.trim()

    val distanceMatch = SHORT_DISTANCE_REGEX.find(text)
    if (distanceMatch != null) return distanceMatch.value.trim()

    return null
}

private fun findShortTime(text: CharSequence?): String? {
    if (text.isNullOrBlank()) return null
    val match = CLOCK_TIME_REGEX.find(text) ?: return null
    return match.value
}
