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
    model: IslandModel,
    media: MediaTrackInfo,
    activity: NotificationActivityInfo?,
    diameter: Dp,
    landscape: Boolean,
    showTitle: Boolean,
    announcing: Boolean,
    trailingWingFraction: Float,
    artworkAnchor: ArtworkAnchor? = null,
    visualizerAnchor: IslandElementAnchor? = null,
    iconAnchor: IslandElementAnchor? = null,
    progressAnchor: IslandElementAnchor? = null,
    customIsland: CustomIsland? = null,
    activityAnnouncement: ca.saboor.larpdot.service.IslandAnnouncement? = null,
    customAnnouncement: CompactAnnouncementText? = null,
    onExpand: () -> Unit = {},
    onFlashlightToggle: () -> Unit = {},
    cutoutSpan: Dp = diameter,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    wingGap: Dp = 0.dp,
) {
    when (model.type) {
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
            showMinimizedTitle = showTitle, isSongAnnouncement = announcing,
            trailingWingFraction = trailingWingFraction, artworkAnchor = artworkAnchor,
            visualizerAnchor = visualizerAnchor,
            cutoutSpan = cutoutSpan,
            wingPlacement = wingPlacement,
            wingGap = wingGap,
        )
        IslandType.FLASHLIGHT -> CompactFlashlightContent(
            cutoutDiameterDp = diameter, onExpand = onExpand,
            onFlashlightToggle = onFlashlightToggle, isLandscape = landscape,
            trailingWingFraction = trailingWingFraction, status = model.presentation.status,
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
