package ca.saboor.larpdot.ui.components

import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.floor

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
    val measurer = rememberTextMeasurer()
    val baseStyle = LocalTextStyle.current
    val mergedStyle = baseStyle.merge(style).let { if (color != Color.Unspecified) it.copy(color = color) else it }
    val overflowSlopPx = with(LocalDensity.current) { 1.5.dp.toPx() }
    val boxAlignment = when (textAlign) {
        TextAlign.Center -> Alignment.Center
        TextAlign.End, TextAlign.Right -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }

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
                    measurer.measureSingleLineWidthPx(text.scaleFontSizes(scale), candidateStyle)
                }
            } else {
                val widthPx = measurer.measureSingleLineWidthPx(text, mergedStyle)
                if (widthPx <= maxWidthPx + overflowSlopPx) {
                    if (mergedStyle.fontSize.isSp) mergedStyle.fontSize.value else -1f
                } else null
            }
        }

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
            Text(
                text = if (scale < 0.999f) remember(text, scale) { text.scaleFontSizes(scale) } else text,
                style = resolvedStyle,
                maxLines = 1,
                softWrap = false,
                modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier,
            )
        } else {
            Text(
                text = text,
                style = mergedStyle,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val f = (fadeWidth.toPx() / size.width).coerceIn(0f, 0.35f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to if (fadeStart) Color.Transparent else Color.Black,
                                f to Color.Black,
                                (1f - f).coerceAtLeast(f) to Color.Black,
                                1f to if (fadeEnd) Color.Transparent else Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .basicMarquee(
                        iterations = Int.MAX_VALUE,
                        initialDelayMillis = initialDelayMillis,
                        repeatDelayMillis = repeatDelayMillis,
                        velocity = velocity,
                        spacing = MarqueeSpacing(spacing),
                    ),
            )
        }
    }
}
