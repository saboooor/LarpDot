package ca.saboor.larpdot.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import ca.saboor.larpdot.service.AnnouncementReading
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal class AnnouncementMarquee(val reading: AnnouncementReading, val lines: Set<String>)
internal val LocalAnnouncementMarquee = compositionLocalOf<AnnouncementMarquee?> { null }

internal val LocalIslandTextWidthAnimating = compositionLocalOf<Boolean?> { null }

@Composable
internal fun rememberIslandTextWidthSettled(constraints: Constraints): Boolean {
    LocalIslandTextWidthAnimating.current?.let { return !it }
    if (!constraints.hasBoundedWidth || LocalIslandReducedMotion.current) return true
    val width = constraints.maxWidth
    var settledWidth by remember { mutableIntStateOf(-1) }
    // Some text is measured inside animated parents without an explicit width target.
    LaunchedEffect(width) {
        delay(120)
        settledWidth = width
    }
    return settledWidth == width
}

/**
 * Finds the largest font size in `0.5sp` steps within `[minFontSizeSp, baseFontSizeSp]` that fits
 * inside `maxWidthPx + overflowSlopPx`, or returns `null` when even `minFontSizeSp` overflows
 * (signaling that the caller should fall back to marquee scrolling at full size).
 */
internal fun resolveAutoFitFontSizeSp(
    baseFontSizeSp: Float,
    minFontSizeSp: Float,
    maxWidthPx: Float,
    overflowSlopPx: Float,
    measureWidthPx: (fontSizeSp: Float) -> Float,
): Float? {
    val limitPx = maxWidthPx + overflowSlopPx
    if (measureWidthPx(baseFontSizeSp) <= limitPx) return baseFontSizeSp
    if (minFontSizeSp <= 0f || minFontSizeSp >= baseFontSizeSp) return null
    if (measureWidthPx(minFontSizeSp) > limitPx) return null

    val step = 0.5f
    var lo = ceil(minFontSizeSp / step).toInt()
    var hi = floor(baseFontSizeSp / step).toInt()
    var best = minFontSizeSp
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val candidateSp = (mid * step).coerceIn(minFontSizeSp, baseFontSizeSp)
        if (measureWidthPx(candidateSp) <= limitPx) {
            best = candidateSp
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return best
}

private fun AnnotatedString.scaleFontSizes(scale: Float): AnnotatedString {
    if (scale >= 0.999f || spanStyles.isEmpty()) return this
    return buildAnnotatedString {
        append(this@scaleFontSizes.text)
        spanStyles.forEach { range ->
            val item = range.item
            val scaled = if (item.fontSize.isSp) {
                item.copy(fontSize = (item.fontSize.value * scale).sp)
            } else item
            addStyle(scaled, range.start, range.end)
        }
        paragraphStyles.forEach { range ->
            addStyle(range.item, range.start, range.end)
        }
    }
}

private fun TextMeasurer.measureSingleLineWidthPx(text: AnnotatedString, style: TextStyle): Float {
    val result = measure(text, style, maxLines = 1, softWrap = false)
    return if (result.lineCount > 0) {
        (result.getLineRight(0) - result.getLineLeft(0)).coerceAtLeast(0f)
    } else {
        result.size.width.toFloat()
    }
}

internal fun TextAlign?.contentAlignment(): Alignment = when (this) {
    TextAlign.Center -> Alignment.Center
    TextAlign.End, TextAlign.Right -> Alignment.CenterEnd
    else -> Alignment.CenterStart
}

@Composable
internal fun rememberFittedFontSizeSp(
    text: AnnotatedString,
    style: TextStyle,
    constraints: Constraints,
    minFontSize: TextUnit,
): Float? {
    val measurer = rememberTextMeasurer()
    val overflowSlopPx = with(LocalDensity.current) { 1.5.dp.toPx() }
    val maxWidthPx = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else Float.POSITIVE_INFINITY
    return remember(text, style, measurer, maxWidthPx, overflowSlopPx, minFontSize) {
        if (!constraints.hasBoundedWidth) {
            if (style.fontSize.isSp) style.fontSize.value else -1f
        } else if (minFontSize.isSpecified && minFontSize.isSp && style.fontSize.isSp) {
            val baseSp = style.fontSize.value
            resolveAutoFitFontSizeSp(
                baseFontSizeSp = baseSp,
                minFontSizeSp = minFontSize.value,
                maxWidthPx = maxWidthPx,
                overflowSlopPx = overflowSlopPx,
            ) { candidateSp ->
                val scale = (candidateSp / baseSp).coerceIn(0.1f, 1f)
                val candidateStyle = style.copy(
                    fontSize = candidateSp.sp,
                    lineHeight = if (style.lineHeight.isSp) {
                        (style.lineHeight.value * scale).sp
                    } else style.lineHeight,
                )
                measurer.measureSingleLineWidthPx(text.scaleFontSizes(scale), candidateStyle)
            }
        } else {
            val widthPx = measurer.measureSingleLineWidthPx(text, style)
            if (widthPx <= maxWidthPx + overflowSlopPx) {
                if (style.fontSize.isSp) style.fontSize.value else -1f
            } else null
        }
    }
}

@Composable
fun MarqueeText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign = TextAlign.Start,
    fadeStart: Boolean = true,
    fadeEnd: Boolean = true,
    fadeWidth: Dp = 12.dp,
    initialDelayMillis: Int = 1000,
    repeatDelayMillis: Int = 1200,
    velocity: Dp = 30.dp,
    spacing: Dp = 24.dp,
    fillWidth: Boolean = true,
    minFontSize: TextUnit = TextUnit.Unspecified,
) {
    MarqueeText(
        text = remember(text) { AnnotatedString(text) },
        modifier = modifier,
        style = style,
        color = color,
        textAlign = textAlign,
        fadeStart = fadeStart,
        fadeEnd = fadeEnd,
        fadeWidth = fadeWidth,
        initialDelayMillis = initialDelayMillis,
        repeatDelayMillis = repeatDelayMillis,
        velocity = velocity,
        spacing = spacing,
        fillWidth = fillWidth,
        minFontSize = minFontSize,
    )
}

