package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.service.CustomColorMode
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandTapAction
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.MarqueeText
import ca.saboor.larpdot.ui.components.RollingAnnotatedMarqueeText
import ca.saboor.larpdot.ui.components.resolveCustomIslandColor
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion

@Composable
internal fun secondaryStatusStyle(status: String): androidx.compose.ui.text.TextStyle {
    return MaterialTheme.typography.labelMedium.copy(
        fontSize = if (status.contains('%')) 13.5.sp else 14.5.sp,
        lineHeight = 16.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
    )
}

@Composable
internal fun secondaryStatusTextWidth(
    type: IslandType,
    status: String?,
    activity: NotificationActivityInfo?,
): Float {
    if (status.isNullOrBlank()) return 0f
    when (type) {
        IslandType.FLASHLIGHT -> {
            val left by OverlayPreferences.minimizedFlashlightLeftSideFlow.collectAsState()
            val right by OverlayPreferences.minimizedFlashlightRightSideFlow.collectAsState()
            val radial = OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS
            if (left == radial || right == radial) return 0f
        }
        IslandType.NOTIFICATION_ACTIVITY -> {
            val settings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
            if (activityRadialProgress(activity, settings.progressOutline, MaterialTheme.colorScheme.primary) != null) return 0f
        }
        else -> return 0f
    }
    val style = secondaryStatusStyle(status)
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current.density
    return remember(status, style, textMeasurer, density) {
        val sample = formatCompactStatus(status.map { if (it.isDigit()) '8' else it }.joinToString(""))
        val width = textMeasurer.measure(sample, style, maxLines = 1, softWrap = false).size.width
        width / density + 2f
    }
}

@Composable
private fun SecondaryAnnouncementLabel(
    announcement: CompactAnnouncementText,
    accent: Color,
    modifier: Modifier = Modifier,
    captureReveal: Float? = null,
    isExiting: Boolean = false,
) {
    val combinedRange = remember(announcement) { combinedAnnouncementRevealRange(announcement) }
    if (combinedRange != null) {
        val localReveal = remember(announcement) { Animatable(0f) }
        LaunchedEffect(localReveal, captureReveal) {
            if (captureReveal == null) {
                localReveal.animateTo(
                    1f,
                    LarpMotion.timing(440, easing = androidx.compose.animation.core.LinearEasing),
                )
            }
        }
        val textColor = when {
            announcement.leadingText.isBlank() && announcement.trailingText.isNotBlank() -> announcement.trailingColor(accent)
            announcement.leadingText.isNotBlank() && announcement.trailingText.isBlank() -> announcement.leadingColor(accent)
            else -> Color.White
        }
        AnnouncementRevealText(
            text = announcement.label,
            color = textColor,
            style = compactMusicWingTextStyle(),
            highlightRange = combinedRange,
            reveal = captureReveal ?: localReveal.value,
            textAlign = TextAlign.Center,
            fadeWidth = 6.dp,
            minFontSize = 10.5.sp,
            initialDelayMillis = 600,
            repeatDelayMillis = 1000,
            velocity = 35.dp,
            isExiting = isExiting,
            modifier = modifier.padding(horizontal = 3.dp),
        )
        return
    }
    val alpha = remember(announcement) { Animatable(0f) }
    LaunchedEffect(alpha) { alpha.animateTo(1f, LarpMotion.fade(160)) }
    val label = remember(announcement, accent) {
        buildAnnotatedString {
            appendAnnouncementSide(announcement, leading = true, accent, 1f)
            if (announcement.leadingText.isNotBlank() && announcement.trailingText.isNotBlank()) append(" · ")
            appendAnnouncementSide(announcement, leading = false, accent, 1f)
        }
    }
    MarqueeText(
        text = label,
        color = Color.White,
        style = compactMusicWingTextStyle(),
        fadeWidth = 6.dp,
        minFontSize = 10.5.sp,
        initialDelayMillis = 600,
        repeatDelayMillis = 1000,
        velocity = 35.dp,
        modifier = modifier.graphicsLayer { this.alpha = alpha.value }.padding(horizontal = 3.dp),
    )
}

