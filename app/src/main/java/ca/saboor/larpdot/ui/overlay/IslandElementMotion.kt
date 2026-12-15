package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp as lerpBounds
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.util.lerp
import ca.saboor.larpdot.ui.theme.motionFraction
import kotlin.math.abs

private const val CAMERA_CLEARANCE_PHASE = 0.32f

private fun cameraClearanceMorphFraction(progress: Float): Float =
    motionFraction(progress, CAMERA_CLEARANCE_PHASE, 1f)

internal fun cameraClearingElementBounds(
    start: Rect,
    end: Rect,
    cameraCenter: Offset,
    cameraClearance: Float,
    isLandscape: Boolean,
    progress: Float,
    fromSecondaryBubble: Boolean = false,
): Rect {
    val from = start.center
    val to = end.center
    val approach = when {
        !fromSecondaryBubble -> from
        isLandscape -> Offset(from.x, approachCameraEdge(from.y, to.y, cameraCenter.y, cameraClearance + start.height / 2f))
        else -> Offset(approachCameraEdge(from.x, to.x, cameraCenter.x, cameraClearance + start.width / 2f), from.y)
    }
    val clear = if (isLandscape) {
        val clearance = cameraClearance + start.width / 2f
        val x = if (to.x >= cameraCenter.x) {
            maxOf(from.x, cameraCenter.x + clearance)
        } else {
            minOf(from.x, cameraCenter.x - clearance)
        }
        Offset(x, approach.y)
    } else {
        Offset(approach.x, maxOf(from.y, cameraCenter.y + cameraClearance + start.height / 2f))
    }
    // The approach and descent finish together. Motion parallel to the cutout edge can carry
    // velocity into the next phase while motion toward the cutout still settles before crossing.
    val clearanceProgress = motionFraction(progress, 0f, CAMERA_CLEARANCE_PHASE)
    val morphProgress = cameraClearanceMorphFraction(progress)
    val glide = when {
        !fromSecondaryBubble -> Offset.Zero
        isLandscape -> Offset(0f, clearanceGlide(from.y, clear.y, to.y, progress))
        else -> Offset(clearanceGlide(from.x, clear.x, to.x, progress), 0f)
    }
    val center = from + (clear - from) * clearanceProgress + (to - clear) * morphProgress + glide
    val size = Size(
        lerp(start.width, end.width, morphProgress),
        lerp(start.height, end.height, morphProgress),
    )
    val safeTop = cameraCenter.y + cameraClearance
    var top = center.y - size.height / 2f
    if (!isLandscape && morphProgress > 0f && end.top < safeTop) {
        // A destination beside the camera may sit higher than the clearance path.
        // Stay below the dot until the entire moving element has passed its far edge.
        val direction = if (to.x >= cameraCenter.x) 1f else -1f
        val clearEdge = (clear.x - cameraCenter.x) * direction - start.width / 2f
        val endEdge = (to.x - cameraCenter.x) * direction - end.width / 2f
        if (clearEdge < cameraClearance && endEdge > cameraClearance) {
            val exit = (cameraClearance - clearEdge) / (endEdge - clearEdge)
            top = lerp(clear.y - start.height / 2f, end.top, motionFraction(morphProgress, exit, 1f))
        }
    }
    return Rect(Offset(center.x - size.width / 2f, top), size)
}

private fun clearanceGlide(from: Float, clear: Float, to: Float, progress: Float): Float {
    val before = CAMERA_CLEARANCE_PHASE
    val after = 1f - before
    val approachVelocity = (clear - from) / before
    val departureVelocity = (to - clear) / after
    if (approachVelocity * departureVelocity <= 0f) return 0f

    val direction = if (approachVelocity > 0f) 1f else -1f
    val joinVelocity = direction * minOf(abs(approachVelocity), abs(departureVelocity)) * 1.5f
    // Add a matching cubic Hermite tangent to both smoothstep phases. Their positions at
    // the endpoints stay fixed, and the shared tangent carries the element through the join.
    return if (progress < before) {
        val t = progress / before
        joinVelocity * before * t * t * (t - 1f)
    } else {
        val t = (progress - before) / after
        joinVelocity * after * t * (1f - t) * (1f - t)
    }
}

private fun approachCameraEdge(from: Float, to: Float, camera: Float, clearance: Float): Float {
    if (abs(from - camera) <= clearance) return from
    val edge = if (from < camera) camera - clearance else camera + clearance
    return edge.coerceIn(minOf(from, to), maxOf(from, to))
}

