package ca.saboor.larpdot.ui.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.util.lerp
import ca.saboor.larpdot.cutout.CompactContentAlignment
import ca.saboor.larpdot.cutout.CutoutEdge
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/** Physical screen pixels, rounded outward so no part of an island loses touch input. */
data class IslandTouchRegion(val left: Int, val top: Int, val width: Int, val height: Int)

internal const val ISLAND_TOUCH_PADDING_DP = 6f

/** Laid out compact bounds and the content split used to draw that same frame. */
internal data class CompactIslandFrame(
    val bounds: Rect,
    val trailingFraction: Float = 0.5f,
    val announcing: Boolean = false,
    val isMiniPill: Boolean = false,
    val smallerSecondary: Boolean = false,
    val isSecondary: Boolean = false,
    val cutoutSpanDp: Float? = null,
    val cornerRadiusDp: Float? = null,
    val upperCornerRadiusDp: Float? = null,
    val wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    val attachedBounds: Rect? = null,
    val wingGapDp: Float = 0f,
    val outlineColor: Color = Color.Unspecified,
) {
    fun toward(target: CompactIslandFrame, fraction: Float): CompactIslandFrame {
        if (fraction <= 0f) return this
        if (fraction >= 1f) return target
        fun interpolateBounds(start: Rect, end: Rect) = Rect(
            lerp(start.left, end.left, fraction),
            lerp(start.top, end.top, fraction),
            lerp(start.right, end.right, fraction),
            lerp(start.bottom, end.bottom, fraction),
        )
        return copy(
            bounds = interpolateBounds(bounds, target.bounds),
            attachedBounds = if (attachedBounds != null || target.attachedBounds != null) {
                interpolateBounds(attachedBounds ?: bounds, target.attachedBounds ?: target.bounds)
            } else null,
            cornerRadiusDp = if (cornerRadiusDp != null && target.cornerRadiusDp != null) {
                lerp(cornerRadiusDp, target.cornerRadiusDp, fraction)
            } else cornerRadiusDp,
            upperCornerRadiusDp = if (upperCornerRadiusDp != null && target.upperCornerRadiusDp != null) {
                lerp(upperCornerRadiusDp, target.upperCornerRadiusDp, fraction)
            } else upperCornerRadiusDp,
            trailingFraction = lerp(trailingFraction, target.trailingFraction, fraction),
            wingGapDp = lerp(wingGapDp, target.wingGapDp, fraction),
        )
    }

    fun attachedShoulderWidths(edge: CutoutEdge): Pair<Float, Float>? = attachedBounds?.let { outline ->
        if (edge == CutoutEdge.TOP || edge == CutoutEdge.BOTTOM) {
            (bounds.left - outline.left).coerceAtLeast(0f) to (outline.right - bounds.right).coerceAtLeast(0f)
        } else {
            (bounds.top - outline.top).coerceAtLeast(0f) to (outline.bottom - bounds.bottom).coerceAtLeast(0f)
        }
    }
}

internal fun islandBodyCornerLimit(span: Float, depth: Float, attached: Boolean): Float =
    minOf(span / 2f, if (attached) depth else depth / 2f)

fun islandTouchRegion(bounds: List<Rect>, paddingPx: Float): IslandTouchRegion? {
    val visible = bounds.filter { it.width > 0f && it.height > 0f }
    if (visible.isEmpty()) return null
    val left = floor(visible.minOf { it.left } - paddingPx).toInt()
    val top = floor(visible.minOf { it.top } - paddingPx).toInt().coerceAtLeast(0)
    val right = ceil(visible.maxOf { it.right } + paddingPx).toInt()
    val bottom = ceil(visible.maxOf { it.bottom } + paddingPx).toInt()
    return IslandTouchRegion(left, top, right - left, bottom - top)
}

