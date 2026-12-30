package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ca.saboor.larpdot.service.CustomColorMode
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.CustomIslandSources
import ca.saboor.larpdot.service.CustomIslandTapAction
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.CustomTextAlignment
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.WidgetColorKey
import ca.saboor.larpdot.ui.components.RollingMarqueeText
import ca.saboor.larpdot.ui.components.isRollingCounterCandidate
import ca.saboor.larpdot.ui.components.RollingText
import ca.saboor.larpdot.ui.rememberWidgetCrop
import ca.saboor.larpdot.ui.components.WidgetPreviewSampler
import ca.saboor.larpdot.ui.components.resolveCustomIslandColor
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.delay

internal fun customIslandExpandedPadding(cameraClearance: Dp, spanFullIsland: Boolean = false, x: Dp = 8.dp, y: Dp = 8.dp) =
    PaddingValues(
        start = x,
        end = x,
        top = if (spanFullIsland) y else maxOf(y, cameraClearance),
        bottom = y,
    )

private fun customWingInnerInset(slot: CustomIslandSlot, hasText: Boolean = !slot.text.isNullOrBlank()): Dp =
    if (slot.widgetId == null && hasText) compactContentGap else 0.dp

internal fun resolveCustomWingText(slot: CustomIslandSlot, placeholderValues: Map<String, String>): String =
    customIslandText(slot.text.orEmpty(), placeholderValues)

internal fun CustomIslandSlot.withoutBlankWingText(placeholderValues: Map<String, String>): CustomIslandSlot =
    if (text != null && resolveCustomWingText(this, placeholderValues).isBlank()) copy(text = null) else this

@Composable
internal fun rememberVisibleCustomWings(island: CustomIsland?): CustomIsland? {
    if (island == null) return null
    val wings = listOf(island.left, island.right, island.expandedLeft, island.expandedRight)
    if (wings.none { it.text != null }) return island
    val values = if (wings.any { !it.text.isNullOrBlank() }) {
        rememberCustomIslandPlaceholderValues(island, customIslandSources(island), preview = false)
    } else emptyMap()
    return remember(island, values) {
        val left = island.left.withoutBlankWingText(values)
        val right = island.right.withoutBlankWingText(values)
        val expandedLeft = island.expandedLeft.withoutBlankWingText(values)
        val expandedRight = island.expandedRight.withoutBlankWingText(values)
        if (left == island.left && right == island.right &&
            expandedLeft == island.expandedLeft && expandedRight == island.expandedRight
        ) island else island.copy(left = left, right = right, expandedLeft = expandedLeft, expandedRight = expandedRight)
    }
}

internal fun customWingTextStyle(
    slot: CustomIslandSlot,
    baseStyle: TextStyle,
    compact: Boolean = true,
): TextStyle {
    val style = slot.textStyle
    val effectiveSize = if (compact) (style.size + 2).coerceAtLeast(14) else style.size
    val effectiveWeight = when {
        compact && style.bold -> FontWeight.ExtraBold
        compact -> FontWeight.Bold
        style.bold -> FontWeight.Bold
        else -> FontWeight.Medium
    }
    return baseStyle.copy(
        fontSize = effectiveSize.sp,
        lineHeight = (effectiveSize * 1.2f).sp,
        fontWeight = effectiveWeight,
        fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (style.underline) TextDecoration.Underline else TextDecoration.None,
        textAlign = when (style.alignment) {
            CustomTextAlignment.START -> TextAlign.Start
            CustomTextAlignment.CENTER -> TextAlign.Center
            CustomTextAlignment.END -> TextAlign.End
        },
    )
}

@Composable
internal fun compactCustomLabelStyle(slot: CustomIslandSlot, text: String, thickness: Dp): TextStyle =
    customWingTextStyle(slot, MaterialTheme.typography.labelMedium).forCompactLabel(text, thickness, LocalDensity.current)

@Composable
internal fun rememberMeasuredCustomWingTextWidth(
    slot: CustomIslandSlot?,
    placeholderValues: Map<String, String>,
    thickness: Dp,
): Dp? {
    if (slot == null || slot.widgetId != null || slot.text == null) return null
    val resolved = remember(slot.text, placeholderValues) {
        resolveCustomWingText(slot, placeholderValues)
    }
    if (resolved.isBlank()) return null
    return rememberCustomTextWidth(resolved, compactCustomLabelStyle(slot, resolved, thickness), autoCounter = true)
}

@Composable
private fun rememberCustomTextWidth(resolved: String, style: TextStyle, autoCounter: Boolean = false): Dp {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(resolved, style, density, textMeasurer, autoCounter) {
        val measuredPx = if (autoCounter && isRollingCounterCandidate(resolved)) {
            textMeasurer.compactCounterWidthPx(resolved, style)
        } else textMeasurer.measure(
            text = resolved,
            style = style,
            softWrap = false,
            maxLines = 1,
        ).size.width
        with(density) { measuredPx.toDp() + 1.dp }
    }
}

private val CustomIslandSlot.showsCompactGraphic: Boolean
    get() = widgetId == null && text.isNullOrBlank() && (image != null || icon != null)

internal val CustomIslandSlot.showsNotificationIcon: Boolean
    get() = showsCompactGraphic && image == CustomIslandImage.NOTIFICATION_ICON

internal fun CustomIslandSlot.compactIconSize(thickness: Dp): Dp =
    if (showsCompactGraphic && image != null) image.compactImageSize(thickness) else compactContentSize(thickness)

internal fun CustomIslandSlot.compactInset(thickness: Dp): Dp =
    compactEndInset(thickness, compactIconSize(thickness))

