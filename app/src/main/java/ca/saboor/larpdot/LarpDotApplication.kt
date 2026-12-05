package ca.saboor.larpdot

import android.app.Application
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.BreadcrumbTracker
import ca.saboor.larpdot.service.CustomIslandPresetStore
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.ForegroundAppTracker
import ca.saboor.larpdot.service.FullscreenStateTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ProximityWakeController
import ca.saboor.larpdot.service.ScreenStateTracker
import ca.saboor.larpdot.service.ShizukuLiveUpdateSuppressor
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.visualizer.AudioPreviewExtractor
import ca.saboor.larpdot.visualizer.BpmDetector

class LarpDotApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val customIslandsLoaded = CustomIslandStore.initialize(this)
        CustomIslandPresetStore.initialize(this)
        CustomIslandWidgets.initialize(this, settingsLoaded = customIslandsLoaded)
        ScreenStateTracker.init(this)
        BreadcrumbTracker.init(this)
        ForegroundAppTracker.init(this)
        MediaPlaybackState.initialize(this)
        NotificationActivityState.initialize(this)
        OverlayPreferences.isOverlayEnabled(this)
        AudioPreviewExtractor.initialize(this)
        BpmDetector.init(this)
        OverlayPreferences.getIslandOutlineMode(this)
        OverlayPreferences.isTintIslandOutlineEnabled(this)
        OverlayPreferences.getSmallerBubblesMode(this)
        OverlayPreferences.getIslandSpacingDp(this)
        OverlayPreferences.initializeExpandedPlayerOptions(this)
        OverlayPreferences.initializeMusicColors(this)
        OverlayPreferences.getProgressTimestampPlacement(this)
        OverlayPreferences.isShowMusicIslandEnabled(this)
        OverlayPreferences.isShowFlashlightIslandEnabled(this)
        OverlayPreferences.getMinimizedFlashlightLeftSide(this)
        OverlayPreferences.getMinimizedFlashlightRightSide(this)
        OverlayPreferences.isShowExpandedFlashlightOutlineEnabled(this)
        OverlayPreferences.isShowFlashlightStepDotsEnabled(this)
        OverlayPreferences.isFlashlightAlwaysShowSecondaryInfoEnabled(this)
        OverlayPreferences.isFlashlightCollapseRightWingEnabled(this)
        OverlayPreferences.isMusicAlwaysShowSecondaryInfoEnabled(this)
        OverlayPreferences.isMusicCollapseRightWingEnabled(this)
        OverlayPreferences.isHapticsEnabled(this)
        OverlayPreferences.getExpandedAutoCollapseSeconds(this)
        OverlayPreferences.getSwipeDownSensitivity(this)
        OverlayPreferences.getAnimationSpeed(this)
        OverlayPreferences.getMusicQuickSeekSeconds(this)
        OverlayPreferences.isHideWhenScreenOffEnabled(this)
        OverlayPreferences.isHideOnLockScreenEnabled(this)
        OverlayPreferences.isHideInFullscreenEnabled(this)
        OverlayPreferences.isHideInLandscapeEnabled(this)
        OverlayPreferences.isHideInDndEnabled(this)
        OverlayPreferences.isHideInRelatedAppEnabled(this)
        OverlayPreferences.isBreadcrumbsEnabled(this)
        OverlayPreferences.getBreadcrumbOffsetXDp(this)
        OverlayPreferences.getBreadcrumbOffsetYDp(this)
        OverlayPreferences.isRightSwipeFullShadeEnabled(this)
        OverlayPreferences.isWakeOnProximityBlackoutEnabled(this)
        OverlayPreferences.getSongChangeAlertMode(this)
        OverlayPreferences.isAppBlacklistEnabled(this)
        OverlayPreferences.getBlacklistedPackages(this)
        OverlayPreferences.getNotificationActivitySettings(this)
        FlashlightController.init(this)
        FullscreenStateTracker.updateOrientation(resources.configuration)
        AudioOutputTracker.init(this)
        SystemEventManager.init(this)
        ShizukuLiveUpdateSuppressor.initialize(this)
        ProximityWakeController.init(this)
    }
}