/** Route a press in the touch window's padding to the closest compact pill or bubble. */
internal fun compactIslandPressOffset(
    position: Offset,
    bounds: List<Rect>,
    paddingPx: Float,
): Offset {
    if (bounds.any { it.contains(position) }) return Offset.Zero
    var nearestBounds: Rect? = null
    var nearestDistance = Float.POSITIVE_INFINITY
    for (rect in bounds) {
        if (rect.isEmpty || !rect.inflate(paddingPx).contains(position)) continue
        val edge = Offset(
            position.x.coerceIn(rect.left, rect.right),
            position.y.coerceIn(rect.top, rect.bottom),
        )
        val distance = (edge - position).getDistanceSquared()
        if (distance < nearestDistance) {
            nearestBounds = rect
            nearestDistance = distance
        }
    }
    val target = nearestBounds ?: return Offset.Zero
    // Leave room for small finger movements on the axis where the press started outside.
    fun insideEdge(value: Float, start: Float, end: Float): Float {
        val inset = minOf(paddingPx / 2f, (end - start) / 2f)
        return when {
            value < start -> start + inset
            value >= end -> end - inset
            else -> value
        }
    }
    return Offset(
        insideEdge(position.x, target.left, target.right),
        insideEdge(position.y, target.top, target.bottom),
    ) - position
}

/**
 * Computes the touch-forwarding bounds for both compact and expanded islands using one path.
 * Expanded mode fits strictly to the expanded card (outside touches pass through and dismiss
 * via FLAG_WATCH_OUTSIDE_TOUCH); collapsing or idle returns only compact bounds or empty.
 */
internal fun activeIslandTouchBounds(
    isExpanded: Boolean,
    expandedBounds: Rect?,
    compactBounds: Rect?,
    secondaryBounds: List<Rect>,
    swipeDownBounds: Rect? = null,
): List<Rect> = if (isExpanded) {
    listOfNotNull(expandedBounds ?: compactBounds ?: swipeDownBounds)
} else {
    buildList {
        compactBounds?.let(::add)
        addAll(secondaryBounds)
        swipeDownBounds?.let(::add)
    }
}

/** Sensitivity profiles for the swipe-down-from-camera custom island gesture. */
enum class SwipeDownSensitivity(
    val key: String,
    val label: String,
    val description: String,
    val edgeHalfExtraDp: Float,
    val minEdgeHalfDp: Float,
    val inwardReachExtraDp: Float,
    val belowStatusBarExtraDp: Float,
    val triggerDyDp: Float,
    val angleRatio: Float,
    val commitProgress: Float,
    val commitVelocityDpPerSec: Float,
) {
    TIGHT(
        key = "tight",
        label = "Tight",
        description = "Smaller touch zone around the camera with a narrow lip below the status bar",
        edgeHalfExtraDp = 26f,
        minEdgeHalfDp = 42f,
        inwardReachExtraDp = 10f,
        belowStatusBarExtraDp = 12f,
        triggerDyDp = 10f,
        angleRatio = 0.9f,
        commitProgress = 0.30f,
        commitVelocityDpPerSec = 260f,
    ),
    BALANCED(
        key = "balanced",
        label = "Balanced",
        description = "Balanced touch zone extending slightly below the status bar for finger-held pull-down",
        edgeHalfExtraDp = 40f,
        minEdgeHalfDp = 56f,
        inwardReachExtraDp = 16f,
        belowStatusBarExtraDp = 20f,
        triggerDyDp = 6f,
        angleRatio = 0.7f,
        commitProgress = 0.22f,
        commitVelocityDpPerSec = 180f,
    ),
    EASY(
        key = "easy",
        label = "Easy",
        description = "Wider camera touch zone with extra reach below the status bar for effortless pull-down",
        edgeHalfExtraDp = 56f,
        minEdgeHalfDp = 72f,
        inwardReachExtraDp = 24f,
        belowStatusBarExtraDp = 28f,
        triggerDyDp = 4f,
        angleRatio = 0.55f,
        commitProgress = 0.14f,
        commitVelocityDpPerSec = 120f,
    );

    companion object {
        fun fromKey(key: String?): SwipeDownSensitivity =
            entries.firstOrNull { it.key == key || it.name == key } ?: BALANCED
    }
}

/**
 * Generous touch zone anchored to the screen edge around the camera dot for the swipe-down
 * custom island. In portrait mode, extends past [statusBarBottomPx] so starting a drag just
 * below the status bar avoids SystemUI's top-edge notification shade gesture monitor.
 */