internal fun CustomIsland.compactInsets(thickness: Dp): CompactInsets =
    CompactInsets(left.compactInset(thickness), right.compactInset(thickness))

@Composable
private fun rememberNotificationIconWidth(island: CustomIsland, thickness: Dp): Dp {
    val size = compactContentSize(thickness)
    if (!island.left.showsNotificationIcon && !island.right.showsNotificationIcon) return size
    return rememberCustomIslandImageBitmap(CustomIslandImage.NOTIFICATION_ICON, customIslandSources(island))
        .compactIconWidth(size)
}

@Composable
private fun CustomIslandSlot.announcementStyle(range: IntRange?): TextStyle =
    if (range != null && widgetId == null && !text.isNullOrBlank()) {
        customWingTextStyle(this, MaterialTheme.typography.labelMedium)
    } else compactMusicWingTextStyle()

private fun CustomIslandSlot.announcementInsets(
    thickness: Dp, placement: CompactWingPlacement, leading: Boolean, notificationIconWidth: Dp,
): Dp {
    val graphic = when {
        showsNotificationIcon -> notificationIconWidth + 4.dp
        showsCompactGraphic -> compactIconSize(thickness) + 4.dp
        else -> 0.dp
    }
    val besideCutout = if (leading) CompactWingPlacement.TRAILING else CompactWingPlacement.LEADING
    val outer = if (placement != besideCutout) compactInset(thickness) else 0.dp
    val inner = if (placement == CompactWingPlacement.SPLIT) customWingInnerInset(this) else 0.dp
    return graphic + outer + inner
}

/** Measure the same insets, graphic and text that CustomIslandWings will place. */
@Composable
internal fun rememberCustomAnnouncementWings(
    island: CustomIsland,
    announcement: CompactAnnouncementText,
    thickness: Dp,
    compactExtra: Dp,
    placement: CompactWingPlacement,
): CompactMediaWings {
    val split = placement == CompactWingPlacement.SPLIT
    val iconWidth = rememberNotificationIconWidth(island, thickness)
    val idle = if (split) {
        val wing = compactExtra.value / 2f
        CompactMediaWings(wing, wing)
    } else rememberCustomCornerWings(island, thickness, placement)

    @Composable
    fun wing(slot: CustomIslandSlot, label: String, range: IntRange?, idleWidth: Float, leading: Boolean): Float {
        if (label.isBlank()) return idleWidth
        val text = rememberCustomTextWidth(label, slot.announcementStyle(range))
        return (text + slot.announcementInsets(thickness, placement, leading, iconWidth)).value
    }

    return CompactMediaWings(
        wing(island.left, announcement.leadingText, announcement.leadingRange, idle.leadingDp, leading = true),
        wing(island.right, announcement.trailingText, announcement.trailingRange, idle.trailingDp, leading = false),
    )
}

@Composable
internal fun rememberCustomIslandCompactExtra(
    island: CustomIsland?,
    thickness: Dp,
    preview: Boolean = false,
    placeholderValues: Map<String, String>? = null,
): Dp {
    if (island == null) return 0.dp
    val hasTextWings = (island.left.widgetId == null && island.left.text != null) ||
        (island.right.widgetId == null && island.right.text != null)
    val resolvedPlaceholders = placeholderValues ?: if (hasTextWings) {
        val sources = customIslandSources(island)
        rememberCustomIslandPlaceholderValues(island, sources, preview = preview)
    } else {
        emptyMap()
    }
    val leftTextWidth = rememberMeasuredCustomWingTextWidth(island.left, resolvedPlaceholders, thickness)
    val rightTextWidth = rememberMeasuredCustomWingTextWidth(island.right, resolvedPlaceholders, thickness)
    return customIslandCompactExtra(island, thickness, leftTextWidth, rightTextWidth, rememberNotificationIconWidth(island, thickness))
}

@Composable
internal fun rememberCustomCornerWings(
    island: CustomIsland,
    thickness: Dp,
    placement: CompactWingPlacement,
): CompactMediaWings {
    val placeholders = if (island.left.text != null || island.right.text != null) {
        rememberCustomIslandPlaceholderValues(island, customIslandSources(island), preview = false)
    } else emptyMap()
    val leftText = rememberMeasuredCustomWingTextWidth(island.left, placeholders, thickness)
    val rightText = rememberMeasuredCustomWingTextWidth(island.right, placeholders, thickness)
    val iconWidth = rememberNotificationIconWidth(island, thickness)
    val left = customSlotWingWidth(
        island.left, thickness, leftText, notificationIconWidth = iconWidth,
        padOuter = placement != CompactWingPlacement.TRAILING,
        padInner = placement == CompactWingPlacement.SPLIT,
    )
    val right = customSlotWingWidth(
        island.right, thickness, rightText, notificationIconWidth = iconWidth,
        padOuter = placement != CompactWingPlacement.LEADING,
        padInner = placement == CompactWingPlacement.SPLIT,
    )
    val leading = if (!island.left.hasContent && !island.right.hasContent) {
        compactContentSize(thickness) + if (placement != CompactWingPlacement.TRAILING) {
            compactOuterInset(thickness)
        } else 0.dp
    } else left
    return CompactMediaWings(leading.value, right.value)
}

