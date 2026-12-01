package ca.saboor.larpdot.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Accessibility service that hosts the Dynamic Island using TYPE_ACCESSIBILITY_OVERLAY.
 * This allows the overlay to stay visible on top of the notification pull-down shade
 * and draw on the lock screen (Keyguard), matching com.pryshedko.mtisland.
 */
class DotAccessibilityService : AccessibilityService() {
    private var overlayController: IslandOverlayViewController? = null
    private var breadcrumbController: ca.saboor.larpdot.ui.overlay.BreadcrumbOverlayController? = null
    private var quickShadeSwipeController: ca.saboor.larpdot.ui.overlay.QuickShadeSwipeController? = null
    private var serviceJob = SupervisorJob()
    private var serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    private val flashlightBroadcast = FlashlightBroadcastRegistration()
    private var fullscreenCheckJob: Job? = null
    private var fullscreenConfirmationJob: Job? = null
    private var shadeRecheckJob: Job? = null
    private var pendingFullscreenPackage: String? = null
    private var lastFullscreenCheckMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        ForegroundAppTracker.updateFromAccessibility(event)
        if (OverlayPreferences.hideInFullscreenFlow.value) {
            scheduleFullscreenCheck(event.packageName?.toString())
        }
        if (OverlayPreferences.rightSwipeFullShadeEnabledFlow.value) {
            updateNotificationShadeState()
            if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
                event.packageName?.toString() == "com.android.systemui"
            ) {
                scheduleNotificationShadeRecheck()
            }
        } else {
            shadeRecheckJob?.cancel()
            shadeRecheckJob = null
            if (_isNotificationShadeOpen.value) {
                _isNotificationShadeOpen.value = false
            }
        }
        if (OverlayPreferences.islandOutlineModeFlow.value == OverlayPreferences.IslandOutlineMode.DYNAMIC) {
            IslandBackdropLuminanceTracker.requestSample()
        }
    }

    private fun scheduleNotificationShadeRecheck() {
        shadeRecheckJob?.cancel()
        shadeRecheckJob = serviceScope.launch {
            delay(SHADE_RECHECK_MS)
            shadeRecheckJob = null
            if (OverlayPreferences.rightSwipeFullShadeEnabledFlow.value) {
                updateNotificationShadeState()
            }
        }
    }

    private fun updateNotificationShadeState() {
        val activeWindows = runCatching { windows }.getOrNull() ?: return
        val (screenW, screenH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.currentWindowMetrics?.bounds
            if (bounds != null) bounds.width() to bounds.height()
            else resources.displayMetrics.let { it.widthPixels to it.heightPixels }
        } else {
            resources.displayMetrics.let { it.widthPixels to it.heightPixels }
        }
        val rect = android.graphics.Rect()
        val shadeOpen = activeWindows.any { win ->
            val pkg = runCatching { win.root?.packageName?.toString() }.getOrNull()
            val title = runCatching { win.title?.toString() }.getOrNull()
            win.getBoundsInScreen(rect)
            isNotificationShadeWindow(
                type = win.type,
                packageName = pkg,
                title = title,
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom,
                screenWidth = screenW,
                screenHeight = screenH,
            )
        }
        _isNotificationShadeOpen.value = shadeOpen
    }

    private fun scheduleFullscreenCheck(foregroundPackage: String?) {
        pendingFullscreenPackage = foregroundPackage
        val nowMs = SystemClock.elapsedRealtime()
        val delayMs = fullscreenCheckDelayMs(nowMs = nowMs, lastRunMs = lastFullscreenCheckMs)
        if (delayMs == 0L) {
            fullscreenCheckJob?.cancel()
            fullscreenCheckJob = null
            runFullscreenCheck(nowMs)
            return
        }
        if (fullscreenCheckJob?.isActive == true) return
        fullscreenCheckJob = serviceScope.launch {
            delay(delayMs)
            fullscreenCheckJob = null
            if (OverlayPreferences.hideInFullscreenFlow.value) {
                runFullscreenCheck(SystemClock.elapsedRealtime())
            }
        }
    }

    private fun runFullscreenCheck(nowMs: Long) {
        lastFullscreenCheckMs = nowMs
        val isFullscreen = detectFullscreen() ?: return
        if (!isFullscreen) {
            fullscreenConfirmationJob?.cancel()
            fullscreenConfirmationJob = null
            FullscreenStateTracker.setFullscreen(false)
            return
        }
        if (FullscreenStateTracker.isFullscreenOrGame.value || fullscreenConfirmationJob?.isActive == true) return

        // The status bar window can disappear briefly as the notification shade closes.
        fullscreenConfirmationJob = serviceScope.launch {
            delay(FULLSCREEN_CONFIRMATION_MS)
            fullscreenConfirmationJob = null
            if (OverlayPreferences.hideInFullscreenFlow.value && detectFullscreen() == true) {
                FullscreenStateTracker.setFullscreen(true)
            }
        }
    }

    private fun detectFullscreen(): Boolean? =
        FullscreenStateTracker.detectFullscreen(
            context = this,
            windows = runCatching { windows }.getOrNull(),
            foregroundPackage = pendingFullscreenPackage,
        )

    override fun onInterrupt() {
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceJob.cancel()
        serviceJob = SupervisorJob()
        serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
        instance = this
        _isServiceConnected.value = true

        ScreenStateTracker.init(this)
        BreadcrumbTracker.init(this)
        ForegroundAppTracker.init(this)
        FullscreenStateTracker.updateOrientation(resources.configuration)

        val info = serviceInfo ?: AccessibilityServiceInfo()
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        serviceInfo = info

        if (OverlayPreferences.rightSwipeFullShadeEnabledFlow.value) {
            updateNotificationShadeState()
        }

        // Stop standard fallback overlay if it was running
        DotOverlayService.stop(this)

        flashlightBroadcast.register(this)

        val controller = IslandOverlayViewController(
            context = this,
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        )
        overlayController = controller
        val breadcrumbs = ca.saboor.larpdot.ui.overlay.BreadcrumbOverlayController(
            context = this,
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            isIslandExpandedFlow = controller.isExpandedOrMorphingFlow,
            compactIslandBoundsPxFlow = controller.compactIslandBoundsPxFlow,
        )
        breadcrumbController = breadcrumbs
        val quickShade = ca.saboor.larpdot.ui.overlay.QuickShadeSwipeController(
            context = this,
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            isIslandExpandedFlow = controller.isExpandedOrMorphingFlow,
            islandRightEdgePxFlow = controller.compactIslandRightEdgePxFlow,
        )
        quickShadeSwipeController = quickShade

        // Apply the master toggle and device visibility settings.
        serviceScope.launch {
            OverlayVisibilityPolicy.visibilityFlow().distinctUntilChanged().collectLatest { shouldShow ->
                if (shouldShow) {
                    quickShade.show()
                    controller.show()
                    breadcrumbs.show()
                } else {
                    breadcrumbs.hide()
                    quickShade.hide()
                    controller.hide()
                }
            }
        }

        serviceScope.launch {
            OverlayPreferences.islandOutlineModeFlow.collectLatest { mode ->
                if (mode == OverlayPreferences.IslandOutlineMode.DYNAMIC) {
                    IslandBackdropLuminanceTracker.requestSample(delayMs = 0L)
                } else {
                    IslandBackdropLuminanceTracker.reset()
                }
            }
        }

        serviceScope.launch {
            ScreenStateTracker.isScreenOn.collectLatest { isScreenOn ->
                if (isScreenOn && OverlayPreferences.islandOutlineModeFlow.value == OverlayPreferences.IslandOutlineMode.DYNAMIC) {
                    IslandBackdropLuminanceTracker.requestSample()
                }
            }
        }

    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        FullscreenStateTracker.updateOrientation(newConfig)
        overlayController?.onConfigurationChanged(newConfig)
        breadcrumbController?.onConfigurationChanged(newConfig)
        quickShadeSwipeController?.onConfigurationChanged(newConfig)
        if (OverlayPreferences.islandOutlineModeFlow.value == OverlayPreferences.IslandOutlineMode.DYNAMIC) {
            IslandBackdropLuminanceTracker.requestSample()
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        fullscreenCheckJob?.cancel()
        fullscreenCheckJob = null
        fullscreenConfirmationJob?.cancel()
        fullscreenConfirmationJob = null
        shadeRecheckJob?.cancel()
        shadeRecheckJob = null
        serviceJob.cancel()
        if (instance == this) instance = null
        _isServiceConnected.value = false
        _isNotificationShadeOpen.value = false
        FullscreenStateTracker.reset()
        IslandBackdropLuminanceTracker.reset()
        flashlightBroadcast.unregister(this)
        quickShadeSwipeController?.destroy()
        quickShadeSwipeController = null
        breadcrumbController?.destroy()
        breadcrumbController = null
        overlayController?.destroy()
        overlayController = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        fullscreenCheckJob?.cancel()
        fullscreenCheckJob = null
        fullscreenConfirmationJob?.cancel()
        fullscreenConfirmationJob = null
        shadeRecheckJob?.cancel()
        shadeRecheckJob = null
        if (instance == this) instance = null
        _isServiceConnected.value = false
        _isNotificationShadeOpen.value = false
        IslandBackdropLuminanceTracker.reset()
        flashlightBroadcast.unregister(this)
        serviceJob.cancel()
        quickShadeSwipeController?.destroy()
        quickShadeSwipeController = null
        breadcrumbController?.destroy()
        breadcrumbController = null
        overlayController?.destroy()
        overlayController = null
        super.onDestroy()
    }

    companion object {
        internal const val FULLSCREEN_CHECK_MIN_INTERVAL_MS = 120L
        private const val FULLSCREEN_CONFIRMATION_MS = 300L
        private const val SHADE_RECHECK_MS = 250L

        internal fun isNotificationShadeWindow(
            type: Int,
            packageName: String?,
            title: String?,
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
            screenWidth: Int,
            screenHeight: Int,
        ): Boolean {
            if (type != android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM) return false
            if (packageName != null && packageName != "com.android.systemui") return false
            if (screenWidth <= 0 || screenHeight <= 0) return false
            val width = right - left
            val height = bottom - top
            if (width <= 0 || height <= 0) return false
            if (title != null && (
                    title.contains("Notification shade", ignoreCase = true) ||
                        title.contains("Quick settings", ignoreCase = true)
                    )
            ) {
                return height > (screenHeight * 0.12f).toInt()
            }
            return top <= (screenHeight * 0.20f).toInt() &&
                width >= (screenWidth * 0.40f).toInt() &&
                height >= (screenHeight * 0.28f).toInt()
        }

        internal fun fullscreenCheckDelayMs(
            nowMs: Long,
            lastRunMs: Long,
            minIntervalMs: Long = FULLSCREEN_CHECK_MIN_INTERVAL_MS,
        ): Long {
            if (lastRunMs <= 0L) return 0L
            val elapsed = (nowMs - lastRunMs).coerceAtLeast(0L)
            return (minIntervalMs - elapsed).coerceAtLeast(0L)
        }

        var instance: DotAccessibilityService? = null
            private set

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        private val _isNotificationShadeOpen = MutableStateFlow(false)
        val isNotificationShadeOpenFlow: StateFlow<Boolean> = _isNotificationShadeOpen.asStateFlow()

        /**
         * Triggers opening the Android Notification Shade using Accessibility action,
         * or fallback via StatusBarManager reflection.
         */
        fun openNotificationShade(context: Context): Boolean {
            val service = instance
            if (service != null && service.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)) {
                return true
            }
            return try {
                @android.annotation.SuppressLint("WrongConstant")
                val statusBarService = context.getSystemService("statusbar")
                val statusBarManager = Class.forName("android.app.StatusBarManager")
                val expandMethod = statusBarManager.getMethod("expandNotificationsPanel")
                expandMethod.invoke(statusBarService)
                true
            } catch (_: Exception) {
                false
            }
        }

        /**
         * Opens the full Quick Settings / expanded notification shade in a single action.
         */
        fun openQuickSettings(context: Context): Boolean {
            val service = instance
            if (service != null && service.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)) {
                return true
            }
            return try {
                @android.annotation.SuppressLint("WrongConstant")
                val statusBarService = context.getSystemService("statusbar")
                val statusBarManager = Class.forName("android.app.StatusBarManager")
                val expandMethod = statusBarManager.getMethod("expandSettingsPanel")
                expandMethod.invoke(statusBarService)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun dismissNotificationShade(): Boolean {
            val service = instance ?: return false
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                service.performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            } else false
        }

        /**
         * Replays a single tap at screen coordinates ([x], [y]) onto the window beneath an overlay.
         * Returns true if the gesture was accepted by Android's Accessibility framework.
         */
        fun dispatchTap(x: Float, y: Float, onDone: () -> Unit = {}): Boolean {
            val service = instance ?: return false
            if (!x.isFinite() || !y.isFinite() || x < 0f || y < 0f) return false
            return runCatching {
                val path = Path().apply { moveTo(x, y) }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0L, 25L))
                    .build()
                service.dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            onDone()
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            onDone()
                        }
                    },
                    null,
                )
            }.getOrDefault(false)
        }

        fun takeScreenshotBitmap(onResult: (Bitmap?) -> Unit) {
            val service = instance
            if (service == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                onResult(null)
                return
            }
            runCatching {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    service.mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val buffer = screenshot.hardwareBuffer
                            val bitmap = try {
                                val wrapped = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                wrapped?.copy(Bitmap.Config.ARGB_8888, false).also {
                                    wrapped?.recycle()
                                }
                            } catch (_: Throwable) {
                                null
                            } finally {
                                buffer.close()
                            }
                            onResult(bitmap)
                        }

                        override fun onFailure(errorCode: Int) {
                            onResult(null)
                        }
                    },
                )
            }.onFailure {
                onResult(null)
            }
        }

        fun openAccessibilitySettings(context: Context) {
            try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        fun isAccessibilityEnabled(context: Context): Boolean {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val colonSplitter = enabledServices.split(":")
            val myService = "${context.packageName}/${DotAccessibilityService::class.java.canonicalName}"
            val mySimpleService = "${context.packageName}/${DotAccessibilityService::class.java.name}"
            return colonSplitter.any { it.equals(myService, ignoreCase = true) || it.equals(mySimpleService, ignoreCase = true) }
        }
    }
}