internal fun cameraDotSwipeBounds(
    cameraCenterX: Float,
    cameraCenterY: Float,
    cameraRadiusPx: Float,
    screenWidthPx: Float,
    density: Float,
    isLandscape: Boolean,
    sensitivity: SwipeDownSensitivity = SwipeDownSensitivity.BALANCED,
    statusBarBottomPx: Float = 0f,
    wideIdleSwipe: Boolean = false,
): Rect {
    val safeRadius = cameraRadiusPx.coerceAtLeast(12f * density)
    val alongEdgeHalf = maxOf(safeRadius + sensitivity.edgeHalfExtraDp * density, sensitivity.minEdgeHalfDp * density)
    val inwardReach = safeRadius + sensitivity.inwardReachExtraDp * density
    return if (isLandscape) {
        val onLeft = cameraCenterX < screenWidthPx / 2f
        val left = if (onLeft) 0f else (cameraCenterX - inwardReach).coerceAtLeast(0f)
        val right = if (onLeft) (cameraCenterX + inwardReach).coerceAtMost(screenWidthPx) else screenWidthPx
        val top = (cameraCenterY - alongEdgeHalf).coerceAtLeast(0f)
        val bottom = cameraCenterY + alongEdgeHalf
        Rect(left, top, right, bottom)
    } else {
        // Add a finger-width on each side without intercepting touches farther down.
        val halfWidth = alongEdgeHalf + if (wideIdleSwipe) 48f * density else 0f
        val left = (cameraCenterX - halfWidth).coerceAtLeast(0f)
        val right = (cameraCenterX + halfWidth).coerceAtMost(screenWidthPx)
        val cameraBottom = cameraCenterY + inwardReach
        val belowStatusBarBottom = if (statusBarBottomPx > 0f) {
            statusBarBottomPx + sensitivity.belowStatusBarExtraDp * density
        } else 0f
        val bottom = maxOf(cameraBottom, belowStatusBarBottom)
        Rect(left, 0f, right, bottom)
    }
}

/** Content-independent camera geometry, in dp. */
data class IslandCameraGeometry(val diameter: Float, val thickness: Float, val cornerRadius: Float)

/** Keep the track and the scrubber on the same inset as the card changes width. */
internal fun musicPlayerInsetDp(widthDp: Float) = (widthDp * .045f).coerceIn(16f, 18f)

internal fun musicArtworkGapDp(widthDp: Float) = (widthDp * .03f).coerceIn(10f, 12f)

// The header centers taller artwork around text pushed down by the cutout.
// Preserve its previous top clearance so a tighter side inset frees room for text.
internal fun musicArtworkTopPaddingDp(sideInset: Float, clearance: Float) =
    maxOf(sideInset, minOf(clearance, 22f))

/** Vertical placement and square size for album art beside track info in horizontal music layouts. */
internal data class ExpandedHeaderArtworkLayout(
    val artworkTopDp: Float,
    val artworkSizeDp: Float,
    val infoTopDp: Float,
)

/**
 * Computes square artwork placement and size alongside track info for horizontal expanded music
 * layouts:
 * - Top padding above artwork matches [startPaddingDp] (unless a top-left camera leaves no room).
 * - Artwork matches [infoHeightDp], and expands by 2x the camera clearance offset whenever the
 *   camera pushes track info below [artworkTopDp], keeping track info vertically centered.
 */
