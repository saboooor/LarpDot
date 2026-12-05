package ca.saboor.larpdot.ui.overlay

import android.graphics.RenderEffect
import ca.saboor.larpdot.service.OverlayPreferences
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.Language

internal fun Outline.toPath(target: Path = Path()): Path = when (this) {
    is Outline.Generic -> path
    is Outline.Rounded -> target.apply {
        rewind()
        addRoundRect(roundRect)
    }
    is Outline.Rectangle -> target.apply {
        rewind()
        addRect(rect)
    }
}

internal fun PathMeasure.extractWrappedSegment(
    startDistance: Float,
    segmentLength: Float,
    clockwise: Boolean = true,
    destination: Path,
) {
    val totalLength = length
    destination.rewind()
    if (totalLength <= 0f || segmentLength <= 0f) return
    if (clockwise) {
        val endDistance = startDistance + segmentLength
        getSegment(
            startDistance,
            endDistance.coerceAtMost(totalLength),
            destination,
            startWithMoveTo = true,
        )
        if (endDistance > totalLength) {
            getSegment(
                0f,
                endDistance - totalLength,
                destination,
                startWithMoveTo = false,
            )
        }
    } else {
        val rawStart = startDistance - segmentLength
        if (rawStart >= 0f) {
            getSegment(
                rawStart,
                startDistance,
                destination,
                startWithMoveTo = true,
            )
        } else {
            getSegment(
                totalLength + rawStart,
                totalLength,
                destination,
                startWithMoveTo = true,
            )
            if (startDistance > 0f) {
                getSegment(
                    0f,
                    startDistance,
                    destination,
                    startWithMoveTo = false,
                )
            }
        }
    }
}

internal fun HapticFeedback.performIslandHaptic(type: HapticFeedbackType) {
    if (OverlayPreferences.hapticsEnabledFlow.value) {
        performHapticFeedback(type)
    }
}

internal fun islandOutlineColor(visibility: Float, enabled: Boolean = true, color: Color = Color.White): Color =
    if (!enabled) Color.Transparent else color.copy(alpha = (48f / 255f) * visibility.coerceIn(0f, 1f))

internal fun Modifier.islandOutline(
    shape: Shape,
    cornerRadius: Dp,
    visibility: Float = 1f,
    enabled: Boolean = true,
    color: Color = Color.White,
): Modifier = if (!enabled) {
    this
} else {
    islandFluidProgressBorder(
        progressFraction = null,
        cornerRadius = cornerRadius,
        shape = shape,
        trackColor = { islandOutlineColor(visibility, color = color) },
        progressColor = { Color.Transparent },
    )
}

internal fun Modifier.islandOutline(
    shape: Shape,
    cornerRadius: Dp,
    visibilityProvider: () -> Float,
    enabled: Boolean = true,
    color: Color = Color.White,
): Modifier = if (!enabled) {
    this
} else {
    islandFluidProgressBorder(
        progressFraction = null,
        cornerRadius = cornerRadius,
        shape = shape,
        trackColor = { islandOutlineColor(visibilityProvider(), color = color) },
        progressColor = { Color.Transparent },
    )
}

/**
 * Authentic cubic-bezier spring and ease curves extracted directly from com.pryshedko.mtisland
 * (zl0.java, jc1.java, f92.java).
 */

enum class IslandType {
    MEDIA,
    FLASHLIGHT,
    NOTIFICATION_ACTIVITY,
    CUSTOM,
}

fun secondaryBubbleThicknessDp(mainThicknessDp: Float, smaller: Boolean): Float =
    if (smaller) mainThicknessDp * 0.8f else mainThicknessDp

