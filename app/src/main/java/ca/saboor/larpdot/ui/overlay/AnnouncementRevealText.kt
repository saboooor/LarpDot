package ca.saboor.larpdot.ui.overlay

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.ui.components.MarqueeText
import ca.saboor.larpdot.ui.components.resolveAutoFitFontSizeSp
import ca.saboor.larpdot.ui.theme.motionBlur
import ca.saboor.larpdot.ui.theme.rememberMotionBlur
import kotlin.math.roundToInt

private const val WAVE_FEATHER = 0.42f
private const val SHARP_LAG = 0.14f
private const val WAVE_STOP_COUNT = 7

internal data class OutwardWaveSample(
    val sharpAlpha: Float,
    val blurAlpha: Float,
)

private fun smoothstep(edge0: Float, edge1: Float, value: Float): Float {
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Outward width-expansion fraction for flanking text around a regex capture.
 * Uses cubic ease-out on enter so space opens ahead of the blur wave, and quadratic ease-out
 * on exit so the text collapses in sync with the shrinking pill while staying ahead of the blur wave.
 */
internal fun outwardExpandFraction(reveal: Float, isExiting: Boolean = false): Float {
    val p = reveal.coerceIn(0f, 1f)
    val inv = 1f - p
    return if (isExiting) 1f - inv * inv else 1f - inv * inv * inv
}

/**
 * Computes sharp and blurred layer opacities at normalized distance [u] from the regex
 * (`0f` = edge touching the regex, `1f` = far outer edge) for [reveal] in `0f..1f`.
 */
internal fun outwardWaveAlphas(u: Float, reveal: Float): OutwardWaveSample {
    val p = reveal.coerceIn(0f, 1f)
    if (p <= 0f) return OutwardWaveSample(sharpAlpha = 0f, blurAlpha = 0f)
    if (p >= 1f) return OutwardWaveSample(sharpAlpha = 1f, blurAlpha = 0f)
    val d = u.coerceIn(0f, 1f)
    val totalFront = p * (1f + WAVE_FEATHER)
    val sharpProgress = ((p - SHARP_LAG) / (1f - SHARP_LAG)).coerceIn(0f, 1f)
    val sharpFront = sharpProgress * (1f + WAVE_FEATHER)
    val totalAlpha = smoothstep(0f, WAVE_FEATHER, totalFront - d)
    val sharpAlpha = smoothstep(0f, WAVE_FEATHER, sharpFront - d)
    val blurAlpha = (totalAlpha - sharpAlpha).coerceIn(0f, 1f)
    return OutwardWaveSample(sharpAlpha = sharpAlpha, blurAlpha = blurAlpha)
}

/**
 * Maps a secondary bubble's combined `"leading · trailing"` label to the active regex capture range
 * inside that combined string, or `null` when neither side has a capture range.
 */
internal fun combinedAnnouncementRevealRange(announcement: CompactAnnouncementText): IntRange? {
    val leading = announcement.leadingText
    val trailing = announcement.trailingText
    val leadingRange = announcement.leadingRange
    val trailingRange = announcement.trailingRange
    return when {
        leading.isNotBlank() && trailing.isBlank() -> leadingRange
        leading.isBlank() && trailing.isNotBlank() -> trailingRange
        leading.isNotBlank() && trailing.isNotBlank() -> when {
            trailingRange != null -> {
                val offset = leading.length + 3 // " · "
                (trailingRange.first + offset)..(trailingRange.last + offset)
            }
            leadingRange != null -> leadingRange
            else -> null
        }
        else -> null
    }
}

private fun TextMeasurer.measureWidthPx(text: String, style: TextStyle): Float {
    val result = measure(AnnotatedString(text), style, maxLines = 1, softWrap = false)
    return if (result.lineCount > 0) {
        (result.getLineRight(0) - result.getLineLeft(0)).coerceAtLeast(0f)
    } else {
        result.size.width.toFloat()
    }
}

/**
 * Renders announcement text that animates in with a blur wave radiating outwards from [highlightRange]
 * while keeping the matched regex capture crisp and anchored in place. When [highlightRange] is null,
 * softly blurs and fades the entire label via [MarqueeText].
 */
@Composable
internal fun AnnouncementRevealText(
    text: String,
    color: Color,
    style: TextStyle,
    highlightRange: IntRange?,
    reveal: Float,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
    fadeWidth: Dp = 6.dp,
    initialDelayMillis: Int = 600,
    repeatDelayMillis: Int = 1000,
    velocity: Dp = 35.dp,
    minFontSize: TextUnit = 10.5.sp,
    isExiting: Boolean = false,
) {
    val validRange = highlightRange?.takeIf {
        text.isNotEmpty() &&
            it.first >= 0 &&
            it.last < text.length &&
            it.first <= it.last &&
            (it.first > 0 || it.last < text.lastIndex)
    }

    if (validRange == null) {
        val blurSteps = rememberMotionBlur()
        val p = reveal.coerceIn(0f, 1f)
        MarqueeText(
            text = text,
            color = color,
            style = style,
            textAlign = textAlign,
            fadeWidth = fadeWidth,
            initialDelayMillis = initialDelayMillis,
            repeatDelayMillis = repeatDelayMillis,
            velocity = velocity,
            minFontSize = minFontSize,
            modifier = modifier.graphicsLayer {
                alpha = p
                renderEffect = blurSteps.motionBlur(1f - p)
            },
        )
        return
    }

    val measurer = rememberTextMeasurer()
    val baseStyle = LocalTextStyle.current
    val mergedStyle = remember(baseStyle, style, color) {
        baseStyle.merge(style).let { if (color != Color.Unspecified) it.copy(color = color) else it }
    }
    val density = LocalDensity.current
    val overflowSlopPx = with(density) { 1.5.dp.toPx() }
    val boxAlignment = when (textAlign) {
        TextAlign.Center -> Alignment.Center
        TextAlign.End, TextAlign.Right -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }
    val prefix = remember(text, validRange) { text.substring(0, validRange.first) }
    val anchor = remember(text, validRange) { text.substring(validRange.first, validRange.last + 1) }
    val suffix = remember(text, validRange) { text.substring(validRange.last + 1) }

    BoxWithConstraints(modifier, contentAlignment = boxAlignment) {
        val maxWidthPx = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else Float.POSITIVE_INFINITY
        val fittedSizeSp = remember(text, mergedStyle, measurer, maxWidthPx, overflowSlopPx, minFontSize) {
            if (!constraints.hasBoundedWidth) {
                if (mergedStyle.fontSize.isSp) mergedStyle.fontSize.value else -1f
            } else if (minFontSize.isSpecified && minFontSize.isSp && mergedStyle.fontSize.isSp) {
                val baseSp = mergedStyle.fontSize.value
                resolveAutoFitFontSizeSp(
                    baseFontSizeSp = baseSp,
                    minFontSizeSp = minFontSize.value,
                    maxWidthPx = maxWidthPx,
                    overflowSlopPx = overflowSlopPx,
                ) { candidateSp ->
                    val scale = (candidateSp / baseSp).coerceIn(0.1f, 1f)
                    val candidateStyle = mergedStyle.copy(
                        fontSize = candidateSp.sp,
                        lineHeight = if (mergedStyle.lineHeight.isSp) {
                            (mergedStyle.lineHeight.value * scale).sp
                        } else mergedStyle.lineHeight,
                    )
                    measurer.measureWidthPx(text, candidateStyle)
                }
            } else {
                val widthPx = measurer.measureWidthPx(text, mergedStyle)
                if (widthPx <= maxWidthPx + overflowSlopPx) {
                    if (mergedStyle.fontSize.isSp) mergedStyle.fontSize.value else -1f
                } else null
            }
        }

        val p = reveal.coerceIn(0f, 1f)
        if (p >= 0.999f && !isExiting && fittedSizeSp == null) {
            MarqueeText(
                text = text,
                color = color,
                style = style,
                textAlign = textAlign,
                fadeWidth = fadeWidth,
                initialDelayMillis = initialDelayMillis,
                repeatDelayMillis = repeatDelayMillis,
                velocity = velocity,
                minFontSize = minFontSize,
                modifier = Modifier.fillMaxWidth(),
            )
            return@BoxWithConstraints
        }

        val computedStyle = remember(mergedStyle, fittedSizeSp) {
            val baseSp = if (mergedStyle.fontSize.isSp) mergedStyle.fontSize.value else -1f
            val scale = if (fittedSizeSp != null && fittedSizeSp > 0f && baseSp > 0f) {
                (fittedSizeSp / baseSp).coerceIn(0.1f, 1f)
            } else 1f
            if (scale < 0.999f) {
                mergedStyle.copy(
                    fontSize = fittedSizeSp!!.sp,
                    lineHeight = if (mergedStyle.lineHeight.isSp) {
                        (mergedStyle.lineHeight.value * scale).sp
                    } else mergedStyle.lineHeight,
                )
            } else mergedStyle
        }
        // Keep a steady font size while collapsing back into the regex instead of shrinking
        // text size frame-by-frame as the pill narrows.
        var stableStyle by remember(text, mergedStyle) { mutableStateOf(computedStyle) }
        if (!isExiting) stableStyle = computedStyle

        val fadePx = with(density) { fadeWidth.toPx() }
        OutwardRegexRevealRow(
            prefix = prefix,
            anchor = anchor,
            suffix = suffix,
            style = stableStyle,
            reveal = p,
            isExiting = isExiting,
            textAlign = textAlign,
            fadePx = fadePx,
        )
    }
}

private class RevealOverflowState {
    var left: Boolean = false
    var right: Boolean = false
}

@Composable
private fun OutwardRegexRevealRow(
    prefix: String,
    anchor: String,
    suffix: String,
    style: TextStyle,
    reveal: Float,
    isExiting: Boolean,
    textAlign: TextAlign,
    fadePx: Float,
) {
    val expand = outwardExpandFraction(reveal, isExiting = isExiting)
    val overflow = remember { RevealOverflowState() }
    val overflowModifier = Modifier
        .graphicsLayer {
            clip = true
            compositingStrategy = if (overflow.left || overflow.right) {
                CompositingStrategy.Offscreen
            } else {
                CompositingStrategy.Auto
            }
        }
        .drawWithContent {
            drawContent()
            if (!overflow.left && !overflow.right) return@drawWithContent
            val edge = fadePx.coerceIn(0f, size.width * 0.25f)
            if (edge <= 0f) return@drawWithContent
            if (overflow.left) {
                val leftMask = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), endX = edge)
                drawRect(leftMask, size = Size(edge, size.height), blendMode = BlendMode.DstOut)
            }
            if (overflow.right) {
                val rightMask = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.Black),
                    startX = size.width - edge,
                    endX = size.width,
                )
                drawRect(
                    rightMask,
                    topLeft = Offset(size.width - edge, 0f),
                    size = Size(edge, size.height),
                    blendMode = BlendMode.DstOut,
                )
            }
        }

    Layout(
        modifier = overflowModifier,
        content = {
            if (prefix.isNotEmpty()) {
                BlurWaveSegment(
                    text = prefix,
                    style = style,
                    outwardsLeft = true,
                    reveal = reveal,
                    isExiting = isExiting,
                )
            } else {
                Box(Modifier)
            }
            Text(
                text = anchor,
                style = style,
                maxLines = 1,
                softWrap = false,
            )
            if (suffix.isNotEmpty()) {
                BlurWaveSegment(
                    text = suffix,
                    style = style,
                    outwardsLeft = false,
                    reveal = reveal,
                    isExiting = isExiting,
                )
            } else {
                Box(Modifier)
            }
        },
    ) { measurables, constraints ->
        val unconstrained = Constraints(
            minWidth = 0,
            maxWidth = Int.MAX_VALUE,
            minHeight = 0,
            maxHeight = constraints.maxHeight,
        )
        val prefixPlaceable = measurables[0].measure(unconstrained)
        val anchorPlaceable = measurables[1].measure(unconstrained)
        val suffixPlaceable = measurables[2].measure(unconstrained)

        val prefixShown = (prefixPlaceable.width * expand).roundToInt()
        val suffixShown = (suffixPlaceable.width * expand).roundToInt()
        val rawTotalWidth = prefixShown + anchorPlaceable.width + suffixShown
        val layoutWidth = if (constraints.hasBoundedWidth) {
            rawTotalWidth.coerceAtMost(constraints.maxWidth)
        } else {
            rawTotalWidth
        }
        val layoutHeight = maxOf(prefixPlaceable.height, anchorPlaceable.height, suffixPlaceable.height)

        val startX = if (rawTotalWidth <= layoutWidth) {
            0
        } else {
            val naturalStart = when (textAlign) {
                TextAlign.End, TextAlign.Right -> layoutWidth - rawTotalWidth
                TextAlign.Center -> (layoutWidth - rawTotalWidth) / 2
                else -> 0
            }
            // Keep the crisp regex anchor visible inside the viewport while flanking text overflows.
            val minStartForAnchor = -prefixShown
            val maxStartForAnchor = layoutWidth - prefixShown - anchorPlaceable.width
            val lo = minOf(minStartForAnchor, maxStartForAnchor)
            val hi = maxOf(minStartForAnchor, maxStartForAnchor)
            naturalStart.coerceIn(lo, hi)
        }

        overflow.left = startX < -1
        overflow.right = startX + rawTotalWidth > layoutWidth + 1

        val anchorX = startX + prefixShown
        layout(layoutWidth, layoutHeight) {
            val anchorY = (layoutHeight - anchorPlaceable.height) / 2
            if (prefix.isNotEmpty() && reveal > 0.001f) {
                val prefixY = (layoutHeight - prefixPlaceable.height) / 2
                prefixPlaceable.placeRelative(anchorX - prefixPlaceable.width, prefixY)
            }
            anchorPlaceable.placeRelative(anchorX, anchorY)
            if (suffix.isNotEmpty() && reveal > 0.001f) {
                val suffixY = (layoutHeight - suffixPlaceable.height) / 2
                suffixPlaceable.placeRelative(anchorX + anchorPlaceable.width, suffixY)
            }
        }
    }
}