@Composable
fun MarqueeText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign = TextAlign.Start,
    fadeStart: Boolean = true,
    fadeEnd: Boolean = true,
    fadeWidth: Dp = 12.dp,
    initialDelayMillis: Int = 1000,
    repeatDelayMillis: Int = 1200,
    velocity: Dp = 30.dp,
    spacing: Dp = 24.dp,
    fillWidth: Boolean = true,
    minFontSize: TextUnit = TextUnit.Unspecified,
) {
    val baseStyle = LocalTextStyle.current
    val mergedStyle = remember(baseStyle, style, color) {
        baseStyle.merge(style).let { if (color != Color.Unspecified) it.copy(color = color) else it }
    }

    BoxWithConstraints(modifier, contentAlignment = textAlign.contentAlignment()) {
        val widthSettled = if (minFontSize.isSpecified) rememberIslandTextWidthSettled(constraints)
        else LocalIslandTextWidthAnimating.current != true
        // Start with an unscaled label. Once it overflows (null), keep its scrolling
        // layout mounted through each resize until the label actually fits again.
        var previousFit by remember(text.text) { mutableStateOf<Float?>(-1f) }
        val fittedSizeSp = if (widthSettled) {
            rememberFittedFontSizeSp(text, mergedStyle, constraints, minFontSize).also { fit ->
                SideEffect { previousFit = fit }
            }
        } else previousFit

        if (fittedSizeSp != null) {
            val baseSp = if (mergedStyle.fontSize.isSp) mergedStyle.fontSize.value else -1f
            val scale = if (fittedSizeSp > 0f && baseSp > 0f) (fittedSizeSp / baseSp).coerceIn(0.1f, 1f) else 1f
            val resolvedStyle = if (scale < 0.999f) {
                mergedStyle.copy(
                    fontSize = fittedSizeSp.sp,
                    lineHeight = if (mergedStyle.lineHeight.isSp) {
                        (mergedStyle.lineHeight.value * scale).sp
                    } else mergedStyle.lineHeight,
                    textAlign = textAlign,
                )
            } else {
                mergedStyle.copy(textAlign = textAlign)
            }
            val textModifier = when {
                !widthSettled -> Modifier.clipToBounds().layout { measurable, bounds ->
                    val label = measurable.measure(bounds.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                    val width = if (fillWidth && bounds.hasBoundedWidth) bounds.maxWidth
                    else label.width.coerceIn(bounds.minWidth, bounds.maxWidth)
                    val offset = when (textAlign) {
                        TextAlign.Center -> (width - label.width) / 2
                        TextAlign.End, TextAlign.Right -> width - label.width
                        else -> 0
                    }
                    layout(width, label.height) { label.placeRelative(offset, 0) }
                }
                fillWidth -> Modifier.fillMaxWidth()
                else -> Modifier
            }
            Text(
                text = if (scale < 0.999f) remember(text, scale) { text.scaleFontSizes(scale) } else text,
                style = resolvedStyle,
                overflow = TextOverflow.Clip,
                maxLines = 1,
                softWrap = false,
                modifier = textModifier,
            )
        } else if (LocalIslandReducedMotion.current || ca.saboor.larpdot.ui.theme.LocalIslandStill.current) {
            Text(
                text = text,
                style = mergedStyle.copy(textAlign = textAlign),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier,
            )
        } else {
            ScrollingText(
                text, mergedStyle.copy(textAlign = TextAlign.Start), fadeStart, fadeEnd, fadeWidth,
                initialDelayMillis, repeatDelayMillis, velocity, spacing, constraints.maxWidth,
            )
        }
    }
}

internal fun marqueeStartFade(offset: Float, textWidth: Float, fadeWidth: Float): Float =
    if (fadeWidth <= 0f) 0f else (minOf(offset, textWidth - offset) / fadeWidth).coerceIn(0f, 1f)

@Composable
private fun ScrollingText(
    text: AnnotatedString,
    style: TextStyle,
    fadeStart: Boolean,
    fadeEnd: Boolean,
    fadeWidth: Dp,
    initialDelayMillis: Int,
    repeatDelayMillis: Int,
    velocity: Dp,
    spacing: Dp,
    viewportWidth: Int,
) {
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val spacingPx = with(density) { spacing.roundToPx().coerceAtLeast(0) }
    val velocityPx = with(density) { velocity.toPx() }
    var textWidth by remember { mutableIntStateOf(0) }
    val offset = remember(text.text, isRtl) { Animatable(0f) }
    // The loop distance depends only on the text and gap. A changing viewport
    // affects when an announcement has been read, without restarting its loop.
    val endFadePx = if (fadeEnd) with(density) { fadeWidth.toPx() }.coerceIn(0f, viewportWidth * 0.35f) else 0f
    val readableOffset by rememberUpdatedState(textWidth - viewportWidth + endFadePx)

    val reading = LocalAnnouncementMarquee.current?.takeIf { text.text in it.lines }?.reading
    LaunchedEffect(offset, textWidth, spacingPx, velocityPx, initialDelayMillis, repeatDelayMillis, reading) {
        offset.snapTo(0f)
        if (textWidth <= 0 || velocityPx <= 0f) return@LaunchedEffect
        val period = (textWidth + spacingPx).toFloat()
        val duration = (period / velocityPx * 1000f).roundToInt().coerceAtLeast(1)
        var waiting = reading != null
        reading?.begin()
        try {
            delay(initialDelayMillis.coerceAtLeast(0).toLong())
            while (true) {
                offset.animateTo(period, tween(duration, easing = LinearEasing)) {
                    if (waiting && value >= readableOffset) {
                        waiting = false
                        reading?.finish()
                    }
                }
                offset.snapTo(0f)
                delay(repeatDelayMillis.coerceAtLeast(1).toLong())
            }
        } finally {
            if (waiting) reading?.finish()
        }
    }

    Layout(
        modifier = Modifier
            .fillMaxWidth()
            // Anchor accessibility focus to the viewport as the two text copies scroll past.
            .semantics { this.text = text }
            .graphicsLayer {
                clip = true
                compositingStrategy = if (fadeStart || fadeEnd) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithCache {
                val width = fadeWidth.toPx().coerceIn(0f, size.width * 0.35f)
                val right = size.width - width
                val edgeSize = Size(width, size.height)
                val leftMask = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), endX = width)
                val rightMask = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = right, endX = size.width)
                onDrawWithContent {
                    drawContent()
                    if (width == 0f || (!fadeStart && !fadeEnd)) return@onDrawWithContent
                    val shift = offset.value
                    val startFade = if (fadeStart) marqueeStartFade(shift, textWidth.toFloat(), width) else 0f
                    val nextStart = textWidth + spacingPx - shift
                    val overhang = maxOf(
                        textWidth - shift - size.width,
                        minOf(size.width - nextStart, nextStart + textWidth - size.width),
                    )
                    val endFade = if (fadeEnd) (overhang / width).coerceIn(0f, 1f) else 0f
                    val leftFade = if (isRtl) endFade else startFade
                    val rightFade = if (isRtl) startFade else endFade
                    if (leftFade > 0f) {
                        drawRect(leftMask, size = edgeSize, alpha = leftFade, blendMode = BlendMode.DstOut)
                    }
                    if (rightFade > 0f) {
                        drawRect(rightMask, topLeft = Offset(right, 0f), size = edgeSize, alpha = rightFade, blendMode = BlendMode.DstOut)
                    }
                }
            },
        content = {
            Text(text, modifier = Modifier.onSizeChanged { textWidth = it.width }.clearAndSetSemantics {}, style = style, maxLines = 1, softWrap = false)
            Text(text, modifier = Modifier.clearAndSetSemantics {}, style = style, maxLines = 1, softWrap = false)
        },
    ) { children, constraints ->
        val textConstraints = constraints.copy(minWidth = 0, maxWidth = Int.MAX_VALUE)
        val first = children[0].measure(textConstraints)
        val next = children[1].measure(textConstraints)
        layout(viewportWidth, first.height) {
            val shift = offset.value.roundToInt()
            first.placeRelative(-shift, 0)
            next.placeRelative(first.width + spacingPx - shift, 0)
        }
    }
}
