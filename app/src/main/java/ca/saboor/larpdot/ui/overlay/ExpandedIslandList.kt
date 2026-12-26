package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.Surface
import android.view.WindowManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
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
import ca.saboor.larpdot.service.resolveSources
import ca.saboor.larpdot.service.runTapAction
import ca.saboor.larpdot.service.visibleInExpandedList
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

/** Keep a shared bottom anchor, or move the cards within the two layouts' combined bounds. */
internal class ExpandedListMorph(
    val lock: ExpandedListBounds,
    val ambient: ExpandedListBounds,
    val lockBottom: Boolean,
    val ambientBottom: Boolean,
    start: Float,
    sourceHeight: Int? = null,
    val offsets: FingerprintOffsets = FingerprintOffsets(),
    private val screenHeight: Int = Int.MAX_VALUE,
    val lockLayout: ExpandedListLayout? = null,
    val ambientLayout: ExpandedListLayout? = null,
    private val sameBounds: Boolean = lock == ambient,
) {
    val progress = Animatable(start)
    val bottomAnchored = lockBottom && ambientBottom
    val heightAdjustments = mutableMapOf<String, Int>()
    var destinationPadding = 0

    // A newly measured destination may dodge the reader differently. Only
    // reserve the union of the two real positions, even during a reversal.
    val area: IntRect
        get() {
            val lockY = lock.top + offsets.lock
            val ambientY = ambient.top + offsets.ambient
            return IntRect(
                minOf(lock.left, ambient.left), minOf(lockY, ambientY),
                maxOf(lock.left + lock.width, ambient.left + ambient.width),
                minOf(screenHeight, maxOf(lockY + lock.height, ambientY + ambient.height)),
            )
        }
    // An unchanged anchor can accept input immediately on wake.
    val inPlace get() = sameBounds && !lockBottom && !ambientBottom && offsets.lock == offsets.ambient

    // Keep both endpoints for the lifetime of the move, including reversals. AOD
    // omits controls and may show fewer cards than the lock screen. The window
    // itself covers the union and no longer tells us either stack's height.
    private var lockStackHeight = sourceHeight.takeIf { start == 0f }
    private var ambientStackHeight = sourceHeight.takeIf { start == 1f }

    fun measuredStack(ambient: Boolean, content: Int, padding: Int) {
        if (ambient) ambientStackHeight = content + 2 * padding else lockStackHeight = content
    }

    fun lockHeight(content: Int) = minOf(lockStackHeight ?: content, lock.height)

    fun contentHeight(ambient: Boolean, padding: Int): Int? = if (ambient) {
        ambientStackHeight?.let { (it - 2 * padding).coerceAtLeast(0) }
    } else lockStackHeight

    fun ambientHeight(content: Int, padding: Int) =
        (minOf(ambientStackHeight ?: (content + 2 * padding), ambient.height) - 2 * padding).coerceAtLeast(0)

    fun widthAt(fraction: Float, padding: Int) =
        lerp(lock.width, (ambient.width - 2 * padding).coerceAtLeast(1), fraction)

    fun changesWidth(padding: Int) = lock.width != ambient.width - 2 * padding

    fun durationMillis(target: Float): Int {
        // Identical settings still have to travel the ambient inset and burn-in drift.
        val base = if (inPlace) 300 else 420
        val remaining = abs(target - progress.value).coerceIn(0f, 1f)
        return (LarpMotion.scaleIslandDuration(base) * sqrt(remaining)).roundToInt()
    }
}

internal fun expandedListMorph(
    context: Context, start: Float, sourceHeight: Int?, offsets: FingerprintOffsets,
): ExpandedListMorph {
    val screen = expandedListScreenSize(context)
    val density = context.resources.displayMetrics.density
    val lock = OverlayPreferences.getExpandedListLayout(context, false)
    val ambient = OverlayPreferences.getExpandedListLayout(context, true)
    val from = lock.bounds(screen.width, screen.height, density)
    val to = ambient.bounds(screen.width, screen.height, density)
    return ExpandedListMorph(from, to.withDriftSpace(density), lock.anchorBottom, ambient.anchorBottom,
        start, sourceHeight, offsets, screen.height, lock, ambient, sameBounds = from == to)
}

