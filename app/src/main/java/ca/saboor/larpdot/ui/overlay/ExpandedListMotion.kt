package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

/**
 * Input follows the requested mode immediately. Geometry follows the same clock as the window.
 * The lookahead pass measures the destination with the very same content, including the user's
 * actual control sizes, font scale and wrapping. The visible pass can then reverse at any frame.
 */
internal class ListMotion(
    val morph: ExpandedListMorph?,
    val ambient: Boolean,
    val blackWithOutline: Boolean,
) {
    val destinationRows = mutableMapOf<String, Int>()
    val showControls get() = !ambient || morph != null

    fun stackHeight(keys: List<String>, limit: Int, padding: Int): Int {
        var height = 2 * padding
        // Only count the current keys. A long list with unmeasured rows fills its viewport.
        for (key in keys) {
            height += destinationRows[key] ?: return limit
            if (height >= limit) return limit
        }
        return height
    }

    fun progress(lookahead: Boolean): Float = when {
        !lookahead && morph != null -> morph.progress.value
        ambient -> 1f
        else -> 0f
    }
}

internal val LocalListMotion = compositionLocalOf<ListMotion?> { null }
internal val LocalListCardHeight = compositionLocalOf<ListElementSize?> { null }

internal val isAmbientListAtRest: Boolean
    @Composable get() = LocalListMotion.current?.let { it.ambient && it.morph == null } == true

internal val listControlsVisible: Boolean
    @Composable get() = LocalListMotion.current?.showControls ?: (LocalAmbientTime.current == null)

private object LockControl

// Rows shared with read-only content (for example a progress bar beside a skip button)
// can reach the inner content's minimum height early. Keep the slot moving until the end.
@Composable
internal fun Modifier.listRowMotion(controlsOnly: Boolean = false): Modifier {
    val motion = LocalListMotion.current ?: return this
    val heights = remember { ListElementSize() }
    val base = if (controlsOnly) layoutId(LockControl) else this
    return base.layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val height = heights.resolve(motion, isLookingAhead, child.height)
        layout(child.width, height) { child.place(0, (height - child.height) / 2) }
    }
}

// A disappearing button must release both its width and its contribution to the row height.
// Vertical groups keep the full width so that their children never wrap as they close.
@Composable
internal fun Modifier.listControlMotion(horizontal: Boolean = false): Modifier {
    val motion = LocalListMotion.current ?: return this
    val base = if (motion.ambient) clearAndSetSemantics {} else this
    return base.layoutId(LockControl).listSlotScale(motion, horizontal)
}

internal fun Modifier.listSlotScale(motion: ListMotion, horizontal: Boolean = false, onAod: Boolean = false): Modifier {
    if (motion.morph == null) return this
    return layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val p = motion.progress(isLookingAhead)
        val scale = if (onAod) p else 1f - p
        val width = if (horizontal) constraints.constrainWidth((child.width * scale).roundToInt()) else child.width
        val height = constraints.constrainHeight((child.height * scale).roundToInt())
        layout(width, height) {
            if (scale > 0f) child.placeWithLayer((width - child.width) / 2, (height - child.height) / 2) {
                scaleX = scale
                scaleY = scale
            }
        }
    }
}

// Only the decorations change opacity. Normal AOD backgrounds become opaque, while
// black outlined cards shed the artwork and glow without dimming their text.
@Composable
internal fun Modifier.listDecorationMotion(opacity: Float = 1f): Modifier {
    val motion = LocalListMotion.current
    val morph = motion?.morph
    if (morph != null && motion.blackWithOutline) {
        val heights = LocalListCardHeight.current
        // The AOD endpoint is solid black. Keep the blurred lock-screen artwork
        // in one layer and crop it inside the moving shell as it disappears.
        return layout { measurable, constraints ->
            val lockHeight = heights?.destination(false)
            val fixed = !isLookingAhead && lockHeight != null && lockHeight > 0 &&
                constraints.hasFixedWidth && constraints.hasFixedHeight
            val layer = measurable.measure(if (fixed) Constraints.fixed(morph.lock.width, lockHeight) else constraints)
            val width = constraints.constrainWidth(layer.width)
            val height = constraints.constrainHeight(layer.height)
            val scale = if (fixed) maxOf(width.toFloat() / layer.width, height.toFloat() / layer.height) else 1f
            layout(width, height) {
                layer.placeWithLayer((width - layer.width) / 2, (height - layer.height) / 2) {
                    scaleX = scale
                    scaleY = scale
                    alpha = opacity * (1f - morph.progress.value)
                }
            }
        }
    }
    if (opacity == 1f) return this
    return graphicsLayer {
        alpha = if (morph == null) opacity else lerp(opacity, 1f, morph.progress.value)
    }
}

@Composable
internal fun Modifier.listControlGap(horizontal: Boolean = false): Modifier {
    val motion = LocalListMotion.current?.takeIf { it.morph != null } ?: return this
    return layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val p = motion.progress(isLookingAhead)
        val width = if (horizontal) lerp(child.width, 0, p) else child.width
        val height = if (horizontal) child.height else lerp(child.height, 0, p)
        layout(width, height) { child.place(0, 0) }
    }
}

/** Keep one gap between surviving rows, even when the first or several adjacent rows are controls. */
@Composable
internal fun ListControlColumn(modifier: Modifier, spacing: Dp, content: @Composable () -> Unit) {
    val motion = LocalListMotion.current
    if (motion == null) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) { content() }
        return
    }
    Layout(content, modifier) { children, constraints ->
        val gap = spacing.roundToPx()
        val closingGap = if (children.any { it.layoutId == LockControl }) {
            lerp(gap, 0, motion.progress(isLookingAhead))
        } else gap
        var seenPersistent = false
        var height = 0
        var width = 0
        val tops = IntArray(children.size)
        // The parent clips the animated slot. Give the controls their natural height
        // so a moving sibling doesn't cause every button and label to remeasure.
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val places = children.mapIndexed { index, child ->
            val control = child.layoutId == LockControl
            if (index > 0) height += if (control || !seenPersistent) closingGap else gap
            if (!control) seenPersistent = true
            tops[index] = height
            child.measure(loose).also {
                height += it.height
                width = maxOf(width, it.width)
            }
        }
        layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
            places.forEachIndexed { i, child -> child.placeRelative(0, tops[i]) }
        }
    }
}

// Non-snapshot bookkeeping. Only the animation clock invalidates an in-flight measurement.
internal class ListElementSize {
    private var lock: Int? = null
    private var ambient: Int? = null

    fun resolve(motion: ListMotion?, lookahead: Boolean, measured: Int): Int {
        if (motion == null) return measured
        if (motion.morph == null) {
            lock = measured.takeUnless { motion.ambient }
            ambient = measured.takeIf { motion.ambient }
            return measured
        }
        if (lookahead) {
            if (motion.ambient) ambient = measured else lock = measured
            return measured
        }
        return current(motion.morph) ?: measured
    }

    fun current(morph: ExpandedListMorph): Int? =
        lock?.let { from -> ambient?.let { to -> if (from == to) from else lerp(from, to, morph.progress.value) } }

    fun destination(onAod: Boolean): Int? = if (onAod) ambient else lock

    fun size(motion: ListMotion?, lookahead: Boolean): Int? {
        if (motion == null) return null
        val from = lock ?: return ambient
        val to = ambient ?: return from
        return lerp(from, to, motion.progress(lookahead))
    }
}
