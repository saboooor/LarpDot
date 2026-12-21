package ca.saboor.larpdot.ui.overlay

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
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
import ca.saboor.larpdot.service.OverlayPreferences.ExpandedBackgroundStyle
import ca.saboor.larpdot.service.OverlayPreferences.BackdropBlurMode
import ca.saboor.larpdot.service.runTapAction
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.motionBlur
import ca.saboor.larpdot.ui.theme.motionFraction
import ca.saboor.larpdot.ui.theme.CompactIslandBackgroundColor
import ca.saboor.larpdot.ui.theme.resolveExpandedIslandBackgroundColor
import ca.saboor.larpdot.ui.theme.rememberMotionBlur
import ca.saboor.larpdot.ui.theme.islandAnimationDurationMultiplier
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

private const val ISLAND_MORPH_DURATION_MS = 430
private const val BACKGROUND_REVEAL_MS = 180
private const val LITE_BACKGROUND_REVEAL_MS = 340
private const val BACKGROUND_CONCEAL_MS = 90
private const val EXPANDED_CONTENT_START = 0.23f

// Easing makes the last 0.15% of travel subpixel on a phone. Finish the handoff
// here so the compact island can respond to the next gesture.
private const val MORPH_VISIBILITY_THRESHOLD = 0.0015f

// Reach zero with zero velocity while matching the original slope outside the eased range.
private fun easeMorphDistance(distance: Float, range: Float): Float {
    val fraction = (distance / range).coerceAtMost(1f)
    return distance * fraction * (2f - fraction)
}

internal fun Density.expandedCardShape(radius: Dp, rounded: Boolean, expansion: Float = 1f): Shape =
    if (rounded) RoundedCornerShape(radius) else squircleShape(
        radiusPx = radius.toPx(),
        curvatureFactor = 0.5522848f + 0.2477152f * expansion,
    )

@Composable
internal fun BoxScope.ExpandedIslandBackdrop(
    shape: Shape,
    color: Color,
    region: BackdropBlurRegion,
    mode: BackdropBlurMode,
    radiusPx: Float,
    cornerRadius: Dp,
    edge: CutoutEdge? = null,
    attachment: Float = 1f,
) {
    if (mode != BackdropBlurMode.OFF) {
        IslandBackdropBlur(
            region = region,
            mode = mode,
            radiusPx = radiusPx,
            corners = backdropBlurCorners(with(LocalDensity.current) { cornerRadius.toPx() }, edge, attachment),
            modifier = Modifier.matchParentSize(),
        )
    }
    Box(Modifier.matchParentSize().then(
        if (edge != null) Modifier.drawAttachedIsland(shape, color) else Modifier.background(color, shape),
    ))
}

