package ca.saboor.larpdot.ui.overlay

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.service.CustomIsland

/** The shell chooses the provider here for both compact and morphing surfaces. */
@Composable
internal fun IslandCompactContent(
    type: IslandType,
    flashlightStatus: String,
    media: MediaTrackInfo,
    activity: NotificationActivityInfo?,
    diameter: Dp,
    landscape: Boolean,
    announcing: Boolean,
    trailingWingFraction: Float,
    artworkAnchor: ArtworkAnchor? = null,
    visualizerAnchor: IslandElementAnchor? = null,
    iconAnchor: IslandElementAnchor? = null,
    progressAnchor: IslandElementAnchor? = null,
    customIsland: CustomIsland? = null,
    activityAnnouncement: ca.saboor.larpdot.service.IslandAnnouncement? = null,
    customAnnouncement: CompactAnnouncementText? = null,
    cutoutSpan: Dp = diameter,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    wingGap: Dp = 0.dp,
    artworkSwipe: TrackArtworkSwipe? = null,
) {
    when (type) {
        IslandType.CUSTOM -> if (customIsland != null) CustomIslandCompactContent(
            island = customIsland,
            thickness = diameter,
            isLandscape = landscape,
            trailingWingFraction = trailingWingFraction,
            leftAnchor = iconAnchor,
            rightAnchor = progressAnchor,
            announcement = customAnnouncement,
            cutoutSpan = cutoutSpan,
            wingPlacement = wingPlacement,
            wingGap = wingGap,
        )
        IslandType.MEDIA -> CompactIslandContent(
            mediaInfo = media, cutoutDiameterDp = diameter,
            isSongAnnouncement = announcing,
            trailingWingFraction = trailingWingFraction, artworkAnchor = artworkAnchor,
            artworkSwipe = artworkSwipe,
            visualizerAnchor = visualizerAnchor,
            cutoutSpan = cutoutSpan,
            wingPlacement = wingPlacement,
            wingGap = wingGap,
        )
        IslandType.FLASHLIGHT -> CompactFlashlightContent(
            cutoutDiameterDp = diameter, isLandscape = landscape,
            trailingWingFraction = trailingWingFraction, status = flashlightStatus,
            iconAnchor = iconAnchor, progressAnchor = progressAnchor,
            cutoutSpan = cutoutSpan,
            wingPlacement = wingPlacement,
            wingGap = wingGap,
        )
        IslandType.NOTIFICATION_ACTIVITY -> if (activity != null) CompactNotificationActivityContent(
            activity = activity, cutoutDiameterDp = diameter, isLandscape = landscape,
            trailingWingFraction = trailingWingFraction,
            iconAnchor = iconAnchor, progressAnchor = progressAnchor,
            announcement = activityAnnouncement,
            cutoutSpan = cutoutSpan,
            wingPlacement = wingPlacement,
            wingGap = wingGap,
        )
    }
}