internal data class CompactAnnouncementText(
    val title: String,
    val subtitle: String,
    val titleOnRight: Boolean = false,
    val titleRange: IntRange? = null,
    val subtitleRange: IntRange? = null,
) {
    val effectiveTitleOnRight: Boolean
        get() = when {
            title.isNotBlank() && subtitle.isBlank() -> true
            title.isBlank() && subtitle.isNotBlank() -> false
            else -> titleOnRight
        }
    val leadingText get() = if (effectiveTitleOnRight) subtitle else title
    val trailingText get() = if (effectiveTitleOnRight) title else subtitle
    val leadingRange: IntRange? get() = if (effectiveTitleOnRight) subtitleRange else titleRange
    val trailingRange: IntRange? get() = if (effectiveTitleOnRight) titleRange else subtitleRange
    fun leadingColor(accent: Color): Color = if (effectiveTitleOnRight) accent.copy(alpha = 0.95f) else Color.White
    fun trailingColor(accent: Color): Color = if (effectiveTitleOnRight) Color.White else accent.copy(alpha = 0.95f)
    val label get() = listOf(leadingText, trailingText).filter(String::isNotBlank).joinToString(" · ")
}

internal fun AnnotatedString.Builder.appendAnnouncementSide(
    announcement: CompactAnnouncementText,
    leading: Boolean,
    accent: Color,
    reveal: Float,
) {
    val isTitle = leading != announcement.effectiveTitleOnRight
    val text = if (isTitle) announcement.title else announcement.subtitle
    if (text.isEmpty()) return
    val color = if (isTitle) Color.White else accent.copy(alpha = 0.95f)
    val start = length
    append(text)
    addStyle(SpanStyle(color = color), start, length)
    val range = (if (isTitle) announcement.titleRange else announcement.subtitleRange) ?: return
    val prefixLength = text.codePointCount(0, range.first)
    val suffixStart = range.last + 1
    val suffixLength = text.codePointCount(suffixStart, text.length)
    val fraction = reveal.coerceIn(0f, 1f)
    val visibleStart = text.offsetByCodePoints(range.first, -(prefixLength * fraction).toInt())
    val visibleEnd = text.offsetByCodePoints(suffixStart, (suffixLength * fraction).toInt())
    val hidden = SpanStyle(color = Color.Transparent)
    if (visibleStart > 0) addStyle(hidden, start, start + visibleStart)
    if (visibleEnd < text.length) addStyle(hidden, start + visibleEnd, length)
}

data class CompactMediaWings(val leadingDp: Float, val trailingDp: Float) {
    val widthDp: Float get() = leadingDp + trailingDp
    val trailingFraction: Float get() = if (widthDp > 0f) trailingDp / widthDp else 0.5f
}

internal fun compactMediaWings(extraWidthDp: Float, visualizerWidthDp: Float): CompactMediaWings {
    val visualizerWing = if (visualizerWidthDp > 0f) visualizerWidthDp + 8f else 0f
    val wing = maxOf(0f, extraWidthDp / 2f, visualizerWing)
    return CompactMediaWings(wing, wing)
}

internal fun secondaryBubbleIconSize(thickness: Dp): Dp =
    (thickness - 8.dp).coerceIn(12.dp, 20.dp)

internal fun compactEndInset(thickness: Dp, contentSize: Dp): Dp =
    ((thickness - contentSize) / 2f).coerceAtLeast(0.dp)

fun secondaryItemWidthDp(
    type: IslandType,
    thicknessDp: Float,
    isMiniPill: Boolean,
    flashlightStatus: String,
    activityStatus: String?,
    smaller: Boolean = false,
    hasEarbudBatteryLevels: Boolean = false,
    musicRightInfoExtentDp: Float = 0f,
    customRightInfoExtentDp: Float = 0f,
    statusTextWidthDp: Float = 0f,
): Float {
    if (!isMiniPill) return thicknessDp
    if (type == IslandType.NOTIFICATION_ACTIVITY && hasEarbudBatteryLevels) {
        return (compactRadialGaugeExtraDp(thicknessDp.dp) + secondaryEarbudRingGap).value
    }
    if (type == IslandType.MEDIA) {
        return if (musicRightInfoExtentDp > 0f) thicknessDp + musicRightInfoExtentDp + 12f else thicknessDp
    }
    if (type == IslandType.CUSTOM) {
        return if (customRightInfoExtentDp > 0f) thicknessDp + customRightInfoExtentDp + 10f else thicknessDp
    }
    val extra = when (type) {
        IslandType.CUSTOM, IslandType.MEDIA -> 0f
        IslandType.FLASHLIGHT -> if (flashlightStatus.isNotBlank()) 24f else 0f
        IslandType.NOTIFICATION_ACTIVITY -> when {
            activityStatus.isNullOrBlank() -> 0f
            activityStatus.length > 4 -> 34f
            else -> 24f
        }
    }
    val width = thicknessDp + extra
    if (!smaller || extra == 0f) return maxOf(width, thicknessDp + statusTextWidthDp)

    val tighterWidth = width - 4f
    // Leave room for the icon and gauge when the gauge reaches its minimum diameter.
    val thickness = thicknessDp.dp
    val icon = secondaryBubbleIconSize(thickness)
    val ring = compactBatteryRingDiameter(thickness)
    val iconInset = ((thickness - icon) / 2f).coerceAtLeast(4.dp)
    val ringInset = compactEndInset(thickness, ring)
    val gaugeWidth = (iconInset + icon + 2.dp + ring + ringInset).value
    return maxOf(maxOf(tighterWidth, gaugeWidth).coerceAtMost(width), thicknessDp + statusTextWidthDp)
}

