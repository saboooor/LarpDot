package ca.saboor.larpdot.ui.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import ca.saboor.larpdot.service.OverlayPreferences.ProgressTimestampPlacement
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.motionFraction
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class ProgressSlots(val x: IntArray, val widths: IntArray)

/**
 * Keep controls in playback order. The track takes the remaining space in its
 * segment. Try every boundary between controls before reducing any button size.
 */
internal fun progressSlots(
    width: Int, space: FingerprintSpace?, requested: IntArray, track: Int,
): ProgressSlots {
    val total = requested.sum()
    val start = space?.start?.coerceAtMost(width) ?: width
    val end = space?.end?.coerceAtMost(width - start) ?: 0
    var split = requested.size
    if (space != null) {
        var bestScale = -1f
        var bestTrack = -1
        var prefix = 0
        for (i in 0..requested.size) {
            val suffix = total - prefix
            val scale = minOf(1f, if (prefix > 0) start.toFloat() / prefix else 1f,
                if (suffix > 0) end.toFloat() / suffix else 1f)
            val room = if (track < i) start - prefix else end - suffix
            if (scale > bestScale || scale == bestScale && room >= bestTrack) {
                split = i
                bestScale = scale
                bestTrack = room
            }
            if (i < requested.size) prefix += requested[i]
        }
    }
    val x = IntArray(requested.size)
    val widths = requested.copyOf()
    fun fit(from: Int, limit: Int, origin: Int, available: Int) {
        if (from == limit) return
        var needed = 0
        for (i in from until limit) needed += requested[i]
        val scale = if (needed > available) available.toFloat() / needed else 1f
        var used = 0
        for (i in from until limit) {
            val before = (used * scale).roundToInt()
            used += requested[i]
            widths[i] = (used * scale).roundToInt() - before
        }
        val extra = (available - needed).coerceAtLeast(0)
        if (track in from until limit) widths[track] += extra
        var offset = origin + if (track < from) extra else 0
        for (i in from until limit) {
            x[i] = offset
            offset += widths[i]
        }
    }
    fit(0, split, 0, start)
    fit(split, requested.size, width - end, end)
    return ProgressSlots(x, widths)
}

