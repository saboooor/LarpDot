package ca.saboor.larpdot.ui.overlay

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.media.AdjacentMediaSession
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.media.UpNextTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandTapAction
import ca.saboor.larpdot.service.ActivityMuteStore
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.BackdropBlurMode
import ca.saboor.larpdot.service.ScreenStateTracker
import ca.saboor.larpdot.service.runTapAction
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.motionBlur
import ca.saboor.larpdot.ui.theme.motionFraction
import ca.saboor.larpdot.ui.theme.CompactIslandBackgroundColor
import ca.saboor.larpdot.ui.theme.resolveExpandedIslandBackgroundColor
import ca.saboor.larpdot.ui.theme.rememberMotionBlur
import kotlinx.coroutines.launch

private const val ISLAND_MORPH_DURATION_MS = 430
private const val BACKGROUND_REVEAL_MS = 180
private const val BACKGROUND_CONCEAL_MS = 90
private val minimizeStretchEasing = CubicBezierEasing(0.32f, 0f, 0.22f, 1f)
private fun islandMinimizeStretch(speedMultiplier: Float = 1f) = keyframes {
    val scale = speedMultiplier.coerceIn(0.5f, 2.0f)
    durationMillis = (580 * scale).toInt().coerceAtLeast(200)
    0f at (55 * scale).toInt().coerceAtLeast(18) using minimizeStretchEasing
    0.10f at (355 * scale).toInt().coerceAtLeast(100) using minimizeStretchEasing
}

// Reach zero with zero velocity while matching the original slope outside the eased range.
private fun easeMorphDistance(distance: Float, range: Float): Float {
    val fraction = (distance / range).coerceAtMost(1f)
    return distance * fraction * (2f - fraction)
}

