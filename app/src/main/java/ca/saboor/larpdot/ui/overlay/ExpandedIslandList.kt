package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.CustomComponentKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandSources
import ca.saboor.larpdot.service.CustomIslandTapAction
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.CustomNotification
import ca.saboor.larpdot.service.ExpandedListBounds
import ca.saboor.larpdot.service.ExpandedListLayout
import ca.saboor.larpdot.service.LockScreenNotificationPolicy
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.BackdropBlurMode
import ca.saboor.larpdot.service.resolveSources
import ca.saboor.larpdot.service.runTapAction
import ca.saboor.larpdot.service.visibleInExpandedList
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Resolve custom placeholders against the same privacy-filtered snapshot as the list.
internal val LocalLockedIslandSources = compositionLocalOf<CustomIslandSources?> { null }

// Share one low-frequency clock across all visible ambient timers and call cards.
internal val LocalAmbientTime = compositionLocalOf<Long?> { null }

internal fun expandedListScreenSize(context: Context): IntSize {
    val metrics = context.resources.displayMetrics
    val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds
    } else null
    return IntSize(bounds?.width() ?: metrics.widthPixels, bounds?.height() ?: metrics.heightPixels)
}

/** Keep the window stationary while Compose moves the cards between display modes. */
internal class ExpandedListMorph(
    val lock: ExpandedListBounds,
    val ambient: ExpandedListBounds,
    val lockBottom: Boolean,
    val ambientBottom: Boolean,
    start: Float,
    sourceHeight: Int? = null,
) {
    val progress = Animatable(start)
    val area = IntRect(
        minOf(lock.left, ambient.left), minOf(lock.top, ambient.top),
        maxOf(lock.left + lock.width, ambient.left + ambient.width),
        maxOf(lock.top + lock.height, ambient.top + ambient.height),
    )
    // When only the ambient inset changes, the normal window already covers
    // the whole path and can accept lock screen input immediately on wake.
    val inPlace = lock == ambient && !lockBottom && !ambientBottom

    // Keep both endpoints for the lifetime of the move, including reversals. AOD
    // omits controls and may show fewer cards than the lock screen. The window
    // itself covers the union and no longer tells us either stack's height.
    private var lockStackHeight = sourceHeight.takeIf { start == 0f }
    private var ambientStackHeight = sourceHeight.takeIf { start == 1f }

    fun measuredStack(ambient: Boolean, content: Int, padding: Int) {
        if (ambient) ambientStackHeight = content + 2 * padding else lockStackHeight = content
    }

    fun lockHeight(content: Int) = minOf(lockStackHeight ?: content, lock.height)

    fun ambientHeight(content: Int, padding: Int) =
        (minOf(ambientStackHeight ?: (content + 2 * padding), ambient.height) - 2 * padding).coerceAtLeast(0)

    fun durationMillis(target: Float): Int {
        // Identical settings still have to travel the ambient inset and burn-in drift.
        val base = if (inPlace) 160 else 420
        val remaining = abs(target - progress.value).coerceIn(0f, 1f)
        return (LarpMotion.scaleIslandDuration(base) * sqrt(remaining)).roundToInt()
    }
}

internal fun expandedListMorph(context: Context, start: Float, sourceHeight: Int?): ExpandedListMorph {
    val screen = expandedListScreenSize(context)
    val density = context.resources.displayMetrics.density
    val lock = OverlayPreferences.getExpandedListLayout(context, false)
    val ambient = OverlayPreferences.getExpandedListLayout(context, true)
    val from = lock.bounds(screen.width, screen.height, density)
    val to = ambient.bounds(screen.width, screen.height, density)
    return ExpandedListMorph(from, to, lock.anchorBottom, ambient.anchorBottom, start, sourceHeight)
}

