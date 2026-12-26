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
import android.view.accessibility.AccessibilityWindowInfo
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Hosts the island on apps and the lock screen, yielding to the shade and unlock controls. */
class DotAccessibilityService : AccessibilityService() {
    private val overlayHost = OverlayHostCoordinator()
    private var serviceJob = SupervisorJob()
    private var serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    private var fullscreenCheckJob: Job? = null
    private var fullscreenConfirmationJob: Job? = null
    private var windowChanges: Channel<Unit>? = null
    private var outlineWindowIds: List<Int>? = null
    private var pendingFullscreenPackage: String? = null
    private var lastFullscreenCheckMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || instance !== this) return
        // Moving the transparent input window reports a bounds change with no
        // package name. It cannot change the shade, fullscreen state or backdrop.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
            event.windowChanges == AccessibilityEvent.WINDOWS_CHANGE_BOUNDS &&
            event.windowId == overlayHost.overlayController?.touchWindowId
        ) return
        windowChanges?.let { changes ->
            if (isSystemUiLayoutChange(event.eventType, event.packageName, event.contentChangeTypes)) {
                changes.trySend(Unit)
            }
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
        ForegroundAppTracker.updateFromAccessibility(event)
        if (OverlayPreferences.hideInFullscreenFlow.value) {
            scheduleFullscreenCheck(event.packageName?.toString(), SystemClock.elapsedRealtime())
        }
        // A page can change inside the same window. Additions, removals and
        // reordering are handled by the window snapshot below.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            outlineWindowIds?.contains(event.windowId) != false
        ) {
            IslandBackdropLuminanceTracker.requestSample()
        }
    }

    // Keep watching while hidden so closing the shade restores the requested presentation.
    private suspend fun observeSystemUi(request: OverlayRequest) {
        val changes = Channel<Unit>(Channel.CONFLATED)
        var volumeWindow: LockVolumeWindow? = null
        val accessChanges = if (request.onLockScreen) serviceScope.launch {
            ShizukuCompat.status.collect { changes.trySend(Unit) }
        } else null
        windowChanges = changes
        try {
            // Pulling down the shade on a locked phone changes the layout inside the keyguard window.
            if (request.onLockScreen) setKeyguardLayoutEvents(true)
            flow {
                var recheck = true
                while (true) {
                    val sample = if (OverlayPreferences.islandOutlineModeFlow.value == OverlayPreferences.IslandOutlineMode.DYNAMIC) {
                        IslandBackdropLuminanceTracker.watchedRegion
                    } else null
                    val snapshot = withContext(Dispatchers.IO) {
                        // An unknown window must clear the overlay as promptly as an unlock prompt.
                        runCatching { readSystemUi(request.onLockScreen, sample) }
                            .getOrDefault(SystemUiSnapshot(SystemUiVisibility.BLOCKED))
                    }
                    if (snapshot.outlineWindowIds != outlineWindowIds) {
                        outlineWindowIds = snapshot.outlineWindowIds
                        if (outlineWindowIds != null) IslandBackdropLuminanceTracker.requestSample()
                    }
                    if (ShizukuCompat.status.value != ShizukuAccessState.READY) {
                        volumeWindow?.close()
                        volumeWindow = null
                    } else if (snapshot.keyguardCovered && volumeWindow == null) {
                        volumeWindow = LockVolumeWindow(this@DotAccessibilityService) { changes.trySend(Unit) }
                            .also { it.start() }
                    }
                    emit(snapshot.visibility.withVolumeWindow(volumeWindow?.visible == true))
                    // System UI can report a scene change before its new nodes are visible.
                    delay(60)
                    recheck = if (recheck) {
                        withTimeoutOrNull(350) { changes.receive() } != null
                    } else {
                        changes.receive()
                        true
                    }
                }
            }.distinctUntilChanged().collectLatest { visibility ->
                // Keep observing during the exit so a reversal or credential prompt wins immediately.
                when (visibility) {
                    SystemUiVisibility.ALLOWED -> overlayHost.show(request.presentation, request.hideCompact)
                    SystemUiVisibility.SHADE, SystemUiVisibility.VOLUME -> overlayHost.onSystemPanelOpening()
                    SystemUiVisibility.BLOCKED -> overlayHost.hide(immediate = true)
                }
            }
        } finally {
            accessChanges?.cancel()
            volumeWindow?.close()
            windowChanges = null
            outlineWindowIds = null
            changes.close()
            if (request.onLockScreen) setKeyguardLayoutEvents(false)
        }
    }

    private fun setKeyguardLayoutEvents(enabled: Boolean) {
        val info = serviceInfo ?: return
        val flag = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        info.eventTypes = if (enabled) info.eventTypes or flag else info.eventTypes and flag.inv()
        serviceInfo = info
    }

    private class SystemUiSnapshot(
        val visibility: SystemUiVisibility,
        val outlineWindowIds: List<Int>? = null,
        val keyguardCovered: Boolean = false,
    )

    @Suppress("DEPRECATION")
    private fun readSystemUi(onLockScreen: Boolean, sample: OutlineSampleRegion?): SystemUiSnapshot {
        val currentWindows = windows.orEmpty()
        try {
            if (onLockScreen) {
                val keyguard = currentWindows.firstOrNull {
                    it.type == AccessibilityWindowInfo.TYPE_SYSTEM && it.isFocused
                } ?: return SystemUiSnapshot(SystemUiVisibility.BLOCKED)
                val root = keyguard.root ?: return SystemUiSnapshot(SystemUiVisibility.BLOCKED)
                try {
                    if (root.packageName != SYSTEM_UI) return SystemUiSnapshot(SystemUiVisibility.BLOCKED)
                    val visibility = KeyguardLayout.visibility(root)
                    if (visibility != SystemUiVisibility.ALLOWED) return SystemUiSnapshot(visibility)
                } finally {
                    root.recycle()
                }
                // On some Pixels a full-screen fingerprint window above the keyguard
                // excludes the volume dialog from the interactive window list.
                val lockBounds = android.graphics.Rect()
                keyguard.getBoundsInScreen(lockBounds)
                val bounds = android.graphics.Rect()
                var covered = false
                for (window in currentWindows) {
                    if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM || window.isFocused ||
                        window.layer <= keyguard.layer) continue
                    if (isVolumeDialog(window)) return SystemUiSnapshot(SystemUiVisibility.VOLUME)
                    window.getBoundsInScreen(bounds)
                    if (bounds.contains(lockBounds)) covered = true
                }
                return SystemUiSnapshot(SystemUiVisibility.ALLOWED, keyguardCovered = covered)
            }

            val (screenWidth, screenHeight) = FullscreenStateTracker.screenDimensions(this)
            val bounds = android.graphics.Rect()
            val backdrop = sample?.let { mutableListOf<Int>() }
            for (window in currentWindows) {
                if (window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
                if (sample == null && window.type != AccessibilityWindowInfo.TYPE_SYSTEM) continue
                window.getBoundsInScreen(bounds)
                // The keyboard renumbers layers even when it is well below the
                // island. Compare the order of just the windows under the outline.
                if (sample?.overlapsWindow(bounds.left, bounds.top, bounds.right, bounds.bottom) == true) {
                    backdrop?.add(window.id)
                }
                if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM) continue
                // Discard status bars and other small windows before fetching a remote root.
                if (bounds.height() <= screenHeight * MIN_SHADE_HEIGHT_FRACTION) continue
                val root = window.root
                val pkg = try { root?.packageName?.toString() } finally { root?.recycle() }
                val isShade = isNotificationShadeWindow(
                    type = window.type,
                    packageName = pkg,
                    title = window.title?.toString(),
                    left = bounds.left,
                    top = bounds.top,
                    right = bounds.right,
                    bottom = bounds.bottom,
                    screenWidth = screenWidth,
                    screenHeight = screenHeight,
                )
                if (isShade) return SystemUiSnapshot(SystemUiVisibility.SHADE)
            }
            return SystemUiSnapshot(SystemUiVisibility.ALLOWED, backdrop)
        } finally {
            currentWindows.forEach { it.recycle() }
        }
    }

    @Suppress("DEPRECATION")
    private fun isVolumeDialog(window: AccessibilityWindowInfo): Boolean {
        val root = window.root
        return try {
            if (root != null && root.packageName != SYSTEM_UI) return false
            // The root may be unavailable during entry. Localized titles are
            // backed up by the volume dialog's SystemUI view IDs.
            isVolumeTitle(window.title?.toString()) || (root != null && KeyguardLayout.hasVolumeDialog(root))
        } finally {
            root?.recycle()
        }
    }

    private fun scheduleFullscreenCheck(foregroundPackage: String?, nowMs: Long) {
        pendingFullscreenPackage = foregroundPackage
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
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        serviceInfo = info
        serviceScope.launch { StatusBarIconBounds.observe(this@DotAccessibilityService) }

        // Stop standard fallback overlay if it was running
        DotOverlayService.stop(this)

        overlayHost.attach(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)

        // Apply the master toggle and device visibility settings.
        serviceScope.launch {
            overlayHost.requests().distinctUntilChanged().collectLatest { request ->
                when (request.presentation) {
                    OverlayPresentation.HIDDEN -> overlayHost.hide(pendingDisplayState = request.pendingDisplayState)
                    OverlayPresentation.AMBIENT_LIST -> overlayHost.show(request.presentation, request.hideCompact)
                    else -> observeSystemUi(request)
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
        overlayHost.onConfigurationChanged(newConfig)
        if (OverlayPreferences.islandOutlineModeFlow.value == OverlayPreferences.IslandOutlineMode.DYNAMIC) {
            IslandBackdropLuminanceTracker.requestSample()
        }
    }

    private fun cleanup() {
        fullscreenCheckJob?.cancel()
        fullscreenCheckJob = null
        fullscreenConfirmationJob?.cancel()
        fullscreenConfirmationJob = null
        serviceJob.cancel()
        if (instance === this) {
            instance = null
            StatusBarIconBounds.visible.value = emptyList()
            ShizukuStatusBarIconController.clearDemandImmediately()
            _isServiceConnected.value = false
            FullscreenStateTracker.reset()
            IslandBackdropLuminanceTracker.reset()
        }
        overlayHost.destroy()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    companion object {
        private const val SYSTEM_UI = "com.android.systemui"
        private const val MIN_SHADE_HEIGHT_FRACTION = 0.12f

        internal fun isSystemUiLayoutChange(type: Int, packageName: CharSequence?, changes: Int): Boolean =
            when (type) {
                AccessibilityEvent.TYPE_WINDOWS_CHANGED -> true
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> packageName == SYSTEM_UI
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> packageName == SYSTEM_UI &&
                    (changes == AccessibilityEvent.CONTENT_CHANGE_TYPE_UNDEFINED ||
                        changes and (AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE or
                            AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_APPEARED or
                            AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_DISAPPEARED) != 0)
                else -> false
            }

        internal const val FULLSCREEN_CHECK_MIN_INTERVAL_MS = 120L
        private const val FULLSCREEN_CONFIRMATION_MS = 300L

        internal fun isVolumeTitle(title: String?): Boolean =
            title != null && (title.endsWith("volume controls", ignoreCase = true) ||
                title.equals("Volume", ignoreCase = true) || title.equals("VolumeDialog", ignoreCase = true) ||
                title.equals("Volume panel", ignoreCase = true))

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
            if (packageName != null && packageName != SYSTEM_UI) return false
            if (isVolumeTitle(title)) return false
            if (screenWidth <= 0 || screenHeight <= 0) return false
            val width = right - left
            val height = bottom - top
            if (width <= 0 || height <= 0) return false
            if (title != null && (
                    title.contains("Notification shade", ignoreCase = true) ||
                        title.contains("Quick settings", ignoreCase = true)
                    )
            ) {
                return height > (screenHeight * MIN_SHADE_HEIGHT_FRACTION).toInt()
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

        private fun expandStatusBarPanel(context: Context, globalAction: Int, reflectionMethod: String): Boolean {
            val service = instance
            if (service != null && service.performGlobalAction(globalAction)) {
                return true
            }
            return try {
                @android.annotation.SuppressLint("WrongConstant")
                val statusBarService = context.getSystemService("statusbar")
                val statusBarManager = Class.forName("android.app.StatusBarManager")
                statusBarManager.getMethod(reflectionMethod).invoke(statusBarService)
                true
            } catch (_: Exception) {
                false
            }
        }

        /**
         * Triggers opening the Android Notification Shade using Accessibility action,
         * or fallback via StatusBarManager reflection.
         */
        fun openNotificationShade(context: Context): Boolean =
            expandStatusBarPanel(context, GLOBAL_ACTION_NOTIFICATIONS, "expandNotificationsPanel")

        /**
         * Opens the full Quick Settings / expanded notification shade in a single action.
         */
        fun openQuickSettings(context: Context): Boolean =
            expandStatusBarPanel(context, GLOBAL_ACTION_QUICK_SETTINGS, "expandSettingsPanel")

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
            readScreenshot({ it.copy(Bitmap.Config.ARGB_8888, false) }, onResult)
        }

        // Read the hardware bitmap on the screenshot executor. The source is only
        // valid during read(), and the result is delivered back on the main thread.
        internal fun <T> readScreenshot(read: (Bitmap) -> T?, onResult: (T?) -> Unit) {
            val service = instance
            if (service == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                onResult(null)
                return
            }
            runCatching {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    Dispatchers.Default.asExecutor(),
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val buffer = screenshot.hardwareBuffer
                            val result = try {
                                val wrapped = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                try {
                                    wrapped?.let(read)
                                } finally {
                                    wrapped?.recycle()
                                }
                            } catch (_: Throwable) {
                                null
                            } finally {
                                buffer.close()
                            }
                            service.mainExecutor.execute { onResult(result) }
                        }

                        override fun onFailure(errorCode: Int) {
                            service.mainExecutor.execute { onResult(null) }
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
            if (context.getSystemService(Context.ACCESSIBILITY_SERVICE) !is AccessibilityManager) return false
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