@Composable
internal fun rememberExpandedIslandColor(
    type: IslandType,
    media: MediaTrackInfo? = null,
    activity: NotificationActivityInfo? = null,
    custom: CustomIsland? = null,
): Color {
    val override = when (type) {
        IslandType.MEDIA -> OverlayPreferences.musicExpandedBackgroundColorFlow.collectAsState().value
        IslandType.NOTIFICATION_ACTIVITY -> OverlayPreferences.activityExpandedBackgroundColorFlow.collectAsState().value
        IslandType.FLASHLIGHT -> OverlayPreferences.flashlightExpandedBackgroundColorFlow.collectAsState().value
        IslandType.CUSTOM -> custom?.backgroundColor ?: OverlayPreferences.IslandBackgroundColorSetting()
    }
    val sourceColor = if (override.mode == OverlayPreferences.IslandBackgroundColorMode.DOMINANT) {
        when (type) {
            IslandType.MEDIA -> media?.takeIf { it.albumArt != null }?.dominantColor
            IslandType.NOTIFICATION_ACTIVITY -> activity?.let { act ->
                val appDominant = if (act.notificationColor == null) {
                    rememberAppDominantColor(act.packageName, act.appIcon)
                } else null
                resolveActivityAppColor(act, appDominant)
            }
            IslandType.FLASHLIGHT -> null
            IslandType.CUSTOM -> custom?.let { island ->
                val sources = customIslandSources(island)
                val appPackage = island.tapAppPackage
                    ?: sources.notification?.packageName
                    ?: sources.activity?.packageName
                    ?: island.associatedAppPackage { ca.saboor.larpdot.service.CustomIslandWidgets.info(it)?.provider?.packageName }
                    ?: sources.appPackage
                rememberAppDominantColor(appPackage)
            }
        }
    } else null
    return resolveExpandedIslandBackgroundColor(override, sourceColor)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun IslandSurfaceOverlay(
    cutoutInfo: CutoutInfo,
    mediaInfo: MediaTrackInfo,
    notificationActivity: NotificationActivityInfo?,
    expandedType: IslandType,
    fromTinyDot: Boolean,
    isExpanded: Boolean,
    sourceFrame: CompactIslandFrame,
    returnFrame: CompactIslandFrame?,
    onCollapse: () -> Unit,
    onFirstFrameDrawn: () -> Unit,
    onExitFinished: () -> Unit,
    compactPressScale: Float,
    compactStretch: Float,
    modifier: Modifier = Modifier,
    onExpandedBoundsChanged: (Rect) -> Unit = {},
    configuredCustomIsland: CustomIsland? = null,
    interactiveProgress: Float? = null,
    onAppLaunch: (IslandLaunchRequest) -> Unit = {},
    onRequestKeyboardFocus: (Boolean) -> Unit = {},
) {
    val customIsland = rememberVisibleCustomWings(configuredCustomIsland)
    val reducedMotion = LocalIslandReducedMotion.current
    val verticalPull = rememberVerticalIslandPull(expandedType)
    val statusArrivalOffsetState = rememberStatusArrivalOffset(notificationActivity, !isExpanded && expandedType == IslandType.NOTIFICATION_ACTIVITY)
    val blurMode = rememberActiveBackdropBlurMode()
    val blurEnabled = blurMode != BackdropBlurMode.OFF
    val backgroundOpacity by OverlayPreferences.expandedBackgroundOpacity.collectAsState()
    val hasTranslucentBackground = backgroundOpacity < 1f
    val useBackdropBlur = blurEnabled && hasTranslucentBackground
    val cutoutMode = islandCutoutMode(cutoutInfo)
    val attachedEdge = cutoutInfo.edge.takeIf { cutoutMode.attachesToEdge }
    val notchUpperCornerRadius by OverlayPreferences.notchUpperCornerRadiusFlow.collectAsState()
    val notchLowerCornerRadius by OverlayPreferences.notchLowerCornerRadiusFlow.collectAsState()
    val morphProgress = remember { Animatable(0f) }
    val contentProgress = remember { Animatable(0f) }
    val transparency = remember { Animatable(0f) }
    val minimizeStretch = remember { Animatable(0f) }
    var collapseFrom by remember { mutableStateOf<Float?>(null) }
    val isInteractive = interactiveProgress != null
    val currentInteractiveProgressState = rememberUpdatedState(interactiveProgress)
    val rawMorphProgress by remember(reducedMotion) {
        derivedStateOf { if (reducedMotion) morphProgress.value else currentInteractiveProgressState.value ?: morphProgress.value }
    }
    val expansion by remember(reducedMotion) {
        derivedStateOf {
            val progress = rawMorphProgress.coerceIn(0f, 1f)
            if (progress <= 0.5f) easeMorphDistance(progress, 0.08f)
            else 1f - easeMorphDistance(1f - progress, 0.08f)
        }
    }
    val contentExpansion by remember(reducedMotion) {
        derivedStateOf { (if (reducedMotion) contentProgress.value else currentInteractiveProgressState.value ?: contentProgress.value).coerceIn(0f, 1f) }
    }
    val stationary = verticalPull.pixels == 0f && statusArrivalOffsetState.value == 0f
    val readyForTransparency = !isInteractive && !morphProgress.isRunning && !contentProgress.isRunning &&
        expansion >= 0.999f && contentExpansion >= 0.999f && stationary
    LaunchedEffect(isExpanded, readyForTransparency, hasTranslucentBackground, reducedMotion) {
        if (!isExpanded) return@LaunchedEffect
        if (!readyForTransparency || !hasTranslucentBackground) {
            transparency.snapTo(0f)
        } else if (reducedMotion) {
            transparency.snapTo(1f)
        } else {
            // Give the settled backdrop bounds a frame to reach the window before revealing it.
            withFrameNanos { }
            transparency.animateTo(1f, LarpMotion.fade(BACKGROUND_REVEAL_MS))
        }
    }

    LaunchedEffect(isInteractive, reducedMotion) {
        if (isInteractive && !reducedMotion) {
            collapseFrom = null
            minimizeStretch.snapTo(0f)
            withFrameNanos { }
            onFirstFrameDrawn()
        }
    }

    LaunchedEffect(interactiveProgress, reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        val pull = interactiveProgress ?: return@LaunchedEffect
        morphProgress.snapTo(pull)
        contentProgress.snapTo(pull.coerceIn(0f, 1f))
    }

    LaunchedEffect(isExpanded, isInteractive, reducedMotion) {
        if (isInteractive) return@LaunchedEffect
        if (reducedMotion) {
            val target = if (isExpanded) 1f else 0f
            if (!isExpanded) transparency.snapTo(0f)
            morphProgress.snapTo(target)
            contentProgress.snapTo(target)
            minimizeStretch.snapTo(0f)
            if (isExpanded) onFirstFrameDrawn() else onExitFinished()
            return@LaunchedEffect
        }
        if (isExpanded) {
            collapseFrom = null
            minimizeStretch.snapTo(0f)
            // Lay out the shared elements before handing the compact surface to the morph.
            withFrameNanos { }
            onFirstFrameDrawn()
        } else {
            collapseFrom = expansion
        }
        val speedMultiplier = OverlayPreferences.animationSpeedFlow.value.durationMultiplier
        val target = if (isExpanded) 1f else 0f
        val currentClamped = morphProgress.value.coerceIn(0f, 1f)
        val remaining = (if (isExpanded) 1f - currentClamped else currentClamped).coerceIn(0.32f, 1f)
        val contentDuration = (ISLAND_MORPH_DURATION_MS * remaining).toInt().coerceAtLeast(180)
        val contentAnimation = launch {
            contentProgress.animateTo(
                targetValue = target,
                animationSpec = LarpMotion.islandVisibility(durationMillis = contentDuration),
            )
        }
        if (!isExpanded && transparency.value > 0f) {
            transparency.animateTo(0f, LarpMotion.fade(BACKGROUND_CONCEAL_MS))
            withFrameNanos { }
        }
        val stretchAnimation = if (!isExpanded && attachedEdge == null && currentClamped > 0.6f) launch {
            minimizeStretch.animateTo(0f, animationSpec = islandMinimizeStretch(speedMultiplier))
        } else null
        val shellSpring = if (isExpanded) {
            LarpMotion.islandSpring(
                dampingRatio = 0.78f,
                stiffness = 210f,
                speedMultiplier = speedMultiplier,
                visibilityThreshold = 0.0005f,
            )
        } else {
            LarpMotion.islandSpring(
                dampingRatio = 0.88f,
                stiffness = 240f,
                speedMultiplier = speedMultiplier,
                visibilityThreshold = 0.0005f,
            )
        }
        morphProgress.animateTo(
            targetValue = target,
            animationSpec = shellSpring,
        )
        contentAnimation.join()
        stretchAnimation?.join()
        if (!isExpanded) onExitFinished()
    }

    val handoff = collapseFrom?.let { start ->
        if (start <= 0f) 1f else motionFraction(start - expansion, 0f, start)
    } ?: 0f
    val compactFrame = returnFrame?.let { sourceFrame.toward(it, handoff) } ?: sourceFrame
    val startBounds = compactFrame.bounds

    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp.dp
    val screenHeightDp = configuration.screenHeightDp.dp
    val density = LocalDensity.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val drawView = LocalView.current
    val drawWindowWidthPx = drawView.width.takeIf { it > 0 }?.toFloat()
        ?: with(density) { screenWidthDp.toPx() }

    val cameraGeometry = islandCameraGeometry(cutoutInfo.radiusPx, density.density)
    val cutoutDiameterDp = cameraGeometry.diameter.dp
    val compactPillThickness = cameraGeometry.thickness.dp
    val tintIslandOutline by OverlayPreferences.tintIslandOutlineFlow.collectAsState()
    val islandOutlineMode by OverlayPreferences.islandOutlineModeFlow.collectAsState()
    val dynamicOutlineStrength by ca.saboor.larpdot.service.IslandBackdropLuminanceTracker.outlineStrength.collectAsState()
    val outlineVisibilityState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = ca.saboor.larpdot.service.resolveIslandOutlineStrength(islandOutlineMode, dynamicOutlineStrength),
        animationSpec = LarpMotion.fade(220),
        label = "expanded_outline_visibility",
    )
    val smallerBubblesMode by OverlayPreferences.smallerBubblesModeFlow.collectAsState()
    val secondaryBubbleThickness = secondaryBubbleThicknessDp(
        compactPillThickness.value,
        compactFrame.smallerSecondary || smallerBubblesMode == OverlayPreferences.SmallerBubblesMode.ALWAYS,
    ).dp
    val cutoutCenterYDp = with(density) { cutoutInfo.centerY.toDp() }
    val flushSide = cutoutInfo.boundingRect?.takeIf { attachedEdge != null }?.let {
        expandedCutoutFlushSide(drawWindowWidthPx, it.left, it.right, with(density) { cutoutInfo.manualOffsetX.dp.toPx() })
    }
    fun compactAttachment(frame: CompactIslandFrame): Float =
        if (frame.isSecondary && frame.attachedBounds == null) 0f else 1f
    val sourceAttachment = compactAttachment(sourceFrame)
    val returnAttachment = returnFrame?.let(::compactAttachment) ?: sourceAttachment
    val attachment = lerp(lerp(sourceAttachment, returnAttachment, handoff), 1f, motionFraction(expansion, 0f, 0.55f))
    val surfaceEdge = attachedEdge.takeIf { attachment > 0f }
    val notchBounds = cutoutInfo.boundingRect.takeIf { cutoutMode.attachesToEdge && !isLandscape }
    val cutoutDepth = notchBounds?.let { with(density) { it.height().toDp() } }
        ?.coerceAtLeast(cutoutDiameterDp) ?: cutoutDiameterDp
    val expandedCutoutSpan = notchBounds?.let { with(density) { it.width().toDp() } }
        ?.coerceAtLeast(cutoutDiameterDp) ?: cutoutDiameterDp
    val portraitPanelTop = expandedTopEdgePanelTop(attachedEdge, cutoutInfo.manualOffsetY).dp
    // Measure the clearance from the same top edge used to place the expanded panel.
    val expandedCutoutClearanceDp = if (isLandscape || attachedEdge == CutoutEdge.BOTTOM) 0.dp else {
        (cutoutCenterYDp + cutoutDepth / 2f - portraitPanelTop).coerceAtLeast(0.dp)
    }

    val musicLeftSide by OverlayPreferences.minimizedMusicLeftSideFlow.collectAsState()
    val musicRightSide by OverlayPreferences.minimizedMusicRightSideFlow.collectAsState()
    val notificationActivityStatus = notificationActivity?.let { rememberCompactActivityStatus(it) }
    val flashlightStatus = rememberCompactFlashlightStatus()
    val announcementActive = compactFrame.announcing
    val presentations = rememberIslandPresentations(
        mediaInfo, notificationActivity, notificationActivityStatus, flashlightStatus,
        compactPillThickness, cutoutDiameterDp, announcementActive,
    )
    val outlineColor = when {
        !tintIslandOutline || attachedEdge != null -> Color.White
        expandedType == IslandType.CUSTOM -> rememberCustomIslandOutlineAccent(customIsland)
        else -> presentations.getValue(expandedType).accent
    }
    val expandedPlayerWidthFraction by OverlayPreferences.expandedPlayerWidthFractionFlow.collectAsState()
    val showExpandedAlbumArt by OverlayPreferences.showExpandedAlbumArtFlow.collectAsState()
    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()
    val timestampPlacement by OverlayPreferences.progressTimestampPlacementFlow.collectAsState()

    val topMarginDp = (cutoutCenterYDp - cutoutInfo.manualOffsetY.dp - compactPillThickness / 2f).coerceAtLeast(0.dp)
    val drawWindowWidthDp = with(density) { drawWindowWidthPx.toDp() }
    val cutoutCenterXDp = with(density) { cutoutInfo.centerX.toDp() }
    val horizontalMarginDp = when {
        isLandscape && flushSide != null -> 0.dp
        isLandscape -> islandSideMargin(cutoutCenterXDp.value, drawWindowWidthDp.value, cutoutDiameterDp.value / 2f).dp
        else -> topMarginDp.coerceAtLeast(MIN_EXPANDED_SIDE_PADDING_DP.dp)
    }
    val portraitMargins = if (flushSide != null) 1 else 2
    val portraitPanelSpace = if (flushSide != null) drawWindowWidthDp else minOf(drawWindowWidthDp, screenWidthDp)
    val cameraCoverStyle by OverlayPreferences.cameraCoverStyleFlow.collectAsState()
    val flashlightBeamStyle by OverlayPreferences.flashlightBeamStyleFlow.collectAsState()
    val flashlightOrientation by OverlayPreferences.flashlightOrientationFlow.collectAsState()
    val horizontalFlashlight = flashlightOrientation == OverlayPreferences.FlashlightOrientation.HORIZONTAL
    val spanActivityIconLeftOfCutout = shouldSpanActivityIconLeftOfCutout(
        isLandscape = isLandscape,
        topInsetDp = expandedCutoutClearanceDp.value,
        cutoutCenterXDp = cutoutCenterXDp.value,
        cutoutDiameterDp = expandedCutoutSpan.value,
    )
    var activityPanel by remember(notificationActivity?.key) { mutableStateOf(ExpandedActivityPanel.NONE) }
    val isDeviceLocked by ScreenStateTracker.isDeviceLocked.collectAsState()
    val revealActivityActions: (() -> Unit)? = if (
        isExpanded && expandedType == IslandType.NOTIFICATION_ACTIVITY &&
        activityPanel != ExpandedActivityPanel.ACTIONS &&
        notificationActivity?.hasExpandableActions(isDeviceLocked) == true
    ) {
        { activityPanel = ExpandedActivityPanel.ACTIONS }
    } else null
    val activityActionsOpen = activityPanel == ExpandedActivityPanel.ACTIONS &&
        notificationActivity?.hasExpandableActions(isDeviceLocked) == true
    val activityMaxWidth = (
        if (isLandscape) drawWindowWidthDp - horizontalMarginDp - 14.dp
        else portraitPanelSpace - 16.dp * portraitMargins
    ).coerceAtLeast(80.dp)
    val actionCardWidth = activitySideActionsWidth(activityMaxWidth)
    val actionCardGap = activitySideActionsGap
    val actionSlot = if (activityActionsOpen) actionCardWidth + actionCardGap else 0.dp
    val activityArtwork = rememberActivityArtwork(
        notification = rememberActivityNotification(notificationActivity),
        includeLargeIcon = notificationActivity?.kind == NotificationActivityKind.LIVE_UPDATE,
    )
    val bodyPanel = if (activityPanel == ExpandedActivityPanel.MUTE) activityPanel else ExpandedActivityPanel.NONE
    val activitySize = if (expandedType == IslandType.NOTIFICATION_ACTIVITY) {
        expandedActivitySize(
            notificationActivity,
            maxWidth = (activityMaxWidth - actionSlot).coerceAtLeast(80.dp),
            maxHeight = (minOf(screenHeightDp, with(density) {
                drawView.height.takeIf { it > 0 }?.toDp() ?: 460.dp
            }) - 24.dp).coerceAtLeast(80.dp),
            topInset = expandedCutoutClearanceDp,
            cutoutDiameterDp = cutoutDiameterDp,
            spanIconLeftOfCutout = spanActivityIconLeftOfCutout && !activityActionsOpen,
            panel = bodyPanel,
            artwork = activityArtwork,
            compactHeader = activityActionsOpen,
        )
    } else null
    val mediaCardWidth = expandedMediaCardWidth(
        widthFraction = expandedPlayerWidthFraction,
        screenWidthDp = portraitPanelSpace,
        horizontalMarginDp = horizontalMarginDp,
        drawWindowWidthDp = drawWindowWidthDp,
        isLandscape = isLandscape,
        portraitHorizontalPadding = horizontalMarginDp * portraitMargins,
    )
    val showSideSessions = expandedType == IslandType.MEDIA &&
        expandedElementVisibility.sessionSwitcher &&
        (mediaInfo.previousSession != null || mediaInfo.nextSession != null)
    val leftSideSession = if (showSideSessions) mediaInfo.previousSession else null
    val rightSideSession = if (showSideSessions) mediaInfo.nextSession else null
    val sessionPeekLayout = computeSessionPeekLayout(
        totalWidthDp = mediaCardWidth.value,
        hasLeftPeek = leftSideSession != null,
        hasRightPeek = rightSideSession != null,
    )
    val mainMediaCardWidth = sessionPeekLayout.mainWidthDp.dp
    val detachedUpNext = if (expandedType == IslandType.MEDIA && expandedElementVisibility.upNext) {
        mediaInfo.upNext
    } else null
    var measuredUpNextHeight by remember { mutableStateOf(UP_NEXT_ISLAND_DEFAULT_HEIGHT_DP) }
    val minimumSidePadding = MIN_EXPANDED_SIDE_PADDING_DP.dp
    val customWidthLimit = (
        if (isLandscape) drawWindowWidthDp - horizontalMarginDp - minimumSidePadding
        else portraitPanelSpace - minimumSidePadding * portraitMargins
    ).coerceAtLeast(1.dp)
    val customWidths = customIsland?.takeIf { expandedType == IslandType.CUSTOM }?.let { island ->
        rememberCustomExpandedWidths(island, customWidthLimit, cutoutDiameterDp)
    }
    val cardWidth = when (expandedType) {
        IslandType.CUSTOM -> customWidths?.card ?: minOf(316.dp, customWidthLimit)
        IslandType.FLASHLIGHT -> if (horizontalFlashlight) {
            if (isLandscape) minOf(drawWindowWidthDp - horizontalMarginDp - 14.dp, 420.dp)
            else portraitPanelSpace - horizontalMarginDp * portraitMargins
        } else minOf(screenWidthDp - 96.dp, 220.dp)
        IslandType.NOTIFICATION_ACTIVITY -> activitySize?.width ?: 220.dp
        IslandType.MEDIA -> mainMediaCardWidth
    }
    var measuredMediaHeight by remember { mutableStateOf<Dp?>(null) }
    val additionalTopSpace = if (isLandscape || attachedEdge == CutoutEdge.BOTTOM) 0.dp else {
        (portraitPanelTop - 14.dp).coerceAtLeast(0.dp)
    }
    val maxMediaHeight = expandedMediaCardMaxHeight(screenHeightDp - additionalTopSpace, isLandscape)
    var measuredCustomHeight by remember(customIsland?.id) { mutableStateOf<Dp?>(null) }
    val maxCustomHeight = (minOf(screenHeightDp, with(density) { drawView.height.toDp() }
        .takeIf { it > 0.dp } ?: 460.dp) - 28.dp - additionalTopSpace).coerceAtLeast(1.dp)
    val cardHeight = when (expandedType) {
        IslandType.CUSTOM -> measuredCustomHeight ?: with(density) { sourceFrame.bounds.height.toDp() }
        IslandType.FLASHLIGHT -> if (horizontalFlashlight) {
            val contentHeight = if (flashlightBeamStyle == OverlayPreferences.FlashlightBeamStyle.SLIDER) 56.dp else 88.dp
            (if (expandedCutoutClearanceDp > 0.dp) expandedCutoutClearanceDp else 8.dp) + contentHeight
        } else if (isLandscape) minOf(screenHeightDp - 36.dp, 290.dp) else 290.dp
        IslandType.NOTIFICATION_ACTIVITY -> activitySize?.height ?: 120.dp
        IslandType.MEDIA -> measuredMediaHeight ?: with(density) { sourceFrame.bounds.height.toDp() }
    }

    val cornerRadius by OverlayPreferences.islandCornerRadius.collectAsState()
    val squircleEnabled by OverlayPreferences.islandSquircleEnabled.collectAsState()

    val showMinimizedVisualizer = musicLeftSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ||
        musicRightSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
    val visualizerMotion = if (!reducedMotion && expandedType == IslandType.MEDIA && expandedElementVisibility.visualizer &&
        (if (fromTinyDot) compactFrame.isMiniPill else showMinimizedVisualizer)
    ) {
        rememberIslandElementMotion { expansion }
    } else null
    val customWingLinks = if (!reducedMotion && expandedType == IslandType.CUSTOM) {
        resolveCustomWingMorphLinks(customIsland, fromSecondaryBubble = fromTinyDot)
    } else CustomWingMorphLinks()
    val hasActivityMotion = !reducedMotion && (expandedType == IslandType.FLASHLIGHT || expandedType == IslandType.NOTIFICATION_ACTIVITY)
    val iconMotion = if (hasActivityMotion || customWingLinks.leftCompactTarget != null) {
        rememberIslandElementMotion { expansion }
    } else null
    val progressMotion = if (hasActivityMotion || customWingLinks.rightCompactTarget != null) {
        rememberIslandElementMotion { expansion }
    } else null
    val elementMotions = remember(progressMotion, iconMotion, visualizerMotion) {
        listOfNotNull(progressMotion, iconMotion, visualizerMotion)
    }
    val compactElementAnchors = remember(elementMotions) { elementMotions.map { it.compact } }
    val expandedElementAnchors = remember(elementMotions) { elementMotions.map { it.expanded } }
    val startWidth = with(density) { startBounds.width.toDp() }
    val startHeight = with(density) { startBounds.height.toDp() }
    val startOffsetX = with(density) { (startBounds.center.x - drawWindowWidthPx / 2f).toDp() }
    val startOffsetY = with(density) { startBounds.top.toDp() }
    val startCorner = compactFrame.cornerRadiusDp?.dp ?: minOf(startWidth, startHeight) / 2f

    val artwork = mediaInfo.albumArt?.takeIf { expandedType == IslandType.MEDIA && showExpandedAlbumArt }
    val artworkMotion = remember(fromTinyDot, artwork != null, reducedMotion) {
        if (artwork != null && !reducedMotion) IslandArtworkMotion { expansion } else null
    }
    val animationSpeed by OverlayPreferences.animationSpeedFlow.collectAsState()
    val expandedResizeSpec = LarpMotion.islandResize<Dp>(animationSpeed.durationMultiplier)
    val expandedWidth by animateDpAsState(cardWidth, expandedResizeSpec, label = "expanded_width")
    val animatedMediaCenterShift by animateDpAsState(
        targetValue = if (expandedType == IslandType.MEDIA) sessionPeekLayout.mainCenterShiftDp.dp else 0.dp,
        animationSpec = expandedResizeSpec,
        label = "media_session_shift",
    )
    val awaitingHeightMeasurement = (expandedType == IslandType.MEDIA && measuredMediaHeight == null) ||
        (expandedType == IslandType.CUSTOM && measuredCustomHeight == null)
    val expandedHeight = if (awaitingHeightMeasurement) {
        cardHeight
    } else {
        animateDpAsState(cardHeight, expandedResizeSpec, label = "expanded_height").value
    }
    val currentWidth = androidx.compose.ui.unit.lerp(startWidth, expandedWidth, expansion)
    val currentHeight = androidx.compose.ui.unit.lerp(startHeight, expandedHeight, expansion)
    // Expand inward from the camera's edge, keeping the panel clear of the hole punch.
    val placementHeight = if (attachedEdge != null) {
        with(density) { drawView.height.takeIf { it > 0 }?.toDp() } ?: screenHeightDp
    } else screenHeightDp
    val placementRadius = if (attachedEdge == CutoutEdge.BOTTOM) cutoutDepth / 2f else cutoutDiameterDp / 2f
    val animatedActionSlot by animateDpAsState(actionSlot, expandedResizeSpec, label = "activity_action_slot")
    val placementClusterWidth = if (expandedType == IslandType.MEDIA) mediaCardWidth else expandedWidth + animatedActionSlot
    val panelPlacement = islandPanelPlacement(
        drawWindowWidthDp.value, placementHeight.value, cutoutCenterXDp.value,
        cutoutCenterYDp.value, placementRadius.value, placementClusterWidth.value, expandedHeight.value, isLandscape, attachedEdge, flushSide,
        manualOffsetY = cutoutInfo.manualOffsetY,
    )
    val verticalAttachment = attachedEdge == CutoutEdge.LEFT || attachedEdge == CutoutEdge.RIGHT
    val expandedSpan = if (verticalAttachment) expandedHeight else expandedWidth
    val expandedDepth = if (verticalAttachment) expandedWidth else expandedHeight
    val expandedRadius = if (attachedEdge != null) notchLowerCornerRadius else {
        expandedIslandCornerRadius(
            preferredRadius = cornerRadius,
            displayRadius = with(density) { cutoutInfo.displayCornerRadiusPx.toDp().value },
        )
    }
    val expandedCornerRadiusDp =
        expandedRadius.coerceAtMost(islandBodyCornerLimit(expandedSpan.value, expandedDepth.value, attachedEdge != null)).dp
    val expandedOffsetX = panelPlacement.offsetX.dp + animatedMediaCenterShift - animatedActionSlot / 2
    val expandedOffsetY = panelPlacement.top.dp
    val elementPath = with(density) {
        IslandElementPath(
            compactShellCenter = startBounds.center,
            expandedShellCenter = Offset(
                drawWindowWidthPx / 2f + expandedOffsetX.toPx(),
                (panelPlacement.top.dp + expandedHeight / 2f).toPx(),
            ),
            cameraCenter = Offset(cutoutInfo.centerX, cutoutInfo.centerY),
            cameraRadius = cutoutDiameterDp.toPx() / 2f,
            cameraClearance = cutoutDiameterDp.toPx() / 2f + 2.dp.toPx(),
            isLandscape = isLandscape,
            fromSecondaryBubble = fromTinyDot,
        )
    }
    val currentOffsetX = androidx.compose.ui.unit.lerp(startOffsetX, expandedOffsetX, expansion)
    val currentLeft = (drawWindowWidthDp - currentWidth) / 2f + currentOffsetX
    val currentOffsetY = androidx.compose.ui.unit.lerp(startOffsetY, expandedOffsetY, expansion)
    val topAttached = surfaceEdge == CutoutEdge.TOP
    val cameraCoverInContent = expandedType == IslandType.MEDIA || expandedType == IslandType.CUSTOM
    val anchorExpandedContent = attachedEdge == CutoutEdge.TOP && cameraCoverInContent
    val currentCornerRadius = androidx.compose.ui.unit.lerp(startCorner, expandedCornerRadiusDp, expansion)
    val useRoundedCorners = !squircleEnabled || blurEnabled
    val blurRadius by OverlayPreferences.backdropBlurRadius.collectAsState()
    val edgeGap = when (attachedEdge) {
        CutoutEdge.TOP -> currentOffsetY
        CutoutEdge.BOTTOM -> placementHeight - currentOffsetY - currentHeight
        CutoutEdge.LEFT -> currentLeft
        CutoutEdge.RIGHT -> drawWindowWidthDp - currentLeft - currentWidth
        null -> 0.dp
    }.coerceAtLeast(0.dp)
    val containerShape = if (surfaceEdge != null) {
        val upperRadius = lerp(compactFrame.upperCornerRadiusDp ?: 0f, notchUpperCornerRadius, expansion).dp
        val outerSpan = if (verticalAttachment) placementHeight else drawWindowWidthDp
        val bodyStart = if (verticalAttachment) currentOffsetY else currentLeft
        val bodySpan = if (verticalAttachment) currentHeight else currentWidth
        val compactShoulders = compactFrame.attachedShoulderWidths(surfaceEdge)
        with(density) {
            // Return to the exact shoulder widths of the compact shell, including space reserved for bubbles.
            val availableStart = (bodyStart - 2.dp).toPx().coerceAtLeast(0f)
            val availableEnd = (outerSpan - bodyStart - bodySpan - 2.dp).toPx().coerceAtLeast(0f)
            attachedIslandShape(
                edge = surfaceEdge,
                extensionPx = edgeGap.toPx(),
                lowerRadiusPx = currentCornerRadius.toPx(),
                upperRadiusPx = upperRadius.toPx(),
                shoulderLimitPx = lerp(compactShoulders?.first ?: availableStart, availableStart, expansion),
                endShoulderLimitPx = lerp(compactShoulders?.second ?: availableEnd, availableEnd, expansion),
                attachment = attachment,
            )
        }
    } else if (useRoundedCorners || attachedEdge != null) {
        RoundedCornerShape(currentCornerRadius)
    } else squircleShape(
        radiusPx = with(density) { currentCornerRadius.toPx() },
        curvatureFactor = 0.5522848f + 0.2477152f * expansion,
    )

    // The morph still masks the transition layers. At rest only the shell decorations need its shape.
    val clipToMorphShape = !isExpanded || expansion < 0.999f || contentExpansion < 0.999f
    val expandedBackgroundShape = if (clipToMorphShape) RectangleShape else containerShape

    val compactAlpha = 1f - motionFraction(contentExpansion, 0.04f, 0.54f)
    val expandedAlpha = motionFraction(contentExpansion, 0.23f, 0.85f)
    val expandedContentScale = 0.96f + (0.04f * contentExpansion)
    val expandedContentOffsetY = 10.dp * (1f - contentExpansion)
    val contentBlur = rememberMotionBlur()

    val surfacePress = rememberIslandPressFeedback(expandedType, isExpanded)

    val expandedColor = rememberExpandedIslandColor(expandedType, mediaInfo, notificationActivity, customIsland)
    val backgroundReveal = motionFraction(expansion, 0.08f, 0.94f)
    val backgroundColor = lerp(CompactIslandBackgroundColor, expandedColor, backgroundReveal)
    val glassReveal = if (!stationary || isInteractive || (isExpanded && !readyForTransparency)) 0f else transparency.value
    val showBackdrop = useBackdropBlur && stationary && (glassReveal > 0f || (isExpanded && readyForTransparency))
    val backgroundAlpha = islandBackgroundAlpha(backgroundOpacity, glassReveal)
    val backdropRadiusPx = with(density) { blurRadius.dp.toPx() }

    val currentElevation = androidx.compose.ui.unit.lerp(4.dp, 12.dp, expansion)

    val targetBoundsWidth = if (expandedType == IslandType.MEDIA) mediaCardWidth else cardWidth + actionSlot
    var measuredActionHeight by remember(notificationActivity?.key) { mutableStateOf(0.dp) }
    val targetBoundsHeight = maxOf(cardHeight, if (activityActionsOpen) measuredActionHeight + 8.dp else 0.dp)
    val targetExpandedBounds = remember(
        drawWindowWidthPx, placementHeight, cutoutCenterXDp, cutoutCenterYDp,
        placementRadius, targetBoundsWidth, cardHeight, targetBoundsHeight, isLandscape, density, attachedEdge, flushSide,
        cutoutInfo.manualOffsetY,
    ) {
        val placement = islandPanelPlacement(
            drawWindowWidthDp.value, placementHeight.value, cutoutCenterXDp.value,
            cutoutCenterYDp.value, placementRadius.value, targetBoundsWidth.value, cardHeight.value, isLandscape, attachedEdge, flushSide,
            manualOffsetY = cutoutInfo.manualOffsetY,
        )
        with(density) {
            val wPx = targetBoundsWidth.toPx()
            val hPx = targetBoundsHeight.toPx()
            val left = (drawWindowWidthPx - wPx) / 2f + placement.offsetX.dp.toPx()
            val top = placement.top.dp.toPx()
            Rect(left, top, left + wPx, top + hPx)
        }
    }
    val touchableExpandedBounds = remember(
        targetExpandedBounds,
        detachedUpNext != null,
        measuredUpNextHeight,
        attachedEdge,
        density,
    ) {
        if (detachedUpNext == null) {
            targetExpandedBounds
        } else {
            val extraPx = with(density) { (UP_NEXT_ISLAND_GAP_DP + measuredUpNextHeight).toPx() }
            if (attachedEdge == CutoutEdge.BOTTOM) {
                targetExpandedBounds.copy(top = (targetExpandedBounds.top - extraPx).coerceAtLeast(0f))
            } else {
                targetExpandedBounds.copy(bottom = targetExpandedBounds.bottom + extraPx)
            }
        }
    }
    LaunchedEffect(isExpanded, touchableExpandedBounds) {
        if (isExpanded) onExpandedBoundsChanged(touchableExpandedBounds)
    }

    val allowVerticalSwipeCollapse = isExpanded && !(expandedType == IslandType.FLASHLIGHT && !horizontalFlashlight)
    val context = LocalContext.current
    val controlActions = LocalIslandControlFeedback.current
    val openActivityMuteOptions: (() -> Unit)? = if (isExpanded && notificationActivity?.isSystemActivity == false) {
        { activityPanel = ExpandedActivityPanel.MUTE }
    } else null
    if (isExpanded) {
        val accessibilityActions = buildList {
            add(CustomAccessibilityAction("Collapse island") { onCollapse(); true })
            if (revealActivityActions != null) {
                add(CustomAccessibilityAction("Show actions") { revealActivityActions(); true })
            }
            if (openActivityMuteOptions != null && activityPanel != ExpandedActivityPanel.MUTE) {
                add(CustomAccessibilityAction("Mute options") { openActivityMuteOptions(); true })
            }
            if (activityPanel == ExpandedActivityPanel.MUTE && notificationActivity != null) {
                add(CustomAccessibilityAction("Snooze 1h") {
                    ActivityMuteStore.snoozeActivity(notificationActivity.key)
                    onCollapse()
                    true
                })
                val channel = notificationActivity.channelId
                if (!channel.isNullOrBlank()) {
                    add(CustomAccessibilityAction("Mute channel") {
                        ActivityMuteStore.muteChannel(context, notificationActivity.packageName, channel)
                        onCollapse()
                        true
                    })
                }
                add(CustomAccessibilityAction("Cancel mute options") {
                    activityPanel = ExpandedActivityPanel.NONE
                    true
                })
            }
            if (activityActionsOpen) {
                add(CustomAccessibilityAction("Hide actions") {
                    activityPanel = ExpandedActivityPanel.NONE
                    true
                })
                notificationActivity.actions.distinctBy { it.title }.take(4).forEach { action ->
                    add(CustomAccessibilityAction(action.title) {
                        controlActions.performNotificationAction(action)
                        true
                    })
                }
            }
            if (controlActions != null && expandedType == IslandType.FLASHLIGHT) {
                add(CustomAccessibilityAction("Toggle flashlight") { controlActions.toggleFlashlight(); true })
                val maxStrength = FlashlightController.maxStrength.value
                if (maxStrength > 1) {
                    listOf(-1, 1).forEach { change ->
                        add(CustomAccessibilityAction(if (change < 0) "Decrease brightness" else "Increase brightness") {
                            val current = FlashlightController.torchStrength.value
                            val target = (current + change).coerceIn(1, FlashlightController.maxStrength.value)
                            if (target == current) false
                            else {
                                FlashlightController.flushStrength(target)
                                true
                            }
                        })
                    }
                }
            }
            if (controlActions != null && expandedType == IslandType.MEDIA) {
                add(CustomAccessibilityAction(if (mediaInfo.isPlaying) "Pause" else "Play") {
                    controlActions.togglePlayback()
                    true
                })
                add(CustomAccessibilityAction("Next track") { MediaPlaybackState.skipNext(); true })
                add(CustomAccessibilityAction("Previous track") { MediaPlaybackState.skipPrevious(); true })
            }
        }
        RegisterIslandAccessibility(
            owner = ExpandedIslandAccessibilityOwner,
            description = "Expanded ${islandAccessibilityName(expandedType, customIsland?.name)}",
            actions = accessibilityActions,
        )
    }
    val expandedTapIsland = customIsland?.takeIf {
        isExpanded && expandedType == IslandType.CUSTOM &&
            it.tapAction != CustomIslandTapAction.EXPAND && it.tapAction != CustomIslandTapAction.NONE &&
            (!it.isSwipeDownOnly || it.tapAction == CustomIslandTapAction.OPEN_APP)
    }
    fun launchFromExpanded(
        accent: Color,
        iconBitmap: android.graphics.Bitmap? = null,
        packageName: String? = null,
    ) {
        onAppLaunch(
            IslandLaunchRequest(
                sourceBounds = targetExpandedBounds,
                startCornerRadiusPx = with(density) { expandedCornerRadiusDp.toPx() },
                accentColor = accent,
                iconBitmap = iconBitmap,
                packageName = packageName,
                fromExpanded = true,
                attachedEdge = attachedEdge,
                startUpperCornerRadiusPx = with(density) { notchUpperCornerRadius.dp.toPx() },
            ),
        )
    }

    val hapticFeedback = LocalHapticFeedback.current
    var cachedLeftSession by remember { mutableStateOf<AdjacentMediaSession?>(null) }
    var cachedRightSession by remember { mutableStateOf<AdjacentMediaSession?>(null) }
    var cachedUpNext by remember { mutableStateOf<UpNextTrackInfo?>(null) }
    if (leftSideSession != null) cachedLeftSession = leftSideSession
    if (rightSideSession != null) cachedRightSession = rightSideSession
    if (detachedUpNext != null) cachedUpNext = detachedUpNext
    val peekPresenceSpec = LarpMotion.islandResize<Float>(animationSpeed.durationMultiplier)
    val leftPeekPresence by animateFloatAsState(
        targetValue = if (leftSideSession != null && sessionPeekLayout.hasLeftPeek) 1f else 0f,
        animationSpec = peekPresenceSpec,
        label = "left_peek_presence",
    )
    val rightPeekPresence by animateFloatAsState(
        targetValue = if (rightSideSession != null && sessionPeekLayout.hasRightPeek) 1f else 0f,
        animationSpec = peekPresenceSpec,
        label = "right_peek_presence",
    )
    val upNextPresence by animateFloatAsState(
        targetValue = if (detachedUpNext != null) 1f else 0f,
        animationSpec = peekPresenceSpec,
        label = "up_next_presence",
    )
    val morphPeekReveal = motionFraction(expansion, 0.35f, 0.96f)
    val leftPeekAlpha = (leftPeekPresence * morphPeekReveal).coerceIn(0f, 1f)
    val rightPeekAlpha = (rightPeekPresence * morphPeekReveal).coerceIn(0f, 1f)
    val upNextAlpha = (upNextPresence * morphPeekReveal).coerceIn(0f, 1f)
    val upNextReadyForTransparency = upNextAlpha >= 0.999f && (glassReveal > 0f || (isExpanded && readyForTransparency))
    val upNextGlassReveal by animateFloatAsState(
        targetValue = if (upNextReadyForTransparency) 1f else 0f,
        animationSpec = if (reducedMotion || !upNextReadyForTransparency) snap() else LarpMotion.fade(BACKGROUND_REVEAL_MS),
        label = "up_next_backdrop",
    )
    val peekCornerRadius = minOf(currentCornerRadius, SESSION_PEEK_WIDTH_DP / 2f)
    val upNextCornerRadius = minOf(currentCornerRadius, 22.dp)
    val peekHeight = computeSessionPeekHeightDp(currentHeight.value, currentCornerRadius.value).dp
    val peekOffsetY = currentOffsetY + (currentHeight - peekHeight) / 2f
    val peekShape = if (useRoundedCorners || attachedEdge != null) {
        RoundedCornerShape(peekCornerRadius)
    } else squircleShape(
        radiusPx = with(density) { peekCornerRadius.toPx() },
        curvatureFactor = 0.5522848f + 0.2477152f * expansion,
    )
    val upNextShape = if (useRoundedCorners || attachedEdge != null) {
        RoundedCornerShape(upNextCornerRadius)
    } else squircleShape(
        radiusPx = with(density) { upNextCornerRadius.toPx() },
        curvatureFactor = 0.5522848f + 0.2477152f * expansion,
    )
    val mediaSessionTransitionSpec: AnimatedContentTransitionScope<MediaTrackInfo>.() -> ContentTransform = {
        val dir = when {
            targetState.sessionSwitchDirection > 0 -> 1
            targetState.sessionSwitchDirection < 0 -> -1
            targetState.activeSessionIndex > initialState.activeSessionIndex -> 1
            targetState.activeSessionIndex < initialState.activeSessionIndex -> -1
            else -> 1
        }
        val slideSpec = LarpMotion.islandResize<IntOffset>(animationSpeed.durationMultiplier)
        (slideInHorizontally(animationSpec = slideSpec) { fullWidth -> dir * fullWidth } +
            fadeIn(LarpMotion.fade(180)))
            .togetherWith(
                slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> -dir * fullWidth } +
                    fadeOut(LarpMotion.fade(160)),
            ) using SizeTransform(clip = false)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = if (flushSide == null) Alignment.TopCenter else AbsoluteAlignment.TopLeft,
    ) {
        @Composable
        fun renderSessionPeek(
            isLeft: Boolean,
            peekAlpha: Float,
            session: ca.saboor.larpdot.media.AdjacentMediaSession?,
        ) {
            if (expandedType != IslandType.MEDIA || peekAlpha <= 0.01f || session == null) return
            val xOffset = if (isLeft) {
                if (flushSide == null) {
                    currentOffsetX - currentWidth / 2f - SESSION_PEEK_GAP_DP - SESSION_PEEK_WIDTH_DP / 2f
                } else {
                    currentLeft - SESSION_PEEK_GAP_DP - SESSION_PEEK_WIDTH_DP
                }
            } else {
                if (flushSide == null) {
                    currentOffsetX + currentWidth / 2f + SESSION_PEEK_GAP_DP + SESSION_PEEK_WIDTH_DP / 2f
                } else {
                    currentLeft + currentWidth + SESSION_PEEK_GAP_DP
                }
            }
            val slideSign = if (isLeft) 1f else -1f
            AdjacentSessionPeekIsland(
                session = session,
                shape = peekShape,
                backgroundColor = backgroundColor,
                backgroundAlpha = backgroundAlpha,
                onClick = {
                    hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                    MediaPlaybackState.switchToSession(session.sessionIndex)
                },
                modifier = Modifier
                    .absoluteOffset(x = xOffset, y = peekOffsetY)
                    .size(width = SESSION_PEEK_WIDTH_DP, height = peekHeight)
                    .graphicsLayer {
                        val slidePx = with(density) { SESSION_PEEK_SLOT_DP.toPx() } * (1f - peekAlpha)
                        translationX = slideSign * slidePx
                        alpha = peekAlpha
                        val s = 0.92f + 0.08f * peekAlpha
                        scaleX = s
                        scaleY = s
                    }
                    .then(
                        if (attachedEdge == null) {
                            Modifier
                                .islandOutline(
                                    peekShape, peekCornerRadius, { outlineVisibilityState.value },
                                    enabled = true,
                                    color = outlineColor,
                                )
                                .shadow(currentElevation * peekAlpha, peekShape, clip = false)
                        } else Modifier,
                    ),
            )
        }
        renderSessionPeek(isLeft = true, peekAlpha = leftPeekAlpha, session = leftSideSession ?: cachedLeftSession)
        renderSessionPeek(isLeft = false, peekAlpha = rightPeekAlpha, session = rightSideSession ?: cachedRightSession)
        if (activityActionsOpen && expandedAlpha > 0.01f) {
            val panelX = if (flushSide == null) {
                currentOffsetX + currentWidth / 2 + actionCardGap + actionCardWidth / 2
            } else currentLeft + currentWidth + actionCardGap
            ExpandedActivitySideActions(
                activity = notificationActivity,
                backgroundColor = backgroundColor.copy(alpha = backgroundAlpha),
                showReply = !isDeviceLocked,
                onRequestKeyboardFocus = onRequestKeyboardFocus,
                onAction = { controlActions.performNotificationAction(it) },
                modifier = Modifier
                    .absoluteOffset(x = panelX, y = currentOffsetY + 8.dp)
                    .width(actionCardWidth)
                    .heightIn(max = minOf(304.dp, (placementHeight - currentOffsetY - 12.dp).coerceAtLeast(44.dp)))
                    .onSizeChanged { measuredActionHeight = with(density) { it.height.toDp() } }
                    .graphicsLayer { alpha = expandedAlpha },
            )
        }
        val renderedUpNext = detachedUpNext ?: cachedUpNext
        if (expandedType == IslandType.MEDIA && upNextAlpha > 0.01f && renderedUpNext != null) {
            val detachedGlassReveal = minOf(glassReveal, upNextGlassReveal)
            val aboveCard = attachedEdge == CutoutEdge.BOTTOM
            val upNextWidth = computeUpNextWidthDp(currentWidth.value, currentCornerRadius.value).dp
            val upNextOffsetX = if (flushSide == null) {
                currentOffsetX
            } else {
                currentLeft + (currentWidth - upNextWidth) / 2f
            }
            val upNextOffsetY = if (aboveCard) {
                currentOffsetY - UP_NEXT_ISLAND_GAP_DP - measuredUpNextHeight
            } else {
                currentOffsetY + currentHeight + UP_NEXT_ISLAND_GAP_DP
            }
            val slideSign = if (aboveCard) 1f else -1f
            ExpandedUpNextIsland(
                upNext = renderedUpNext,
                shape = upNextShape,
                backgroundColor = backgroundColor,
                backgroundAlpha = islandBackgroundAlpha(backgroundOpacity, detachedGlassReveal),
                onClick = {
                    hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                    MediaPlaybackState.playUpNext()
                },
                backdropBlur = if (showBackdrop && upNextReadyForTransparency) {
                    {
                        val upNextBlurCornerRadius = upNextCornerRadius.coerceAtMost(minOf(upNextWidth, measuredUpNextHeight) / 2f)
                        IslandBackdropBlur(
                            region = BackdropBlurRegion.UP_NEXT,
                            mode = blurMode,
                            radiusPx = backdropRadiusPx,
                            corners = backdropBlurCorners(with(density) { upNextBlurCornerRadius.toPx() }, null),
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                } else null,
                modifier = Modifier
                    .absoluteOffset(x = upNextOffsetX, y = upNextOffsetY)
                    .width(upNextWidth)
                    .onSizeChanged { size ->
                        val h = with(density) { size.height.toDp() }
                        if (h > 0.dp && measuredUpNextHeight != h) measuredUpNextHeight = h
                    }
                    .graphicsLayer {
                        val slidePx = with(density) { (UP_NEXT_ISLAND_GAP_DP + 18.dp).toPx() } * (1f - upNextAlpha)
                        translationY = slideSign * slidePx
                        alpha = upNextAlpha
                        val s = 0.94f + 0.06f * upNextAlpha
                        scaleX = s
                        scaleY = s
                    }
                    .then(
                        if (attachedEdge == null) {
                            Modifier
                                .islandOutline(
                                    upNextShape, upNextCornerRadius, { outlineVisibilityState.value },
                                    enabled = true,
                                    color = outlineColor,
                                )
                                .then(
                                    if (useBackdropBlur) Modifier
                                    else Modifier.shadow(currentElevation * upNextAlpha, upNextShape, clip = false),
                                )
                        } else Modifier,
                    ),
            )
        }
        Box(
            modifier = Modifier
                .absoluteOffset(x = if (flushSide == null) currentOffsetX else currentLeft, y = currentOffsetY)
                .size(width = currentWidth, height = currentHeight)
                .then(surfacePress.modifier)
                .activitySideSwipe(
                    identity = notificationActivity?.key,
                    onReveal = revealActivityActions,
                    onHide = if (activityActionsOpen) ({ activityPanel = ExpandedActivityPanel.NONE }) else null,
                )
                .then(if (isExpanded) Modifier.semantics {
                    customActions = listOf(CustomAccessibilityAction("Collapse island") {
                        onCollapse()
                        true
                    })
                } else Modifier)
                .expandedIslandVerticalGestures(
                    identity = expandedType,
                    enabled = allowVerticalSwipeCollapse,
                    onCollapse = onCollapse,
                    onSwipeDown = revealActivityActions,
                    onPull = verticalPull::drag,
                    onRelease = verticalPull::release,
                )
                .graphicsLayer {
                    translationX = statusArrivalOffsetState.value
                    val pressCarry = collapseFrom?.let { start ->
                        if (start <= 0f) 0f else (1f - start) * (expansion / start)
                    } ?: (1f - expansion)
                    val pressScale = maxOf(surfacePress.scaleState.value, 1f + (compactPressScale - 1f) * pressCarry)
                    val stretch = compactStretch * pressCarry
                    val rawProgress = rawMorphProgress
                    val overshoot = (rawProgress - rawProgress.coerceIn(0f, 1f)).coerceIn(-0.035f, 0.14f)
                    val positiveOvershoot = overshoot.coerceAtLeast(0f)
                    val shellScaleX = pressScale * (1f + easeMorphDistance(positiveOvershoot.coerceAtMost(0.035f), 0.01f) * 0.6f)
                    val shellScaleY = pressScale * (1f + easeMorphDistance(positiveOvershoot, 0.02f) * 0.55f)
                    val upwardStretch = minimizeStretch.value
                    val horizontalSqueeze = upwardStretch * 0.5f
                    val swipeScaleX = 1f + kotlin.math.abs(stretch) * if (fromTinyDot) 0.22f else 0.18f
                    scaleX = shellScaleX * swipeScaleX * (1f - horizontalSqueeze)
                    val upwardTravel = startHeight.toPx() * upwardStretch
                    scaleY = (shellScaleY + (upwardTravel + verticalPull.pixels) / size.height.coerceAtLeast(1f)).coerceAtLeast(0.6f)
                    translationY = if (topAttached) 0f else -upwardTravel / 2f
                    val shellLeft = (drawWindowWidthPx - size.width) / 2f + currentOffsetX.toPx()
                    val cameraPivotX = ((cutoutInfo.centerX - shellLeft) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val edgeExtension = edgeGap.toPx() * attachment
                    if (surfaceEdge != null) compositingStrategy = CompositingStrategy.ModulateAlpha
                    transformOrigin = when (surfaceEdge) {
                        CutoutEdge.TOP -> TransformOrigin(cameraPivotX, -edgeExtension / size.height.coerceAtLeast(1f))
                        CutoutEdge.BOTTOM -> TransformOrigin(cameraPivotX, 1f + edgeExtension / size.height.coerceAtLeast(1f))
                        CutoutEdge.LEFT -> TransformOrigin(-edgeExtension / size.width.coerceAtLeast(1f), 0.5f)
                        CutoutEdge.RIGHT -> TransformOrigin(1f + edgeExtension / size.width.coerceAtLeast(1f), 0.5f)
                        null -> when {
                            stretch > 0.01f -> TransformOrigin(0f, 0.5f)
                            stretch < -0.01f -> TransformOrigin(1f, 0.5f)
                            positiveOvershoot > 0f && !isLandscape -> TransformOrigin(cameraPivotX, 0f)
                            positiveOvershoot > 0f -> TransformOrigin(if (cutoutInfo.centerX < drawWindowWidthPx / 2f) 0f else 1f, 0.5f)
                            !isLandscape -> TransformOrigin(cameraPivotX, 0.5f)
                            else -> TransformOrigin.Center
                        }
                    }
                    alpha = when {
                        isExpanded || returnFrame != null -> 1f
                        isInteractive -> (expansion * 4f).coerceIn(0f, 1f)
                        else -> expansion
                    }
                }
                .then(
                    if (attachedEdge == null) {
                        Modifier
                            .islandOutline(
                                containerShape, currentCornerRadius, { outlineVisibilityState.value },
                                enabled = true,
                                color = outlineColor,
                            )
                            .then(
                                if (useBackdropBlur) Modifier
                                else Modifier.shadow(currentElevation, containerShape, clip = false),
                            )
                    } else Modifier,
                ),
        ) {
            if (showBackdrop) {
                val blurCornerRadius = currentCornerRadius.coerceAtMost(minOf(currentWidth, currentHeight) / 2f)
                IslandBackdropBlur(
                    region = BackdropBlurRegion.EXPANDED,
                    mode = blurMode,
                    radiusPx = backdropRadiusPx,
                    corners = backdropBlurCorners(with(density) { blurCornerRadius.toPx() }, surfaceEdge, attachment),
                    modifier = Modifier.matchParentSize(),
                )
            }
            Box(
                Modifier.matchParentSize().then(
                    if (surfaceEdge != null) {
                        Modifier.drawAttachedIsland(containerShape, backgroundColor.copy(alpha = backgroundAlpha))
                    } else Modifier.background(backgroundColor.copy(alpha = backgroundAlpha), containerShape),
                ),
            )
            if (expandedAlpha > 0.01f && expandedType != IslandType.CUSTOM) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(containerShape)
                        .graphicsLayer { alpha = expandedAlpha },
                ) {
                    when (expandedType) {
                        IslandType.MEDIA -> {
                            val albumArtStyle by OverlayPreferences.expandedAlbumArtStyleFlow.collectAsState()
                            val artworkPosition by OverlayPreferences.expandedArtworkPositionFlow.collectAsState()
                            val artworkAbove = artworkPosition == OverlayPreferences.ExpandedArtworkPosition.ABOVE
                            val showDominantGlow by OverlayPreferences.showExpandedDominantColorGlowFlow.collectAsState()
                            val glowSides by OverlayPreferences.expandedGlowSidesFlow.collectAsState()
                            AnimatedContent(
                                targetState = mediaInfo,
                                modifier = Modifier.matchParentSize(),
                                contentKey = { it.activeSessionIndex to (it.playerPackageName ?: "") },
                                transitionSpec = mediaSessionTransitionSpec,
                                label = "media_session_bg_slide",
                            ) { sessionMedia ->
                                ExpandedImageBackground(
                                    bitmap = sessionMedia.albumArt,
                                    style = albumArtStyle,
                                    isVertical = artworkAbove,
                                    backgroundOpacity = backgroundOpacity,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            if (showDominantGlow && (glowSides.left || glowSides.right || glowSides.bottom || glowSides.top)) {
                                val animatedMediaGlow by animateIslandColor(
                                    targetColor = musicArtworkColors(mediaInfo).primary,
                                    label = "surface_media_glow",
                                )
                                ExpandedDominantGlowLayer(
                                    accentColor = animatedMediaGlow,
                                    glowSides = glowSides,
                                    glowAlphaProvider = { 0.25f },
                                    modifier = Modifier.matchParentSize(),
                                )
                            }
                        }
                        IslandType.NOTIFICATION_ACTIVITY -> {
                            val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
                            val activityAccent = notificationActivity?.let { rememberActivityAccentColor(it) }
                            if (activityAccent != null && activitySettings.ambientGlow) {
                                val animatedActivityGlow by animateIslandColor(
                                    targetColor = activityAccent,
                                    label = "surface_activity_glow",
                                )
                                ExpandedActivityAmbientGlow(
                                    accentColor = animatedActivityGlow,
                                    modifier = Modifier.matchParentSize(),
                                )
                            }
                        }
                        IslandType.FLASHLIGHT -> {
                            ExpandedFlashlightAmbientGlow(
                                isHorizontal = horizontalFlashlight,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                        IslandType.CUSTOM -> Unit
                    }
                    CameraCover(
                        style = cameraCoverStyle,
                        centerX = cutoutCenterXDp - currentLeft,
                        centerY = cutoutCenterYDp - currentOffsetY,
                        diameter = cutoutDiameterDp,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
            if (topAttached && expandedAlpha > 0f) {
                // Media, activity, flashlight, and custom art draw their own cover over the body. Continue it over the shoulders.
                CameraCover(
                    style = cameraCoverStyle,
                    centerX = cutoutCenterXDp - currentLeft,
                    centerY = cutoutCenterYDp - currentOffsetY,
                    diameter = cutoutDiameterDp,
                    modifier = Modifier.matchParentSize(),
                    attachedShape = containerShape,
                    alpha = expandedAlpha,
                    shouldersOnly = true,
                )
            }
            Box(
                modifier = Modifier.fillMaxSize().then(
                    if (clipToMorphShape || expandedType != IslandType.CUSTOM) Modifier.clip(containerShape) else Modifier.clipToBounds(),
                ).then(
                    if (expandedTapIsland != null) Modifier.clickable(onClickLabel = expandedTapIsland.tapAction.label) {
                        expandedTapIsland.runTapAction(
                            context = context,
                            expand = {},
                            onAppLaunched = { pkg ->
                                launchFromExpanded(
                                    accent = presentations.getValue(IslandType.CUSTOM).accent,
                                    packageName = pkg,
                                )
                            },
                        )
                    } else Modifier,
                ),
                contentAlignment = Alignment.Center,
            ) {
                val keepCompactElements = elementMotions.isNotEmpty() && (!isExpanded || expansion < 1f)
                val keepExpandedElements = elementMotions.isNotEmpty() && (isExpanded || expansion > 0f)
                if (compactAlpha > 0.01f || (artworkMotion != null && !isExpanded) || keepCompactElements) {
                    Box(
                        modifier = Modifier
                            .requiredSize(startWidth, startHeight)
                            .graphicsLayer {
                                // Keep shared elements recordable even when their host has faded.
                                alpha = if (elementMotions.any { it.isMoving }) compactAlpha.coerceAtLeast(0.01f) else compactAlpha
                                renderEffect = contentBlur.motionBlur(1f - compactAlpha)
                            }
                            .artworkContainer(artworkMotion?.compact)
                            .elementMotionContainer(compactElementAnchors),
                    ) {
                        if (fromTinyDot) {
                            SecondaryDotContent(
                                type = expandedType,
                                bubbleWidth = startWidth,
                                bubbleHeight = startHeight,
                                bubbleThickness = secondaryBubbleThickness,
                                isMiniPill = compactFrame.isMiniPill,
                                isLandscape = isLandscape,
                                notificationActivity = notificationActivity,
                                mediaInfo = mediaInfo,
                                notificationActivityStatus = notificationActivityStatus,
                                flashlightStatus = flashlightStatus,
                                artworkAnchor = artworkMotion?.compact,
                                visualizerAnchor = visualizerMotion?.compact,
                                iconAnchor = iconMotion?.compact,
                                progressAnchor = progressMotion?.compact,
                                customIsland = customIsland,
                            )
                        } else {
                            IslandCompactContent(
                                model = IslandModel(expandedType, {}, presentation = presentations.getValue(expandedType)),
                                media = mediaInfo, activity = notificationActivity,
                                diameter = cutoutDiameterDp, landscape = isLandscape,
                                cutoutSpan = compactFrame.cutoutSpanDp?.dp ?: cutoutDiameterDp,
                                wingPlacement = compactFrame.wingPlacement,
                                wingGap = compactFrame.wingGapDp.dp,
                                announcing = announcementActive, trailingWingFraction = compactFrame.trailingFraction,
                                artworkAnchor = artworkMotion?.compact,
                                visualizerAnchor = visualizerMotion?.compact,
                                iconAnchor = iconMotion?.compact,
                                progressAnchor = progressMotion?.compact,
                                customIsland = customIsland,
                            )
                        }
                    }
                }

                val hasContentDrivenHeight = expandedType == IslandType.MEDIA || expandedType == IslandType.CUSTOM
                if (expandedAlpha > 0.01f || (hasContentDrivenHeight && isExpanded) ||
                    (expandedType == IslandType.CUSTOM && isInteractive) || keepExpandedElements
                ) {
                    val expandedContentSize = if (hasContentDrivenHeight) {
                        Modifier.requiredWidth(expandedWidth)
                            .wrapContentHeight(unbounded = true)
                            .heightIn(max = if (expandedType == IslandType.CUSTOM) maxCustomHeight else maxMediaHeight)
                    } else Modifier.requiredSize(expandedWidth, expandedHeight)
                    val anchorMediaTop = expandedType == IslandType.MEDIA && isExpanded && expansion >= 0.999f
                    val expandedPosition = if (anchorExpandedContent || anchorMediaTop) {
                        Modifier.align(Alignment.TopCenter).wrapContentSize(Alignment.TopCenter, unbounded = true)
                    } else Modifier
                    Box(
                        modifier = expandedPosition.then(expandedContentSize)
                            .graphicsLayer {
                                alpha = if (elementMotions.any { it.isMoving }) expandedAlpha.coerceAtLeast(0.01f) else expandedAlpha
                                renderEffect = contentBlur.motionBlur(1f - expandedAlpha)
                                scaleX = expandedContentScale
                                scaleY = expandedContentScale
                                if (anchorExpandedContent) {
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                } else {
                                    translationY = with(density) { expandedContentOffsetY.toPx() }
                                }
                            }
                            .artworkContainer(artworkMotion?.expanded)
                            .elementMotionContainer(expandedElementAnchors),
                    ) {
                        when (expandedType) {
                            IslandType.CUSTOM -> customIsland?.let {
                                val expandedLeftAnchor = when {
                                    customWingLinks.leftCompactTarget == CustomWingSide.LEFT -> iconMotion?.expanded
                                    customWingLinks.rightCompactTarget == CustomWingSide.LEFT -> progressMotion?.expanded
                                    else -> null
                                }
                                val expandedRightAnchor = when {
                                    customWingLinks.rightCompactTarget == CustomWingSide.RIGHT -> progressMotion?.expanded
                                    customWingLinks.leftCompactTarget == CustomWingSide.RIGHT -> iconMotion?.expanded
                                    else -> null
                                }
                                ExpandedCustomIslandContent(
                                    it,
                                    expandedCutoutClearanceDp,
                                    interactive = isExpanded,
                                    modifier = Modifier.onSizeChanged { size ->
                                        measuredCustomHeight = with(density) { size.height.toDp() }
                                    },
                                    cameraCoverStyle = cameraCoverStyle,
                                    cutoutCenterX = cutoutCenterXDp - ((drawWindowWidthDp - expandedWidth) / 2f + expandedOffsetX),
                                    cutoutCenterY = cutoutCenterYDp - panelPlacement.top.dp,
                                    cutoutDiameterDp = cutoutDiameterDp,
                                    leftWingAnchor = expandedLeftAnchor,
                                    rightWingAnchor = expandedRightAnchor,
                                    leftWingWidth = customWidths?.leftWing ?: Dp.Unspecified,
                                    rightWingWidth = customWidths?.rightWing ?: Dp.Unspecified,
                                    contentBelowWings = customWidths?.contentBelowWings == true,
                                    backgroundShape = expandedBackgroundShape,
                                )
                            }
                            IslandType.NOTIFICATION_ACTIVITY -> {
                                if (notificationActivity != null) {
                                    ExpandedNotificationActivityContent(
                                        activity = notificationActivity,
                                        cardWidth = cardWidth,
                                        onCollapse = onCollapse,
                                        onAppLaunched = { pkg ->
                                            launchFromExpanded(
                                                accent = presentations.getValue(IslandType.NOTIFICATION_ACTIVITY).accent,
                                                iconBitmap = notificationActivity.appIcon,
                                                packageName = pkg,
                                            )
                                        },
                                        topContentInset = expandedCutoutClearanceDp,
                                        spanIconLeftOfCutout = spanActivityIconLeftOfCutout && !activityActionsOpen,
                                        iconAnchor = iconMotion?.expanded,
                                        progressAnchor = progressMotion?.expanded,
                                        backgroundShape = containerShape,
                                        drawAmbientGlow = false,
                                        panel = bodyPanel,
                                        artwork = activityArtwork,
                                        compactHeader = activityActionsOpen,
                                        onRevealActions = revealActivityActions,
                                        actionPull = verticalPull,
                                        onOpenMuteOptions = openActivityMuteOptions,
                                        onCloseMuteOptions = { activityPanel = ExpandedActivityPanel.NONE },
                                    )
                                }
                            }
                            IslandType.FLASHLIGHT -> {
                                ExpandedFlashlightContent(
                                    topContentInset = expandedCutoutClearanceDp,
                                    iconAnchor = iconMotion?.expanded,
                                    progressAnchor = progressMotion?.expanded,
                                    backgroundShape = containerShape,
                                    drawAmbientGlow = false,
                                )
                            }
                            IslandType.MEDIA -> {
                                val mediaCutoutCenterX = cutoutCenterXDp - ((drawWindowWidthDp - expandedWidth) / 2f + expandedOffsetX)
                                val mediaCutoutCenterY = cutoutCenterYDp - panelPlacement.top.dp
                                AnimatedContent(
                                    targetState = mediaInfo,
                                    contentKey = { it.activeSessionIndex to (it.playerPackageName ?: "") },
                                    transitionSpec = mediaSessionTransitionSpec,
                                    label = "media_session_slide",
                                ) { sessionMedia ->
                                    val isCurrentTarget = sessionMedia.activeSessionIndex == mediaInfo.activeSessionIndex &&
                                        sessionMedia.playerPackageName == mediaInfo.playerPackageName
                                    val openMusicFromExpanded: () -> Unit = {
                                        if (openPlayerApp(context, sessionMedia)) {
                                            launchFromExpanded(
                                                accent = presentations.getValue(IslandType.MEDIA).accent,
                                                iconBitmap = sessionMedia.albumArt,
                                                packageName = sessionMedia.playerPackageName ?: sessionMedia.controller?.packageName,
                                            )
                                        }
                                    }
                                    ExpandedIslandContent(
                                        mediaInfo = sessionMedia,
                                        cutoutDiameterDp = cutoutDiameterDp,
                                        isExpanded = isExpanded,
                                        onCollapse = onCollapse,
                                        modifier = Modifier.onSizeChanged { size ->
                                            if (isCurrentTarget) {
                                                measuredMediaHeight = with(density) { size.height.toDp() }
                                            }
                                        },
                                        cardWidth = expandedWidth,
                                        cutoutCenterX = mediaCutoutCenterX,
                                        cutoutCenterY = mediaCutoutCenterY,
                                        topContentInset = expandedCutoutClearanceDp,
                                        artworkAnchor = artworkMotion?.expanded,
                                        visualizerAnchor = visualizerMotion?.expanded,
                                        timestampPlacement = timestampPlacement,
                                        onAlbumArtClick = openMusicFromExpanded,
                                        onTrackInfoClick = openMusicFromExpanded,
                                        backgroundShape = expandedBackgroundShape,
                                        expandedCutoutSpan = expandedCutoutSpan,
                                        drawBackground = false,
                                        drawCameraCover = false,
                                    )
                                }
                            }
                        }

                    }
                }
                if (artworkMotion != null && artwork != null) {
                    val minimizedAlbumArtStyle = rememberMinimizedArtworkStyle()
                    val minimizedShape by OverlayPreferences.minimizedAlbumArtShapeFlow.collectAsState()
                    val minimizedRotation by OverlayPreferences.minimizedAlbumArtRotationFlow.collectAsState()
                    val expandedShape by OverlayPreferences.expandedAlbumArtShapeFlow.collectAsState()
                    val expandedRotation by OverlayPreferences.expandedAlbumArtRotationFlow.collectAsState()
                    val compactUsesShape = minimizedAlbumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED ||
                        (fromTinyDot && !compactFrame.isMiniPill)
                    val compactGlowShape = if (compactUsesShape) {
                        nestedAlbumArtShape(minimizedShape, minimizedRotation)
                    } else null
                    val compactGlowKey = if (compactUsesShape) {
                        AlbumArtGlowShapeKey.of(minimizedShape, minimizedRotation)
                    } else null
                    val expandedGlowShape = nestedAlbumArtShape(expandedShape, expandedRotation)
                    val expandedGlowKey = AlbumArtGlowShapeKey.of(expandedShape, expandedRotation)
                    TravelingArtwork(
                        bitmap = remember(artwork) { artwork.asImageBitmap() },
                        motion = artworkMotion,
                        compactGlow = rememberAlbumArtGlow(mediaInfo, compactGlowShape, compactGlowKey),
                        expandedGlow = rememberAlbumArtGlow(mediaInfo, expandedGlowShape, expandedGlowKey),
                        path = elementPath,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                for (motion in elementMotions) {
                    TravelingIslandElement(motion, elementPath, Modifier.matchParentSize())
                }
            }
        }
    }
}
