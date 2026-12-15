package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.ceil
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
import ca.saboor.larpdot.service.CustomIslandWidgetView
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.CustomTextAlignment
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.WidgetColorKey
import ca.saboor.larpdot.ui.components.MarqueeText
import ca.saboor.larpdot.ui.components.RollingMarqueeText
import ca.saboor.larpdot.ui.components.RollingText
import ca.saboor.larpdot.ui.rememberWidgetCrop
import ca.saboor.larpdot.ui.components.WidgetPreviewSampler
import ca.saboor.larpdot.ui.components.resolveCustomIslandColor
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.delay

internal val customWidgetWingInset = 4.dp

internal fun customIslandExpandedPadding(cameraClearance: Dp, spanFullIsland: Boolean = false, x: Dp = 8.dp, y: Dp = 8.dp) =
    PaddingValues(
        start = x,
        end = x,
        top = if (spanFullIsland) y else maxOf(y, cameraClearance),
        bottom = y,
    )

private val customTextWingInset = 10.dp
private val customTextWingInnerInset = 4.dp

private fun customWingOuterInset(slot: CustomIslandSlot, thickness: Dp, hasText: Boolean = !slot.text.isNullOrBlank()): Dp = when {
    slot.widgetId != null -> customWidgetWingInset
    hasText -> customTextWingInset
    else -> compactEndInset(thickness, secondaryBubbleIconSize(thickness))
}