internal fun expandedHeaderArtworkLayout(
    startPaddingDp: Float,
    topContentInsetDp: Float,
    cutoutStartDp: Float,
    baseArtworkSizeDp: Float,
    infoHeightDp: Float,
    maxWidthForArtworkDp: Float,
    topPaddingDp: Float = startPaddingDp,
): ExpandedHeaderArtworkLayout {
    val overlapsCamera = topContentInsetDp > topPaddingDp
    val widthBesideCamera = (cutoutStartDp - startPaddingDp - 8f).coerceAtLeast(0f)
    val canSitBesideCamera = !overlapsCamera || widthBesideCamera >= 32f
    val artworkTopDp = if (canSitBesideCamera) topPaddingDp else maxOf(topPaddingDp, topContentInsetDp)
    val cameraWidthCap = if (overlapsCamera && canSitBesideCamera) widthBesideCamera else Float.POSITIVE_INFINITY
    val maxArtworkSize = minOf(cameraWidthCap, maxWidthForArtworkDp).coerceAtLeast(32f)
    val minArtworkSize = minOf(baseArtworkSizeDp, maxArtworkSize)
    val minInfoTop = maxOf(artworkTopDp, topContentInsetDp)
    val topGap = (minInfoTop - artworkTopDp).coerceAtLeast(0f)
    val desiredSize = if (infoHeightDp > 0f) {
        maxOf(baseArtworkSizeDp, infoHeightDp + 2f * topGap)
    } else {
        baseArtworkSizeDp
    }
    val artworkSizeDp = desiredSize.coerceIn(minArtworkSize, maxArtworkSize)
    val centeredInfoTop = artworkTopDp + (artworkSizeDp - infoHeightDp) / 2f
    val infoTopDp = maxOf(minInfoTop, centeredInfoTop)
    return ExpandedHeaderArtworkLayout(
        artworkTopDp = artworkTopDp,
        artworkSizeDp = artworkSizeDp,
        infoTopDp = infoTopDp,
    )
}

fun islandCameraGeometry(radiusPx: Float, density: Float): IslandCameraGeometry {
    val diameter = (if (radiusPx > 0f) radiusPx * 2f / density else 24f).coerceIn(16f, 36f)
    return IslandCameraGeometry(diameter, diameter, diameter / 2f)
}

internal enum class CompactWingPlacement { SPLIT, LEADING, TRAILING }

internal fun compactWingPlacement(
    leadingRoom: Float,
    trailingRoom: Float,
    minimumWingRoom: Float,
    alignment: CompactContentAlignment = CompactContentAlignment.AUTO,
): CompactWingPlacement =
    when (alignment) {
        CompactContentAlignment.LEFT -> CompactWingPlacement.LEADING
        CompactContentAlignment.RIGHT -> CompactWingPlacement.TRAILING
        CompactContentAlignment.AUTO -> when {
            leadingRoom < minimumWingRoom && trailingRoom >= minimumWingRoom -> CompactWingPlacement.TRAILING
            trailingRoom < minimumWingRoom && leadingRoom >= minimumWingRoom -> CompactWingPlacement.LEADING
            else -> CompactWingPlacement.SPLIT
        }
    }

/** Keep the split if putting both items on the open side would squeeze them even more. */
internal fun compactPairPlacement(
    leadingRoom: Float,
    trailingRoom: Float,
    wings: CompactMediaWings,
    minimum: Float,
    halfPixel: Float,
): CompactWingPlacement {
    val leadingFits = leadingRoom + halfPixel >= wings.leadingDp
    val trailingFits = trailingRoom + halfPixel >= wings.trailingDp
    if (leadingFits == trailingFits) return CompactWingPlacement.SPLIT

    val open = if (leadingFits) leadingRoom else trailingRoom
    val tight = if (leadingFits) trailingRoom else leadingRoom
    val needed = if (leadingFits) wings.trailingDp else wings.leadingDp
    val pairedScale = (open / wings.widthDp).coerceAtMost(1f)
    if (tight >= minimum && tight + halfPixel >= needed * pairedScale) return CompactWingPlacement.SPLIT
    return if (leadingFits) CompactWingPlacement.LEADING else CompactWingPlacement.TRAILING
}

internal fun compactSplitRequest(
    measured: CompactMediaWings, textMinimum: CompactMediaWings?, diameter: Float,
): CompactMediaWings {
    fun needed(width: Float, text: Float?): Float = when {
        text != null && text > 0f -> text
        width <= 0f -> 0f
        // fitWingsOnOneSide preserves the full graphic beside a readable label.
        // A wide logo can take more than the camera diameter in that layout.
        textMinimum != null && textMinimum.widthDp > 0f -> width.coerceAtLeast(diameter / 2f)
        else -> width.coerceIn(diameter / 2f, diameter)
    }
    return CompactMediaWings(
        needed(measured.leadingDp, textMinimum?.leadingDp),
        needed(measured.trailingDp, textMinimum?.trailingDp),
    )
}