internal data class IslandElementPath(
    val compactShellCenter: Offset,
    val expandedShellCenter: Offset,
    val cameraCenter: Offset,
    val cameraRadius: Float,
    val cameraClearance: Float,
    val isLandscape: Boolean,
    val fromSecondaryBubble: Boolean = false,
    val expandedContentOriginOffsetY: Float = 0f,
) {
    fun frameInShell(start: Rect, end: Rect, canvasCenter: Offset, progress: Float): IslandElementFrame {
        // Use display coordinates while clearing the fixed camera, then draw in the moving shell.
        val startOnDisplay = start.translate(compactShellCenter)
        val endOnDisplay = end.translate(expandedShellCenter + Offset(0f, expandedContentOriginOffsetY))
        val needsClearance = elementPathIntersectsCamera(startOnDisplay, endOnDisplay, cameraCenter, cameraRadius)
        val morphFraction = if (needsClearance) cameraClearanceMorphFraction(progress)
            else motionFraction(progress, 0f, 1f)
        val bounds = if (needsClearance) {
            cameraClearingElementBounds(
                startOnDisplay, endOnDisplay, cameraCenter, cameraClearance, isLandscape, progress, fromSecondaryBubble,
            )
        } else {
            // The shell already follows an eased spring. Easing the bounds again lets
            // edge-aligned elements outrun the clip at both ends of the transition.
            lerpBounds(startOnDisplay, endOnDisplay, progress)
        }
        val shellCenter = compactShellCenter + (expandedShellCenter - compactShellCenter) * progress
        val local = bounds.translate(canvasCenter - shellCenter)
        if (!needsClearance || canvasCenter.x <= 0f || canvasCenter.y <= 0f) {
            return IslandElementFrame(local, morphFraction)
        }
        // A camera detour can otherwise put the tile beyond the moving edge of
        // a narrow secondary bubble. Ease the edge inset to zero at both endpoints.
        val inset = cameraRadius * 2f * progress * (1f - progress)
        fun correction(position: Float, extent: Float, halfShell: Float): Float {
            val room = (halfShell - extent / 2f).coerceAtLeast(0f)
            val limit = (room - inset).coerceAtLeast(0f)
            return position.coerceIn(halfShell - limit, halfShell + limit) - position
        }
        val adjustment = Offset(
            correction(local.center.x, local.width, canvasCenter.x),
            correction(local.center.y, local.height, canvasCenter.y),
        )
        return IslandElementFrame(local.translate(adjustment), morphFraction)
    }
}

internal data class IslandElementFrame(val bounds: Rect, val morphFraction: Float)

private fun elementPathIntersectsCamera(start: Rect, end: Rect, center: Offset, radius: Float): Boolean {
    if (maxOf(start.right, end.right) <= center.x - radius ||
        minOf(start.left, end.left) >= center.x + radius ||
        maxOf(start.bottom, end.bottom) <= center.y - radius ||
        minOf(start.top, end.top) >= center.y + radius
    ) return false

    fun distanceSquared(fraction: Float): Float {
        val dx = maxOf(0f, lerp(start.left, end.left, fraction) - center.x, center.x - lerp(start.right, end.right, fraction))
        val dy = maxOf(0f, lerp(start.top, end.top, fraction) - center.y, center.y - lerp(start.bottom, end.bottom, fraction))
        return dx * dx + dy * dy
    }

    // Distance to the interpolating rectangle is convex along a straight morph.
    // Find the closest point so diagonal paths that miss the round cutout can stay direct.
    var from = 0f
    var to = 1f
    val radiusSquared = radius * radius
    if (distanceSquared(from) < radiusSquared || distanceSquared(to) < radiusSquared) return true
    repeat(16) {
        val first = lerp(from, to, 1f / 3f)
        val second = lerp(from, to, 2f / 3f)
        val firstDistance = distanceSquared(first)
        val secondDistance = distanceSquared(second)
        if (minOf(firstDistance, secondDistance) < radiusSquared) return true
        if (firstDistance <= secondDistance) to = second else from = first
    }
    return distanceSquared((from + to) / 2f) < radiusSquared
}

internal class IslandElementPosition(private val onPlaced: (Rect) -> Unit) {
    private var container: LayoutCoordinates? = null
    private var tile: LayoutCoordinates? = null
    private var topAligned = false

    fun placeContainer(coordinates: LayoutCoordinates, topAligned: Boolean = false) {
        container = coordinates
        this.topAligned = topAligned
        updatePlacement()
    }

    fun placeTile(coordinates: LayoutCoordinates) {
        tile = coordinates
        updatePlacement()
    }

    fun clearTile() {
        tile = null
    }

    private fun updatePlacement() {
        val container = container?.takeIf { it.isAttached } ?: return
        val tile = tile?.takeIf { it.isAttached } ?: return
        val bounds = container.localBoundingBoxOf(tile, clipBounds = false)
        if (bounds.width <= 0f || bounds.height <= 0f) return
        // Center-relative coordinates cancel the outer layers' scale, translation and clipping.
        val origin = Offset(container.size.width / 2f, if (topAligned) 0f else container.size.height / 2f)
        onPlaced(bounds.translate(-origin))
    }
}