// The configured side margins already leave room for burn-in protection. Reserve that
// space outside the cards so matching width settings never make text wrap on sleep.
internal fun ExpandedListBounds.withDriftSpace(density: Float): ExpandedListBounds {
    val side = (ambientInset.value * density).roundToInt()
    return copy(left = left - side, width = width + 2 * side)
}

internal fun expandedListWindowParams(
    context: Context, type: Int, ambient: Boolean, morph: ExpandedListMorph? = null, offset: Int = 0,
): WindowManager.LayoutParams {
    val screen = expandedListScreenSize(context)
    val layout = OverlayPreferences.getExpandedListLayout(context, ambient)
    val density = context.resources.displayMetrics.density
    val bounds = layout.bounds(screen.width, screen.height, density).let { if (ambient) it.withDriftSpace(density) else it }
    val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    val area = morph?.area
    val moving = area?.takeUnless { morph.inPlace }
    val bottom = morph?.bottomAnchored ?: layout.anchorBottom
    return createOverlayWindowParams(
        width = area?.width ?: bounds.width,
        height = if (moving != null && !bottom) moving.height else WindowManager.LayoutParams.WRAP_CONTENT,
        windowType = type,
        flags = if (ambient || moving != null) flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else flags,
        x = area?.left ?: bounds.left,
        y = when {
            moving == null -> (bounds.edgeOffset + if (bottom) -offset else offset).coerceAtLeast(0)
            bottom -> screen.height - moving.bottom
            else -> moving.top
        },
    ).apply {
        // Compose already moves the cards in screen coordinates. A second WindowManager
        // animation would slide the whole surface when we switch to or from the union bounds.
        if (Build.VERSION.SDK_INT >= 34) {
            setCanPlayMoveAnimation(false)
            // Android 14+ accepts a content rate even when it isn't a selectable display mode.
            // Leave both directions of the morph at the system rate.
            if (ambient && morph == null) preferredRefreshRate = 1f
        }
        // Let WindowManager keep the chosen edge fixed as WRAP_CONTENT changes height.
        if (bottom) gravity = (gravity and Gravity.HORIZONTAL_GRAVITY_MASK) or Gravity.BOTTOM
    }
}

internal val ambientInset = 4.dp

@Composable
private fun Modifier.animateListHeight(bottom: Boolean, limit: Int): Modifier {
    if (!bottom) return animateContentSize(LarpMotion.islandResize())
    // A bottom window moves when its height changes. Start resizing from the committed
    // measurement, alongside LazyColumn's item placement, so inserting a card above
    // the existing rows doesn't move them up a frame before they move back down.
    val scope = rememberCoroutineScope()
    val height = remember { Animatable(-1f, visibilityThreshold = 1f) }
    return clipToBounds().layout { measurable, constraints ->
        // WindowManager can remeasure at the intermediate WRAP_CONTENT height.
        // Measure the destination against the configured viewport on every pass.
        val child = measurable.measure(constraints.copy(maxHeight = limit))
        val h = if (isLookingAhead || height.value < 0f) child.height else height.value.roundToInt()
        layout(child.width, h.coerceIn(constraints.minHeight, constraints.maxHeight)) { child.place(0, 0) }
    }.onSizeChanged { size ->
        scope.launch {
            if (height.value < 0f) height.snapTo(size.height.toFloat())
            else height.animateTo(size.height.toFloat(), LarpMotion.islandResize())
        }
    }
}