/** Trim padding opposite a status icon, allowing for a bubble beside the shorter wing. */
internal fun fitSplitWings(
    left: Float, right: Float, content: CompactMediaWings, extraLeft: Float,
): CompactMediaWings {
    return CompactMediaWings(
        minOf(left, maxOf(content.leadingDp, right + (-extraLeft).coerceAtLeast(0f))),
        minOf(right, maxOf(content.trailingDp, left + extraLeft.coerceAtLeast(0f))),
    )
}

internal fun CompactMediaWings.sparePadding(spans: Offset) = Offset(
    (spans.x - leadingDp).coerceAtLeast(0f),
    (spans.y - trailingDp).coerceAtLeast(0f),
)

/** Give up only as much padding as the visible bubbles can replace. */
internal fun balanceBubbleSpans(spans: Offset, padding: Offset, extraLeft: Float): Offset {
    // Status icons may have shortened one side already.
    val imbalance = spans.x - spans.y + extraLeft
    return Offset(
        (spans.x - minOf(padding.x, extraLeft, imbalance).coerceAtLeast(0f)).coerceAtLeast(0f),
        (spans.y - minOf(padding.y, -extraLeft, -imbalance).coerceAtLeast(0f)).coerceAtLeast(0f),
    )
}

/** Only commit the whole stack to one side when the other side is unusable.
 * Otherwise place the bubbles first and fit the primary into the remaining space. */
internal fun compactStackPlacement(
    configured: CompactWingPlacement,
    leadingRoom: Float,
    trailingRoom: Float,
    minimumWing: Float,
): CompactWingPlacement = if (configured == CompactWingPlacement.SPLIT) {
    compactWingPlacement(leadingRoom, trailingRoom, minimumWing)
} else configured

/** Prefer the normal split. If a label must cover icons, minimize how much it covers. */
internal fun readableWingPlacement(
    left: Float, right: Float, split: CompactMediaWings, halfPixel: Float,
    labelInsets: CompactMediaWings? = null,
    iconMinimum: Float = Float.POSITIVE_INFINITY,
): CompactWingPlacement {
    // Label padding can touch a status icon. A scalable logo keeps its padding
    // and fits inside the remaining width. Grouping still costs its full width.
    fun fits(room: Float, width: Float, labelInset: Float): Boolean =
        if (labelInset > 0f) room + labelInset + halfPixel >= width
        else room + halfPixel >= minOf(width, iconMinimum)
    if (labelInsets != null && split.leadingDp > 0f && split.trailingDp > 0f &&
        fits(left, split.leadingDp, labelInsets.leadingDp) &&
        fits(right, split.trailingDp, labelInsets.trailingDp)
    ) return CompactWingPlacement.SPLIT
    val splitCost = (split.leadingDp - left).coerceAtLeast(0f) + (split.trailingDp - right).coerceAtLeast(0f)
    if (splitCost <= halfPixel) return CompactWingPlacement.SPLIT
    val togetherCost = (split.widthDp - maxOf(left, right)).coerceAtLeast(0f)
    if (togetherCost + halfPixel >= splitCost) return CompactWingPlacement.SPLIT
    return if (left > right) CompactWingPlacement.LEADING else CompactWingPlacement.TRAILING
}

internal fun fitWingsOnOneSide(
    requested: CompactMediaWings, available: Float,
    textMinimum: CompactMediaWings? = null, physicalLimit: Float = Float.POSITIVE_INFINITY,
): CompactMediaWings {
    val requestedWidth = requested.widthDp
    if (requestedWidth <= 0f) return requested
    if (textMinimum != null && textMinimum.widthDp > 0f) {
        // Shrink the scrollable part of a label before squeezing the adjacent icon.
        val left = textMinimum.leadingDp.takeIf { it > 0f } ?: requested.leadingDp
        val right = textMinimum.trailingDp.takeIf { it > 0f } ?: requested.trailingDp
        val floor = left + right
        if (floor > physicalLimit) return fitWingsOnOneSide(CompactMediaWings(left, right), physicalLimit)
        val extraLeft = (requested.leadingDp - left).coerceAtLeast(0f)
        val extraRight = (requested.trailingDp - right).coerceAtLeast(0f)
        val extra = extraLeft + extraRight
        val share = if (extra > 0f) ((minOf(available, physicalLimit) - floor) / extra).coerceIn(0f, 1f) else 0f
        return CompactMediaWings(left + share * extraLeft, right + share * extraRight)
    }
    val scale = (available / requestedWidth).coerceIn(0f, 1f)
    return CompactMediaWings(requested.leadingDp * scale, requested.trailingDp * scale)
}

