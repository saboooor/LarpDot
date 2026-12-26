package ca.saboor.larpdot.service

import android.content.Context
import android.content.res.Configuration
import android.view.Display
import ca.saboor.larpdot.ui.overlay.BreadcrumbOverlayController
import ca.saboor.larpdot.ui.overlay.QuickShadeSwipeController
import kotlinx.coroutines.delay

/**
 * Shared overlay lifecycle coordinator owned by both [DotOverlayService] and
 * [DotAccessibilityService] so window-controller setup, visibility toggles, configuration
 * updates, and teardown live in one place.
 */
internal class OverlayHostCoordinator {
    var overlayController: IslandOverlayViewController? = null
        private set
    private var breadcrumbController: BreadcrumbOverlayController? = null
    private var quickShadeSwipeController: QuickShadeSwipeController? = null
    private val flashlightBroadcast = FlashlightBroadcastRegistration()
    private var attachedContext: Context? = null

    fun attach(context: Context, windowType: Int) {
        if (overlayController != null) return
        attachedContext = context
        ScreenStateTracker.init(context)
        BreadcrumbTracker.init(context)
        ForegroundAppTracker.init(context)
        FullscreenStateTracker.updateOrientation(context.resources.configuration)
        flashlightBroadcast.register(context)

        val controller = IslandOverlayViewController(context, windowType)
        overlayController = controller
        breadcrumbController = BreadcrumbOverlayController(context, windowType)
        quickShadeSwipeController = QuickShadeSwipeController(
            context = context,
            windowType = windowType,
            isIslandExpandedFlow = controller.isExpandedOrMorphingFlow,
            islandRightEdgePxFlow = controller.compactIslandRightEdgePxFlow,
        )
    }

    fun requests() = OverlayVisibilityPolicy.requestFlow(checkNotNull(overlayController).isExpandedOrMorphingFlow)

    suspend fun show(presentation: OverlayPresentation, hideCompact: Boolean = false) {
        val controller = overlayController ?: return
        if (presentation == OverlayPresentation.NORMAL && controller.hasAttachedList) {
            controller.fadeOut(preserveDismissals = true)
        }
        if (presentation == OverlayPresentation.NORMAL) quickShadeSwipeController?.show()
        else quickShadeSwipeController?.hide()
        controller.show(presentation, hideCompact)
        breadcrumbController?.show()
    }

    suspend fun onSystemPanelOpening() {
        breadcrumbController?.hide()
        quickShadeSwipeController?.hide()
        overlayController?.fadeOut(preserveDismissals = true, forSystemPanel = true)
    }

    suspend fun hide(immediate: Boolean = false, pendingDisplayState: Int? = null) {
        breadcrumbController?.hide()
        quickShadeSwipeController?.hide()
        val controller = overlayController ?: return
        if (!immediate && pendingDisplayState != null && controller.hasAttachedList) {
            // SCREEN_OFF can precede DOZE by seconds. Start moving while frames are still
            // available and remove touch immediately. Never create a list over a hidden keyguard.
            controller.show(OverlayPresentation.AMBIENT_LIST)
            if (pendingDisplayState == Display.STATE_ON) return
            // Some panels pass through OFF briefly. The next request cancels this delay
            // on wake, confirmed doze, or any change to visibility policy.
            delay(400L)
        }
        controller.hide(immediate)
    }

    fun onConfigurationChanged(newConfig: Configuration) {
        FullscreenStateTracker.updateOrientation(newConfig)
        overlayController?.onConfigurationChanged(newConfig)
        breadcrumbController?.onConfigurationChanged(newConfig)
        quickShadeSwipeController?.onConfigurationChanged(newConfig)
    }

    fun destroy() {
        attachedContext?.let { flashlightBroadcast.unregister(it) }
        attachedContext = null
        quickShadeSwipeController?.destroy()
        quickShadeSwipeController = null
        breadcrumbController?.destroy()
        breadcrumbController = null
        overlayController?.destroy()
        overlayController = null
    }
}
