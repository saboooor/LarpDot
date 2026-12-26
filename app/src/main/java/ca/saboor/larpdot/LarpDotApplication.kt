package ca.saboor.larpdot

import android.app.Application
import ca.saboor.larpdot.service.IslandGlances
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.BreadcrumbTracker
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.ForegroundAppTracker
import ca.saboor.larpdot.service.FullscreenStateTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ShizukuCompat
import ca.saboor.larpdot.service.ProximityWakeController
import ca.saboor.larpdot.service.ScreenStateTracker
import ca.saboor.larpdot.service.ShizukuLiveUpdateSuppressor
import ca.saboor.larpdot.service.ShizukuStatusBarIconController
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.visualizer.AudioPreviewExtractor
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.LiveAudioVisualizer

class LarpDotApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val customIslandsLoaded = CustomIslandStore.initialize(this)
        CustomIslandWidgets.initialize(this, settingsLoaded = customIslandsLoaded)
        ShizukuCompat.initialize()
        ScreenStateTracker.init(this)
        BreadcrumbTracker.init(this)
        ForegroundAppTracker.init(this)
        MediaPlaybackState.initialize(this)
        NotificationActivityState.initialize(this)
        OverlayPreferences.initializeAll(this)
        AudioPreviewExtractor.initialize(this)
        BpmDetector.init(this)
        FlashlightController.init(this)
        FullscreenStateTracker.updateOrientation(resources.configuration)
        AudioOutputTracker.init(this)
        LiveAudioVisualizer.initialize(this)
        SystemEventManager.init(this)
        IslandGlances.start(this)
        ShizukuLiveUpdateSuppressor.initialize(this)
        ShizukuStatusBarIconController.initialize(this)
        ProximityWakeController.init(this)
    }
}