internal fun fitSecondaryExtentsOnOneSide(requested: List<Float>, dotExtent: Float, available: Float): List<Float> {
    val total = requested.sum()
    if (total <= available) return requested

    val dots = requested.map { minOf(it, dotExtent) }
    val dotsTotal = dots.sum()
    // Only the extra space for details can collapse. A closed bubble stays round
    // even when that means overlapping a status icon.
    if (dotsTotal >= available) return dots

    val extraFraction = (available - dotsTotal) / (total - dotsTotal)
    return requested.mapIndexed { index, extent -> lerp(dots[index], extent, extraFraction) }
}

/** Expanded panels follow the camera and clamp to the display where the card would otherwise overflow. */
data class IslandPanelPlacement(val offsetX: Float, val top: Float)

internal const val MIN_EXPANDED_SIDE_PADDING_DP = 14f

fun islandSideMargin(cameraX: Float, screenWidth: Float, cameraRadius: Float): Float =
    (minOf(cameraX, screenWidth - cameraX) + cameraRadius + 8f).coerceAtLeast(MIN_EXPANDED_SIDE_PADDING_DP)

internal fun expandedCutoutFlushSide(
    screenWidthPx: Float,
    leftPx: Int,
    rightPx: Int,
    horizontalOffsetPx: Float = 0f,
): CutoutEdge? =
    when {
        leftPx + horizontalOffsetPx <= 1f && rightPx + horizontalOffsetPx < screenWidthPx - 1f -> CutoutEdge.LEFT
        rightPx + horizontalOffsetPx >= screenWidthPx - 1f && leftPx + horizontalOffsetPx > 1f -> CutoutEdge.RIGHT
        else -> null
    }

internal fun expandedTopEdgePanelTop(attachedEdge: CutoutEdge?, manualOffsetY: Float): Float =
    ((if (attachedEdge == CutoutEdge.TOP) 0f else 14f) + manualOffsetY).coerceAtLeast(0f)

fun islandPanelPlacement(
    screenWidth: Float,
    screenHeight: Float,
    cameraX: Float,
    cameraY: Float,
    cameraRadius: Float,
    panelWidth: Float,
    panelHeight: Float,
    landscape: Boolean,
    attachedEdge: CutoutEdge? = null,
    flushSide: CutoutEdge? = null,
    manualOffsetY: Float = 0f,
): IslandPanelPlacement {
    val flushOffset = when (flushSide) {
        CutoutEdge.LEFT -> (panelWidth - screenWidth) / 2f
        CutoutEdge.RIGHT -> (screenWidth - panelWidth) / 2f
        else -> null
    }
    if (!landscape || attachedEdge == CutoutEdge.TOP || attachedEdge == CutoutEdge.BOTTOM) {
        val leftPadding = (cameraX - cameraRadius).coerceIn(0f, MIN_EXPANDED_SIDE_PADDING_DP)
        val rightPadding = (screenWidth - cameraX - cameraRadius).coerceIn(0f, MIN_EXPANDED_SIDE_PADDING_DP)
        val maxLeft = (screenWidth - panelWidth - rightPadding).coerceAtLeast(0f)
        val left = (cameraX - panelWidth / 2f).coerceIn(minOf(leftPadding, maxLeft), maxLeft)
        val top = when (attachedEdge) {
            CutoutEdge.BOTTOM -> (cameraY - cameraRadius - panelHeight).coerceAtLeast(0f)
            else -> expandedTopEdgePanelTop(attachedEdge, manualOffsetY)
        }
        return IslandPanelPlacement(flushOffset ?: (left + (panelWidth - screenWidth) / 2f), top)
    }
    val offset = (screenWidth - panelWidth) / 2f - islandSideMargin(cameraX, screenWidth, cameraRadius)
    val top = (cameraY - panelHeight / 2f).coerceIn(14f, (screenHeight - panelHeight - 14f).coerceAtLeast(14f))
    return IslandPanelPlacement(flushOffset ?: if (cameraX < screenWidth / 2f) -offset else offset, top)
}