internal fun customSlotWingWidth(
    slot: CustomIslandSlot,
    thickness: Dp,
    measuredTextWidth: Dp? = null,
    padOuter: Boolean = true,
    padInner: Boolean = true,
    notificationIconWidth: Dp = compactContentSize(thickness),
): Dp {
    if (!slot.hasContent && measuredTextWidth == null) return 0.dp
    val hasText = slot.widgetId == null && (measuredTextWidth != null || !slot.text.isNullOrBlank())
    val contentWidth = when {
        slot.widgetId != null -> slot.width.dp
        measuredTextWidth != null -> measuredTextWidth
        !slot.text.isNullOrBlank() -> slot.width.dp
        slot.showsNotificationIcon -> notificationIconWidth
        else -> slot.compactIconSize(thickness)
    }
    val outer = if (padOuter) slot.compactInset(thickness) else 0.dp
    val inner = if (padInner) customWingInnerInset(slot, hasText) else 0.dp
    return contentWidth + outer + inner
}

@Composable
internal fun rememberCustomIslandCompactLeadingWing(
    island: CustomIsland?,
    thickness: Dp,
    preview: Boolean = false,
    placeholderValues: Map<String, String>? = null,
): Dp {
    if (island == null || !island.left.hasContent) return 0.dp
    val hasLeftText = island.left.widgetId == null && island.left.text != null
    val resolvedPlaceholders = placeholderValues ?: if (hasLeftText) {
        val sources = customIslandSources(island)
        rememberCustomIslandPlaceholderValues(island, sources, preview = preview)
    } else {
        emptyMap()
    }
    val leftTextWidth = rememberMeasuredCustomWingTextWidth(island.left, resolvedPlaceholders, thickness)
    return customSlotWingWidth(island.left, thickness, leftTextWidth,
        notificationIconWidth = rememberNotificationIconWidth(island, thickness))
}

internal fun customIslandCompactExtra(
    island: CustomIsland?,
    thickness: Dp,
    leftTextWidth: Dp? = null,
    rightTextWidth: Dp? = null,
    notificationIconWidth: Dp = compactContentSize(thickness),
): Dp {
    if (island == null) return 0.dp
    val left = customSlotWingWidth(island.left, thickness, leftTextWidth, notificationIconWidth = notificationIconWidth)
    val right = customSlotWingWidth(island.right, thickness, rightTextWidth, notificationIconWidth = notificationIconWidth)
    val fallback = compactContentSize(thickness) + compactOuterInset(thickness)
    return (if (left == 0.dp && right == 0.dp) fallback else maxOf(left, right)) * 2
}

@Composable
internal fun announcementContainsRightWing(island: CustomIsland?, announcement: CompactAnnouncementText): Boolean {
    if (island == null || !island.left.hasContent || island.right.widgetId != null || island.right.text.isNullOrBlank()) {
        return false
    }
    val range = announcement.trailingRange ?: return false
    val values = rememberCustomIslandPlaceholderValues(island, customIslandSources(island), preview = false)
    return resolveCustomWingText(island.right, values) == announcement.trailingText.substring(range)
}

@Composable
internal fun rememberSecondaryCustomWings(island: CustomIsland?, thickness: Dp): CompactMediaWings? {
    if (island == null || !island.left.hasContent || !island.right.hasContent) return null
    val placeholders = if (island.left.text != null || island.right.text != null) {
        rememberCustomIslandPlaceholderValues(island, customIslandSources(island), preview = false)
    } else emptyMap()
    return secondaryCustomWings(
        island, thickness,
        rememberMeasuredCustomWingTextWidth(island.left, placeholders, thickness),
        rememberMeasuredCustomWingTextWidth(island.right, placeholders, thickness),
        rememberNotificationIconWidth(island, thickness),
    )
}

internal fun secondaryCustomWings(
    island: CustomIsland,
    thickness: Dp,
    leftTextWidth: Dp? = null,
    rightTextWidth: Dp? = null,
    notificationIconWidth: Dp = compactContentSize(thickness),
): CompactMediaWings? {
    if (!island.left.hasContent || !island.right.hasContent) return null
    fun width(slot: CustomIslandSlot, text: Dp?) = customSlotWingWidth(
        slot, thickness, text, padOuter = false, padInner = false, notificationIconWidth = notificationIconWidth,
    ).value.coerceIn(1f, 96f)
    return CompactMediaWings(width(island.left, leftTextWidth), width(island.right, rightTextWidth))
}