internal fun squircleShape(
    radiusPx: Float,
    curvatureFactor: Float = 0.8f,
    topLeftRadiusPx: Float = radiusPx,
    topRightRadiusPx: Float = radiusPx,
    bottomRightRadiusPx: Float = radiusPx,
    bottomLeftRadiusPx: Float = radiusPx,
) = GenericShape { size, _ ->
    val radius = radiusPx.coerceAtMost(minOf(size.width, size.height) / 2f)
    val topLeft = topLeftRadiusPx.coerceIn(0f, radius)
    val topRight = topRightRadiusPx.coerceIn(0f, radius)
    val bottomRight = bottomRightRadiusPx.coerceIn(0f, radius)
    val bottomLeft = bottomLeftRadiusPx.coerceIn(0f, radius)

    moveTo(topLeft, 0f)
    lineTo(size.width - topRight, 0f)
    cubicTo(
        size.width - topRight + topRight * curvatureFactor,
        0f,
        size.width,
        topRight - topRight * curvatureFactor,
        size.width,
        topRight,
    )
    lineTo(size.width, size.height - bottomRight)
    cubicTo(
        size.width,
        size.height - bottomRight + bottomRight * curvatureFactor,
        size.width - bottomRight + bottomRight * curvatureFactor,
        size.height,
        size.width - bottomRight,
        size.height,
    )
    lineTo(bottomLeft, size.height)
    cubicTo(
        bottomLeft - bottomLeft * curvatureFactor,
        size.height,
        0f,
        size.height - bottomLeft + bottomLeft * curvatureFactor,
        0f,
        size.height - bottomLeft,
    )
    lineTo(0f, topLeft)
    cubicTo(
        0f,
        topLeft - topLeft * curvatureFactor,
        topLeft - topLeft * curvatureFactor,
        0f,
        topLeft,
        0f,
    )
    close()
}

/** Collects high-frequency media position into a State so draw/animation phases can read it without recomposing parents. */
@Composable
internal fun rememberLiveMediaPositionMs(
    mediaInfo: MediaTrackInfo,
    useLiveStream: Boolean = true,
): State<Long> {
    val live = useLiveStream && mediaInfo.hasMedia
    val position = remember { mutableLongStateOf(mediaInfo.positionMs) }
    LaunchedEffect(mediaInfo.title, mediaInfo.artist, mediaInfo.playerPackageName, live) {
        if (live) {
            position.longValue = MediaPlaybackState.positionMs.value
            MediaPlaybackState.positionMs.collect { pos -> position.longValue = pos }
        }
    }
    LaunchedEffect(live, mediaInfo.positionMs) {
        if (!live) position.longValue = mediaInfo.positionMs
    }
    return position
}

/**
 * Sweeps song playback progress along the perimeter of the fluid morphing capsule/card.
 * Accurately traces from 12 o'clock (top center above the camera cutout) clockwise,
 * dynamically matching the container's animated width, height, and corner radius.
 */