internal fun expandedListWindowParams(
    context: Context, type: Int, ambient: Boolean, morph: ExpandedListMorph? = null,
): WindowManager.LayoutParams {
    val screen = expandedListScreenSize(context)
    val layout = OverlayPreferences.getExpandedListLayout(context, ambient)
    val bounds = layout.bounds(screen.width, screen.height, context.resources.displayMetrics.density)
    val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    val area = morph?.takeUnless { it.inPlace }?.area
    return createOverlayWindowParams(
        width = area?.width ?: bounds.width,
        height = area?.height ?: WindowManager.LayoutParams.WRAP_CONTENT,
        windowType = type,
        flags = if (ambient || area != null) flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else flags,
        x = area?.left ?: bounds.left,
        y = area?.top ?: bounds.edgeOffset,
    ).apply {
        // Compose already moves the cards in screen coordinates. A second WindowManager
        // animation would slide the whole surface when we switch to or from the union bounds.
        if (Build.VERSION.SDK_INT >= 34) setCanPlayMoveAnimation(false)
        // Let WindowManager keep the chosen edge fixed as WRAP_CONTENT changes height.
        if (area == null && layout.anchorBottom) gravity = (gravity and Gravity.HORIZONTAL_GRAVITY_MASK) or Gravity.BOTTOM
    }
}

// Report the unclipped list height to the positioning layout, even when only part is visible.
private val StackHeight = HorizontalAlignmentLine(::maxOf)
private val ambientInset = 4.dp

private fun Modifier.listViewport(
    bounds: ExpandedListBounds, ambient: Boolean, shift: Int, morph: ExpandedListMorph?, effects: Modifier,
): Modifier {
    if (morph == null) return layout { measurable, constraints ->
        val padding = if (ambient) ambientInset.roundToPx() else 0
        val drift = if (ambient) 3.dp.roundToPx() else 0
        val cards = measurable.measure(Constraints.fixedWidth((constraints.maxWidth - 2 * padding).coerceAtLeast(1)).copy(
            maxHeight = (minOf(bounds.height, constraints.maxHeight) - 2 * padding).coerceAtLeast(0),
        ))
        layout(constraints.maxWidth, cards.height + 2 * padding) {
            cards.place(padding + if (shift < 2) drift else -drift, padding + if (shift % 2 == 0) drift else -drift)
        }
    }.then(effects)

    return layout { measurable, _ ->
        val padding = ambientInset.roundToPx()
        val drift = 3.dp.roundToPx()
        val lock = morph.lock
        val aod = morph.ambient
        val aodWidth = aod.width - 2 * padding
        val aodHeight = aod.height - 2 * padding
        val viewport = measurable.measure(Constraints.fixedWidth(if (ambient) aodWidth else lock.width).copy(
            maxHeight = maxOf(lock.height, aodHeight),
        ))
        // Resolve the two anchors independently. Multiplying an interpolated height by
        // an interpolated anchor makes a short stack overshoot and then reverse direction.
        val height = viewport[StackHeight]
        val lockY = lock.top + if (morph.lockBottom) lock.height - morph.lockHeight(height) else 0
        val aodY = aod.top + padding + (if (shift % 2 == 0) drift else -drift) +
            if (morph.ambientBottom) aodHeight - morph.ambientHeight(height, padding) else 0
        val aodX = aod.left + padding + if (shift < 2) drift else -drift
        val heightPx = if (morph.inPlace) {
            viewport.height + lerp(0, 2 * padding, morph.progress.value)
        } else morph.area.height
        layout(morph.area.width, heightPx) {
            val p = morph.progress.value
            viewport.placeWithLayer(lerp(lock.left, aodX, p) - morph.area.left, lerp(lockY, aodY, p) - morph.area.top) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = lerp(lock.width.toFloat(), aodWidth.toFloat(), p) / viewport.width
            }
        }
    }.then(effects).clipToBounds().layout { measurable, constraints ->
        // Keep the expensive card contents at a stable measurement during motion. Only
        // the viewport clip and layer placement change on each frame.
        val cards = measurable.measure(constraints)
        val padding = ambientInset.roundToPx()
        morph.measuredStack(ambient, cards.height, padding)
        val lockHeight = morph.lockHeight(cards.height)
        val aodHeight = morph.ambientHeight(cards.height, padding)
        val visibleHeight = lerp(lockHeight, aodHeight, morph.progress.value)
        layout(cards.width, visibleHeight, mapOf(StackHeight to cards.height)) { cards.place(0, 0) }
    }
}