internal val CustomIslandIcon.image: ImageVector
    get() = when (this) {
        CustomIslandIcon.APPS -> LarpIcons.Apps
        CustomIslandIcon.MUSIC -> LarpIcons.MusicNote
        CustomIslandIcon.FLASHLIGHT -> LarpIcons.FlashlightOn
        CustomIslandIcon.BATTERY -> LarpIcons.BatteryChargingFull
        CustomIslandIcon.HEADPHONES -> LarpIcons.Headphones
        CustomIslandIcon.TIMER -> LarpIcons.Timer
        CustomIslandIcon.CALL -> LarpIcons.Call
        CustomIslandIcon.STAR -> LarpIcons.StarBorder
        CustomIslandIcon.NAVIGATION -> LarpIcons.Navigation
        CustomIslandIcon.NOTIFICATIONS -> LarpIcons.Notifications
        CustomIslandIcon.HOME -> LarpIcons.Home
        CustomIslandIcon.PHOTO -> LarpIcons.PhotoLibrary
        CustomIslandIcon.ANDROID -> LarpIcons.Android
        CustomIslandIcon.AUDIO_TRACK -> LarpIcons.Audiotrack
        CustomIslandIcon.BATTERY_ALERT -> LarpIcons.BatteryAlert
        CustomIslandIcon.BATTERY_SAVER -> LarpIcons.BatterySaver
        CustomIslandIcon.BLUETOOTH -> LarpIcons.Bluetooth
        CustomIslandIcon.BRIGHTNESS -> LarpIcons.BrightnessMedium
        CustomIslandIcon.BUBBLES -> LarpIcons.BubbleChart
        CustomIslandIcon.BUG -> LarpIcons.BugReport
        CustomIslandIcon.CAR -> LarpIcons.DirectionsCar
        CustomIslandIcon.HOURGLASS -> LarpIcons.HourglassEmpty
        CustomIslandIcon.DOWNLOAD -> LarpIcons.Download
        CustomIslandIcon.EARBUDS -> LarpIcons.Earbuds
        CustomIslandIcon.GAME -> LarpIcons.SportsEsports
        CustomIslandIcon.HEARING -> LarpIcons.Hearing
        CustomIslandIcon.KEYBOARD -> LarpIcons.Keyboard
        CustomIslandIcon.LAPTOP -> LarpIcons.Laptop
        CustomIslandIcon.LAYERS -> LarpIcons.Layers
        CustomIslandIcon.LOCK -> LarpIcons.Lock
        CustomIslandIcon.MIC -> LarpIcons.HeadsetMic
        CustomIslandIcon.MOUSE -> LarpIcons.Mouse
        CustomIslandIcon.PALETTE -> LarpIcons.Palette
        CustomIslandIcon.PAUSE -> LarpIcons.Pause
        CustomIslandIcon.PHONE -> LarpIcons.PhoneAndroid
        CustomIslandIcon.PIN -> LarpIcons.PushPin
        CustomIslandIcon.PLAY -> LarpIcons.PlayArrow
        CustomIslandIcon.POWER -> LarpIcons.PowerSettingsNew
        CustomIslandIcon.SCREENSHOT -> LarpIcons.Screenshot
        CustomIslandIcon.SEARCH -> LarpIcons.Search
        CustomIslandIcon.SECURITY -> LarpIcons.Security
        CustomIslandIcon.SETTINGS -> LarpIcons.Settings
        CustomIslandIcon.SHARE -> LarpIcons.Share
        CustomIslandIcon.SHUFFLE -> LarpIcons.Shuffle
        CustomIslandIcon.SPEAKER -> LarpIcons.Speaker
        CustomIslandIcon.SPEED -> LarpIcons.Speed
        CustomIslandIcon.SUN -> LarpIcons.WbSunny
        CustomIslandIcon.TV -> LarpIcons.Tv
        CustomIslandIcon.UPLOAD -> LarpIcons.Upload
        CustomIslandIcon.USB -> LarpIcons.Usb
        CustomIslandIcon.VIBRATION -> LarpIcons.Vibration
        CustomIslandIcon.VOLUME -> LarpIcons.VolumeUp
        CustomIslandIcon.VOLUME_OFF -> LarpIcons.VolumeOff
        CustomIslandIcon.WATCH -> LarpIcons.Watch
        CustomIslandIcon.WAVEFORM -> LarpIcons.GraphicEq
    }

internal enum class CustomWingSide { LEFT, RIGHT }

internal data class CustomWingMorphLinks(
    val leftCompactTarget: CustomWingSide? = null,
    val rightCompactTarget: CustomWingSide? = null,
)

internal fun CustomIslandSlot.hasSameWingContentAs(other: CustomIslandSlot): Boolean =
    (icon != null && icon == other.icon) ||
        (image != null && image == other.image) ||
        (!text.isNullOrBlank() && text == other.text)

internal fun resolveCustomWingMorphLinks(
    island: CustomIsland?,
    fromSecondaryBubble: Boolean,
): CustomWingMorphLinks {
    if (island == null || island.isSwipeDownOnly) return CustomWingMorphLinks()
    if (fromSecondaryBubble) {
        val secondarySource = listOf(CustomWingSide.LEFT to island.left, CustomWingSide.RIGHT to island.right)
            .firstOrNull { (_, slot) -> slot.icon != null || slot.image != null || !slot.text.isNullOrBlank() }
            ?: return CustomWingMorphLinks()
        val target = when {
            secondarySource.second.hasSameWingContentAs(island.expandedLeft) -> CustomWingSide.LEFT
            secondarySource.second.hasSameWingContentAs(island.expandedRight) -> CustomWingSide.RIGHT
            else -> null
        }
        return when (secondarySource.first) {
            CustomWingSide.LEFT -> CustomWingMorphLinks(leftCompactTarget = target)
            CustomWingSide.RIGHT -> CustomWingMorphLinks(rightCompactTarget = target)
        }
    }
    var leftTarget = if (island.left.hasSameWingContentAs(island.expandedLeft)) CustomWingSide.LEFT else null
    var rightTarget = if (island.right.hasSameWingContentAs(island.expandedRight)) CustomWingSide.RIGHT else null
    if (leftTarget == null && rightTarget != CustomWingSide.RIGHT && island.left.hasSameWingContentAs(island.expandedRight)) {
        leftTarget = CustomWingSide.RIGHT
    }
    if (rightTarget == null && leftTarget != CustomWingSide.LEFT && island.right.hasSameWingContentAs(island.expandedLeft)) {
        rightTarget = CustomWingSide.LEFT
    }
    return CustomWingMorphLinks(leftCompactTarget = leftTarget, rightCompactTarget = rightTarget)
}

