package ca.saboor.larpdot.ui.overlay

import android.content.res.Configuration
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.service.IslandAnnouncementState
import ca.saboor.larpdot.ui.components.AnnouncementMarquee
import ca.saboor.larpdot.ui.components.LocalAnnouncementMarquee
import ca.saboor.larpdot.ui.components.LocalIslandTextWidthAnimating
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.announcingCustomIslandIds
import ca.saboor.larpdot.service.runTapAction
import ca.saboor.larpdot.service.isVisibleOnLockScreen
import ca.saboor.larpdot.service.matchingNotification
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.motionBlur
import ca.saboor.larpdot.ui.theme.motionFraction
import ca.saboor.larpdot.ui.theme.rememberMotionBlur
import ca.saboor.larpdot.ui.theme.CompactIslandBackgroundColor
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.rememberBpmPulse
import ca.saboor.larpdot.ui.theme.islandAnimationDurationMultiplier
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
private fun rememberIslandVisibility(visible: Boolean, label: String): Transition<Boolean> {
    val state = remember { MutableTransitionState(false) }
    state.targetState = visible
    return rememberTransition(state, label = label)
}

@Composable
private fun Transition<Boolean>.animateIslandReveal(enterDamping: Float, speed: Float, label: String) =
    animateFloat(
        transitionSpec = {
            if (targetState) {
                LarpMotion.islandSpring(
                    dampingRatio = enterDamping,
                    stiffness = 235f,
                    speedMultiplier = speed * LarpMotion.MOMENTARY_ARRIVAL_RESPONSE_SCALE,
                    visibilityThreshold = 0.0005f,
                )
            } else {
                LarpMotion.islandDismissSpring(
                    speedMultiplier = speed,
                    responseScale = LarpMotion.MOMENTARY_DEPARTURE_RESPONSE_SCALE,
                    visibilityThreshold = 0.0005f,
                )
            }
        },
        label = label,
    ) { visible -> if (visible) 1f else 0f }

private fun Transition<Boolean>.isIdleAndHidden(): Boolean =
    !targetState && !currentState && !isRunning

/**
 * Keeps exiting secondary bubble slots in their former relative positions until their
 * individual disappear animation completes, while preserving the exact order of active slots.
 */
internal fun reconcileAnimatedSlots(
    previous: List<IslandSlot>,
    active: List<IslandSlot>,
): List<IslandSlot> {
    if (previous.isEmpty()) return active
    val activeSet = active.toSet()
    val result = active.toMutableList()
    for ((prevIdx, slot) in previous.withIndex()) {
        if (slot in activeSet || slot in result) continue
        val prevSurvivor = (prevIdx - 1 downTo 0).firstNotNullOfOrNull { idx ->
            previous[idx].takeIf { it in result }
        }
        val insertAt = if (prevSurvivor != null) {
            (result.indexOf(prevSurvivor) + 1).coerceAtMost(result.size)
        } else {
            prevIdx.coerceAtMost(result.size)
        }
        result.add(insertAt, slot)
    }
    return result
}

