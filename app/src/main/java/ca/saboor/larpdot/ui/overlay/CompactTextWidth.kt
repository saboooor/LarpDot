package ca.saboor.larpdot.ui.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.MinimizedMusicSideContent
import ca.saboor.larpdot.ui.components.isRollingCounterCandidate
import ca.saboor.larpdot.ui.components.rollingCounterStyle
import ca.saboor.larpdot.ui.components.rollingPercentStyle
import java.text.BreakIterator

// Size from the unanimated shell so the font stays put during swipes and morphs.
// Keep 9%, 99% and 100% in one tier, and 9:59 and 10:00 in another.
internal fun TextStyle.forCompactLabel(text: String, thickness: Dp, density: Density): TextStyle {
    if (text.isEmpty() || !fontSize.isSp || !thickness.value.isFinite() || thickness.value <= 0f) return this
    val length = text.length - if (text.endsWith('%') || text.startsWith('-')) 1 else 0
    val target = when (length) {
        in 1..3 -> 19f
        in 4..5 -> 17.5f
        else -> 0f
    }
    // Large system fonts can overflow even without the short-label boost. Apply the
    // same physical limits while measuring and drawing, including on small dots.
    val maxSize = with(density) {
        val fraction = if (fontScale > 1f) .8125f else .875f
        (thickness * fraction).toSp().value
    }
    val boost = if (target > fontSize.value && text.isNotBlank()) {
        minOf(target, with(density) { (thickness * .68f).toSp().value })
    } else 0f
    val size = maxOf(fontSize.value, boost).coerceAtMost(maxSize)
    val line = if (lineHeight.isSp) {
        val preferred = if (size > fontSize.value) maxOf(lineHeight.value, size * 1.1f) else lineHeight.value
        minOf(preferred, with(density) { thickness.toSp().value }).sp
    } else lineHeight
    if (size == fontSize.value && line == lineHeight) return this
    return copy(fontSize = size.sp, lineHeight = line)
}

// RollingCounterText lays out each glyph separately, rounding each advance to pixels.
// Measuring a whole string can otherwise cut off the last digit or percent sign.
internal fun TextMeasurer.compactCounterWidthPx(text: String, style: TextStyle): Int {
    val counter = style.rollingCounterStyle()
    var digitWidth = 0
    return text.sumOf { ch ->
        if (ch in '0'..'9' && digitWidth > 0) digitWidth else {
            val glyphStyle = if (ch == '%') counter.rollingPercentStyle() else counter
            val width = measure(ch.toString(), glyphStyle, softWrap = false, maxLines = 1).size.width
            if (ch in '0'..'9') digitWidth = width
            width
        }
    }
}

/** A marquee needs a readable window. Never split a surrogate pair or a combining mark. */
internal fun compactTextSample(text: String): String {
    if (text.length <= 6) return text
    if ((0..6).all { text[it] in ' '..'~' }) return text.take(6)
    val characters = BreakIterator.getCharacterInstance().apply { setText(text) }
    val end = characters.next(6)
    return if (end == BreakIterator.DONE) text else text.substring(0, end)
}

@Composable
internal fun rememberCompactTextMinimum(
    text: String, style: TextStyle, status: Boolean = false, fixed: Boolean = false, autoCounter: Boolean = status,
): Dp {
    if (text.isBlank()) return 0.dp
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, style, status, fixed, autoCounter, measurer, density) {
        val counter = fixed || (autoCounter && isRollingCounterCandidate(text))
        fun width(value: String) = if (counter && value == text) measurer.compactCounterWidthPx(value, style)
        else measurer.measure(
            if (status) formatCompactStatus(value) else AnnotatedString(value),
            style, softWrap = false, maxLines = 1,
        ).size.width
        val sample = if (fixed) text else compactTextSample(text)
        // A narrow prefix such as "I'll " should not dictate the window for the
        // rest of a scrolling title. Short labels keep their exact measured width.
        val pixels = if (sample == text) width(text)
            else minOf(width(text), maxOf(width(sample), width("abcdef")))
        with(density) { pixels.toDp() + if (sample == text) 0.dp else 1.dp }
    }
}