@Composable
internal fun CustomWingText(
    slot: CustomIslandSlot,
    placeholderValues: Map<String, String>,
    maxLines: Int,
    modifier: Modifier = Modifier,
    dominantColor: Color? = null,
    compactThickness: Dp? = null,
) {
    val resolved = remember(slot.text, placeholderValues) { resolveCustomWingText(slot, placeholderValues) }
    if (resolved.isBlank()) return
    val textColor = resolveCustomIslandColor(slot.textStyle.colorChoice, MaterialTheme.colorScheme.primary, dominantColor)
    val resolvedStyle = if (compactThickness != null) compactCustomLabelStyle(slot, resolved, compactThickness)
        else customWingTextStyle(slot, MaterialTheme.typography.labelMedium, compact = false)
    if (maxLines == 1) {
        RollingMarqueeText(
            text = resolved,
            style = resolvedStyle,
            color = textColor,
            textAlign = resolvedStyle.textAlign,
            fadeWidth = 6.dp,
            fillWidth = false,
            minFontSize = 10.5.sp,
            autoOdometer = true,
            shrinkPercentSymbol = resolved.contains('%'),
            modifier = modifier.morphingIslandText(resolved),
        )
    } else {
        RollingText(
            text = resolved,
            maxLines = maxLines,
            softWrap = true,
            overflow = TextOverflow.Ellipsis,
            style = resolvedStyle,
            color = textColor,
            textAlign = resolvedStyle.textAlign,
            modifier = modifier.morphingIslandText(resolved),
        )
    }
}

@Composable
internal fun CustomIslandCompactContent(
    island: CustomIsland,
    thickness: Dp,
    isLandscape: Boolean,
    trailingWingFraction: Float,
    leftAnchor: IslandElementAnchor? = null,
    rightAnchor: IslandElementAnchor? = null,
    announcement: CompactAnnouncementText? = null,
    announcementWings: CompactMediaWings? = null,
    cutoutSpan: Dp = thickness,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    wingGap: Dp = 0.dp,
) {
    val iconSize = compactContentSize(thickness)
    val announcementAlpha by animateFloatAsState(
        targetValue = if (announcement != null) 1f else 0f,
        animationSpec = ca.saboor.larpdot.ui.theme.LarpMotion.fade(220),
        label = "custom_announcement_alpha",
    )
    var lastAnnouncement by remember(island.id) { mutableStateOf(announcement) }
    if (announcement != null) lastAnnouncement = announcement
    val activeAnnouncement = announcement ?: lastAnnouncement
    val hasCaptureReveal = activeAnnouncement?.let { it.titleRange != null || it.subtitleRange != null } == true
    val captureReveal = rememberCaptureReveal(island.id, announcement != null && hasCaptureReveal)
    val showAnnouncement = (!isLandscape || hasCaptureReveal) &&
        activeAnnouncement != null &&
        if (hasCaptureReveal) announcement != null || captureReveal > 0.01f else announcementAlpha > 0.01f
    val notificationWidth = if (showAnnouncement) rememberNotificationIconWidth(island, thickness) else iconSize
    val needsDominant = showAnnouncement ||
        island.left.iconColor.mode == CustomColorMode.DOMINANT ||
        island.right.iconColor.mode == CustomColorMode.DOMINANT ||
        island.left.textStyle.colorMode == CustomColorMode.DOMINANT ||
        island.right.textStyle.colorMode == CustomColorMode.DOMINANT
    val needsSources = needsDominant || island.left.image != null || island.right.image != null ||
        island.left.text != null || island.right.text != null
    val sources = if (needsSources) customIslandSources(island) else null
    val dominantColor = if (needsDominant) rememberCustomIslandDominantColor(island, sources).first else null
    val placeholderValues = if (sources != null && (island.left.text != null || island.right.text != null)) {
        rememberCustomIslandPlaceholderValues(island, sources, preview = false)
    } else emptyMap()
    val appOverride = island.tapAppPackage.takeIf { island.tapAction == CustomIslandTapAction.OPEN_APP }
    val accentColor = dominantColor ?: MaterialTheme.colorScheme.primary
    CustomIslandWings(
        diameter = thickness,
        island = island,
        wingPlacement = wingPlacement,
        wingGap = wingGap,
        cutoutSpan = cutoutSpan,
        modifier = if (isLandscape) Modifier.verticalActivityLabel() else Modifier,
        trailingWingFraction = if (isLandscape && wingPlacement == CompactWingPlacement.SPLIT) 0.5f else trailingWingFraction,
        left = {
            if (showAnnouncement && activeAnnouncement.leadingText.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (island.left.showsCompactGraphic) {
                        CustomIslandWing(island.left, thickness, sources, placeholderValues, appOverride, dominantColor, leftAnchor)
                    }
                    val leadingRange = activeAnnouncement.leadingRange
                    AnnouncementRevealText(
                        text = activeAnnouncement.leadingText,
                        color = activeAnnouncement.leadingColor(accentColor),
                        style = island.left.announcementStyle(leadingRange),
                        highlightRange = leadingRange,
                        targetWidth = announcementWings?.let {
                            it.leadingDp.dp - island.left.announcementInsets(thickness, wingPlacement, true, notificationWidth)
                        },
                        reveal = if (leadingRange != null) captureReveal else announcementAlpha,
                        textAlign = TextAlign.End,
                        fadeWidth = 6.dp,
                        initialDelayMillis = 600,
                        repeatDelayMillis = 1000,
                        velocity = 35.dp,
                        minFontSize = 10.5.sp,
                        isExiting = announcement == null,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else if (island.left.hasContent) {
                CustomIslandWing(island.left, thickness, sources, placeholderValues, appOverride, dominantColor, leftAnchor)
            } else if (!island.right.hasContent) {
                Icon(LarpIcons.Apps, contentDescription = island.name.ifBlank { "Custom island" }, modifier = Modifier.size(iconSize))
            }
        },
        right = {
            if (showAnnouncement && activeAnnouncement.trailingText.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val trailingRange = activeAnnouncement.trailingRange
                    AnnouncementRevealText(
                        text = activeAnnouncement.trailingText,
                        color = activeAnnouncement.trailingColor(accentColor),
                        style = island.right.announcementStyle(trailingRange),
                        highlightRange = trailingRange,
                        targetWidth = announcementWings?.let {
                            it.trailingDp.dp - island.right.announcementInsets(thickness, wingPlacement, false, notificationWidth)
                        },
                        reveal = if (trailingRange != null) captureReveal else announcementAlpha,
                        textAlign = TextAlign.Start,
                        fadeWidth = 6.dp,
                        initialDelayMillis = 600,
                        repeatDelayMillis = 1000,
                        velocity = 35.dp,
                        minFontSize = 10.5.sp,
                        isExiting = announcement == null,
                        modifier = Modifier.weight(1f),
                    )
                    if (island.right.showsCompactGraphic) {
                        CustomIslandWing(island.right, thickness, sources, placeholderValues, appOverride, dominantColor, rightAnchor)
                    }
                }
            } else {
                CustomIslandWing(island.right, thickness, sources, placeholderValues, appOverride, dominantColor, rightAnchor)
            }
        },
    )
}

@Composable
internal fun CustomIslandWings(
    diameter: Dp,
    island: CustomIsland,
    modifier: Modifier = Modifier,
    trailingWingFraction: Float = 0.5f,
    cutoutSpan: Dp = diameter,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    wingGap: Dp = 0.dp,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val leftHasText = island.left.widgetId == null && island.left.text != null
            val rightHasText = island.right.widgetId == null && island.right.text != null
            val leadingWeight = (1f - trailingWingFraction).coerceIn(0f, 1f)
            val trailingWeight = trailingWingFraction.coerceIn(0f, 1f)
            val wingsTogether = wingPlacement != CompactWingPlacement.SPLIT &&
                leadingWeight > 0.001f && trailingWeight > 0.001f
            if (wingPlacement == CompactWingPlacement.TRAILING) Spacer(Modifier.width(cutoutSpan))
            if (leadingWeight > 0.001f) {
                Box(
                    Modifier.weight(leadingWeight).fillMaxHeight()
                        .swipeAnchoredWing(wingPlacement, trailing = false)
                        .padding(
                            start = if (wingPlacement == CompactWingPlacement.TRAILING) 0.dp
                                else island.left.compactInset(diameter),
                            end = if (wingPlacement != CompactWingPlacement.SPLIT) 0.dp else customWingInnerInset(island.left, leftHasText),
                        ),
                    contentAlignment = if (wingsTogether) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    left()
                }
            }
            Spacer(Modifier.width(if (wingPlacement == CompactWingPlacement.SPLIT) cutoutSpan else wingGap))
            if (trailingWeight > 0.001f) {
                Box(
                    Modifier.weight(trailingWeight).fillMaxHeight()
                        .swipeAnchoredWing(wingPlacement, trailing = true)
                        .padding(
                            start = if (wingPlacement != CompactWingPlacement.SPLIT) 0.dp else customWingInnerInset(island.right, rightHasText),
                            end = if (wingPlacement == CompactWingPlacement.LEADING) 0.dp
                                else island.right.compactInset(diameter),
                        ),
                    contentAlignment = if (wingsTogether) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    right()
                }
            }
            if (wingPlacement == CompactWingPlacement.LEADING) Spacer(Modifier.width(cutoutSpan))
        }
    }
}