/**
 * Draws a single flanking text segment (prefix or suffix) with a two-pass GPU blur-in wave
 * traveling outwards from the regex edge (`outwardsLeft = true` travels right-to-left for prefix;
 * `outwardsLeft = false` travels left-to-right for suffix).
 */
@Composable
private fun BlurWaveSegment(
    text: String,
    style: TextStyle,
    outwardsLeft: Boolean,
    reveal: Float,
    isExiting: Boolean,
) {
    if (reveal >= 0.999f) {
        Text(text = text, style = style, maxLines = 1, softWrap = false)
        return
    }
    if (reveal <= 0.001f) {
        // Keep natural text width measured cleanly while invisible so layout math stays continuous.
        Text(
            text = text,
            style = style,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.graphicsLayer { alpha = 0f },
        )
        return
    }

    val density = LocalDensity.current
    val blurRadiusPx = with(density) { 4.dp.toPx() }
    val padX = 6.dp
    val padY = 4.dp
    val padXPx = with(density) { padX.roundToPx() }
    val padYPx = with(density) { padY.roundToPx() }
    val maxSlidePx = with(density) { 4.dp.toPx() }
    val slideDirection = if (outwardsLeft) 1f else -1f
    val remaining = 1f - outwardExpandFraction(reveal, isExiting = isExiting)
    val sharpSlidePx = slideDirection * maxSlidePx * remaining * 0.55f
    val blurSlidePx = slideDirection * maxSlidePx * remaining

    val segmentBlurEffect = remember(blurRadiusPx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BlurEffect(blurRadiusPx, blurRadiusPx, TileMode.Decal)
        } else null
    }
    val fallbackBlurStyle = remember(style, blurRadiusPx) {
        val baseColor = if (style.color != Color.Unspecified) style.color else Color.White
        style.copy(
            color = baseColor.copy(alpha = baseColor.alpha * 0.35f),
            shadow = Shadow(color = baseColor, blurRadius = blurRadiusPx * 2f),
        )
    }

    Layout(
        content = {
            // Pass 1: blurred leading wave radiating outwards from the regex.
            // Padding sits inside the RenderEffect layer so BlurEffect has room to spread without clipping.
            Box(
                modifier = Modifier
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val brush = buildOutwardMaskBrush(
                            totalWidth = size.width,
                            padX = padXPx.toFloat(),
                            outwardsLeft = outwardsLeft,
                            reveal = reveal,
                            useSharp = false,
                        )
                        drawRect(brush = brush, blendMode = BlendMode.DstIn)
                    },
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            if (segmentBlurEffect != null) renderEffect = segmentBlurEffect
                            translationX = blurSlidePx
                        }
                        .padding(horizontal = padX, vertical = padY),
                ) {
                    Text(
                        text = text,
                        style = if (segmentBlurEffect != null) style else fallbackBlurStyle,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            // Pass 2: crisp text sharpening behind the blurred wavefront.
            Box(
                modifier = Modifier
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val brush = buildOutwardMaskBrush(
                            totalWidth = size.width,
                            padX = padXPx.toFloat(),
                            outwardsLeft = outwardsLeft,
                            reveal = reveal,
                            useSharp = true,
                        )
                        drawRect(brush = brush, blendMode = BlendMode.DstIn)
                    }
                    .padding(horizontal = padX, vertical = padY),
            ) {
                Text(
                    text = text,
                    style = style,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer {
                        translationX = sharpSlidePx
                    },
                )
            }
        },
    ) { measurables, constraints ->
        val blurPlaceable = measurables[0].measure(constraints)
        val sharpPlaceable = measurables[1].measure(constraints)
        val contentWidth = (sharpPlaceable.width - 2 * padXPx).coerceAtLeast(0)
        val contentHeight = (sharpPlaceable.height - 2 * padYPx).coerceAtLeast(0)
        layout(contentWidth, contentHeight) {
            blurPlaceable.placeRelative(-padXPx, -padYPx)
            sharpPlaceable.placeRelative(-padXPx, -padYPx)
        }
    }
}