private fun Modifier.listViewport(
    bounds: ExpandedListBounds, ambient: Boolean, shift: Int, motion: ListMotion, targetKeys: List<String>, effects: Modifier,
): Modifier {
    val morph = motion.morph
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
        val aodHeight = (aod.height - 2 * padding).coerceAtLeast(0)
        val p = morph.progress.value
        val viewport = measurable.measure(Constraints.fixedWidth(morph.widthAt(p, padding)).copy(
            maxHeight = maxOf(lock.height, aodHeight),
        ))
        val area = morph.area
        val aodX = aod.left + padding + if (shift < 2) drift else -drift
        val x = lerp(lock.left, aodX, p) - area.left
        val aodInset = padding + if (shift % 2 == 0) drift else -drift
        val height = morph.contentHeight(ambient, padding) ?: viewport.height
        val lockY = lock.top + morph.offsets.lock +
            if (morph.lockBottom) lock.height - morph.lockHeight(height) else 0
        val aodY = aod.top + morph.offsets.ambient +
            if (morph.ambientBottom) aodHeight - morph.ambientHeight(height, padding) else 0
        // For two bottom anchors, reserve just the union of the measured stacks. The
        // same buffer fits both endpoints without growing to the configured height
        // limit or asking WindowManager to resize the surface on every frame.
        val top = if (morph.bottomAnchored) minOf(lockY, aodY) else area.top
        val heightPx = if (morph.inPlace) viewport.height + lerp(0, 2 * padding, p) else area.bottom - top
        layout(area.width, heightPx) {
            viewport.place(x, lerp(lockY, aodY + aodInset, p) - top)
        }
    }.then(effects).clipToBounds().layout { measurable, constraints ->
        val padding = ambientInset.roundToPx()
        val extent = lerp(morph.lock.height, morph.ambient.height - 2 * padding, morph.progress.value)
        val stackWidth = maxOf(morph.lock.width, morph.ambient.width - 2 * padding)
        val cards = measurable.measure(Constraints.fixedWidth(stackWidth).copy(maxHeight = extent.coerceAtLeast(0)))
        morph.destinationPadding = if (ambient && motion.blackWithOutline) 1.dp.roundToPx() else 0
        val limit = if (ambient) morph.ambient.height - 2 * padding else morph.lock.height
        val destination = motion.stackHeight(targetKeys, limit, morph.destinationPadding)
        morph.measuredStack(ambient, destination, padding)
        val lockHeight = morph.lockHeight(cards.height)
        val aodHeight = morph.ambientHeight(cards.height, padding)
        val visibleHeight = lerp(lockHeight, aodHeight, morph.progress.value)
        layout(constraints.maxWidth, visibleHeight) { cards.place(0, 0) }
    }
}

private val IslandCandidate<IslandSlot>.rowKey get() = content.activityKey?.let { "activity|$it" } ?: id

