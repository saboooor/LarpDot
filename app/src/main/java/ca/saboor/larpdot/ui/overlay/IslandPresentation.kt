package ca.saboor.larpdot.ui.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.OverlayPreferences

/** Base compact pill extra width for media art styles (shared by live overlay and settings preview). */
internal fun compactMediaBaseExtraDp(
    artStyle: OverlayPreferences.AlbumArtStyle,
    thickness: Dp,
    showOutline: Boolean,
    radialGaugeExtra: Dp = compactRadialGaugeExtraDp(thickness),
): Dp = when (artStyle) {
    OverlayPreferences.AlbumArtStyle.BLENDED -> thickness * 3
    OverlayPreferences.AlbumArtStyle.NESTED -> maxOf(
        thickness + compactNestedArtworkSize(thickness),
        if (showOutline) radialGaugeExtra else 0.dp,
    )
    else -> if (showOutline) maxOf(60.dp, thickness * 2) else 60.dp
}

/** Total horizontal width of the compact visualizer bars (shared by live overlay and settings preview). */
internal fun compactVisualizerWidthDp(
    showVisualizer: Boolean,
    bandCount: Int,
    barWidth: Float,
    barSpacing: Float,
): Float = if (showVisualizer && bandCount > 0) {
    bandCount * barWidth + (bandCount - 1).coerceAtLeast(0) * barSpacing
} else 0f

/** Shared width and viewport limits for the live player and its settings preview. */
internal fun expandedMediaCardWidth(
    width: OverlayPreferences.ExpandedPlayerWidth,
    screenWidthDp: Dp,
    horizontalMarginDp: Dp,
    drawWindowWidthDp: Dp = screenWidthDp,
    isLandscape: Boolean = false,
    portraitHorizontalPadding: Dp = horizontalMarginDp * 2,
): Dp {
    val availableWidth = if (isLandscape) minOf(drawWindowWidthDp - horizontalMarginDp - 14.dp, 420.dp)
        else screenWidthDp - portraitHorizontalPadding
    return when (width) {
        OverlayPreferences.ExpandedPlayerWidth.COMPACT -> {
            val compactWidth = maxOf(screenWidthDp - 88.dp, minOf(screenWidthDp - 32.dp, 232.dp))
            minOf(availableWidth, compactWidth, 248.dp)
        }
        OverlayPreferences.ExpandedPlayerWidth.FULL -> availableWidth
    }.coerceAtLeast(1.dp)
}

internal fun expandedMediaCardMaxHeight(screenHeight: Dp, isLandscape: Boolean = false): Dp =
    minOf(446.dp, screenHeight - if (isLandscape) 36.dp else 14.dp).coerceAtLeast(1.dp)

/** Values supplied by content providers to the common island shell. */
data class IslandPresentation(
    val status: String = "",
    val accent: Color = Color.White,
    val compactExtra: Dp = 0.dp,
    val landscapeExtra: Dp = compactExtra,
    val hasLeftWingContent: Boolean = true,
    val hasRightWingContent: Boolean = true,
    val collapsedLeadingExtra: Dp? = null,
) {
    fun width(diameter: Dp, thickness: Dp, landscape: Boolean, fittedWingWidth: Dp? = null): Dp =
        if (landscape) thickness else diameter + (fittedWingWidth ?: compactExtra)

    fun height(diameter: Dp, thickness: Dp, landscape: Boolean): Dp =
        if (landscape) diameter + landscapeExtra else thickness
}