@Composable
internal fun SecondaryAnnouncementWings(
    announcement: CompactAnnouncementText,
    accent: Color,
    isLandscape: Boolean,
    leadingExtent: Dp,
    trailingExtent: Dp,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    scrim: Boolean = false,
    captureReveal: Float? = null,
    isExiting: Boolean = false,
) {
    val labelModifier = if (scrim) Modifier.background(Color.Black.copy(alpha = 0.34f)) else Modifier
    if (isLandscape) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (leadingExtent > 0.dp) {
                Box(Modifier.height(leadingExtent).fillMaxWidth(), contentAlignment = Alignment.Center) { leading() }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                SecondaryAnnouncementLabel(
                    announcement,
                    accent,
                    Modifier.verticalActivityLabel().then(labelModifier),
                    captureReveal = captureReveal,
                    isExiting = isExiting,
                )
            }
            if (trailingExtent > 0.dp) {
                Box(Modifier.height(trailingExtent).fillMaxWidth(), contentAlignment = Alignment.Center) { trailing() }
            }
        }
    } else {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (leadingExtent > 0.dp) {
                Box(
                    Modifier.width(leadingExtent).fillMaxHeight().swipeAnchoredWing(trailing = false),
                    contentAlignment = Alignment.Center,
                ) { leading() }
            }
            Box(Modifier.weight(1f).swipeAnchoredBubbleCenter(), contentAlignment = Alignment.Center) {
                SecondaryAnnouncementLabel(
                    announcement,
                    accent,
                    labelModifier,
                    captureReveal = captureReveal,
                    isExiting = isExiting,
                )
            }
            if (trailingExtent > 0.dp) {
                Box(
                    Modifier.width(trailingExtent).fillMaxHeight()
                        .swipeAnchoredWing(trailing = true)
                        .padding(end = 4.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    trailing()
                }
            }
        }
    }
}