private fun customWingInnerInset(slot: CustomIslandSlot, hasText: Boolean = !slot.text.isNullOrBlank()): Dp =
    if (slot.widgetId == null && hasText) customTextWingInnerInset else 0.dp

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
internal fun rememberMeasuredCustomWingTextWidth(
    slot: CustomIslandSlot?,
    placeholderValues: Map<String, String>,
): Dp? {
    if (slot == null || slot.widgetId != null || slot.text == null) return null
    val resolved = remember(slot.text, placeholderValues) {
        resolveCustomWingText(slot, placeholderValues)
    }
    if (resolved.isBlank()) return null
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = customWingTextStyle(slot, MaterialTheme.typography.labelMedium)
    return remember(resolved, style, density, textMeasurer) {
        val measuredPx = textMeasurer.measure(
            text = resolved,
            style = style,
            softWrap = false,
            maxLines = 1,
        ).size.width
        with(density) { ceil(measuredPx.toFloat()).toDp() + 1.dp }
    }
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
    val leftTextWidth = rememberMeasuredCustomWingTextWidth(island.left, resolvedPlaceholders)
    val rightTextWidth = rememberMeasuredCustomWingTextWidth(island.right, resolvedPlaceholders)
    return customIslandCompactExtra(island, thickness, leftTextWidth, rightTextWidth)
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
    val leftText = rememberMeasuredCustomWingTextWidth(island.left, placeholders)
    val rightText = rememberMeasuredCustomWingTextWidth(island.right, placeholders)
    val left = customSlotWingWidth(
        island.left, thickness, leftText,
        padOuter = placement != CompactWingPlacement.TRAILING,
        padInner = false,
    )
    val right = customSlotWingWidth(
        island.right, thickness, rightText,
        padOuter = placement != CompactWingPlacement.LEADING,
        padInner = false,
    )
    val leading = if (!island.left.hasContent && !island.right.hasContent) {
        secondaryBubbleIconSize(thickness) + if (placement != CompactWingPlacement.TRAILING) {
            customWingOuterInset(island.left, thickness, hasText = false)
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
): Dp {
    if (!slot.hasContent && measuredTextWidth == null) return 0.dp
    val hasText = slot.widgetId == null && (measuredTextWidth != null || !slot.text.isNullOrBlank())
    val contentWidth = when {
        slot.widgetId != null -> slot.width.dp
        measuredTextWidth != null -> measuredTextWidth
        !slot.text.isNullOrBlank() -> slot.width.dp
        else -> secondaryBubbleIconSize(thickness)
    }
    val outer = if (padOuter) customWingOuterInset(slot, thickness, hasText) else 0.dp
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
    val leftTextWidth = rememberMeasuredCustomWingTextWidth(island.left, resolvedPlaceholders)
    return customSlotWingWidth(island.left, thickness, leftTextWidth)
}

internal fun customIslandCompactExtra(
    island: CustomIsland?,
    thickness: Dp,
    leftTextWidth: Dp? = null,
    rightTextWidth: Dp? = null,
): Dp {
    if (island == null) return 0.dp
    val left = customSlotWingWidth(island.left, thickness, leftTextWidth)
    val right = customSlotWingWidth(island.right, thickness, rightTextWidth)
    val fallback = secondaryBubbleIconSize(thickness) + customWingOuterInset(island.left, thickness, hasText = false)
    return (if (left == 0.dp && right == 0.dp) fallback else maxOf(left, right)) * 2
}

@Composable
internal fun rememberSecondaryCustomRightInfoExtentDp(
    island: CustomIsland?,
    thicknessDp: Float,
): Float {
    if (island == null || !island.left.hasContent || !island.right.hasContent) return 0f
    val rightTextWidth = if (island.right.widgetId == null && !island.right.text.isNullOrBlank()) {
        val sources = customIslandSources(island)
        val placeholders = rememberCustomIslandPlaceholderValues(island, sources, preview = false)
        rememberMeasuredCustomWingTextWidth(island.right, placeholders)?.value
    } else null
    return secondaryCustomRightInfoExtentDp(island, thicknessDp, rightTextWidth)
}

internal fun secondaryCustomRightInfoExtentDp(
    island: CustomIsland?,
    thicknessDp: Float,
    rightTextWidthDp: Float? = null,
): Float {
    if (island == null || !island.left.hasContent || !island.right.hasContent) return 0f
    return when {
        island.right.widgetId != null -> island.right.width.toFloat().coerceIn(24f, 96f)
        rightTextWidthDp != null -> rightTextWidthDp.coerceIn(12f, 96f)
        !island.right.text.isNullOrBlank() -> island.right.width.toFloat().coerceIn(24f, 96f)
        else -> secondaryBubbleIconSize(thicknessDp.dp).value
    }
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
    compact: Boolean = true,
) {
    val resolved = remember(slot.text, placeholderValues) { resolveCustomWingText(slot, placeholderValues) }
    if (resolved.isBlank()) return
    val textColor = resolveCustomIslandColor(slot.textStyle.colorChoice, MaterialTheme.colorScheme.primary, dominantColor)
    val resolvedStyle = customWingTextStyle(slot, MaterialTheme.typography.labelMedium, compact = compact)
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
    cutoutSpan: Dp = thickness,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    wingGap: Dp = 0.dp,
) {
    val iconSize = secondaryBubbleIconSize(thickness)
    val announcementAlpha by animateFloatAsState(
        targetValue = if (announcement != null) 1f else 0f,
        animationSpec = ca.saboor.larpdot.ui.theme.LarpMotion.fade(220),
        label = "custom_announcement_alpha",
    )
    var lastAnnouncement by remember(island.id) { mutableStateOf(announcement) }
    if (announcement != null) lastAnnouncement = announcement
    val activeAnnouncement = announcement ?: lastAnnouncement
    val hasCaptureReveal = activeAnnouncement?.let { it.titleRange != null || it.subtitleRange != null } == true
    val captureReveal = remember(island.id) { Animatable(0f) }
    LaunchedEffect(announcement) {
        if (announcement != null) {
            if (announcement.titleRange != null || announcement.subtitleRange != null) {
                captureReveal.snapTo(0f)
                captureReveal.animateTo(
                    1f,
                    ca.saboor.larpdot.ui.theme.LarpMotion.timing(
                        440,
                        easing = androidx.compose.animation.core.LinearEasing,
                    ),
                )
            } else {
                captureReveal.snapTo(1f)
            }
        } else if (hasCaptureReveal) {
            captureReveal.animateTo(
                0f,
                ca.saboor.larpdot.ui.theme.LarpMotion.timing(
                    240,
                    easing = androidx.compose.animation.core.LinearEasing,
                ),
            )
        }
    }
    val showAnnouncement = (!isLandscape || hasCaptureReveal) &&
        activeAnnouncement != null &&
        if (hasCaptureReveal) announcement != null || captureReveal.value > 0.01f else announcementAlpha > 0.01f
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
    val announcementStyle = compactMusicWingTextStyle()
    val accentColor = dominantColor ?: MaterialTheme.colorScheme.primary
    val leftIsGraphic = island.left.widgetId == null && island.left.text.isNullOrBlank() &&
        (island.left.image != null || island.left.icon != null)
    val rightIsGraphic = island.right.widgetId == null && island.right.text.isNullOrBlank() &&
        (island.right.image != null || island.right.icon != null)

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
                    if (leftIsGraphic) {
                        CustomIslandWing(island.left, iconSize, sources, placeholderValues, appOverride, dominantColor, leftAnchor)
                    }
                    val leadingRange = activeAnnouncement.leadingRange
                    AnnouncementRevealText(
                        text = activeAnnouncement.leadingText,
                        color = activeAnnouncement.leadingColor(accentColor),
                        style = announcementStyle,
                        highlightRange = leadingRange,
                        reveal = if (leadingRange != null) captureReveal.value else announcementAlpha,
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
                CustomIslandWing(island.left, iconSize, sources, placeholderValues, appOverride, dominantColor, leftAnchor)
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
                        style = announcementStyle,
                        highlightRange = trailingRange,
                        reveal = if (trailingRange != null) captureReveal.value else announcementAlpha,
                        textAlign = TextAlign.Start,
                        fadeWidth = 6.dp,
                        initialDelayMillis = 600,
                        repeatDelayMillis = 1000,
                        velocity = 35.dp,
                        minFontSize = 10.5.sp,
                        isExiting = announcement == null,
                        modifier = Modifier.weight(1f),
                    )
                    if (rightIsGraphic) {
                        CustomIslandWing(island.right, iconSize, sources, placeholderValues, appOverride, dominantColor, rightAnchor)
                    }
                }
            } else {
                CustomIslandWing(island.right, iconSize, sources, placeholderValues, appOverride, dominantColor, rightAnchor)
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
                                else customWingOuterInset(island.left, diameter, leftHasText),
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
                                else customWingOuterInset(island.right, diameter, rightHasText),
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
    iconSize: Dp,
    sources: CustomIslandSources?,
    placeholderValues: Map<String, String>,
    appOverride: String?,
    dominantColor: Color? = null,
    anchor: IslandElementAnchor? = null,
) {
    val widget = slot.widgetId
    val iconTint = resolveCustomIslandColor(slot.iconColor, MaterialTheme.colorScheme.primary, dominantColor)
    if (widget != null) {
        Box(Modifier.padding(vertical = customWidgetWingInset), contentAlignment = Alignment.Center) {
            CustomIslandWidget(widget, interactive = false, modifier = Modifier.width(slot.width.dp).fillMaxHeight(),
                colorKey = slot.colorKey)
        }
    } else if (!slot.text.isNullOrBlank()) {
        CustomWingText(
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
            Modifier.size(iconSize).morphingElement(anchor),
            compact = true,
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
            compact = false,
            modifier = modifier.padding(horizontal = 2.dp)
                .morphingElement(anchor.takeIf { LocalIslandTextMotion.current == null }),
        )
        slot.image != null && sources != null -> CustomIslandImageContent(
            source = slot.image,
            sources = sources,
            modifier = iconModifier,
            compact = false,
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
    backgroundOpacity: Float = OverlayPreferences.expandedBackgroundOpacity.collectAsState().value,
    leftWingAnchor: IslandElementAnchor? = null,
    rightWingAnchor: IslandElementAnchor? = null,
    leftWingWidth: Dp = Dp.Unspecified,
    rightWingWidth: Dp = Dp.Unspecified,
    contentBelowWings: Boolean = false,
    backgroundShape: Shape = RectangleShape,
    onRequestKeyboardFocus: (Boolean) -> Unit = {},
    onCampfireLaunch: () -> Unit = {},
    campfireSearch: CampfireAppSearch? = null,
    cutoutSpan: Dp = cutoutDiameterDp,
    pagerState: androidx.compose.foundation.pager.PagerState? = null,
) {
    val slot = island.main
    val hasWingIcons = island.expandedLeft.hasContent || island.expandedRight.hasContent
    val hasBackground = island.backgroundStyle != OverlayPreferences.ExpandedBackgroundStyle.NONE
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
        CustomIslandPages(island, interactive, pagerState, searching = campfireSearch?.searching == true) { pageId, currentPage ->
            val showCampfire = island.usesCampfire && pageId.isEmpty()
            val components = island.componentsOnPage(pageId)
            CampfireLayout(showCampfire, topInset, interactive && currentPage, keyboardFocus = onRequestKeyboardFocus,
                onLaunch = onCampfireLaunch, search = campfireSearch.takeIf { showCampfire }, cameraX = cutoutCenterX, cameraSpan = cutoutSpan, slot = slot) { componentInset ->
                if (showCampfire && !hasWingIcons && components.isEmpty()) return@CampfireLayout
                if (!hasWingIcons) {
                    CustomExpandedComponents(
                        island,
                        Modifier.fillMaxWidth().then(if (showCampfire) Modifier else Modifier.padding(
                            customIslandExpandedPadding(componentInset, slot.spanFullIsland, slot.paddingX.dp, slot.paddingY.dp))),
                        interactive,
                        preview = false,
                        pageId = pageId,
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
                            CustomExpandedComponents(island, centerModifier, interactive, preview = false, pageId = pageId)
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