@Composable
internal fun CustomIslandWing(
    slot: CustomIslandSlot,
    thickness: Dp,
    sources: CustomIslandSources?,
    placeholderValues: Map<String, String>,
    appOverride: String?,
    dominantColor: Color? = null,
    anchor: IslandElementAnchor? = null,
) {
    val widget = slot.widgetId
    val iconSize = compactContentSize(thickness)
    val iconTint = resolveCustomIslandColor(slot.iconColor, MaterialTheme.colorScheme.primary, dominantColor)
    if (widget != null) {
        Box(Modifier.height(iconSize), contentAlignment = Alignment.Center) {
            CustomIslandWidget(widget, interactive = false, modifier = Modifier.width(slot.width.dp).fillMaxHeight(),
                colorKey = slot.colorKey)
        }
    } else if (!slot.text.isNullOrBlank()) {
        CustomWingText(
            compactThickness = thickness,
            slot = slot,
            placeholderValues = placeholderValues,
            maxLines = 1,
            dominantColor = dominantColor,
            modifier = Modifier.morphingElement(anchor.takeIf { LocalIslandTextMotion.current == null }),
        )
    } else if (slot.image != null && sources != null) {
        CustomIslandImageContent(
            slot.image,
            sources,
            Modifier.morphingElement(anchor),
            compactThickness = thickness,
            preview = false,
            appOverride = appOverride,
            tint = if (slot.image == CustomIslandImage.NOTIFICATION_ICON) iconTint else null,
        )
    } else if (slot.icon != null) {
        Icon(
            slot.icon.image,
            contentDescription = slot.icon.label,
            tint = iconTint,
            modifier = Modifier.size(iconSize).morphingElement(anchor),
        )
    }
}