@Composable
internal fun MusicProgressRow(
    placement: ProgressTimestampPlacement,
    padded: Boolean,
    persistentChips: Boolean,
    previous: @Composable () -> Unit,
    following: @Composable () -> Unit,
    bar: @Composable () -> Unit,
    times: @Composable () -> Unit,
    wavy: Boolean = true,
) {
    val fingerprint = rememberFingerprintRow()
    val list = LocalListMotion.current
    val sideSpace = remember { ListElementSize() }
    val waveEnabled = wavy && !LocalIslandReducedMotion.current
    Layout(
        contents = listOf(previous, bar, times, following),
        modifier = Modifier.listRowMotion().then(fingerprint?.modifier ?: Modifier),
    ) { (before, track, timestamps, after), constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val controls = (before + after).map { it.measure(loose) }
        val labels = timestamps.map { it.measure(loose) }
        val labelWidth = labels.sumOf { it.width }
        val labelHeight = labels.maxOfOrNull { it.height } ?: 0
        val controlHeight = controls.maxOfOrNull { it.height } ?: 0
        val padding = when {
            !padded -> 0
            list?.morph == null || persistentChips -> 4.dp.roundToPx()
            else -> (4.dp.toPx() * (1f - list.progress(isLookingAhead))).roundToInt()
        }
        val index = before.size
        val minimum = maxOf(64.dp.roundToPx(), labelWidth + 6.dp.roundToPx())
        val requested = IntArray(controls.size + 1) { i ->
            when {
                i < index -> controls[i].width
                i == index -> minimum + 2 * padding
                else -> controls[i - 1].width
            }
        }
        val gap = 8.dp.roundToPx()
        val below = placement == ProgressTimestampPlacement.BELOW
        val seekHeight = expandedMusicProgressHeight.roundToPx()
        val waveHeight = 12.dp.roundToPx()
        val center = maxOf(controlHeight / 2, seekHeight / 2)
        // Automatic wrapping reuses the space around the wave. Resizing a bottom-
        // anchored card here could move it in and out of the opening repeatedly.
        val height = constraints.constrainHeight(when {
            below -> center + maxOf(controlHeight - controlHeight / 2, seekHeight - seekHeight / 2 + labelHeight)
            else -> maxOf(controlHeight, seekHeight, labelHeight + waveHeight)
        })
        val controlsY = if (below) center else height / 2
        val obstacle = fingerprint?.obstacle
        val ink = if (waveEnabled && (list?.progress(isLookingAhead) ?: 0f) < 1f) waveHeight else 4.dp.roundToPx()
        val full = progressSlots(width, null, requested, index)
        // Four full waves leave a useful seek target even when actions share the row.
        val inlineSpace = labelWidth + 2 * gap
        val inlineMinimum = inlineSpace + 96.dp.roundToPx()
        fun inline(available: Int) = placement == ProgressTimestampPlacement.BESIDE && labels.isNotEmpty() &&
            available >= inlineMinimum
        fun barY(beside: Boolean) = when {
            below -> center
            beside || labels.isEmpty() -> height / 2
            else -> (height - labelHeight) / 2
        }
        fun timeY(beside: Boolean, h: Int) = if (beside) (height - h) / 2 else height - h
        fun controlSlot(i: Int) = if (i < index) i else i + 1
        // The center of a timestamp row is empty, and the visible wave is much
        // thinner than its hit area. Neither should reserve the whole strip.
        fun fullTrackY(beside: Boolean): Int? {
            val normal = barY(beside)
            if (obstacle == null) return normal
            val left = full.x[index] + padding
            val right = full.x[index] + full.widths[index] - padding
            val x = left + if (beside) labels.first().width + gap else 0
            val end = right - if (beside) labels.last().width + gap else 0
            labels.forEachIndexed { i, label ->
                val labelX = if (i == 0) left else right - label.width
                if (obstacle.covers(labelX, timeY(beside, label.height), label.width, label.height)) return null
            }
            controls.forEachIndexed { i, control ->
                val slot = controlSlot(i)
                if (obstacle.covers(full.x[slot], controlsY - control.height / 2, full.widths[slot], control.height)) return null
            }
            if (!obstacle.covers(x, normal - ink / 2, end - x, ink)) return normal
            // Allow the line to use a little spare vertical padding above the
            // reader, including the few pixels of burn-in drift on the AOD.
            val raised = obstacle.y - obstacle.radius - (ink + 1) / 2
            return raised.takeIf { !beside && abs(normal - raised) <= 4.dp.roundToPx() }
        }
        val normallyBeside = inline(full.widths[index] - 2 * padding)
        val preferredY = fullTrackY(normallyBeside)
        val wrappedY = if (preferredY == null && normallyBeside) fullTrackY(false) else null
        val space = if (preferredY != null || wrappedY != null) null else obstacle?.space
        val slots = if (space == null) full else progressSlots(width, space, requested, index)
        val inset = minOf(padding, slots.widths[index] / 4)
        // The opening already includes clearance. Only add the player's own
        // spacing on edges that still neighbor the ordinary row.
        val slotEnd = slots.x[index] + slots.widths[index]
        val start = slots.x[index] + if (space != null && slots.x[index] == width - space.end) 0 else inset
        val end = slotEnd - if (space != null && slotEnd == space.start) 0 else inset
        val available = (end - start).coerceAtLeast(1)
        val beside = wrappedY == null && inline(available)
        // Reserve the space beside the track before moving the times up into it.
        // The list's lookahead clock also runs this sequence backwards on wake.
        // An active sensor always takes precedence over interpolated positions.
        val target = if (beside) inlineSpace else 0
        val moving = sideSpace.resolve(list, isLookingAhead, target)
        val fraction = (if (obstacle == null) moving else target).toFloat() / inlineSpace
        val horizontal = motionFraction(fraction, 0f, .6f)
        val vertical = motionFraction(fraction, .5f, 1f)
        val barWidth = (available - (inlineSpace * horizontal).roundToInt()).coerceAtLeast(1)
        val barX = start + (((labels.firstOrNull()?.width ?: 0) + gap) * horizontal).roundToInt()
        val centerY = if (obstacle == null) lerp(barY(false), barY(true), vertical)
            else preferredY ?: wrappedY ?: barY(beside)
        val seek = track.single().measure(Constraints.fixedWidth(barWidth))
        layout(width, height) {
            controls.forEachIndexed { i, control ->
                val slot = controlSlot(i)
                val y = controlsY - control.height / 2
                val fitted = slots.widths[slot]
                if (fitted == control.width) control.placeRelative(slots.x[slot], y)
                else if (fitted > 0) {
                    val scale = fitted.toFloat() / control.width
                    control.placeRelativeWithLayer(slots.x[slot] + (fitted - control.width) / 2, y) {
                        scaleX = scale
                        scaleY = scale
                    }
                }
            }
            seek.placeRelative(barX, centerY - seek.height / 2)
            val scale = if (labelWidth > available) available.toFloat() / labelWidth else 1f
            labels.forEachIndexed { i, label ->
                val x = if (i == 0) start else start + available - label.width
                val y = lerp(timeY(false, label.height), timeY(true, label.height), vertical)
                if (scale == 1f) label.placeRelative(x, y)
                else {
                    val shift = (label.width * (1f - scale) / 2).roundToInt()
                    label.placeRelativeWithLayer(x + if (i == 0) -shift else shift, y) {
                        scaleX = scale
                        scaleY = scale
                    }
                }
            }
        }
    }
}