internal const val EXPANDED_SQUIRCLE_CURVATURE = 0.8f

// At 45°, the cubic's midpoint is (1/2 - 3k/8) radii from each edge.
// Match the circular corner's inset there, where the difference is most visible.
private val squircleRadiusScale = (1f - sqrt(0.5f)) / (0.5f - 0.375f * EXPANDED_SQUIRCLE_CURVATURE)

internal fun expandedIslandCornerRadius(
    preferredRadius: Float,
    displayRadius: Float,
    squircle: Boolean = false,
    topInset: Float = expandedTopEdgePanelTop(null, 0f),
): Float {
    if (preferredRadius >= 0f) return preferredRadius
    val radius = (displayRadius - topInset).coerceAtLeast(0f)
    return if (squircle) radius * squircleRadiusScale else radius
}

/** Only expansion reveals transparency; spring overshoot must never change the alpha range. */
internal fun islandBackgroundAlpha(expandedOpacity: Float, expansion: Float): Float =
    1f + (expandedOpacity.coerceIn(0f, 1f) - 1f) * expansion.coerceIn(0f, 1f)

/** Limit each wing independently to its available space around the physical camera. */
internal fun fitCompactMediaWings(
    requested: CompactMediaWings,
    diameter: Float,
    screenWidth: Float,
    cameraX: Float,
    maxWidthPercent: Float,
    beforeExtent: Float = 0f,
    afterExtent: Float = 0f,
    symmetric: Boolean = false,
): CompactMediaWings {
    val leadingRoom = (cameraX - diameter / 2f - beforeExtent).coerceAtLeast(0f)
    val trailingRoom = (screenWidth - cameraX - diameter / 2f - afterExtent).coerceAtLeast(0f)
    val fraction = maxWidthPercent.coerceIn(40f, 100f) / 100f
    if (symmetric) {
        val wing = minOf(maxOf(requested.leadingDp, requested.trailingDp), minOf(leadingRoom, trailingRoom) * fraction)
        return CompactMediaWings(wing, wing)
    }
    return CompactMediaWings(minOf(requested.leadingDp, leadingRoom * fraction), minOf(requested.trailingDp, trailingRoom * fraction))
}

/**
 * Computes the expanded extent for an announcing secondary bubble on its side of the cutout,
 * respecting the configured minimized max-width percentage just like primary announcements.
 */
internal fun secondaryAnnouncementExtentDp(
    normalExtentDp: Float,
    wingExtentDp: Float,
    textExtentDp: Float,
    sideRoomDp: Float,
    bubbleGapDp: Float,
    maxWidthPercent: Float,
): Float {
    val fraction = maxWidthPercent.coerceIn(40f, 100f) / 100f
    val maxExtentDp = (sideRoomDp * fraction - bubbleGapDp).coerceAtLeast(0f)
    if (maxExtentDp < wingExtentDp + 16f) return normalExtentDp
    return minOf(wingExtentDp + textExtentDp.coerceAtLeast(32f), maxExtentDp)
}

/** Test the natural announcement against the space beside normal-size bubbles. */
internal fun announcementCrowdsSecondaryBubbles(
    requested: CompactMediaWings,
    diameter: Float,
    screenWidth: Float,
    cameraX: Float,
    maxWidthPercent: Float,
    leftBubbleExtentDp: Float,
    rightBubbleExtentDp: Float,
): Boolean {
    if (leftBubbleExtentDp <= 0f && rightBubbleExtentDp <= 0f) return false
    val withBubbles = fitCompactMediaWings(
        requested = requested,
        diameter = diameter,
        screenWidth = screenWidth,
        cameraX = cameraX,
        maxWidthPercent = maxWidthPercent,
        beforeExtent = leftBubbleExtentDp,
        afterExtent = rightBubbleExtentDp,
        symmetric = false,
    )
    return withBubbles.leadingDp + 0.5f < requested.leadingDp ||
        withBubbles.trailingDp + 0.5f < requested.trailingDp
}