@Composable
internal fun CustomExpandedWingIcon(
    slot: CustomIslandSlot,
    sources: CustomIslandSources?,
    appOverride: String?,
    preview: Boolean,
    modifier: Modifier = Modifier,
    placeholderValues: Map<String, String> = emptyMap(),
    dominantColor: Color? = null,
    anchor: IslandElementAnchor? = null,
) {
    val iconModifier = modifier.size(44.dp).morphingElement(anchor)
    val iconTint = resolveCustomIslandColor(slot.iconColor, MaterialTheme.colorScheme.primary, dominantColor)
    when {
        !slot.text.isNullOrBlank() -> CustomWingText(
            slot = slot,
            placeholderValues = placeholderValues,
            maxLines = 2,
            dominantColor = dominantColor,
            modifier = modifier.padding(horizontal = 2.dp)
                .morphingElement(anchor.takeIf { LocalIslandTextMotion.current == null }),
        )
        slot.image != null && sources != null -> CustomIslandImageContent(
            source = slot.image,
            sources = sources,
            modifier = iconModifier,
            preview = preview,
            appOverride = appOverride,
            tint = if (slot.image == CustomIslandImage.NOTIFICATION_ICON) iconTint else null,
        )
        slot.icon != null -> Icon(
            imageVector = slot.icon.image,
            contentDescription = slot.icon.label,
            tint = iconTint,
            modifier = iconModifier,
        )
        preview -> Icon(
            imageVector = LarpIcons.Add,
            contentDescription = "Empty",
            tint = MaterialTheme.colorScheme.outline,
            modifier = modifier.size(22.dp),
        )
    }
}

