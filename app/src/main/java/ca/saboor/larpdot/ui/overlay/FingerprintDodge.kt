package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.service.ExpandedListBounds
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal val LocalFingerprintSensor = compositionLocalOf<IntRect?> { null }

// Tell the vertical dodge which part of a card already fits its own content.
// These lines describe the whole slot, even while it is clear of the reader.
// Basing them on the shortened track would feed the dodge back into itself.
private val ProgressTop = HorizontalAlignmentLine(::minOf)
private val ProgressBottom = HorizontalAlignmentLine(::maxOf)

/** Unobstructed pixels at either end of a row, in layout direction. */
internal data class FingerprintSpace(val start: Int, val end: Int)

internal fun fingerprintSpace(
    sensor: IntRect, row: IntRect, clearance: Int, rtl: Boolean = false,
): FingerprintSpace? {
    val radius = sensor.width / 2 + clearance
    val dy = sensor.center.y - sensor.center.y.coerceIn(row.top, row.bottom)
    if (abs(dy) >= radius) return null
    // Use the widest chord touching the row, including the touch target of a seek bar.
    val dx = ceil(sqrt(radius.toDouble() * radius - dy.toDouble() * dy)).toInt()
    val left = (sensor.center.x - dx - row.left).coerceAtLeast(0)
    val right = (row.right - sensor.center.x - dx).coerceAtLeast(0)
    if (left >= row.width || right >= row.width) return null
    return if (rtl) FingerprintSpace(right, left) else FingerprintSpace(left, right)
}

internal data class FingerprintObstacle(
    val x: Int, val y: Int, val radius: Int, val space: FingerprintSpace,
) {
    fun covers(left: Int, top: Int, width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        val dx = x - x.coerceIn(left, left + width)
        val dy = y - y.coerceIn(top, top + height)
        return dx * dx + dy * dy < radius * radius
    }
}

internal class FingerprintRow(sensor: IntRect, clearance: Int, rtl: Boolean) {
    var obstacle by mutableStateOf<FingerprintObstacle?>(null)
        private set

    // Observe the full row, never the shortened bar. A scroll or a move of the
    // window only remeasures its contents when the available spans actually change.
    val modifier = Modifier.onLayoutRectChanged(0, 0) {
        val bounds = it.boundsInScreen
        obstacle = fingerprintSpace(sensor, bounds, clearance, rtl)?.let { space ->
            val x = if (rtl) bounds.right - sensor.center.x else sensor.center.x - bounds.left
            FingerprintObstacle(x, sensor.center.y - bounds.top, sensor.width / 2 + clearance, space)
        }
    }.layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        layout(child.width, child.height, mapOf(ProgressTop to 0, ProgressBottom to child.height)) {
            child.place(0, 0)
        }
    }
}

