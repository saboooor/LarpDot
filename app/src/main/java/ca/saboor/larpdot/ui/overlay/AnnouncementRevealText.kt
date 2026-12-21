package ca.saboor.larpdot.ui.overlay

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.ui.components.LocalAnnouncementMarquee
import ca.saboor.larpdot.ui.components.LocalIslandTextWidthAnimating
import ca.saboor.larpdot.ui.components.MarqueeText
import ca.saboor.larpdot.ui.components.RollingCounterText
import ca.saboor.larpdot.ui.components.contentAlignment
import ca.saboor.larpdot.ui.components.isRollingCounterCandidate
import ca.saboor.larpdot.ui.components.rememberFittedFontSizeSp
import ca.saboor.larpdot.ui.components.rememberIslandTextWidthSettled
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.islandAnimationDurationMultiplier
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

/** Match the shell spring, including speed preferences and reversals during a notification update. */
@Composable
internal fun rememberCaptureReveal(islandId: String?, visible: Boolean): Float {
    val progress = remember(islandId) { Animatable(0f, visibilityThreshold = 0.001f) }
    val speed = islandAnimationDurationMultiplier().coerceIn(0.5f, 2.0f)
    val reducedMotion = LocalIslandReducedMotion.current
    LaunchedEffect(progress, visible, speed, reducedMotion) {
        val target = if (visible) 1f else 0f
        if (reducedMotion) progress.snapTo(target)
        else if (progress.value != target) progress.animateTo(target, LarpMotion.islandResize(speed))
    }
    return progress.value.coerceIn(0f, 1f)
}

/** Ease the small slide of the outer letters along the same path in both directions. */
internal fun outwardExpandFraction(reveal: Float): Float {
    val inv = 1f - reveal.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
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
    targetWidth: Dp? = null,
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

    val annotatedText = remember(text) { AnnotatedString(text) }
    val baseStyle = LocalTextStyle.current
    val mergedStyle = remember(baseStyle, style, color) {
        baseStyle.merge(style).let { if (color != Color.Unspecified) it.copy(color = color) else it }
    }
    val prefix = remember(text, validRange) { text.substring(0, validRange.first) }
    val anchor = remember(text, validRange) { text.substring(validRange.first, validRange.last + 1) }
    val suffix = remember(text, validRange) { text.substring(validRange.last + 1) }

    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = textAlign.contentAlignment()) {
        val widthSettled = rememberIslandTextWidthSettled(constraints) && !isExiting
        // Fit once against the destination. Keep that same fit when reversing the spring,
        // even if the announcement is dismissed before the wing finishes opening.
        val density = LocalDensity.current
        val fitWidth = targetWidth?.let { with(density) { it.roundToPx().coerceAtLeast(0) } }
            ?: constraints.maxWidth.takeIf { widthSettled }
        var lastFitWidth by remember(text) { mutableStateOf<Int?>(null) }
        if (fitWidth != null) SideEffect { lastFitWidth = fitWidth }
        val viewport = fitWidth ?: lastFitWidth
        val fittedSizeSp = viewport?.let {
            rememberFittedFontSizeSp(annotatedText, mergedStyle, Constraints(maxWidth = it), minFontSize)
        }

        val p = reveal.coerceIn(0f, 1f)
        val marqueeAlpha = if (fittedSizeSp == null && viewport != null) smoothstep(0.70f, 0.99f, p) else 0f
        if (marqueeAlpha > 0f && viewport != null) {
            // Keep the scrolling viewport and reader stable through the crossfade. Changing
            // either one resets the scroll position to the start of the message.
            val reader = LocalAnnouncementMarquee.current
            var lastReader by remember(text) { mutableStateOf(reader) }
            if (reader != null) SideEffect { lastReader = reader }
            CompositionLocalProvider(
                LocalAnnouncementMarquee provides (reader ?: lastReader),
                LocalIslandTextWidthAnimating provides false,
            ) {
                MarqueeText(
                    text = text,
                    color = color,
                    style = style,
                    textAlign = textAlign,
                    fadeWidth = fadeWidth,
                    initialDelayMillis = initialDelayMillis,
                    repeatDelayMillis = repeatDelayMillis,
                    velocity = velocity,
                    modifier = Modifier.requiredWidth(with(density) { viewport.toDp() }).graphicsLayer { alpha = marqueeAlpha },
                )
            }
            if (marqueeAlpha == 1f) return@BoxWithConstraints
        }

        val scale = if (fittedSizeSp != null && fittedSizeSp > 0f && mergedStyle.fontSize.isSp) {
            (fittedSizeSp / mergedStyle.fontSize.value).coerceIn(0.1f, 1f)
        } else 1f
        OutwardRegexRevealRow(
            prefix = prefix,
            anchor = anchor,
            suffix = suffix,
            style = mergedStyle,
            scale = 1f + (scale - 1f) * p,
            opacity = 1f - marqueeAlpha,
            reveal = p,
            textAlign = textAlign,
        )
    }
}