/**
 * Minimizes an empty trailing (right) wing to zero when a right-side secondary bubble is shown,
 * keeping the pill flush to the camera cutout on the right so the secondary bubble has more room.
 */
internal fun collapseEmptyTrailingWing(
    wings: CompactMediaWings,
    hasRightWingContent: Boolean,
    hasRightBubble: Boolean,
): CompactMediaWings = if (!hasRightWingContent && hasRightBubble) {
    CompactMediaWings(leadingDp = wings.leadingDp, trailingDp = 0f)
} else {
    wings
}

// SystemGesturesPointerEventListener also watches a strip just past a physical
// cutout. Use the AOSP defaults as a floor for the reported system insets.
// This classifies an existing DOWN only. It never increases the touch region.
internal fun topPullGestureLimitPx(insetPx: Float, cutoutHeightPx: Int, density: Float): Float =
    maxOf(insetPx, 24f * density, cutoutHeightPx + 12f * density)

/** Shared downward swipe threshold from the camera dot (responsive for quick and angled thumb swipes). */
internal fun isCameraDotSwipeDown(
    dx: Float,
    dy: Float,
    density: Float,
    sensitivity: SwipeDownSensitivity = SwipeDownSensitivity.BALANCED,
): Boolean = dy > sensitivity.triggerDyDp * density && dy > kotlin.math.abs(dx) * sensitivity.angleRatio

private const val PULL_RESISTANCE = .14f
private const val PULL_FALLOFF = 1.6f

/** Follow the finger up to full height, then gradually resist over-pulling. */
internal fun interactivePullProgress(dragYPx: Float, pullRangePx: Float): Float {
    if (dragYPx <= 0f || pullRangePx <= 0f) return 0f
    val linear = dragYPx / pullRangePx
    if (linear <= 1f) return linear
    val excess = linear - 1f
    return 1f + (excess / (1f + excess * PULL_FALLOFF)) * PULL_RESISTANCE
}

/** Invert the rubber band so reversing spends only the visible stretch. */
internal fun interactivePullDistance(progress: Float, range: Float): Float {
    if (progress <= 1f) return progress.coerceAtLeast(0f) * range
    val stretch = progress - 1f
    return range * (1f + stretch / (PULL_RESISTANCE - stretch * PULL_FALLOFF).coerceAtLeast(.0001f))
}

/** Only a real finger-up can commit a pull. Interruptions are handled by the touch window. */
internal fun shouldCommitSwipeDownPull(
    progress: Float,
    velocityYPxPerSec: Float,
    density: Float,
    sensitivity: SwipeDownSensitivity = SwipeDownSensitivity.BALANCED,
): Boolean {
    if (velocityYPxPerSec > sensitivity.commitVelocityDpPerSec * density) return true
    if (velocityYPxPerSec < -300f * density) return false
    return progress >= sensitivity.commitProgress
}

/** Natural content widths, before applying the user's upper limit. */
internal fun compactTextMediaWings(
    baseExtraDp: Float,
    titleWidthDp: Float,
    artistWidthDp: Float,
    announcing: Boolean,
    outerInsetDp: Float,
    announcementArtWidthDp: Float = 0f,
    announcementVisualizerWidthDp: Float = 0f,
): CompactMediaWings = if (announcing) {
    CompactMediaWings(
        (titleWidthDp + if (announcementArtWidthDp > 0f) announcementArtWidthDp else outerInsetDp).coerceAtLeast(12f),
        (artistWidthDp + announcementVisualizerWidthDp + outerInsetDp).coerceAtLeast(12f),
    )
} else {
    CompactMediaWings(baseExtraDp / 2f, maxOf(baseExtraDp / 2f, titleWidthDp + outerInsetDp))
}