private data class AnimatedSecondarySlotState(
    val slot: IslandSlot,
    val isActive: Boolean,
    val fullExtent: Dp,
    val slotExtent: Dp,
    val slotGap: Dp,
    val reveal: Float,
    val alpha: Float,
    val isIdleAndHidden: Boolean,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CompactIslandOverlay(
    cutoutInfo: CutoutInfo,
    mediaInfo: MediaTrackInfo,
    onExpand: (IslandSlot, Boolean, CompactIslandFrame) -> Unit,
    onExitStateChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    compactOutlineVisibility: State<Float> = rememberCompactOutlineVisibility(),
    visibleStack: IslandStack<IslandSlot>,
    eligibleActivities: List<NotificationActivityInfo>,
    notificationActivity: NotificationActivityInfo? = null,
    shortTermActivities: List<NotificationActivityInfo> = emptyList(),
    customIslands: List<CustomIsland> = emptyList(),
    hasSwipeDownCustomIsland: Boolean = false,
    onOpenSwipeDownCustomIsland: () -> Unit = {},
    isExpanded: Boolean = false,
    isExiting: Boolean = false,
    hideCompactPill: Boolean = false,
    hiddenSecondarySlot: IslandSlot? = null,
    onDismiss: (IslandType, IslandSlot?) -> Unit = { _, _ -> },
    onCompactFrameChanged: (CompactIslandFrame) -> Unit = {},
    onCompactScaleChanged: (Float) -> Unit = {},
    onCompactStretchChanged: (Float) -> Unit = {},
    onSecondaryFrameChanged: (IslandSlot, CompactIslandFrame) -> Unit = { _, _ -> },
    onSecondaryScaleChanged: (IslandSlot, Float) -> Unit = { _, _ -> },
    onSecondaryStretchChanged: (IslandSlot, Float) -> Unit = { _, _ -> },
    onFlashlightToggle: () -> Unit = {},
    onAppLaunch: (IslandLaunchRequest) -> Unit = {},
    preview: Boolean = false,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val compactMotionBlur = rememberMotionBlur()
    val mainPillFrame = remember { arrayOfNulls<CompactIslandFrame>(1) }
    val secondarySwipe = remember { androidx.compose.runtime.mutableStateMapOf<IslandSlot, Float>() }
    val secondaryFrames = remember { mutableMapOf<IslandSlot, CompactIslandFrame>() }
    val hapticFeedback = LocalHapticFeedback.current
    val tintIslandOutline by OverlayPreferences.tintIslandOutlineFlow.collectAsState()

    val primarySlot = visibleStack.primary?.content.takeUnless { isExiting }
    val secondaryTypes = if (isExiting) emptyList() else visibleStack.secondary.map { it.content }
    val isMusicActive = primarySlot?.type == IslandType.MEDIA || secondaryTypes.any { it.type == IslandType.MEDIA }

    fun requestExpand(type: IslandType, slot: IslandSlot? = null, pressScale: Float? = null) {
        val owner = (slot ?: primarySlot)?.takeIf { it.type == type } ?: return
        val frame = if (slot == null) mainPillFrame[0] else secondaryFrames[slot]
        if (frame == null) return
        if (pressScale != null) {
            if (slot == null) onCompactScaleChanged(pressScale)
            else onSecondaryScaleChanged(slot, pressScale)
        }
        onExpand(owner, slot == null, frame)
    }
    val visibleNotificationActivity = notificationActivity
    val visibleShortTermActivities = shortTermActivities
    val visibleCustomIslands = customIslands.map { island ->
        key(island.id) { rememberVisibleCustomWings(island) ?: island }
    }
    val customNotifications by ca.saboor.larpdot.service.CustomIslandNotifications.active.collectAsState()
    val deviceLocked by ca.saboor.larpdot.service.ScreenStateTracker.isDeviceLocked.collectAsState()
    val lockScreenPolicy by ca.saboor.larpdot.service.ScreenStateTracker.lockScreenNotificationPolicy.collectAsState()
    val isSongAnnouncement by MediaPlaybackState.isSongAnnouncementActive.collectAsState()
    val showSongAnnouncement by OverlayPreferences.showSongAnnouncementFlow.collectAsState()
    val liveUpdateAnnouncement by ca.saboor.larpdot.service.IslandAnnouncementState.liveUpdateAnnouncement.collectAsState()
    val customNotificationAnnouncement by ca.saboor.larpdot.service.IslandAnnouncementState.customNotificationAnnouncement.collectAsState()
    val isPillActive = primarySlot != null
    val primaryType = primarySlot?.type

    val resolvedPrimaryActivity = if (primaryType == IslandType.NOTIFICATION_ACTIVITY) {
        resolveIslandSlotActivity(primarySlot, visibleNotificationActivity, visibleShortTermActivities, eligibleActivities)
            ?: visibleNotificationActivity
    } else null
    var lastPrimaryActivity by remember { mutableStateOf<NotificationActivityInfo?>(null) }
    LaunchedEffect(resolvedPrimaryActivity) {
        if (resolvedPrimaryActivity != null) lastPrimaryActivity = resolvedPrimaryActivity
    }
    val displayPrimaryActivity = resolvedPrimaryActivity ?: lastPrimaryActivity ?: visibleNotificationActivity
    val statusArrivalOffsetState = rememberStatusArrivalOffset(displayPrimaryActivity, !isExpanded)

    val animationDurationMultiplier = islandAnimationDurationMultiplier()
    val bubbleSpeedMult = animationDurationMultiplier.coerceIn(0.5f, 2.0f)

    val musicSecondaryBubbleSwipeControl by OverlayPreferences.musicSecondaryBubbleSwipeControlFlow.collectAsState()
    val musicAlwaysShowSecondaryInfo by OverlayPreferences.musicAlwaysShowSecondaryInfoFlow.collectAsState()
    val musicCollapseRightWing by OverlayPreferences.musicCollapseRightWingFlow.collectAsState()
    val flashlightAlwaysShowSecondaryInfo by OverlayPreferences.flashlightAlwaysShowSecondaryInfoFlow.collectAsState()
    val flashlightCollapseRightWing by OverlayPreferences.flashlightCollapseRightWingFlow.collectAsState()
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    var miniPillSlots by remember { mutableStateOf(setOf<IslandSlot>()) }
    var secondaryDetailsPull by remember { mutableStateOf<Pair<IslandSlot, Float>?>(null) }
    var secondaryDetailsSettle by remember { mutableStateOf<Job?>(null) }
    var miniPillCollapsedSlots by remember { mutableStateOf(setOf<IslandSlot>()) }
    LaunchedEffect(secondaryTypes, primarySlot, musicSecondaryBubbleSwipeControl) {
        val activeSet = (secondaryTypes + listOfNotNull(primarySlot)).toSet()
        val next = miniPillSlots.intersect(activeSet)
        miniPillSlots = if (musicSecondaryBubbleSwipeControl) {
            next.filterNot { it.type == IslandType.MEDIA }.toSet()
        } else {
            next
        }
        miniPillCollapsedSlots = miniPillCollapsedSlots.intersect(activeSet)
    }
    LaunchedEffect(musicAlwaysShowSecondaryInfo, flashlightAlwaysShowSecondaryInfo, activitySettings.alwaysShowSecondaryInfoIds) {
        miniPillCollapsedSlots = emptySet()
    }

    fun isSlotAlwaysMiniPill(slot: IslandSlot): Boolean {
        val activity = resolveIslandSlotActivity(slot, visibleNotificationActivity, visibleShortTermActivities, eligibleActivities)
        val slotCustom = if (slot.type == IslandType.CUSTOM) {
            visibleCustomIslands.firstOrNull { it.id == slot.customIslandId }
        } else null
        return isSlotAlwaysShowingSecondaryInfo(
            slot = slot,
            activity = activity,
            customIsland = slotCustom,
            musicAlwaysShow = musicAlwaysShowSecondaryInfo,
            flashlightAlwaysShow = flashlightAlwaysShowSecondaryInfo,
            activitySettings = activitySettings,
        )
    }

    fun isSlotMiniPill(slot: IslandSlot): Boolean =
        if (isSlotAlwaysMiniPill(slot)) slot !in miniPillCollapsedSlots else slot in miniPillSlots

    var lastDisplayType by remember { mutableStateOf(IslandType.MEDIA) }
    LaunchedEffect(primaryType) {
        if (primaryType != null) {
            lastDisplayType = primaryType
        }
    }

    val activeDisplayType = primaryType ?: lastDisplayType
    val resolvedPrimaryCustom = if (primaryType == IslandType.CUSTOM) {
        visibleCustomIslands.firstOrNull { it.id == primarySlot.customIslandId }
    } else null
    var lastCustomIsland by remember { mutableStateOf<CustomIsland?>(null) }
    LaunchedEffect(resolvedPrimaryCustom) {
        if (resolvedPrimaryCustom != null) lastCustomIsland = resolvedPrimaryCustom
    }
    val displayCustomIsland = resolvedPrimaryCustom ?: lastCustomIsland ?: visibleCustomIslands.firstOrNull()

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val cameraGeometry = islandCameraGeometry(cutoutInfo.radiusPx, density.density)
    val cutoutDiameterDp = cameraGeometry.diameter.dp
    val compactPillThickness = cameraGeometry.thickness.dp
    val cutoutMode = islandCutoutMode(cutoutInfo)
    val attachSecondaryBubbles by OverlayPreferences.attachSecondaryBubblesFlow.collectAsState()
    val liquidMotion by OverlayPreferences.liquidBubbleMotionFlow.collectAsState()
    val animateBridges = liquidMotion && !ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion.current && !isExpanded && !hideCompactPill
    val secondaryBubblesAttached = cutoutMode.attachesToEdge && attachSecondaryBubbles
    val cornerRadiusSetting by OverlayPreferences.compactCornerRadiusFlow.collectAsState()
    val notchLowerCornerRadius by OverlayPreferences.notchLowerCornerRadiusFlow.collectAsState()
    val notchUpperCornerRadius by OverlayPreferences.notchUpperCornerRadiusFlow.collectAsState()
    val hardwareBounds = cutoutInfo.boundingRect.takeIf { cutoutMode.attachesToEdge }
    val cutoutSpan = hardwareBounds?.let {
        with(density) { (if (isLandscape) it.height() else it.width()).toDp() }
    }?.coerceAtLeast(cutoutDiameterDp) ?: cutoutDiameterDp
    val mainThickness = hardwareBounds?.let {
        with(density) { (if (isLandscape) it.width() else it.height()).toDp() }
    }?.coerceAtLeast(compactPillThickness) ?: compactPillThickness
    val compactCornerRadius = if (cutoutMode.attachesToEdge) notchLowerCornerRadius.dp.coerceAtMost(mainThickness)
        else cornerRadiusSetting.dp.coerceAtMost(mainThickness / 2f)
    val activeActivityCount = (if (isPillActive) 1 else 0) + secondaryTypes.size
    val smallerBubblesMode by OverlayPreferences.smallerBubblesModeFlow.collectAsState()
    val smallerBubbles = smallerBubblesMode.shouldShrink(activeActivityCount)
    val secondaryDotSize by animateDpAsState(
        targetValue = secondaryBubbleThicknessDp(compactPillThickness.value, smallerBubbles).dp,
        animationSpec = LarpMotion.islandResize(bubbleSpeedMult),
        label = "secondary_dot_size",
    )
    val islandSpacingDp by OverlayPreferences.islandSpacingDpFlow.collectAsState()

    val musicLeftSide by OverlayPreferences.minimizedMusicLeftSideFlow.collectAsState()
    val musicRightSide by OverlayPreferences.minimizedMusicRightSideFlow.collectAsState()
    val showMinimizedTitle = musicLeftSide == OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE ||
        musicRightSide == OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE
    val showMinimizedVisualizer = musicLeftSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ||
        musicRightSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
    val waveformBandCount by OverlayPreferences.waveformBandCountFlow.collectAsState()
    val waveformBarWidth by OverlayPreferences.waveformBarWidthFlow.collectAsState()
    val waveformBarSpacing by OverlayPreferences.waveformBarSpacingFlow.collectAsState()
    val isAnnouncing = !preview && isSongAnnouncement && showSongAnnouncement && isMusicActive &&
        activeDisplayType == IslandType.MEDIA && !isExpanded && !isExiting
    val activeActivityAnnouncement = liveUpdateAnnouncement?.takeIf {
        !preview && activeDisplayType == IslandType.NOTIFICATION_ACTIVITY &&
            displayPrimaryActivity?.key == it.key &&
            !isExpanded &&
            !isExiting
    }
    val matchedPrimaryCustomNotif = displayCustomIsland?.matchingNotification(
        if (deviceLocked) {
            customNotifications.values.filter { it.isVisibleOnLockScreen(lockScreenPolicy) }
        } else {
            customNotifications.values
        },
    )
    val activeCustomAnnouncement = if (!preview && activeDisplayType == IslandType.CUSTOM &&
        displayCustomIsland != null && matchedPrimaryCustomNotif != null &&
        !isExpanded && !isExiting
    ) {
        customNotificationAnnouncement?.takeIf { it.key == matchedPrimaryCustomNotif.key && displayCustomIsland.id in it.customIslandIds }?.let {
            remember(it, displayCustomIsland, matchedPrimaryCustomNotif) {
                customIslandAnnouncementText(it, displayCustomIsland, matchedPrimaryCustomNotif)
            }
        }
    } else null
    val isAnyAnnouncing = isAnnouncing || activeActivityAnnouncement != null || activeCustomAnnouncement != null
    @Composable
    fun marquee(type: IslandType, text: CompactAnnouncementText?): AnnouncementMarquee? {
        if (text == null) return null
        val reading = when (type) {
            IslandType.MEDIA -> MediaPlaybackState.songReading
            IslandType.NOTIFICATION_ACTIVITY -> IslandAnnouncementState.liveReading
            IslandType.CUSTOM -> IslandAnnouncementState.customReading
            else -> return null
        }.collectAsState().value ?: return null
        return remember(reading, text) { AnnouncementMarquee(reading, setOf(text.title, text.subtitle, text.label)) }
    }
    val secondaryAnnouncements = if (!preview && !isExpanded && !isExiting) {
        val announcingCustomIds = announcingCustomIslandIds(
            customIslands = visibleCustomIslands,
            notifications = customNotifications.values,
            announcement = customNotificationAnnouncement,
            deviceLocked = deviceLocked,
            lockScreenPolicy = lockScreenPolicy,
        )
        buildMap {
            for (slot in secondaryTypes) {
                val announcement = when (slot.type) {
                    IslandType.MEDIA -> if (isSongAnnouncement && showSongAnnouncement) {
                        CompactAnnouncementText(mediaInfo.title, mediaInfo.artist)
                    } else null
                    IslandType.NOTIFICATION_ACTIVITY -> liveUpdateAnnouncement
                        ?.takeIf { it.key == slot.activityKey }
                        ?.let { CompactAnnouncementText(it.title, it.subtitle) }
                    IslandType.CUSTOM -> customNotificationAnnouncement
                        ?.takeIf { slot.customIslandId in announcingCustomIds }
                        ?.let { active ->
                            val island = visibleCustomIslands.firstOrNull { it.id == slot.customIslandId }
                            val notification = customNotifications[active.key]
                            if (island != null && notification != null) customIslandAnnouncementText(active, island, notification)
                            else null
                        }
                    IslandType.FLASHLIGHT -> null
                }
                if (announcement != null && announcement.label.isNotEmpty()) put(slot, announcement)
            }
        }
    } else emptyMap()
    val pulseEntireIsland by OverlayPreferences.pulseEntireIslandEnabledFlow.collectAsState()
    val pulseAmount by OverlayPreferences.pulseAmountFlow.collectAsState()
    val pulseActive = pulseEntireIsland && isMusicActive && !isExpanded
    val currentBpm by BpmDetector.currentBpm.collectAsState()
    val isBpmResolved by BpmDetector.isResolved.collectAsState()
    val liveMediaPositionMs = rememberLiveMediaPositionMs(mediaInfo, useLiveStream = pulseActive)
    val bpmPulseState = rememberBpmPulse(
        bpm = if (isBpmResolved) currentBpm else null,
        positionMsProvider = { liveMediaPositionMs.value },
        isPlaying = mediaInfo.isPlaying,
        enabled = pulseActive,
    )

    fun idlePulseScale(type: IslandType): Float =
        if (pulseActive && mediaInfo.isPlaying && type == IslandType.MEDIA) {
            1f + 0.035f * bpmPulseState.value * pulseAmount
        } else 1f

    val notificationActivityStatus = displayPrimaryActivity?.let { rememberCompactActivityStatus(it) }
    val flashlightStatus = rememberCompactFlashlightStatus()

    val presentations = rememberIslandPresentations(
        mediaInfo, displayPrimaryActivity, notificationActivityStatus, flashlightStatus,
        compactPillThickness, cutoutDiameterDp, isAnnouncing, displayCustomIsland,
    )
    val presentation = presentations.getValue(activeDisplayType)
    val outlineColor = when {
        !tintIslandOutline || cutoutMode.attachesToEdge -> Color.White
        activeDisplayType == IslandType.CUSTOM -> rememberCustomIslandOutlineAccent(displayCustomIsland)
        else -> presentation.accent
    }
    val activeExtraDp = presentation.compactExtra
    val visualizerWidthDp = compactVisualizerWidthDp(
        showVisualizer = showMinimizedVisualizer,
        bandCount = waveformBandCount,
        barWidth = waveformBarWidth,
        barSpacing = waveformBarSpacing,
    )
    val secondaryTrailingSide = secondaryMusicTrailingSide(musicLeftSide, musicRightSide)
    val musicRightInfoExtentDp = if (isMusicActive) {
        val trailingVisWidth = if (secondaryTrailingSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER) {
            compactVisualizerWidthDp(true, waveformBandCount, waveformBarWidth, waveformBarSpacing).dp
        } else 0.dp
        secondaryMusicRightInfoExtent(
            mediaInfo = mediaInfo,
            timestamp = timestampForMusicSide(secondaryTrailingSide),
            showTitle = secondaryTrailingSide == OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE,
            visualizerWidth = trailingVisWidth,
            isLandscape = isLandscape,
        ).value
    } else 0f
    val gapDp = islandSpacingDp.dp

    @Composable
    fun secondaryExtent(slot: IslandSlot?, active: Boolean, isMiniPill: Boolean): Dp {
        if (slot == null || !active) return 0.dp
        val activity = resolveIslandSlotActivity(slot, visibleNotificationActivity, visibleShortTermActivities, eligibleActivities)
        val status = activity?.let { rememberCompactActivityStatus(it) }
        val slotCustom = if (slot.type == IslandType.CUSTOM) {
            visibleCustomIslands.firstOrNull { it.id == slot.customIslandId }
        } else null
        return secondaryItemWidthDp(
            type = slot.type,
            thicknessDp = secondaryDotSize.value,
            isMiniPill = isMiniPill,
            flashlightStatus = flashlightStatus,
            activityStatus = status,
            smaller = smallerBubbles,
            hasEarbudBatteryLevels = activity?.pairedEarbudBatteryLevels != null,
            musicRightInfoExtentDp = musicRightInfoExtentDp,
            customRightInfoExtentDp = rememberSecondaryCustomRightInfoExtentDp(slotCustom, secondaryDotSize.value),
            statusTextWidthDp = if (isMiniPill) secondaryStatusTextWidth(
                slot.type, if (slot.type == IslandType.FLASHLIGHT) flashlightStatus else status, activity,
            ) else 0f,
        ).dp
    }

    val primaryRightWingCollapsible = isIslandRightWingCollapsible(
        type = activeDisplayType,
        activity = displayPrimaryActivity,
        customIsland = displayCustomIsland,
        musicCollapseRightWing = musicCollapseRightWing,
        flashlightCollapseRightWing = flashlightCollapseRightWing,
        activitySettings = activitySettings,
    )
    val effectiveHasRightWingContent = isAnyAnnouncing ||
        (presentation.hasRightWingContent && !primaryRightWingCollapsible)

    val secondaryExtents = mutableMapOf<IslandSlot, Dp>()
    for (slot in secondaryTypes) {
        key("secondary_extent", slot) {
            secondaryExtents[slot] = secondaryExtent(slot, active = true, isMiniPill = isSlotMiniPill(slot))
        }
    }
    val axisCenter = with(density) {
        (if (isLandscape) cutoutInfo.centerY else cutoutInfo.centerX).toDp().value
    }
    val view = LocalView.current
    val axisSizePx = if (isLandscape) view.height else view.width
    val measuredAxisLength = axisSizePx.takeIf { it > 0 }?.let { it / density.density }
        ?: (if (isLandscape) configuration.screenHeightDp else configuration.screenWidthDp).toFloat()
    val axisLength = if (isLandscape) minOf(measuredAxisLength, configuration.screenHeightDp.toFloat()) else measuredAxisLength
    val physicalLeading = (axisCenter - cutoutSpan.value / 2f).coerceAtLeast(0f)
    val physicalTrailing = (axisLength - axisCenter - cutoutSpan.value / 2f).coerceAtLeast(0f)

    val iconBounds = if (!preview && !isLandscape && (isPillActive || secondaryTypes.isNotEmpty()))
        ca.saboor.larpdot.service.StatusBarIconBounds.visible.collectAsState().value else emptyList()
    val iconRoom = if (iconBounds.isEmpty()) null else ca.saboor.larpdot.service.statusBarWingRoom(
        iconBounds, cutoutInfo.centerX, cutoutInfo.centerY, cutoutSpan.value * density.density,
        mainThickness.value * density.density, axisLength * density.density, 3f * density.density)
    val leadingRoom = iconRoom?.first?.div(density.density) ?: physicalLeading
    val trailingRoom = iconRoom?.second?.div(density.density) ?: physicalTrailing
    val wingPlacement = compactWingPlacement(
        physicalLeading,
        physicalTrailing,
        maxOf(cutoutDiameterDp, secondaryDotSize + gapDp).value,
        cutoutInfo.compactContentAlignment,
    )
    val oneSided = wingPlacement != CompactWingPlacement.SPLIT
    val openSideRoom = if (wingPlacement == CompactWingPlacement.LEADING) leadingRoom else trailingRoom
    val bubbleBudget = if (isPillActive) openSideRoom - minOf(cutoutDiameterDp.value * 2f, openSideRoom / 2f) else openSideRoom
    val bubbleGap = if (oneSided && secondaryTypes.isNotEmpty()) {
        minOf(gapDp, (bubbleBudget / (secondaryTypes.size * 4f)).dp)
    } else gapDp

    val primaryLeftContent = if (isPillActive && (isAnyAnnouncing || presentation.hasLeftWingContent)) 1 else 0
    val primaryRightContentWithoutRightBubble =
        if (isPillActive && (isAnyAnnouncing || presentation.hasRightWingContent)) 1 else 0
    val primaryRightContentWithRightBubble = if (isPillActive) {
        if (isLandscape) primaryRightContentWithoutRightBubble else if (effectiveHasRightWingContent) 1 else 0
    } else 0
    val preferredSecondarySplit = splitSecondarySlots(
        secondary = secondaryTypes,
        primaryLeftContent = primaryLeftContent,
        primaryRightContentWithRightBubble = primaryRightContentWithRightBubble,
        primaryRightContentWithoutRightBubble = primaryRightContentWithoutRightBubble,
        wingPlacement = wingPlacement,
        contentCount = { slot ->
            val extent = secondaryExtents[slot] ?: secondaryDotSize
            if (isSlotMiniPill(slot) && extent.value > secondaryDotSize.value + 0.5f) 2 else 1
        },
    )
    var previousSecondarySplit by remember(wingPlacement, isLandscape) {
        mutableStateOf(SecondarySideSplit<IslandSlot>(emptyList(), emptyList()))
    }
    val secondarySplit = if (oneSided) preferredSecondarySplit else keepSecondarySlotsOnTheirSide(
        secondary = secondaryTypes,
        previous = previousSecondarySplit,
        preferred = preferredSecondarySplit,
        leftRoom = leadingRoom,
        rightRoom = trailingRoom,
        dotStride = (secondaryDotSize + bubbleGap).value,
        leftWingCount = primaryLeftContent,
        rightWingCount = primaryRightContentWithRightBubble,
        extent = { ((secondaryExtents[it] ?: secondaryDotSize) + bubbleGap).value },
    )
    SideEffect { previousSecondarySplit = secondarySplit }

    val announcingSlot = secondaryTypes.firstOrNull { it in secondaryAnnouncements }
    val announcingOnLeading = announcingSlot in secondarySplit.left
    val hideLeadingWing = !oneSided && announcingOnLeading
    val hideTrailingWing = !oneSided && announcingSlot in secondarySplit.right
    // Keep the closest slots in their existing order when a status icon takes their space.
    fun fittingSlots(slots: List<IslandSlot>, room: Float, leading: Boolean): List<IslandSlot> {
        if (iconRoom == null) return slots
        val count = (room / (secondaryDotSize + bubbleGap).value).toInt().coerceAtLeast(0)
        return if (leading) slots.takeLast(count) else slots.take(count)
    }
    val rawLeftSlots = fittingSlots(secondarySplit.left, if (oneSided) bubbleBudget else leadingRoom, leading = true)
    val rawRightSlots = fittingSlots(secondarySplit.right, if (oneSided) bubbleBudget else trailingRoom, leading = false)

    fun sideReserve(slots: List<IslandSlot>): Float = slots.sumOf { slot ->
        ((secondaryExtents[slot] ?: secondaryDotSize).value + bubbleGap.value).toDouble()
    }.toFloat()

    val minimizedMaxWidthPercent by OverlayPreferences.minimizedMaxWidthPercent.collectAsState()
    val announcementWingExtent = if (announcingSlot != null) {
        val announcement = secondaryAnnouncements.getValue(announcingSlot)
        val textExtent = rememberAnnouncementCompactWings(
            announcement.label, "", cutoutDiameterDp.value, 0f, 0f, 0f,
        ).leadingDp.coerceAtLeast(32f)
        val normalExtent = secondaryExtents[announcingSlot] ?: secondaryDotSize
        val wingExtent = secondaryExtent(announcingSlot, active = true, isMiniPill = true)
            .coerceAtLeast(normalExtent)
        val neighbors = (if (announcingOnLeading) rawLeftSlots else rawRightSlots).filterNot { it == announcingSlot }
        val sideRoom = (if (oneSided) bubbleBudget else if (announcingOnLeading) leadingRoom else trailingRoom) -
            sideReserve(neighbors)
        secondaryExtents[announcingSlot] = secondaryAnnouncementExtentDp(
            normalExtentDp = normalExtent.value,
            wingExtentDp = wingExtent.value,
            textExtentDp = textExtent,
            sideRoomDp = sideRoom,
            bubbleGapDp = bubbleGap.value,
            maxWidthPercent = minimizedMaxWidthPercent,
        ).dp

        wingExtent
    } else secondaryDotSize

    secondaryDetailsPull?.let { (slot, fraction) ->
        if (slot in secondaryTypes && slot != announcingSlot) {
            val dotExtent = secondaryExtent(slot, active = true, isMiniPill = false)
            val detailsExtent = secondaryExtent(slot, active = true, isMiniPill = true)
            secondaryExtents[slot] = lerp(dotExtent, detailsExtent, fraction)
        }
    }

    fun fitSecondarySlots(slots: List<IslandSlot>, room: Float) {
        val available = (room - slots.size * bubbleGap.value).coerceAtLeast(0f)
        val requested = slots.map { (secondaryExtents[it] ?: secondaryDotSize).value }
        val fitted = fitSecondaryExtentsOnOneSide(requested, secondaryDotSize.value, available)
        slots.forEachIndexed { index, slot -> secondaryExtents[slot] = fitted[index].dp }
    }
    if (oneSided) {
        fitSecondarySlots(rawLeftSlots + rawRightSlots, bubbleBudget)
    } else {
        fitSecondarySlots(rawLeftSlots, leadingRoom)
        fitSecondarySlots(rawRightSlots, trailingRoom)
    }
    val rawLeftReserve = sideReserve(rawLeftSlots)
    val rawRightReserve = sideReserve(rawRightSlots)
    val requestedMediaWings = if ((!isLandscape || oneSided) && activeDisplayType == IslandType.MEDIA) {
        rememberRequestedCompactMediaWings(
            mediaInfo = mediaInfo,
            extraWidthDp = activeExtraDp.value,
            showTitle = showMinimizedTitle && isMusicActive,
            announcing = isAnnouncing,
            visualizerWidthDp = visualizerWidthDp,
            cameraDiameterDp = cutoutDiameterDp.value,
            landscape = isLandscape,
            wingPlacement = wingPlacement,
        )
    } else null
    val requestedActivityAnnouncementWings = if (!isLandscape && activeActivityAnnouncement != null) {
        val announcementText = CompactAnnouncementText(activeActivityAnnouncement.title, activeActivityAnnouncement.subtitle)
        val hasActivityRadial = activityRadialProgress(
            displayPrimaryActivity,
            activitySettings.progressOutline,
            presentation.accent,
        ) != null
        rememberAnnouncementCompactWings(
            title = announcementText.leadingText,
            subtitle = announcementText.trailingText,
            cameraDiameterDp = cutoutDiameterDp.value,
            leadingChromeDp = 18f,
            trailingChromeDp = if (hasActivityRadial) compactBatteryRingDiameter(cutoutDiameterDp).value else 0f,
            baseExtraDp = activeExtraDp.value,
        )
    } else null
    val requestedCustomAnnouncementWings = if (!isLandscape && activeCustomAnnouncement != null && displayCustomIsland != null) {
        val iconSizeDp = secondaryBubbleIconSize(cutoutDiameterDp).value
        val leftGraphic = displayCustomIsland.left.widgetId == null &&
            displayCustomIsland.left.text.isNullOrBlank() &&
            (displayCustomIsland.left.image != null || displayCustomIsland.left.icon != null)
        val rightGraphic = displayCustomIsland.right.widgetId == null &&
            displayCustomIsland.right.text.isNullOrBlank() &&
            (displayCustomIsland.right.image != null || displayCustomIsland.right.icon != null)
        rememberAnnouncementCompactWings(
            title = activeCustomAnnouncement.leadingText,
            subtitle = activeCustomAnnouncement.trailingText,
            cameraDiameterDp = cutoutDiameterDp.value,
            leadingChromeDp = if (leftGraphic) iconSizeDp else 0f,
            trailingChromeDp = if (rightGraphic) iconSizeDp else 0f,
            baseExtraDp = activeExtraDp.value,
        )
    } else null
    val activeRequestedAnnouncementWings = when {
        activeDisplayType == IslandType.MEDIA && isAnnouncing -> requestedMediaWings
        activeDisplayType == IslandType.NOTIFICATION_ACTIVITY -> requestedActivityAnnouncementWings
        activeDisplayType == IslandType.CUSTOM -> requestedCustomAnnouncementWings
        else -> null
    }
    val hideSecondaryForAnnouncement = !oneSided && !isLandscape &&
        announcingSlot == null &&
        activeRequestedAnnouncementWings != null &&
        shouldHideSecondaryBubblesForAnnouncement(
            requested = activeRequestedAnnouncementWings,
            diameter = cutoutSpan.value,
            screenWidth = leadingRoom + cutoutSpan.value + trailingRoom,
            cameraX = leadingRoom + cutoutSpan.value / 2f,
            maxWidthPercent = minimizedMaxWidthPercent,
            leftBubbleExtentDp = rawLeftReserve,
            rightBubbleExtentDp = rawRightReserve,
        )

    val leftSlots = if (hideSecondaryForAnnouncement) emptyList() else rawLeftSlots
    val rightSlots = if (hideSecondaryForAnnouncement) emptyList() else rawRightSlots
    val hasLeftBubble = leftSlots.isNotEmpty()
    val hasRightBubble = rightSlots.isNotEmpty()
    val leftReserve = if (hasLeftBubble) rawLeftReserve else 0f
    val rightReserve = if (hasRightBubble) rawRightReserve else 0f

    var retainedLeftSlots by remember { mutableStateOf(leftSlots) }
    var retainedRightSlots by remember { mutableStateOf(rightSlots) }
    val displayLeftSlots = remember(retainedLeftSlots, leftSlots, rightSlots, primarySlot) {
        reconcileAnimatedSlots(retainedLeftSlots.filterNot { it == primarySlot || it in rightSlots }, leftSlots)
    }
    val displayRightSlots = remember(retainedRightSlots, rightSlots, leftSlots, primarySlot) {
        reconcileAnimatedSlots(retainedRightSlots.filterNot { it == primarySlot || it in leftSlots }, rightSlots)
    }
    SideEffect {
        if (retainedLeftSlots != displayLeftSlots) retainedLeftSlots = displayLeftSlots
        if (retainedRightSlots != displayRightSlots) retainedRightSlots = displayRightSlots
    }
    val activeLeftSet = remember(leftSlots) { leftSlots.toSet() }
    val activeRightSet = remember(rightSlots) { rightSlots.toSet() }

    val oneSidedWingRoom = if (oneSided) {
        (openSideRoom - leftReserve - rightReserve).coerceAtLeast(0f) * (minimizedMaxWidthPercent / 100f)
    } else 0f
    val hasBothWings = isAnyAnnouncing || (presentation.hasLeftWingContent && presentation.hasRightWingContent)
    val preferredWingGap = if (hasBothWings && oneSidedWingRoom > bubbleGap.value) bubbleGap else 0.dp
    val fittedWings = if (oneSided) {
        val requested = activeRequestedAnnouncementWings ?: when (activeDisplayType) {
            IslandType.MEDIA -> requireNotNull(requestedMediaWings)
            IslandType.CUSTOM -> displayCustomIsland?.let {
                rememberCustomCornerWings(it, cutoutDiameterDp, wingPlacement)
            } ?: CompactMediaWings(0f, 0f)
            IslandType.FLASHLIGHT -> rememberFlashlightCornerWings(flashlightStatus, cutoutDiameterDp, wingPlacement)
            IslandType.NOTIFICATION_ACTIVITY -> rememberActivityCornerWings(
                displayPrimaryActivity, notificationActivityStatus, cutoutDiameterDp, activitySettings.progressOutline, wingPlacement,
            )
        }
        val reservedGap = if (requested.leadingDp > 0f && requested.trailingDp > 0f) preferredWingGap.value else 0f
        fitWingsOnOneSide(requested, oneSidedWingRoom - reservedGap)
    } else if (isLandscape) {
        val wing = presentation.landscapeExtra.value / 2f
        val leading = minOf(wing, (leadingRoom - leftReserve).coerceAtLeast(0f))
        val trailing = minOf(wing, (trailingRoom - rightReserve).coerceAtLeast(0f))
        if (announcingSlot == null) {
            val symmetricWing = minOf(leading, trailing)
            CompactMediaWings(symmetricWing, symmetricWing)
        } else CompactMediaWings(leading, trailing)
    } else if (activeDisplayType == IslandType.MEDIA) configuredCompactMediaWings(
        mediaInfo = mediaInfo,
        extraWidthDp = activeExtraDp.value,
        showTitle = showMinimizedTitle && isMusicActive,
        announcing = isAnnouncing,
        visualizerWidthDp = visualizerWidthDp,
        cameraDiameterDp = cutoutDiameterDp.value,
        cameraSpanDp = cutoutSpan.value,
        cameraCenterXPx = cutoutInfo.centerX,
        leadingBubbleExtentDp = leftReserve,
        trailingBubbleExtentDp = rightReserve,
        landscape = false,
        hasRightWingContent = effectiveHasRightWingContent,
        hasRightBubble = hasRightBubble,
        requestedWings = requestedMediaWings,
        fitSymmetrically = announcingSlot == null,
    ) else if (activeRequestedAnnouncementWings != null) {
        rememberFittedCompactWings(
            activeRequestedAnnouncementWings,
            cutoutSpan.value,
            cutoutInfo.centerX,
            leftReserve,
            rightReserve,
            symmetric = false,
        )
    } else {
        val collapsedRight = !effectiveHasRightWingContent && hasRightBubble
        val requested = if (collapsedRight) {
            CompactMediaWings(
                leadingDp = presentation.collapsedLeadingExtra?.value ?: (activeExtraDp.value / 2f),
                trailingDp = 0f,
            )
        } else {
            val wing = activeExtraDp.value / 2f
            CompactMediaWings(wing, wing)
        }
        rememberFittedCompactWings(
            requested, cutoutSpan.value, cutoutInfo.centerX,
            leftReserve, rightReserve,
            symmetric = !collapsedRight && announcingSlot == null,
        )
    }
    val compactWings = if (oneSided || iconRoom == null) fittedWings else CompactMediaWings(
        minOf(fittedWings.leadingDp, (leadingRoom - leftReserve).coerceAtLeast(0f)),
        minOf(fittedWings.trailingDp, (trailingRoom - rightReserve).coerceAtLeast(0f)),
    )
    val currentCornerRadius by animateDpAsState(
        targetValue = compactCornerRadius,
        animationSpec = LarpMotion.islandResize(bubbleSpeedMult),
        label = "compact_corner",
    )
    val currentUpperRadius by animateDpAsState(
        targetValue = notchUpperCornerRadius.dp,
        animationSpec = LarpMotion.islandResize(bubbleSpeedMult),
        label = "notch_upper_corner",
    )
    val mainShape = RoundedCornerShape(currentCornerRadius)

    val pillVisibility = rememberIslandVisibility(isPillActive, "compact_pill")
    val pillProgress by pillVisibility.animateIslandReveal(0.80f, bubbleSpeedMult, "compact_pill_progress")
    val targetWings = Offset(
        if (hideLeadingWing) 0f else compactWings.leadingDp,
        if (hideTrailingWing) 0f else compactWings.trailingDp,
    )
    val animatedTargetWings by animateOffsetAsState(
        targetValue = targetWings,
        animationSpec = LarpMotion.islandResize(bubbleSpeedMult),
        label = "compact_target_wings",
    )
    val clampedPillProgress = pillProgress.coerceAtLeast(0f)
    val wingProgress = if (isLandscape || oneSided) clampedPillProgress.coerceAtMost(1f) else clampedPillProgress
    val leadingWing = (animatedTargetWings.x * wingProgress).coerceAtLeast(0f)
    val trailingWing = (animatedTargetWings.y * wingProgress).coerceAtLeast(0f)
    val wingsSpan = leadingWing + trailingWing
    val wingGap = if (compactWings.leadingDp > 0f && compactWings.trailingDp > 0f) {
        preferredWingGap * wingProgress
    } else 0.dp
    val totalSpan = wingsSpan + wingGap.value
    val leadingSpan = when (wingPlacement) {
        CompactWingPlacement.SPLIT -> leadingWing
        CompactWingPlacement.LEADING -> totalSpan
        CompactWingPlacement.TRAILING -> 0f
    }
    val trailingSpan = totalSpan - leadingSpan
    val currentWidth = if (isLandscape) mainThickness else cutoutSpan + totalSpan.dp
    val trailingWingFraction = if ((!isLandscape || oneSided) && wingsSpan > 0f) trailingWing / wingsSpan else 0.5f
    val currentHeight = if (isLandscape) cutoutSpan + totalSpan.dp
        else lerp(cutoutDiameterDp, mainThickness, clampedPillProgress.coerceAtMost(1f))
    val shellAlpha = motionFraction(pillProgress, 0f, 0.30f)
    val contentAlpha = motionFraction(pillProgress, 0.16f, 0.82f)

    fun islandModel(
        type: IslandType,
        slot: IslandSlot? = null,
        activity: NotificationActivityInfo? = displayPrimaryActivity,
        customIsland: CustomIsland? = displayCustomIsland,
    ): IslandModel {
        val expand: () -> Unit = { requestExpand(type, slot) }
        val presentationForType = presentations.getValue(type)
        fun sourceFrame(): CompactIslandFrame? = if (slot == null) mainPillFrame[0] else secondaryFrames[slot]
        fun notifyAppLaunch(
            accent: Color,
            iconBitmap: android.graphics.Bitmap? = null,
            packageName: String? = null,
        ) {
            val frame = sourceFrame() ?: return
            onAppLaunch(
                IslandLaunchRequest(
                    sourceBounds = frame.bounds,
                    startCornerRadiusPx = if (cutoutMode.attachesToEdge && frame.cornerRadiusDp != null) {
                        with(density) { frame.cornerRadiusDp.dp.toPx() }
                    } else minOf(frame.bounds.width, frame.bounds.height) / 2f,
                    accentColor = accent,
                    iconBitmap = iconBitmap,
                    packageName = packageName,
                    fromExpanded = false,
                    attachedEdge = cutoutInfo.edge.takeIf {
                        cutoutMode.attachesToEdge && (!frame.isSecondary || secondaryBubblesAttached)
                    },
                    startUpperCornerRadiusPx = with(density) { (frame.upperCornerRadiusDp ?: 0f).dp.toPx() },
                ),
            )
        }
        val activate: () -> Unit = when (type) {
            IslandType.CUSTOM -> {
                {
                    customIsland?.runTapAction(
                        context = context,
                        expand = expand,
                        onAppLaunched = { pkg ->
                            notifyAppLaunch(
                                accent = presentationForType.accent,
                                packageName = pkg,
                            )
                        },
                    )
                }
            }
            IslandType.MEDIA -> {
                {
                    activateOrExpand(
                        {
                            openPlayerApp(context, mediaInfo).also { opened ->
                                if (opened) {
                                    notifyAppLaunch(
                                        accent = presentationForType.accent,
                                        iconBitmap = mediaInfo.albumArt,
                                        packageName = mediaInfo.playerPackageName ?: mediaInfo.controller?.packageName,
                                    )
                                }
                            }
                        },
                        expand,
                    )
                }
            }
            IslandType.FLASHLIGHT -> onFlashlightToggle
            IslandType.NOTIFICATION_ACTIVITY -> {
                {
                    activateOrExpand(
                        {
                            (activity?.let { NotificationActivityState.open(context, it) } == true).also { opened ->
                                if (opened && activity != null) {
                                    notifyAppLaunch(
                                        accent = presentationForType.accent,
                                        iconBitmap = activity.appIcon,
                                        packageName = activity.packageName,
                                    )
                                }
                            }
                        },
                        expand,
                    )
                }
            }
        }
        return IslandModel(type, activate, activate, presentationForType)
    }

    val tapToExpand by OverlayPreferences.tapToExpandFlow.collectAsState()
    val holdToExpandDurationMs by OverlayPreferences.holdToExpandDurationMsFlow.collectAsState()
    val primaryHoldScale = if (ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion.current) 1f else 1.18f
    val primaryPress = rememberIslandPressFeedback(
        identity = primarySlot ?: activeDisplayType,
        enabled = !preview && isPillActive && !isExpanded,
        pressedScale = primaryHoldScale,
        idlePulseScale = { idlePulseScale(activeDisplayType) },
        pressDurationMs = holdToExpandDurationMs,
    )
    LaunchedEffect(primaryPress.scaleState) {
        snapshotFlow { primaryPress.scaleState.value }.collect { onCompactScaleChanged(it) }
    }

    val coroutineScope = rememberCoroutineScope()
    val primaryArtworkSwipe = rememberTrackArtworkSwipe(
        mediaInfo, !preview && !isExpanded && isPillActive && activeDisplayType == IslandType.MEDIA && isMusicActive,
        referenceWidth = cutoutDiameterDp,
    )
    val dragOffsetAnim = remember { Animatable(0f) }
    val maxDragOffsetPx = with(density) { 8.dp.toPx() }
    LaunchedEffect(dragOffsetAnim, maxDragOffsetPx) {
        snapshotFlow { (dragOffsetAnim.value / maxDragOffsetPx).coerceIn(-1f, 1f) }.collect { onCompactStretchChanged(it) }
    }

    fun setSecondaryMiniPill(slot: IslandSlot, show: Boolean) {
        if (isSlotAlwaysMiniPill(slot)) {
            miniPillCollapsedSlots = if (show) miniPillCollapsedSlots - slot else miniPillCollapsedSlots + slot
        } else {
            miniPillSlots = if (show) miniPillSlots + slot else miniPillSlots - slot
        }
    }

    fun dragActions(
        type: IslandType,
        secondary: Boolean,
        slot: IslandSlot? = null,
        isMiniPill: Boolean = false,
        detailsTravelPx: Float = 0f,
        artworkSwipe: TrackArtworkSwipe? = null,
    ): IslandDragActions {
        fun swipeTrack(right: Boolean, velocity: Float) {
            artworkSwipe?.commit(mediaInfo, if (right) 1 else -1, velocity)
            hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
            if (right) MediaPlaybackState.skipPrevious() else MediaPlaybackState.skipNext()
        }
        fun trackDragActions() = IslandDragActions(
            onSwipe = ::swipeTrack,
            onSwipePull = artworkSwipe?.let { it::drag },
            onSwipeRelease = artworkSwipe?.let { it::release },
            stretchOnSwipe = true,
        )
        val canShowMiniPill = detailsTravelPx > 0f
        val base = if (secondary) {
            if (shouldUseMusicSwipeOnSecondaryBubble(type, isMusicActive, musicSecondaryBubbleSwipeControl)) {
                trackDragActions()
            } else if (slot != null && (canShowMiniPill || isMiniPill)) {
                var settledFraction = if (isMiniPill) 1f else 0f
                var revealDirection = 1f
                IslandDragActions(
                    onSwipePull = { travel ->
                        secondaryDetailsSettle?.cancel()
                        revealDirection = if (isMiniPill && travel > 0f) -1f else 1f
                        secondaryDetailsPull = slot to islandSwipeReveal(isMiniPill, revealDirection * travel, detailsTravelPx)
                    },
                    onSwipeRelease = release@{ velocity ->
                        val (activeSlot, fraction) = secondaryDetailsPull ?: return@release
                        if (activeSlot != slot) return@release
                        secondaryDetailsSettle = coroutineScope.launch {
                            if (fraction != settledFraction) {
                                Animatable(fraction).animateTo(
                                    settledFraction, LarpMotion.islandResize(bubbleSpeedMult),
                                    initialVelocity = islandSwipeProgressVelocity(revealDirection * velocity, detailsTravelPx),
                                ) { secondaryDetailsPull = slot to value.coerceIn(0f, 1f) }
                            }
                            secondaryDetailsPull = null
                        }
                    },
                    onSwipe = { swipeRight, _ ->
                        val next = nextSecondaryMiniPillState(isMiniPill, canShowMiniPill, swipeRight)
                        if (next != null) {
                            hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
                            setSecondaryMiniPill(slot, next)
                            settledFraction = if (next) 1f else 0f
                        }
                    },
                )
            } else {
                IslandDragActions()
            }
        } else {
            when (type) {
                IslandType.CUSTOM -> IslandDragActions()
                IslandType.FLASHLIGHT -> flashlightDragActions(coroutineScope, density.density) {
                    hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                }
                IslandType.MEDIA -> if (isMusicActive) trackDragActions() else IslandDragActions()
                IslandType.NOTIFICATION_ACTIVITY -> IslandDragActions()
            }
        }
        val dismissAction: () -> Unit = {
            hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
            onDismiss(type, slot)
        }
        val shadeAction: (() -> Unit)? = if (!secondary && !hasSwipeDownCustomIsland) {
            { ca.saboor.larpdot.service.DotAccessibilityService.openNotificationShade(context) }
        } else null
        val swipe = base.onSwipe
        val horizontalActions = when {
            swipe == null -> emptyList()
            type == IslandType.MEDIA && (!secondary || musicSecondaryBubbleSwipeControl) -> listOf(
                CustomAccessibilityAction("Next track") { swipe(false, 0f); true },
                CustomAccessibilityAction("Previous track") { swipe(true, 0f); true },
            )
            else -> listOf(
                CustomAccessibilityAction(if (isMiniPill) "Hide details" else "Show details") {
                    swipe(true, 0f)
                    true
                },
            )
        }
        return base.copy(
            onDown = shadeAction,
            onUp = dismissAction,
            accessibilityActions = base.accessibilityActions + horizontalActions + buildList {
                add(CustomAccessibilityAction("Dismiss island") { dismissAction(); true })
                if (shadeAction != null) {
                    add(CustomAccessibilityAction("Open notifications") { shadeAction(); true })
                } else if (!secondary && hasSwipeDownCustomIsland) {
                    add(CustomAccessibilityAction("Open swipe-down island") {
                        onOpenSwipeDownCustomIsland()
                        true
                    })
                }
            },
        )
    }

    val mainPillIdentity: Any = primarySlot ?: activeDisplayType
    val primaryVerticalPull = rememberIslandPull(mainPillIdentity, 24.dp)
    val primaryDragActions = dragActions(
        activeDisplayType, secondary = false, slot = primarySlot, artworkSwipe = primaryArtworkSwipe,
    )
    val primaryModel = islandModel(activeDisplayType)
    if (!preview && isPillActive && !isExpanded) {
        val name = islandAccessibilityName(
            activeDisplayType, displayCustomIsland?.name, displayPrimaryActivity.takeUnless { deviceLocked },
        )
        RegisterIslandAccessibility(
            owner = PrimaryIslandAccessibilityOwner,
            description = name,
            actions = listOf(
                CustomAccessibilityAction("Expand $name") { requestExpand(activeDisplayType); true },
                CustomAccessibilityAction("Activate $name") { primaryModel.onActivate(); true },
            ) + primaryDragActions.accessibilityActions,
        )
    }
    val mainPillModifier = if (preview || isExpanded || !isPillActive) Modifier else Modifier
        .then(primaryPress.modifier)
        .islandDragGestures(
            mainPillIdentity, true, dragOffsetAnim, maxDragOffsetPx, primaryVerticalPull,
            density.density, primaryDragActions,
        )
        .islandTapGestures(
            identity = mainPillIdentity,
            enabled = true,
            tapToExpand = tapToExpand && activeDisplayType != IslandType.CUSTOM,
            holdDurationMs = holdToExpandDurationMs,
            model = primaryModel,
            onExpand = { requestExpand(activeDisplayType, pressScale = primaryPress.renderedScale()) },
            onHoldExpand = { requestExpand(activeDisplayType, pressScale = primaryHoldScale) },
            onFeedback = { hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress) },
        )

    fun attachedBounds(bounds: Rect, shape: Shape?): Rect? {
        val outline = shape?.createOutline(bounds.size, LayoutDirection.Ltr, density) as? Outline.Generic
        return outline?.path?.getBounds()?.translate(bounds.left, bounds.top)
    }

    val mainPill = @Composable { edgeExtension: Dp, shoulderLimit: Dp ->
        val notchShape = if (cutoutMode.attachesToEdge) {
            with(density) {
                attachedIslandShape(
                    edge = cutoutInfo.edge,
                    extensionPx = edgeExtension.toPx(),
                    lowerRadiusPx = currentCornerRadius.toPx(),
                    upperRadiusPx = currentUpperRadius.toPx(),
                    shoulderLimitPx = if (shoulderLimit == Dp.Unspecified) Float.POSITIVE_INFINITY else shoulderLimit.toPx(),
                )
            }
        } else null
        val shellColor = CompactIslandBackgroundColor.copy(alpha = shellAlpha)
        val horizontalStretchStrength = 0.18f
        val wingSwipeOffset: ((Boolean) -> Float)? = if (isLandscape) null else {
            val widthPx = with(density) { currentWidth.roundToPx().toFloat() }
            remember(widthPx, maxDragOffsetPx) {
                { rightEdge ->
                    compactSwipeWingOffset(widthPx, dragOffsetAnim.value / maxDragOffsetPx, horizontalStretchStrength, rightEdge)
                }
            }
        }
        fun GraphicsLayerScope.applySwipeStretch(baseScale: Float = 1f, inverse: Boolean = false) {
            applyCompactSwipeStretch(
                horizontal = dragOffsetAnim.value / maxDragOffsetPx,
                horizontalStrength = horizontalStretchStrength,
                vertical = primaryVerticalPull.pixels,
                edge = cutoutInfo.edge.takeIf { notchShape != null },
                edgeExtension = edgeExtension,
                baseScale = baseScale,
                inverse = inverse,
                leanPivotX = touchBiasPivot(primaryPress.touchNormXState.value),
                leanPivotY = touchBiasPivot(primaryPress.touchNormYState.value),
            )
        }
        Box(
            modifier = Modifier
                .width(currentWidth)
                .height(currentHeight)
                .onGloballyPositioned {
                    val bounds = it.boundsInRoot()
                    val frame = CompactIslandFrame(
                        bounds = bounds,
                        attachedBounds = attachedBounds(bounds, notchShape),
                        trailingFraction = trailingWingFraction,
                        announcing = isAnyAnnouncing,
                        cutoutSpanDp = cutoutSpan.value,
                        cornerRadiusDp = currentCornerRadius.value,
                        upperCornerRadiusDp = currentUpperRadius.value.takeIf { cutoutMode.attachesToEdge },
                        wingPlacement = wingPlacement,
                        wingGapDp = wingGap.value,
                    )
                    mainPillFrame[0] = frame
                    if (isPillActive) onCompactFrameChanged(frame)
                }
                .graphicsLayer {
                    alpha = if (hideCompactPill) 0f else 1f
                    val arrivalX = if (activeDisplayType == IslandType.NOTIFICATION_ACTIVITY) statusArrivalOffsetState.value else 0f
                    translationX = arrivalX + primaryPress.leanXState.value.dp.toPx()
                    translationY = primaryPress.leanYState.value.dp.toPx()
                    applySwipeStretch(baseScale = primaryPress.renderedScale())
                }
                .then(
                    if (notchShape != null) {
                        Modifier.drawAttachedIsland(notchShape, shellColor)
                    } else {
                        Modifier
                            .islandOutline(
                                mainShape, currentCornerRadius, { shellAlpha * compactOutlineVisibility.value },
                                enabled = !cutoutMode.attachesToEdge,
                                color = outlineColor,
                            )
                            .shadow(4.dp * shellAlpha, mainShape, clip = false)
                            .clip(mainShape)
                            .background(shellColor)
                    },
                ),
        ) {
            Box(
                modifier = Modifier.fillMaxSize().then(if (notchShape != null) Modifier.clip(notchShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (isPillActive || pillProgress > 0.001f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = contentAlpha
                                val dragBlur = verticalPullBlurFraction(
                                    verticalPx = primaryVerticalPull.pixels,
                                    maxVerticalPx = primaryVerticalPull.maxTravelPx,
                                )
                                renderEffect = compactMotionBlur.motionBlur(maxOf((1f - contentAlpha) * 0.7f, dragBlur))
                                applySwipeStretch(inverse = true)
                            }
                            .then(
                                if (isLandscape && !oneSided && leadingSpan != trailingSpan) Modifier.layout { measurable, constraints ->
                                    // Measure both vertical wings around the camera, then clip the collapsed wing.
                                    val symmetricSpan = maxOf(leadingSpan, trailingSpan)
                                    val height = (cutoutSpan + symmetricSpan.dp * 2).roundToPx()
                                    val content = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                                    layout(content.width, constraints.maxHeight) {
                                        content.place(0, (leadingSpan - symmetricSpan).dp.roundToPx())
                                    }
                                } else Modifier,
                            ),
                    ) {
                        val banner = when {
                            isAnnouncing -> CompactAnnouncementText(mediaInfo.title, mediaInfo.artist)
                            activeActivityAnnouncement != null -> CompactAnnouncementText(activeActivityAnnouncement.title, activeActivityAnnouncement.subtitle)
                            else -> activeCustomAnnouncement
                        }
                        CompositionLocalProvider(
                            LocalCompactWingSwipeOffset provides wingSwipeOffset,
                            LocalAnnouncementMarquee provides marquee(activeDisplayType, banner),
                            LocalIslandTextWidthAnimating provides (animatedTargetWings != targetWings || pillProgress != 1f),
                        ) {
                            Crossfade(
                                targetState = activeDisplayType to when (activeDisplayType) {
                                    IslandType.NOTIFICATION_ACTIVITY -> displayPrimaryActivity?.key
                                    IslandType.CUSTOM -> displayCustomIsland?.id
                                    else -> null
                                },
                                animationSpec = LarpMotion.fade(200),
                                label = "compact_content_type",
                            ) { (displayType, displayIdentity) ->
                                val resolvedActivity = if (displayType == IslandType.NOTIFICATION_ACTIVITY) {
                                    displayIdentity?.let { key ->
                                        visibleShortTermActivities.firstOrNull { it.key == key }
                                            ?: visibleNotificationActivity?.takeIf { it.key == key }
                                            ?: eligibleActivities.firstOrNull { it.key == key }
                                            ?: displayPrimaryActivity?.takeIf { it.key == key }
                                    } ?: displayPrimaryActivity
                                } else displayPrimaryActivity
                                if (displayType == IslandType.CUSTOM) {
                                    val resolvedCustom = displayIdentity?.let { id ->
                                        visibleCustomIslands.firstOrNull { it.id == id }
                                    } ?: displayCustomIsland
                                    resolvedCustom?.let { custom ->
                                        val scopedCustomAnnouncement = activeCustomAnnouncement?.takeIf {
                                            custom.id == primarySlot?.customIslandId
                                        }
                                        CustomIslandCompactContent(
                                            island = custom,
                                            thickness = cutoutDiameterDp,
                                            isLandscape = isLandscape,
                                            trailingWingFraction = trailingWingFraction,
                                            announcement = scopedCustomAnnouncement,
                                            cutoutSpan = cutoutSpan,
                                            wingPlacement = wingPlacement,
                                            wingGap = wingGap,
                                        )
                                    }
                                } else IslandCompactContent(
                                    model = islandModel(displayType), media = mediaInfo, activity = resolvedActivity,
                                    diameter = cutoutDiameterDp, landscape = isLandscape,
                                    cutoutSpan = cutoutSpan,
                                    wingPlacement = wingPlacement,
                                    wingGap = wingGap,
                                    announcing = displayType == IslandType.MEDIA && isAnnouncing,
                                    trailingWingFraction = trailingWingFraction,
                                    activityAnnouncement = activeActivityAnnouncement?.takeIf {
                                        displayType == IslandType.NOTIFICATION_ACTIVITY && resolvedActivity?.key == it.key
                                    },
                                    customAnnouncement = null,
                                    artworkSwipe = primaryArtworkSwipe,
                                )
                            }
                        }
                    }
                }

            }
        }
    }

    @Composable
    fun rememberAnimatedSideSlots(
        slots: List<IslandSlot>,
        activeSet: Set<IslandSlot>,
        sideLabel: String,
        onPruneSlot: (IslandSlot) -> Unit,
    ): List<AnimatedSecondarySlotState> = slots.map { slot ->
        key(sideLabel, slot) {
            val isSlotActive = slot in activeSet
            val liveExtent = if (isSlotActive) secondaryExtents[slot] else null
            var lastExtent by remember { mutableStateOf(liveExtent ?: secondaryDotSize) }
            if (liveExtent != null) {
                lastExtent = liveExtent
            }
            // The pull already includes its release spring. A second animation here
            // delays every pointer sample and can replay the last sample on release.
            val fullExtent = if (secondaryDetailsPull?.first == slot) liveExtent ?: lastExtent else animateDpAsState(
                targetValue = liveExtent ?: lastExtent,
                animationSpec = LarpMotion.islandResize(bubbleSpeedMult),
                label = "${sideLabel}_slot_extent",
            ).value
            val visibility = rememberIslandVisibility(isSlotActive, "${sideLabel}_bubble")
            val reveal by visibility.animateIslandReveal(0.82f, bubbleSpeedMult, "${sideLabel}_reveal")
            val alpha = motionFraction(reveal, 0f, 0.55f)
            val idleHidden = visibility.isIdleAndHidden()
            LaunchedEffect(idleHidden, isSlotActive) {
                if (idleHidden && !isSlotActive) {
                    onPruneSlot(slot)
                }
            }
            val positiveReveal = if (oneSided) reveal.coerceIn(0f, 1f) else reveal.coerceAtLeast(0f)
            AnimatedSecondarySlotState(
                slot = slot,
                isActive = isSlotActive,
                fullExtent = fullExtent,
                slotExtent = fullExtent * positiveReveal,
                slotGap = bubbleGap * positiveReveal,
                reveal = reveal,
                alpha = alpha,
                isIdleAndHidden = idleHidden,
            )
        }
    }

    val leftAnimatedSlots = rememberAnimatedSideSlots(
        slots = displayLeftSlots,
        activeSet = activeLeftSet,
        sideLabel = "left",
        onPruneSlot = { slot ->
            retainedLeftSlots = retainedLeftSlots.filterNot { it == slot && it !in activeLeftSet }
        },
    )
    val rightAnimatedSlots = rememberAnimatedSideSlots(
        slots = displayRightSlots,
        activeSet = activeRightSet,
        sideLabel = "right",
        onPruneSlot = { slot ->
            retainedRightSlots = retainedRightSlots.filterNot { it == slot && it !in activeRightSet }
        },
    )

    val exitFinished = pillVisibility.isIdleAndHidden() &&
        leftAnimatedSlots.all { it.isIdleAndHidden } &&
        rightAnimatedSlots.all { it.isIdleAndHidden }
    LaunchedEffect(exitFinished) { onExitStateChanged(exitFinished) }

    @Composable
    fun SecondaryDotBubble(
        type: IslandSlot,
        fullWidth: Dp,
        fullHeight: Dp,
        reveal: Float,
        bubbleAlpha: Float,
        slideFromLeading: Boolean,
        isActive: Boolean,
        isMiniPill: Boolean,
        edgeExtension: Dp,
        shoulderLimit: Dp,
    ) {
        if (fullWidth <= 0.5.dp && fullHeight <= 0.5.dp) return

        val liveSlotActivity = resolveIslandSlotActivity(type, visibleNotificationActivity, visibleShortTermActivities, eligibleActivities)
        var lastSlotActivity by remember(type) { mutableStateOf(liveSlotActivity) }
        LaunchedEffect(liveSlotActivity) {
            if (liveSlotActivity != null) lastSlotActivity = liveSlotActivity
        }
        val slotActivity = liveSlotActivity ?: lastSlotActivity
        val liveSlotCustom = if (type.type == IslandType.CUSTOM) {
            visibleCustomIslands.firstOrNull { it.id == type.customIslandId }
        } else null
        var lastSlotCustom by remember(type) { mutableStateOf(liveSlotCustom) }
        LaunchedEffect(liveSlotCustom) {
            if (liveSlotCustom != null) lastSlotCustom = liveSlotCustom
        }
        val slotCustom = liveSlotCustom ?: lastSlotCustom
        val bubbleOutlineColor = when {
            !tintIslandOutline || cutoutMode.attachesToEdge -> Color.White
            type.type == IslandType.CUSTOM -> rememberCustomIslandOutlineAccent(slotCustom)
            type.type == IslandType.NOTIFICATION_ACTIVITY -> rememberActivityAccentColor(slotActivity)
            else -> presentations.getValue(type.type).accent
        }
        val slotActivityStatus = slotActivity?.let { rememberCompactActivityStatus(it) }
        val statusArrivalOffsetState = rememberStatusArrivalOffset(slotActivity, !isExpanded)
        val secondaryHoldScale = if (ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion.current) 1f else 1.22f
        val secondaryPress = rememberIslandPressFeedback(
            identity = type,
            enabled = !preview && isActive && !isExpanded,
            pressedScale = secondaryHoldScale,
            idlePulseScale = { idlePulseScale(type.type) },
            pressDurationMs = holdToExpandDurationMs,
        )
        val bubbleScale = (0.50f + 0.50f * reveal).coerceAtLeast(0.01f)
        val slideDistancePx = with(density) { 12.dp.toPx() }
        val slideOffsetPx = (1f - reveal.coerceIn(0f, 1f)) * slideDistancePx * if (slideFromLeading) 1f else -1f
        val stretchAnim = remember { Animatable(0f) }
        val verticalPull = rememberIslandPull(type, 24.dp)
        val maxDotDragPx = with(density) { 8.dp.toPx() }
        val currentBubbleScale by rememberUpdatedState(bubbleScale)
        LaunchedEffect(isActive, type, secondaryPress.scaleState) {
            if (!isActive) return@LaunchedEffect
            snapshotFlow { secondaryPress.scaleState.value * currentBubbleScale }.collect {
                onSecondaryScaleChanged(type, it)
            }
        }
        LaunchedEffect(isActive, type, stretchAnim, maxDotDragPx) {
            if (!isActive) return@LaunchedEffect
            snapshotFlow { (stretchAnim.value / maxDotDragPx).coerceIn(-1f, 1f) }.collect {
                if (it == 0f) secondarySwipe.remove(type) else secondarySwipe[type] = it
                onSecondaryStretchChanged(type, it)
            }
        }

        val effectiveAlpha = if (hiddenSecondarySlot == type) 0f else bubbleAlpha
        val bubbleCornerRadius = minOf(fullWidth, fullHeight) / 2f
        val bubbleShape = RoundedCornerShape(bubbleCornerRadius)
        val attachedBubbleShape = if (secondaryBubblesAttached) {
            with(density) {
                attachedIslandShape(
                    edge = cutoutInfo.edge,
                    extensionPx = edgeExtension.toPx(),
                    lowerRadiusPx = bubbleCornerRadius.toPx(),
                    upperRadiusPx = (bubbleCornerRadius * 0.65f).toPx(),
                    shoulderLimitPx = shoulderLimit.toPx() * reveal.coerceIn(0f, 1f),
                )
            }
        } else null
        val detailsExtentDp = secondaryItemWidthDp(
            type = type.type,
            thicknessDp = secondaryDotSize.value,
            isMiniPill = true,
            flashlightStatus = flashlightStatus,
            activityStatus = slotActivityStatus,
            smaller = smallerBubbles,
            hasEarbudBatteryLevels = slotActivity?.pairedEarbudBatteryLevels != null,
            musicRightInfoExtentDp = musicRightInfoExtentDp,
            customRightInfoExtentDp = rememberSecondaryCustomRightInfoExtentDp(slotCustom, secondaryDotSize.value),
            statusTextWidthDp = secondaryStatusTextWidth(
                type.type, if (type.type == IslandType.FLASHLIGHT) flashlightStatus else slotActivityStatus, slotActivity,
            ),
        )
        val detailsTravelPx = with(density) {
            (detailsExtentDp.dp - secondaryDotSize).takeIf { it > 0.5.dp }?.toPx() ?: 0f
        }
        val extent = if (isLandscape) fullHeight else fullWidth
        val rendersMiniPill = isMiniPill || (type != announcingSlot && extent > secondaryDotSize + 0.5.dp)

        val banner = secondaryAnnouncements[type].takeIf {
            isActive && type == announcingSlot && extent >= announcementWingExtent + 12.dp
        }
        val bubbleArtworkSwipe = rememberTrackArtworkSwipe(
            mediaInfo,
            !preview && isActive && !isExpanded &&
                shouldUseMusicSwipeOnSecondaryBubble(type.type, isMusicActive, musicSecondaryBubbleSwipeControl),
            referenceWidth = secondaryDotSize,
        )
        val bubbleDragActions = dragActions(
            type = type.type, secondary = true, slot = type,
            isMiniPill = isMiniPill, detailsTravelPx = detailsTravelPx,
            artworkSwipe = bubbleArtworkSwipe,
        )
        val bubbleModel = islandModel(type.type, slot = type, activity = slotActivity, customIsland = slotCustom)
        if (!preview && isActive && !isExpanded) {
            val name = islandAccessibilityName(type.type, slotCustom?.name, slotActivity.takeUnless { deviceLocked })
            RegisterIslandAccessibility(
                owner = type,
                description = name,
                actions = buildList {
                    add(CustomAccessibilityAction("Expand $name") { requestExpand(type.type, type); true })
                    add(CustomAccessibilityAction("Activate $name") { bubbleModel.onActivate(); true })
                    bubbleDragActions.accessibilityActions.forEach { action ->
                        add(CustomAccessibilityAction("${action.label} ($name)", action.action))
                    }
                },
            )
        }
        val gestures = if (preview || isExpanded || !isActive) Modifier else Modifier
                .then(secondaryPress.modifier)
                .islandDragGestures(
                    type,
                    true,
                    stretchAnim,
                    maxDotDragPx,
                    verticalPull,
                    density.density,
                    bubbleDragActions,
                )
                .islandTapGestures(
                    identity = type,
                    enabled = true,
                    tapToExpand = tapToExpand && type.type != IslandType.CUSTOM,
                    holdDurationMs = holdToExpandDurationMs,
                    model = bubbleModel,
                    onExpand = { requestExpand(type.type, type, secondaryPress.renderedScale() * bubbleScale) },
                    onHoldExpand = { requestExpand(type.type, type, secondaryHoldScale * bubbleScale) },
                    onFeedback = { hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress) },
                    onPress = { if (type.type == IslandType.MEDIA) MediaPlaybackState.dismissSongAnnouncement() },
                )
        val horizontalStretchStrength = 0.22f
        fun horizontalStretch() = (stretchAnim.value / maxDotDragPx).coerceIn(-1f, 1f)
        val wingSwipeOffset: ((Boolean) -> Float)? = if (isLandscape) null else {
            val widthPx = with(density) { fullWidth.roundToPx().toFloat() }
            remember(widthPx, maxDotDragPx) {
                { rightEdge -> compactSwipeWingOffset(widthPx, horizontalStretch(), horizontalStretchStrength, rightEdge) }
            }
        }
        fun GraphicsLayerScope.applySwipeStretch(baseScale: Float = 1f, inverse: Boolean = false) {
            applyCompactSwipeStretch(
                horizontal = horizontalStretch(),
                horizontalStrength = horizontalStretchStrength,
                vertical = verticalPull.pixels,
                edge = cutoutInfo.edge.takeIf { attachedBubbleShape != null },
                edgeExtension = edgeExtension,
                pinToEdge = attachedBubbleShape != null,
                baseScale = baseScale,
                inverse = inverse,
                leanPivotX = touchBiasPivot(secondaryPress.touchNormXState.value),
                leanPivotY = touchBiasPivot(secondaryPress.touchNormYState.value),
            )
        }
        Box(
            modifier = Modifier
                .requiredSize(width = fullWidth, height = fullHeight)
                .onGloballyPositioned {
                    val bounds = it.boundsInRoot()
                    val frame = CompactIslandFrame(
                        bounds = bounds,
                        attachedBounds = attachedBounds(bounds, attachedBubbleShape),
                        cornerRadiusDp = bubbleCornerRadius.value,
                        upperCornerRadiusDp = (bubbleCornerRadius.value * 0.65f).takeIf { secondaryBubblesAttached },
                        // A song banner also holds the artwork at the leading edge.
                        isMiniPill = rendersMiniPill || (type.type == IslandType.MEDIA && banner != null),
                        smallerSecondary = smallerBubbles,
                        isSecondary = true,
                    )
                    if (isActive) {
                        secondaryFrames[type] = frame
                        onSecondaryFrameChanged(type, frame)
                    }
                }
                .then(gestures)
                .graphicsLayer {
                    applySwipeStretch(baseScale = secondaryPress.renderedScale() * bubbleScale)
                    translationX = statusArrivalOffsetState.value +
                        (if (isLandscape) 0f else slideOffsetPx) +
                        secondaryPress.leanXState.value.dp.toPx()
                    translationY = (if (isLandscape) slideOffsetPx else 0f) +
                        secondaryPress.leanYState.value.dp.toPx()
                    if (attachedBubbleShape != null) {
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    alpha = effectiveAlpha
                    clip = false
                    shape = bubbleShape
                }
                .then(
                    if (attachedBubbleShape != null) {
                        Modifier.drawAttachedIsland(attachedBubbleShape, CompactIslandBackgroundColor)
                    } else {
                        Modifier
                            .islandOutline(
                                bubbleShape, bubbleCornerRadius, { bubbleAlpha * compactOutlineVisibility.value },
                                enabled = !cutoutMode.attachesToEdge,
                                color = bubbleOutlineColor,
                            )
                            .shadow(4.dp * bubbleAlpha, bubbleShape, clip = false)
                            .clip(bubbleShape)
                            .background(CompactIslandBackgroundColor)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val dragBlur = verticalPullBlurFraction(
                        verticalPx = verticalPull.pixels,
                        maxVerticalPx = verticalPull.maxTravelPx,
                    )
                    renderEffect = compactMotionBlur.motionBlur(maxOf((1f - bubbleAlpha) * 0.7f, dragBlur))
                    applySwipeStretch(inverse = true)
                },
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(
                    LocalCompactWingSwipeOffset provides wingSwipeOffset,
                    LocalAnnouncementMarquee provides marquee(type.type, banner),
                    LocalIslandTextWidthAnimating provides (!isActive || extent != secondaryExtents[type]),
                ) {
                    SecondaryDotContent(
                        type = type.type,
                        bubbleWidth = fullWidth,
                        bubbleHeight = fullHeight,
                        bubbleThickness = secondaryDotSize,
                        isMiniPill = rendersMiniPill,
                        isLandscape = isLandscape,
                        notificationActivity = slotActivity,
                        mediaInfo = mediaInfo,
                        notificationActivityStatus = slotActivityStatus,
                        flashlightStatus = flashlightStatus,
                        customIsland = slotCustom,
                        announcement = banner,
                        announcementTrailingExtent = (announcementWingExtent - secondaryDotSize).coerceAtLeast(0.dp),
                        artworkSwipe = bubbleArtworkSwipe,
                    )
                }
            }
            if (type.type == IslandType.MEDIA) {
                // Draw above full-bleed artwork as well as the nested artwork background.
                SecondaryMusicGlow(
                    mediaInfo, isLandscape,
                    if (attachedBubbleShape == null) Modifier.matchParentSize()
                    else Modifier.matchParentSize().clip(attachedBubbleShape),
                )
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = if (isLandscape) Alignment.Center else Alignment.TopCenter,
    ) {
        val leftTotalOffset = leftAnimatedSlots.fold(0.dp) { acc, item -> acc + item.slotExtent + item.slotGap }

        // One animated wing split positions the shell and its content around the camera.
        val cutoutCenterX = with(density) { cutoutInfo.centerX.toDp() }
        val cutoutCenterY = with(density) { cutoutInfo.centerY.toDp() }
        val pillStartOffset = if (isLandscape) cutoutCenterX - currentWidth / 2
            else (cutoutCenterX - cutoutSpan / 2 - leadingSpan.dp).coerceAtLeast(0.dp)
        val pillTopOffsetDp = if (isLandscape) cutoutCenterY - cutoutSpan / 2 - leadingSpan.dp
            else (cutoutCenterY - currentHeight / 2).coerceAtLeast(0.dp)
        val edgeExtension = when (cutoutInfo.edge) {
            CutoutEdge.TOP -> pillTopOffsetDp
            CutoutEdge.BOTTOM -> maxHeight - pillTopOffsetDp - currentHeight
            CutoutEdge.LEFT -> pillStartOffset
            CutoutEdge.RIGHT -> maxWidth - pillStartOffset - currentWidth
        }.coerceAtLeast(0.dp)
        val mainDepth = if (isLandscape) currentWidth else currentHeight
        val secondaryEdgeExtension = (edgeExtension + (mainDepth - secondaryDotSize) / 2f).coerceAtLeast(0.dp)
        val shoulderLimit = ((bubbleGap - 1.dp) / 2f).coerceAtLeast(0.dp)
        val mainShoulderLimit = if (secondaryBubblesAttached && (leftAnimatedSlots.isNotEmpty() || rightAnimatedSlots.isNotEmpty())) {
            shoulderLimit
        } else Dp.Unspecified
        @Composable
        fun SecondarySlots(items: List<AnimatedSecondarySlotState>, leading: Boolean) {
            val ltr = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Ltr
            items.forEachIndexed { index, item ->
                key(if (leading) "left_render" else "right_render", item.slot) {
                    val gap = if (isLandscape) Modifier.size(secondaryDotSize, item.slotGap) else Modifier.size(item.slotGap, secondaryDotSize)
                    val neighbor = items.getOrNull(if (leading) index + 1 else index - 1)
                    val bridge = if (animateBridges && item.slot != hiddenSecondarySlot &&
                        (neighbor == null || neighbor.slot != hiddenSecondarySlot) && shellAlpha > 0f) {
                        gap.liquidBubbleBridge(isLandscape, item.reveal, minOf(shellAlpha, item.alpha)) {
                            val itemOnLeft = leading == ltr
                            val own = compactSwipeWingOffset(item.fullExtent.toPx(), secondarySwipe[item.slot] ?: 0f,
                                0.22f, itemOnLeft)
                            val other = if (neighbor == null) compactSwipeWingOffset(currentWidth.toPx(),
                                (dragOffsetAnim.value / maxDragOffsetPx).coerceIn(-1f, 1f), 0.18f, !itemOnLeft)
                            else compactSwipeWingOffset(neighbor.fullExtent.toPx(), secondarySwipe[neighbor.slot] ?: 0f,
                                0.22f, !itemOnLeft)
                            if (itemOnLeft) Offset(own, other) else Offset(other, own)
                        }
                    } else gap
                    if (!leading && item.slotGap > 0.dp) Spacer(bridge)
                    Box(
                        modifier = Modifier.size(
                            width = if (isLandscape) secondaryDotSize else item.slotExtent,
                            height = if (isLandscape) item.slotExtent else secondaryDotSize,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        SecondaryDotBubble(
                            type = item.slot,
                            fullWidth = if (isLandscape) secondaryDotSize else item.fullExtent,
                            fullHeight = if (isLandscape) item.fullExtent else secondaryDotSize,
                            reveal = item.reveal,
                            bubbleAlpha = item.alpha,
                            slideFromLeading = leading,
                            isActive = item.isActive,
                            isMiniPill = isSlotMiniPill(item.slot),
                            edgeExtension = secondaryEdgeExtension,
                            shoulderLimit = shoulderLimit,
                        )
                    }
                    if (leading && item.slotGap > 0.dp) Spacer(bridge)
                }
            }
        }

        @Composable
        fun IslandSlotsContent() {
            SecondarySlots(leftAnimatedSlots, leading = true)
            Box(modifier = mainPillModifier.zIndex(1f)) {
                mainPill(edgeExtension, mainShoulderLimit)
            }
            SecondarySlots(rightAnimatedSlots, leading = false)
        }

        val mitosisActivity = if (animateBridges && !cutoutMode.attachesToEdge) {
            computeMitosisActivity(leftAnimatedSlots.map { it.reveal } + rightAnimatedSlots.map { it.reveal })
        } else 0f
        val mitosisBleed = 16.dp

        if (isLandscape) {
            val colTopOffset = pillTopOffsetDp - leftTotalOffset
            val colWidth = maxOf(currentWidth, secondaryDotSize)
            val rightTotalOffset = rightAnimatedSlots.fold(0.dp) { acc, item -> acc + item.slotExtent + item.slotGap }
            val colTotalHeight = leftTotalOffset + currentHeight + rightTotalOffset

            if (mitosisActivity > 0.01f) {
                val pills = with(density) {
                    val cx = colWidth.toPx() / 2f
                    val slideDist = 12.dp.toPx()
                    val secW = secondaryDotSize.toPx()
                    var y = 0f
                    buildList {
                        for (item in leftAnimatedSlots) {
                            val slotH = item.slotExtent.toPx()
                            val scale = (0.50f + 0.50f * item.reveal).coerceAtLeast(0.01f)
                            val slide = (1f - item.reveal.coerceIn(0f, 1f)) * slideDist
                            val w = secW * scale
                            val h = item.fullExtent.toPx() * scale
                            if (hiddenSecondarySlot != item.slot && item.alpha > 0.01f) {
                                add(MitosisPillSpec(cx, y + slotH / 2f + slide, w, h, minOf(w, h) / 2f, item.alpha))
                            }
                            y += slotH + item.slotGap.toPx()
                        }
                        val mainW = currentWidth.toPx()
                        val mainH = currentHeight.toPx()
                        add(MitosisPillSpec(cx, y + mainH / 2f, mainW, mainH, currentCornerRadius.toPx(), shellAlpha))
                        y += mainH
                        for (item in rightAnimatedSlots) {
                            y += item.slotGap.toPx()
                            val slotH = item.slotExtent.toPx()
                            val scale = (0.50f + 0.50f * item.reveal).coerceAtLeast(0.01f)
                            val slide = -(1f - item.reveal.coerceIn(0f, 1f)) * slideDist
                            val w = secW * scale
                            val h = item.fullExtent.toPx() * scale
                            if (hiddenSecondarySlot != item.slot && item.alpha > 0.01f) {
                                add(MitosisPillSpec(cx, y + slotH / 2f + slide, w, h, minOf(w, h) / 2f, item.alpha))
                            }
                            y += slotH
                        }
                    }
                }
                IslandMitosisBackdrop(
                    activity = mitosisActivity,
                    pills = pills,
                    bleedDp = mitosisBleed,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .absoluteOffset(
                            x = cutoutCenterX - maxWidth / 2,
                            y = colTopOffset - mitosisBleed,
                        )
                        .size(width = colWidth + mitosisBleed * 2, height = colTotalHeight + mitosisBleed * 2),
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .absoluteOffset(
                        x = cutoutCenterX - maxWidth / 2,
                        y = colTopOffset,
                    )
                    .wrapContentHeight(Alignment.Top, unbounded = true),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IslandSlotsContent()
            }
        } else {
            val rowStartOffset = pillStartOffset - leftTotalOffset
            val rowHeight = maxOf(currentHeight, secondaryDotSize)
            val rightTotalOffset = rightAnimatedSlots.fold(0.dp) { acc, item -> acc + item.slotExtent + item.slotGap }
            val rowTotalWidth = leftTotalOffset + currentWidth + rightTotalOffset

            if (mitosisActivity > 0.01f) {
                val pills = with(density) {
                    val cy = rowHeight.toPx() / 2f
                    val slideDist = 12.dp.toPx()
                    val secH = secondaryDotSize.toPx()
                    var x = 0f
                    buildList {
                        for (item in leftAnimatedSlots) {
                            val slotW = item.slotExtent.toPx()
                            val scale = (0.50f + 0.50f * item.reveal).coerceAtLeast(0.01f)
                            val slide = (1f - item.reveal.coerceIn(0f, 1f)) * slideDist
                            val w = item.fullExtent.toPx() * scale
                            val h = secH * scale
                            if (hiddenSecondarySlot != item.slot && item.alpha > 0.01f) {
                                add(MitosisPillSpec(x + slotW / 2f + slide, cy, w, h, minOf(w, h) / 2f, item.alpha))
                            }
                            x += slotW + item.slotGap.toPx()
                        }
                        val mainW = currentWidth.toPx()
                        val mainH = currentHeight.toPx()
                        add(MitosisPillSpec(x + mainW / 2f, cy, mainW, mainH, currentCornerRadius.toPx(), shellAlpha))
                        x += mainW
                        for (item in rightAnimatedSlots) {
                            x += item.slotGap.toPx()
                            val slotW = item.slotExtent.toPx()
                            val scale = (0.50f + 0.50f * item.reveal).coerceAtLeast(0.01f)
                            val slide = -(1f - item.reveal.coerceIn(0f, 1f)) * slideDist
                            val w = item.fullExtent.toPx() * scale
                            val h = secH * scale
                            if (hiddenSecondarySlot != item.slot && item.alpha > 0.01f) {
                                add(MitosisPillSpec(x + slotW / 2f + slide, cy, w, h, minOf(w, h) / 2f, item.alpha))
                            }
                            x += slotW
                        }
                    }
                }
                IslandMitosisBackdrop(
                    activity = mitosisActivity,
                    pills = pills,
                    bleedDp = mitosisBleed,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .absoluteOffset(x = rowStartOffset - mitosisBleed, y = pillTopOffsetDp - mitosisBleed)
                        .size(width = rowTotalWidth + mitosisBleed * 2, height = rowHeight + mitosisBleed * 2),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .absoluteOffset(x = rowStartOffset, y = pillTopOffsetDp)
                    .wrapContentWidth(Alignment.Start, unbounded = true),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IslandSlotsContent()
            }
        }
    }
}