internal data class CompactTextWidths(
    val leading: Dp = 0.dp,
    val trailing: Dp = 0.dp,
    val insets: CompactInsets,
    val inner: Dp = 0.dp,
) {
    /** The two sides of a revealed dot share the remaining width proportionally. */
    fun secondaryExtent(measured: CompactMediaWings, thickness: Dp): Dp {
        if (leading == 0.dp && trailing == 0.dp) return 0.dp
        val fraction = maxOf(
            if (measured.leadingDp > 0f) leading.value / measured.leadingDp else 0f,
            if (measured.trailingDp > 0f) trailing.value / measured.trailingDp else 0f,
        ).coerceAtMost(1f)
        val closed = minOf(measured.leadingDp.dp,
            maxOf(secondaryDotIconWidthLimit(thickness), thickness - insets.leading * 2))
        val content = maxOf(measured.widthDp.dp * fraction, closed + trailing)
        return insets.total + compactContentGap + content
    }

    fun minimum(placement: CompactWingPlacement): CompactMediaWings {
        val center = if (placement == CompactWingPlacement.SPLIT) inner else 0.dp
        val leftInset = if (placement == CompactWingPlacement.TRAILING) 0.dp else insets.leading
        val rightInset = if (placement == CompactWingPlacement.LEADING) 0.dp else insets.trailing
        return CompactMediaWings(
            if (leading > 0.dp) (leading + center + leftInset).value else 0f,
            if (trailing > 0.dp) (trailing + center + rightInset).value else 0f,
        )
    }
}

@Composable
internal fun rememberMusicTextMinimum(media: MediaTrackInfo, side: MinimizedMusicSideContent, thickness: Dp): Dp = when (side) {
    MinimizedMusicSideContent.SONG_TITLE -> rememberCompactTextMinimum(
        media.title, compactMusicWingTextStyle().forCompactLabel(media.title, thickness, LocalDensity.current),
    )
    MinimizedMusicSideContent.TIME_LEFT, MinimizedMusicSideContent.TIME_ELAPSED ->
        if (media.durationMs <= 0L) 0.dp else {
            val sample = compactTimestampWidthSample(media.durationMs, timestampForMusicSide(side))
            rememberCompactTextMinimum(
                sample, compactMusicWingTextStyle().forCompactLabel(sample, thickness, LocalDensity.current), fixed = true,
            )
        }
    else -> 0.dp
}

@Composable
internal fun rememberMusicTextWidths(
    media: MediaTrackInfo, thickness: Dp, left: MinimizedMusicSideContent, right: MinimizedMusicSideContent,
): CompactTextWidths? {
    val leading = rememberMusicTextMinimum(media, left, thickness)
    val trailing = rememberMusicTextMinimum(media, right, thickness)
    if (leading == 0.dp && trailing == 0.dp) return null
    val ring by OverlayPreferences.showMinimizedProgressOutlineFlow.collectAsState()
    val inset = compactMusicInfoInset(thickness,
        media.albumArt != null && rememberMinimizedArtworkStyle() != OverlayPreferences.AlbumArtStyle.NESTED,
        ring && media.hasMedia && media.durationMs > 0L,
    )
    return CompactTextWidths(leading, trailing, CompactInsets(inset))
}

@Composable
internal fun rememberCustomTextWidths(island: CustomIsland?, thickness: Dp): CompactTextWidths? {
    if (island == null || island.left.text == null && island.right.text == null) return null
    val values = rememberCustomIslandPlaceholderValues(island, customIslandSources(island), preview = false)
    @Composable fun width(slot: CustomIslandSlot): Dp {
        if (slot.widgetId != null || slot.text == null) return 0.dp
        val text = resolveCustomWingText(slot, values)
        return rememberCompactTextMinimum(text, compactCustomLabelStyle(slot, text, thickness), autoCounter = true)
    }
    return CompactTextWidths(width(island.left), width(island.right), island.compactInsets(thickness), compactContentGap)
}

@Composable
internal fun rememberFlashlightTextWidths(status: String, thickness: Dp): CompactTextWidths? {
    val left by OverlayPreferences.minimizedFlashlightLeftSideFlow.collectAsState()
    val right by OverlayPreferences.minimizedFlashlightRightSideFlow.collectAsState()
    val percent = OverlayPreferences.MinimizedFlashlightSideContent.PERCENTAGE
    if (status.isBlank() || left != percent && right != percent) return null
    val width = rememberCompactStatusTextWidthDp(status, thickness)
    return CompactTextWidths(if (left == percent) width else 0.dp, if (right == percent) width else 0.dp,
        CompactInsets(compactOuterInset(thickness)))
}