@Composable
internal fun SecondaryDotContent(
    type: IslandType,
    bubbleWidth: Dp,
    bubbleHeight: Dp,
    bubbleThickness: Dp,
    isMiniPill: Boolean,
    isLandscape: Boolean,
    notificationActivity: NotificationActivityInfo?,
    mediaInfo: MediaTrackInfo,
    notificationActivityStatus: String?,
    flashlightStatus: String,
    artworkAnchor: ArtworkAnchor? = null,
    visualizerAnchor: IslandElementAnchor? = null,
    iconAnchor: IslandElementAnchor? = null,
    progressAnchor: IslandElementAnchor? = null,
    customIsland: CustomIsland? = null,
    announcement: CompactAnnouncementText? = null,
    announcementTrailingExtent: Dp = 0.dp,
    artworkSwipe: TrackArtworkSwipe? = null,
) {
    if (type == IslandType.CUSTOM) {
        val bubbleIconSize = secondaryBubbleIconSize(bubbleThickness)
        val extraSpan = if (isLandscape) {
            (bubbleHeight - bubbleWidth).coerceAtLeast(0.dp)
        } else {
            (bubbleWidth - bubbleHeight).coerceAtLeast(0.dp)
        }
        val showMiniPillWings = isMiniPill &&
            extraSpan > 4.dp &&
            customIsland != null &&
            customIsland.left.hasContent &&
            customIsland.right.hasContent
        val isLeftSource = customIsland != null && customIsland.left.hasContent
        val dotSlot = customIsland?.let { island ->
            if (isLeftSource) island.left else island.right.takeIf { it.hasContent }
        }
        var lastAnnouncement by remember(customIsland?.id) { mutableStateOf(announcement) }
        if (announcement != null) lastAnnouncement = announcement
        val activeAnnouncement = announcement ?: lastAnnouncement
        val hasCaptureReveal = activeAnnouncement?.let { combinedAnnouncementRevealRange(it) != null } == true
        val captureReveal = remember(customIsland?.id) { Animatable(0f) }
        LaunchedEffect(announcement) {
            if (announcement != null) {
                if (combinedAnnouncementRevealRange(announcement) != null) {
                    captureReveal.snapTo(0f)
                    captureReveal.animateTo(
                        1f,
                        LarpMotion.timing(440, easing = androidx.compose.animation.core.LinearEasing),
                    )
                } else {
                    captureReveal.snapTo(1f)
                }
            } else if (hasCaptureReveal) {
                captureReveal.animateTo(
                    0f,
                    LarpMotion.timing(240, easing = androidx.compose.animation.core.LinearEasing),
                )
            }
        }
        val isAnnouncing = announcement != null || (hasCaptureReveal && captureReveal.value > 0.01f)
        val visibleSlots = if (customIsland != null && (showMiniPillWings || isAnnouncing)) {
            listOf(customIsland.left, customIsland.right).filter { it.hasContent }
        } else {
            listOfNotNull(dotSlot)
        }
        val needsDominant = isAnnouncing || visibleSlots.any { slot ->
            slot.iconColor.mode == CustomColorMode.DOMINANT || slot.textStyle.colorMode == CustomColorMode.DOMINANT
        }
        val needsSources = needsDominant || visibleSlots.any { slot ->
            slot.image != null || !slot.text.isNullOrBlank()
        }
        val sources = if (customIsland != null && needsSources) {
            customIslandSources(customIsland)
        } else null
        val dominantColor = if (customIsland != null && needsDominant) {
            rememberCustomIslandDominantColor(customIsland, sources).first
        } else null
        val placeholderValues = if (customIsland != null && sources != null && visibleSlots.any { !it.text.isNullOrBlank() }) {
            rememberCustomIslandPlaceholderValues(customIsland, sources, preview = false)
        } else emptyMap()
        val appOverride = customIsland?.tapAppPackage.takeIf { customIsland?.tapAction == CustomIslandTapAction.OPEN_APP }

        if (isAnnouncing && activeAnnouncement != null && customIsland != null) {
            val hasLeft = customIsland.left.hasContent
            val hasRight = customIsland.right.hasContent
            SecondaryAnnouncementWings(
                announcement = activeAnnouncement,
                accent = dominantColor ?: MaterialTheme.colorScheme.primary,
                isLandscape = isLandscape,
                leadingExtent = if (hasLeft || !hasRight) bubbleThickness else 0.dp,
                trailingExtent = if (hasRight) {
                    if (hasLeft) announcementTrailingExtent else bubbleThickness
                } else 0.dp,
                leading = {
                    if (hasLeft) {
                        CustomIslandWing(customIsland.left, bubbleIconSize, sources, placeholderValues, appOverride, dominantColor, iconAnchor)
                    } else {
                        Icon(LarpIcons.Apps, contentDescription = customIsland.name, modifier = Modifier.size(bubbleIconSize))
                    }
                },
                trailing = {
                    CustomIslandWing(customIsland.right, bubbleIconSize, sources, placeholderValues, appOverride, dominantColor, progressAnchor)
                },
                captureReveal = if (hasCaptureReveal) captureReveal.value else null,
                isExiting = announcement == null,
            )
            return
        }

        if (showMiniPillWings) {
            val iconInset = ((bubbleThickness - bubbleIconSize) / 2f).coerceAtLeast(4.dp)
            if (isLandscape) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = iconInset),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CustomIslandWing(
                            slot = customIsland.left,
                            iconSize = bubbleIconSize,
                            sources = sources,
                            placeholderValues = placeholderValues,
                            appOverride = appOverride,
                            dominantColor = dominantColor,
                            anchor = iconAnchor,
                        )
                    }
                    Box(contentAlignment = Alignment.Center) {
                        CustomIslandWing(
                            slot = customIsland.right,
                            iconSize = bubbleIconSize,
                            sources = sources,
                            placeholderValues = placeholderValues,
                            appOverride = appOverride,
                            dominantColor = dominantColor,
                            anchor = progressAnchor,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = iconInset),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                ) {
                    Box(
                        modifier = Modifier.weight(1f, fill = false).swipeAnchoredWing(trailing = false),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        CustomIslandWing(
                            slot = customIsland.left,
                            iconSize = bubbleIconSize,
                            sources = sources,
                            placeholderValues = placeholderValues,
                            appOverride = appOverride,
                            dominantColor = dominantColor,
                            anchor = iconAnchor,
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f, fill = false).swipeAnchoredWing(trailing = true),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        CustomIslandWing(
                            slot = customIsland.right,
                            iconSize = bubbleIconSize,
                            sources = sources,
                            placeholderValues = placeholderValues,
                            appOverride = appOverride,
                            dominantColor = dominantColor,
                            anchor = progressAnchor,
                        )
                    }
                }
            }
            return
        }

        val wingAnchor = if (isLeftSource) iconAnchor else progressAnchor
        val iconTint = if (dotSlot != null) {
            resolveCustomIslandColor(dotSlot.iconColor, MaterialTheme.colorScheme.primary, dominantColor)
        } else MaterialTheme.colorScheme.primary
        Box(Modifier.fillMaxSize().swipeAnchoredBubbleCenter(), contentAlignment = Alignment.Center) {
            if (customIsland != null && dotSlot != null) {
                CustomIslandWing(
                    slot = dotSlot,
                    iconSize = bubbleIconSize,
                    sources = sources,
                    placeholderValues = placeholderValues,
                    appOverride = appOverride,
                    dominantColor = dominantColor,
                    anchor = wingAnchor,
                )
            } else {
                Icon(
                    LarpIcons.Apps,
                    contentDescription = customIsland?.name,
                    tint = iconTint,
                    modifier = Modifier.size(bubbleIconSize).morphingElement(wingAnchor),
                )
            }
        }
        return
    }
    if (type == IslandType.MEDIA) {
        SecondaryMusicDotContent(
            mediaInfo = mediaInfo,
            bubbleWidth = bubbleWidth,
            bubbleHeight = bubbleHeight,
            bubbleThickness = bubbleThickness,
            isMiniPill = isMiniPill,
            isLandscape = isLandscape,
            artworkAnchor = artworkAnchor,
            artworkSwipe = artworkSwipe,
            visualizerAnchor = visualizerAnchor,
            announcement = announcement,
            announcementTrailingExtent = announcementTrailingExtent,
        )
        return
    }
    val earbudLevels = notificationActivity?.pairedEarbudBatteryLevels
    if (type == IslandType.NOTIFICATION_ACTIVITY && (isMiniPill || announcement != null) && earbudLevels != null) {
        CompactEarbudBatteryContent(
            levels = earbudLevels,
            thickness = bubbleThickness,
            centerGap = secondaryEarbudRingGap,
            isLandscape = isLandscape,
            leftAnchor = iconAnchor,
            rightAnchor = progressAnchor,
            announcement = announcement,
        )
        return
    }
    if (type == IslandType.FLASHLIGHT) {
        SecondaryFlashlightDotContent(
            bubbleWidth = bubbleWidth,
            bubbleHeight = bubbleHeight,
            bubbleThickness = bubbleThickness,
            isMiniPill = isMiniPill,
            isLandscape = isLandscape,
            flashlightStatus = flashlightStatus,
            iconAnchor = iconAnchor,
            progressAnchor = progressAnchor,
            announcement = announcement,
            announcementTrailingExtent = announcementTrailingExtent,
        )
        return
    }
    if (type == IslandType.NOTIFICATION_ACTIVITY) {
        SecondaryActivityDotContent(
            bubbleWidth = bubbleWidth,
            bubbleHeight = bubbleHeight,
            bubbleThickness = bubbleThickness,
            isMiniPill = isMiniPill,
            isLandscape = isLandscape,
            notificationActivity = notificationActivity,
            notificationActivityStatus = notificationActivityStatus,
            iconAnchor = iconAnchor,
            progressAnchor = progressAnchor,
            announcement = announcement,
            announcementTrailingExtent = announcementTrailingExtent,
        )
    }
}