@Composable
internal fun ExpandedIslandList(
    stack: IslandStack<IslandSlot>,
    media: MediaTrackInfo,
    activities: List<NotificationActivityInfo>,
    currentActivity: NotificationActivityInfo?,
    customIslands: List<CustomIsland>,
    notifications: Map<String, CustomNotification>,
    policy: LockScreenNotificationPolicy,
    ambient: Boolean,
    cornerRadiusPx: Float,
    layout: ExpandedListLayout = OverlayPreferences.expandedListLayoutFlow(ambient).collectAsState().value,
    preview: Boolean = false,
    morph: ExpandedListMorph? = null,
    onLastCardExit: ((Boolean) -> Unit)? = null,
    onDismiss: ((IslandSlot, CustomIslandSources?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val screen = remember(context, LocalConfiguration.current) { expandedListScreenSize(context) }
    val density = LocalDensity.current
    val bounds = layout.bounds(screen.width, screen.height, density.density)
    val customById = remember(customIslands, ambient) {
        customIslands.associate { it.id to if (ambient) it.ambientContent() else it }
    }
    val cards = remember(stack, layout.maxCards, customById) {
        val visible = stack.ordered.filter { item ->
            item.content.customIslandId?.let { customById[it]?.hasExpandedContent == true } ?: true
        }
        if (layout.maxCards == 0) visible else visible.take(layout.maxCards)
    }
    val interactive = !ambient && !preview
    val animate = (!ambient || preview) && !LocalIslandReducedMotion.current
    val animateList = interactive && animate && morph == null
    val empty = cards.isEmpty()
    if (empty && !animateList) return
    val reveal = remember { Animatable(if (animateList) 0f else 1f) }
    // Let LazyColumn finish drawing the departing rows without retaining their data or controls.
    if (empty) {
        val gone by remember { derivedStateOf { reveal.value == 0f } }
        if (gone) return
        DisposableEffect(Unit) {
            onLastCardExit?.invoke(true)
            onDispose { onLastCardExit?.invoke(false) }
        }
    }
    val state = rememberLazyListState()
    val outlined = ambient && layout.blackWithOutline
    val tintOutline = outlined && OverlayPreferences.tintIslandOutlineFlow.collectAsState().value
    // A layout handoff is already visible. Never restart the initial fade on wake.
    LaunchedEffect(animateList, empty) {
        when {
            !animateList -> reveal.snapTo(1f)
            empty -> reveal.animateTo(0f, LarpMotion.islandVisibility(190))
            reveal.value != 1f -> reveal.animateTo(1f, LarpMotion.islandPresentSpring())
        }
    }
    val visibility = if (animateList) {
        Modifier.graphicsLayer {
            alpha = reveal.value.coerceIn(0f, 1f)
            translationY = (1f - reveal.value) * (if (layout.anchorBottom) 12.dp else (-12).dp).toPx()
        }
    } else Modifier
    val activitiesByKey = remember(activities) { activities.associateBy { it.key } }
    val preferredRadius by OverlayPreferences.islandCornerRadius.collectAsState()
    val radius = expandedIslandCornerRadius(preferredRadius, cornerRadiusPx / density.density).dp
    val squircle = rememberExpandedSquircleEnabled()
    val shape = remember(radius, squircle, density) { density.expandedCardShape(radius, rounded = !squircle) }
    val opacity = if (ambient) 1f else rememberExpandedBackgroundOpacity()
    val blurRadius by OverlayPreferences.backdropBlurRadius.collectAsState()
    val blurMode = if (!ambient && !preview && opacity < 1f) rememberActiveBackdropBlurMode() else BackdropBlurMode.OFF
    val host = LocalIslandBackdropBlurHost.current
    val screenWidth = with(density) { screen.width.toDp() }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val shift = (now / 60_000L % 4).toInt()
    if (ambient && !preview) {
        // No wake lock or frame loop. Drift a few pixels and expose overflow as time permits.
        LaunchedEffect(state) {
            while (true) {
                delay(60_000L)
                now = SystemClock.elapsedRealtime()
                if (state.canScrollForward) {
                    val first = state.layoutInfo.visibleItemsInfo.firstOrNull() ?: continue
                    val remaining = first.size + first.offset
                    val viewport = state.layoutInfo.viewportSize.height
                    if (remaining > viewport) state.scrollBy(viewport.toFloat())
                    else state.scrollToItem(first.index + 1)
                } else if (state.canScrollBackward) state.scrollToItem(0)
            }
        }
    }
    CompositionLocalProvider(
        LocalAmbientTime provides now.takeIf { ambient },
        LocalIslandStill provides (ambient || preview),
        LocalIslandReducedMotion provides (ambient || preview || LocalIslandReducedMotion.current),
        LocalSessionActionIcons provides if (media.hasMedia && !ambient) rememberSessionActionIcons(media) else emptyMap(),
    ) {
        val effects = Modifier.fadeScrollEdges(state, morph != null).let { modifier ->
            if (host != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                modifier.onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) {
                    host.clipBounds = it.boundsInScreen
                }
            } else modifier
        }
        BoxWithConstraints(Modifier.listViewport(bounds, ambient, shift, morph, effects).then(visibility)) {
            val width = maxWidth
            val limit = maxHeight
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxWidth().then(
                    if (animate && morph == null) Modifier.animateContentSize(LarpMotion.islandResize()) else Modifier,
                ),
                contentPadding = PaddingValues(vertical = if (outlined) 1.dp else 0.dp),
                userScrollEnabled = interactive && !empty,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(cards, key = { it.content.activityKey?.let { key -> "activity|$key" } ?: it.id }) { item ->
                    val slot = item.content
                    val activity = activitiesByKey[slot.activityKey]
                    val custom = customById[slot.customIslandId]
                    val sources = remember(custom, media, currentActivity, activities, notifications, policy) {
                        custom?.resolveSources(media, currentActivity, activities, notifications, true, policy)
                    }
                    CompositionLocalProvider(LocalLockedIslandSources provides sources) {
                        val motion = if (animate && morph == null) Modifier.animateItem(
                            fadeInSpec = LarpMotion.islandVisibility(200),
                            placementSpec = LarpMotion.islandResize(),
                            fadeOutSpec = LarpMotion.islandVisibility(140),
                        ) else Modifier
                        val targetColor = if (outlined) Color.Black else rememberExpandedIslandColor(
                            slot.type, media, activity, custom,
                        ).copy(alpha = islandBackgroundAlpha(opacity, 1f))
                        val color = if (animate) animateIslandColor(targetColor).value else targetColor
                        val edge = when {
                            outlined -> Modifier.islandOutline(
                                shape, radius, { 1f },
                                color = rememberSlotOutlineColor(slot.type, tintOutline, media, activity, custom),
                            )
                            ambient || opacity < 1f -> Modifier
                            else -> Modifier.shadow(12.dp, shape, clip = false)
                        }
                        val pager = if (interactive && custom != null && custom.extraPages.isNotEmpty()) {
                            rememberPagerState { custom.extraPages.size + 1 }
                        } else null
                        ExpandedListRow(
                            slot, width, color, motion, edge, pager,
                            onDismiss = if (interactive && onDismiss != null) ({ onDismiss(slot, sources) }) else null,
                        ) {
                            ExpandedIslandBackdrop(
                                shape = shape, color = color,
                                region = remember { BackdropBlurRegion(item.id) }, mode = blurMode,
                                radiusPx = with(density) { blurRadius.dp.toPx() }, cornerRadius = radius,
                            )
                            Box(Modifier.fillMaxWidth().clip(shape)) {
                                val notification = activity?.takeIf { it.hasBackingNotification && it.visibleInExpandedList(notifications, policy) }
                                    ?.let { notifications[it.key] }
                                ExpandedListCard(
                                    slot.type, media, activity, notification, custom,
                                    screenWidth, width, limit, shape, ambient, preview,
                                    drawBackground = !outlined, backgroundOpacity = opacity,
                                    pager = pager,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedListCard(
    type: IslandType,
    media: MediaTrackInfo,
    activity: NotificationActivityInfo?,
    notification: CustomNotification?,
    custom: CustomIsland?,
    screenWidth: Dp,
    width: Dp,
    limit: Dp,
    shape: Shape,
    ambient: Boolean,
    preview: Boolean,
    drawBackground: Boolean,
    backgroundOpacity: Float,
    pager: PagerState?,
) {
    val context = LocalContext.current
    val interactive = !ambient && !preview
    when (type) {
        IslandType.MEDIA -> {
            val openPlayer = {
                if (interactive) NotificationActionUnlock.run(context) { openPlayerApp(context, media) }
            }
            ExpandedIslandContent(
                // In the lock screen list horizontal swipes belong to the row. Keep the transport buttons.
                mediaInfo = media, isExpanded = false, onCollapse = openPlayer,
                onAlbumArtClick = openPlayer, onTrackInfoClick = openPlayer,
                onAudioOutputClick = {
                    if (interactive) AudioOutputTracker.openOutputSwitcher(context, media.playerPackageName)
                },
                cardWidth = width, cutoutDiameterDp = 0.dp,
                cutoutCenterX = width / 2, cutoutCenterY = 0.dp,
                drawCameraCover = false, backgroundShape = shape,
                drawBackground = drawBackground, backgroundOpacity = backgroundOpacity,
                bpmPulseEnabled = !ambient && OverlayPreferences.expandedBpmPulseEnabledFlow.collectAsState().value,
                showProgressSquiggles = !ambient && OverlayPreferences.showProgressSquigglesFlow.collectAsState().value,
            )
        }
        IslandType.FLASHLIGHT -> {
            val orientation by OverlayPreferences.flashlightOrientationFlow.collectAsState()
            val beam by OverlayPreferences.flashlightBeamStyleFlow.collectAsState()
            val size = expandedFlashlightCardSize(
                orientation == OverlayPreferences.FlashlightOrientation.HORIZONTAL, beam, screenWidth, width, limit,
            )
            ExpandedFlashlightContent(
                modifier = Modifier.fillMaxWidth().height(size.height), backgroundShape = shape,
                onBackgroundClick = if (interactive && beam == OverlayPreferences.FlashlightBeamStyle.SLIDER) {
                    { FlashlightController.toggleFlashlight() }
                } else null,
                drawAmbientGlow = drawBackground,
            )
        }
        IslandType.NOTIFICATION_ACTIVITY -> if (activity != null) {
            fun openAfterUnlock() {
                if (interactive) NotificationActionUnlock.run(context) {
                    NotificationActivityState.eligibleActivities.value.firstOrNull { it.key == activity.key }
                        ?.let { openExpandedActivity(context, it) }
                }
            }
            val artwork = rememberActivityArtwork(notification, activity.kind == NotificationActivityKind.LIVE_UPDATE)
            val ambientNotification = notification?.takeIf { ambient && it.customContentView != null }
            // The read-only layout can be shorter than the app's original action-bearing view.
            val cardModifier = if (ambientNotification != null) {
                Modifier.fillMaxWidth().heightIn(max = limit)
            } else {
                val size = expandedActivitySize(
                    activity, width, limit, 0.dp, 0.dp, artwork = artwork, preview = preview, fillWidth = true,
                )
                Modifier.size(size)
            }
            ExpandedNotificationActivityContent(
                activity, width, modifier = cardModifier.then(
                    if (interactive && activity.kind == NotificationActivityKind.GLANCE) {
                        Modifier.clickable(onClick = ::openAfterUnlock)
                    } else Modifier,
                ),
                artwork = artwork, ambientNotification = ambientNotification,
                backgroundShape = shape, preview = preview, drawAmbientGlow = drawBackground,
                onCardClick = ::openAfterUnlock,
            )
        }
        IslandType.CUSTOM -> if (custom != null) {
            val widths = rememberCustomExpandedWidths(custom, width, 0.dp, fillWidth = true)
            val sources = LocalLockedIslandSources.current
            val tap = remember(interactive, custom, sources, context) {
                if (interactive && sources != null) custom.lockScreenTap(context, sources) else null
            }
            ExpandedCustomIslandContent(
                island = custom, topInset = 0.dp, interactive = interactive, allowScrolling = !ambient,
                pagerState = pager,
                modifier = Modifier.fillMaxWidth().heightIn(max = limit).then(
                    if (tap != null) Modifier.clickable(onClick = tap) else Modifier,
                ),
                leftWingWidth = widths.leftWing, rightWingWidth = widths.rightWing,
                contentBelowWings = widths.contentBelowWings, backgroundShape = shape,
                drawBackground = drawBackground, backgroundOpacity = backgroundOpacity,
            )
        }
    }
}

// An ambient card can't switch pages. Show the first page with readable content.
private fun CustomIsland.ambientContent(): CustomIsland {
    val readable = components.filterNot { it.kind == CustomComponentKind.BUTTONS }
    val page = pageIds.firstOrNull { id -> readable.any { it.pageId == id } }
    return copy(components = readable.filter { it.pageId == page }, extraPages = emptyList())
}

private fun CustomIsland.lockScreenTap(context: Context, sources: CustomIslandSources): (() -> Unit)? {
    if (tapAction == CustomIslandTapAction.NONE) return null
    // The card is already expanded. Its default tap opens the source it actually displays.
    val action: () -> Unit = when {
        tapAction != CustomIslandTapAction.EXPAND -> {
            { runTapAction(context, expand = {}, displayedSources = sources) }
        }
        sources.notification != null -> {
            { NotificationActivityState.open(context, sources.notification.packageName, sources.notification.contentIntent) }
        }
        sources.activity != null -> {
            { openExpandedActivity(context, sources.activity) }
        }
        visibility == CustomIslandVisibility.CONDITIONAL && condition == CustomIslandCondition.MUSIC -> {
            { openPlayerApp(context, sources.media) }
        }
        else -> {
            val app = associatedAppPackage { CustomIslandWidgets.info(it)?.provider?.packageName } ?: return null
            { NotificationActivityState.openApp(context, app) }
        }
    }
    return { NotificationActionUnlock.run(context, action) }
}

@Composable
private fun ExpandedListRow(
    slot: IslandSlot,
    width: Dp,
    color: Color,
    modifier: Modifier,
    edge: Modifier,
    pager: PagerState?,
    onDismiss: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val enabled = onDismiss != null
    var open by remember(enabled) { mutableStateOf(false) }
    var pull by remember(enabled) { mutableStateOf<Float?>(null) }
    var velocity by remember(enabled) { mutableFloatStateOf(0f) }
    val panelWidth = islandDismissWidth(width)
    val travel = with(LocalDensity.current) { (panelWidth + islandDismissGap).toPx() }
    val reveal = if (enabled) rememberIslandPanelReveal(open, pull, travel, velocity).coerceIn(0f, 1f) else 0f
    val dismiss: () -> Unit = {
        open = false
        onDismiss?.invoke()
    }
    val gestures = if (enabled) {
        val label = stringResource(R.string.island_dismiss)
        val lastPage = pager == null || pager.settledPage == pager.pageCount - 1
        Modifier.islandSideSwipe(
            identity = slot,
            onSwipeLeft = if (!open && lastPage) ({ open = true }) else null,
            onSwipeRight = if (open) ({ open = false }) else null,
            // Let seek bars and flashlight sliders claim drags that start on the control.
            prioritizeOverVerticalScroll = slot.type == IslandType.CUSTOM || slot.type == IslandType.NOTIFICATION_ACTIVITY,
            passUnsupportedDirection = true,
            onPull = { pull = it?.let { distance -> -distance } },
            onRelease = { velocity = -it; pull = null },
        ).semantics { customActions = listOf(CustomAccessibilityAction(label) { dismiss(); true }) }
    } else Modifier
    Box(modifier.fillMaxWidth().then(gestures)) {
        Box(
            Modifier.fillMaxWidth().absoluteOffset { IntOffset(-(travel * reveal).roundToInt(), 0) }
                .then(edge).testTag("expanded-list-card"),
        ) { content() }
        if (reveal > 0f) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                ExpandedIslandDismissPanel(
                    backgroundColor = color, enabled = open, onDismiss = dismiss,
                    modifier = Modifier.width(panelWidth).graphicsLayer {
                        alpha = reveal
                        translationX = travel * (1f - reveal)
                    },
                )
            }
        }
    }
}

internal val expandedListFadeDepth = 24.dp

private fun Modifier.fadeScrollEdges(state: LazyListState, moving: Boolean): Modifier = graphicsLayer {
    compositingStrategy = if (moving || state.canScrollBackward || state.canScrollForward) {
        CompositingStrategy.Offscreen
    } else CompositingStrategy.Auto
}.drawWithCache {
    val depth = minOf(expandedListFadeDepth.toPx(), size.height / 3f).coerceAtLeast(1f)
    val top = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), endY = depth)
    val bottom = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = size.height - depth)
    onDrawWithContent {
        drawContent()
        // Ramp the mask in over the first few pixels of travel instead of popping it on.
        if (state.canScrollBackward) {
            val amount = if (state.firstVisibleItemIndex > 0) 1f else state.firstVisibleItemScrollOffset / depth
            drawRect(top, alpha = amount.coerceIn(0f, 1f), blendMode = BlendMode.DstOut)
        }
        if (moving || state.canScrollForward) {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            val amount = if (last != null && last.index == info.totalItemsCount - 1) {
                (last.offset + last.size + info.afterContentPadding - size.height) / depth
            } else 1f
            drawRect(bottom, alpha = amount.coerceIn(0f, 1f), blendMode = BlendMode.DstOut)
        }
    }
}