internal class IslandElementAnchor(
    val layer: GraphicsLayer,
    val isMoving: () -> Boolean,
) {
    var bounds by mutableStateOf<Rect?>(null)
        private set
    val position = IslandElementPosition { bounds = it }

    fun clear() {
        position.clearTile()
        bounds = null
    }
}

internal class IslandElementMotion(
    compactLayer: GraphicsLayer,
    expandedLayer: GraphicsLayer,
    private val fraction: () -> Float,
) {
    val compact = IslandElementAnchor(compactLayer) { isMoving }
    val expanded = IslandElementAnchor(expandedLayer) { isMoving }
    val progress get() = fraction().coerceIn(0f, 1f)
    val isMoving: Boolean by derivedStateOf {
        progress > 0f && progress < 1f &&
            compact.bounds != null && expanded.bounds != null
    }
}

@Composable
internal fun rememberIslandElementMotion(fraction: () -> Float): IslandElementMotion {
    val compactLayer = rememberGraphicsLayer()
    val expandedLayer = rememberGraphicsLayer()
    return remember(compactLayer, expandedLayer) {
        IslandElementMotion(compactLayer, expandedLayer, fraction)
    }
}

internal fun Modifier.elementMotionContainer(anchors: List<IslandElementAnchor>, topAligned: Boolean = false): Modifier =
    if (anchors.isEmpty()) this else onGloballyPositioned { coordinates ->
        anchors.forEach { it.position.placeContainer(coordinates, topAligned) }
    }

@Composable
internal fun Modifier.morphingElement(anchor: IslandElementAnchor?): Modifier {
    if (anchor == null) return this
    DisposableEffect(anchor) {
        onDispose { anchor.clear() }
    }
    return onGloballyPositioned(anchor.position::placeTile).drawWithContent {
        // A child graphics layer can redraw after the traveling canvas. Keep its
        // last visible frame ready so the first moving frame never uses the opposite icon.
        anchor.layer.record { this@drawWithContent.drawContent() }
        if (!anchor.isMoving()) {
            anchor.layer.alpha = 1f
            drawLayer(anchor.layer)
        }
    }
}

@Composable
internal fun TravelingIslandElement(motion: IslandElementMotion, path: IslandElementPath, modifier: Modifier) {
    Canvas(modifier) {
        val progress = motion.progress
        if (progress <= 0f || progress >= 1f) return@Canvas
        drawIslandElement(motion.compact, motion.expanded, path, progress)
    }
}

private fun DrawScope.drawIslandElement(
    start: IslandElementAnchor,
    end: IslandElementAnchor,
    path: IslandElementPath,
    progress: Float,
) {
    val compactBounds = start.bounds ?: return
    val expandedBounds = end.bounds ?: return
    val frame = path.frameInShell(compactBounds, expandedBounds, center, progress)
    val compact = start.layer
    val expanded = end.layer
    val expandedAlpha = when {
        expanded.size.width == 0 -> 0f
        compact.size.width == 0 -> 1f
        else -> frame.morphFraction
    }
    drawTravelingElement(compact, frame.bounds, 1f - expandedAlpha)
    drawTravelingElement(expanded, frame.bounds, expandedAlpha)
}

internal enum class SharedIslandText { CHRONOMETER, TRACK_TITLE, TRACK_ARTIST, ELAPSED_TIME, REMAINING_TIME }

internal val LocalIslandChronometer = compositionLocalOf<String?> { null }
internal val LocalIslandTextMotion = compositionLocalOf<IslandTextMotionSide?> { null }

internal class IslandTextMotionSide(
    private val motion: IslandTextMotion,
) {
    private val anchors = mutableStateMapOf<Any, List<IslandElementAnchor>>()
    private var container: LayoutCoordinates? = null
    private var topAligned = false

    fun placeContainer(coordinates: LayoutCoordinates, topAligned: Boolean) {
        container = coordinates
        this.topAligned = topAligned
        anchors.values.forEach { group -> group.forEach { it.position.placeContainer(coordinates, topAligned) } }
    }

    fun register(key: Any, anchor: IslandElementAnchor) {
        anchors[key] = anchors[key].orEmpty() + anchor
        container?.takeIf { it.isAttached }?.let { anchor.position.placeContainer(it, topAligned) }
    }

    fun unregister(key: Any, anchor: IslandElementAnchor) {
        val remaining = anchors[key].orEmpty() - anchor
        if (remaining.isEmpty()) anchors.remove(key) else anchors[key] = remaining
    }

    fun placedAnchor(key: Any): IslandElementAnchor? = anchors[key]?.firstOrNull { it.bounds != null }
    val keys: Set<Any> get() = anchors.keys

    fun isMoving(key: Any, layer: GraphicsLayer): Boolean =
        placedAnchor(key)?.layer === layer && motion.isMoving(key)
}