@Composable
internal fun rememberExpandedIslandColor(
    type: IslandType,
    media: MediaTrackInfo? = null,
    activity: NotificationActivityInfo? = null,
    custom: CustomIsland? = null,
): Color {
    val override = when (type) {
        IslandType.MEDIA -> OverlayPreferences.musicExpandedBackgroundFlow.collectAsState().value.baseColor
        IslandType.NOTIFICATION_ACTIVITY -> OverlayPreferences.activityExpandedBackgroundColorFlow.collectAsState().value
        IslandType.FLASHLIGHT -> OverlayPreferences.flashlightExpandedBackgroundColorFlow.collectAsState().value
        IslandType.CUSTOM -> custom?.let { it.backgroundStyle.baseColor(it.backgroundColor) } ?: OverlayPreferences.IslandBackgroundColorSetting()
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
    onCompactHiddenChanged: (Boolean) -> Unit,
    onExitFinished: () -> Unit,
    compactPressScale: ScaleFactor,
    compactStretch: Float,
    modifier: Modifier = Modifier,
    compactOutlineVisibility: State<Float> = rememberCompactOutlineVisibility(),
    campfireProgress: MutableFloatState? = null,
    onExpandedBoundsChanged: (Rect) -> Unit = {},
    configuredCustomIsland: CustomIsland? = null,
    interactiveProgress: Float? = null,
    interactiveReleaseVelocity: Float = 0f,
    onPullTravelMeasured: ((Float) -> Unit)? = null,
    onAppLaunch: (IslandLaunchRequest) -> Unit = {},
    onRequestKeyboardFocus: (Boolean) -> Unit = {},
    onDismissIsland: (() -> Unit)? = null,
) {
    val customIsland = rememberVisibleCustomWings(configuredCustomIsland)
    val reducedMotion = LocalIslandReducedMotion.current
    val verticalPull = rememberIslandPull(expandedType)
    val gestureScope = rememberCoroutineScope()
    var collapseDragStart by remember(expandedType) { mutableStateOf<Float?>(null) }
    var collapseDragProgress by remember(expandedType) { mutableStateOf<Float?>(null) }
    var collapseDragReturn by remember(expandedType) { mutableStateOf<Job?>(null) }
    var collapseReleaseVelocity by remember(expandedType) { mutableStateOf(0f) }
    val sideActionsOwner = customIsland?.id ?: notificationActivity?.key
    var sideActionsDrag by remember(sideActionsOwner) { mutableStateOf<Float?>(null) }
    var sideActionsReleaseVelocity by remember(sideActionsOwner) { mutableStateOf(0f) }
    val swipeDownOnly = expandedType == IslandType.CUSTOM && customIsland?.isSwipeDownOnly == true
    var measuredCustomHeight by remember(customIsland?.id) { mutableStateOf<Dp?>(null) }
    val backgroundOpacity = rememberExpandedBackgroundOpacity()
    val hasTranslucentBackground = backgroundOpacity < 1f
    val blurMode = if (hasTranslucentBackground) rememberActiveBackdropBlurMode() else BackdropBlurMode.OFF
    val useBackdropBlur = blurMode != BackdropBlurMode.OFF
    val cutoutMode = islandCutoutMode(cutoutInfo)
    val attachedEdge = cutoutInfo.edge.takeIf { cutoutMode.attachesToEdge }
    val notchUpperCornerRadius by OverlayPreferences.notchUpperCornerRadiusFlow.collectAsState()
    val notchLowerCornerRadius by OverlayPreferences.notchLowerCornerRadiusFlow.collectAsState()
    val morphProgress = remember { Animatable(0f) }
    val contentProgress = remember { Animatable(0f) }
    val transparency = remember { Animatable(0f) }
    var collapseFrom by remember { mutableStateOf<Float?>(null) }
    var activityCollapseStartAlpha by remember { mutableStateOf<Float?>(null) }
    val isInteractive = interactiveProgress != null
    var lastInteractiveProgress by remember { mutableStateOf<Float?>(null) }
    if (interactiveProgress != null) SideEffect { lastInteractiveProgress = interactiveProgress }
    val currentInteractiveProgressState = rememberUpdatedState(interactiveProgress ?: lastInteractiveProgress)
    val rawMorphProgress by remember(reducedMotion) {
        derivedStateOf {
            if (reducedMotion) morphProgress.value else {
                collapseDragProgress ?: currentInteractiveProgressState.value ?: morphProgress.value
            }
        }
    }
    val expansion by remember(reducedMotion, swipeDownOnly, customIsland?.id) {
        derivedStateOf {
            // Measure the full layout behind the compact island before moving
            // either edge. A guessed height makes a wide, flat first frame.
            if (swipeDownOnly && measuredCustomHeight == null) return@derivedStateOf 0f
            val progress = rawMorphProgress.coerceIn(0f, 1f)
            if (progress <= 0.5f) easeMorphDistance(progress, 0.08f)
            else 1f - easeMorphDistance(1f - progress, 0.08f)
        }
    }
    val contentExpansion by remember(reducedMotion) {
        derivedStateOf {
            val progress = if (reducedMotion) contentProgress.value else {
                collapseDragProgress ?: currentInteractiveProgressState.value ?: contentProgress.value
            }
            progress.coerceIn(0f, 1f)
        }
    }
    // The live row supplies the compact foreground in both directions. Only
    // hide it once its transition is complete so a reversed pull can reveal it.
    if (swipeDownOnly) {
        val coversCompact by remember(reducedMotion, customIsland.id) { derivedStateOf { expansion >= .5f } }
        LaunchedEffect(coversCompact) { onCompactHiddenChanged(coversCompact) }
    }

    LaunchedEffect(isExpanded, isInteractive, reducedMotion) {
        if (isInteractive) {
            collapseDragReturn?.cancel()
            collapseDragStart = null
            collapseDragProgress = null
            collapseFrom = null
            return@LaunchedEffect
        }
        val releaseVelocity = when {
            collapseDragProgress != null -> collapseReleaseVelocity
            lastInteractiveProgress != null -> interactiveReleaseVelocity
            else -> 0f
        }
        lastInteractiveProgress?.let { progress ->
            // Transfer the exact last displayed sample to both springs once on release.
            morphProgress.snapTo(progress)
            contentProgress.snapTo(progress.coerceIn(0f, 1f))
            lastInteractiveProgress = null
        }
        if (reducedMotion) {
            val target = if (isExpanded) 1f else 0f
            if (!isExpanded) transparency.snapTo(0f)
            morphProgress.snapTo(target)
            contentProgress.snapTo(target)
            if (!isExpanded) onExitFinished() else if (!swipeDownOnly) onCompactHiddenChanged(true)
            return@LaunchedEffect
        }
        if (isExpanded) {
            collapseFrom = null
            activityCollapseStartAlpha = null
            // Keep the compact surface until the shared elements are laid out.
            // The springs can take their initial sample on that same frame.
            if (!swipeDownOnly) {
                launch {
                    withFrameNanos { }
                    onCompactHiddenChanged(true)
                }
            }
        } else {
            collapseDragReturn?.cancel()
            val returningFromDrag = collapseDragProgress != null
            collapseDragProgress?.let { progress ->
                // Start the closing spring at the shape the user was holding.
                morphProgress.snapTo(progress)
                contentProgress.snapTo(progress)
                collapseDragProgress = null
            }
            // A collapse gesture always starts on the fully expanded card.
            // Continue along the path already taken by the finger.
            collapseFrom = if (returningFromDrag) 1f else expansion
            if (expandedType == IslandType.NOTIFICATION_ACTIVITY) {
                activityCollapseStartAlpha = islandBackgroundAlpha(backgroundOpacity, transparency.value)
            }
        }
        val speedMultiplier = OverlayPreferences.animationDurationMultiplier
        val target = if (isExpanded) 1f else 0f
        // Velocity-preserving cross-blur content springs (MenuBarCore presentFadeSpring / dismissFadeSpring)
        val contentSpring = if (isExpanded) {
            LarpMotion.islandContentPresentSpring<Float>(
                speedMultiplier = speedMultiplier,
                visibilityThreshold = MORPH_VISIBILITY_THRESHOLD,
            )
        } else {
            LarpMotion.islandContentDismissSpring<Float>(
                speedMultiplier = speedMultiplier,
                visibilityThreshold = MORPH_VISIBILITY_THRESHOLD,
            )
        }
        // Retire the stationary blur windows on collapse. Fade the moving shell back
        // to opaque alongside the springs so the first gesture frame isn't held up.
        if (!isExpanded && transparency.value > 0f) {
            val concealMs = LarpMotion.scaleIslandDuration(BACKGROUND_CONCEAL_MS, speedMultiplier)
            launch { transparency.animateTo(0f, LarpMotion.fade(concealMs)) }
        }
        val contentAnimation = launch {
            contentProgress.animateTo(
                targetValue = target,
                animationSpec = contentSpring,
                initialVelocity = releaseVelocity,
            )
        }
        // Give Campfire a stronger bounce on release. All cards share the damped return.
        val shellSpring = when {
            swipeDownOnly && isExpanded -> LarpMotion.islandSettleSpring<Float>(
                speedMultiplier, visibilityThreshold = MORPH_VISIBILITY_THRESHOLD,
            )
            isExpanded -> LarpMotion.islandPresentSpring<Float>(
                speedMultiplier, visibilityThreshold = MORPH_VISIBILITY_THRESHOLD,
            )
            else -> LarpMotion.islandDismissSpring<Float>(
                speedMultiplier, visibilityThreshold = MORPH_VISIBILITY_THRESHOLD,
            )
        }
        morphProgress.animateTo(
            targetValue = target,
            animationSpec = shellSpring,
            initialVelocity = releaseVelocity,
        )
        contentAnimation.join()
        if (!isExpanded) onExitFinished()
    }

    // Resolve the return layout before the compact contents become visible. The
    // original bubble may have become primary (or vice versa) while expanded.
    val destination = returnFrame.takeIf { collapseFrom != null || collapseDragProgress != null }
    val movingDestination = destination?.takeUnless { it == sourceFrame }
    val compactLayout = destination ?: sourceFrame
    val compactIsSecondary = destination?.isSecondary ?: fromTinyDot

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
    val smallerBubblesMode by OverlayPreferences.smallerBubblesModeFlow.collectAsState()
    val secondaryBubbleThickness = secondaryBubbleThicknessDp(
        compactPillThickness.value,
        compactLayout.smallerSecondary || smallerBubblesMode == OverlayPreferences.SmallerBubblesMode.ALWAYS,
    ).dp
    val cutoutCenterYDp = with(density) { cutoutInfo.centerY.toDp() }
    val flushSide = cutoutInfo.boundingRect?.takeIf { attachedEdge != null }?.let {
        expandedCutoutFlushSide(drawWindowWidthPx, it.left, it.right, with(density) { cutoutInfo.manualOffsetX.dp.toPx() })
    }
    fun compactAttachment(frame: CompactIslandFrame): Float =
        if (frame.isSecondary && frame.attachedBounds == null) 0f else 1f
    val sourceAttachment = compactAttachment(sourceFrame)
    val returnAttachment = returnFrame?.let(::compactAttachment) ?: sourceAttachment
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
    val notificationActivityStatus = if (compactIsSecondary && expandedType == IslandType.NOTIFICATION_ACTIVITY) {
        notificationActivity?.let { rememberCompactActivityStatus(it) }
    } else null
    val flashlightStatus = if (expandedType == IslandType.FLASHLIGHT) rememberCompactFlashlightStatus() else ""
    val announcementActive = compactLayout.announcing
    // Source and return frames already carry the measured wings. Only the active slot's
    // accent is needed for its outline and for launching the associated app.
    val tintedOutline = tintIslandOutline && attachedEdge == null && !swipeDownOnly
    val needsLaunchAccent = expandedType == IslandType.MEDIA || expandedType == IslandType.NOTIFICATION_ACTIVITY
    val slotAccent = rememberSlotOutlineColor(
        expandedType, tintedOutline || needsLaunchAccent, mediaInfo, notificationActivity, customIsland,
    )
    val outlineColor = when {
        swipeDownOnly -> compactLayout.outlineColor
        tintedOutline -> slotAccent
        else -> Color.White
    }
    val ownsCompactShell = campfireProgress != null && outlineColor != Color.Unspecified
    val expandedPlayerWidthFraction by OverlayPreferences.expandedPlayerWidthFractionFlow.collectAsState()
    val showExpandedAlbumArt by OverlayPreferences.showExpandedAlbumArtFlow.collectAsState()
    val expandedElementVisibility by OverlayPreferences.expandedElementVisibilityFlow.collectAsState()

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
    val horizontalFlashlight = expandedType == IslandType.FLASHLIGHT &&
        OverlayPreferences.flashlightOrientationFlow.collectAsState().value == OverlayPreferences.FlashlightOrientation.HORIZONTAL
    val spanActivityIconLeftOfCutout = shouldSpanActivityIconLeftOfCutout(
        isLandscape = isLandscape,
        topInsetDp = expandedCutoutClearanceDp.value,
        cutoutCenterXDp = cutoutCenterXDp.value,
        cutoutDiameterDp = expandedCutoutSpan.value,
    )
    var activityPanel by remember(sideActionsOwner) { mutableStateOf(ExpandedActivityPanel.NONE) }
    val hasActivityActions = expandedType == IslandType.NOTIFICATION_ACTIVITY &&
        notificationActivity?.hasExpandableActions == true
    val activityActionsOpen = hasActivityActions && activityPanel == ExpandedActivityPanel.ACTIONS
    val revealActivityActions: (() -> Unit)? = if (isExpanded && hasActivityActions && !activityActionsOpen) {
        { activityPanel = ExpandedActivityPanel.ACTIONS }
    } else null
    var measuredInlineActionsHeight by remember(sideActionsOwner) { mutableStateOf(0) }
    val inlineActionsPull = verticalPull.distance.takeIf { revealActivityActions != null && it > 0f }
    val inlineActionsReveal = rememberActivityActionsReveal(
        activityActionsOpen, inlineActionsPull, measuredInlineActionsHeight, verticalPull.releaseVelocity,
    )

    val dismissIsland = onDismissIsland.takeIf {
        expandedType == IslandType.CUSTOM || (expandedType == IslandType.NOTIFICATION_ACTIVITY && notificationActivity != null)
    }
    val pageState = if (expandedType == IslandType.CUSTOM && customIsland != null && customIsland.extraPages.isNotEmpty()) {
        androidx.compose.runtime.key(customIsland.id) {
            androidx.compose.foundation.pager.rememberPagerState { customIsland.extraPages.size + 1 }
        }
    } else null
    if (pageState != null && !isExpanded) {
        val fullyCollapsed by remember(reducedMotion) { derivedStateOf { expansion <= 0f } }
        LaunchedEffect(pageState, fullyCollapsed) {
            if (fullyCollapsed && pageState.currentPage != 0) pageState.scrollToPage(0)
        }
    }
    var dismissPanelOpen by remember(sideActionsOwner) { mutableStateOf(false) }
    val campfireSearch = if (expandedType == IslandType.CUSTOM && customIsland?.usesCampfire == true &&
        !dismissPanelOpen && (pageState?.settledPage ?: 0) == 0 &&
        !ca.saboor.larpdot.service.ScreenStateTracker.isDeviceLocked.collectAsState().value
    ) androidx.compose.runtime.key(customIsland.id) { rememberCampfireAppSearch(onCollapse) } else null
    val projectCampfire = swipeDownOnly && !reducedMotion
    val showSearchResults = campfireSearch?.searching == true
    val revealDismiss: (() -> Unit)? = if (
        isExpanded && !dismissPanelOpen && !showSearchResults && dismissIsland != null &&
        (pageState == null || pageState.settledPage == pageState.pageCount - 1)
    ) {
        { dismissPanelOpen = true }
    } else null
    val activityMaxWidth = (
        if (isLandscape) drawWindowWidthDp - horizontalMarginDp - 14.dp
        else portraitPanelSpace - 16.dp * portraitMargins
    ).coerceAtLeast(80.dp)
    val actionCardWidth = islandDismissWidth(activityMaxWidth)
    val actionCardGap = islandDismissGap
    val fullActionSlot = actionCardWidth + actionCardGap
    val fullActionSlotPx = with(density) { fullActionSlot.toPx() }
    val dismissPullDistance = sideActionsDrag?.let { -it }
    val settledActionsProgress = if (dismissPanelOpen) 1f else 0f
    val actionsProgress = rememberIslandPanelReveal(
        dismissPanelOpen, dismissPullDistance, fullActionSlotPx, -sideActionsReleaseVelocity,
    )
    val dismissOffset = fullActionSlot * actionsProgress.coerceIn(0f, 1f)
    val stationary = dismissPullDistance == null && actionsProgress == settledActionsProgress && collapseDragProgress == null &&
        inlineActionsReveal == (if (activityActionsOpen) 1f else 0f)
    val animationDurationMultiplier = islandAnimationDurationMultiplier()
    val earlyLiteFade = useBackdropBlur && blurMode == BackdropBlurMode.LITE && !reducedMotion
    val backgroundRevealMs = LarpMotion.scaleIslandDuration(
        if (earlyLiteFade) LITE_BACKGROUND_REVEAL_MS else BACKGROUND_REVEAL_MS,
        animationDurationMultiplier,
    )
    // The Lite window can settle under the shell while the last part of the expansion finishes.
    val readyForTransparency by remember(earlyLiteFade, isInteractive, stationary, reducedMotion, hasTranslucentBackground) {
        derivedStateOf {
            when {
                !hasTranslucentBackground || isInteractive || !stationary || expansion < 0.999f -> false
                earlyLiteFade -> expansion >= 1f && contentExpansion >= 0.88f
                else -> !morphProgress.isRunning && !contentProgress.isRunning && contentExpansion >= 0.999f
            }
        }
    }
    LaunchedEffect(isExpanded, readyForTransparency, hasTranslucentBackground, useBackdropBlur, reducedMotion, backgroundRevealMs) {
        if (!isExpanded) return@LaunchedEffect
        if (!hasTranslucentBackground || (!readyForTransparency && useBackdropBlur)) {
            transparency.snapTo(0f)
        } else if (!readyForTransparency) {
            // A translucent card without a system blur window can stay translucent while dragged.
            return@LaunchedEffect
        } else if (reducedMotion) {
            transparency.snapTo(1f)
        } else {
            // Give the backdrop bounds a frame to reach the window before revealing it.
            withFrameNanos { }
            transparency.animateTo(1f, LarpMotion.fade(backgroundRevealMs))
        }
    }
    val activityArtwork = rememberActivityArtwork(
        notification = rememberActivityNotification(notificationActivity),
        includeLargeIcon = notificationActivity?.kind == NotificationActivityKind.LIVE_UPDATE,
    )
    val activityMaxHeight = (minOf(screenHeightDp, with(density) {
        drawView.height.takeIf { it > 0 }?.toDp() ?: 460.dp
    }) - 24.dp).coerceAtLeast(80.dp)
    val resizeKey = notificationActivity?.takeIf { expandedType == IslandType.NOTIFICATION_ACTIVITY }?.let {
        when {
            it.key == ca.saboor.larpdot.service.IslandGlances.CALENDAR -> "calendar"
            it.hasBackingNotification -> it.kind.name
            else -> null
        }
    }
    val heightPrefs = remember(drawView) { drawView.context.getSharedPreferences("expanded_card_heights", 0) }
    var savedHeight by remember(resizeKey) { mutableStateOf(resizeKey?.let { heightPrefs.getFloat(it, 0f) } ?: 0f) }
    var resizing by remember(resizeKey) { mutableStateOf(false) }
    val handleHeight = if (resizeKey != null) 22.dp else 0.dp
    val activitySize = if (expandedType == IslandType.NOTIFICATION_ACTIVITY) {
        expandedActivitySize(
            notificationActivity,
            maxWidth = activityMaxWidth,
            maxHeight = activityMaxHeight,
            topInset = expandedCutoutClearanceDp,
            cutoutDiameterDp = cutoutDiameterDp,
            spanIconLeftOfCutout = spanActivityIconLeftOfCutout,
            panel = activityPanel,
            artwork = activityArtwork,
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
    val lyricsPosition by OverlayPreferences.expandedLyricsPositionFlow.collectAsState()
    // Removing inline lyrics during collapse would remeasure the player and move the artwork.
    val lyrics = if (expandedType == IslandType.MEDIA) {
        musicLyricsContent(mediaInfo, lookupLyrics = expandedElementVisibility.syncedLyrics)
    } else null
    val detachedLyrics = lyrics != null && lyricsPosition == OverlayPreferences.ExpandedLyricsPosition.BELOW_PLAYER
    var attachmentHeight by remember { mutableStateOf(0.dp) }
    val attachmentSpace = if ((detachedLyrics || showSearchResults) && attachmentHeight > 0.dp) UP_NEXT_ISLAND_GAP_DP + attachmentHeight else 0.dp
    // Late lyrics can insert or remove a whole card while Up Next is already visible.
    val queueOffset by animateDpAsState(
        targetValue = if (detachedLyrics) attachmentSpace else 0.dp,
        animationSpec = if (reducedMotion) snap() else LarpMotion.islandResize(animationDurationMultiplier),
        label = "queue_lyrics_offset",
    )
    val minimumSidePadding = MIN_EXPANDED_SIDE_PADDING_DP.dp
    val customWidthLimit = (
        if (isLandscape) drawWindowWidthDp - horizontalMarginDp - minimumSidePadding
        else portraitPanelSpace - minimumSidePadding * portraitMargins
    ).coerceAtLeast(1.dp)
    val customWidths = customIsland?.takeIf { expandedType == IslandType.CUSTOM }?.let { island ->
        rememberCustomExpandedWidths(island, customWidthLimit, cutoutDiameterDp)
    }
    val flashlightSize = if (expandedType == IslandType.FLASHLIGHT) expandedFlashlightCardSize(
        horizontalFlashlight, OverlayPreferences.flashlightBeamStyleFlow.collectAsState().value, screenWidthDp,
        availableWidth = if (isLandscape) minOf(drawWindowWidthDp - horizontalMarginDp - 14.dp, 420.dp)
            else portraitPanelSpace - horizontalMarginDp * portraitMargins,
        availableHeight = if (isLandscape) screenHeightDp - 36.dp else screenHeightDp,
        topInset = expandedCutoutClearanceDp,
    ) else DpSize.Zero
    val cardWidth = when (expandedType) {
        IslandType.CUSTOM -> customWidths?.card ?: minOf(316.dp, customWidthLimit)
        IslandType.FLASHLIGHT -> flashlightSize.width
        IslandType.NOTIFICATION_ACTIVITY -> activitySize?.width ?: 220.dp
        IslandType.MEDIA -> mainMediaCardWidth
    }
    var measuredMediaHeight by remember { mutableStateOf<Dp?>(null) }
    val additionalTopSpace = if (isLandscape || attachedEdge == CutoutEdge.BOTTOM) 0.dp else {
        (portraitPanelTop - 14.dp).coerceAtLeast(0.dp)
    }
    val maxMediaHeight = expandedMediaCardMaxHeight(screenHeightDp - additionalTopSpace, isLandscape)
    val maxCustomHeight = (minOf(screenHeightDp, with(density) { drawView.height.toDp() }
        .takeIf { it > 0.dp } ?: 460.dp) - 28.dp - additionalTopSpace).coerceAtLeast(1.dp)
    val cardHeight = when (expandedType) {
        IslandType.CUSTOM -> measuredCustomHeight ?: with(density) { sourceFrame.bounds.height.toDp() }
        IslandType.FLASHLIGHT -> flashlightSize.height
        IslandType.NOTIFICATION_ACTIVITY -> {
            val inlineHeight = with(density) { measuredInlineActionsHeight.toDp() } * inlineActionsReveal
            val naturalHeight = activitySize?.height ?: 120.dp
            val contentHeight = if (savedHeight > 0) minOf(naturalHeight, savedHeight.dp) else naturalHeight
            (contentHeight + handleHeight + inlineHeight).coerceAtMost(activityMaxHeight)
        }
        IslandType.MEDIA -> measuredMediaHeight ?: with(density) { sourceFrame.bounds.height.toDp() }
    }

    val cornerRadius by OverlayPreferences.islandCornerRadius.collectAsState()
    val useRoundedCorners = !rememberExpandedSquircleEnabled()

    val showMinimizedVisualizer = musicLeftSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ||
        musicRightSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
    val visualizerMotion = if (!reducedMotion && expandedType == IslandType.MEDIA && expandedElementVisibility.visualizer &&
        (if (compactIsSecondary) compactLayout.isMiniPill else showMinimizedVisualizer)
    ) {
        rememberIslandElementMotion { expansion }
    } else null
    val customWingLinks = if (!reducedMotion && expandedType == IslandType.CUSTOM) {
        resolveCustomWingMorphLinks(customIsland, fromSecondaryBubble = compactIsSecondary)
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
    // Artwork and visualizer wings have no text to match. Avoid recording every player label
    // into a separate layer when the compact end of the transition has no text.
    fun hasMusicText(side: OverlayPreferences.MinimizedMusicSideContent) =
        side != OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART &&
            side != OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
    val hasText = when (expandedType) {
        IslandType.FLASHLIGHT -> false
        IslandType.MEDIA -> announcementActive || hasMusicText(musicLeftSide) || hasMusicText(musicRightSide)
        else -> true
    }
    val textMotion = if (!reducedMotion && hasText) {
        rememberIslandTextMotion(!isExpanded && !isInteractive) { expansion }
    } else null
    val sharedChronometer = if (expandedType == IslandType.NOTIFICATION_ACTIVITY) {
        rememberLiveChronometerText(
            notificationActivity?.chronometerBaseElapsedRealtime,
            notificationActivity?.chronometerCountsDown == true,
        )
    } else null
    val compactElementAnchors = remember(elementMotions) { elementMotions.map { it.compact } }
    val expandedElementAnchors = remember(elementMotions) { elementMotions.map { it.expanded } }
    val artwork = mediaInfo.albumArt?.takeIf { expandedType == IslandType.MEDIA && showExpandedAlbumArt }
    val artworkMotion = if (artwork != null && !reducedMotion) {
        rememberIslandArtworkMotion(isCollapsing = !isExpanded && !isInteractive) { expansion }
    } else null
    val expandedResizeSpec = LarpMotion.islandResize<Dp>(
        speedMultiplier = animationDurationMultiplier,
        responseScale = LarpMotion.EXPANDED_REPLACEMENT_RESPONSE_SCALE,
    )
    val expandedWidth by animateDpAsState(cardWidth, expandedResizeSpec, label = "expanded_width")
    val animatedMediaCenterShift by animateDpAsState(
        targetValue = if (expandedType == IslandType.MEDIA) sessionPeekLayout.mainCenterShiftDp.dp else 0.dp,
        animationSpec = expandedResizeSpec,
        label = "media_session_shift",
    )
    val hasContentDrivenHeight = expandedType == IslandType.MEDIA || expandedType == IslandType.CUSTOM
    val awaitingHeightMeasurement = (expandedType == IslandType.MEDIA && measuredMediaHeight == null) ||
        (expandedType == IslandType.CUSTOM && measuredCustomHeight == null)
    val trackingHeight = isInteractive || resizing || inlineActionsPull != null || inlineActionsReveal in 0.001f..0.999f ||
        pageState?.isScrollInProgress == true
    // The first text and artwork measurements can refine each other before either is
    // visible. Settle those corrections before starting a separate resize animation.
    val measuringOpening by remember(hasContentDrivenHeight, isExpanded, reducedMotion) {
        derivedStateOf { isExpanded && hasContentDrivenHeight && contentExpansion < EXPANDED_CONTENT_START }
    }
    val expandedHeight = if (awaitingHeightMeasurement || trackingHeight || measuringOpening) {
        cardHeight
    } else {
        animateDpAsState(cardHeight, expandedResizeSpec, label = "expanded_height").value
    }

    // Expand inward from the camera's edge, keeping the panel clear of the hole punch.
    val placementHeight = if (attachedEdge != null) {
        with(density) { drawView.height.takeIf { it > 0 }?.toDp() } ?: screenHeightDp
    } else screenHeightDp
    val placementRadius = if (attachedEdge == CutoutEdge.BOTTOM) cutoutDepth / 2f else cutoutDiameterDp / 2f
    val placementClusterWidth = if (expandedType == IslandType.MEDIA) mediaCardWidth else expandedWidth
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
    val expandedOffsetX = panelPlacement.offsetX.dp + animatedMediaCenterShift - dismissOffset
    val expandedOffsetY = panelPlacement.top.dp
    // Both directions follow the same edge. Account for the top offset between
    // the compact island and the expanded card on a portrait pull.
    fun swipeTravelPx(height: Dp): Float = with(density) {
        val travel = if (swipeDownOnly && !isLandscape && attachedEdge != CutoutEdge.BOTTOM) {
            (expandedOffsetY + height).toPx() - sourceFrame.bounds.bottom
        } else height.toPx() - sourceFrame.bounds.height
        travel.coerceAtLeast(80.dp.toPx())
    }
    // A drag caught during a previous close already has a measured layout.
    val heldHeight = measuredCustomHeight
    if (isInteractive && onPullTravelMeasured != null && heldHeight != null) {
        SideEffect { onPullTravelMeasured(swipeTravelPx(heldHeight)) }
    }
    // Keep content-driven layouts anchored as search, pages or lyrics change height.
    val anchorExpandedContent = expandedType == IslandType.MEDIA ||
        (expandedType == IslandType.CUSTOM && attachedEdge != CutoutEdge.BOTTOM)
    val sourcePath = with(density) {
        IslandElementPath(
            compactShellCenter = sourceFrame.bounds.center,
            expandedShellCenter = Offset(
                drawWindowWidthPx / 2f + expandedOffsetX.toPx(),
                (panelPlacement.top.dp + expandedHeight / 2f).toPx(),
            ),
            cameraCenter = Offset(cutoutInfo.centerX, cutoutInfo.centerY),
            cameraRadius = cutoutDiameterDp.toPx() / 2f,
            cameraClearance = cutoutDiameterDp.toPx() / 2f + 2.dp.toPx(),
            isLandscape = isLandscape,
            fromSecondaryBubble = compactIsSecondary,
            expandedContentOriginOffsetY = if (anchorExpandedContent) -expandedHeight.toPx() / 2f else 0f,
        )
    }
    val blurRadius by OverlayPreferences.backdropBlurRadius.collectAsState()
    val backdropRadiusPx = with(density) { blurRadius.dp.toPx() }
    // Hand off touch first, then hide the backdrop windows as the spring starts.
    val showBackdrop = useBackdropBlur && readyForTransparency &&
        (isExpanded || (!morphProgress.isRunning && transparency.value > 0f))
    // A player that bounces on the beat still needs its blur to follow the shell.
    val useStationaryBlur = showBackdrop && blurMode == BackdropBlurMode.LITE &&
        !(expandedType == IslandType.MEDIA && isYarisTrack(mediaInfo.title))
    val contentBlur = rememberMotionBlur()

    val targetColor = rememberExpandedIslandColor(expandedType, mediaInfo, notificationActivity, customIsland)
    val expandedColor = if (reducedMotion) targetColor else animateIslandColor(targetColor, label = "island_background").value
    val targetBoundsWidth = if (expandedType == IslandType.MEDIA) mediaCardWidth else cardWidth
    var measuredActionHeight by remember(sideActionsOwner) { mutableStateOf(0.dp) }
    val targetBoundsHeight = maxOf(cardHeight, if (dismissOffset > 0.dp) measuredActionHeight + 8.dp else 0.dp)
    val targetExpandedBounds = remember(
        drawWindowWidthPx, placementHeight, cutoutCenterXDp, cutoutCenterYDp,
        placementRadius, targetBoundsWidth, cardHeight, targetBoundsHeight, isLandscape, density, attachedEdge, flushSide,
        cutoutInfo.manualOffsetY, dismissOffset,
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
            Rect((left - dismissOffset.toPx()).coerceAtLeast(0f), top, left + wPx, top + hPx)
        }
    }
    val touchableExpandedBounds = remember(
        targetExpandedBounds,
        detachedUpNext != null,
        measuredUpNextHeight,
        attachmentSpace,
        attachedEdge,
        density,
    ) {
        if (detachedUpNext == null && attachmentSpace == 0.dp) {
            targetExpandedBounds
        } else {
            val queueSpace = if (detachedUpNext != null) UP_NEXT_ISLAND_GAP_DP + measuredUpNextHeight else 0.dp
            val extraPx = with(density) { (attachmentSpace + queueSpace).toPx() }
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
    if (isExpanded && LocalIslandAccessibility.current != null) {
        ExpandedIslandActions(
            expandedType, customIsland?.name, mediaInfo.isPlaying, notificationActivity,
            activityPanel, activityActionsOpen, onCollapse, dismissIsland, revealActivityActions,
            openActivityMuteOptions, onClosePanel = { activityPanel = ExpandedActivityPanel.NONE },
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

    val mediaSessionTransitionSpec: AnimatedContentTransitionScope<MediaTrackInfo>.() -> ContentTransform = {
        val dir = when {
            targetState.sessionSwitchDirection > 0 -> 1
            targetState.sessionSwitchDirection < 0 -> -1
            targetState.activeSessionIndex > initialState.activeSessionIndex -> 1
            targetState.activeSessionIndex < initialState.activeSessionIndex -> -1
            else -> 1
        }
        val slideSpec = LarpMotion.islandResize<IntOffset>(
            speedMultiplier = animationDurationMultiplier,
            responseScale = LarpMotion.EXPANDED_REPLACEMENT_RESPONSE_SCALE,
        )
        (slideInHorizontally(animationSpec = slideSpec) { fullWidth -> dir * fullWidth } +
            fadeIn(LarpMotion.fade(180)))
            .togetherWith(
                slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> -dir * fullWidth } +
                    fadeOut(LarpMotion.fade(160)),
            ) using SizeTransform(clip = false)
    }

    // Share one sample of both springs between the shell and companion cards.
    class SurfaceFrame(expansion: Float, contentExpansion: Float) {
        // The shell already weights the compact frame by (1 - expansion).
        // Divide that out so the new slot's final weight is exactly the
        // fraction of the return completed, even for an interrupted opening.
        val handoff = when (val start = collapseFrom) {
            null -> if (collapseDragProgress != null) 1f else 0f
            0f, 1f -> 1f
            else -> if (expansion >= start) 0f else (start - expansion) / (start * (1f - expansion))
        }
        val compactFrame = movingDestination?.let { sourceFrame.toward(it, handoff) } ?: sourceFrame
        val startBounds = compactFrame.bounds

        val attachment = lerp(lerp(sourceAttachment, returnAttachment, handoff), 1f, motionFraction(expansion, 0f, 0.55f))
        val surfaceEdge = attachedEdge.takeIf { attachment > 0f }
        val startWidth = with(density) { startBounds.width.toDp() }
        val startHeight = with(density) { startBounds.height.toDp() }
        val startOffsetX = with(density) { (startBounds.center.x - drawWindowWidthPx / 2f).toDp() }
        val startOffsetY = with(density) { startBounds.top.toDp() }
        val startCorner = compactFrame.cornerRadiusDp?.dp ?: minOf(startWidth, startHeight) / 2f

        val widthProgress = if (projectCampfire) CampfireMotion.width(expansion) else expansion
        val currentWidth = androidx.compose.ui.unit.lerp(startWidth, expandedWidth, widthProgress)
        val currentHeight = androidx.compose.ui.unit.lerp(startHeight, expandedHeight, expansion)
        // Match the actual edges, including asymmetric sources and a different return
        // island. Start at the bottom of the compact row and end clear of the lens.
        val campfireViewport = if (projectCampfire) with(density) {
            val top = androidx.compose.ui.unit.lerp(startHeight, expandedCutoutClearanceDp, expansion)
            CampfireViewport.fit(
                currentWidth.roundToPx(), currentHeight.roundToPx(), top.roundToPx(),
                expandedWidth.roundToPx(), expandedHeight.roundToPx(), expandedCutoutClearanceDp.roundToPx(),
            )
        } else null
        val elementPath = if (startBounds.center == sourcePath.compactShellCenter) {
            sourcePath
        } else {
            sourcePath.copy(compactShellCenter = startBounds.center)
        }
        val currentOffsetX = androidx.compose.ui.unit.lerp(startOffsetX, expandedOffsetX, widthProgress)
        val currentLeft = (drawWindowWidthDp - currentWidth) / 2f + currentOffsetX
        val currentOffsetY = androidx.compose.ui.unit.lerp(startOffsetY, expandedOffsetY, expansion)
        val topAttached = surfaceEdge == CutoutEdge.TOP
        val currentCornerRadius = androidx.compose.ui.unit.lerp(startCorner, expandedCornerRadiusDp, expansion)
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
        } else density.expandedCardShape(currentCornerRadius, useRoundedCorners || attachedEdge != null, expansion)

        // The morph still masks the transition layers. At rest only the shell decorations need its shape.
        val clipToMorphShape = !isExpanded || expansion < 0.999f || contentExpansion < 0.999f
        val expandedBackgroundShape = if (clipToMorphShape) RectangleShape else containerShape

        val compactAlpha = 1f - motionFraction(contentExpansion, 0.04f, 0.54f)
        val expandedAlpha = if (swipeDownOnly) 1f
            else motionFraction(contentExpansion, EXPANDED_CONTENT_START, 0.85f)
        // The two layouts pass through the shell's center as they trade visibility.
        val compactGather = if (reducedMotion) 0f else motionFraction(contentExpansion, 0f, 0.58f)
        val expandedGather = if (reducedMotion || projectCampfire) 0f else 1f - minOf(expansion, motionFraction(contentExpansion, 0f, 1f))
        val backgroundReveal = motionFraction(expansion, 0.08f, 0.94f)
        val glassReveal = if (useBackdropBlur && (!stationary || isInteractive || (isExpanded && !readyForTransparency))) {
            0f
        } else transparency.value * backgroundReveal
        val backgroundAlpha = islandBackgroundAlpha(backgroundOpacity, glassReveal)
        // Restoring shell opacity for collapse must not brighten the live activity tint.
        val collapseStartAlpha = activityCollapseStartAlpha
        val tintReveal = if (!isExpanded && collapseStartAlpha != null && backgroundAlpha > 0f) {
            minOf(backgroundReveal, expandedAlpha * collapseStartAlpha / backgroundAlpha)
        } else backgroundReveal
        val backgroundColor = lerp(CompactIslandBackgroundColor, expandedColor, tintReveal)

        // Android's shadow has a hard inner edge visible through translucent surfaces.
        val currentElevation = androidx.compose.ui.unit.lerp(4.dp, 12.dp, expansion) * (1f - glassReveal)
    }

    // Keep the companion cards and the shell in separate methods. Inlining the entire
    // layout into the transition exceeds ART's method compilation limit on some devices.
    @Composable
    fun SurfaceFrame.CompanionCards() {
        val hapticFeedback = LocalHapticFeedback.current
        val aboveCard = attachedEdge == CutoutEdge.BOTTOM
        var cachedLeftSession by remember { mutableStateOf<AdjacentMediaSession?>(null) }
        var cachedRightSession by remember { mutableStateOf<AdjacentMediaSession?>(null) }
        var cachedUpNext by remember { mutableStateOf<UpNextTrackInfo?>(null) }
        if (leftSideSession != null) cachedLeftSession = leftSideSession
        if (rightSideSession != null) cachedRightSession = rightSideSession
        if (detachedUpNext != null) cachedUpNext = detachedUpNext
        val peekPresenceSpec = LarpMotion.islandResize<Float>(animationDurationMultiplier)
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
        val companionReveal = motionFraction(expansion, 0.5f, 1f)
        val leftPeekAlpha = (leftPeekPresence * companionReveal).coerceIn(0f, 1f)
        val rightPeekAlpha = (rightPeekPresence * companionReveal).coerceIn(0f, 1f)
        val upNextAlpha = (upNextPresence * companionReveal).coerceIn(0f, 1f)
        val upNextReadyForTransparency = (!useBackdropBlur || upNextAlpha >= 0.999f) && (glassReveal > 0f || (isExpanded && readyForTransparency))
        val upNextGlassReveal by animateFloatAsState(
            targetValue = if (upNextReadyForTransparency) 1f else 0f,
            animationSpec = if (reducedMotion || !upNextReadyForTransparency) snap() else LarpMotion.fade(backgroundRevealMs),
            label = "up_next_backdrop",
        )
        val peekCornerRadius = minOf(currentCornerRadius, SESSION_PEEK_WIDTH_DP / 2f)
        val upNextCornerRadius = minOf(currentCornerRadius, 22.dp)
        val peekHeight = computeSessionPeekHeightDp(currentHeight.value, currentCornerRadius.value).dp
        val peekOffsetY = currentOffsetY + (currentHeight - peekHeight) / 2f
        val peekStartY = if (aboveCard) currentOffsetY else currentOffsetY + currentHeight - peekHeight
        val peekEdgeY = peekStartY + peekHeight * (if (aboveCard) -0.85f else 0.85f)
        val peekShape = density.expandedCardShape(peekCornerRadius, useRoundedCorners || attachedEdge != null, expansion)
        val upNextShape = density.expandedCardShape(upNextCornerRadius, useRoundedCorners || attachedEdge != null, expansion)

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
                        // Emerge at the bottom edge, then move outward into the side slot.
                        val dock = motionFraction(peekAlpha, 0.26f, 1f)
                        val edgeY = lerp(peekStartY.toPx(), peekEdgeY.toPx(), motionFraction(peekAlpha, 0f, 0.46f))
                        translationX = slideSign * (SESSION_PEEK_WIDTH_DP + SESSION_PEEK_GAP_DP).toPx() * (1f - dock)
                        translationY = lerp(edgeY, peekOffsetY.toPx(), dock) - peekOffsetY.toPx()
                        alpha = peekAlpha
                    }
                    .then(
                        if (attachedEdge == null) {
                            Modifier.shadow(currentElevation * peekAlpha, peekShape, clip = false)
                        } else Modifier,
                    ),
            )
        }
        renderSessionPeek(isLeft = true, peekAlpha = leftPeekAlpha, session = leftSideSession ?: cachedLeftSession)
        renderSessionPeek(isLeft = false, peekAlpha = rightPeekAlpha, session = rightSideSession ?: cachedRightSession)
        if (dismissIsland != null && dismissOffset > 0.5.dp && expandedAlpha > 0.01f) {
            val reveal = actionsProgress.coerceIn(0f, 1f)
            val visiblePanelWidth = actionCardWidth * reveal
            val panelGap = actionCardGap * reveal
            val panelX = if (flushSide == null) {
                currentOffsetX + currentWidth / 2 + panelGap + visiblePanelWidth / 2
            } else currentLeft + currentWidth + panelGap
            val panelModifier = Modifier
                .absoluteOffset(x = panelX, y = currentOffsetY + 8.dp)
                .width(visiblePanelWidth)
                .clipToBounds()
                .graphicsLayer { alpha = expandedAlpha * reveal }
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .width(actionCardWidth)
                .heightIn(max = minOf(304.dp, (placementHeight - currentOffsetY - 12.dp).coerceAtLeast(44.dp)))
                .onSizeChanged { measuredActionHeight = with(density) { it.height.toDp() } }
            val panelColor = backgroundColor.copy(alpha = backgroundAlpha)
            ExpandedIslandDismissPanel(
                backgroundColor = panelColor,
                enabled = dismissPanelOpen,
                onDismiss = dismissIsland,
                modifier = panelModifier,
            )
        }
        fun companionOffset(height: Dp, gap: Dp, reveal: Float): Dp {
            // Start behind the shell with the card's edge flush to the shell's inward edge.
            val slide = (height + gap) * (1f - reveal)
            return if (aboveCard) slide else -slide
        }
        val attachmentWidth = computeUpNextWidthDp(currentWidth.value, currentCornerRadius.value).dp
        val attachmentContentWidth = computeUpNextWidthDp(expandedWidth.value, expandedCornerRadiusDp.value).dp
        val attachmentX = if (flushSide == null) currentOffsetX else currentLeft + (currentWidth - attachmentWidth) / 2f
        val attachmentPresence by animateFloatAsState(
            targetValue = if (showSearchResults || detachedLyrics) 1f else 0f,
            animationSpec = if (reducedMotion) snap() else peekPresenceSpec,
            label = "attachment_presence",
        )
        // Retain results only for the exit animation. Locking the phone or
        // leaving the search page disposes the cache immediately.
        var lastResults by remember(campfireSearch != null) { mutableStateOf<CampfireAppSearch?>(null) }
        if (showSearchResults) lastResults = campfireSearch
        else if (attachmentPresence <= 0f) lastResults = null
        val results = if (showSearchResults) campfireSearch else lastResults
        if (detachedLyrics || results != null) {
            val reveal = attachmentPresence.coerceIn(0f, 1f) * companionReveal
            val attachmentY = if (aboveCard) currentOffsetY - UP_NEXT_ISLAND_GAP_DP - attachmentHeight
                else currentOffsetY + currentHeight + UP_NEXT_ISLAND_GAP_DP
            Column(
                Modifier.absoluteOffset(x = attachmentX, y = attachmentY).width(attachmentWidth)
                    .onSizeChanged { attachmentHeight = with(density) { it.height.toDp() } }
                    .graphicsLayer {
                        translationY = companionOffset(attachmentHeight, UP_NEXT_ISLAND_GAP_DP, reveal).toPx()
                        alpha = reveal
                    }
                    .clip(upNextShape).background(backgroundColor)
                    .wrapContentWidth(unbounded = true).requiredWidth(attachmentContentWidth),
            ) {
                if (results != null) {
                    val available = if (aboveCard) currentOffsetY else with(density) {
                        (drawView.height - WindowInsets.ime.getBottom(density)).toDp() - currentOffsetY - currentHeight
                    }
                    CampfireSearchResults(
                        results,
                        Modifier.fillMaxWidth()
                            .heightIn(max = (available - UP_NEXT_ISLAND_GAP_DP).coerceAtLeast(0.dp))
                            .then(if (reducedMotion) Modifier else Modifier.animateContentSize(LarpMotion.islandResize())),
                        enabled = isExpanded && showSearchResults,
                    )
                } else lyrics?.invoke()
            }
        }
        val renderedUpNext = detachedUpNext ?: cachedUpNext
        // Measure the player first. Up Next can prepare during the compact handoff,
        // before it starts to appear halfway through expansion.
        if (expandedType == IslandType.MEDIA && !awaitingHeightMeasurement && upNextPresence > 0f && renderedUpNext != null) {
            val placeUpNext = upNextAlpha > 0f
            val detachedGlassReveal = minOf(glassReveal, upNextGlassReveal)
            val upNextOffsetY = if (aboveCard) {
                currentOffsetY - queueOffset - UP_NEXT_ISLAND_GAP_DP - measuredUpNextHeight
            } else {
                currentOffsetY + currentHeight + queueOffset + UP_NEXT_ISLAND_GAP_DP
            }
            ExpandedUpNextIsland(
                upNext = renderedUpNext,
                contentWidth = attachmentContentWidth,
                shape = upNextShape,
                backgroundColor = backgroundColor,
                backgroundAlpha = islandBackgroundAlpha(backgroundOpacity, detachedGlassReveal),
                onClick = {
                    hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                    MediaPlaybackState.playUpNext()
                },
                backdropBlur = if (showBackdrop && upNextReadyForTransparency) {
                    {
                        val upNextBlurCornerRadius = upNextCornerRadius.coerceAtMost(minOf(attachmentWidth, measuredUpNextHeight) / 2f)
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
                    .absoluteOffset(x = attachmentX, y = upNextOffsetY)
                    .width(attachmentWidth)
                    // Prepare the row before its entrance without placing a hidden touch target.
                    .layout { measurable, constraints ->
                        val row = measurable.measure(constraints)
                        layout(row.width, row.height) {
                            if (placeUpNext) row.place(0, 0)
                        }
                    }
                    .onSizeChanged { size ->
                        val h = with(density) { size.height.toDp() }
                        if (h > 0.dp && measuredUpNextHeight != h) measuredUpNextHeight = h
                    }
                    .graphicsLayer {
                        translationY = companionOffset(
                            measuredUpNextHeight, UP_NEXT_ISLAND_GAP_DP + queueOffset, upNextAlpha,
                        ).toPx()
                        alpha = upNextAlpha
                    }
                    .then(
                        if (attachedEdge == null && !useBackdropBlur) {
                            Modifier.shadow(currentElevation * upNextAlpha, upNextShape, clip = false)
                        } else Modifier,
                    ),
            )
        }
    }

    @Composable
    fun SurfaceFrame.Shell() {
        val placement = Modifier
            .absoluteOffset(x = if (flushSide == null) currentOffsetX else currentLeft, y = currentOffsetY)
            .size(width = currentWidth, height = currentHeight)
        val blurCorner = currentCornerRadius.coerceAtMost(minOf(currentWidth, currentHeight) / 2f)
        // Lite uses a separate window. Measure it outside the spring's overshoot
        // layer so a few pixels of scale don't resize the window on every frame.
        if (useStationaryBlur) {
            IslandBackdropBlur(
                region = BackdropBlurRegion.EXPANDED,
                mode = BackdropBlurMode.LITE,
                radiusPx = backdropRadiusPx,
                corners = backdropBlurCorners(with(density) { blurCorner.toPx() }, surfaceEdge, attachment),
                modifier = placement,
            )
        }
        Box(
            modifier = placement
                .islandSideSwipe(
                    identity = sideActionsOwner,
                    onSwipeLeft = revealDismiss?.let { reveal -> { _ -> reveal() } },
                    onSwipeRight = if (isExpanded && dismissPanelOpen) ({ dismissPanelOpen = false }) else null,
                    prioritizeOverVerticalScroll = expandedType == IslandType.NOTIFICATION_ACTIVITY || pageState != null,
                    passUnsupportedDirection = pageState != null,
                    onPull = { if (!reducedMotion) sideActionsDrag = it },
                    onRelease = { velocity ->
                        sideActionsReleaseVelocity = velocity
                        sideActionsDrag = null
                    },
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
                    onPull = { distance ->
                        if (!reducedMotion) {
                            if (collapseDragProgress != null || (distance < 0f && (swipeDownOnly || expansion >= 0.999f))) {
                                val start = collapseDragStart ?: rawMorphProgress.coerceIn(0f, 1f).also {
                                    collapseDragReturn?.cancel()
                                    collapseDragStart = it
                                }
                                collapseDragProgress = islandSwipeReveal(start, distance, swipeTravelPx(expandedHeight))
                            }
                            verticalPull.drag(distance.coerceAtLeast(0f))
                        }
                    },
                    onRelease = { collapsed, velocity ->
                        collapseDragStart = null
                        verticalPull.release(velocity)
                        collapseReleaseVelocity = islandSwipeProgressVelocity(velocity, swipeTravelPx(expandedHeight))
                        val progress = collapseDragProgress
                        if (!collapsed && progress != null) {
                            collapseDragReturn?.cancel()
                            collapseDragReturn = gestureScope.launch {
                                Animatable(progress).animateTo(1f, LarpMotion.islandSettleSpring(), initialVelocity = collapseReleaseVelocity) {
                                    collapseDragProgress = value
                                }
                                collapseDragProgress = null
                            }
                        }
                    },
                )
                .graphicsLayer {
                    // Carry the compact surface's feedback through the start of the morph.
                    val compactFeedback = compactAlpha * (1f - handoff)
                    // Blend the extra pressed size with the shell geometry, independently of the content fade.
                    val pressWeight = (1f - expansion) * (1f - handoff)
                    val pressScaleX = 1f + (compactPressScale.scaleX - 1f) * pressWeight * startWidth.toPx() / size.width.coerceAtLeast(1f)
                    val pressScaleY = 1f + (compactPressScale.scaleY - 1f) * pressWeight * startHeight.toPx() / size.height.coerceAtLeast(1f)
                    val stretch = compactStretch * compactFeedback
                    val rawProgress = rawMorphProgress
                    val overshoot = (rawProgress - rawProgress.coerceIn(0f, 1f)).coerceIn(-0.035f, 0.16f)
                    val positiveOvershoot = overshoot.coerceAtLeast(0f)
                    val shellScaleX = pressScaleX * (1f + easeMorphDistance(positiveOvershoot.coerceAtMost(0.045f), 0.012f) * 0.65f)
                    val shellScaleY = pressScaleY * (1f + easeMorphDistance(positiveOvershoot, 0.02f) * 0.62f)
                    val swipeScaleX = 1f + kotlin.math.abs(stretch) * if (fromTinyDot) 0.22f else 0.18f
                    val swipeCrossY = incompressibleCrossAxisScale(swipeScaleX, coupling = 0.28f)
                    scaleX = shellScaleX * swipeScaleX
                    scaleY = shellScaleY * swipeCrossY
                    val shellLeft = (drawWindowWidthPx - size.width) / 2f + currentOffsetX.toPx()
                    val cameraPivotX = ((cutoutInfo.centerX - shellLeft) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    // A secondary bubble grows around itself. The camera can be
                    // completely outside its bounds, which would shift the held art.
                    val pressPivotX = if (compactIsSecondary && positiveOvershoot == 0f) 0.5f else cameraPivotX
                    val edgeExtension = edgeGap.toPx() * attachment
                    if (surfaceEdge != null) compositingStrategy = CompositingStrategy.ModulateAlpha
                    transformOrigin = when (surfaceEdge) {
                        CutoutEdge.TOP -> TransformOrigin(pressPivotX, -edgeExtension / size.height.coerceAtLeast(1f))
                        CutoutEdge.BOTTOM -> TransformOrigin(pressPivotX, 1f + edgeExtension / size.height.coerceAtLeast(1f))
                        CutoutEdge.LEFT -> TransformOrigin(-edgeExtension / size.width.coerceAtLeast(1f), 0.5f)
                        CutoutEdge.RIGHT -> TransformOrigin(1f + edgeExtension / size.width.coerceAtLeast(1f), 0.5f)
                        null -> when {
                            stretch > 0.01f -> TransformOrigin(0f, 0.5f)
                            stretch < -0.01f -> TransformOrigin(1f, 0.5f)
                            positiveOvershoot > 0f && !isLandscape -> TransformOrigin(cameraPivotX, 0f)
                            positiveOvershoot > 0f -> TransformOrigin(if (cutoutInfo.centerX < drawWindowWidthPx / 2f) 0f else 1f, 0.5f)
                            !isLandscape -> TransformOrigin(pressPivotX, 0.5f)
                            else -> TransformOrigin.Center
                        }
                    }
                    alpha = when {
                        // During a pull the live row only draws its foreground.
                        // Own its shell from the first frame, even before measurement.
                        swipeDownOnly -> if (expansion > 0f || ownsCompactShell) 1f else 0f
                        isExpanded || returnFrame != null -> 1f
                        else -> expansion
                    }
                }
                .then(if (expandedType == IslandType.MEDIA) Modifier.expandedMusicBounce(mediaInfo, expansion) else Modifier)
                .then(
                    if (attachedEdge == null) {
                        Modifier
                            .islandOutline(
                                containerShape, currentCornerRadius,
                                {
                                    val fade = if (compactIsSecondary && expandedType == IslandType.MEDIA) {
                                        minOf(compactAlpha, 1f - expansion)
                                    } else 1f - expansion
                                    compactOutlineVisibility.value * fade
                                },
                                enabled = expansion < 1f && outlineColor != Color.Unspecified,
                                color = outlineColor,
                            )
                            .then(
                                if (useBackdropBlur) Modifier
                                else Modifier.shadow(currentElevation, containerShape, clip = false),
                            )
                    } else Modifier,
                ),
        ) {
            ExpandedIslandBackdrop(
                shape = containerShape, color = backgroundColor.copy(alpha = backgroundAlpha),
                region = BackdropBlurRegion.EXPANDED,
                mode = if (showBackdrop && !useStationaryBlur) blurMode else BackdropBlurMode.OFF,
                radiusPx = backdropRadiusPx,
                cornerRadius = blurCorner,
                edge = surfaceEdge, attachment = attachment,
            )
            if (expandedType != IslandType.CUSTOM) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(containerShape)
                        .graphicsLayer { alpha = expandedAlpha },
                ) {
                    when (expandedType) {
                        IslandType.MEDIA -> {
                            val background by OverlayPreferences.musicExpandedBackgroundFlow.collectAsState()
                            val artworkPosition by OverlayPreferences.expandedArtworkPositionFlow.collectAsState()
                            val artworkAbove = artworkPosition == OverlayPreferences.ExpandedArtworkPosition.ABOVE
                            val showDominantGlow by OverlayPreferences.showExpandedDominantColorGlowFlow.collectAsState()
                            val glowSides by OverlayPreferences.expandedGlowSidesFlow.collectAsState()
                            val style = background.artworkStyle
                            val animateArtwork = !reducedMotion && style != ExpandedBackgroundStyle.NONE &&
                                style != ExpandedBackgroundStyle.PARTICLES
                            AnimatedContent(
                                targetState = mediaInfo,
                                // Crop a stable, full-size blur instead of laying out and blurring
                                // a differently sized image on every frame of the shell animation.
                                modifier = Modifier.wrapContentSize(unbounded = true).requiredSize(expandedWidth, expandedHeight),
                                contentKey = { Triple(it.activeSessionIndex, it.playerPackageName, if (animateArtwork) it.albumArt else null) },
                                transitionSpec = {
                                    if (initialState.activeSessionIndex != targetState.activeSessionIndex ||
                                        initialState.playerPackageName != targetState.playerPackageName
                                    ) {
                                        mediaSessionTransitionSpec()
                                    } else {
                                        // Only opaque full-size artwork can completely cover the old layer.
                                        val coversOld = targetState.albumArt != null && !hasTranslucentBackground &&
                                            (style == ExpandedBackgroundStyle.FULL_BACKGROUND ||
                                                style == ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND)
                                        val exit = if (coversOld) ExitTransition.KeepUntilTransitionsFinished else fadeOut(LarpMotion.fade(250))
                                        (fadeIn(LarpMotion.fade(250)) togetherWith exit).apply { targetContentZIndex = 1f }
                                    }
                                },
                                label = "media_session_bg_slide",
                            ) { sessionMedia ->
                                ExpandedImageBackground(
                                    bitmap = sessionMedia.albumArt,
                                    particleColor = musicArtworkColors(sessionMedia).primary,
                                    style = style,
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
                            if (notificationActivity != null && activitySettings.ambientGlow) {
                                val animatedActivityGlow by animateIslandColor(
                                    targetColor = slotAccent,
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
                                    accent = Color.White,
                                    packageName = pkg,
                                )
                            },
                        )
                    } else Modifier,
                ),
                contentAlignment = Alignment.Center,
            ) {
                val keepCompactElements = textMotion != null || elementMotions.isNotEmpty()
                val keepExpandedElements = (elementMotions.isNotEmpty() || textMotion != null) && (isExpanded || expansion > 0f)
                if (!swipeDownOnly && (compactAlpha > 0.01f || artworkMotion != null || keepCompactElements)) {
                    IslandTextMotionBox(
                        textMotion = textMotion?.compact,
                        chronometer = sharedChronometer,
                        gather = compactGather,
                        modifier = Modifier
                            .requiredSize(startWidth, startHeight)
                            .graphicsLayer {
                                // Keep shared elements recordable even when their host has faded.
                                alpha = if (artworkMotion?.isMoving == true || textMotion?.isInFlight == true ||
                                    elementMotions.any { it.isMoving }) compactAlpha.coerceAtLeast(0.01f) else compactAlpha
                                renderEffect = if (compactAlpha > 0f) contentBlur.motionBlur(1f - compactAlpha) else null
                            }
                            .artworkContainer(artworkMotion?.compact)
                            .elementMotionContainer(compactElementAnchors),
                    ) {
                        if (compactIsSecondary) {
                            SecondaryDotContent(
                                type = expandedType,
                                bubbleWidth = startWidth,
                                bubbleHeight = startHeight,
                                bubbleThickness = secondaryBubbleThickness,
                                isMiniPill = compactLayout.isMiniPill,
                                isLandscape = isLandscape,
                                notificationActivity = notificationActivity,
                                mediaInfo = mediaInfo,
                                notificationActivityStatus = sharedChronometer.takeIf { notificationActivity?.concurrentStatuses.isNullOrEmpty() }
                                    ?: notificationActivityStatus,
                                flashlightStatus = flashlightStatus,
                                artworkAnchor = artworkMotion?.compact,
                                visualizerAnchor = visualizerMotion?.compact,
                                iconAnchor = iconMotion?.compact,
                                progressAnchor = progressMotion?.compact,
                                customIsland = customIsland,
                            )
                        } else {
                            IslandCompactContent(
                                type = expandedType, flashlightStatus = flashlightStatus,
                                media = mediaInfo, activity = notificationActivity,
                                diameter = cutoutDiameterDp, landscape = isLandscape,
                                cutoutSpan = compactLayout.cutoutSpanDp?.dp ?: cutoutDiameterDp,
                                wingPlacement = compactLayout.wingPlacement,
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

                if (expandedAlpha > 0.01f || (hasContentDrivenHeight && isExpanded) ||
                    (expandedType == IslandType.CUSTOM && isInteractive) || keepExpandedElements || artworkMotion != null
                ) {
                    val expandedContentSize = if (hasContentDrivenHeight) {
                        Modifier.requiredWidth(expandedWidth)
                            .wrapContentHeight(unbounded = true)
                            .heightIn(max = if (expandedType == IslandType.CUSTOM) maxCustomHeight else maxMediaHeight)
                    } else Modifier.requiredSize(expandedWidth, expandedHeight)
                    val expandedPosition = if (anchorExpandedContent) {
                        Modifier.align(Alignment.TopCenter).wrapContentSize(Alignment.TopCenter, unbounded = true)
                    } else Modifier
                    IslandTextMotionBox(
                        textMotion = textMotion?.expanded,
                        topAligned = anchorExpandedContent,
                        chronometer = sharedChronometer,
                        gather = expandedGather,
                        centerShiftY = if (anchorExpandedContent) with(density) { (currentHeight - expandedHeight).toPx() / 2f } else 0f,
                        modifier = expandedPosition.then(expandedContentSize)
                            .graphicsLayer {
                                alpha = if (artworkMotion?.isMoving == true || textMotion?.isInFlight == true ||
                                    elementMotions.any { it.isMoving }) expandedAlpha.coerceAtLeast(0.01f) else expandedAlpha
                                val dragBlur = verticalPullBlurFraction(
                                    verticalPx = verticalPull.pixels,
                                    maxVerticalPx = verticalPull.maxTravelPx,
                                )
                                renderEffect = if (expandedAlpha > 0f) contentBlur.motionBlur(maxOf(1f - expandedAlpha, dragBlur)) else null
                            }
                            .artworkContainer(artworkMotion?.expanded, topAligned = anchorExpandedContent)
                            .elementMotionContainer(expandedElementAnchors, topAligned = anchorExpandedContent),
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
                                    interactive = isExpanded && !dismissPanelOpen,
                                    onRequestKeyboardFocus = onRequestKeyboardFocus,
                                    pagerState = pageState,
                                    onCampfireLaunch = onCollapse,
                                    campfireSearch = campfireSearch,
                                    campfireViewport = campfireViewport?.let { viewport -> rememberUpdatedState(viewport) },
                                    modifier = Modifier.onSizeChanged { size ->
                                        val height = with(density) { size.height.toDp() }
                                        measuredCustomHeight = height
                                        // Publish both measurements together to avoid a frame
                                        // using the new card height and the old pull distance.
                                        if (isInteractive) onPullTravelMeasured?.invoke(swipeTravelPx(height))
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
                                        providerLive = isExpanded && expansion >= .999f && !resizing && !dismissPanelOpen && stationary,
                                        modifier = Modifier.padding(
                                            top = if (attachedEdge == CutoutEdge.BOTTOM) handleHeight else 0.dp,
                                            bottom = if (attachedEdge != CutoutEdge.BOTTOM) handleHeight else 0.dp),
                                        cardWidth = cardWidth,
                                        onCollapse = onCollapse,
                                        onAppLaunched = { pkg ->
                                            launchFromExpanded(
                                                accent = slotAccent,
                                                iconBitmap = notificationActivity.appIcon,
                                                packageName = pkg,
                                            )
                                        },
                                        topContentInset = expandedCutoutClearanceDp,
                                        spanIconLeftOfCutout = spanActivityIconLeftOfCutout,
                                        iconAnchor = iconMotion?.expanded,
                                        progressAnchor = progressMotion?.expanded,
                                        drawAmbientGlow = false,
                                        panel = activityPanel,
                                        artwork = activityArtwork,
                                        onRevealActions = revealActivityActions,
                                        actionPull = verticalPull,
                                        actionsReveal = inlineActionsReveal,
                                        actionsEnabled = isExpanded && activityActionsOpen,
                                        onActionsHeightChanged = { measuredInlineActionsHeight = it },
                                        onRequestKeyboardFocus = onRequestKeyboardFocus,
                                        onNotificationAction = { controlActions.performNotificationAction(context, notificationActivity.key, it) },
                                        onOpenMuteOptions = openActivityMuteOptions,
                                        onCloseMuteOptions = { activityPanel = ExpandedActivityPanel.NONE },
                                    )
                                    if (resizeKey != null) {
                                        val fromBottom = attachedEdge == CutoutEdge.BOTTOM
                                        CardResizeHandle(
                                            modifier = Modifier.align(if (fromBottom) Alignment.TopCenter else Alignment.BottomCenter).islandSpread(),
                                            current = ((cardHeight - handleHeight) - with(density) { measuredInlineActionsHeight.toDp() } * inlineActionsReveal).value,
                                            limit = (activityMaxHeight - handleHeight).value,
                                            inverted = fromBottom,
                                            onDrag = { resizing = true; savedHeight = it },
                                            onCommit = { height ->
                                                resizing = false
                                                savedHeight = height
                                                heightPrefs.edit().putFloat(resizeKey, height).apply()
                                            },
                                        )
                                    }
                                }
                            }
                            IslandType.FLASHLIGHT -> {
                                ExpandedFlashlightContent(
                                    topContentInset = expandedCutoutClearanceDp,
                                    iconAnchor = iconMotion?.expanded,
                                    progressAnchor = progressMotion?.expanded,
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
                                    // Changing shell bounds should update the launch origin without
                                    // invalidating all of the player's controls.
                                    val launchMusic by rememberUpdatedState {
                                        launchFromExpanded(
                                            accent = slotAccent,
                                            iconBitmap = sessionMedia.albumArt,
                                            packageName = sessionMedia.playerPackageName ?: sessionMedia.controller?.packageName,
                                        )
                                    }
                                    val openMusicFromExpanded = remember(context, sessionMedia) {
                                        { if (openPlayerApp(context, sessionMedia)) launchMusic() }
                                    }
                                    Column(Modifier.onSizeChanged { size ->
                                        if (isCurrentTarget) measuredMediaHeight = with(density) { size.height.toDp() }
                                    }) {
                                        ExpandedIslandContent(
                                            mediaInfo = sessionMedia,
                                            lyrics = if (isCurrentTarget && !detachedLyrics) lyrics else null,
                                            lyricsPosition = lyricsPosition,
                                            cutoutDiameterDp = cutoutDiameterDp,
                                            isExpanded = isExpanded,
                                            onCollapse = onCollapse,
                                            cardWidth = expandedWidth,
                                            cutoutCenterX = mediaCutoutCenterX,
                                            cutoutCenterY = mediaCutoutCenterY,
                                            topContentInset = expandedCutoutClearanceDp,
                                            artworkAnchor = artworkMotion?.expanded.takeIf { isCurrentTarget },
                                            visualizerAnchor = visualizerMotion?.expanded,
                                            showAlbumArt = showExpandedAlbumArt,
                                            elementVisibility = expandedElementVisibility,
                                            cameraCoverStyle = cameraCoverStyle,
                                            backgroundOpacity = backgroundOpacity,
                                            onAlbumArtClick = openMusicFromExpanded,
                                            onTrackInfoClick = openMusicFromExpanded,
                                            expandedCutoutSpan = expandedCutoutSpan,
                                            drawBackground = false,
                                            drawCameraCover = false,
                                        )
                                    }
                                }
                            }
                        }

                    }
                }
                if (artworkMotion != null && artwork != null) {
                    TravelingArtwork(
                        bitmap = remember(artwork) { artwork.asImageBitmap() },
                        motion = artworkMotion,
                        path = elementPath,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                if (compactIsSecondary && expandedType == IslandType.MEDIA && compactAlpha > 0f) {
                    SecondaryMusicGlow(mediaInfo, isLandscape, Modifier.matchParentSize(), visibility = compactAlpha)
                }
                if (textMotion != null) TravelingIslandText(textMotion, elementPath, Modifier.matchParentSize())
                for (motion in elementMotions) {
                    TravelingIslandElement(motion, elementPath, Modifier.matchParentSize())
                }
            }
        }
    }

    // This separate composable lambda keeps per-frame updates out of the player
    // setup, activity measurements, gesture registration and touch bounds above.
    val movingLayers: @Composable BoxScope.() -> Unit = {
        val progress = expansion
        if (campfireProgress != null) SideEffect { campfireProgress.floatValue = progress }
        val frame = SurfaceFrame(progress, contentExpansion)
        if (expandedType == IslandType.MEDIA || campfireSearch != null || (dismissIsland != null && dismissOffset > 0.5.dp)) {
            frame.CompanionCards()
        }
        frame.Shell()
    }
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = if (flushSide == null) Alignment.TopCenter else AbsoluteAlignment.TopLeft,
        content = movingLayers,
    )
}

// Keep action registration independent of the frame-by-frame shell geometry.
@Composable
private fun ExpandedIslandActions(
    expandedType: IslandType,
    customName: String?,
    isPlaying: Boolean,
    notificationActivity: NotificationActivityInfo?,
    activityPanel: ExpandedActivityPanel,
    activityActionsOpen: Boolean,
    onCollapse: () -> Unit,
    dismissIsland: (() -> Unit)?,
    revealActivityActions: (() -> Unit)?,
    openActivityMuteOptions: (() -> Unit)?,
    onClosePanel: () -> Unit,
) {
    val context = LocalContext.current
    val controlActions = LocalIslandControlFeedback.current
    val flashlightControlsAvailable = controlActions != null && expandedType == IslandType.FLASHLIGHT
    val maxStrength = if (flashlightControlsAvailable) FlashlightController.maxStrength.collectAsState().value else 1
    val accessibilityActions = buildList {
        add(CustomAccessibilityAction("Collapse island") { onCollapse(); true })
        if (dismissIsland != null) {
            add(CustomAccessibilityAction("Dismiss") { dismissIsland(); true })
        }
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
                onClosePanel()
                true
            })
        }
        if (activityActionsOpen) {
            add(CustomAccessibilityAction("Hide actions") {
                onClosePanel()
                true
            })
        }
        if (activityActionsOpen && notificationActivity != null) {
            notificationActivity.actions.distinctBy { it.title }.take(4).forEach { action ->
                add(CustomAccessibilityAction(action.title) {
                    controlActions.performNotificationAction(context, notificationActivity.key, action)
                    true
                })
            }
        }
        if (flashlightControlsAvailable) {
            add(CustomAccessibilityAction("Toggle flashlight") { controlActions.toggleFlashlight(); true })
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
            add(CustomAccessibilityAction(if (isPlaying) "Pause" else "Play") {
                controlActions.togglePlayback()
                true
            })
            add(CustomAccessibilityAction("Next track") { MediaPlaybackState.skipNext(); true })
            add(CustomAccessibilityAction("Previous track") { MediaPlaybackState.skipPrevious(); true })
        }
    }
    RegisterIslandAccessibility(
        owner = ExpandedIslandAccessibilityOwner,
        description = "Expanded ${islandAccessibilityName(expandedType, customName)}",
        actions = accessibilityActions,
    )
}