// A card can be excluded by an independent display limit, or consist entirely of buttons.
// Retain its key until its own slot and the gap adjoining it have closed.
private data class ListCard(
    val item: IslandCandidate<IslandSlot>,
    val lock: Boolean,
    val ambient: Boolean,
    val lockGap: Boolean,
    val ambientGap: Boolean,
) {
    val key get() = item.rowKey

    fun slot(motion: ListMotion, heights: ListElementSize): Modifier {
        val morph = motion.morph
        if (morph == null) {
            val gap = if (motion.ambient) ambientGap else lockGap
            return if (gap) Modifier.padding(bottom = 8.dp) else Modifier
        }
        val target = if (motion.ambient) ambient else lock
        val input = if (target) Modifier else Modifier.clearAndSetSemantics {}
        return input.layout { measurable, constraints ->
            val padding = ambientInset.roundToPx()
            val p = if (lock && ambient && lockGap == ambientGap && !morph.changesWidth(padding)) 0f
                else morph.progress.value
            val width = morph.widthAt(p, padding)
            val child = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
            val fraction = when {
                !lock -> p
                !ambient -> 1f - p
                else -> 1f
            }
            val lockSpace = if (lockGap) 8.dp.roundToPx() else 0
            val ambientSpace = if (ambientGap) 8.dp.roundToPx() else 0
            val visible = (child.height * fraction).roundToInt()
            val height = visible + lerp(lockSpace, ambientSpace, p)
            val end = if (target) {
                (heights.destination(motion.ambient) ?: child.height) + if (motion.ambient) ambientSpace else lockSpace
            } else 0
            if (target) motion.destinationRows[key] = end
            morph.heightAdjustments[key] = end - height
            layout(constraints.maxWidth, height) {
                if (fraction == 1f) child.place(0, 0)
                else if (fraction > 0f) child.placeWithLayer(0, (visible - child.height) / 2) {
                    scaleX = fraction
                    scaleY = fraction
                }
            }
        }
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
    state: LazyListState = rememberLazyListState(),
    onFingerprintOffset: ((Int) -> Unit)? = null,
    onLastCardExit: ((Boolean) -> Unit)? = null,
    onDismiss: ((IslandSlot, CustomIslandSources?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val screen = remember(context, LocalConfiguration.current) { expandedListScreenSize(context) }
    val density = LocalDensity.current
    val bounds = layout.bounds(screen.width, screen.height, density.density).let {
        if (ambient) it.withDriftSpace(density.density) else it
    }
    val opening by OverlayPreferences.fingerprintOpeningFlow.collectAsState()
    val sensor = if (!preview && Build.VERSION.SDK_INT >= 33 && opening.enabled) {
        opening.bounds(screen, LocalView.current.display?.rotation ?: Surface.ROTATION_0)
    } else null
    val fingerprintRows = if (onFingerprintOffset != null) {
        rememberFingerprintRows(state, screen, bounds, sensor, layout.anchorBottom, ambient, morph, onFingerprintOffset)
    } else null
    val customById = remember(customIslands) { customIslands.associateBy { it.id } }
    val ambientById = remember(customIslands) { customIslands.associate { it.id to it.ambientContent() } }
    val lockLimit = morph?.lockLayout?.maxCards ?: layout.maxCards
    val ambientLimit = morph?.ambientLayout?.maxCards ?: layout.maxCards
    // A notification arriving mid-flight must not change the route of every existing
    // card. Remember keys only. Content and lock-screen visibility always stay live.
    var pendingOrder by remember { mutableStateOf<List<String>?>(null) }
    val movingOrder = remember(morph) { morph?.let { stack.ordered.map { it.rowKey } } } ?: pendingOrder
    LaunchedEffect(morph) {
        // Restore the normal item animator before admitting new arrivals.
        pendingOrder = if (morph == null) null else movingOrder
    }
    val cards = remember(stack, lockLimit, ambientLimit, customById, ambientById, ambient, morph, movingOrder) {
        val ordered = if (movingOrder == null) stack.ordered else {
            val current = stack.ordered.associateBy { it.rowKey }
            movingOrder.mapNotNull { current[it] }
        }
        fun visible(custom: Map<String, CustomIsland>, limit: Int) = ordered.asSequence().filter { item ->
            item.content.customIslandId?.let { custom[it]?.hasExpandedContent == true } ?: true
        }.take(if (limit > 0) limit else Int.MAX_VALUE).map { it.rowKey }.toCollection(linkedSetOf())
        val lockKeys = visible(customById, lockLimit)
        val ambientKeys = visible(ambientById, ambientLimit)
        val lastLock = lockKeys.lastOrNull()
        val lastAmbient = ambientKeys.lastOrNull()
        ordered.mapNotNull { item ->
            val key = item.rowKey
            val lock = key in lockKeys
            val aod = key in ambientKeys
            val visible = if (morph != null) lock || aod else if (ambient) aod else lock
            if (visible) ListCard(item, lock, aod, lock && key != lastLock, aod && key != lastAmbient) else null
        }
    }
    val targetKeys = remember(cards, ambient, morph) {
        if (morph == null) emptyList() else cards.mapNotNull { card ->
            card.key.takeIf { if (ambient) card.ambient else card.lock }
        }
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
    val outlined = ambient && layout.blackWithOutline
    val morphOutline = when {
        morph == null -> false
        ambient -> layout.blackWithOutline
        else -> (morph.ambientLayout ?: OverlayPreferences.expandedListLayoutFlow(true).collectAsState().value).blackWithOutline
    }
    // Keep measured heights across live updates. A changed priority or title can
    // recompose the list without triggering another measure of an unchanged card.
    val listMotion = remember(morph, ambient, outlined, morphOutline) {
        ListMotion(morph, ambient, outlined || morphOutline)
    }
    val inset = remember(listMotion) {
        object : PaddingValues by PaddingValues(0.dp) {
            override fun calculateTopPadding() = if (listMotion.blackWithOutline) {
                1.dp * listMotion.progress(false)
            } else 0.dp
            override fun calculateBottomPadding() = calculateTopPadding()
        }
    }
    val tintOutline = (outlined || morphOutline) && OverlayPreferences.tintIslandOutlineFlow.collectAsState().value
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
    val squircle = rememberExpandedSquircleEnabled()
    val radius = expandedIslandCornerRadius(preferredRadius, cornerRadiusPx / density.density, squircle).dp
    val shape = remember(radius, squircle, density) { density.expandedCardShape(radius, rounded = !squircle) }
    val blurRadius by OverlayPreferences.backdropBlurRadius.collectAsState()
    // Only the window-based host can exclude cards crossing the fingerprint sensor.
    val backdrop = rememberExpandedBackdrop(
        allowBlur = listMotion.showControls && !preview,
        requireWindow = Build.VERSION.SDK_INT >= 33 && opening.enabled,
    )
    val host = if (listMotion.showControls) LocalIslandBackdropBlurHost.current else null
    val screenWidth = with(density) { screen.width.toDp() }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val morphTime = if (morph == null) null else remember(morph) {
        // Wake from the last drawn burn-in position. Keep that same endpoint
        // through reversals even when a minute boundary falls inside the move.
        if (ambient) SystemClock.elapsedRealtime() else now
    }
    val shift = ((morphTime ?: now) / 60_000L % 4).toInt()
    if (ambient && !preview) {
        // No wake lock or frame loop. Drift a few pixels and expose overflow as time permits.
        LaunchedEffect(state) {
            // A fling from the lock screen must not continue behind a read-only AOD.
            state.stopScroll()
            now = morphTime ?: SystemClock.elapsedRealtime()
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
        LocalFingerprintSensor provides sensor,
        LocalIslandStill provides (ambient || preview),
        LocalIslandReducedMotion provides ((ambient && morph == null) || preview || LocalIslandReducedMotion.current),
        // Keep the player's existing icons cached instead of decoding them on the wake frame.
        LocalSessionActionIcons provides if (media.hasMedia) rememberSessionActionIcons(media) else emptyMap(),
    ) {
        val effects = Modifier.fadeScrollEdges(state, morph != null).let { modifier ->
            if (host != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                modifier.onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) {
                    host.clipBounds = it.boundsInScreen
                }
            } else modifier
        }
        BoxWithConstraints(Modifier.then(visibility)) {
            // Hold the responsive layout choices stable. The actual constraints interpolate
            // inside the measure pass without recomposing every list item for each pixel.
            // Match listViewport's per-edge rounding. Subtracting 8 dp at once can
            // lose a pixel on every WRAP_CONTENT remeasure at fractional densities.
            val driftSpace = if (ambient) with(density) { 2 * ambientInset.roundToPx() } else 0
            val width = with(density) {
                (morph?.lock?.width ?: (constraints.maxWidth - driftSpace).coerceAtLeast(1)).toDp()
            }
            val limit = with(density) {
                val available = minOf(bounds.height, constraints.maxHeight) - driftSpace
                (morph?.lock?.height ?: available.coerceAtLeast(0)).toDp()
            }
            LazyColumn(
                state = state,
                modifier = Modifier.listViewport(bounds, ambient, shift, listMotion, targetKeys, effects).fillMaxWidth().then(
                    if (animate && morph == null) Modifier.animateListHeight(layout.anchorBottom && !preview, bounds.height)
                    else Modifier,
                ),
                contentPadding = inset,
                userScrollEnabled = interactive && !empty,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(cards, key = { it.key }) { card ->
                    val item = card.item
                    val slot = item.content
                    val activity = activitiesByKey[slot.activityKey]
                    val custom = if (!card.lock || (ambient && morph == null)) ambientById[slot.customIslandId]
                        else customById[slot.customIslandId]
                    val sources = remember(custom, media, currentActivity, activities, notifications, policy) {
                        custom?.resolveSources(media, currentActivity, activities, notifications, true, policy)
                    }
                    // Deliver the new clock to the shell and its controls in the same
                    // lazy-item composition, including the first frame after a reversal.
                    CompositionLocalProvider(LocalLockedIslandSources provides sources, LocalListMotion provides listMotion) {
                        val motion = if (animate && morph == null) Modifier.animateItem(
                            fadeInSpec = LarpMotion.islandVisibility(200),
                            placementSpec = LarpMotion.islandResize(),
                            fadeOutSpec = LarpMotion.islandVisibility(140),
                        ) else Modifier
                        val baseColor = if (outlined && morph == null) Color.Black else rememberExpandedIslandColor(
                            slot.type, media, activity, custom,
                        )
                        val region = remember { BackdropBlurRegion(item.id) }
                        val lockOpacity = backdrop.opacityFor(region)
                        val opacity = if (ambient && morph == null) 1f else lockOpacity
                        val lockColor = baseColor.copy(alpha = lockOpacity)
                        val ambientColor = if (outlined || morphOutline) Color.Black else baseColor.copy(alpha = 1f)
                        val color = when {
                            morph != null -> Color.Transparent
                            ambient -> ambientColor
                            // Change alpha immediately when a blur window moves to another card.
                            animate -> animateIslandColor(baseColor).value.copy(alpha = lockOpacity)
                            else -> lockColor
                        }
                        val shadow = if (listMotion.showControls && lockOpacity == 1f) Modifier.graphicsLayer {
                            this.shape = shape
                            shadowElevation = 12.dp.toPx() * (1f - listMotion.progress(false))
                        } else Modifier
                        val edge = if (listMotion.blackWithOutline) shadow.islandOutline(
                            shape, radius, { morph?.progress?.value ?: 1f },
                            color = rememberSlotOutlineColor(slot.type, tintOutline, media, activity, custom),
                        ) else shadow
                        val pager = if (custom != null && custom.extraPages.isNotEmpty()) {
                            rememberPagerState { custom.extraPages.size + 1 }
                        } else null
                        val trackSwipes = slot.type == IslandType.MEDIA && media.hasMedia
                        val heights = remember { ListElementSize() }
                        ExpandedListRow(
                            slot, width, activity, motion.then(card.slot(listMotion, heights)), edge, pager, heights,
                            trackSwipes = trackSwipes,
                            onDismiss = if (listMotion.showControls && !preview && onDismiss != null) ({
                                if (interactive) onDismiss(slot, sources)
                            }) else null,
                        ) {
                            ExpandedIslandBackdrop(
                                shape = shape, color = color,
                                region = region, mode = backdrop.mode,
                                radiusPx = with(density) { blurRadius.dp.toPx() }, cornerRadius = radius,
                            )
                            // Read the animation in drawing, never recompose every card per frame.
                            if (morph != null) Box(Modifier.matchParentSize().drawWithCache {
                                val outline = shape.createOutline(size, layoutDirection, this)
                                onDrawBehind {
                                    drawOutline(outline, androidx.compose.ui.graphics.lerp(lockColor, ambientColor, morph.progress.value))
                                }
                            })
                            val notification = activity?.takeIf {
                                it.hasBackingNotification && it.visibleInExpandedList(notifications, policy)
                            }?.let { notifications[it.key] }
                            ListCardBody(
                                shape, listMotion, heights, fingerprintRows, item.rowKey,
                                activity != null || sources?.notificationContentView != null,
                            ) {
                                ExpandedListCard(
                                    slot.type, media, activity, notification, custom,
                                    screenWidth, width, limit, shape, ambient, preview,
                                    drawBackground = !outlined || morph != null, backgroundOpacity = opacity,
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
private fun ListCardBody(
    shape: Shape,
    motion: ListMotion,
    heights: ListElementSize,
    fingerprintRows: FingerprintRows?,
    key: String,
    notificationContent: Boolean,
    content: @Composable () -> Unit,
) {
    val morph = motion.morph
    // The outside follows the live width. Give lookahead a stable set of constraints so it
    // only has to calculate the destination once, even when the outer shell changes every frame.
    val resize = morph != null && morph.changesWidth(with(LocalDensity.current) { ambientInset.roundToPx() })
    val viewport = if (!resize) Modifier else Modifier.layout { measurable, constraints ->
        val child = measurable.measure(constraints.copy(minWidth = morph.lock.width, maxWidth = morph.lock.width))
        layout(constraints.maxWidth, child.height) { child.place(0, 0) }
    }
    Box(Modifier.fillMaxWidth().clip(shape).then(viewport), propagateMinConstraints = true) {
        LookaheadScope {
            val measure = fingerprintRows?.measure(this, key, notificationContent) ?: Modifier
            Box(
                modifier = Modifier.layout { measurable, constraints ->
                    val width = if (resize) {
                        morph.widthAt(motion.progress(isLookingAhead), ambientInset.roundToPx())
                    } else constraints.maxWidth
                    val fixedHeight = if (!isLookingAhead && morph != null) heights.current(morph) else null
                    val body = measurable.measure(Constraints.fixedWidth(width).copy(
                        minHeight = fixedHeight ?: 0, maxHeight = fixedHeight ?: constraints.maxHeight,
                    ))
                    // A speculative lookahead can see new children before this item
                    // receives its new mode. Preserve the last displayed source height.
                    val height = if (isLookingAhead && morph == null) body.height
                        else heights.resolve(motion, isLookingAhead, body.height)
                    layout(constraints.maxWidth, height) { body.place(0, 0) }
                }.then(measure),
                propagateMinConstraints = true,
            ) {
                CompositionLocalProvider(LocalListCardHeight provides heights, content = content)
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
                mediaInfo = media, isExpanded = interactive, onCollapse = openPlayer,
                onAlbumArtClick = openPlayer, onTrackInfoClick = openPlayer,
                onAudioOutputClick = {
                    if (interactive) AudioOutputTracker.openOutputSwitcher(context, media.playerPackageName)
                },
                cardWidth = width, cutoutDiameterDp = 0.dp,
                cutoutCenterX = width / 2, cutoutCenterY = 0.dp,
                drawCameraCover = false, backgroundShape = shape,
                drawBackground = drawBackground, backgroundOpacity = backgroundOpacity,
                bpmPulseEnabled = !ambient && OverlayPreferences.expandedBpmPulseEnabledFlow.collectAsState().value,
                showProgressSquiggles = listControlsVisible && OverlayPreferences.showProgressSquigglesFlow.collectAsState().value,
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
            // Measure the actual destination, but keep the lock controls until their slots have
            // collapsed. The read-only version of a RemoteViews notification sizes itself.
            val move = LocalListMotion.current?.morph
            val targetWidth = if (ambient && move != null) with(LocalDensity.current) {
                move.widthAt(1f, ambientInset.roundToPx()).toDp()
            } else width
            val targetLimit = if (ambient && move != null) with(LocalDensity.current) {
                (move.ambient.height - 2 * ambientInset.roundToPx()).coerceAtLeast(0).toDp()
            } else limit
            val size = if (ambientNotification == null) expandedActivitySize(
                activity, targetWidth, targetLimit, 0.dp, 0.dp, artwork = artwork, preview = preview, fillWidth = true,
            ) else null
            val headerActions = if (ambient && move != null && activity.actions.isNotEmpty()) {
                expandedActivitySize(activity, width, limit, 0.dp, 0.dp, artwork = artwork, preview = preview,
                    fillWidth = true, ambient = false).actionsInHeader
            } else size?.actionsInHeader == true
            val cardModifier = if (size == null) Modifier.fillMaxWidth().heightIn(max = targetLimit)
                else Modifier.fillMaxWidth().height(size.height)
            val controls = LocalIslandControlFeedback.current
            ExpandedNotificationActivityContent(
                activity, width, modifier = cardModifier.then(
                    if (interactive && activity.kind == NotificationActivityKind.GLANCE) {
                        Modifier.clickable(onClick = ::openAfterUnlock)
                    } else Modifier,
                ),
                artwork = artwork, ambientNotification = ambientNotification,
                actionsInHeader = headerActions,
                actionsEnabled = interactive,
                onNotificationAction = { if (interactive) controls.performNotificationAction(context, activity.key, it) },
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

// Keep the selected page and its scroll position through sleep. Page dots alone
// do not count as content when deciding which cards fit on the read-only display.
private fun CustomIsland.ambientContent(): CustomIsland {
    val readable = components.filterNot { it.kind == CustomComponentKind.BUTTONS }
    return copy(components = readable, extraPages = if (readable.isEmpty()) emptyList() else extraPages)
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
    activity: NotificationActivityInfo?,
    modifier: Modifier,
    edge: Modifier,
    pager: PagerState?,
    heights: ListElementSize,
    trackSwipes: Boolean,
    onDismiss: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val motion = LocalListMotion.current
    val available = onDismiss != null
    val enabled = available && motion?.ambient != true
    var open by remember(available, trackSwipes) { mutableStateOf(false) }
    var pull by remember(available, trackSwipes) { mutableStateOf<Float?>(null) }
    var velocity by remember(available, trackSwipes) { mutableFloatStateOf(0f) }
    val panelWidth = islandDismissWidth(width)
    val travel = with(LocalDensity.current) { (panelWidth + islandDismissGap).toPx() }
    val reveal = if (available) rememberIslandPanelReveal(open, pull, travel, velocity).coerceIn(0f, 1f) else 0f
    val actions = islandSideActions(
        activity = activity.takeIf { slot.type == IslandType.NOTIFICATION_ACTIVITY },
        onDismiss = onDismiss?.let { dismiss -> { open = false; dismiss() } },
        onSilenced = { open = false },
    )
    val gestures = if (enabled) {
        val lastPage = pager == null || pager.settledPage == pager.pageCount - 1
        Modifier.islandSideSwipe(
            identity = slot,
            onSwipeLeft = if (!trackSwipes && !open && lastPage) ({ open = true }) else null,
            onSwipeRight = if (open) ({ open = false }) else null,
            // Let seek bars and flashlight sliders claim drags that start on the control.
            prioritizeOverVerticalScroll = slot.type == IslandType.CUSTOM || slot.type == IslandType.NOTIFICATION_ACTIVITY,
            passUnsupportedDirection = true,
            onPull = { pull = it?.let { distance -> -distance } },
            onRelease = { velocity = -it; pull = null },
        ).semantics { customActions = actions.map { it.accessibilityAction() } }
    } else Modifier
    Box(modifier.fillMaxWidth().then(gestures)) {
        Box(
            Modifier.fillMaxWidth().absoluteOffset {
                val visible = 1f - (motion?.progress(false) ?: 0f)
                IntOffset(-(travel * reveal * visible).roundToInt(), 0)
            }
                .then(edge).testTag("expanded-list-card"),
        ) { content() }
        if (reveal > 0f) {
            val panel = if (enabled) Modifier else Modifier.clearAndSetSemantics {}
            // Keep the same icon/label layout even when the shrinking card would
            // otherwise cross a breakpoint. Contract toward the exposed edge.
            val panelLayout = if (motion?.morph == null) Modifier else Modifier.layout { measurable, constraints ->
                val height = heights.destination(false) ?: constraints.maxHeight
                val group = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                layout(group.width, constraints.maxHeight) { group.place(0, (constraints.maxHeight - height) / 2) }
            }
            Box(panel.matchParentSize(), contentAlignment = AbsoluteAlignment.CenterRight) {
                ExpandedIslandSideActions(
                    actions = actions, enabled = open && enabled,
                    modifier = Modifier.width(panelWidth).fillMaxHeight().then(panelLayout).graphicsLayer {
                        val scale = 1f - (motion?.progress(false) ?: 0f)
                        alpha = reveal
                        transformOrigin = TransformOrigin(1f, .5f)
                        translationX = travel * (1f - reveal)
                        scaleX = scale
                        scaleY = scale
                    },
                )
            }
        }
    }
}

internal val expandedListFadeDepth = 24.dp

private fun Modifier.fadeScrollEdges(state: LazyListState, moving: Boolean): Modifier = drawWithCache {
    // Mask just the two small edge strips. A full offscreen layer would reallocate an
    // almost screen-sized texture for every new height while the list is moving.
    val depth = minOf(expandedListFadeDepth.toPx(), size.height / 3f).roundToInt().coerceAtLeast(1).toFloat()
    val top = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), endY = depth)
    val bottom = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = size.height - depth)
    val topStrip = Rect(0f, 0f, size.width, depth)
    val bottomStrip = Rect(0f, size.height - depth, size.width, size.height)
    val paint = Paint()
    onDrawWithContent {
        val start = when {
            !state.canScrollBackward -> 0f
            state.firstVisibleItemIndex > 0 -> 1f
            else -> (state.firstVisibleItemScrollOffset / depth).coerceIn(0f, 1f)
        }
        val end = if (moving || state.canScrollForward) {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            if (last != null && last.index == info.totalItemsCount - 1) {
                ((last.offset + last.size + info.afterContentPadding - size.height) / depth).coerceIn(0f, 1f)
            } else 1f
        } else 0f
        if (size.height < 2f * depth || (start == 0f && end == 0f)) {
            drawContent()
            return@onDrawWithContent
        }
        clipRect(top = if (start > 0f) depth else 0f, bottom = if (end > 0f) bottomStrip.top else size.height) {
            this@onDrawWithContent.drawContent()
        }
        fun mask(strip: Rect, brush: Brush, amount: Float) {
            clipRect(top = strip.top, bottom = strip.bottom) {
                drawContext.canvas.withSaveLayer(strip, paint) {
                    this@onDrawWithContent.drawContent()
                    drawRect(brush, alpha = amount, blendMode = BlendMode.DstOut)
                }
            }
        }
        if (start > 0f) mask(topStrip, top, start)
        if (end > 0f) mask(bottomStrip, bottom, end)
    }
}.graphicsLayer {}