internal class IslandTextMotion(private val isCollapsing: () -> Boolean, private val fraction: () -> Float) {
    val compact = IslandTextMotionSide(this)
    val expanded = IslandTextMotionSide(this)
    val progress: Float get() = fraction().coerceIn(0f, 1f)

    val isInFlight by derivedStateOf {
        progress > 0f && (progress < 1f || isCollapsing())
    }

    fun isMoving(key: Any): Boolean =
        isInFlight && compact.placedAnchor(key) != null && expanded.placedAnchor(key) != null
}

@Composable
internal fun rememberIslandTextMotion(isCollapsing: Boolean, fraction: () -> Float): IslandTextMotion {
    val collapsing by rememberUpdatedState(isCollapsing)
    return remember { IslandTextMotion({ collapsing }, fraction) }
}

private class IslandSpread(val gather: State<Float>, val centerShiftY: State<Float>) {
    var container: LayoutCoordinates? = null
}

private val LocalIslandSpread = staticCompositionLocalOf<IslandSpread?> { null }

/** Move the painted content only. Shared tiles still measure their real endpoints
 * and travel independently on the canvas above this layer. */
@Composable
internal fun Modifier.islandSpread(contractWidth: Boolean = false): Modifier {
    val spread = LocalIslandSpread.current ?: return this
    return then(remember(spread, contractWidth) {
        var item: LayoutCoordinates? = null
        Modifier.onPlaced { item = it }.drawWithContent {
            val gather = spread.gather.value
            val parent = spread.container
            val child = item
            if (gather <= 0f || parent?.isAttached != true || child?.isAttached != true) {
                drawContent()
            } else {
                val midpoint = Offset(parent.size.width / 2f, parent.size.height / 2f)
                val delta = (midpoint - parent.localPositionOf(child, center)) * gather
                translate(delta.x, delta.y + spread.centerShiftY.value) {
                    // Shorten a scrubber as its neighboring buttons converge.
                    if (contractWidth) scale(1f - gather, 1f) { this@drawWithContent.drawContent() }
                    else this@drawWithContent.drawContent()
                }
            }
        }
    })
}

@Composable
internal fun IslandTextMotionBox(
    textMotion: IslandTextMotionSide?,
    chronometer: String?,
    modifier: Modifier,
    gather: Float,
    centerShiftY: Float = 0f,
    topAligned: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val container = if (textMotion == null) modifier else modifier.onGloballyPositioned { textMotion.placeContainer(it, topAligned) }
    val amount = rememberUpdatedState(gather)
    val shift = rememberUpdatedState(centerShiftY)
    val spread = remember { IslandSpread(amount, shift) }
    CompositionLocalProvider(
        LocalIslandSpread provides spread,
        LocalIslandTextMotion provides textMotion,
        LocalIslandChronometer provides chronometer,
    ) {
        Box(modifier = container.onPlaced { spread.container = it }, content = content)
    }
}

@Composable
internal fun Modifier.morphingIslandText(key: Any?): Modifier {
    val side = LocalIslandTextMotion.current ?: return this
    if (key == null || key is String && key.isBlank()) return this
    val layer = rememberGraphicsLayer()
    val anchor = remember(side, key, layer) {
        IslandElementAnchor(layer) { side.isMoving(key, layer) }
    }
    DisposableEffect(side, key, anchor) {
        side.register(key, anchor)
        onDispose { side.unregister(key, anchor) }
    }
    return morphingElement(anchor)
}

@Composable
internal fun TravelingIslandText(motion: IslandTextMotion, path: IslandElementPath, modifier: Modifier) {
    Canvas(modifier) {
        if (!motion.isInFlight) return@Canvas
        val progress = motion.progress
        for (key in motion.compact.keys) {
            val compact = motion.compact.placedAnchor(key) ?: continue
            val expanded = motion.expanded.placedAnchor(key) ?: continue
            drawIslandElement(compact, expanded, path, progress)
        }
    }
}

internal fun DrawScope.drawTravelingElement(layer: GraphicsLayer, bounds: Rect, alpha: Float) {
    if (alpha <= 0f || layer.size.width == 0 || layer.size.height == 0) return
    layer.alpha = alpha
    withTransform({
        translate(bounds.left, bounds.top)
        scale(bounds.width / layer.size.width, bounds.height / layer.size.height, pivot = Offset.Zero)
    }) {
        drawLayer(layer)
    }
}
