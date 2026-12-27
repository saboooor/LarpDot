package ca.saboor.larpdot.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.ui.overlay.COMPACT_SIDE_SWIPE_THRESHOLD_DP
import ca.saboor.larpdot.ui.overlay.CompactIslandFrame
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.ExpandedIslandList
import ca.saboor.larpdot.ui.overlay.ExpandedListMorph
import ca.saboor.larpdot.ui.overlay.expandedListMorph
import ca.saboor.larpdot.ui.overlay.expandedListWindowParams
import ca.saboor.larpdot.ui.overlay.FingerprintOffsets
import ca.saboor.larpdot.ui.overlay.fingerprintOpening
import ca.saboor.larpdot.ui.overlay.ISLAND_TOUCH_PADDING_DP
import ca.saboor.larpdot.ui.overlay.IslandDismissalTracker
import ca.saboor.larpdot.ui.overlay.IslandLifecycle
import ca.saboor.larpdot.ui.overlay.activeIslandTouchBounds
import ca.saboor.larpdot.ui.overlay.cameraDotSwipeBounds
import ca.saboor.larpdot.ui.overlay.compactIslandPressOffset
import ca.saboor.larpdot.ui.overlay.compactIslandSwipeAxis
import ca.saboor.larpdot.ui.overlay.drawCameraCutoutOutline
import ca.saboor.larpdot.ui.overlay.islandCutoutMode
import ca.saboor.larpdot.ui.overlay.SwipeDownFlick
import ca.saboor.larpdot.ui.overlay.SwipeDownPull
import ca.saboor.larpdot.ui.overlay.islandSwipeAxis
import ca.saboor.larpdot.ui.overlay.IslandSwipeAxis
import ca.saboor.larpdot.ui.overlay.isCameraDotSwipeDown
import ca.saboor.larpdot.ui.overlay.topPullGestureLimitPx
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
import ca.saboor.larpdot.ui.overlay.LocalSessionActionIcons
import ca.saboor.larpdot.ui.overlay.rememberSessionActionIcons
import ca.saboor.larpdot.ui.overlay.performIslandHaptic
import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import ca.saboor.larpdot.ui.overlay.IslandStack
import ca.saboor.larpdot.ui.overlay.rememberCompactOutlineVisibility
import ca.saboor.larpdot.ui.overlay.resolveIslandSlotActivity
import ca.saboor.larpdot.ui.overlay.shouldTriggerRightShadeSwipe
import ca.saboor.larpdot.ui.theme.LarpDotTheme
import kotlinx.coroutines.CompletableDeferred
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