@Composable
internal fun ExpandedCustomIslandContent(
    island: CustomIsland,
    topInset: Dp,
    interactive: Boolean,
    modifier: Modifier = Modifier,
    cameraCoverStyle: OverlayPreferences.CameraCoverStyle = OverlayPreferences.cameraCoverStyleFlow.collectAsState().value,
    cutoutCenterX: Dp = 0.dp,
    cutoutCenterY: Dp = 0.dp,
    cutoutDiameterDp: Dp = 0.dp,
    backgroundOpacity: Float = rememberExpandedBackgroundOpacity(),
    leftWingAnchor: IslandElementAnchor? = null,
    rightWingAnchor: IslandElementAnchor? = null,
    leftWingWidth: Dp = Dp.Unspecified,
    rightWingWidth: Dp = Dp.Unspecified,
    contentBelowWings: Boolean = false,
    backgroundShape: Shape = RectangleShape,
    onRequestKeyboardFocus: (Boolean) -> Unit = {},
    onCampfireLaunch: () -> Unit = {},
    campfireSearch: CampfireAppSearch? = null,
    campfireViewport: State<CampfireViewport>? = null,
    pagerState: androidx.compose.foundation.pager.PagerState? = null,
    allowScrolling: Boolean = interactive,
    drawBackground: Boolean = true,
) {
    val slot = island.main
    val hasWingIcons = island.expandedLeft.hasContent || island.expandedRight.hasContent
    val hasBackground = drawBackground && island.backgroundStyle != OverlayPreferences.ExpandedBackgroundStyle.NONE
    val needsDominant = (hasBackground && island.effectiveBackgroundImage == CustomIslandImage.NOTIFICATION_ICON) ||
        island.expandedLeft.iconColor.mode == CustomColorMode.DOMINANT ||
        island.expandedRight.iconColor.mode == CustomColorMode.DOMINANT ||
        island.expandedLeft.textStyle.colorMode == CustomColorMode.DOMINANT ||
        island.expandedRight.textStyle.colorMode == CustomColorMode.DOMINANT
    val needsSources = hasBackground || needsDominant ||
        island.expandedLeft.image != null || island.expandedRight.image != null ||
        island.expandedLeft.text != null || island.expandedRight.text != null
    val sources = if (needsSources) customIslandSources(island) else null
    val dominantColor = if (needsDominant) rememberCustomIslandDominantColor(island, sources).first else null

    Box(modifier = modifier.fillMaxWidth()) {
        if (hasBackground && sources != null) {
            CustomIslandExpandedBackground(
                island = island,
                sources = sources,
                backgroundOpacity = backgroundOpacity,
                preview = false,
                dominantColor = dominantColor,
                modifier = Modifier.matchParentSize().clip(backgroundShape),
            )
        }
        if (cutoutDiameterDp > 0.dp) {
            CameraCover(
                style = cameraCoverStyle,
                centerX = cutoutCenterX,
                centerY = cutoutCenterY,
                diameter = cutoutDiameterDp,
                modifier = Modifier.matchParentSize().clip(backgroundShape),
            )
        }
        CustomIslandPages(island, allowScrolling, pagerState, search = campfireSearch,
            modifier = campfirePageModifier(campfireViewport)) { pageId, currentPage ->
            val showCampfire = island.usesCampfire && pageId.isEmpty()
            val components = island.componentsOnPage(pageId)
            CampfireLayout(showCampfire, topInset, interactive && currentPage, keyboardFocus = onRequestKeyboardFocus,
                viewport = campfireViewport, onLaunch = onCampfireLaunch, search = campfireSearch.takeIf { showCampfire }, slot = slot) { componentInset ->
                if (showCampfire && !hasWingIcons && components.isEmpty()) return@CampfireLayout
                if (!hasWingIcons) {
                    CustomExpandedComponents(
                        island,
                        Modifier.fillMaxWidth().then(if (showCampfire) Modifier else Modifier.padding(
                            customIslandExpandedPadding(componentInset, slot.spanFullIsland, slot.paddingX.dp, slot.paddingY.dp))),
                        interactive,
                        preview = false,
                        pageId = pageId,
                        allowScrolling = allowScrolling,
                    )
                } else {
                    val placeholderValues = if (sources != null && (island.expandedLeft.text != null || island.expandedRight.text != null)) {
                        rememberCustomIslandPlaceholderValues(island, sources, preview = false)
                    } else emptyMap()
                    val appOverride = island.tapAppPackage.takeIf { island.tapAction == CustomIslandTapAction.OPEN_APP }
                    @Composable
                    fun Wing(wing: CustomIslandSlot, width: Dp, anchor: IslandElementAnchor?) {
                        val wingModifier = when {
                            width.isSpecified -> Modifier.width(width)
                            wing.text != null -> Modifier.widthIn(min = 24.dp, max = 140.dp)
                            else -> Modifier.width(48.dp)
                        }
                        Box(wingModifier.islandSpread(), contentAlignment = Alignment.Center) {
                            CustomExpandedWingIcon(
                                slot = wing,
                                sources = sources,
                                appOverride = appOverride,
                                preview = false,
                                placeholderValues = placeholderValues,
                                dominantColor = dominantColor,
                                anchor = anchor,
                            )
                        }
                    }

                    CustomExpandedWingLayout(
                        slot = slot,
                        topInset = componentInset,
                        contentBelowWings = contentBelowWings,
                        scrollsWithCampfire = showCampfire,
                        leftWing = if (island.expandedLeft.hasContent) {
                            { Wing(island.expandedLeft, leftWingWidth, leftWingAnchor) }
                        } else null,
                        rightWing = if (island.expandedRight.hasContent) {
                            { Wing(island.expandedRight, rightWingWidth, rightWingAnchor) }
                        } else null,
                    ) { centerModifier ->
                        if (components.isNotEmpty()) {
                            CustomExpandedComponents(island, centerModifier, interactive, preview = false, pageId = pageId,
                                allowScrolling = allowScrolling)
                        } else {
                            Spacer(centerModifier)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CustomExpandedWingLayout(
    slot: CustomIslandSlot,
    topInset: Dp,
    contentBelowWings: Boolean,
    scrollsWithCampfire: Boolean,
    leftWing: (@Composable () -> Unit)?,
    rightWing: (@Composable () -> Unit)?,
    content: @Composable (Modifier) -> Unit,
) {
    val paddingX = if (scrollsWithCampfire) 0.dp else slot.paddingX.dp
    val paddingY = if (scrollsWithCampfire) 0.dp else slot.paddingY.dp
    val wingTop = if (slot.spanFullIsland) 0.dp else paddingY
    val centerTop = if (slot.spanFullIsland) 0.dp else maxOf(paddingY, topInset)
    val bodyModifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(
        start = paddingX,
        end = paddingX,
        top = if (slot.spanFullIsland) paddingY else 0.dp,
        bottom = paddingY,
    )

    @Composable
    fun WingRow(modifier: Modifier, inline: Boolean) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(expandedCustomWingSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leftWing != null) Box(Modifier.padding(top = wingTop)) { leftWing() }
            if (inline) content(Modifier.weight(1f).padding(top = centerTop))
            else Spacer(Modifier.weight(1f).heightIn(min = centerTop))
            if (rightWing != null) Box(Modifier.padding(top = wingTop)) { rightWing() }
        }
    }

    if (contentBelowWings) {
        Column(bodyModifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WingRow(Modifier, inline = false)
            content(if (scrollsWithCampfire) Modifier.fillMaxWidth() else Modifier.weight(1f, fill = false).fillMaxWidth())
        }
    } else {
        WingRow(bodyModifier, inline = true)
    }
}

@Composable
internal fun CustomIslandWidget(
    widgetId: Int,
    interactive: Boolean,
    modifier: Modifier,
    colorKey: WidgetColorKey?,
    sampler: WidgetPreviewSampler? = null,
    updateProviderSize: Boolean = true,
) {
    key(widgetId) {
        val info = remember(widgetId) { CustomIslandWidgets.info(widgetId) }
        if (info == null) {
            sampler?.hostView = null
            Box(modifier, contentAlignment = Alignment.Center) {
                if (interactive) Text("Widget unavailable", style = MaterialTheme.typography.labelMedium)
                else Icon(LarpIcons.Apps, contentDescription = "Widget unavailable", modifier = Modifier.size(16.dp))
            }
        } else {
            val density = LocalDensity.current
            var measuredSize by remember { mutableStateOf(IntSize.Zero) }
            DisposableEffect(widgetId) {
                CustomIslandWidgets.startShowing()
                onDispose { CustomIslandWidgets.stopShowing() }
            }
            if (updateProviderSize) {
                LaunchedEffect(widgetId, measuredSize, density) {
                    if (measuredSize == IntSize.Zero) return@LaunchedEffect
                    // Providers only need the settled widget dimensions, even as the island animates.
                    delay(120)
                    CustomIslandWidgets.updateSize(
                        widgetId,
                        with(density) { measuredSize.width.toDp().value },
                        with(density) { measuredSize.height.toDp().value },
                    )
                }
            }
            // The eyedropper samples the original widget in full-frame coordinates.
            val crop = rememberWidgetCrop(colorKey.takeIf { sampler == null })
            val hostSize = modifier.onSizeChanged { measuredSize = it }
            AndroidView(
                factory = { viewContext ->
                    val hostContext = if (interactive) viewContext else viewContext.applicationContext
                    CustomIslandWidgets.createView(hostContext, widgetId, info).also {
                        sampler?.hostView = it
                    }
                },
                modifier = crop?.viewport(hostSize) ?: hostSize,
                update = { widget ->
                    sampler?.hostView = widget
                    widget.interactive = interactive
                    widget.setColorKey(colorKey, crop)
                },
                onRelease = { widget ->
                    widget.setColorKey(null, null)
                    CustomIslandWidgets.releaseView(widgetId, widget)
                    if (sampler?.hostView === widget) {
                        sampler.hostView = null
                        sampler.releaseSnapshot()
                    }
                },
            )
        }
    }
}