@Composable
internal fun rememberFingerprintRow(): FingerprintRow? {
    val sensor = LocalFingerprintSensor.current ?: return null
    val clearance = with(LocalDensity.current) { 4.dp.roundToPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return remember(sensor, clearance, rtl) { FingerprintRow(sensor, clearance, rtl) }
}

/** A progress indicator is continuous, so keep its whole range on one side of the reader. */
@Composable
internal fun Modifier.fitFingerprintProgress(): Modifier {
    val row = rememberFingerprintRow() ?: return this
    return then(row.modifier).layout { measurable, constraints ->
        val space = row.obstacle?.space
        val width = constraints.maxWidth
        val available = if (space == null) width else maxOf(space.start, space.end).coerceAtMost(width)
        val child = measurable.measure(constraints.copy(minWidth = available, maxWidth = available))
        layout(width, child.height) {
            child.placeRelative(if (space != null && space.end > space.start) width - available else 0, 0)
        }
    }
}

// The lock screen and AOD can show different text at different positions.
// Keep their measured adjustments across a power-button transition or reversal.
internal class FingerprintOffsets {
    var lock by mutableIntStateOf(0)
    var ambient by mutableIntStateOf(0)
}

// Offsets are always measured from the saved anchor, never from the previous
// dodge. Otherwise the list would oscillate as soon as the text was clear.
internal fun fingerprintListOffset(
    sensor: IntRect,
    viewport: IntRect,
    text: List<IntRange>,
    minTop: Int,
    maxBottom: Int,
    clearance: Int,
): Int {
    val dx = sensor.center.x - sensor.center.x.coerceIn(viewport.left, viewport.right)
    val radius = sensor.width / 2 + clearance
    if (abs(dx) >= radius) return 0
    val dy = ceil(sqrt((radius.toDouble() * radius - dx.toDouble() * dx))).toInt()
    val top = sensor.center.y - dy - viewport.top
    val bottom = sensor.center.y + dy - viewport.top
    if (top >= viewport.height || bottom <= 0 || text.none { it.first < bottom && it.last > top }) return 0

    // The overlap is piecewise linear. Its minimum is at a text edge, a
    // screen limit or zero. Prefer the smallest movement when several fit.
    val travel = 2 * radius
    val low = maxOf(-travel, minTop - viewport.top).coerceAtMost(0)
    val high = minOf(travel, maxBottom - viewport.bottom).coerceAtLeast(0)
    fun covered(offset: Int) = text.sumOf {
        (minOf(bottom, it.last + offset) - maxOf(top, it.first + offset)).coerceAtLeast(0)
    }
    var best = 0
    var overlap = covered(0)
    fun consider(candidate: Int) {
        val offset = candidate.coerceIn(low, high)
        val score = covered(offset)
        if (score < overlap || score == overlap && abs(offset) < abs(best)) {
            best = offset
            overlap = score
        }
    }
    for (line in text) {
        consider(top - line.last)
        consider(bottom - line.first)
    }
    return best
}

internal class FingerprintRows {
    val lines = mutableStateMapOf<String, List<IntRange>>()

    @Composable
    fun measure(scope: LookaheadScope, key: String, notificationContent: Boolean): Modifier {
        DisposableEffect(key) { onDispose { lines.remove(key) } }
        val density = LocalDensity.current
        val ascent = with(density) { 18.sp.roundToPx() }
        val descent = with(density) { 6.sp.roundToPx() }
        val gap = with(density) { 12.dp.roundToPx() }
        return Modifier.onGloballyPositioned { current ->
            // The destination baselines stay fixed as controls and padding collapse.
            val row = with(scope) { current.toLookaheadCoordinates() }
            val first = row[FirstBaseline]
            val last = row[LastBaseline]
            // RemoteViews and AOD notification snapshots may render text without
            // publishing Compose baselines. Protect that content as a single block.
            lines[key] = when {
                first != AlignmentLine.Unspecified && last >= first -> {
                    val top = (first - ascent).coerceAtLeast(0)
                    val bottom = (last + descent).coerceAtMost(row.size.height)
                    val start = row[ProgressTop]
                    val end = row[ProgressBottom]
                    if (start == AlignmentLine.Unspecified || last < start || first > end) listOf(top..bottom)
                    else buildList {
                        if (first < start) add(top..maxOf(first + descent, start - gap))
                        if (last > end) add(minOf(last - ascent, end + gap)..bottom)
                    }
                }
                notificationContent -> listOf(0..row.size.height)
                else -> emptyList()
            }
        }
    }
}

@Composable
internal fun rememberFingerprintRows(
    state: LazyListState,
    screen: IntSize,
    bounds: ExpandedListBounds,
    sensor: IntRect?,
    anchorBottom: Boolean,
    ambient: Boolean,
    morph: ExpandedListMorph?,
    onOffset: (Int) -> Unit,
): FingerprintRows? {
    val report by rememberUpdatedState(onOffset)
    val area = IntRect(bounds.left, bounds.top, bounds.left + bounds.width, bounds.top + bounds.height)
    if (sensor == null || !sensor.overlaps(area)) {
        SideEffect { report(0) }
        return null
    }
    val rows = remember { FingerprintRows() }
    val density = LocalDensity.current
    val animate by rememberUpdatedState(!ambient && morph == null && !LocalIslandReducedMotion.current)
    LaunchedEffect(state, sensor, bounds, anchorBottom, ambient, density, screen, morph) {
        val padding = with(density) { if (ambient) 4.dp.roundToPx() else 0 }
        val clearance = with(density) { (if (ambient) 7.dp else 4.dp).roundToPx() }
        val topLimit = (screen.height * .04f).roundToInt()
        val bottomLimit = if (anchorBottom) screen.height else
            screen.height - maxOf(with(density) { 40.dp.roundToPx() }, (screen.height * .07f).roundToInt())
        var position: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>? = null
        snapshotFlow {
            if (state.isScrollInProgress) return@snapshotFlow null
            val info = state.layoutInfo
            // Evaluate the final text positions. Following the shrinking control
            // rows on each frame would move the fingerprint dodge back and forth.
            val height = morph?.contentHeight(ambient, padding) ?: info.viewportSize.height
            if (height <= 0) return@snapshotFlow null
            val y = if (anchorBottom) bounds.top + bounds.height - height - padding else bounds.top + padding
            val viewport = IntRect(bounds.left + padding, y, bounds.left + bounds.width - padding, y + height)
            var adjustment = 0
            val text = ArrayList<IntRange>(info.visibleItemsInfo.size)
            for (item in info.visibleItemsInfo) {
                val lines = rows.lines[item.key] ?: return@snapshotFlow null
                val delta = morph?.heightAdjustments?.get(item.key) ?: 0
                val offset = item.offset + (morph?.destinationPadding ?: info.beforeContentPadding) + adjustment
                adjustment += delta
                for (line in lines) {
                    val top = maxOf(0, offset + line.first)
                    val bottom = minOf(height, offset + minOf(line.last, item.size + delta))
                    if (top < bottom) text += top..bottom
                }
            }
            fingerprintListOffset(sensor, viewport, text, topLimit + padding, bottomLimit - padding, clearance)
        }.collectLatest { offset ->
            // A drag interrupts any adjustment. On release, start from the
            // current position and leave the list's own scroll state untouched.
            if (offset == null) return@collectLatest
            val current = position
            when {
                current == null -> {
                    position = Animatable(offset.toFloat())
                    report(offset)
                }
                animate -> current.animateTo(offset.toFloat(), tween(160)) { report(value.roundToInt()) }
                else -> {
                    current.snapTo(offset.toFloat())
                    report(offset)
                }
            }
        }
    }
    return rows
}