private fun buildOutwardMaskBrush(
    totalWidth: Float,
    padX: Float,
    outwardsLeft: Boolean,
    reveal: Float,
    useSharp: Boolean,
): Brush {
    if (totalWidth <= 0f) return Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
    val startStop = (padX / totalWidth).coerceIn(0f, 0.49f)
    val endStop = ((totalWidth - padX) / totalWidth).coerceIn(0.51f, 1f)

    fun alphaAt(u: Float): Color {
        val sample = outwardWaveAlphas(u, reveal)
        val a = if (useSharp) sample.sharpAlpha else sample.blurAlpha
        return Color.Black.copy(alpha = a)
    }

    val stops = Array(WAVE_STOP_COUNT + 2) { index ->
        when (index) {
            0 -> 0f to alphaAt(if (outwardsLeft) 1f else 0f)
            WAVE_STOP_COUNT + 1 -> 1f to alphaAt(if (outwardsLeft) 0f else 1f)
            else -> {
                val frac = (index - 1).toFloat() / (WAVE_STOP_COUNT - 1).toFloat()
                val stopPos = startStop + frac * (endStop - startStop)
                val u = if (outwardsLeft) 1f - frac else frac
                stopPos to alphaAt(u)
            }
        }
    }
    return Brush.horizontalGradient(colorStops = stops, startX = 0f, endX = totalWidth)
}