@Composable
private fun SecondaryFlashlightDotContent(
    bubbleWidth: Dp,
    bubbleHeight: Dp,
    bubbleThickness: Dp,
    isMiniPill: Boolean,
    isLandscape: Boolean,
    flashlightStatus: String,
    iconAnchor: IslandElementAnchor?,
    progressAnchor: IslandElementAnchor?,
    announcement: CompactAnnouncementText?,
    announcementTrailingExtent: Dp,
) {
    val flashlightLeftSide by OverlayPreferences.minimizedFlashlightLeftSideFlow.collectAsState()
    val flashlightRightSide by OverlayPreferences.minimizedFlashlightRightSideFlow.collectAsState()
    val showFlashlightRadial = flashlightLeftSide == OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS ||
        flashlightRightSide == OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS
    val torchStrength by FlashlightController.torchStrength.collectAsState()
    val maxTorchStrength by FlashlightController.maxStrength.collectAsState()
    val flashlightFraction = getFlashlightStrengthFraction(torchStrength, maxTorchStrength)
    val flashlightPercentLabel = flashlightStatus.removeSuffix("%").trim()
    val bubbleIconSize = secondaryBubbleIconSize(bubbleThickness)
    val extraSpan = if (isLandscape) (bubbleHeight - bubbleWidth).coerceAtLeast(0.dp) else (bubbleWidth - bubbleHeight).coerceAtLeast(0.dp)
    val isPillShaped = (isMiniPill || announcement != null) && extraSpan > 4.dp
    val dotRingDiameter = compactBatteryRingDiameter(bubbleThickness)
    val hasDotRing = !isPillShaped && showFlashlightRadial
    val hasMiniPillRing = isPillShaped && showFlashlightRadial && flashlightPercentLabel.isNotEmpty()
    SecondaryStandardBubbleLayout(
        bubbleWidth = bubbleWidth,
        bubbleHeight = bubbleHeight,
        bubbleThickness = bubbleThickness,
        isPillShaped = isPillShaped,
        isLandscape = isLandscape,
        hasDotRing = hasDotRing,
        hasMiniPillRing = hasMiniPillRing,
        announcement = announcement,
        announcementAccent = FlashlightWhite,
        announcementTrailingExtent = announcementTrailingExtent,
        leftContent = {
            if (hasDotRing) {
                RadialProgressIcon(
                    progress = flashlightFraction,
                    color = FlashlightWhite,
                    diameter = dotRingDiameter,
                    ringModifier = Modifier.morphingElement(progressAnchor),
                ) { iconSize ->
                    CompactFlashlightIcon(size = iconSize, iconAnchor = iconAnchor)
                }
            } else {
                CompactFlashlightIcon(size = bubbleIconSize, iconAnchor = iconAnchor)
            }
        },
        rightContent = {
            if (showFlashlightRadial && flashlightPercentLabel.isNotEmpty()) {
                RadialProgressGauge(
                    progress = flashlightFraction,
                    text = flashlightPercentLabel,
                    color = FlashlightWhite,
                    diameter = dotRingDiameter,
                    modifier = Modifier.morphingElement(progressAnchor),
                )
            } else {
                RollingAnnotatedMarqueeText(
                    rawText = flashlightStatus,
                    annotatedText = formatCompactStatus(flashlightStatus),
                    color = FlashlightWhite,
                    style = secondaryStatusStyle(flashlightStatus),
                    fadeWidth = 4.dp,
                    fillWidth = false,
                    minFontSize = 10.5.sp,
                    modifier = if (isLandscape) Modifier.verticalActivityLabel() else Modifier,
                )
            }
        },
    )
}

