package ca.saboor.larpdot.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import ca.saboor.larpdot.R
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.ui.overlay.COMPACT_SIDE_SWIPE_THRESHOLD_DP
import ca.saboor.larpdot.ui.overlay.CompactIslandFrame
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.ISLAND_TOUCH_PADDING_DP
import ca.saboor.larpdot.ui.overlay.IslandDismissalTracker
import ca.saboor.larpdot.ui.overlay.IslandLifecycle
import ca.saboor.larpdot.ui.overlay.activeIslandTouchBounds
import ca.saboor.larpdot.ui.overlay.cameraDotSwipeBounds
import ca.saboor.larpdot.ui.overlay.compactIslandPressOffset
import ca.saboor.larpdot.ui.overlay.compactIslandSwipeAxis
import ca.saboor.larpdot.ui.overlay.drawCameraCutoutOutline
import ca.saboor.larpdot.ui.overlay.islandCutoutMode
import ca.saboor.larpdot.ui.overlay.interactivePullProgress
import ca.saboor.larpdot.ui.overlay.islandSwipeProgressVelocity
import ca.saboor.larpdot.ui.overlay.islandSwipeAxis
import ca.saboor.larpdot.ui.overlay.IslandSwipeAxis
import ca.saboor.larpdot.ui.overlay.isCameraDotSwipeDown
import ca.saboor.larpdot.ui.overlay.islandCameraGeometry
import ca.saboor.larpdot.ui.overlay.islandTouchRegion
import ca.saboor.larpdot.ui.overlay.shouldCommitSwipeDownPull
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.IslandSurfaceOverlay
import ca.saboor.larpdot.ui.overlay.IslandAccessibility
import ca.saboor.larpdot.ui.overlay.IslandBackdropBlurHost
import ca.saboor.larpdot.ui.overlay.LocalIslandAccessibility
import ca.saboor.larpdot.ui.overlay.LocalIslandBackdropBlurHost
import ca.saboor.larpdot.ui.overlay.IslandControlActions
import ca.saboor.larpdot.ui.overlay.IslandControlFeedbackChip
import ca.saboor.larpdot.ui.overlay.LocalIslandControlFeedback
import ca.saboor.larpdot.ui.overlay.performIslandHaptic
import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.ui.overlay.IslandLaunchOverlayController
import ca.saboor.larpdot.ui.overlay.IslandLaunchRequest
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import ca.saboor.larpdot.ui.overlay.IslandStack
import ca.saboor.larpdot.ui.overlay.resolveIslandSlotActivity
import ca.saboor.larpdot.ui.overlay.shouldTriggerRightShadeSwipe
import ca.saboor.larpdot.ui.theme.LarpDotTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Allow cleanup if the draw window stops receiving frames.
private const val OVERLAY_EXIT_TIMEOUT_MS = 4_000L

/**
 * Dynamic Island overlay controller:
 *
 * Architecture inspired by Essentials (IslandWindowHost):
 * 1. Compact Island Draw Window (compactView):
 *    Has a stable width/position centered horizontally on the camera cutout and
 *    FLAG_NOT_TOUCHABLE. Because the draw window never moves its (x, y) coordinates or resizes
 *    during compact state morphs (e.g. song announcement expanding and shrinking back), WindowManager
 *    and SurfaceFlinger never perform asynchronous window repositioning, eliminating all visual shifts
 *    and buffer latency jumps.
 *
 * 2. Compact Touch Interception Window (touchView):
 *    A lightweight, transparent view covering the active islands and their touch padding.
 *    It intercepts user touches and forwards them to compactView.dispatchTouchEvent.
 *    Because touchView has no visual drawing or surface buffer, repositioning/resizing it
 *    creates zero visual artifacts. Outside of touchView, touches pass directly through to the status bar.
 *
 * CompactIslandOverlay lays out each compact surface and its touch region together.
 * Only the selected item uses IslandSurfaceOverlay during expansion and collapse, in the
 * same draw window and with its measured compact frame as the handoff.
 */