// Only the start of a pull competes with the top-edge system gesture.
private const val PULL_FOCUS_TIMEOUT_MS = 600L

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
    private var legacyListDialog: Dialog? = null
    private var backdropBlurHost: IslandBackdropBlurHost? = null

    // Compact Island Touch Interception Window
    private var islandAccessibility: IslandAccessibility? = null
    private var touchView: View? = null
    internal var touchWindowId: Int? = null
        private set
    private var touchWindowParams: WindowManager.LayoutParams? = null

    private var presentation by mutableStateOf(OverlayPresentation.NORMAL)
    private val showingList get() = presentation.isList
    internal val hasAttachedList get() = isOverlayAdded && showingList
    private var listMorph by mutableStateOf<ExpandedListMorph?>(null)
    // Window coordinates follow the last committed composition, including the frame
    // between a display callback and Compose receiving its first vsync.
    private var renderedListMorph: ExpandedListMorph? = null
    private val listOffsets = FingerprintOffsets()
    private var lastCardExiting = false
    // Some displays briefly detach the window between SCREEN_OFF and DOZE.
    // Keep only geometry, never the cards or their input targets.
    private data class DetachedList(val timeMs: Long, val move: ExpandedListMorph?, val height: Int?)
    private var detachedList: DetachedList? = null

    var isOverlayAdded = false
        private set

    private val _compactIslandRightEdgePx = MutableStateFlow(0f)
    val compactIslandRightEdgePxFlow: StateFlow<Float> = _compactIslandRightEdgePx.asStateFlow()

    private var currentCutoutInfo by mutableStateOf<CutoutInfo?>(null)
    private var isIslandExpanded by mutableStateOf(false)
    private var isKeyboardFocusRequested = false
    private var isOverlayMorphing by mutableStateOf(false)
    private var isCompactSurfaceHidden by mutableStateOf(false)
    private var hideCompact by mutableStateOf(false)
    private var collapsingToHide by mutableStateOf(false)
    private class OverlayExit(val durationMs: Int, val offsetDp: Int) {
        val finished = CompletableDeferred<Unit>()
    }
    private var overlayExit by mutableStateOf<OverlayExit?>(null)
    private val fadingOut get() = overlayExit != null
    private val isHiding get() = collapsingToHide || fadingOut
    private var compactExitFinished by mutableStateOf(false)
    private var compactPressScale by mutableStateOf(ScaleFactor(1f, 1f))
    private var compactStretch by mutableFloatStateOf(0f)
    private var selectedSlot by mutableStateOf<IslandSlot?>(null)
    private var compactSurfaceFrame by mutableStateOf<CompactIslandFrame?>(null)
    private val secondarySurfaceFrames = mutableStateMapOf<IslandSlot, CompactIslandFrame>()
    private val secondarySurfaceScales = mutableStateMapOf<IslandSlot, ScaleFactor>()
    private val secondarySurfaceStretches = mutableStateMapOf<IslandSlot, Float>()
    private var expansionSourceFrame by mutableStateOf<CompactIslandFrame?>(null)
    private var expandedCardBounds by mutableStateOf<Rect?>(null)
    private var expansionSourceScale by mutableStateOf(ScaleFactor(1f, 1f))
    private var expansionSourceStretch by mutableFloatStateOf(0f)
    private var autoExpandedActivityKey by mutableStateOf<String?>(null)
    private var autoExpandedHasOwnTimer = false
    private val pendingAutoExpandQueue = AutoExpandAlertQueue()
    private var pendingAutoExpandDrainJob: Job? = null
    private var retainedExpandedActivity by mutableStateOf<NotificationActivityInfo?>(null)
    private var expandedCustomIsland by mutableStateOf<CustomIsland?>(null)
    private var isSwipeDownCustomExpanded by mutableStateOf(false)
    private val lastCampfireProgress = mutableFloatStateOf(0f)
    private var swipeDownPull by mutableStateOf<SwipeDownPull?>(null)
    private var swipeDownReleaseVelocity = 0f
    private var interruptedPullJob: Job? = null
    private var activeTouchGesture = false
    private var previousBarsBehavior: Int? = null
    private val restorePullWindow = Runnable { releasePullWindow() }
    private var pendingTouchLayoutAfterGesture = false
    private var liveTopSystemGestureInsetPx = 0f
    private var compactTopGestureBottomPx = 0f
    private var interacting by mutableStateOf(false)
    private var interactionCount by mutableIntStateOf(0)
    private val seenActivitySignatures = mutableMapOf<String, String>()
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

    private fun dismissIsland(
        type: IslandType,
        slot: IslandSlot?,
        displayedSources: CustomIslandSources? = null,
        onDismissed: () -> Unit = {},
    ) {
        fun commit(notificationKey: String? = null, dismiss: () -> Unit) {
            val finish = {
                onDismissed()
                dismiss()
                dismissalRevision++
                updateOverlayLayout()
            }
            // Dismissing a standalone custom card can disable it in settings. Guard that change too.
            if (notificationKey == null && displayedSources == null) {
                finish()
            } else {
                NotificationActionUnlock.run(context) {
                    finish()
                    if (notificationKey != null) NotificationActivityState.dismissNotification(context, notificationKey)
                }
            }
        }

        val target = slot ?: currentStack().primary?.content
        when (type) {
            IslandType.CUSTOM -> {
                val targetId = target?.customIslandId
                val island = CustomIslandStore.settings.value.activeIslands.firstOrNull { it.id == targetId }
                    ?: return
                val sources = displayedSources ?: island.currentSources(ScreenStateTracker.isDeviceLocked.value)
                val notificationKey = sources.notification?.key
                val activityKey = sources.activity?.takeUnless { it.isSystemActivity }?.key
                when {
                    notificationKey != null -> commit(notificationKey) {
                        dismissalTracker.dismissCustomNotification(island.id, notificationKey)
                    }
                    activityKey != null -> commit(activityKey.takeIf { sources.activity.hasBackingNotification }) {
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
        launchingPackage: String? = pendingLaunch.packageName,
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
        expandedList: Boolean = false,
    ): VisibleOverlaySnapshot {
        if (pruneDismissals) {
            pruneDismissedActivities(primaryActivity, shortTerms, eligibleActivities)
        }
        val isMusicAllowed = !dismissalTracker.isMediaDismissed(mediaDismissToken(track))
        val isFlashlightVisible = flashlightOn && showFlashlight &&
            !dismissalTracker.isFlashlightDismissed(flashlightOn, FlashlightController.lastFlashlightOnTime)
        val unlockedEligible = when {
            expandedList -> eligibleActivities.filter {
                it.visibleInExpandedList(customNotifications, lockScreenPolicy) && !dismissalTracker.isActivityDismissed(it.key)
            }
            deviceLocked -> eligibleActivities.filterNot { it.kind == NotificationActivityKind.GLANCE && it.key != IslandGlances.LOCK }
            else -> eligibleActivities
        }
        val pending = launchingPackage.takeUnless { expandedList }
        val hideMedia = shouldHideForForegroundApp(hideInRelatedApp, foregroundPackage, track.playerPackageName, pending)
        val filteredEligible = filterActivitiesForForeground(unlockedEligible, hideInRelatedApp, foregroundPackage, pending)
        val filteredPrimary = if (expandedList) NotificationActivityState.selectBestActivity(filteredEligible) else selectBestVisibleActivity(
            primaryActivity = primaryActivity?.takeUnless { deviceLocked && it.kind == NotificationActivityKind.GLANCE && it.key != IslandGlances.LOCK },
            eligibleActivities = filteredEligible,
            hideInRelatedApp = hideInRelatedApp,
            foregroundPackage = foregroundPackage,
            launchingPackage = pending,
        )
        val filteredShortTerms = if (expandedList) filteredEligible.filter { it.isSystemActivity }
            else filterActivitiesForForeground(shortTerms, hideInRelatedApp, foregroundPackage, pending)
        val currentActivity = filteredPrimary?.takeUnless { dismissalTracker.isActivityDismissed(it.key) }
        val visibleShortTerms = filteredShortTerms.filterNot { dismissalTracker.isActivityDismissed(it.key) }
        val visibleCustomIslands = filterCustomIslandsForForeground(
            customIslands = if (expandedList) customIslands.filter { it.hasExpandedContent } else customIslands,
            hideInRelatedApp = hideInRelatedApp,
            foregroundPackage = foregroundPackage,
            activeMediaPackage = track.playerPackageName,
            launchingPackage = pending,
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
            includeAllActivities = expandedList,
        )
        return VisibleOverlaySnapshot(
            currentActivity = currentActivity,
            visibleShortTerms = visibleShortTerms,
            visibleEligibleActivities = filteredEligible,
            visibleCustomIslands = visibleCustomIslands,
            stack = stack,
        )
    }

    private fun currentStack(
        hideInRelatedApp: Boolean = OverlayPreferences.hideInRelatedAppFlow.value,
    ): IslandStack<IslandSlot> = resolveVisibleSnapshot(
        hideInRelatedApp = hideInRelatedApp,
        track = MediaPlaybackState.currentTrack.value,
        musicEnabled = MediaPlaybackState.isMusicActive.value,
        showMusic = OverlayPreferences.showMusicIslandFlow.value,
        flashlightOn = FlashlightController.isFlashlightOn.value,
        showFlashlight = OverlayPreferences.showFlashlightIslandFlow.value,
        primaryActivity = NotificationActivityState.current.value,
        shortTerms = NotificationActivityState.shortTermActivities.value,
        priorityOrder = OverlayPreferences.islandPriorityOrderFlow.value,
        customIslands = CustomIslandStore.settings.value.activeIslands,
    ).stack

    private val _expandedType = MutableStateFlow(IslandType.MEDIA)
    val expandedType: StateFlow<IslandType> = _expandedType.asStateFlow()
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

    private fun updateVisibility(
        key: VisibilityKey,
        active: Boolean,
        exitDelayMs: Long = 0,
        sourceAvailable: Boolean = active,
    ) {
        if (!sourceAvailable && key.type == _expandedType.value && isIslandExpanded) collapseOverlay()
        islandLifecycle.update(key, active, exitDelayMs) { updateOverlayLayout() }
    }

    fun show() = show(OverlayPresentation.NORMAL)

    private fun needsListBlur(mode: OverlayPresentation) =
        (mode == OverlayPresentation.LOCK_LIST || OverlayPreferences.expandedIslandListFlow.value.lockScreen) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            OverlayPreferences.expandedBackgroundOpacity.value < 1f &&
            OverlayPreferences.backdropBlurMode.value != OverlayPreferences.BackdropBlurMode.OFF

    @SuppressLint("ClickableViewAccessibility")
    internal fun show(mode: OverlayPresentation, hideCompact: Boolean = false) {
        this.hideCompact = hideCompact
        if (fadingOut) {
            overlayExit = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) backdropBlurHost?.setExiting(false)
            if (presentation == mode) {
                setOverlayAccessible(mode != OverlayPresentation.AMBIENT_LIST)
                updateOverlayLayoutImmediate()
            }
        }
        // If the display stayed off long enough to detach, resume from the last known geometry.
        val resume = detachedList?.takeIf { !isOverlayAdded && SystemClock.elapsedRealtime() - it.timeMs < 1_500L }
        val switchingLists = showingList && mode.isList && (resume != null || (isOverlayAdded && presentation != mode))
        val move = listMorph ?: renderedListMorph ?: resume?.move
        val start = move?.progress?.value
            ?: if (presentation == OverlayPresentation.AMBIENT_LIST) 1f else 0f
        val target = if (mode == OverlayPresentation.AMBIENT_LIST) 1f else 0f
        val transition = if (switchingLists && start != target) {
            // Reverse the current move in place. The union window no longer
            // has the height of either the lock screen or the ambient list.
            move ?: expandedListMorph(context, start, resume?.height ?: compactView?.height?.takeIf { it > 0 },
                listOffsets)
        } else null
        if (isOverlayAdded && presentation != mode) {
            if (showingList && mode.isList) {
                listMorph = transition
                presentation = mode
                setOverlayAccessible(mode != OverlayPresentation.AMBIENT_LIST)
                updateOverlayLayoutImmediate()
                return
            }
            dismiss(preserveDismissals = true)
        }
        presentation = mode
        if (isOverlayAdded) {
            if (collapsingToHide) {
                collapsingToHide = false
                updateOverlayLayout()
            }
            return
        }

        listMorph = transition
        renderedListMorph = transition
        detachedList = null
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm

        controllerJob.cancel()
        controllerJob = kotlinx.coroutines.SupervisorJob()
        controllerScope = CoroutineScope(Dispatchers.Main + controllerJob)

        FlashlightController.init(context)

        islandLifecycle.update(
            VisibilityKey.MUSIC,
            MediaPlaybackState.isMusicActive.value &&
                OverlayPreferences.isShowMusicIslandEnabled(context),
        )
        islandLifecycle.update(
            VisibilityKey.FLASHLIGHT,
            FlashlightController.isFlashlightOn.value && OverlayPreferences.isShowFlashlightIslandEnabled(context),
        )
        isSongAnnouncementActive = MediaPlaybackState.isSongAnnouncementActive.value && OverlayPreferences.isShowSongAnnouncementEnabled(context)
        isNotificationActivityActive = NotificationActivityState.current.value != null

        val cutout = CutoutDetector.detect(context)
        currentCutoutInfo = cutout

        // 1. Setup Compact View & Lifecycle (Draw Surface)
        val compOwner = OverlayLifecycleOwner()
        compactLifecycleOwner = compOwner

        val compView = ComposeView(context).apply {
            if (mode == OverlayPresentation.AMBIENT_LIST) {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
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
                val exit = overlayExit
                val opacity = remember { Animatable(1f) }
                var offsetDp by remember { mutableIntStateOf(0) }
                LaunchedEffect(exit) {
                    if (exit == null && opacity.value == 1f) return@LaunchedEffect
                    if (exit != null) offsetDp = exit.offsetDp
                    opacity.animateTo(
                        if (exit == null) 1f else 0f,
                        tween(exit?.durationMs ?: 120, easing = EaseInOut),
                    ) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) backdropBlurHost?.setOverlayAlpha(value)
                    }
                    exit?.finished?.complete(Unit)
                }
                val windowMask = if (showingList) Modifier.fingerprintOpening(backdropBlurHost) else Modifier
                Box(windowMask.graphicsLayer {
                    alpha = opacity.value
                    translationY = (1f - alpha) * offsetDp.dp.toPx()
                }, propagateMinConstraints = true) {
                    OverlayRootContent(initialCutout = cutout, mode = presentation)
                }
            }
        }
        compOwner.attach(compView)
        compOwner.onCreate()
        compactView = compView

        if (showingList) {
            // The bounded list owns its own scroll gestures and has no camera touch window.
            try {
                val ambient = mode == OverlayPresentation.AMBIENT_LIST
                val params = listWindowParams(ambient)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && needsListBlur(mode)) {
                    // Blur windows must sit behind the same content window when waking from AOD.
                    val maxCards = OverlayPreferences.getExpandedListLayout(context, ambient = false).maxCards
                    val capacity = if (maxCards == 0) 8 else maxCards.coerceAtMost(8)
                    backdropBlurHost = IslandBackdropBlurHost.attach(context, windowType, compView, capacity)
                }
                if (Build.VERSION.SDK_INT >= 34) {
                    wm.addView(compView, params)
                } else {
                    // Before setCanPlayMoveAnimation, only a non-floating framework window
                    // opts out of the system move animation as it installs its decor.
                    val dialog = Dialog(context, android.R.style.Theme_Material_NoActionBar)
                    val window = checkNotNull(dialog.window)
                    window.attributes = params
                    // Both anchors are already in display coordinates. A second navigation
                    // bar inset in the dialog would lift the cards as the system bars return.
                    WindowCompat.setDecorFitsSystemWindows(window, false)
                    @Suppress("DEPRECATION") // This dialog is only used through Android 13.
                    window.apply {
                        statusBarColor = android.graphics.Color.TRANSPARENT
                        navigationBarColor = android.graphics.Color.TRANSPARENT
                        if (Build.VERSION.SDK_INT >= 29) isNavigationBarContrastEnforced = false
                    }
                    window.setBackgroundDrawableResource(android.R.color.transparent)
                    dialog.setContentView(compView)
                    window.decorView.importantForAccessibility = compView.importantForAccessibility
                    window.attributes = window.attributes.apply {
                        flags = params.flags or WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
                        windowAnimations = 0
                    }
                    legacyListDialog = dialog
                    dialog.show()
                }
                compactWindowParams = params
                isOverlayAdded = true
            } catch (e: Exception) {
                dismiss()
                e.printStackTrace()
            }
            return
        }

        // Setup touch forwarding view
        var trackingSwipeDown = false
        var trackingRightShadeSwipe = false
        var forwardedDownToCompact = false
        var forwardingMinimizedGesture = false
        var touchedSecondary = false
        var startedInTopGestureArea = false
        var compactPressOffset = Offset.Zero
        val pointer = IslandTouchPointer()
        val flick = SwipeDownFlick()
        var swipeAxis: IslandSwipeAxis? = null
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        var pullRangePx = 140f
        var velocityTracker: VelocityTracker? = null
        fun prepareTopPull(view: View, event: MotionEvent) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || currentCutoutInfo?.edge != CutoutEdge.TOP) return
            val inset = compactTopGestureBottomPx + (compactWindowParams?.y ?: 0)
            val cutoutHeight = compactView?.rootWindowInsets?.displayCutout?.boundingRectTop?.height() ?: 0
            val limit = topPullGestureLimitPx(inset, cutoutHeight, view.resources.displayMetrics.density)
            if (event.rawY !in 0f..limit) return
            // Focus takes a window traversal. On fast pulls Android can transfer the
            // stream to the status bar before a request on the first MOVE takes effect.
            view.requestUnbufferedDispatch(event)
            holdPullWindow()
        }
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
            val verticalOffset = if (lockHorizontal) -pointer.delta.y else 0f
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
                @Suppress("DEPRECATION")
                override fun onViewAttachedToWindow(v: View) {
                    val node = v.createAccessibilityNodeInfo()
                    touchWindowId = node.windowId.takeIf { it >= 0 }
                    node.recycle()
                }
                override fun onViewDetachedFromWindow(v: View) {
                    touchWindowId = null
                    mainHandler.removeCallbacks(restorePullWindow)
                    previousBarsBehavior = null
                    activeTouchGesture = false
                    interacting = false
                    pendingTouchLayoutAfterGesture = false
                    resetVelocityTracker()
                }
            })
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        releasePullWindow()
                        interacting = true
                        interactionCount++
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        releasePullWindow()
                        interacting = false
                        interactionCount++
                    }
                }
                if (event.actionMasked != MotionEvent.ACTION_DOWN && interruptedPullJob?.isActive == true) {
                    return@setOnTouchListener false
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
                        swipeAxis = null
                        forwardedDownToCompact = false
                        forwardingMinimizedGesture = false
                        compactPressOffset = Offset.Zero
                        val resume = interruptedPullJob?.isActive == true && swipeDownPull != null &&
                            pointer.canResume(event, touchSlop) && !isHiding
                        interruptedPullJob?.cancel()
                        interruptedPullJob = null
                        pointer.start(event)
                        flick.start(event.eventTime)
                        resetVelocityTracker()
                        if (resume) {
                            swipeDownPull?.reanchor()
                            prepareTopPull(view, event)
                            activeTouchGesture = true
                            @Suppress("Recycle")
                            velocityTracker = VelocityTracker.obtain()
                            addScreenSpaceVelocitySample(event)
                            return@setOnTouchListener true
                        }
                        // A fresh DOWN can also arrive without a previous UP or CANCEL.
                        if (swipeDownPull != null) finishInteractiveSwipeDownCustomIsland(commit = false)
                        val canSwipeDown = !isIslandExpanded &&
                            (!isOverlayMorphing || isSwipeDownCustomExpanded)
                        val stack = currentStack()
                        val isIdle = canSwipeDown && compactSurfaceFrame == null && secondarySurfaceFrames.isEmpty()
                        val swipeZone = if (canSwipeDown) {
                            currentSwipeDownZone(compactSurfaceFrame?.bounds, padded = true)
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
                            prepareTopPull(view, event)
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
                    MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                        if (activeTouchGesture) {
                            pointer.sample(event)
                            addScreenSpaceVelocitySample(event)
                            swipeDownPull?.dragTo(pointer.delta.y)
                            if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && pointer.handOff(event)) {
                                // Do not use the incoming finger's pre-handoff velocity for a fling.
                                velocityTracker?.clear()
                                flick.start(event.eventTime, pointer.delta.y)
                            }
                        }
                        if (forwardedDownToCompact) forwardToCompact(event)
                        return@setOnTouchListener activeTouchGesture
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (forwardingMinimizedGesture || trackingSwipeDown || trackingRightShadeSwipe || swipeDownPull != null) {
                            pointer.sample(event)
                            addScreenSpaceVelocitySample(event)
                        }
                        val dx = pointer.delta.x
                        val dy = pointer.delta.y
                        if (trackingSwipeDown || swipeDownPull != null) flick.move(event.eventTime, dy)
                        swipeDownPull?.let { pull ->
                            pull.dragTo(dy)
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
                        if (swipeAxis == IslandSwipeAxis.HORIZONTAL ||
                            (swipeAxis == IslandSwipeAxis.VERTICAL && dy < 0f)
                        ) releasePullWindow()
                        if (trackingSwipeDown && swipeAxis == IslandSwipeAxis.VERTICAL &&
                            isCameraDotSwipeDown(dx = dx, dy = dy, density = density, sensitivity = sensitivity)
                        ) {
                            if (forwardedDownToCompact) {
                                forwardedDownToCompact = false
                                val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                                forwardToCompact(cancel)
                                cancel.recycle()
                            }
                            val caught = if (isOverlayMorphing && isSwipeDownCustomExpanded) lastCampfireProgress.floatValue else 0f
                            if (beginInteractiveSwipeDownCustomIsland(SwipeDownPull(dy, pullRangePx, caught))) {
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
                        val pull = swipeDownPull
                        val wasTracking = trackingSwipeDown
                        val wasTrackingRightShade = trackingRightShadeSwipe
                        val wasForwarded = forwardedDownToCompact
                        val lockHorizontal = forwardingMinimizedGesture && swipeAxis == IslandSwipeAxis.HORIZONTAL
                        val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                        if (!cancelled && (pull != null || wasTracking || wasTrackingRightShade)) {
                            pointer.sample(event)
                            addScreenSpaceVelocitySample(event)
                        }
                        if (pull != null || wasTracking || wasTrackingRightShade) {
                            velocityTracker?.computeCurrentVelocity(1000)
                        }
                        val finalVelocity = velocityTracker?.getYVelocity(pointer.id) ?: 0f
                        resetVelocityTracker()
                        activeTouchGesture = false
                        trackingSwipeDown = false
                        trackingRightShadeSwipe = false
                        forwardedDownToCompact = false
                        forwardingMinimizedGesture = false
                        val flushPendingTouchLayout = pendingTouchLayoutAfterGesture
                        pendingTouchLayoutAfterGesture = false
                        val dx = pointer.delta.x
                        val dy = pointer.delta.y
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
                        if (cancelled && pull != null) {
                            interruptSwipeDown(pull)
                            return@setOnTouchListener true
                        }
                        if (!cancelled && (pull != null || (wasTracking && verticalSwipe && dy > 4f * density))) {
                            // A flick may finish before a MOVE starts the interactive pull.
                            val velocity = flick.releaseVelocity(event.eventTime, dy, finalVelocity, density)
                            val released = pull ?: SwipeDownPull(dy, pullRangePx)
                            released.dragTo(dy)
                            val commit = shouldCommitSwipeDownPull(
                                progress = released.commitProgress,
                                velocityYPxPerSec = velocity,
                                density = density,
                                sensitivity = sensitivity,
                            )
                            if (pull != null || (commit && beginInteractiveSwipeDownCustomIsland(released))) {
                                if (wasForwarded) {
                                    val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                                    forwardToCompact(cancel)
                                    cancel.recycle()
                                }
                                if (commit) view.performIslandHaptic(HapticFeedbackConstants.LONG_PRESS)
                                swipeDownReleaseVelocity = released.releaseVelocity(velocity)
                                finishInteractiveSwipeDownCustomIsland(commit)
                                return@setOnTouchListener true
                            }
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
            // Attach below the breadcrumb once. Re-adding this window for a new island
            // would intercept taps on the still-visible back link when they overlap.
            tView.visibility = View.GONE
            wm.addView(tView, WindowManager.LayoutParams(
                1, 1, windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT,
            ))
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
            updateOverlayLayout()
        } catch (e: Exception) {
            dismiss()
            e.printStackTrace()
        }

    }

    @androidx.compose.runtime.Composable
    private fun OverlayRootContent(initialCutout: CutoutInfo, mode: OverlayPresentation) {
        val expandedList = mode != OverlayPresentation.NORMAL
        LarpDotTheme(darkTheme = true) {
            val resting = mode == OverlayPresentation.AMBIENT_LIST && listMorph == null
            val lockScreenPolicy by ScreenStateTracker.lockScreenNotificationPolicy.collectAsState()
            val ambientContent = if (resting) key(lockScreenPolicy) { rememberAmbientListContent() } else null
            val mediaTrack = ambientContent?.media ?: MediaPlaybackState.currentTrack.collectAsState().value
            val isMusicActiveNow by MediaPlaybackState.isMusicActive.collectAsState()
            val showMusicIsland by OverlayPreferences.showMusicIslandFlow.collectAsState()
            val launchingPackage = if (expandedList) null else pendingLaunch.packageName
            val isFlashlightOn by FlashlightController.isFlashlightOn.collectAsState()
            val showFlashlightIsland by OverlayPreferences.showFlashlightIslandFlow.collectAsState()
            val activeCutout = currentCutoutInfo ?: initialCutout
            // The list selects its own primary and system cards from the eligible activities.
            val primaryActivity = if (expandedList) null else NotificationActivityState.current.collectAsState().value
            val shortTermActivities = if (expandedList) emptyList()
                else NotificationActivityState.shortTermActivities.collectAsState().value
            val priorityOrder by if (expandedList) OverlayPreferences.expandedListPriorityOrderFlow.collectAsState()
                else OverlayPreferences.islandPriorityOrderFlow.collectAsState()
            val customIslandSettings by CustomIslandStore.settings.collectAsState()
            val customIslands = customIslandSettings.activeIslands
            val eligibleActivities = ambientContent?.activities
                ?: NotificationActivityState.eligibleActivities.collectAsState().value
            val customNotifications = when {
                ambientContent != null -> ambientContent.notifications
                // The lock list also uses the notification map to enforce card privacy.
                expandedList || customIslands.isNotEmpty() -> CustomIslandNotifications.active.collectAsState().value
                else -> emptyMap()
            }
            val deviceLocked = expandedList || ScreenStateTracker.isDeviceLocked.collectAsState().value
            val foregroundPackage = if (expandedList) null
                else ForegroundAppTracker.foregroundPackage.collectAsState().value
            val hideInRelatedApp = !expandedList && OverlayPreferences.hideInRelatedAppFlow.collectAsState().value
            val rev = dismissalRevision
            LaunchedEffect(primaryActivity, shortTermActivities, eligibleActivities) {
                pruneDismissedActivities(primaryActivity, shortTermActivities, eligibleActivities)
            }

            val snapshot = remember(
                expandedList,
                mediaTrack,
                isMusicActiveNow,
                showMusicIsland,
                launchingPackage,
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
                    launchingPackage = launchingPackage,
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
                    expandedList = expandedList,
                )
            }
            if (expandedList) {
                CompositionLocalProvider(LocalIslandBackdropBlurHost provides backdropBlurHost) {
                    val ambient = mode == OverlayPresentation.AMBIENT_LIST
                    val layout by key(mode) { OverlayPreferences.expandedListLayoutFlow(ambient).collectAsState() }
                    val morph = listMorph
                    val contentView = LocalView.current
                    val reduced = LocalIslandReducedMotion.current
                    // Publish coordinates with the composition. A launched coroutine may
                    // start after Android has already drawn one frame at the old anchor.
                    SideEffect(ambient, layout, morph) {
                        if (presentation != mode || listMorph !== morph) return@SideEffect
                        renderedListMorph = morph
                        // Invalidate the Android content view's cached WRAP_CONTENT measure.
                        // Otherwise a bottom-aligned list uses the old height for one frame.
                        contentView.requestLayout()
                        updateOverlayLayoutImmediate()
                    }
                    LaunchedEffect(ambient, layout, morph, reduced) {
                        if (presentation != mode || listMorph !== morph) return@LaunchedEffect
                        if (morph != null && !reduced) {
                            val target = if (ambient) 1f else 0f
                            val spec = tween<Float>(morph.durationMillis(target), easing = EaseInOut)
                            // AOD can suspend frame callbacks. Respect slower system animation
                            // scales before using the fallback for a suspended display.
                            val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                            withTimeoutOrNull((spec.durationMillis * scale).toLong() + 200L) {
                                morph.progress.animateTo(target, spec) {
                                    if (Build.VERSION.SDK_INT >= 31) backdropBlurHost?.setAmbientProgress(value)
                                }
                            } ?: morph.progress.snapTo(target)
                        }
                        if (Build.VERSION.SDK_INT >= 31 && presentation == mode) {
                            backdropBlurHost?.setAmbientProgress(if (ambient) 1f else 0f)
                        }
                        if (morph != null && listMorph === morph && presentation == mode) {
                            // First commit the resting list. Moving WindowManager here would
                            // apply the bottom anchor to content still offset in union coordinates.
                            listMorph = null
                        }
                    }
                    ExpandedIslandList(
                        stack = snapshot.stack,
                        media = mediaTrack,
                        activities = snapshot.visibleEligibleActivities,
                        currentActivity = snapshot.currentActivity,
                        customIslands = snapshot.visibleCustomIslands,
                        notifications = customNotifications,
                        policy = lockScreenPolicy,
                        ambient = ambient,
                        layout = layout,
                        cornerRadiusPx = activeCutout.displayCornerRadiusPx,
                        morph = morph,
                        onFingerprintOffset = { offset ->
                            val previous = if (ambient) listOffsets.ambient else listOffsets.lock
                            if (previous != offset) {
                                if (ambient) listOffsets.ambient = offset else listOffsets.lock = offset
                                // Both the window's edge and the in-window placement use this
                                // offset. During a move they must change in the same frame.
                                if (morph != null) updateOverlayLayoutImmediate() else updateOverlayLayout()
                            }
                        },
                        onLastCardExit = {
                            lastCardExiting = it
                            if (isOverlayAdded) updateOverlayLayout()
                        },
                        onDismiss = { slot, sources -> dismissIsland(slot.type, slot, sources) },
                    )
                }
                return@LarpDotTheme
            }
            val debugModeEnabled by OverlayPreferences.isDebugModeFlow.collectAsState()
            val activeExpandedType by expandedType.collectAsState()
            val expandedOwner = IslandSlot(
                type = activeExpandedType,
                activityKey = retainedExpandedActivity?.key.takeIf { activeExpandedType == IslandType.NOTIFICATION_ACTIVITY },
                customIslandId = expandedCustomIsland?.id.takeIf { activeExpandedType == IslandType.CUSTOM },
            )
            // Once a card starts closing, finish landing in the slot it was
            // heading for. Apply a new priority order with the compact shell
            // transitions at handoff. Never hold a dismissed owner or cross a
            // change of screen geometry or lock screen privacy.
            val compact = if (isOverlayMorphing && !isIslandExpanded && !isSwipeDownCustomExpanded &&
                snapshot.stack.ordered.any { it.content == expandedOwner }
            ) {
                remember(expandedOwner, activeCutout, deviceLocked, lockScreenPolicy) { snapshot }
            } else snapshot
            val compactSlot = compact.stack.primary?.content
            val secondaryTypes = remember(compact.stack) { compact.stack.secondary.map { it.content } }

            LaunchedEffect(compactSlot) { scheduleTouchLayout() }

            val glanceSettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
            var idle by remember { mutableStateOf(false) }
            val morphing = isIslandExpanded || isOverlayMorphing || swipeDownPull != null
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
                    LocalSessionActionIcons provides if (showMusicIsland &&
                        (isMusicActiveNow || (morphing && activeExpandedType == IslandType.MEDIA))
                    ) {
                        rememberSessionActionIcons(mediaTrack)
                    } else emptyMap(),
                ) {
                    val compactOutlineVisibility = rememberCompactOutlineVisibility()
                    // Share just the gesture sample. The live compact row keeps drawing its own content.
                    val campfireProgress = if (morphing && isSwipeDownCustomExpanded && !LocalIslandReducedMotion.current) {
                        lastCampfireProgress
                    } else null
                    CompactIslandOverlay(
                        compactOutlineVisibility = compactOutlineVisibility,
                        campfireProgress = campfireProgress,
                        cutoutInfo = activeCutout,
                        mediaInfo = mediaTrack,
                        visibleStack = compact.stack,
                        eligibleActivities = compact.visibleEligibleActivities,
                        notificationActivity = compact.currentActivity,
                        shortTermActivities = compact.visibleShortTerms,
                        customIslands = compact.visibleCustomIslands,
                        hasSwipeDownCustomIsland = customIslandSettings.swipeDownIsland != null,
                        onOpenSwipeDownCustomIsland = ::expandSwipeDownCustomIsland,
                        isExpanded = morphing,
                        isExiting = hideCompact || (collapsingToHide && !morphing),
                        hideCompactPill = isCompactSurfaceHidden && (isSwipeDownCustomExpanded || expandedOwner == compactSlot),
                        hiddenSecondarySlot = expandedOwner.takeIf { isCompactSurfaceHidden && !isSwipeDownCustomExpanded },
                        onExpand = ::expandOverlay,
                        onAppLaunched = ::onIslandAppLaunched,
                        onDismiss = { type, slot -> dismissIsland(type, slot) },
                        onCompactFrameChanged = { frame ->
                            if (compactSurfaceFrame != frame) {
                                val previous = compactSurfaceFrame
                                val boundsChanged = previous?.bounds != frame.bounds || previous.attachedBounds != frame.attachedBounds
                                compactSurfaceFrame = frame
                                if (boundsChanged) scheduleTouchLayout()
                            }
                        },
                        onCompactFrameRemoved = {
                            compactSurfaceFrame = null
                            scheduleTouchLayout()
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
                        onSecondaryFrameRemoved = { slot ->
                            secondarySurfaceScales.remove(slot)
                            secondarySurfaceStretches.remove(slot)
                            if (secondarySurfaceFrames.remove(slot) != null) scheduleTouchLayout()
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
                        onExitStateChanged = { compactExitFinished = it },
                    )
                    // Draw the card over the stationary compact stack.
                    if (morphing) expansionSourceFrame?.let { source ->
                        val pull = swipeDownPull
                        val slot = selectedSlot
                        val liveFrame = when {
                            hideCompact -> null
                            isSwipeDownCustomExpanded -> compactSurfaceFrame ?: cutoutOriginFrame(activeCutout)
                            expandedOwner == compactSlot -> compactSurfaceFrame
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
                            ) ?: eligibleActivities.firstOrNull { !deviceLocked && it.key == key }
                                ?: retainedExpandedActivity?.takeUnless { it.kind == NotificationActivityKind.GLANCE }
                        }
                        IslandSurfaceOverlay(
                            compactOutlineVisibility = compactOutlineVisibility,
                            campfireProgress = campfireProgress,
                            cutoutInfo = activeCutout,
                            mediaInfo = mediaTrack,
                            notificationActivity = expandedNotificationActivity,
                            expandedType = activeExpandedType,
                            fromTinyDot = slot != null,
                            isExpanded = isIslandExpanded,
                            sourceFrame = source,
                            returnFrame = liveFrame,
                            onCollapse = ::collapseOverlay,
                            onCompactHiddenChanged = { hidden -> isCompactSurfaceHidden = hidden },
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
                            interactiveProgress = pull?.progress,
                            onPullTravelMeasured = remember(pull) { pull?.let { it::measureTravel } },
                            interactiveReleaseVelocity = swipeDownReleaseVelocity,
                            onAppLaunched = ::finishAppLaunch,
                            onRequestKeyboardFocus = ::setKeyboardFocusRequested,
                            onDismissIsland = {
                                if (isIslandExpanded) {
                                    if (isSwipeDownCustomExpanded) collapseOverlay()
                                    else dismissIsland(activeExpandedType, expandedOwner, onDismissed = ::collapseOverlay)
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

    private fun beginInteractiveSwipeDownCustomIsland(pull: SwipeDownPull): Boolean {
        if (!isOverlayAdded || isHiding || isIslandExpanded) return false
        if (isOverlayMorphing && !isSwipeDownCustomExpanded) return false
        val swipeDown = CustomIslandStore.settings.value.swipeDownIsland ?: return false
        val cutout = currentCutoutInfo ?: return false
        if (!swipeDown.hasExpandedContent) return false

        if (isOverlayMorphing && isSwipeDownCustomExpanded) {
            // Keep the in-flight source bounds, editor and measured page.
            swipeDownReleaseVelocity = 0f
            swipeDownPull = pull
            return true
        }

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
        IslandBackdropLuminanceTracker.updateIslandRegion(null)
        swipeDownPull = pull

        syncDrawWindowVisibility()
        return true
    }

    private fun interruptSwipeDown(pull: SwipeDownPull) {
        // CANCEL is not a release. A new stream may start in the same touch
        // window during a handoff. Only real input can move or commit the pull.
        if (OverlayPreferences.isDebugModeFlow.value) {
            android.util.Log.d("LarpDotSwipe", "Pull cancelled by Android before finger-up")
        }
        swipeDownReleaseVelocity = 0f
        interruptedPullJob?.cancel()
        interruptedPullJob = controllerScope.launch {
            delay(ViewConfiguration.getTapTimeout().toLong())
            if (swipeDownPull === pull) finishInteractiveSwipeDownCustomIsland(commit = false)
        }
    }

    private fun finishInteractiveSwipeDownCustomIsland(commit: Boolean) {
        interruptedPullJob?.cancel()
        interruptedPullJob = null
        if (swipeDownPull == null) return
        swipeDownPull = null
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
    ) {
        if (!isOverlayAdded || isHiding || isOverlayMorphing || isIslandExpanded) return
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
        expansionSourceScale = if (slot == null) compactPressScale else secondarySurfaceScales[slot] ?: ScaleFactor(1f, 1f)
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
        if (shouldHideForForegroundApp(OverlayPreferences.hideInRelatedAppFlow.value,
                pendingLaunch.packageName, info.packageName)) return
        val cutout = currentCutoutInfo ?: return
        if (swipeDownPull != null) return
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
        val track = MediaPlaybackState.currentTrack.value
        if (shouldHideForForegroundApp(OverlayPreferences.hideInRelatedAppFlow.value,
                ForegroundAppTracker.foregroundPackage.value, track.playerPackageName, pendingLaunch.packageName)) return
        if (!track.hasMedia || dismissalTracker.isMediaDismissed(mediaDismissToken(track))) return
        autoExpandTemporary(type = IslandType.MEDIA, key = AUTO_EXPAND_MUSIC_KEY)
    }

    private fun autoExpandCustomIsland(island: CustomIsland) {
        if (!island.hasExpandedContent) return
        if (pendingLaunch.packageName != null && currentStack().ordered.none { it.content.customIslandId == island.id }) return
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
        if (!isOverlayAdded || isHiding || swipeDownPull != null) return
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
        if (!isOverlayAdded || isHiding || isIslandExpanded || isOverlayMorphing || swipeDownPull != null) return
        if (!pendingAutoExpandQueue.isNotEmpty() || !ScreenStateTracker.isScreenOn.value) return
        pendingAutoExpandDrainJob?.cancel()
        pendingAutoExpandDrainJob = controllerScope.launch {
            delay(AUTO_EXPAND_QUEUE_GAP_MS)
            drainNextAutoExpandAlert()
        }
    }

    private fun drainNextAutoExpandAlert() {
        pendingAutoExpandDrainJob = null
        if (!isOverlayAdded || isHiding || isIslandExpanded || isOverlayMorphing || swipeDownPull != null) return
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
        // The previous close can finish between a fresh pull and its first Compose frame.
        if (!isOverlayAdded || isIslandExpanded || !isOverlayMorphing || swipeDownPull != null) return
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
        lastCampfireProgress.floatValue = 0f
        swipeDownPull = null
        swipeDownReleaseVelocity = 0f
        isOverlayMorphing = false
        expansionSourceFrame = null
        expandedCardBounds = null
        expansionSourceScale = ScaleFactor(1f, 1f)
        expansionSourceStretch = 0f
        val stack = currentStack()
        if (stack.ordered.isNotEmpty() || CustomIslandStore.settings.value.swipeDownIsland != null) {
            layoutTouchWindow(precomputedStack = stack)
        } else {
            hideTouchWindow()
        }
        syncDrawWindowVisibility(precomputedStack = stack)
        if (!hideCompact) scheduleNextQueuedAutoExpand()
    }

    private val pendingLaunch = PendingIslandLaunch()

    private fun onIslandAppLaunched(packageName: String?) {
        if (!OverlayPreferences.hideInRelatedAppFlow.value || showingList) return
        pendingLaunch.start(packageName, controllerScope, ForegroundAppTracker.foregroundPackage, ::updateOverlayLayout)
    }

    private fun finishAppLaunch(packageName: String?) {
        onIslandAppLaunched(packageName)
        // Release the expanded touch area without playing a collapse over the opening app.
        isIslandExpanded = false
        finishCollapse()
    }

    /** Hide the translucent draw surface when completely idle so SurfaceFlinger skips compositing it. */
    private fun syncDrawWindowVisibility(precomputedStack: IslandStack<IslandSlot>? = null) {
        _isExpandedOrMorphing.value = isIslandExpanded ||
            isOverlayMorphing ||
            swipeDownPull != null
        val view = compactView ?: return
        val active = isHiding || isIslandExpanded || isOverlayMorphing ||
            OverlayPreferences.isDebugModeFlow.value || (precomputedStack ?: currentStack()).ordered.isNotEmpty()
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
        compactBounds: Rect?,
        padded: Boolean = false,
    ): Rect? {
        if (CustomIslandStore.settings.value.swipeDownIsland == null) return null
        // A visible island already provides the pull-down target. The wider camera
        // target is only needed when the island is idle.
        if (compactBounds != null) {
            return if (padded) compactBounds.inflate(ISLAND_TOUCH_PADDING_DP * context.resources.displayMetrics.density)
            else compactBounds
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
            wideIdleSwipe = cutout.edge == CutoutEdge.TOP && OverlayPreferences.wideIdleSwipeFlow.value,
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
        // Touch targets switch immediately, while the closing card can still cover the compact perimeter.
        val canSampleOutline = !isHiding && canSampleIslandOutline(
            isExpanded = isIslandExpanded,
            isMorphing = isOverlayMorphing,
        )
        if (!canSampleOutline) IslandBackdropLuminanceTracker.updateIslandRegion(null)
        if (isHiding || (hideCompact && !isIslandExpanded && swipeDownPull == null)) {
            hideTouchWindow()
            return
        }
        // Android keeps sending an active gesture beyond the window's bounds. Keep
        // the window stationary so those moves retain their original coordinates.
        if ((activeTouchGesture || swipeDownPull != null) && touchWindowParams != null) {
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
        val compactBounds = if (stack.primary != null) compactSurfaceFrame?.bounds else null
        val swipeDownBounds = if (!isIslandExpanded) currentSwipeDownZone(compactBounds) else null
        val winOffsetX = (compactWindowParams?.x ?: 0).toFloat()
        val winOffsetY = (compactWindowParams?.y ?: 0).toFloat()
        val density = context.resources.displayMetrics.density
        compactTopGestureBottomPx = if (!isIslandExpanded && currentCutoutInfo?.edge == CutoutEdge.TOP) {
            (topStatusBarGestureBottomPx(density) - winOffsetY).coerceAtLeast(0f)
        } else 0f
        // With no primary island, the camera gesture still needs an accessible entry point.
        islandAccessibility?.setMode(
            isExpanded = isIslandExpanded,
            fallback = ::expandSwipeDownCustomIsland.takeIf { compactBounds == null && swipeDownBounds != null },
        )
        val bounds = activeIslandTouchBounds(
            isExpanded = isIslandExpanded,
            expandedBounds = expandedCardBounds,
            compactBounds = compactBounds,
            secondaryBounds = secondaryBounds,
            swipeDownBounds = swipeDownBounds,
        )
        if (isIslandExpanded) {
            _compactIslandRightEdgePx.value = 0f
        } else {
            _compactIslandRightEdgePx.value = (listOfNotNull(compactBounds) + secondaryBounds)
                .maxOfOrNull { it.right + winOffsetX } ?: 0f
        }
        if (canSampleOutline) {
            IslandBackdropLuminanceTracker.updateIslandRegion(
                compactBounds?.translate(winOffsetX, winOffsetY),
                secondaryBounds.map { it.translate(winOffsetX, winOffsetY) },
            )
        }
        val region = islandTouchRegion(
            bounds, ISLAND_TOUCH_PADDING_DP * density,
        )
        if (region == null) {
            hideTouchWindow()
            return
        }
        val exclusionSizeChanged = touchWindowParams?.width != region.width ||
            touchWindowParams?.height != region.height
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && exclusionSizeChanged) {
            view.systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, region.width, region.height))
        }
        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        // Keep the forwarding window below the IME so keyboard taps do not generate ACTION_OUTSIDE.
        val imeFlags = if (isIslandExpanded && isKeyboardFocusRequested) WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM else 0
        val outsideFlags = if (isIslandExpanded) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0
        val tParams = WindowManager.LayoutParams(
            region.width, region.height, windowType, baseFlags or imeFlags or outsideFlags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = region.left + (compactWindowParams?.x ?: 0)
            y = region.top + (compactWindowParams?.y ?: 0)
            windowAnimations = 0
            applyCutoutMode(this)
        }
        try {
            if (tParams.geometryDiffersFrom(touchWindowParams)) {
                wm.updateViewLayout(view, tParams)
                touchWindowParams = tParams
            }
            view.visibility = View.VISIBLE
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // Android may transfer a top swipe to the status bar based on the focused
    // window's bar behavior. Give only the existing, stationary touch window
    // transient-bar behavior while a top pull is possible. Never hide the bars or target the IME.
    private fun holdPullWindow() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || previousBarsBehavior != null ||
            isHiding || isIslandExpanded || ScreenStateTracker.isDeviceLocked.value) return
        val view = touchView ?: return
        val bars = view.windowInsetsController ?: return
        val params = touchWindowParams ?: return
        val wm = windowManager ?: return
        val temporary = WindowManager.LayoutParams().apply {
            copyFrom(params)
            flags = (flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()) or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        }
        previousBarsBehavior = bars.systemBarsBehavior
        try {
            bars.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            wm.updateViewLayout(view, temporary)
            // Return focus even if an app transition drops the terminal event.
            mainHandler.postDelayed(restorePullWindow, PULL_FOCUS_TIMEOUT_MS)
        } catch (e: RuntimeException) {
            releasePullWindow()
            android.util.Log.w("LarpDotSwipe", "Could not apply pull window behavior", e)
        }
    }

    private fun releasePullWindow() {
        val behavior = previousBarsBehavior ?: return
        previousBarsBehavior = null
        mainHandler.removeCallbacks(restorePullWindow)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val view = touchView ?: return
        val params = touchWindowParams ?: return
        if (!view.isAttachedToWindow) return
        try {
            windowManager?.updateViewLayout(view, params)
            view.windowInsetsController?.systemBarsBehavior = behavior
        } catch (e: RuntimeException) {
            // Never leave a focusable forwarding window behind after a failed relayout.
            view.visibility = View.GONE
            touchWindowParams = null
            scheduleTouchLayout()
            android.util.Log.w("LarpDotSwipe", "Could not restore touch window", e)
        }
    }

    private fun hideTouchWindow() {
        releasePullWindow()
        _compactIslandRightEdgePx.value = 0f
        if (touchWindowParams == null) return
        touchView?.visibility = View.GONE
        touchWindowParams = null
        activeTouchGesture = false
        pendingTouchLayoutAfterGesture = false
        interacting = false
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
        val wantsImeFocus = isKeyboardFocusRequested && isIslandExpanded && !isHiding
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

    private fun listWindowParams(ambient: Boolean) = expandedListWindowParams(
        context, windowType, ambient, listMorph, if (ambient) listOffsets.ambient else listOffsets.lock,
    )

    private fun updateOverlayLayoutImmediate() {
        layoutUpdateCoalescer.cancelPending()
        val wm = windowManager ?: return
        if (currentCutoutInfo == null) return
        if (showingList) {
            compactView?.let { view ->
                val params = listWindowParams(presentation == OverlayPresentation.AMBIENT_LIST)
                val previous = compactWindowParams
                if (fadingOut || renderedListMorph != null) params.preferredRefreshRate = 0f
                if (renderedListMorph !== listMorph && previous != null) {
                    // Release input immediately, but keep the old surface under the last
                    // drawn frame until the list is ready to use the new coordinates.
                    params.x = previous.x
                    params.y = previous.y
                    params.gravity = previous.gravity
                    params.width = previous.width
                    // Never pin a shared WRAP_CONTENT window to the old pixel height.
                    if (params.height != previous.height) {
                        params.height = previous.height.takeIf { it > 0 } ?: view.height.takeIf { it > 0 } ?: params.height
                    }
                }
                if (fadingOut || lastCardExiting || renderedListMorph?.inPlace == false) {
                    params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                }
                if (params.geometryDiffersFrom(compactWindowParams)) {
                    runCatching {
                        val window = legacyListDialog?.window
                        if (window == null) wm.updateViewLayout(view, params)
                        else window.attributes = window.attributes.apply {
                            width = params.width
                            height = params.height
                            x = params.x
                            y = params.y
                            gravity = params.gravity
                            val touchFlag = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            flags = (flags and touchFlag.inv()) or (params.flags and touchFlag)
                        }
                    }
                        .onSuccess { compactWindowParams = params }
                        .onFailure { it.printStackTrace() }
                }
            }
            return
        }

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
        if ((isIslandExpanded || swipeDownPull != null) && _expandedType.value == IslandType.CUSTOM) {
            val sourceStillVisible = when {
                isSwipeDownCustomExpanded -> CustomIslandStore.settings.value.swipeDownIsland != null
                else -> {
                    val owner = selectedSlot ?: IslandSlot(IslandType.CUSTOM, customIslandId = expandedCustomIsland?.id)
                    stack.ordered.any { it.content == owner } ||
                        (OverlayPreferences.hideInRelatedAppFlow.value && !ScreenStateTracker.isDeviceLocked.value &&
                            currentStack(hideInRelatedApp = false).ordered.any { it.content == owner })
                }
            }
            if (!sourceStillVisible) {
                swipeDownPull = null
                collapseOverlay()
            }
        }
        val hasVisibleIsland = stack.ordered.isNotEmpty()
        val hasSwipeDownTarget = CustomIslandStore.settings.value.swipeDownIsland != null && currentCutoutInfo != null
        val shouldShowTouch = (hasVisibleIsland || hasSwipeDownTarget || isIslandExpanded) && isOverlayAdded
        if (shouldShowTouch) {
            layoutTouchWindow(precomputedStack = stack)
        } else {
            hideTouchWindow()
        }
        syncDrawWindowVisibility(precomputedStack = stack)
    }

    private fun observeMediaState() {
        controllerScope.launch {
            combine(
                MediaPlaybackState.isMusicActive,
                OverlayPreferences.showMusicIslandFlow,
                MediaPlaybackState.currentTrack,
            ) { active, showMusic, track ->
                // A paused session can outlive its compact visibility timeout.
                val available = showMusic && track.hasMedia
                (active && available) to available
            }.distinctUntilChanged().collectLatest { (visible, available) ->
                updateVisibility(VisibilityKey.MUSIC, visible, sourceAvailable = available)
            }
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
            // Foreground filtering only affects the compact stack. An open card
            // follows its underlying activity until it ends or the user closes it.
            NotificationActivityState.current.collectLatest { current ->
                updateVisibility(VisibilityKey.ACTIVITY, current != null)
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
                    val liveAuto = if (dismissed) null else eligible.firstOrNull { it.key == activeAutoKey }
                    if (liveAuto != null) {
                        retainedExpandedActivity = liveAuto
                    } else if (isIslandExpanded && (dismissed || !autoExpandedHasOwnTimer)) {
                        collapseOverlay()
                    }
                }
                val manualActivity = retainedExpandedActivity
                    ?.takeIf { isIslandExpanded && _expandedType.value == IslandType.NOTIFICATION_ACTIVITY && activeAutoKey == null }
                if (manualActivity != null && eligible.none { it.key == manualActivity.key }) {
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
        // Each emission replaces the active map. Compare every island against the same
        // snapshot, then advance it even for updates that didn't trigger an alert.
        var previousNotifications = CustomIslandNotifications.active.value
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
                        expandedCustomIsland?.id?.let { id -> settings.activeIslands.firstOrNull { it.id == id } }
                    }
                    if (expandedCustomIsland != expected) {
                        if (expected != null) expandedCustomIsland = expected
                        else collapseOverlay()
                    }
                }

                val suppressedKeys = CustomIslandNotifications.consumeSuppressedInitialAlertKeys()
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
                    if (matched.key in suppressedKeys) continue
                    when (island.notificationAlertMode(matched, previousMatches[island.id], previousNotifications[matched.key])) {
                        AutoAlertMode.EXPAND -> if (island.hasExpandedContent) expandTarget = island
                        AutoAlertMode.ANNOUNCE -> {
                            announcingIds.getOrPut(matched.key) { mutableSetOf() }.add(island.id)
                            announceTarget = matched
                        }
                        AutoAlertMode.OFF -> Unit
                    }
                }
                previousMatches = currentMatches
                previousNotifications = notifications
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
                    releasePullWindow()
                    interruptedPullJob?.cancel()
                    interruptedPullJob = null
                    clearPendingAutoExpansions()
                    if (isIslandExpanded || swipeDownPull != null) {
                        swipeDownPull = null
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
            combine(
                OverlayPreferences.swipeDownSensitivityFlow,
                OverlayPreferences.wideIdleSwipeFlow,
            ) { _, _ -> Unit }.collectLatest { scheduleTouchLayout() }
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
        // Power transitions can deliver a configuration update without changing
        // the display geometry. Only invalidate an active move if its bounds changed.
        listMorph?.let { move ->
            val updated = expandedListMorph(context, move.progress.value, null, listOffsets)
            if (move.lock != updated.lock || move.ambient != updated.ambient) listMorph = null
        }
        detachedList = null
        currentCutoutInfo = CutoutDetector.detect(context)
        updateOverlayLayout()
    }

    private fun setOverlayAccessible(accessible: Boolean) {
        val importance = if (accessible) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        compactView?.importantForAccessibility = importance
        legacyListDialog?.window?.decorView?.importantForAccessibility = importance
    }

    // Animate the attached surface, including its current position during a list transition.
    // Input and accessibility focus must be released before the first frame.
    internal suspend fun fadeOut(preserveDismissals: Boolean, forSystemPanel: Boolean = false) {
        val view = compactView ?: return
        if (view.isShown && view.height > 0 && ValueAnimator.areAnimatorsEnabled() &&
            ScreenStateTracker.displayState.value == Display.STATE_ON
        ) {
            val bottom = if (showingList) {
                OverlayPreferences.getExpandedListLayout(context, presentation == OverlayPresentation.AMBIENT_LIST).anchorBottom
            } else currentCutoutInfo?.edge == CutoutEdge.BOTTOM
            val distance = if (showingList) 12 else 5
            val exit = OverlayExit(
                durationMs = if (forSystemPanel) 120 else LarpMotion.scaleIslandDuration(190),
                offsetDp = if (bottom) distance else -distance,
            )
            overlayExit = exit
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) backdropBlurHost?.setExiting(true)
            clearPendingAutoExpansions()
            hideTouchWindow()
            setOverlayAccessible(false)
            updateOverlayLayoutImmediate()
            // The display may stop delivering frames in the middle of the exit.
            withTimeoutOrNull(exit.durationMs + 120L) { exit.finished.await() }
            if (overlayExit !== exit) return
        }
        dismiss(preserveDismissals)
    }

    suspend fun hide(immediate: Boolean = false) {
        if (!isOverlayAdded) return
        if (immediate) {
            // Yield the touch targets and content together to System UI.
            dismiss(preserveDismissals = true)
            return
        }
        if (showingList) {
            fadeOut(preserveDismissals = false)
            return
        }
        if (compactView?.visibility == View.VISIBLE && ScreenStateTracker.isScreenOn.value) {
            collapsingToHide = true
            clearPendingAutoExpansions()
            hideTouchWindow()
            idleHideJob?.cancel()
            idleHideJob = null
            if (isOverlayMorphing || isIslandExpanded || swipeDownPull != null) {
                swipeDownPull = null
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

    private fun dismiss(preserveDismissals: Boolean = false) {
        releasePullWindow()
        val wasAdded = isOverlayAdded
        if (!wasAdded && compactView == null) return
        detachedList = if (showingList && !ScreenStateTracker.isScreenOn.value) {
            DetachedList(SystemClock.elapsedRealtime(), listMorph, compactView?.height?.takeIf { it > 0 })
        } else null
        listMorph = null
        renderedListMorph = null
        if (detachedList == null) {
            listOffsets.lock = 0
            listOffsets.ambient = 0
        }
        lastCardExiting = false
        isOverlayAdded = false
        IslandBackdropLuminanceTracker.updateIslandRegion(null)
        collapsingToHide = false
        overlayExit = null
        interacting = false
        compactExitFinished = false
        runCatching { rotationDisplayManager?.unregisterDisplayListener(displayListener) }
        rotationDisplayManager = null
        lastDisplayRotation = null
        pendingLaunch.clear()
        controllerJob.cancel()
        layoutUpdateCoalescer.cancelPending()
        idleHideJob?.cancel()
        idleHideJob = null
        autoCollapseJob?.cancel()
        autoCollapseJob = null
        clearPendingAutoExpansions()
        cancelExpandedAutoCollapse()
        seenActivitySignatures.clear()
        if (!preserveDismissals) dismissalTracker.clear()
        islandLifecycle.clear()
        isSongAnnouncementActive = false
        isIslandExpanded = false
        isOverlayMorphing = false
        isKeyboardFocusRequested = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) backdropBlurHost?.close()
        backdropBlurHost = null
        _isExpandedOrMorphing.value = false
        _compactIslandRightEdgePx.value = 0f
        isCompactSurfaceHidden = false
        compactPressScale = ScaleFactor(1f, 1f)
        compactStretch = 0f
        compactSurfaceFrame = null
        secondarySurfaceFrames.clear()
        secondarySurfaceScales.clear()
        secondarySurfaceStretches.clear()
        expansionSourceFrame = null
        expandedCardBounds = null
        expansionSourceScale = ScaleFactor(1f, 1f)
        expansionSourceStretch = 0f
        selectedSlot = null
        autoExpandedActivityKey = null
        autoExpandedHasOwnTimer = false
        retainedExpandedActivity = null
        expandedCustomIsland = null
        isSwipeDownCustomExpanded = false
        lastCampfireProgress.floatValue = 0f
        swipeDownPull = null
        interruptedPullJob?.cancel()
        interruptedPullJob = null
        activeTouchGesture = false
        pendingTouchLayoutAfterGesture = false
        liveTopSystemGestureInsetPx = 0f

        touchView?.let { view ->
            if (view.parent != null) runCatching { windowManager?.removeViewImmediate(view) }
        }
        touchView = null
        islandAccessibility = null
        touchWindowParams = null

        compactView?.let { compView ->
            compView.removeCallbacks(touchLayoutUpdate)
            compactLifecycleOwner?.onDestroy()
            compactLifecycleOwner = null
            if (wasAdded || compView.parent != null) {
                try {
                    when {
                        legacyListDialog != null -> legacyListDialog?.dismiss()
                        showingList -> windowManager?.removeViewImmediate(compView)
                        else -> windowManager?.removeView(compView)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            compactView = null
            legacyListDialog = null
        }

    }
}