@Composable
private fun SecondaryActivityDotContent(
    bubbleWidth: Dp,
    bubbleHeight: Dp,
    bubbleThickness: Dp,
    isMiniPill: Boolean,
    isLandscape: Boolean,
    notificationActivity: NotificationActivityInfo?,
    notificationActivityStatus: String?,
    iconAnchor: IslandElementAnchor?,
    progressAnchor: IslandElementAnchor?,
    announcement: CompactAnnouncementText?,
    announcementTrailingExtent: Dp,
) {
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val primaryColor = MaterialTheme.colorScheme.primary
    val activityAccent = rememberActivityAccentColor(notificationActivity)
    val bubbleIconSize = secondaryBubbleIconSize(bubbleThickness)
    val extraSpan = if (isLandscape) (bubbleHeight - bubbleWidth).coerceAtLeast(0.dp) else (bubbleWidth - bubbleHeight).coerceAtLeast(0.dp)
    val isPillShaped = (isMiniPill || announcement != null) && extraSpan > 4.dp
    val activityRadial = if (isPillShaped) {
        activityRadialProgress(notificationActivity, activitySettings.progressOutline, activityAccent)
    } else {
        secondaryDotRadialProgress(notificationActivity, activitySettings.progressOutline, activityAccent)
    }
    val dotRingDiameter = compactBatteryRingDiameter(bubbleThickness)
    val hasDotRing = !isPillShaped && activityRadial != null && notificationActivity != null
    val hasMiniPillRing = isPillShaped && activityRadial != null
    SecondaryStandardBubbleLayout(
        bubbleWidth = bubbleWidth,
        bubbleHeight = bubbleHeight,
        bubbleThickness = bubbleThickness,
        isPillShaped = isPillShaped,
        isLandscape = isLandscape,
        hasDotRing = hasDotRing,
        hasMiniPillRing = hasMiniPillRing,
        announcement = announcement,
        announcementAccent = activityAccent,
        announcementTrailingExtent = announcementTrailingExtent,
        leftContent = {
            if (notificationActivity != null) {
                if (hasDotRing) {
                    val (percent, ringColor) = activityRadial
                    RadialProgressIcon(
                        progress = percent / 100f,
                        color = ringColor,
                        diameter = dotRingDiameter,
                        ringModifier = Modifier.morphingElement(progressAnchor),
                    ) { iconSize ->
                        ActivityIcon(
                            activity = notificationActivity,
                            modifier = Modifier.size(iconSize).morphingElement(iconAnchor),
                        )
                    }
                } else {
                    ActivityIcon(
                        activity = notificationActivity,
                        modifier = Modifier.size(bubbleIconSize).morphingElement(iconAnchor),
                    )
                }
            } else {
                Icon(
                    imageVector = LarpIcons.Notifications,
                    contentDescription = "Ongoing activity",
                    tint = primaryColor,
                    modifier = Modifier.size(bubbleIconSize),
                )
            }
        },
        rightContent = {
            if (activityRadial != null && notificationActivity != null) {
                val (percent, ringColor) = activityRadial
                RadialProgressGauge(
                    progress = percent / 100f,
                    text = percent.toString(),
                    color = ringColor,
                    diameter = dotRingDiameter,
                    modifier = Modifier.morphingElement(progressAnchor),
                )
            } else {
                val actStatus = notificationActivityStatus ?: ""
                val rollDir = if (notificationActivity?.chronometerBaseElapsedRealtime != null) {
                    if (notificationActivity.chronometerCountsDown) -1 else 1
                } else null
                RollingAnnotatedMarqueeText(
                    rawText = actStatus,
                    annotatedText = formatCompactStatus(actStatus),
                    color = Color.White,
                    style = secondaryStatusStyle(actStatus),
                    fadeWidth = 4.dp,
                    fillWidth = false,
                    minFontSize = 10.5.sp,
                    forcedDirection = rollDir,
                    modifier = if (isLandscape) Modifier.verticalActivityLabel() else Modifier,
                )
            }
        },
    )
}

