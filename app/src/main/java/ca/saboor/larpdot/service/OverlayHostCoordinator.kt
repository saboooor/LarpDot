package ca.saboor.larpdot.service

import android.content.Context
import android.content.res.Configuration
import ca.saboor.larpdot.ui.overlay.BreadcrumbOverlayController
import ca.saboor.larpdot.ui.overlay.QuickShadeSwipeController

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
        breadcrumbController = BreadcrumbOverlayController(
            context = context,
            windowType = windowType,
            isIslandExpandedFlow = controller.isExpandedOrMorphingFlow,
            compactIslandBoundsPxFlow = controller.compactIslandBoundsPxFlow,
        )
        quickShadeSwipeController = QuickShadeSwipeController(
            context = context,
            windowType = windowType,
            isIslandExpandedFlow = controller.isExpandedOrMorphingFlow,
            islandRightEdgePxFlow = controller.compactIslandRightEdgePxFlow,
        )
    }

    fun show() {
        quickShadeSwipeController?.show()
        overlayController?.show()
        breadcrumbController?.show()
    }

    suspend fun hide() {
        breadcrumbController?.hide()
        quickShadeSwipeController?.hide()
        overlayController?.hide()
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