fun Modifier.islandFluidProgressBorder(
    progressFraction: Float,
    cornerRadius: Dp,
    shape: Shape,
    strokeWidth: Dp = 0.75.dp,
    trackColor: Color = Color(0x30FFFFFF),
    progressColor: Color = Color(0xFFA5C8FF),
): Modifier = islandFluidProgressBorder(
    progressFraction = { progressFraction },
    cornerRadius = cornerRadius,
    shape = shape,
    strokeWidth = strokeWidth,
    trackColor = { trackColor },
    progressColor = { progressColor },
)

/**
 * Draw-cached variant of [islandFluidProgressBorder] that reads progress and color lambdas
 * strictly in the draw phase, avoiding per-frame path allocations and parent recompositions.
 */
fun Modifier.islandFluidProgressBorder(
    progressFraction: (() -> Float)?,
    cornerRadius: Dp,
    shape: Shape,
    strokeWidth: Dp = 0.75.dp,
    trackColor: () -> Color = { Color(0x30FFFFFF) },
    progressColor: () -> Color = { Color(0xFFA5C8FF) },
): Modifier = this.drawWithCache {
    val strokePx = strokeWidth.toPx()
    val halfStroke = strokePx / 2f
    // Expand only the drawing bounds: the camera and surface keep their original size.
    val expandedSize = Size(size.width + strokePx, size.height + strokePx)
    val w = expandedSize.width
    val h = expandedSize.height
    // A newly appearing secondary dot can be smaller than the outline for a frame.
    // Its content may draw, but the border has no valid path until it grows.
    val validBounds = w > strokePx && h > strokePx
    val outline = if (validBounds) shape.createOutline(expandedSize, layoutDirection, this) else null
    val roundedTrackPath = (outline as? Outline.Rounded)?.let { Path().apply { addRoundRect(it.roundRect) } }
    val trackStroke = Stroke(width = strokePx)
    val hasProgress = progressFraction != null
    val progressStroke = if (hasProgress) Stroke(width = strokePx, cap = StrokeCap.Round) else null
    val progressSegment = if (hasProgress) Path() else null
    val pathMeasure = if (hasProgress) PathMeasure() else null
    var startDistance = 0f

    if (hasProgress && validBounds && outline != null && pathMeasure != null) {
        if (outline is Outline.Generic) {
            pathMeasure.setPath(outline.path, forceClosed = false)
            val squircleRadius = cornerRadius.toPx().coerceAtMost(minOf(w, h) / 2f)
            startDistance = ((w / 2f) - squircleRadius).coerceIn(0f, pathMeasure.length)
        } else {
            val rPx = (cornerRadius.toPx() + halfStroke).coerceIn(0f, minOf(w, h) / 2f)
            val centerX = w / 2f
            val perimeterPath = Path().apply {
                moveTo(centerX, 0f)
                lineTo(w - rPx, 0f)
                arcTo(
                    rect = Rect(w - 2 * rPx, 0f, w, 2 * rPx),
                    startAngleDegrees = -90f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                lineTo(w, h - rPx)
                arcTo(
                    rect = Rect(w - 2 * rPx, h - 2 * rPx, w, h),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                lineTo(rPx, h)
                arcTo(
                    rect = Rect(0f, h - 2 * rPx, 2 * rPx, h),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                lineTo(0f, rPx)
                arcTo(
                    rect = Rect(0f, 0f, 2 * rPx, 2 * rPx),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                lineTo(centerX, 0f)
            }
            pathMeasure.setPath(perimeterPath, forceClosed = true)
            startDistance = 0f
        }
    }

    onDrawWithContent {
        drawContent()
        if (!validBounds || outline == null) return@onDrawWithContent

        val currentTrackColor = trackColor()
        val currentProgressColor = if (hasProgress) progressColor() else Color.Transparent
        val currentFraction = progressFraction?.invoke()?.coerceIn(0f, 1f) ?: 0f
        val drawTrack = currentTrackColor.alpha > 0.001f
        val drawProgress = hasProgress && currentFraction > 0.002f && currentProgressColor.alpha > 0.001f
        if (!drawTrack && !drawProgress) return@onDrawWithContent

        inset(-halfStroke) {
            // 1. Ambient hairline outline follows the surface shape, including the expanded squircle.
            if (drawTrack) {
                when (outline) {
                    is Outline.Generic -> drawPath(
                        path = outline.path,
                        color = currentTrackColor,
                        style = trackStroke,
                    )
                    is Outline.Rounded -> roundedTrackPath?.let { path ->
                        drawPath(
                            path = path,
                            color = currentTrackColor,
                            style = trackStroke,
                        )
                    }
                    is Outline.Rectangle -> drawRect(
                        color = currentTrackColor,
                        topLeft = Offset(outline.rect.left, outline.rect.top),
                        size = Size(outline.rect.width, outline.rect.height),
                        style = trackStroke,
                    )
                }
            }

            // 2. Sweeping active progress arc
            if (drawProgress && pathMeasure != null && progressSegment != null && progressStroke != null && pathMeasure.length > 0f) {
                pathMeasure.extractWrappedSegment(
                    startDistance = startDistance,
                    segmentLength = pathMeasure.length * currentFraction,
                    clockwise = true,
                    destination = progressSegment,
                )
                drawPath(
                    path = progressSegment,
                    color = currentProgressColor,
                    style = progressStroke,
                )
            }
        }
    }
}

@Language("AGSL")
internal const val PROGRESSIVE_BLUR_SHADER = """
    uniform shader composable;
    uniform float2 size;
    uniform float direction; // 0 = L->R (curved arc), 1 = T->B (curved arc), 2 = B->T, 3 = 2D (expanded island leak)
    uniform float maxBlur;
    uniform float startFraction;
    uniform float uTopSeam;
    uniform float uRightSeam;
    uniform float uDotRadius;

    const float GOLDEN_ANGLE = 2.39996323;

    float gaussian(float r, float sigma) {
        return exp(-0.5 * (r * r) / (sigma * sigma));
    }

    half4 main(float2 coord) {
        float progress = 0.0;
        float fadeFactor = 1.0;

        if (direction < 0.5) {
            // ONLY blur and fade on the RIGHT side towards the dot:
            // The left perimeter and body of the album art remain 100% unblurred and solid.
            // The right boundary curves outward in the center like a circular dome: )
            float yc = size.y * 0.5;
            float dy = coord.y - yc;
            float rCurve = size.y * 0.85;
            float curveOffset = rCurve - sqrt(max(rCurve * rCurve - dy * dy, 0.0));
            float xEff = coord.x + curveOffset;

            float blurStart = size.x * 0.40;
            float blurEnd = size.x * 0.90;
            float blurT = clamp((xEff - blurStart) / max(blurEnd - blurStart, 1.0), 0.0, 1.0);
            progress = smoothstep(0.0, 1.0, blurT);

            float fadeStart = size.x * 0.50;
            float fadeEnd = size.x * 0.96;
            float fadeT = clamp((xEff - fadeStart) / max(fadeEnd - fadeStart, 1.0), 0.0, 1.0);
            fadeFactor = 1.0 - smoothstep(0.0, 1.0, fadeT);
        } else if (direction < 1.5) {
            // Landscape: ONLY blur and fade on the BOTTOM side towards the dot
            float xc = size.x * 0.5;
            float dx = coord.x - xc;
            float rCurve = size.x * 0.85;
            float curveOffset = rCurve - sqrt(max(rCurve * rCurve - dx * dx, 0.0));
            float yEff = coord.y + curveOffset;

            float blurStart = size.y * 0.40;
            float blurEnd = size.y * 0.90;
            float blurT = clamp((yEff - blurStart) / max(blurEnd - blurStart, 1.0), 0.0, 1.0);
            progress = smoothstep(0.0, 1.0, blurT);

            float fadeStart = size.y * 0.50;
            float fadeEnd = size.y * 0.96;
            float fadeT = clamp((yEff - fadeStart) / max(fadeEnd - fadeStart, 1.0), 0.0, 1.0);
            fadeFactor = 1.0 - smoothstep(0.0, 1.0, fadeT);
        } else if (direction < 2.5) {
            // Vertical: bottom (0) -> top (1) with startFraction leak
            float t = 1.0 - (coord.y / size.y);
            progress = clamp((t - startFraction) / max(1.0 - startFraction, 0.001), 0.0, 1.0);
        } else if (direction < 3.5) {
            // Direction 3: 2D leak for expanded island
            float leakTop = 20.0;
            float topBound = uTopSeam + leakTop;
            float progTop = clamp((topBound - coord.y) / max(topBound, 1.0), 0.0, 1.0);

            float leakRight = 24.0;
            float rightBound = uRightSeam - leakRight;
            float progRight = clamp((coord.x - rightBound) / max(size.x - rightBound, 1.0), 0.0, 1.0);
            progress = max(progTop, progRight);
        } else if (direction < 4.5) {
            // Direction 4: Mirrored portrait right wing (blur & fade on LEFT side towards the dot)
            float yc = size.y * 0.5;
            float dy = coord.y - yc;
            float rCurve = size.y * 0.85;
            float curveOffset = rCurve - sqrt(max(rCurve * rCurve - dy * dy, 0.0));
            float xEff = (size.x - coord.x) + curveOffset;

            float blurStart = size.x * 0.40;
            float blurEnd = size.x * 0.90;
            float blurT = clamp((xEff - blurStart) / max(blurEnd - blurStart, 1.0), 0.0, 1.0);
            progress = smoothstep(0.0, 1.0, blurT);

            float fadeStart = size.x * 0.50;
            float fadeEnd = size.x * 0.96;
            float fadeT = clamp((xEff - fadeStart) / max(fadeEnd - fadeStart, 1.0), 0.0, 1.0);
            fadeFactor = 1.0 - smoothstep(0.0, 1.0, fadeT);
        } else {
            // Direction 5: Mirrored landscape bottom wing (blur & fade on TOP side towards the dot)
            float xc = size.x * 0.5;
            float dx = coord.x - xc;
            float rCurve = size.x * 0.85;
            float curveOffset = rCurve - sqrt(max(rCurve * rCurve - dx * dx, 0.0));
            float yEff = (size.y - coord.y) + curveOffset;

            float blurStart = size.y * 0.40;
            float blurEnd = size.y * 0.90;
            float blurT = clamp((yEff - blurStart) / max(blurEnd - blurStart, 1.0), 0.0, 1.0);
            progress = smoothstep(0.0, 1.0, blurT);

            float fadeStart = size.y * 0.50;
            float fadeEnd = size.y * 0.96;
            float fadeT = clamp((yEff - fadeStart) / max(fadeEnd - fadeStart, 1.0), 0.0, 1.0);
            fadeFactor = 1.0 - smoothstep(0.0, 1.0, fadeT);
        }

        // If completely faded out past the fade edge, return transparent black immediately
        if (fadeFactor <= 0.001) {
            return half4(0.0, 0.0, 0.0, 0.0);
        }

        float blurFactor = smoothstep(0.0, 1.0, progress);
        float currentRadius = blurFactor * maxBlur;

        if (currentRadius < 0.5) {
            return composable.eval(coord) * fadeFactor;
        }

        half4 accumColor = half4(0.0);
        float accumWeight = 0.0;
        float sigma = max(currentRadius * 0.45, 0.8);

        float centerWeight = gaussian(0.0, sigma);
        accumColor += composable.eval(coord) * centerWeight;
        accumWeight += centerWeight;

        const int SAMPLES = 24;
        for (int i = 0; i < SAMPLES; ++i) {
            float fi = float(i);
            float r = sqrt((fi + 0.5) / float(SAMPLES)) * currentRadius;
            float theta = fi * GOLDEN_ANGLE;
            float2 offset = float2(cos(theta), sin(theta)) * r;
            float weight = gaussian(r, sigma);

            accumColor += composable.eval(coord + offset) * weight;
            accumWeight += weight;
        }

        // The fade factor is applied AFTER blur accumulation, ensuring the blur is fully faded
        return (accumColor / accumWeight) * fadeFactor;
    }

"""

@Language("AGSL")
internal const val ORGANIC_SCOOP_FADE_SHADER = """
    uniform float2 uSize;
    uniform float2 uDotCenter;
    uniform float uDotRadius;
    uniform float uScoopDepth;
    uniform float uFadeWidth;
    uniform float uHalfWidth;
    uniform float uCurveExp;

    float scoopY(float x) {
        float dist = abs(x - uDotCenter.x);
        float t = clamp(1.0 - (dist / uHalfWidth), 0.0, 1.0);
        
        // Perfectly symmetrical smooth sine bump
        float bump = sin(t * 1.5707963);
        bump = pow(max(bump, 0.0), 1.5);
        return bump * uScoopDepth;
    }

    half4 main(float2 coord) {
        // Guaranteed solid black over the physical camera cutout
        if (length(coord - uDotCenter) <= uDotRadius) {
            return half4(0.0, 0.0, 0.0, 1.0);
        }

        float sy = scoopY(coord.x);
        float diff = coord.y - sy;
        
        if (diff <= 0.0) {
            return half4(0.0, 0.0, 0.0, 1.0);
        }
        
        if (diff >= uFadeWidth) {
            return half4(0.0, 0.0, 0.0, 0.0);
        }
        
        float alpha = pow(max(smoothstep(uFadeWidth, 0.0, diff), 0.0), uCurveExp);
        return half4(0.0, 0.0, 0.0, alpha);
    }

"""

private class ProgressiveBlurCache {
    var width = Float.NaN
    var height = Float.NaN
    var direction = -1
    var maxBlurPx = Float.NaN
    var startFraction = Float.NaN
    var topSeamPx = Float.NaN
    var rightSeamPx = Float.NaN
    var dotRadiusPx = Float.NaN
    var effect: ComposeRenderEffect? = null
}

@Composable
internal fun Modifier.progressiveBlur(
    direction: Int, // 0 = L->R, 1 = T->B, 2 = B->T, 3 = 2D leak
    maxBlurDp: Dp = 16.dp,
    startFraction: Float = 0f,
    topSeamPx: Float = 0f,
    rightSeamPx: Float = 0f,
    dotRadiusPx: Float = 0f,
): Modifier {
    val density = LocalDensity.current
    val maxBlurPx = with(density) { maxBlurDp.toPx() }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(PROGRESSIVE_BLUR_SHADER) }
        val cache = remember { ProgressiveBlurCache() }
        return this.graphicsLayer {
            if (size.width > 0f && size.height > 0f) {
                if (cache.effect == null ||
                    cache.width != size.width ||
                    cache.height != size.height ||
                    cache.direction != direction ||
                    cache.maxBlurPx != maxBlurPx ||
                    cache.startFraction != startFraction ||
                    cache.topSeamPx != topSeamPx ||
                    cache.rightSeamPx != rightSeamPx ||
                    cache.dotRadiusPx != dotRadiusPx
                ) {
                    shader.setFloatUniform("size", size.width, size.height)
                    shader.setFloatUniform("direction", direction.toFloat())
                    shader.setFloatUniform("maxBlur", maxBlurPx)
                    shader.setFloatUniform("startFraction", startFraction)
                    shader.setFloatUniform("uTopSeam", topSeamPx)
                    shader.setFloatUniform("uRightSeam", rightSeamPx)
                    shader.setFloatUniform("uDotRadius", dotRadiusPx)
                    cache.width = size.width
                    cache.height = size.height
                    cache.direction = direction
                    cache.maxBlurPx = maxBlurPx
                    cache.startFraction = startFraction
                    cache.topSeamPx = topSeamPx
                    cache.rightSeamPx = rightSeamPx
                    cache.dotRadiusPx = dotRadiusPx
                    cache.effect = RenderEffect.createRuntimeShaderEffect(shader, "composable")
                        .asComposeRenderEffect()
                }
                renderEffect = cache.effect
            }
        }
    } else {
        return this
    }
}

@android.annotation.SuppressLint("RtlHardcoded")
internal fun createOverlayWindowParams(
    width: Int,
    height: Int,
    windowType: Int,
    flags: Int,
    x: Int = 0,
    y: Int = 0,
): android.view.WindowManager.LayoutParams = android.view.WindowManager.LayoutParams(
    width,
    height,
    windowType,
    flags,
    android.graphics.PixelFormat.TRANSLUCENT,
).apply {
    gravity = android.view.Gravity.TOP or android.view.Gravity.LEFT
    this.x = x
    this.y = y
    windowAnimations = 0
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
        fitInsetsSides = 0
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
}