@Composable
private fun SecondaryStandardBubbleLayout(
    bubbleWidth: Dp,
    bubbleHeight: Dp,
    bubbleThickness: Dp,
    isPillShaped: Boolean,
    isLandscape: Boolean,
    hasDotRing: Boolean,
    hasMiniPillRing: Boolean,
    announcement: CompactAnnouncementText?,
    announcementAccent: Color,
    announcementTrailingExtent: Dp,
    leftContent: @Composable () -> Unit,
    rightContent: @Composable () -> Unit,
) {
    if (announcement != null) {
        SecondaryAnnouncementWings(
            announcement, announcementAccent, isLandscape, bubbleThickness, announcementTrailingExtent,
            leading = leftContent,
            trailing = rightContent,
        )
        return
    }
    val bubbleIconSize = secondaryBubbleIconSize(bubbleThickness)
    val iconInset = ((bubbleThickness - bubbleIconSize) / 2f).coerceAtLeast(4.dp)
    val iconScale = (minOf(bubbleWidth, bubbleHeight) / bubbleThickness).coerceIn(0f, 1f)
    val dotRingDiameter = compactBatteryRingDiameter(bubbleThickness)
    val miniPillRingInset = compactEndInset(bubbleThickness, dotRingDiameter)
    val leadingSlotSize = if (hasDotRing) dotRingDiameter else bubbleIconSize
    val trailingMiniPillPadding = if (hasMiniPillRing) miniPillRingInset else iconInset

    if (isLandscape) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isPillShaped) Modifier.padding(
                        top = iconInset,
                        bottom = trailingMiniPillPadding,
                    ) else Modifier
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (isPillShaped) Arrangement.SpaceBetween else Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(leadingSlotSize)
                    .scale(iconScale),
                contentAlignment = Alignment.Center,
            ) {
                leftContent()
            }
            if (isPillShaped) {
                Box(
                    modifier = Modifier.weight(1f, fill = false),
                    contentAlignment = Alignment.Center,
                ) {
                    rightContent()
                }
            }
        }
    } else {
        val leadingSwipe = if (isPillShaped) Modifier.swipeAnchoredWing(trailing = false)
            else Modifier.swipeAnchoredBubbleCenter()
        Row(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isPillShaped) Modifier.padding(
                        start = iconInset,
                        end = trailingMiniPillPadding,
                    ) else Modifier
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (isPillShaped) Arrangement.SpaceBetween else Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(leadingSlotSize)
                    .then(leadingSwipe)
                    .scale(iconScale),
                contentAlignment = Alignment.Center,
            ) {
                leftContent()
            }
            if (isPillShaped) {
                Box(
                    modifier = Modifier.weight(1f, fill = false).swipeAnchoredWing(trailing = true),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    rightContent()
                }
            }
        }
    }
}