/** Share the space that actually opened between the two ends. A long prefix must
 * never push the captured text through the opposite edge of a still-narrow wing. */
internal fun captureOffset(
    available: Int, prefixWidth: Int, suffixWidth: Int, reveal: Float, textAlign: TextAlign,
): Int {
    if (available <= 0) return 0
    val flankWidth = prefixWidth + suffixWidth
    if (flankWidth == 0) return 0
    val shown = minOf(available.toFloat(), flankWidth * reveal)
    // The compact wing hugs the outside edge. The full label aligns toward the camera.
    val alignment = when (textAlign) {
        TextAlign.End, TextAlign.Right -> reveal
        TextAlign.Center -> 0.5f
        else -> 1f - reveal
    }
    return (shown * prefixWidth / flankWidth + (available - shown) * alignment).roundToInt()
}

@Composable
private fun OutwardRegexRevealRow(
    prefix: String,
    anchor: String,
    suffix: String,
    style: TextStyle,
    reveal: Float,
    textAlign: TextAlign,
    scale: Float,
    opacity: Float,
) {
    Layout(
        // Scale the whole line around its vertical center. Remeasuring characters at
        // fractional font sizes would round each rolling digit independently.
        modifier = Modifier.layout { measurable, constraints ->
            val scaled = if (constraints.hasBoundedWidth) {
                constraints.copy(minWidth = 0, maxWidth = (constraints.maxWidth / scale).roundToInt())
            } else constraints
            val line = measurable.measure(scaled)
            layout(if (constraints.hasBoundedWidth) constraints.maxWidth else line.width, line.height) {
                line.placeWithLayer(0, 0) {
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    scaleX = scale
                    scaleY = scale
                    alpha = opacity
                }
            }
        },
        content = {
            if (prefix.isNotEmpty()) {
                BlurWaveSegment(
                    text = prefix,
                    style = style,
                    outwardsLeft = true,
                    reveal = reveal,
                )
            } else {
                Box(Modifier)
            }
            if (isRollingCounterCandidate(anchor)) {
                RollingCounterText(anchor, style = style, shrinkPercentSymbol = '%' in anchor)
            } else {
                Text(text = anchor, style = style, maxLines = 1, softWrap = false)
            }
            if (suffix.isNotEmpty()) {
                BlurWaveSegment(
                    text = suffix,
                    style = style,
                    outwardsLeft = false,
                    reveal = reveal,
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

        val layoutWidth = if (constraints.hasBoundedWidth) constraints.maxWidth
            else prefixPlaceable.width + anchorPlaceable.width + suffixPlaceable.width
        val layoutHeight = maxOf(prefixPlaceable.height, anchorPlaceable.height, suffixPlaceable.height)
        val anchorX = captureOffset(
            layoutWidth - anchorPlaceable.width, prefixPlaceable.width, suffixPlaceable.width, reveal, textAlign,
        )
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
    val remaining = 1f - outwardExpandFraction(reveal)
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

    fun outwardMask(sharp: Boolean): Modifier = Modifier
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val brush = buildOutwardMaskBrush(
                totalWidth = size.width,
                padX = padXPx.toFloat(),
                outwardsLeft = outwardsLeft,
                reveal = reveal,
                useSharp = sharp,
            )
            drawRect(brush = brush, blendMode = BlendMode.DstIn)
        }

    Layout(
        content = {
            // Pass 1: blurred leading wave radiating outwards from the regex.
            // Padding sits inside the RenderEffect layer so BlurEffect has room to spread without clipping.
            Box(
                modifier = outwardMask(sharp = false),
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
                modifier = outwardMask(sharp = true)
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
        // The padding belongs to the blur layer, not the line box. Don't shorten the
        // text during the wave and then jump back to full height at either endpoint.
        val padded = constraints.copy(maxHeight = Constraints.Infinity)
        val blurPlaceable = measurables[0].measure(padded)
        val sharpPlaceable = measurables[1].measure(padded)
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

    // Keep the feather just inside the moving edge until the last letters have room.
    val wave = (reveal + WAVE_FEATHER * smoothstep(0.72f, 1f, reveal)) / (1f + WAVE_FEATHER)
    fun alphaAt(u: Float): Color {
        val sample = outwardWaveAlphas(u, wave)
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