/** Provider adaptation happens once; rendering and geometry consume the same values. */
@Composable
internal fun rememberIslandPresentations(
    media: MediaTrackInfo,
    activity: NotificationActivityInfo?,
    activityStatus: String?,
    flashlightStatus: String,
    thickness: Dp,
    cutoutDiameter: Dp,
    announcing: Boolean,
    customIsland: CustomIsland? = null,
): Map<IslandType, IslandPresentation> {
    val artStyle = rememberMinimizedArtworkStyle()
    val musicLeftSide by OverlayPreferences.minimizedMusicLeftSideFlow.collectAsState()
    val musicRightSide by OverlayPreferences.minimizedMusicRightSideFlow.collectAsState()
    val showTitle = musicLeftSide == OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE ||
        musicRightSide == OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE
    val compactMediaOutline by OverlayPreferences.showMinimizedProgressOutlineFlow.collectAsState()
    val flashlightLeftSide by OverlayPreferences.minimizedFlashlightLeftSideFlow.collectAsState()
    val flashlightRightSide by OverlayPreferences.minimizedFlashlightRightSideFlow.collectAsState()
    val compactFlashOutline = flashlightLeftSide == OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS ||
        flashlightRightSide == OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val waveformBandCount by OverlayPreferences.waveformBandCountFlow.collectAsState()
    val radialGaugeExtra = compactRadialGaugeExtraDp(thickness)
    val activityExtra = rememberCompactActivityExtraDp(activity, activityStatus, cutoutDiameter, activitySettings.progressOutline)
    val flashlightStatusExtra = rememberCompactStatusExtraDp(flashlightStatus).coerceAtLeast(56.dp)
    val flashlightExtra = maxOf(
        if (compactFlashOutline) radialGaugeExtra else 0.dp,
        flashlightStatusExtra,
    )
    val flashlightCollapsedLeading = when (flashlightLeftSide) {
        OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS -> radialGaugeExtra / 2f
        OverlayPreferences.MinimizedFlashlightSideContent.PERCENTAGE -> flashlightStatusExtra / 2f
        OverlayPreferences.MinimizedFlashlightSideContent.ICON -> 28.dp
    }
    val activityCollapsedLeading = if (activity?.pairedEarbudBatteryLevels != null) {
        compactRadialGaugeExtraDp(cutoutDiameter) / 2f
    } else {
        compactActivityIconWing
    }
    val customCollapsedLeading = rememberCustomIslandCompactLeadingWing(customIsland, cutoutDiameter)
    val activityAccent = rememberActivityAccentColor(activity)
    fun hasMediaWing(side: OverlayPreferences.MinimizedMusicSideContent): Boolean = announcing || when (side) {
        OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART -> true
        OverlayPreferences.MinimizedMusicSideContent.VISUALIZER -> waveformBandCount > 0
        OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE -> media.title.isNotBlank()
        OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT,
        OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED,
        -> media.durationMs > 0L
    }
    fun hasFlashlightWing(side: OverlayPreferences.MinimizedFlashlightSideContent): Boolean = when (side) {
        OverlayPreferences.MinimizedFlashlightSideContent.ICON -> true
        OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS ->
            flashlightStatus.removeSuffix("%").trim().isNotEmpty()
        OverlayPreferences.MinimizedFlashlightSideContent.PERCENTAGE -> flashlightStatus.isNotEmpty()
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val hasActivityRightWing = activity?.pairedEarbudBatteryLevels != null ||
        activityRadialProgress(activity, activitySettings.progressOutline, primaryColor) != null ||
        !activityStatus.isNullOrEmpty()
    val customCompactExtra = rememberCustomIslandCompactExtra(customIsland, cutoutDiameter)
    val customHasLeftWing = customIsland?.left?.hasContent == true || customIsland?.right?.hasContent != true
    val customHasRightWing = customIsland?.right?.hasContent == true
    val mediaAccent = if (media.albumArt == null) primaryColor else media.dominantColor
    val mediaHasLeft = hasMediaWing(musicLeftSide)
    val mediaHasRight = hasMediaWing(musicRightSide)
    val flashHasLeft = hasFlashlightWing(flashlightLeftSide)
    val flashHasRight = hasFlashlightWing(flashlightRightSide)
    val mediaBase = compactMediaBaseExtraDp(artStyle, thickness, compactMediaOutline, radialGaugeExtra)
    return androidx.compose.runtime.remember(
        customCompactExtra,
        customHasLeftWing,
        customHasRightWing,
        customCollapsedLeading,
        media.artist,
        mediaAccent,
        mediaBase,
        showTitle,
        announcing,
        mediaHasLeft,
        mediaHasRight,
        flashlightStatus,
        flashlightExtra,
        flashHasLeft,
        flashHasRight,
        flashlightCollapsedLeading,
        activityStatus,
        activityAccent,
        activityExtra,
        hasActivityRightWing,
        activityCollapsedLeading,
    ) {
        mapOf(
            IslandType.CUSTOM to IslandPresentation(
                compactExtra = customCompactExtra,
                hasLeftWingContent = customHasLeftWing,
                hasRightWingContent = customHasRightWing,
                collapsedLeadingExtra = customCollapsedLeading,
            ),
            IslandType.MEDIA to IslandPresentation(
                status = media.artist,
                accent = mediaAccent,
                compactExtra = maxOf(mediaBase, if (showTitle) 180.dp else 0.dp, if (announcing) 210.dp else 0.dp),
                landscapeExtra = maxOf(mediaBase, if (announcing) 140.dp else 0.dp),
                hasLeftWingContent = mediaHasLeft,
                hasRightWingContent = mediaHasRight,
            ),
            IslandType.FLASHLIGHT to IslandPresentation(
                status = flashlightStatus,
                accent = FlashlightWhite,
                compactExtra = flashlightExtra,
                hasLeftWingContent = flashHasLeft,
                hasRightWingContent = flashHasRight,
                collapsedLeadingExtra = flashlightCollapsedLeading,
            ),
            IslandType.NOTIFICATION_ACTIVITY to IslandPresentation(
                status = activityStatus.orEmpty(),
                accent = activityAccent,
                compactExtra = activityExtra,
                hasRightWingContent = hasActivityRightWing,
                collapsedLeadingExtra = activityCollapsedLeading,
            ),
        )
    }
}