class IslandOverlayViewController(
    private val context: Context,
    private val windowType: Int,
) {
    private var windowManager: WindowManager? = null
    private var rotationDisplayManager: DisplayManager? = null
    private var lastDisplayRotation: Int? = null
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit

        override fun onDisplayChanged(displayId: Int) {
            if (!isOverlayAdded || displayId != Display.DEFAULT_DISPLAY) return
            val rotation = rotationDisplayManager?.getDisplay(displayId)?.rotation ?: return
            if (rotation == lastDisplayRotation) return
            lastDisplayRotation = rotation
            liveTopSystemGestureInsetPx = 0f
            currentCutoutInfo = CutoutDetector.detect(context)
            updateOverlayLayout()
        }
    }

    // Compact Island Draw Window
    private var compactView: ComposeView? = null
    private var compactLifecycleOwner: OverlayLifecycleOwner? = null
    private var compactWindowParams: WindowManager.LayoutParams? = null
    private var backdropBlurHost: IslandBackdropBlurHost? = null

    // Compact Island Touch Interception Window
    private var islandAccessibility: IslandAccessibility? = null
    private var touchView: View? = null
    private var touchWindowParams: WindowManager.LayoutParams? = null
    private var touchAdded = false

    var isOverlayAdded = false
        private set

    private val _compactIslandRightEdgePx = MutableStateFlow(0f)
    val compactIslandRightEdgePxFlow: StateFlow<Float> = _compactIslandRightEdgePx.asStateFlow()
    private val _compactIslandBoundsPx = MutableStateFlow<List<Rect>>(emptyList())
    val compactIslandBoundsPxFlow: StateFlow<List<Rect>> = _compactIslandBoundsPx.asStateFlow()

    private var currentCutoutInfo by mutableStateOf<CutoutInfo?>(null)
    private var isIslandExpanded by mutableStateOf(false)
    private var isKeyboardFocusRequested = false
    private var isOverlayMorphing by mutableStateOf(false)
    private var isCompactSurfaceHidden by mutableStateOf(false)
    private var isHiding by mutableStateOf(false)
    private var compactExitFinished by mutableStateOf(false)
    private var compactPressScale by mutableFloatStateOf(1f)
    private var compactStretch by mutableFloatStateOf(0f)
    private var selectedSlot by mutableStateOf<IslandSlot?>(null)
    private var compactSurfaceFrame by mutableStateOf<CompactIslandFrame?>(null)
    private val secondarySurfaceFrames = mutableStateMapOf<IslandSlot, CompactIslandFrame>()
    private val secondarySurfaceScales = mutableStateMapOf<IslandSlot, Float>()
    private val secondarySurfaceStretches = mutableStateMapOf<IslandSlot, Float>()
    private var expansionSourceFrame by mutableStateOf<CompactIslandFrame?>(null)
    private var expandedCardBounds by mutableStateOf<Rect?>(null)
    private var expansionSourceScale by mutableFloatStateOf(1f)
    private var expansionSourceStretch by mutableFloatStateOf(0f)
    private var autoExpandedActivityKey by mutableStateOf<String?>(null)
    private var autoExpandedHasOwnTimer = false
    private val pendingAutoExpandQueue = AutoExpandAlertQueue()
    private var pendingAutoExpandDrainJob: Job? = null
    private var retainedExpandedActivity by mutableStateOf<NotificationActivityInfo?>(null)
    private var expandedCustomIsland by mutableStateOf<CustomIsland?>(null)
    private var isSwipeDownCustomExpanded by mutableStateOf(false)
    private var swipeDownPullProgress by mutableStateOf<Float?>(null)
    private var swipeDownReleaseVelocity = 0f
    private var activeTouchGesture = false
    private var pendingTouchLayoutAfterGesture = false
    private var liveTopSystemGestureInsetPx = 0f
    private var compactTopGestureBottomPx = 0f
    private var interacting by mutableStateOf(false)
    private var interactionCount by mutableIntStateOf(0)
    private val seenActivitySignatures = mutableMapOf<String, String>()
    private val seenCustomNotifSignatures = mutableMapOf<String, String>()
    private var autoCollapseJob: Job? = null
    private var expandedInactivityJob: Job? = null
    private val dismissalTracker = IslandDismissalTracker()
    private var dismissalRevision by mutableIntStateOf(0)
    private var idleHideJob: Job? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val layoutUpdateCoalescer = CoalescingTrigger(
        schedule = { runnable -> mainHandler.post(runnable) },
        cancel = { runnable -> mainHandler.removeCallbacks(runnable) },
        action = { updateOverlayLayoutImmediate() },
    )

    private fun mediaDismissToken(track: MediaTrackInfo): String? =
        if (!track.hasMedia) null else "${track.playerPackageName.orEmpty()}|${track.title}|${track.artist}"

    private fun dismissIsland(type: IslandType, slot: IslandSlot?, onDismissed: () -> Unit = {}) {
        fun commit(notificationKey: String? = null, dismiss: () -> Unit) {
            val finish = {
                onDismissed()
                dismiss()
                dismissalRevision++
                updateOverlayLayout()
            }
            if (notificationKey == null) {
                finish()
            } else {
                NotificationActionUnlock.run(context) {
                    finish()
                    controllerScope.launch {
                        if (!NotificationAccessService.dismissNotification(notificationKey)) {
                            Toast.makeText(context, R.string.notification_dismiss_unavailable, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        val target = slot ?: currentStack().primary?.content
        when (type) {
            IslandType.CUSTOM -> {
                val targetId = target?.customIslandId
                val island = CustomIslandStore.settings.value.activeIslands.firstOrNull { it.id == targetId }
                    ?: return
                val sources = island.currentSources(ScreenStateTracker.isDeviceLocked.value)
                val notificationKey = sources.notification?.key
                val activityKey = sources.activity?.takeUnless { it.isSystemActivity }?.key
                when {
                    notificationKey != null -> commit(notificationKey) {
                        dismissalTracker.dismissCustomNotification(island.id, notificationKey)
                    }
                    activityKey != null -> commit(activityKey.takeIf { sources.activity?.hasBackingNotification == true }) {
                        dismissalTracker.dismissActivity(activityKey)
                    }
                    island.visibility == CustomIslandVisibility.CONDITIONAL &&
                        island.condition == CustomIslandCondition.NOTIFICATION -> onDismissed()
                    else -> commit { CustomIslandStore.setIslandActive(island.id, false) }
                }
            }
            IslandType.MEDIA -> commit {
                mediaDismissToken(MediaPlaybackState.currentTrack.value)?.let(dismissalTracker::dismissMedia)
            }
            IslandType.FLASHLIGHT -> commit { dismissalTracker.dismissFlashlight(FlashlightController.lastFlashlightOnTime) }
            IslandType.NOTIFICATION_ACTIVITY -> {
                val key = target?.activityKey ?: NotificationActivityState.current.value?.key ?: return
                val activity = target?.activity ?: retainedExpandedActivity?.takeIf { it.key == key }
                    ?: NotificationActivityState.current.value?.takeIf { it.key == key }
                commit(key.takeIf { activity?.hasBackingNotification != false }) { dismissalTracker.dismissActivity(key) }
            }
        }
    }

    private data class VisibleOverlaySnapshot(
        val currentActivity: NotificationActivityInfo?,
        val visibleShortTerms: List<NotificationActivityInfo>,
        val visibleEligibleActivities: List<NotificationActivityInfo>,
        val visibleCustomIslands: List<CustomIsland>,
        val stack: IslandStack<IslandSlot>,
    )

    private fun pruneDismissedActivities(
        primaryActivity: NotificationActivityInfo?,
        shortTerms: List<NotificationActivityInfo>,
        eligibleActivities: List<NotificationActivityInfo>,
    ) {
        val activeKeys = buildSet {
            primaryActivity?.key?.let(::add)
            shortTerms.forEach { add(it.key) }
            eligibleActivities.forEach { add(it.key) }
        }
        dismissalTracker.pruneActivities(activeKeys)
    }

    private fun resolveVisibleSnapshot(
        track: MediaTrackInfo,
        musicEnabled: Boolean,
        showMusic: Boolean = OverlayPreferences.showMusicIslandFlow.value,
        hideMedia: Boolean,
        flashlightOn: Boolean,
        showFlashlight: Boolean,
        primaryActivity: NotificationActivityInfo?,
        shortTerms: List<NotificationActivityInfo>,
        priorityOrder: List<IslandPriorityItem>,
        customIslands: List<CustomIsland>,
        eligibleActivities: List<NotificationActivityInfo> = NotificationActivityState.eligibleActivities.value,
        customNotifications: Map<String, CustomNotification> = CustomIslandNotifications.active.value,
        deviceLocked: Boolean = ScreenStateTracker.isDeviceLocked.value,
        lockScreenPolicy: LockScreenNotificationPolicy = ScreenStateTracker.lockScreenNotificationPolicy.value,
        foregroundPackage: String? = ForegroundAppTracker.foregroundPackage.value,
        hideInRelatedApp: Boolean = OverlayPreferences.hideInRelatedAppFlow.value,
        pruneDismissals: Boolean = true,
    ): VisibleOverlaySnapshot {
        if (pruneDismissals) {
            pruneDismissedActivities(primaryActivity, shortTerms, eligibleActivities)
        }
        val isMusicAllowed = !dismissalTracker.isMediaDismissed(mediaDismissToken(track))
        val isFlashlightVisible = flashlightOn && showFlashlight &&
            !dismissalTracker.isFlashlightDismissed(flashlightOn, FlashlightController.lastFlashlightOnTime)
        val unlockedEligible = if (deviceLocked) eligibleActivities.filterNot { it.kind == NotificationActivityKind.GLANCE && it.key != IslandGlances.LOCK } else eligibleActivities
        val filteredEligible = filterActivitiesForForeground(unlockedEligible, hideInRelatedApp, foregroundPackage)
        val filteredPrimary = selectBestVisibleActivity(
            primaryActivity = primaryActivity?.takeUnless { deviceLocked && it.kind == NotificationActivityKind.GLANCE && it.key != IslandGlances.LOCK },
            eligibleActivities = filteredEligible,
            hideInRelatedApp = hideInRelatedApp,
            foregroundPackage = foregroundPackage,
        )
        val filteredShortTerms = filterActivitiesForForeground(shortTerms, hideInRelatedApp, foregroundPackage)
        val currentActivity = filteredPrimary?.takeUnless { dismissalTracker.isActivityDismissed(it.key) }
        val visibleShortTerms = filteredShortTerms.filterNot { dismissalTracker.isActivityDismissed(it.key) }
        val visibleCustomIslands = filterCustomIslandsForForeground(
            customIslands = customIslands,
            hideInRelatedApp = hideInRelatedApp,
            foregroundPackage = foregroundPackage,
            activeMediaPackage = track.playerPackageName,
            eligibleActivities = filteredEligible,
            activeNotifications = customNotifications.values,
            resolveWidgetPackage = { CustomIslandWidgets.info(it)?.provider?.packageName },
        )
        val matchingNotificationIds = matchingCustomNotificationIds(
            customIslands = visibleCustomIslands,
            notifications = customNotifications.values,
            deviceLocked = deviceLocked,
            lockScreenPolicy = lockScreenPolicy,
            isDismissed = dismissalTracker::isCustomNotificationDismissed,
        )
        val stack = builtInIslandSlots(
            music = musicEnabled && showMusic && track.hasMedia && !hideMedia && isMusicAllowed,
            flashlight = isFlashlightVisible,
            activity = currentActivity,
            shortTerms = visibleShortTerms,
            priorityOrder = priorityOrder,
            eligibleActivities = filteredEligible.filterNot { dismissalTracker.isActivityDismissed(it.key) },
            customIslands = visibleCustomIslands,
            matchingNotificationIds = matchingNotificationIds,
            activeNotifications = customNotifications,
            deviceLocked = deviceLocked,
            lockScreenPolicy = lockScreenPolicy,
        )
        return VisibleOverlaySnapshot(
            currentActivity = currentActivity,
            visibleShortTerms = visibleShortTerms,
            visibleEligibleActivities = filteredEligible,
            visibleCustomIslands = visibleCustomIslands,
            stack = stack,
        )
    }

    private fun currentStack(): IslandStack<IslandSlot> = resolveVisibleSnapshot(
        track = MediaPlaybackState.currentTrack.value,
        musicEnabled = MediaPlaybackState.isMusicActive.value,
        showMusic = OverlayPreferences.showMusicIslandFlow.value,
        hideMedia = ForegroundAppTracker.shouldHideMedia.value,
        flashlightOn = FlashlightController.isFlashlightOn.value,
        showFlashlight = OverlayPreferences.showFlashlightIslandFlow.value,
        primaryActivity = NotificationActivityState.current.value,
        shortTerms = NotificationActivityState.shortTermActivities.value,
        priorityOrder = OverlayPreferences.islandPriorityOrderFlow.value,
        customIslands = CustomIslandStore.settings.value.activeIslands,
    ).stack

    private val _expandedType = MutableStateFlow(IslandType.MEDIA)
    val expandedType: StateFlow<IslandType> = _expandedType.asStateFlow()
    private val launchOverlayController = IslandLaunchOverlayController(context, windowType)
    private val _isExpandedOrMorphing = MutableStateFlow(false)
    val isExpandedOrMorphingFlow: StateFlow<Boolean> = _isExpandedOrMorphing.asStateFlow()

    private var controllerJob = kotlinx.coroutines.SupervisorJob()
    private var controllerScope = CoroutineScope(Dispatchers.Main + controllerJob)
    private enum class VisibilityKey(val type: IslandType? = null) {
        MUSIC(IslandType.MEDIA), FLASHLIGHT(IslandType.FLASHLIGHT),
        ACTIVITY(IslandType.NOTIFICATION_ACTIVITY), ANNOUNCEMENT,
    }
    private val islandLifecycle = IslandLifecycle<VisibilityKey> { controllerScope }
    private var isNotificationActivityActive: Boolean
        get() = islandLifecycle.isActive(VisibilityKey.ACTIVITY)
        set(value) { islandLifecycle.update(VisibilityKey.ACTIVITY, value) }
    private var isSongAnnouncementActive: Boolean
        get() = islandLifecycle.isActive(VisibilityKey.ANNOUNCEMENT)
        set(value) { islandLifecycle.update(VisibilityKey.ANNOUNCEMENT, value) }

    private fun updateVisibility(key: VisibilityKey, active: Boolean, exitDelayMs: Long = 0) {
        if (!active && key.type == _expandedType.value && isIslandExpanded) collapseOverlay()
        islandLifecycle.update(key, active, exitDelayMs) { updateOverlayLayout() }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (isOverlayAdded) {
            if (isHiding) {
                isHiding = false
                updateOverlayLayout()
            }
            return
        }

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm

        controllerJob.cancel()
        controllerJob = kotlinx.coroutines.SupervisorJob()
        controllerScope = CoroutineScope(Dispatchers.Main + controllerJob)

        FlashlightController.init(context)

        islandLifecycle.update(
            VisibilityKey.MUSIC,
            MediaPlaybackState.isMusicActive.value &&
                OverlayPreferences.isShowMusicIslandEnabled(context) &&
                !ForegroundAppTracker.shouldHideMedia.value,
        )
        islandLifecycle.update(
            VisibilityKey.FLASHLIGHT,
            FlashlightController.isFlashlightOn.value && OverlayPreferences.isShowFlashlightIslandEnabled(context),
        )
        isSongAnnouncementActive = MediaPlaybackState.isSongAnnouncementActive.value && OverlayPreferences.isShowSongAnnouncementEnabled(context)
        isNotificationActivityActive = selectBestVisibleActivity(
            primaryActivity = NotificationActivityState.current.value,
            eligibleActivities = NotificationActivityState.eligibleActivities.value,
            hideInRelatedApp = OverlayPreferences.hideInRelatedAppFlow.value,
            foregroundPackage = ForegroundAppTracker.foregroundPackage.value,
        ) != null

        val cutout = CutoutDetector.detect(context)
        currentCutoutInfo = cutout

        // 1. Setup Compact View & Lifecycle (Draw Surface)
        val compOwner = OverlayLifecycleOwner()
        compactLifecycleOwner = compOwner

        val compView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)

            // Live hardware rounded corners and top system-gesture inset from WindowInsets
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setOnApplyWindowInsetsListener { _, insets ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val tl = insets.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT)
                        val tr = insets.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_RIGHT)
                        val r = tl?.radius ?: tr?.radius ?: 0
                        if (r > 0 && currentCutoutInfo?.displayCornerRadiusPx != r.toFloat()) {
                            currentCutoutInfo = currentCutoutInfo?.copy(displayCornerRadiusPx = r.toFloat())
                        }
                    }
                    val topInset = extractTopSystemGestureInsetPx(insets)
                    if (topInset > 0f && topInset != liveTopSystemGestureInsetPx) {
                        liveTopSystemGestureInsetPx = topInset
                        scheduleTouchLayout()
                    }
                    insets
                }
            }

            setContent {
                OverlayRootContent(initialCutout = cutout)
            }
        }
        compOwner.attach(compView)
        compOwner.onCreate()
        compactView = compView

        // Setup touch forwarding view
        var trackingSwipeDown = false
        var trackingRightShadeSwipe = false
        var forwardedDownToCompact = false
        var forwardingMinimizedGesture = false
        var touchedSecondary = false
        var startedInTopGestureArea = false
        var compactPressOffset = Offset.Zero
        var downRawX = 0f
        var downRawY = 0f
        var lastRawX = 0f
        var lastRawY = 0f
        var interactivePullActive = false
        var swipeAxis: IslandSwipeAxis? = null
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        var pullRangePx = 140f
        var velocityTracker: VelocityTracker? = null
        fun resetVelocityTracker() {
            velocityTracker?.recycle()
            velocityTracker = null
        }
        fun addScreenSpaceVelocitySample(event: MotionEvent) {
            val tracker = velocityTracker ?: return
            val screenCopy = MotionEvent.obtain(event)
            screenCopy.setLocation(event.rawX, event.rawY)
            tracker.addMovement(screenCopy)
            screenCopy.recycle()
        }
        fun forwardToCompact(
            event: MotionEvent,
            lockHorizontal: Boolean = forwardingMinimizedGesture && swipeAxis == IslandSwipeAxis.HORIZONTAL,
        ): Boolean {
            val comp = compactView ?: return false
            val cParams = compactWindowParams ?: return false
            val tParams = touchWindowParams ?: return false
            val copy = MotionEvent.obtain(event)
            // Keep the forwarded pointer on the compact row once horizontal intent is known.
            val verticalOffset = if (lockHorizontal) downRawY - event.rawY else 0f
            copy.offsetLocation(
                tParams.x - cParams.x + compactPressOffset.x,
                tParams.y - cParams.y + compactPressOffset.y + verticalOffset,
            )
            val handled = comp.dispatchTouchEvent(copy)
            copy.recycle()
            return handled
        }
        val tView = View(context).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) {
                    activeTouchGesture = false
                    interacting = false
                    pendingTouchLayoutAfterGesture = false
                    resetVelocityTracker()
                }
            })
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { interacting = true; interactionCount++ }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { interacting = false; interactionCount++ }
                }
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    if (isIslandExpanded) collapseOverlay()
                    return@setOnTouchListener false
                }
                if (isIslandExpanded && (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP)) {
                    scheduleExpandedAutoCollapse()
                }
                val density = context.resources.displayMetrics.density
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        interactivePullActive = false
                        swipeAxis = null
                        forwardedDownToCompact = false
                        forwardingMinimizedGesture = false
                        compactPressOffset = Offset.Zero
                        downRawX = event.rawX
                        downRawY = event.rawY
                        lastRawX = downRawX
                        lastRawY = downRawY
                        resetVelocityTracker()
                        val canSwipeDown = !isIslandExpanded &&
                            swipeDownPullProgress == null &&
                            (!isOverlayMorphing || isSwipeDownCustomExpanded)
                        val stack = currentStack()
                        val isIdle = stack.ordered.isEmpty() && canSwipeDown
                        val swipeZone = if (canSwipeDown) {
                            currentSwipeDownZone(padded = true)
                        } else null
                        val screenX = event.rawX - (compactWindowParams?.x ?: 0)
                        val screenY = event.rawY - (compactWindowParams?.y ?: 0)
                        startedInTopGestureArea = screenY >= 0f && screenY < compactTopGestureBottomPx
                        val touchPaddingPx = ISLAND_TOUCH_PADDING_DP * density
                        if (!isIslandExpanded && !isOverlayMorphing) {
                            val bounds = buildList {
                                if (stack.primary != null) compactSurfaceFrame?.bounds?.let(::add)
                                for (slot in stack.secondary) {
                                    secondarySurfaceFrames[slot.content]?.bounds?.let(::add)
                                }
                            }
                            // Use one translation for the entire gesture so pointer movement stays intact.
                            compactPressOffset = compactIslandPressOffset(
                                Offset(screenX, screenY), bounds, touchPaddingPx,
                            )
                        }
                        val forwardedPress = Offset(screenX, screenY) + compactPressOffset
                        touchedSecondary = stack.secondary.any { slot ->
                            secondarySurfaceFrames[slot.content]?.bounds?.contains(forwardedPress) == true
                        }
                        trackingSwipeDown = swipeZone != null && !touchedSecondary && (
                            isIdle || (
                                screenX >= swipeZone.left && screenX <= swipeZone.right &&
                                    screenY >= swipeZone.top && screenY <= swipeZone.bottom
                                )
                            )
                        if (trackingSwipeDown) {
                            trackingRightShadeSwipe = false
                            resetVelocityTracker()
                            // Recycled via resetVelocityTracker() on ACTION_UP/ACTION_CANCEL, next ACTION_DOWN, and detach.
                            @Suppress("Recycle")
                            velocityTracker = VelocityTracker.obtain()
                            addScreenSpaceVelocitySample(event)
                            val swipeHeightDp = (CustomIslandStore.settings.value.swipeDownIsland?.main?.height ?: 150).toFloat()
                            val cutoutDiameterDp = currentCutoutInfo?.let { islandCameraGeometry(it.radiusPx, density).diameter } ?: 24f
                            pullRangePx = ((swipeHeightDp - cutoutDiameterDp) * density).coerceIn(90f * density, 175f * density)
                        } else {
                            val screenW = (compactWindowParams?.width ?: context.resources.displayMetrics.widthPixels).toFloat()
                            val canRightShade = !isIslandExpanded &&
                                !isOverlayMorphing &&
                                OverlayPreferences.rightSwipeFullShadeEnabledFlow.value &&
                                !ScreenStateTracker.isDeviceLocked.value &&
                                !FullscreenStateTracker.isFullscreenOrGame.value &&
                                !DotAccessibilityService.isNotificationShadeOpenFlow.value &&
                                event.rawX >= screenW * 0.58f
                            trackingRightShadeSwipe = canRightShade
                            if (trackingRightShadeSwipe) {
                                resetVelocityTracker()
                                @Suppress("Recycle")
                                velocityTracker = VelocityTracker.obtain()
                                addScreenSpaceVelocitySample(event)
                            }
                        }
                        val consumed = if (isIdle) {
                            trackingSwipeDown
                        } else {
                            val handled = forwardToCompact(event)
                            forwardedDownToCompact = handled
                            forwardingMinimizedGesture = handled && !isIslandExpanded && !isOverlayMorphing
                            handled || trackingSwipeDown
                        }
                        activeTouchGesture = consumed
                        return@setOnTouchListener consumed
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (forwardingMinimizedGesture || trackingSwipeDown || trackingRightShadeSwipe || interactivePullActive) {
                            lastRawX = event.rawX
                            lastRawY = event.rawY
                            addScreenSpaceVelocitySample(event)
                        }
                        val dx = lastRawX - downRawX
                        val dy = lastRawY - downRawY
                        if (interactivePullActive) {
                            swipeDownPullProgress = interactivePullProgress(dy, pullRangePx)
                            return@setOnTouchListener true
                        }
                        val sensitivity = OverlayPreferences.swipeDownSensitivityFlow.value
                        if (swipeAxis == null && (forwardingMinimizedGesture || trackingSwipeDown || trackingRightShadeSwipe)) {
                            val axisSlop = if (forwardedDownToCompact) touchSlop
                                else minOf(touchSlop, sensitivity.triggerDyDp * density)
                            swipeAxis = if (forwardingMinimizedGesture) {
                                compactIslandSwipeAxis(dx, dy, axisSlop, canSwipeDown = !touchedSecondary)
                            } else {
                                islandSwipeAxis(dx, dy, axisSlop)
                            }
                        }
                        if (trackingSwipeDown && swipeAxis == IslandSwipeAxis.VERTICAL &&
                            isCameraDotSwipeDown(dx = dx, dy = dy, density = density, sensitivity = sensitivity)
                        ) {
                            if (forwardedDownToCompact) {
                                forwardedDownToCompact = false
                                val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                                forwardToCompact(cancel)
                                cancel.recycle()
                            }
                            val initialProgress = interactivePullProgress(dy, pullRangePx)
                            if (beginInteractiveSwipeDownCustomIsland(initialProgress)) {
                                interactivePullActive = true
                                trackingSwipeDown = false
                                view.performIslandHaptic(HapticFeedbackConstants.CLOCK_TICK)
                                return@setOnTouchListener true
                            }
                        }
                        if (forwardedDownToCompact) {
                            forwardToCompact(event)
                            return@setOnTouchListener true
                        }
                        return@setOnTouchListener trackingSwipeDown
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val wasPulling = interactivePullActive
                        val wasTracking = trackingSwipeDown
                        val wasTrackingRightShade = trackingRightShadeSwipe
                        val wasForwarded = forwardedDownToCompact
                        val lockHorizontal = forwardingMinimizedGesture && swipeAxis == IslandSwipeAxis.HORIZONTAL
                        val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                        if (!cancelled && (wasPulling || wasTracking || wasTrackingRightShade)) {
                            lastRawX = event.rawX
                            lastRawY = event.rawY
                            addScreenSpaceVelocitySample(event)
                        }
                        if (wasPulling || wasTracking || wasTrackingRightShade) {
                            velocityTracker?.computeCurrentVelocity(1000)
                        }
                        val finalVelocity = velocityTracker?.yVelocity ?: 0f
                        resetVelocityTracker()
                        activeTouchGesture = false
                        interactivePullActive = false
                        trackingSwipeDown = false
                        trackingRightShadeSwipe = false
                        forwardedDownToCompact = false
                        forwardingMinimizedGesture = false
                        val flushPendingTouchLayout = pendingTouchLayoutAfterGesture
                        pendingTouchLayoutAfterGesture = false
                        val dx = lastRawX - downRawX
                        val dy = lastRawY - downRawY
                        val sensitivity = OverlayPreferences.swipeDownSensitivityFlow.value
                        val verticalSwipe = (swipeAxis ?: islandSwipeAxis(dx, dy, 4f * density)) == IslandSwipeAxis.VERTICAL
                        if (wasTrackingRightShade && (!wasForwarded || verticalSwipe) && shouldTriggerRightShadeSwipe(
                                dxPx = dx,
                                dyPx = dy,
                                density = density,
                                velocityYPxPerSec = finalVelocity,
                                gestureEnded = !cancelled,
                                cancelled = cancelled,
                            )
                        ) {
                            if (wasForwarded) {
                                val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                                forwardToCompact(cancel)
                                cancel.recycle()
                            }
                            view.performIslandHaptic(HapticFeedbackConstants.CLOCK_TICK)
                            DotAccessibilityService.openQuickSettings(context)
                            if (flushPendingTouchLayout) scheduleTouchLayout()
                            return@setOnTouchListener true
                        }
                        if (wasPulling) {
                            val finalProgress = interactivePullProgress(dy, pullRangePx)
                            val commit = shouldCommitSwipeDownPull(
                                progress = finalProgress,
                                velocityYPxPerSec = finalVelocity,
                                density = density,
                                cancelled = cancelled,
                                sensitivity = sensitivity,
                            )
                            if (commit) view.performIslandHaptic(HapticFeedbackConstants.LONG_PRESS)
                            swipeDownReleaseVelocity = if (cancelled) 0f else {
                                islandSwipeProgressVelocity(finalVelocity, pullRangePx)
                            }
                            finishInteractiveSwipeDownCustomIsland(commit)
                            return@setOnTouchListener true
                        }
                        if (!cancelled && wasTracking && verticalSwipe && (isCameraDotSwipeDown(dx, dy, density, sensitivity) ||
                                (dy > 4f * density && finalVelocity > sensitivity.commitVelocityDpPerSec * density))
                        ) {
                            if (wasForwarded) {
                                val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                                forwardToCompact(cancel)
                                cancel.recycle()
                            }
                            view.performIslandHaptic(HapticFeedbackConstants.LONG_PRESS)
                            expandSwipeDownCustomIsland()
                            return@setOnTouchListener true
                        }
                        if (wasForwarded) {
                            val completeHorizontalSwipe = cancelled && lockHorizontal && startedInTopGestureArea &&
                                event.pointerCount == 1 && kotlin.math.abs(dx) > COMPACT_SIDE_SWIPE_THRESHOLD_DP * density
                            if (completeHorizontalSwipe) {
                                // Android may transfer the stream to the status bar after the swipe has reached its threshold.
                                val release = MotionEvent.obtainNoHistory(event).apply { action = MotionEvent.ACTION_UP }
                                forwardToCompact(release, lockHorizontal)
                                release.recycle()
                            } else {
                                forwardToCompact(event, lockHorizontal)
                            }
                        }
                        if (flushPendingTouchLayout) scheduleTouchLayout()
                        return@setOnTouchListener wasForwarded || wasTracking
                    }
                }
                forwardToCompact(event)
            }
        }
        touchView = tView
        islandAccessibility = IslandAccessibility(tView)

        try {
            val compParams = createExpandedLayoutParams()
            compactWindowParams = compParams
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                backdropBlurHost = IslandBackdropBlurHost.attach(context, windowType, compView)
            }
            wm.addView(compView, compParams)
            isOverlayAdded = true
            launchOverlayController.attach()
            // A 90-to-270 degree flip preserves the configuration's landscape orientation.
            // Observe the display itself so the camera anchor still follows that rotation.
            rotationDisplayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            lastDisplayRotation = rotationDisplayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
            rotationDisplayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
            OverlayPreferences.isDebugModeEnabled(context)
            OverlayPreferences.isShowMusicIslandEnabled(context)
            OverlayPreferences.isShowFlashlightIslandEnabled(context)
            OverlayPreferences.getNotificationActivitySettings(context)
            OverlayPreferences.getIslandPriorityOrder(context)
            OverlayPreferences.initializeMusicSettings(context)
            seenActivitySignatures.clear()
            NotificationActivityState.eligibleActivities.value.forEach {
                seenActivitySignatures[it.key] = autoExpandActivitySignature(it)
            }
            seenCustomNotifSignatures.clear()
            CustomIslandNotifications.active.value.values.forEach {
                seenCustomNotifSignatures[it.key] = customNotificationAnnouncementSignature(it)
            }
            observeMediaState()
            observeFlashlightState()
            observeNotificationActivityState()
            observeAutoExpandActivities()
            observePriorityOrder()
            observeDebugMode()
            observeCustomIsland()
            controllerScope.launch {
                combine(
                    CustomIslandNotifications.active,
                    ScreenStateTracker.isDeviceLocked,
                    ScreenStateTracker.lockScreenNotificationPolicy,
                    NotificationActivityState.eligibleActivities,
                ) { _, _, _, _ -> Unit }
                    .collect { updateOverlayLayout() }
            }
            controllerScope.launch {
                combine(
                    IslandAnnouncementState.liveUpdateAnnouncement,
                    IslandAnnouncementState.customNotificationAnnouncement,
                ) { _, _ -> Unit }
                    .collect { updateOverlayLayout() }
            }
            observeCutoutConfig()
            observeScreenAndAutoCollapse()
            controllerScope.launch {
                launchOverlayController.isAnimatingFlow.collect {
                    syncDrawWindowVisibility()
                }
            }
            updateOverlayLayout()
        } catch (e: Exception) {
            dismiss()
            e.printStackTrace()
        }

    }

    @androidx.compose.runtime.Composable
    private fun OverlayRootContent(initialCutout: CutoutInfo) {
        LarpDotTheme(darkTheme = true) {
            val mediaTrack by MediaPlaybackState.currentTrack.collectAsState()
            val isMusicActiveNow by MediaPlaybackState.isMusicActive.collectAsState()
            val showMusicIsland by OverlayPreferences.showMusicIslandFlow.collectAsState()
            val hideMedia by ForegroundAppTracker.shouldHideMedia.collectAsState()
            val isFlashlightOn by FlashlightController.isFlashlightOn.collectAsState()
            val showFlashlightIsland by OverlayPreferences.showFlashlightIslandFlow.collectAsState()
            val debugModeEnabled by OverlayPreferences.isDebugModeFlow.collectAsState()
            val activeCutout = currentCutoutInfo ?: initialCutout
            val primaryActivity by NotificationActivityState.current.collectAsState()
            val shortTermActivities by NotificationActivityState.shortTermActivities.collectAsState()
            val priorityOrder by OverlayPreferences.islandPriorityOrderFlow.collectAsState()
            val customIslandSettings by CustomIslandStore.settings.collectAsState()
            val customIslands = customIslandSettings.activeIslands
            val eligibleActivities by NotificationActivityState.eligibleActivities.collectAsState()
            val customNotifications by CustomIslandNotifications.active.collectAsState()
            val deviceLocked by ScreenStateTracker.isDeviceLocked.collectAsState()
            val lockScreenPolicy by ScreenStateTracker.lockScreenNotificationPolicy.collectAsState()
            val foregroundPackage by ForegroundAppTracker.foregroundPackage.collectAsState()
            val hideInRelatedApp by OverlayPreferences.hideInRelatedAppFlow.collectAsState()
            val activeExpandedType by expandedType.collectAsState()
            val rev = dismissalRevision
            LaunchedEffect(primaryActivity, shortTermActivities, eligibleActivities) {
                pruneDismissedActivities(primaryActivity, shortTermActivities, eligibleActivities)
            }

            val snapshot = remember(
                mediaTrack,
                isMusicActiveNow,
                showMusicIsland,
                hideMedia,
                isFlashlightOn,
                showFlashlightIsland,
                primaryActivity,
                shortTermActivities,
                priorityOrder,
                customIslands,
                eligibleActivities,
                customNotifications,
                deviceLocked,
                lockScreenPolicy,
                foregroundPackage,
                hideInRelatedApp,
                rev,
            ) {
                resolveVisibleSnapshot(
                    track = mediaTrack,
                    musicEnabled = isMusicActiveNow,
                    showMusic = showMusicIsland,
                    hideMedia = hideMedia,
                    flashlightOn = isFlashlightOn,
                    showFlashlight = showFlashlightIsland,
                    primaryActivity = primaryActivity,
                    shortTerms = shortTermActivities,
                    priorityOrder = priorityOrder,
                    customIslands = customIslands,
                    eligibleActivities = eligibleActivities,
                    customNotifications = customNotifications,
                    deviceLocked = deviceLocked,
                    lockScreenPolicy = lockScreenPolicy,
                    foregroundPackage = foregroundPackage,
                    hideInRelatedApp = hideInRelatedApp,
                    pruneDismissals = false,
                )
            }
            val compactSlot = snapshot.stack.primary?.content
            val secondaryTypes = remember(snapshot.stack) { snapshot.stack.secondary.map { it.content } }
            val expandedOwner = IslandSlot(
                type = activeExpandedType,
                activityKey = retainedExpandedActivity?.key.takeIf { activeExpandedType == IslandType.NOTIFICATION_ACTIVITY },
                customIslandId = expandedCustomIsland?.id.takeIf { activeExpandedType == IslandType.CUSTOM },
            )

            LaunchedEffect(compactSlot) {
                if (compactSlot == null) compactSurfaceFrame = null
                scheduleTouchLayout()
            }
            LaunchedEffect(secondaryTypes) {
                secondarySurfaceFrames.keys.toList().forEach { slot ->
                    if (slot !in secondaryTypes) {
                        secondarySurfaceFrames.remove(slot)
                        secondarySurfaceScales.remove(slot)
                        secondarySurfaceStretches.remove(slot)
                        scheduleTouchLayout()
                    }
                }
            }

            val glanceSettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
            var idle by remember { mutableStateOf(false) }
            val morphing = isIslandExpanded || isOverlayMorphing || swipeDownPullProgress != null
            LaunchedEffect(glanceSettings.stillWhenIdle, morphing, interacting, interactionCount) {
                idle = false
                if (glanceSettings.stillWhenIdle && !morphing && !interacting) {
                    delay(5_000)
                    idle = true
                }
            }
            val haptic = LocalHapticFeedback.current
            val accessibility = LocalAccessibilityManager.current
            var controlError by remember { mutableStateOf<String?>(null) }
            var feedbackRevision by remember { mutableIntStateOf(0) }
            val controlActions = remember(controllerScope, haptic) {
                IslandControlActions(controllerScope) { error ->
                    if (error == null) haptic.performIslandHaptic(HapticFeedbackType.Confirm)
                    else islandAccessibility?.announce(error)
                    controlError = error
                    feedbackRevision++
                }
            }
            LaunchedEffect(feedbackRevision) {
                if (controlError != null) {
                    delay(accessibility?.calculateRecommendedTimeoutMillis(2_600, containsText = true) ?: 2_600)
                    controlError = null
                }
            }
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalIslandStill provides (idle && !interacting && !morphing && glanceSettings.stillWhenIdle),
                    LocalIslandControlFeedback provides controlActions,
                    LocalIslandAccessibility provides islandAccessibility,
                    LocalIslandBackdropBlurHost provides backdropBlurHost,
                ) {
                    CompactIslandOverlay(
                        cutoutInfo = activeCutout,
                        mediaInfo = mediaTrack,
                        visibleStack = snapshot.stack,
                        eligibleActivities = snapshot.visibleEligibleActivities,
                        notificationActivity = snapshot.currentActivity,
                        shortTermActivities = snapshot.visibleShortTerms,
                        customIslands = snapshot.visibleCustomIslands,
                        hasSwipeDownCustomIsland = customIslandSettings.swipeDownIsland != null,
                        onOpenSwipeDownCustomIsland = ::expandSwipeDownCustomIsland,
                        isExpanded = morphing,
                        isExiting = isHiding && !morphing,
                        hideCompactPill = isCompactSurfaceHidden && (isSwipeDownCustomExpanded || expandedOwner == compactSlot),
                        hiddenSecondarySlot = expandedOwner.takeIf { isCompactSurfaceHidden && !isSwipeDownCustomExpanded },
                        onExpand = ::expandOverlay,
                        onDismiss = { type, slot -> dismissIsland(type, slot) },
                        onCompactFrameChanged = { frame ->
                            if (compactSurfaceFrame != frame) {
                                val previous = compactSurfaceFrame
                                val boundsChanged = previous?.bounds != frame.bounds || previous.attachedBounds != frame.attachedBounds
                                compactSurfaceFrame = frame
                                if (boundsChanged) scheduleTouchLayout()
                            }
                        },
                        onCompactScaleChanged = { scale ->
                            if (compactPressScale != scale) compactPressScale = scale
                        },
                        onCompactStretchChanged = { stretch ->
                            if (compactStretch != stretch) compactStretch = stretch
                        },
                        onSecondaryFrameChanged = { slot, frame ->
                            if (slot in secondaryTypes && secondarySurfaceFrames[slot] != frame) {
                                val previous = secondarySurfaceFrames[slot]
                                val boundsChanged = previous?.bounds != frame.bounds || previous.attachedBounds != frame.attachedBounds
                                secondarySurfaceFrames[slot] = frame
                                if (boundsChanged) scheduleTouchLayout()
                            }
                        },
                        onSecondaryScaleChanged = { type, scale ->
                            if (type in secondaryTypes && secondarySurfaceScales[type] != scale) {
                                secondarySurfaceScales[type] = scale
                            }
                        },
                        onSecondaryStretchChanged = { type, stretch ->
                            if (type in secondaryTypes && secondarySurfaceStretches[type] != stretch) {
                                secondarySurfaceStretches[type] = stretch
                            }
                        },
                        onFlashlightToggle = controlActions::toggleFlashlight,
                        onAppLaunch = ::handleAppLaunch,
                        onExitStateChanged = { compactExitFinished = it },
                    )
                    // Draw the card over the stationary compact stack.
                    if (morphing) expansionSourceFrame?.let { source ->
                        val slot = selectedSlot
                        val liveFrame = when {
                            isSwipeDownCustomExpanded || expandedOwner == compactSlot -> compactSurfaceFrame
                            expandedOwner in secondaryTypes -> secondarySurfaceFrames[expandedOwner]
                            else -> null
                        }
                        val expandedActivityKey = retainedExpandedActivity?.key
                        val expandedNotificationActivity = expandedActivityKey?.let { key ->
                            resolveIslandSlotActivity(
                                slot = IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = key),
                                primaryActivity = snapshot.currentActivity,
                                shortTerms = snapshot.visibleShortTerms,
                                eligibleActivities = snapshot.visibleEligibleActivities,
                            ) ?: retainedExpandedActivity?.takeUnless { it.kind == NotificationActivityKind.GLANCE }
                        }
                        IslandSurfaceOverlay(
                            cutoutInfo = activeCutout,
                            mediaInfo = mediaTrack,
                            notificationActivity = expandedNotificationActivity,
                            expandedType = activeExpandedType,
                            fromTinyDot = slot != null,
                            isExpanded = isIslandExpanded,
                            sourceFrame = source,
                            returnFrame = liveFrame,
                            onCollapse = ::collapseOverlay,
                            onFirstFrameDrawn = {
                                if (isIslandExpanded || swipeDownPullProgress != null) isCompactSurfaceHidden = true
                            },
                            onExitFinished = ::finishCollapse,
                            onExpandedBoundsChanged = { bounds ->
                                if (expandedCardBounds != bounds) {
                                    expandedCardBounds = bounds
                                    scheduleTouchLayout()
                                }
                            },
                            compactPressScale = expansionSourceScale,
                            compactStretch = expansionSourceStretch,
                            configuredCustomIsland = expandedCustomIsland,
                            campfireSlots = snapshot.stack.ordered.map { it.content },
                            onCampfireSlot = { requested ->
                                val active = currentStack().ordered.firstOrNull { it.content == requested }?.content
                                if (active != null && isSwipeDownCustomExpanded && isIslandExpanded && !ScreenStateTracker.isDeviceLocked.value) {
                                    expandOverlayInternal(
                                        type = active.type, slot = active.takeUnless { it == compactSlot },
                                        source = secondarySurfaceFrames[active] ?: compactSurfaceFrame ?: source,
                                        autoExpandedKey = null, initialActivity = active.activity,
                                        customOverride = snapshot.visibleCustomIslands.firstOrNull { it.id == active.customIslandId },
                                        switchingFromCampfire = true,
                                    )
                                }
                            },
                            interactiveProgress = swipeDownPullProgress,
                            interactiveReleaseVelocity = swipeDownReleaseVelocity,
                            onAppLaunch = ::handleAppLaunch,
                            onRequestKeyboardFocus = ::setKeyboardFocusRequested,
                            onDismissIsland = {
                                if (isIslandExpanded) {
                                    if (isSwipeDownCustomExpanded) collapseOverlay()
                                    else dismissIsland(activeExpandedType, expandedOwner, ::collapseOverlay)
                                }
                            },
                        )
                    }
                }
                controlError?.takeUnless { isHiding }?.let { error ->
                    BoxWithConstraints(Modifier.matchParentSize()) {
                        val density = LocalDensity.current
                        val height = minOf(maxHeight, LocalConfiguration.current.screenHeightDp.dp)
                        val bounds = expandedCardBounds ?: compactSurfaceFrame?.bounds
                        val offset = with(density) { (bounds?.bottom ?: (activeCutout.centerY + activeCutout.radiusPx)).toDp() }
                        val placement = when {
                            activeCutout.edge == CutoutEdge.BOTTOM -> {
                                val inset = with(density) {
                                    (bounds?.height ?: activeCutout.radiusPx * 2f).toDp()
                                }
                                Modifier.align(Alignment.BottomCenter).offset(y = -inset - 12.dp)
                            }
                            offset + 64.dp > height -> {
                                Modifier.align(Alignment.BottomCenter).offset(y = height - maxHeight).padding(bottom = 8.dp)
                            }
                            else -> Modifier.align(Alignment.TopCenter).offset(y = offset.coerceAtLeast(0.dp) + 8.dp)
                        }
                        IslandControlFeedbackChip(message = error, modifier = placement)
                    }
                }
                if (debugModeEnabled) {
                    val cutoutMode = islandCutoutMode(activeCutout)
                    Canvas(Modifier.fillMaxSize()) {
                        drawCameraCutoutOutline(activeCutout, cutoutMode)
                    }
                }
            }
        }
    }

    private fun beginInteractiveSwipeDownCustomIsland(initialProgress: Float): Boolean {
        if (!isOverlayAdded || isHiding || isIslandExpanded) return false
        if (isOverlayMorphing && !isSwipeDownCustomExpanded) return false
        val swipeDown = CustomIslandStore.settings.value.swipeDownIsland ?: return false
        val cutout = currentCutoutInfo ?: return false
        if (!swipeDown.hasExpandedContent) return false

        MediaPlaybackState.dismissSongAnnouncement()
        IslandAnnouncementState.dismissAll()
        isSongAnnouncementActive = false

        _expandedType.value = IslandType.CUSTOM
        selectedSlot = null
        clearPendingAutoExpansions()
        autoExpandedActivityKey = null
        autoExpandedHasOwnTimer = false
        retainedExpandedActivity = null
        expandedCustomIsland = swipeDown
        isSwipeDownCustomExpanded = true
        expansionSourceFrame = compactSurfaceFrame ?: cutoutOriginFrame(cutout)
        expandedCardBounds = null
        expansionSourceScale = compactPressScale
        expansionSourceStretch = compactStretch
        isIslandExpanded = false
        isOverlayMorphing = true
        swipeDownReleaseVelocity = 0f
        swipeDownPullProgress = initialProgress

        syncDrawWindowVisibility()
        return true
    }

    private fun finishInteractiveSwipeDownCustomIsland(commit: Boolean) {
        if (swipeDownPullProgress == null) return
        swipeDownPullProgress = null
        if (!isOverlayAdded || isHiding) {
            finishCollapse()
            return
        }
        if (commit && CustomIslandStore.settings.value.swipeDownIsland != null) {
            isIslandExpanded = true
            isOverlayMorphing = true
            DotAccessibilityService.dismissNotificationShade()
            scheduleExpandedAutoCollapse()
            layoutTouchWindow()
        } else {
            isIslandExpanded = false
            isOverlayMorphing = true
            expandedCardBounds = null
            layoutTouchWindow()
        }
        syncDrawWindowVisibility()
    }

    private fun expandSwipeDownCustomIsland() {
        val swipeDown = CustomIslandStore.settings.value.swipeDownIsland ?: return
        val cutout = currentCutoutInfo ?: return
        DotAccessibilityService.dismissNotificationShade()
        expandOverlayInternal(
            type = IslandType.CUSTOM,
            slot = null,
            source = compactSurfaceFrame ?: cutoutOriginFrame(cutout),
            autoExpandedKey = null,
            initialActivity = null,
            customOverride = swipeDown,
            swipeDownCustom = true,
        )
    }

    private fun expandOverlay(owner: IslandSlot, fromCenter: Boolean, source: CompactIslandFrame) {
        val custom = owner.customIslandId?.let { id ->
            CustomIslandStore.settings.value.activeIslands.firstOrNull { it.id == id } ?: return
        }
        expandOverlayInternal(
            type = owner.type,
            slot = owner.takeUnless { fromCenter },
            source = source,
            autoExpandedKey = null,
            initialActivity = owner.activity,
            customOverride = custom,
        )
    }

    private fun expandOverlayInternal(
        type: IslandType,
        slot: IslandSlot?,
        source: CompactIslandFrame,
        autoExpandedKey: String?,
        initialActivity: NotificationActivityInfo?,
        customOverride: CustomIsland? = null,
        swipeDownCustom: Boolean = false,
        switchingFromCampfire: Boolean = false,
    ) {
        if (!isOverlayAdded || isHiding || (!switchingFromCampfire && (isOverlayMorphing || isIslandExpanded))) return
        if (type == IslandType.CUSTOM) {
            val targetId = slot?.customIslandId ?: currentStack().primary?.content?.customIslandId
            val custom = customOverride
                ?: CustomIslandStore.settings.value.activeIslands.firstOrNull { it.id == targetId }
                ?: CustomIslandStore.settings.value.activeIsland
                ?: return
            if (!custom.hasExpandedContent) return
            expandedCustomIsland = custom
            isSwipeDownCustomExpanded = swipeDownCustom
        } else {
            isSwipeDownCustomExpanded = false
        }

        MediaPlaybackState.dismissSongAnnouncement()
        IslandAnnouncementState.dismissAll()
        isSongAnnouncementActive = false

        _expandedType.value = type
        selectedSlot = slot
        autoExpandedActivityKey = autoExpandedKey
        retainedExpandedActivity = initialActivity
        expansionSourceFrame = source
        expandedCardBounds = null
        expansionSourceScale = if (slot == null) compactPressScale else secondarySurfaceScales[slot] ?: 1f
        expansionSourceStretch = if (slot == null) compactStretch else secondarySurfaceStretches[slot] ?: 0f
        isIslandExpanded = true
        isOverlayMorphing = true

        if (autoExpandedKey == null) {
            clearPendingAutoExpansions()
            autoExpandedHasOwnTimer = false
            scheduleExpandedAutoCollapse()
        }
        syncDrawWindowVisibility()
        layoutTouchWindow()
    }

    private fun cutoutOriginFrame(cutout: CutoutInfo): CompactIslandFrame {
        val density = context.resources.displayMetrics.density
        val camera = islandCameraGeometry(cutout.radiusPx, density)
        val sizePx = camera.diameter * density
        val left = cutout.centerX - sizePx / 2f
        val top = cutout.centerY - sizePx / 2f
        return CompactIslandFrame(
            bounds = Rect(left, top, left + sizePx, top + sizePx),
        )
    }

    private fun clearPendingAutoExpansions() {
        pendingAutoExpandDrainJob?.cancel()
        pendingAutoExpandDrainJob = null
        pendingAutoExpandQueue.clear()
    }

    private fun autoExpandActivity(
        info: NotificationActivityInfo,
        settings: NotificationActivitySettings,
        fromQueue: Boolean = false,
    ) {
        if (!isOverlayAdded || isHiding) return
        val cutout = currentCutoutInfo ?: return
        if (swipeDownPullProgress != null) return
        if (isIslandExpanded && autoExpandedActivityKey == null) return

        val needsOwnTimer = fromQueue || !info.isSystemActivity || isPermanentShortTermAlert(info, settings)

        // Same activity already temporarily expanded: update its content in place.
        if (isIslandExpanded && autoExpandedActivityKey == info.key) {
            retainedExpandedActivity = info
            if (autoExpandedHasOwnTimer || needsOwnTimer) {
                autoExpandedHasOwnTimer = true
                scheduleAutoExpandCollapseTimer(info.key)
            }
            return
        }

        // Another activity is currently temporarily expanded or still collapsing: wait until it hides itself.
        if (isIslandExpanded || isOverlayMorphing) {
            pendingAutoExpandQueue.enqueue(info)
            return
        }

        pendingAutoExpandDrainJob?.cancel()
        pendingAutoExpandDrainJob = null
        autoCollapseJob?.cancel()
        autoCollapseJob = null
        cancelExpandedAutoCollapse()
        autoExpandedHasOwnTimer = needsOwnTimer

        expandOverlayInternal(
            type = IslandType.NOTIFICATION_ACTIVITY,
            slot = null,
            source = compactSurfaceFrame ?: cutoutOriginFrame(cutout),
            autoExpandedKey = info.key,
            initialActivity = info,
        )

        if (autoExpandedHasOwnTimer) {
            scheduleAutoExpandCollapseTimer(info.key)
        }
    }

    private fun autoExpandMusic() {
        if (!OverlayPreferences.showMusicIslandFlow.value) return
        if (ForegroundAppTracker.shouldHideMedia.value) return
        val track = MediaPlaybackState.currentTrack.value
        if (!track.hasMedia || dismissalTracker.isMediaDismissed(mediaDismissToken(track))) return
        autoExpandTemporary(type = IslandType.MEDIA, key = AUTO_EXPAND_MUSIC_KEY)
    }

    private fun autoExpandCustomIsland(island: CustomIsland) {
        if (!island.hasExpandedContent) return
        autoExpandTemporary(
            type = IslandType.CUSTOM,
            key = "$AUTO_EXPAND_CUSTOM_PREFIX${island.id}",
            customOverride = island,
        )
    }

    private fun autoExpandTemporary(
        type: IslandType,
        key: String,
        customOverride: CustomIsland? = null,
    ) {
        if (!isOverlayAdded || isHiding || swipeDownPullProgress != null) return
        if (!ScreenStateTracker.isScreenOn.value) return
        val cutout = currentCutoutInfo ?: return
        if (isIslandExpanded && autoExpandedActivityKey == null) return

        if (isIslandExpanded && autoExpandedActivityKey == key) {
            if (customOverride != null) expandedCustomIsland = customOverride
            scheduleAutoExpandCollapseTimer(key)
            return
        }
        if (isIslandExpanded || isOverlayMorphing) return

        autoCollapseJob?.cancel()
        autoCollapseJob = null
        cancelExpandedAutoCollapse()
        autoExpandedHasOwnTimer = true
        expandOverlayInternal(
            type = type,
            slot = null,
            source = compactSurfaceFrame ?: cutoutOriginFrame(cutout),
            autoExpandedKey = key,
            initialActivity = null,
            customOverride = customOverride,
        )
        scheduleAutoExpandCollapseTimer(key)
    }

    private fun scheduleAutoExpandCollapseTimer(activityKey: String) {
        autoCollapseJob?.cancel()
        autoCollapseJob = controllerScope.launch {
            delay(AUTO_EXPAND_DURATION_MS)
            if (isIslandExpanded && autoExpandedActivityKey == activityKey) {
                collapseOverlay()
            }
        }
    }

    private fun scheduleNextQueuedAutoExpand() {
        if (!isOverlayAdded || isHiding || isIslandExpanded || isOverlayMorphing || swipeDownPullProgress != null) return
        if (!pendingAutoExpandQueue.isNotEmpty() || !ScreenStateTracker.isScreenOn.value) return
        pendingAutoExpandDrainJob?.cancel()
        pendingAutoExpandDrainJob = controllerScope.launch {
            delay(AUTO_EXPAND_QUEUE_GAP_MS)
            drainNextAutoExpandAlert()
        }
    }

    private fun drainNextAutoExpandAlert() {
        pendingAutoExpandDrainJob = null
        if (!isOverlayAdded || isHiding || isIslandExpanded || isOverlayMorphing || swipeDownPullProgress != null) return
        if (!ScreenStateTracker.isScreenOn.value) {
            pendingAutoExpandQueue.clear()
            return
        }
        val settings = OverlayPreferences.notificationActivitySettingsFlow.value
        val foreground = ForegroundAppTracker.foregroundPackage.value
        val hideInRelatedApp = OverlayPreferences.hideInRelatedAppFlow.value
        val visibleEligible = filterActivitiesForForeground(
            activities = NotificationActivityState.eligibleActivities.value,
            hideInRelatedApp = hideInRelatedApp,
            foregroundPackage = foreground,
        )
        while (pendingAutoExpandQueue.isNotEmpty()) {
            val next = pendingAutoExpandQueue.pollNext(dismissalTracker::isActivityDismissed) ?: return
            val current = visibleEligible.firstOrNull { it.key == next.key }
            val nearTurn = current?.kind == NotificationActivityKind.NAVIGATION && settings.turnDistanceMeters > 0 &&
                NavigationApproach.parse(current)?.second?.let { it <= settings.turnDistanceMeters } == true
            if (!settings.allowsAutoExpand(next) && !nearTurn) continue
            if (shouldHideForForegroundApp(hideInRelatedApp, foreground, next.packageName)) continue
            val live = visibleEligible.firstOrNull { it.key == next.key } ?: next
            autoExpandActivity(live, settings, fromQueue = true)
            return
        }
    }

    private fun scheduleExpandedAutoCollapse() {
        expandedInactivityJob?.cancel()
        expandedInactivityJob = null
        if (!isOverlayAdded || !isIslandExpanded || isKeyboardFocusRequested || autoExpandedActivityKey != null) return
        val delayMs = resolveExpandedAutoCollapseDelayMs(OverlayPreferences.expandedAutoCollapseSecondsFlow.value) ?: return
        expandedInactivityJob = controllerScope.launch {
            delay(delayMs)
            if (isOverlayAdded && isIslandExpanded && autoExpandedActivityKey == null) {
                collapseOverlay()
            }
        }
    }

    private fun cancelExpandedAutoCollapse() {
        expandedInactivityJob?.cancel()
        expandedInactivityJob = null
    }

    fun collapseOverlay() {
        autoCollapseJob?.cancel()
        autoCollapseJob = null
        cancelExpandedAutoCollapse()
        if (!isOverlayAdded || !isIslandExpanded) return

        isIslandExpanded = false
        isOverlayMorphing = true
        expandedCardBounds = null
        layoutTouchWindow()
    }

    private fun finishCollapse() {
        if (!isOverlayAdded || isIslandExpanded || !isOverlayMorphing) return
        cancelExpandedAutoCollapse()
        if (isKeyboardFocusRequested) {
            isKeyboardFocusRequested = false
            updateOverlayLayout()
        }
        isCompactSurfaceHidden = false
        selectedSlot = null
        autoExpandedActivityKey = null
        autoExpandedHasOwnTimer = false
        retainedExpandedActivity = null
        expandedCustomIsland = null
        isSwipeDownCustomExpanded = false
        swipeDownPullProgress = null
        isOverlayMorphing = false
        expansionSourceFrame = null
        expandedCardBounds = null
        expansionSourceScale = 1f
        expansionSourceStretch = 0f
        val stack = currentStack()
        if (stack.ordered.isNotEmpty() || CustomIslandStore.settings.value.swipeDownIsland != null) {
            layoutTouchWindow(precomputedStack = stack)
        } else {
            removeTouchWindow()
        }
        syncDrawWindowVisibility(precomputedStack = stack)
        scheduleNextQueuedAutoExpand()
    }

    private fun handleAppLaunch(request: IslandLaunchRequest) {
        val cutout = currentCutoutInfo ?: return
        if (request.fromExpanded && (isIslandExpanded || isOverlayMorphing)) {
            isIslandExpanded = false
            finishCollapse()
        }
        launchOverlayController.play(
            request = request,
            cutout = cutout,
            windowOffsetX = compactWindowParams?.x ?: 0,
            windowOffsetY = compactWindowParams?.y ?: 0,
        )
        syncDrawWindowVisibility()
    }

    /** Hide the translucent draw surface when completely idle so SurfaceFlinger skips compositing it. */
    private fun syncDrawWindowVisibility(precomputedStack: IslandStack<IslandSlot>? = null) {
        _isExpandedOrMorphing.value = isIslandExpanded ||
            isOverlayMorphing ||
            swipeDownPullProgress != null ||
            launchOverlayController.isAnimatingFlow.value
        val view = compactView ?: return
        val stack = precomputedStack ?: currentStack()
        val active = isHiding || stack.ordered.isNotEmpty() ||
            isIslandExpanded ||
            isOverlayMorphing ||
            OverlayPreferences.isDebugModeFlow.value
        if (active) {
            idleHideJob?.cancel()
            idleHideJob = null
            if (view.visibility != View.VISIBLE) view.visibility = View.VISIBLE
        } else if (view.visibility != View.GONE && idleHideJob?.isActive != true) {
            idleHideJob = controllerScope.launch {
                awaitCompactExit()
                if (isOverlayAdded &&
                    !isHiding &&
                    currentStack().ordered.isEmpty() &&
                    !isIslandExpanded &&
                    !isOverlayMorphing &&
                    !OverlayPreferences.isDebugModeFlow.value
                ) {
                    compactView?.visibility = View.GONE
                }
            }
        }
    }

    private suspend fun awaitCompactExit() {
        withTimeoutOrNull(OVERLAY_EXIT_TIMEOUT_MS) {
            snapshotFlow { compactExitFinished }.first { it }
        }
    }

    private val touchLayoutUpdate = Runnable {
        if (isOverlayAdded) layoutTouchWindow()
    }

    private fun scheduleTouchLayout() {
        compactView?.let { view ->
            view.removeCallbacks(touchLayoutUpdate)
            if (touchView == null) {
                view.post(touchLayoutUpdate)
            } else {
                // Coalesce rapid per-frame animation bounds updates so WindowManager IPC doesn't stutter dots.
                view.postDelayed(touchLayoutUpdate, 40L)
            }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private fun extractTopSystemGestureInsetPx(insets: WindowInsets): Float {
        val statusTop = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        val gestureTop = insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures()).top
        val mandatoryTop = insets.getInsetsIgnoringVisibility(WindowInsets.Type.mandatorySystemGestures()).top
        val cutoutTop = insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout()).top
        return maxOf(statusTop, gestureTop, mandatoryTop, cutoutTop).toFloat()
    }

    private val statusBarHeightResId: Int by lazy(LazyThreadSafetyMode.NONE) {
        resolveStatusBarHeightResId()
    }

    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun resolveStatusBarHeightResId(): Int =
        context.resources.getIdentifier("status_bar_height", "dimen", "android")

    private fun topStatusBarGestureBottomPx(density: Float): Float {
        val metricsInset = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = windowManager ?: context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.currentWindowMetrics?.windowInsets?.let(::extractTopSystemGestureInsetPx) ?: 0f
        } else 0f
        val dimenInset = if (statusBarHeightResId > 0) context.resources.getDimensionPixelSize(statusBarHeightResId).toFloat() else 0f
        return maxOf(liveTopSystemGestureInsetPx, metricsInset, dimenInset).coerceIn(0f, 80f * density)
    }

    private fun currentSwipeDownZone(
        padded: Boolean = false,
        hasPrimary: Boolean = currentStack().primary != null,
    ): Rect? {
        if (CustomIslandStore.settings.value.swipeDownIsland == null) return null
        // A visible island already provides the pull-down target. The wider camera
        // target is only needed when the island is idle.
        if (hasPrimary) {
            val bounds = compactSurfaceFrame?.bounds ?: return null
            return if (padded) bounds.inflate(ISLAND_TOUCH_PADDING_DP * context.resources.displayMetrics.density)
            else bounds
        }
        val cutout = currentCutoutInfo ?: return null
        val dm = context.resources.displayMetrics
        val density = dm.density
        val screenWidth = (compactWindowParams?.width ?: dm.widthPixels).toFloat()
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val statusBarBottomPx = if (isLandscape) 0f else topStatusBarGestureBottomPx(density)
        val base = cameraDotSwipeBounds(
            cameraCenterX = cutout.centerX,
            cameraCenterY = cutout.centerY,
            cameraRadiusPx = cutout.radiusPx,
            screenWidthPx = screenWidth,
            density = density,
            isLandscape = isLandscape,
            sensitivity = OverlayPreferences.swipeDownSensitivityFlow.value,
            statusBarBottomPx = statusBarBottomPx,
        )
        if (!padded) return base
        val pad = ISLAND_TOUCH_PADDING_DP * density
        return Rect(
            left = (base.left - pad).coerceAtLeast(0f),
            top = (base.top - pad).coerceAtLeast(0f),
            right = (base.right + pad).coerceAtMost(screenWidth),
            bottom = base.bottom + pad,
        )
    }

    @android.annotation.SuppressLint("RtlHardcoded")
    private fun layoutTouchWindow(precomputedStack: IslandStack<IslandSlot>? = null) {
        if (isHiding) {
            IslandBackdropLuminanceTracker.updateIslandRegion(null)
            removeTouchWindow()
            return
        }
        // Android keeps sending an active gesture beyond the window's bounds. Keep
        // the window stationary so those moves retain their original coordinates.
        if ((activeTouchGesture || swipeDownPullProgress != null) && touchAdded) {
            pendingTouchLayoutAfterGesture = true
            return
        }
        val wm = windowManager ?: return
        val view = touchView ?: return

        // One shared touch-region path for both compact and expanded islands.
        // Expanded mode sizes touchView strictly to the expanded card and uses
        // FLAG_WATCH_OUTSIDE_TOUCH so taps outside the card both collapse it and pass through.
        val stack = precomputedStack ?: currentStack()
        val secondaryBounds = stack.secondary.mapNotNull { secondarySurfaceFrames[it.content]?.bounds }
        val swipeDownBounds = if (!isIslandExpanded) {
            currentSwipeDownZone(padded = false, hasPrimary = stack.primary != null)
        } else null
        val compactBounds = if (stack.primary != null) compactSurfaceFrame?.bounds else null
        val winOffsetX = (compactWindowParams?.x ?: 0).toFloat()
        val winOffsetY = (compactWindowParams?.y ?: 0).toFloat()
        val density = context.resources.displayMetrics.density
        compactTopGestureBottomPx = if (!isIslandExpanded && currentCutoutInfo?.edge == CutoutEdge.TOP) {
            (topStatusBarGestureBottomPx(density) - winOffsetY).coerceAtLeast(0f)
        } else 0f
        // With no primary island, the camera gesture still needs an accessible entry point.
        islandAccessibility?.setMode(
            isExpanded = isIslandExpanded,
            fallback = ::expandSwipeDownCustomIsland.takeIf { stack.primary == null && swipeDownBounds != null },
        )
        val bounds = activeIslandTouchBounds(
            isExpanded = isIslandExpanded,
            expandedBounds = expandedCardBounds,
            compactBounds = compactBounds,
            secondaryBounds = secondaryBounds,
            swipeDownBounds = swipeDownBounds,
        )
        if (isIslandExpanded) {
            _compactIslandBoundsPx.value = emptyList()
            _compactIslandRightEdgePx.value = 0f
        } else {
            val primaryVisualBounds = compactSurfaceFrame?.attachedBounds ?: compactBounds
            val secondaryVisualBounds = stack.secondary.mapNotNull { slot ->
                secondarySurfaceFrames[slot.content]?.let { it.attachedBounds ?: it.bounds }
            }
            _compactIslandBoundsPx.value = (listOfNotNull(primaryVisualBounds.takeIf { compactBounds != null }) + secondaryVisualBounds)
                .map { it.translate(winOffsetX, winOffsetY) }
            _compactIslandRightEdgePx.value = (listOfNotNull(compactBounds) + secondaryBounds)
                .maxOfOrNull { it.right + winOffsetX } ?: 0f
        }
        val samplePrimary = (if (isIslandExpanded) expandedCardBounds else compactBounds)
            ?.translate(winOffsetX, winOffsetY)
        val sampleExcluded = if (isIslandExpanded) {
            emptyList()
        } else {
            secondaryBounds.map { it.translate(winOffsetX, winOffsetY) }
        }
        IslandBackdropLuminanceTracker.updateIslandRegion(samplePrimary, sampleExcluded)
        val region = islandTouchRegion(
            bounds, ISLAND_TOUCH_PADDING_DP * density,
        )
        if (region == null) {
            removeTouchWindow()
            return
        }
        val exclusionSizeChanged = !touchAdded ||
            touchWindowParams?.width != region.width ||
            touchWindowParams?.height != region.height
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && exclusionSizeChanged) {
            view.systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, region.width, region.height))
        }
        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val tParams = WindowManager.LayoutParams(
            region.width, region.height, windowType,
            if (isIslandExpanded) baseFlags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else baseFlags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = region.left + (compactWindowParams?.x ?: 0)
            y = region.top + (compactWindowParams?.y ?: 0)
            windowAnimations = 0
            applyCutoutMode(this)
        }
        val geometryChanged = tParams.geometryDiffersFrom(touchWindowParams)
        touchWindowParams = tParams

        try {
            if (touchAdded && geometryChanged) {
                wm.updateViewLayout(view, tParams)
            } else if (!touchAdded) {
                wm.addView(view, tParams)
                touchAdded = true
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun removeTouchWindow() {
        _compactIslandRightEdgePx.value = 0f
        _compactIslandBoundsPx.value = emptyList()
        if (!touchAdded) return
        val view = touchView ?: return
        val wm = windowManager ?: return
        try {
            wm.removeViewImmediate(view)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        touchAdded = false
        touchWindowParams = null
    }

    private fun createExpandedLayoutParams(): WindowManager.LayoutParams {
        val dm = context.resources.displayMetrics
        val density = dm.density
        val displayBounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = windowManager ?: context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.currentWindowMetrics?.bounds
        } else null
        val targetWidth = displayBounds?.width() ?: dm.widthPixels
        // A bottom cutout sits outside the usual top strip in reverse portrait.
        val targetHeight = if (currentCutoutInfo?.edge == CutoutEdge.BOTTOM) {
            displayBounds?.height() ?: dm.heightPixels
        } else (460f * density).toInt()

        // Single stable draw surface; input is handled by the lightweight forwarding window
        // unless an inline reply field explicitly requests IME keyboard focus while expanded.
        val wantsImeFocus = isKeyboardFocusRequested && isIslandExpanded
        val flags = if (wantsImeFocus) {
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }

        return WindowManager.LayoutParams(
            targetWidth,
            targetHeight,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 0
            windowAnimations = 0
            if (wantsImeFocus) {
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            }
            applyCutoutMode(this)
        }
    }

    private fun setKeyboardFocusRequested(focused: Boolean) {
        if (isKeyboardFocusRequested == focused) return
        isKeyboardFocusRequested = focused
        if (focused) {
            cancelExpandedAutoCollapse()
        } else if (isIslandExpanded && autoExpandedActivityKey == null) {
            scheduleExpandedAutoCollapse()
        }
        updateOverlayLayoutImmediate()
    }

    /**
     * Coalesces bursts of reactive overlay layout requests (e.g. multiple StateFlow collectors
     * firing on the same notification update) into a single main-looper layout pass.
     */
    fun updateOverlayLayout() {
        layoutUpdateCoalescer.request()
    }

    private fun updateOverlayLayoutImmediate() {
        layoutUpdateCoalescer.cancelPending()
        val wm = windowManager ?: return
        if (currentCutoutInfo == null) return

        compactView?.let { compView ->
            val compParams = createExpandedLayoutParams()
            val changed = compParams.geometryDiffersFrom(compactWindowParams)
            compactWindowParams = compParams
            if (changed) {
                try {
                    wm.updateViewLayout(compView, compParams)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        val stack = currentStack()
        if ((isIslandExpanded || swipeDownPullProgress != null) && _expandedType.value == IslandType.CUSTOM) {
            val sourceStillVisible = when {
                isSwipeDownCustomExpanded -> CustomIslandStore.settings.value.swipeDownIsland != null
                else -> {
                    val slot = selectedSlot
                    if (slot == null) {
                        stack.ordered.any {
                            it.content.type == IslandType.CUSTOM && it.content.customIslandId == expandedCustomIsland?.id
                        }
                    } else stack.ordered.any { it.content == slot }
                }
            }
            if (!sourceStillVisible) {
                swipeDownPullProgress = null
                collapseOverlay()
            }
        }
        val hasVisibleIsland = stack.ordered.isNotEmpty()
        val hasSwipeDownTarget = CustomIslandStore.settings.value.swipeDownIsland != null && currentCutoutInfo != null
        val shouldShowTouch = (hasVisibleIsland || hasSwipeDownTarget || isIslandExpanded) && isOverlayAdded
        if (shouldShowTouch) {
            layoutTouchWindow(precomputedStack = stack)
        } else {
            removeTouchWindow()
        }
        syncDrawWindowVisibility(precomputedStack = stack)
    }

    private fun observeMediaState() {
        controllerScope.launch {
            combine(
                MediaPlaybackState.isMusicActive,
                OverlayPreferences.showMusicIslandFlow,
                MediaPlaybackState.currentTrack,
                ForegroundAppTracker.shouldHideMedia,
            ) { active, showMusic, track, hidden ->
                active && showMusic && track.hasMedia && !hidden
            }.distinctUntilChanged().collectLatest { updateVisibility(VisibilityKey.MUSIC, it) }
        }
        controllerScope.launch {
            combine(
                MediaPlaybackState.isSongAnnouncementActive,
                OverlayPreferences.showMusicIslandFlow,
                OverlayPreferences.songChangeAlertModeFlow,
            ) { active, showMusic, mode -> Triple(active, showMusic, mode) }
                .distinctUntilChanged()
                .collectLatest { (active, showMusic, mode) ->
                updateVisibility(
                    VisibilityKey.ANNOUNCEMENT,
                    active && showMusic && mode == AutoAlertMode.ANNOUNCE,
                    350L,
                )
                updateOverlayLayout()
                if (active && showMusic && mode == AutoAlertMode.EXPAND) {
                    autoExpandMusic()
                }
            }
        }
    }

    private fun observeNotificationActivityState() {
        controllerScope.launch {
            combine(
                NotificationActivityState.current,
                NotificationActivityState.eligibleActivities,
                ForegroundAppTracker.foregroundPackage,
                OverlayPreferences.hideInRelatedAppFlow,
            ) { current, eligible, foreground, hideEnabled ->
                Triple(
                    selectBestVisibleActivity(current, eligible, hideEnabled, foreground),
                    foreground,
                    hideEnabled,
                )
            }.collectLatest { (visibleActivity, foreground, hideEnabled) ->
                if (isIslandExpanded && _expandedType.value == IslandType.NOTIFICATION_ACTIVITY) {
                    val expandedActivity = if (autoExpandedActivityKey != null) {
                        retainedExpandedActivity
                    } else {
                        selectedSlot?.activity ?: retainedExpandedActivity
                    }
                    if (expandedActivity != null && shouldHideForForegroundApp(hideEnabled, foreground, expandedActivity.packageName)) {
                        collapseOverlay()
                    }
                }
                updateVisibility(VisibilityKey.ACTIVITY, visibleActivity != null)
                updateOverlayLayout()
            }
        }
    }

    private fun observeAutoExpandActivities() {
        controllerScope.launch {
            val turns = NavigationApproach.Tracker()
            NotificationActivityState.eligibleActivities.collectLatest { eligible ->
                val settings = OverlayPreferences.notificationActivitySettingsFlow.value
                val visibleActivities = filterActivitiesForForeground(
                    activities = eligible,
                    hideInRelatedApp = OverlayPreferences.hideInRelatedAppFlow.value,
                    foregroundPackage = ForegroundAppTracker.foregroundPackage.value,
                )
                pendingAutoExpandQueue.updateLive(visibleActivities)
                val activeAutoKey = autoExpandedActivityKey
                if (activeAutoKey != null && _expandedType.value == IslandType.NOTIFICATION_ACTIVITY) {
                    val dismissed = dismissalTracker.isActivityDismissed(activeAutoKey)
                    val liveAuto = if (dismissed) null else visibleActivities.firstOrNull { it.key == activeAutoKey }
                    if (liveAuto != null) {
                        retainedExpandedActivity = liveAuto
                    } else if (isIslandExpanded && (dismissed || !autoExpandedHasOwnTimer)) {
                        collapseOverlay()
                    }
                }
                val manualActivity = retainedExpandedActivity
                    ?.takeIf { isIslandExpanded && _expandedType.value == IslandType.NOTIFICATION_ACTIVITY && activeAutoKey == null }
                if (manualActivity != null && visibleActivities.none { it.key == manualActivity.key }) {
                    collapseOverlay()
                }
                val suppressedKeys = NotificationActivityState.consumeSuppressedInitialAlertKeys()
                if (suppressedKeys.isNotEmpty()) {
                    eligible.filter { it.key in suppressedKeys }.forEach {
                        seenActivitySignatures[it.key] = autoExpandActivitySignature(it)
                    }
                }
                val approaches = turns.update(visibleActivities, settings.turnDistanceMeters).filter {
                    ScreenStateTracker.isScreenOn.value && it.key !in suppressedKeys && !dismissalTracker.isActivityDismissed(it.key)
                }
                val normalExpansions = selectAutoExpandActivities(
                    activities = visibleActivities,
                    seenSignatures = seenActivitySignatures,
                    settings = settings,
                    isDismissed = dismissalTracker::isActivityDismissed,
                )
                val expandCandidates = (approaches + normalExpansions).distinctBy { it.key }
                val announceCandidates = selectAutoAnnounceActivities(
                    activities = visibleActivities,
                    seenSignatures = seenActivitySignatures,
                    settings = settings,
                    isDismissed = dismissalTracker::isActivityDismissed,
                )
                seenActivitySignatures.clear()
                eligible.forEach { seenActivitySignatures[it.key] = autoExpandActivitySignature(it) }
                expandCandidates.forEach { candidate ->
                    autoExpandActivity(candidate, settings)
                }
                if (expandCandidates.isEmpty() && !isIslandExpanded && announceCandidates.isNotEmpty()) {
                    IslandAnnouncementState.announceActivity(announceCandidates.last())
                }
                updateOverlayLayout()
            }
        }
    }

    private fun observePriorityOrder() {
        controllerScope.launch {
            OverlayPreferences.islandPriorityOrderFlow.collectLatest {
                updateOverlayLayout()
            }
        }
    }

    private fun observeDebugMode() {
        controllerScope.launch {
            OverlayPreferences.isDebugModeFlow.collectLatest {
                syncDrawWindowVisibility()
            }
        }
    }

    private fun observeCustomIsland() {
        controllerScope.launch {
            var previousMatches = emptyMap<String, String>()
            val foregroundSignals = combine(
                ForegroundAppTracker.foregroundPackage,
                OverlayPreferences.hideInRelatedAppFlow,
                MediaPlaybackState.currentTrack,
            ) { foreground, hideEnabled, track -> Triple(foreground, hideEnabled, track) }
            combine(
                CustomIslandStore.settings,
                foregroundSignals,
                NotificationActivityState.eligibleActivities,
                CustomIslandNotifications.active,
            ) { settings, (foreground, hideEnabled, track), eligible, notifications ->
                val filteredEligible = filterActivitiesForForeground(eligible, hideEnabled, foreground)
                val visibleCustomIslands = filterCustomIslandsForForeground(
                    customIslands = settings.activeIslands,
                    hideInRelatedApp = hideEnabled,
                    foregroundPackage = foreground,
                    activeMediaPackage = track.playerPackageName,
                    eligibleActivities = filteredEligible,
                    activeNotifications = notifications.values,
                    resolveWidgetPackage = { CustomIslandWidgets.info(it)?.provider?.packageName },
                )
                settings to Triple(visibleCustomIslands, notifications, filteredEligible)
            }.collectLatest { (settings, payload) ->
                val (visibleCustomIslands, notifications, _) = payload
                dismissalTracker.pruneCustomNotifications(notifications.keys)
                if (_expandedType.value == IslandType.CUSTOM) {
                    val expected = if (isSwipeDownCustomExpanded) {
                        settings.swipeDownIsland
                    } else {
                        expandedCustomIsland?.id?.let { id -> visibleCustomIslands.firstOrNull { it.id == id } }
                    }
                    if (expandedCustomIsland != expected) {
                        if (expected != null) expandedCustomIsland = expected
                        else collapseOverlay()
                    }
                }

                val suppressedKeys = CustomIslandNotifications.consumeSuppressedInitialAlertKeys()
                if (suppressedKeys.isNotEmpty()) {
                    notifications.values.filter { it.key in suppressedKeys }.forEach {
                        seenCustomNotifSignatures[it.key] = customNotificationAnnouncementSignature(it)
                    }
                }
                val deviceLocked = ScreenStateTracker.isDeviceLocked.value
                val lockPolicy = ScreenStateTracker.lockScreenNotificationPolicy.value
                val visibleNotifications = notifications.values.visibleForLockState(deviceLocked, lockPolicy)
                var expandTarget: CustomIsland? = null
                var announceTarget: CustomNotification? = null
                val announcingIds = mutableMapOf<String, MutableSet<String>>()
                val currentMatches = mutableMapOf<String, String>()
                for (island in visibleCustomIslands) {
                    if (island.visibility != CustomIslandVisibility.CONDITIONAL ||
                        island.condition != CustomIslandCondition.NOTIFICATION
                    ) continue
                    val matched = island.matchingNotification(visibleNotifications) ?: continue
                    if (dismissalTracker.isCustomNotificationDismissed(island.id, matched.key)) continue
                    currentMatches[island.id] = matched.key
                    when (island.notificationAlertMode(matched, previousMatches[island.id], seenCustomNotifSignatures[matched.key])) {
                        AutoAlertMode.EXPAND -> if (island.hasExpandedContent) expandTarget = island
                        AutoAlertMode.ANNOUNCE -> {
                            announcingIds.getOrPut(matched.key) { mutableSetOf() }.add(island.id)
                            announceTarget = matched
                        }
                        AutoAlertMode.OFF -> Unit
                    }
                }
                previousMatches = currentMatches
                seenCustomNotifSignatures.clear()
                notifications.values.forEach {
                    seenCustomNotifSignatures[it.key] = customNotificationAnnouncementSignature(it)
                }
                if (expandTarget != null) {
                    autoExpandCustomIsland(expandTarget)
                } else if (announceTarget != null && !isIslandExpanded) {
                    IslandAnnouncementState.announceCustomNotification(announceTarget, announcingIds.getValue(announceTarget.key))
                }

                updateOverlayLayout()
            }
        }
    }

    private fun observeFlashlightState() {
        controllerScope.launch {
            combine(FlashlightController.isFlashlightOn, OverlayPreferences.showFlashlightIslandFlow) { on, enabled ->
                on && enabled
            }.distinctUntilChanged().collectLatest { updateVisibility(VisibilityKey.FLASHLIGHT, it, 350L) }
        }
    }

    private fun observeCutoutConfig() {
        controllerScope.launch {
            OverlayPreferences.cutoutConfigFlow.collectLatest {
                currentCutoutInfo = CutoutDetector.detect(context)
                updateOverlayLayout()
            }
        }
    }

    private fun observeScreenAndAutoCollapse() {
        controllerScope.launch {
            ScreenStateTracker.isScreenOn.collectLatest { screenOn ->
                if (!screenOn) {
                    clearPendingAutoExpansions()
                    if (isIslandExpanded || swipeDownPullProgress != null) {
                        swipeDownPullProgress = null
                        collapseOverlay()
                    }
                }
            }
        }
        controllerScope.launch {
            OverlayPreferences.expandedAutoCollapseSecondsFlow.collectLatest {
                if (isIslandExpanded && autoExpandedActivityKey == null) {
                    scheduleExpandedAutoCollapse()
                }
            }
        }
        controllerScope.launch {
            OverlayPreferences.swipeDownSensitivityFlow.collectLatest {
                scheduleTouchLayout()
            }
        }
    }

    private fun applyCutoutMode(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            params.fitInsetsTypes = 0
            params.fitInsetsSides = 0
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    fun onConfigurationChanged(newConfig: Configuration) {
        liveTopSystemGestureInsetPx = 0f
        currentCutoutInfo = CutoutDetector.detect(context)
        updateOverlayLayout()
    }

    suspend fun hide() {
        if (!isOverlayAdded) return
        if (compactView?.visibility == View.VISIBLE && ScreenStateTracker.isScreenOn.value) {
            isHiding = true
            clearPendingAutoExpansions()
            removeTouchWindow()
            idleHideJob?.cancel()
            idleHideJob = null
            if (isOverlayMorphing || isIslandExpanded || swipeDownPullProgress != null) {
                swipeDownPullProgress = null
                collapseOverlay()
                // The screen can turn off before Compose gets another frame.
                withTimeoutOrNull(OVERLAY_EXIT_TIMEOUT_MS) {
                    snapshotFlow { isOverlayMorphing }.first { !it }
                } ?: finishCollapse()
            }
            awaitCompactExit()
        }
        dismiss()
    }

    fun destroy() {
        dismiss()
    }

    private fun dismiss() {
        val wasAdded = isOverlayAdded
        if (!wasAdded && compactView == null) return
        isOverlayAdded = false
        isHiding = false
        interacting = false
        compactExitFinished = false
        runCatching { rotationDisplayManager?.unregisterDisplayListener(displayListener) }
        rotationDisplayManager = null
        lastDisplayRotation = null
        controllerJob.cancel()
        layoutUpdateCoalescer.cancelPending()
        idleHideJob?.cancel()
        idleHideJob = null
        autoCollapseJob?.cancel()
        autoCollapseJob = null
        clearPendingAutoExpansions()
        cancelExpandedAutoCollapse()
        seenActivitySignatures.clear()
        seenCustomNotifSignatures.clear()
        dismissalTracker.clear()
        islandLifecycle.clear()
        isSongAnnouncementActive = false
        isIslandExpanded = false
        isOverlayMorphing = false
        isKeyboardFocusRequested = false
        launchOverlayController.destroy()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) backdropBlurHost?.close()
        backdropBlurHost = null
        _isExpandedOrMorphing.value = false
        _compactIslandRightEdgePx.value = 0f
        _compactIslandBoundsPx.value = emptyList()
        isCompactSurfaceHidden = false
        compactPressScale = 1f
        compactStretch = 0f
        compactSurfaceFrame = null
        secondarySurfaceFrames.clear()
        secondarySurfaceScales.clear()
        secondarySurfaceStretches.clear()
        expansionSourceFrame = null
        expandedCardBounds = null
        expansionSourceScale = 1f
        expansionSourceStretch = 0f
        selectedSlot = null
        autoExpandedActivityKey = null
        autoExpandedHasOwnTimer = false
        retainedExpandedActivity = null
        expandedCustomIsland = null
        isSwipeDownCustomExpanded = false
        swipeDownPullProgress = null
        activeTouchGesture = false
        pendingTouchLayoutAfterGesture = false
        liveTopSystemGestureInsetPx = 0f

        removeTouchWindow()
        touchView = null
        islandAccessibility = null
        touchWindowParams = null

        compactView?.let { compView ->
            compView.removeCallbacks(touchLayoutUpdate)
            compactLifecycleOwner?.onDestroy()
            compactLifecycleOwner = null
            if (wasAdded || compView.parent != null) {
                try {
                    windowManager?.removeView(compView)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            compactView = null
        }

    }
}
