package ca.saboor.larpdot.ui.overlay

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.CameraCoverStyle
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.sin

private val DefaultCutoutOutlineColor = Color(0x28FFFFFF)

internal fun DrawScope.drawCameraCutoutOutline(
    center: Offset,
    radius: Float,
    outside: Boolean = false,
    color: Color = DefaultCutoutOutlineColor,
) {
    val width = ceil(0.75.dp.toPx())
    val strokeRadius = if (outside) radius + width / 2f else radius - width / 2f
    if (strokeRadius > 0f) {
        drawCircle(color, radius = strokeRadius, center = center, style = Stroke(width))
    }
}

internal fun DrawScope.drawCameraCutoutOutline(
    cutout: CutoutInfo,
    mode: IslandCutoutMode,
    color: Color = DefaultCutoutOutlineColor,
) {
    val center = Offset(cutout.centerX, cutout.centerY)
    if (!mode.attachesToEdge) {
        drawCameraCutoutOutline(center, cutout.radiusPx, outside = true, color = color)
        return
    }

    val strokeWidth = ceil(0.75.dp.toPx())
    val hardwarePath = cutout.hardwarePath?.takeIf { cutout.isAutoDetected && cutout.detectedMode == mode }
    if (hardwarePath != null) {
        val path = hardwarePath.asComposePath()
        // The inside of the cutout can be physically obscured by the display.
        clipPath(path, ClipOp.Difference) {
            drawPath(path, color, style = Stroke(strokeWidth * 2))
        }
        return
    }

    val bounds = cutout.boundingRect?.takeIf { cutout.detectedMode.attachesToEdge }
    val diameter = cutout.radiusPx * 2f
    val width = if (cutout.manualDiameterDp > 0f) diameter else bounds?.width()?.toFloat() ?: diameter
    val height = if (cutout.manualDiameterDp > 0f) diameter else bounds?.height()?.toFloat() ?: diameter
    val left = if (cutout.isAutoDetected && bounds != null) bounds.left.toFloat() else center.x - width / 2f
    val top = if (cutout.isAutoDetected && bounds != null) bounds.top.toFloat() else center.y - height / 2f
    val extension = when (cutout.edge) {
        CutoutEdge.TOP -> top
        CutoutEdge.BOTTOM -> size.height - top - height
        CutoutEdge.LEFT -> left
        CutoutEdge.RIGHT -> size.width - left - width
    }
    val shape = attachedIslandShape(
        edge = cutout.edge,
        extensionPx = extension.coerceAtLeast(0f) + strokeWidth,
        lowerRadiusPx = minOf(width, height) * 0.3f,
        upperRadiusPx = minOf(width, height) * 0.2f,
    )
    val path = (shape.createOutline(Size(width, height), layoutDirection, this) as Outline.Generic).path
    translate(left, top) {
        clipPath(path, ClipOp.Difference) {
            drawPath(path, color, style = Stroke(strokeWidth * 2))
        }
    }
}

/** Shared by the expanded player and its settings preview; coordinates are local to the card. */
@Composable
internal fun CameraCover(
    style: CameraCoverStyle,
    centerX: Dp,
    centerY: Dp,
    diameter: Dp,
    modifier: Modifier = Modifier,
    attachedShape: Shape? = null,
    alpha: Float = 1f,
    shouldersOnly: Boolean = false,
    gradientEnd: Float = OverlayPreferences.cameraCoverGradientEndFlow.collectAsState().value,
    softness: Float = OverlayPreferences.cameraCoverSoftnessFlow.collectAsState().value,
) {
    if (style == CameraCoverStyle.NONE) return
    val shader = if (Build.VERSION.SDK_INT >= 33 && (style == CameraCoverStyle.SWOOP || style == CameraCoverStyle.GRADIENT)) {
        remember(style) {
            android.graphics.RuntimeShader(
                if (style == CameraCoverStyle.SWOOP) ORGANIC_SCOOP_FADE_SHADER else SOFT_CAMERA_COVER_SHADER,
            )
        }
    } else null
    val shaderBrush = remember(shader) { shader?.let(::ShaderBrush) }
    val reusablePath = remember { Path() }
    val layerPaint = remember { Paint() }

    Spacer(
        modifier
            .fillMaxSize()
            .drawWithCache {
                // The shoulders extend beyond the card's layout bounds. Paint the same cover through the full silhouette.
                val outline = attachedShape?.createOutline(size, layoutDirection, this) as? Outline.Generic
                val bounds = outline?.path?.getBounds()
                val left = bounds?.left ?: 0f
                val right = bounds?.right ?: size.width
                val s = softness.coerceIn(0f, 1f)
                val curveExp = piecewiseLerp(0.55f, 1.0f, 1.85f, s)
                val center = Offset(centerX.toPx(), centerY.toPx())
                val radius = diameter.toPx() / 2f + 3.dp.toPx()

                // Pre-build brushes and shader uniforms per cached geometry/style so draws allocate nothing.
                var cachedRadialBrush: Brush? = null
                var cachedRadialRadius = 0f
                var cachedEllipseBrush: Brush? = null
                var cachedEllipseRadius = 0f
                var cachedVignetteTopBrush: Brush? = null
                var cachedVignetteTopEnd = 0f
                var cachedLeftCornerBrush: Brush? = null
                var cachedRightCornerBrush: Brush? = null
                var cachedCornerRadius = 0f
                var cachedSolidBottom = 0f
                var cachedFade = 1f
                var cachedSwoopDepth = 0f
                var cachedSwoopFade = 0f
                var cachedSwoopHalfWidth = 1f

                when (style) {
                    CameraCoverStyle.NONE -> Unit
                    CameraCoverStyle.GRADIENT -> {
                        val cameraBottom = (center.y + radius).coerceAtLeast(0f)
                        val targetBottom = (size.height * gradientEnd.coerceIn(0.25f, 1f))
                            .coerceAtLeast(cameraBottom + 6.dp.toPx())
                        val defaultSolidBottom = (cameraBottom + 6.dp.toPx()).coerceAtMost(targetBottom - 6.dp.toPx())
                        cachedSolidBottom = piecewiseLerp(
                            (targetBottom - 2.dp.toPx()).coerceAtLeast(cameraBottom),
                            defaultSolidBottom,
                            (cameraBottom - 1.dp.toPx()).coerceAtLeast(0f),
                            s,
                        )
                        cachedFade = (targetBottom - cachedSolidBottom).coerceAtLeast(1f)
                    }
                    CameraCoverStyle.RADIAL -> {
                        val solidRadius = (radius + lerpFloat(5f, 1f, s).dp.toPx()).coerceAtLeast(radius)
                        val blurSpan = piecewiseLerp(2.5f, 46f, 110f, s).dp.toPx()
                        cachedRadialRadius = (solidRadius + blurSpan).coerceAtLeast(1f)
                        val s0 = (solidRadius / cachedRadialRadius).coerceIn(0.05f, 0.96f)
                        val span = 1f - s0
                        cachedRadialBrush = Brush.radialGradient(
                            0f to Color.Black,
                            s0 to Color.Black,
                            (s0 + span * 0.22f) to Color.Black.copy(alpha = coverFadeAlpha(0.22f, curveExp)),
                            (s0 + span * 0.45f) to Color.Black.copy(alpha = coverFadeAlpha(0.45f, curveExp)),
                            (s0 + span * 0.68f) to Color.Black.copy(alpha = coverFadeAlpha(0.68f, curveExp)),
                            (s0 + span * 0.86f) to Color.Black.copy(alpha = coverFadeAlpha(0.86f, curveExp)),
                            1f to Color.Transparent,
                            center = center,
                            radius = cachedRadialRadius,
                        )
                    }
                    CameraCoverStyle.ELLIPTICAL -> {
                        val solidRadius = (radius + lerpFloat(5f, 1f, s).dp.toPx()).coerceAtLeast(radius)
                        val blurSpan = piecewiseLerp(2.5f, 30f, 76f, s).dp.toPx()
                        cachedEllipseRadius = (solidRadius + blurSpan).coerceAtLeast(1f)
                        val s0 = (solidRadius / cachedEllipseRadius).coerceIn(0.05f, 0.96f)
                        val span = 1f - s0
                        cachedEllipseBrush = Brush.radialGradient(
                            0f to Color.Black,
                            s0 to Color.Black,
                            (s0 + span * 0.25f) to Color.Black.copy(alpha = coverFadeAlpha(0.25f, curveExp)),
                            (s0 + span * 0.50f) to Color.Black.copy(alpha = coverFadeAlpha(0.50f, curveExp)),
                            (s0 + span * 0.75f) to Color.Black.copy(alpha = coverFadeAlpha(0.75f, curveExp)),
                            1f to Color.Transparent,
                            center = center,
                            radius = cachedEllipseRadius,
                        )
                    }
                    CameraCoverStyle.VIGNETTE -> {
                        val topSolid = (center.y + radius + lerpFloat(5f, 0f, s).dp.toPx()).coerceAtLeast(0f)
                        val topBlur = piecewiseLerp(2.5f, 36f, 88f, s).dp.toPx()
                        cachedVignetteTopEnd = (topSolid + topBlur).coerceAtMost(size.height).coerceAtLeast(1f)
                        val topStop = (topSolid / cachedVignetteTopEnd).coerceIn(0f, 0.96f)
                        val topSpan = 1f - topStop
                        cachedVignetteTopBrush = Brush.verticalGradient(
                            0f to Color.Black,
                            topStop to Color.Black,
                            (topStop + topSpan * 0.35f) to Color.Black.copy(alpha = coverFadeAlpha(0.35f, curveExp)),
                            (topStop + topSpan * 0.70f) to Color.Black.copy(alpha = coverFadeAlpha(0.70f, curveExp)),
                            1f to Color.Transparent,
                            startY = 0f,
                            endY = cachedVignetteTopEnd,
                        )
                        val cornerScale = piecewiseLerp(0.28f, 0.56f, 0.90f, s)
                        cachedCornerRadius = (maxOf(size.width, size.height) * cornerScale).coerceAtLeast(1f)
                        val cornerPeak = lerpFloat(0.95f, 0.62f, s)
                        val cornerSolidStop = lerpFloat(0.55f, 0f, (s / 0.5f).coerceIn(0f, 1f))
                        val cornerSpan = 1f - cornerSolidStop
                        fun buildCornerBrush(corner: Offset): Brush = Brush.radialGradient(
                            0f to Color.Black.copy(alpha = cornerPeak),
                            cornerSolidStop to Color.Black.copy(alpha = cornerPeak),
                            (cornerSolidStop + cornerSpan * 0.45f) to Color.Black.copy(alpha = cornerPeak * coverFadeAlpha(0.45f, curveExp)),
                            (cornerSolidStop + cornerSpan * 0.75f) to Color.Black.copy(alpha = cornerPeak * coverFadeAlpha(0.75f, curveExp)),
                            1f to Color.Transparent,
                            center = corner,
                            radius = cachedCornerRadius,
                        )
                        cachedLeftCornerBrush = buildCornerBrush(Offset(left, 0f))
                        cachedRightCornerBrush = buildCornerBrush(Offset(right, 0f))
                    }
                    CameraCoverStyle.SWOOP -> {
                        cachedSwoopDepth = center.y + diameter.toPx() / 2f - 2.dp.toPx()
                        cachedSwoopFade = piecewiseLerp(2.5f, 72f, 148f, s).dp.toPx()
                        cachedSwoopHalfWidth = (minOf(center.x, size.width - center.x) * 0.75f).coerceAtLeast(1f)
                    }
                }

                onDrawBehind {
                    val drawCover: DrawScope.() -> Unit = {
                        when (style) {
                            CameraCoverStyle.NONE -> Unit
                            CameraCoverStyle.GRADIENT -> {
                                if (shader != null && shaderBrush != null && Build.VERSION.SDK_INT >= 33) {
                                    shader.setFloatUniform("uWidth", size.width)
                                    shader.setFloatUniform("uCenterX", center.x)
                                    shader.setFloatUniform("uSolidBottom", cachedSolidBottom)
                                    shader.setFloatUniform("uCurveDepth", 0f)
                                    shader.setFloatUniform("uFade", cachedFade)
                                    shader.setFloatUniform("uCurveExp", curveExp)
                                    drawRect(shaderBrush, topLeft = Offset(left, 0f), size = Size(right - left, size.height))
                                } else {
                                    // Match the shader's smoothstep fade with nested bands on older Android.
                                    var previousAlpha = 0f
                                    for (band in 95 downTo 0) {
                                        val t = band / 96f
                                        val targetAlpha = coverFadeAlpha(t, curveExp)
                                        val layerAlpha = ((targetAlpha - previousAlpha) / (1f - previousAlpha))
                                            .coerceIn(0f, 1f)
                                        reusablePath.rewind()
                                        reusablePath.moveTo(left, 0f)
                                        reusablePath.lineTo(right, 0f)
                                        val y = cachedSolidBottom + cachedFade * t
                                        reusablePath.lineTo(right, y)
                                        reusablePath.lineTo(left, y)
                                        reusablePath.close()
                                        drawPath(reusablePath, Color.Black.copy(alpha = layerAlpha))
                                        previousAlpha = targetAlpha
                                    }
                                }
                            }
                            CameraCoverStyle.RADIAL -> {
                                cachedRadialBrush?.let { brush ->
                                    drawCircle(brush = brush, radius = cachedRadialRadius, center = center)
                                }
                            }
                            CameraCoverStyle.ELLIPTICAL -> {
                                cachedEllipseBrush?.let { brush ->
                                    scale(scaleX = 2.35f, scaleY = 1f, pivot = center) {
                                        drawCircle(brush = brush, radius = cachedEllipseRadius, center = center)
                                    }
                                }
                            }
                            CameraCoverStyle.VIGNETTE -> {
                                cachedVignetteTopBrush?.let { topBrush ->
                                    drawRect(topBrush, topLeft = Offset(left, 0f), size = Size(right - left, cachedVignetteTopEnd))
                                }
                                cachedLeftCornerBrush?.let { brush ->
                                    drawCircle(brush = brush, radius = cachedCornerRadius, center = Offset(left, 0f))
                                }
                                cachedRightCornerBrush?.let { brush ->
                                    drawCircle(brush = brush, radius = cachedCornerRadius, center = Offset(right, 0f))
                                }
                            }
                            CameraCoverStyle.SWOOP -> {
                                if (shader != null && shaderBrush != null && Build.VERSION.SDK_INT >= 33) {
                                    shader.setFloatUniform("uSize", size.width, size.height)
                                    shader.setFloatUniform("uDotCenter", center.x, center.y)
                                    shader.setFloatUniform("uDotRadius", radius)
                                    shader.setFloatUniform("uScoopDepth", cachedSwoopDepth)
                                    shader.setFloatUniform("uFadeWidth", cachedSwoopFade)
                                    shader.setFloatUniform("uHalfWidth", cachedSwoopHalfWidth)
                                    shader.setFloatUniform("uCurveExp", curveExp)
                                    drawRect(shaderBrush, topLeft = Offset(left, 0f), size = Size(right - left, size.height))
                                } else {
                                    // Layer curved translucent bands on devices without RuntimeShader.
                                    var previousAlpha = 0f
                                    for (band in 32 downTo 0) {
                                        val t = band / 32f
                                        val targetAlpha = coverFadeAlpha(t, curveExp)
                                        val layerAlpha = ((targetAlpha - previousAlpha) / (1f - previousAlpha))
                                            .coerceIn(0f, 1f)
                                        val extension = cachedSwoopFade * t
                                        reusablePath.rewind()
                                        reusablePath.moveTo(left, 0f)
                                        reusablePath.lineTo(right, 0f)
                                        for (step in 64 downTo 0) {
                                            val x = left + (right - left) * step / 64f
                                            val u = (1f - kotlin.math.abs(x - center.x) / cachedSwoopHalfWidth).coerceIn(0f, 1f)
                                            val curve = sin(u * Math.PI.toFloat() / 2f)
                                            reusablePath.lineTo(x, cachedSwoopDepth * curve * kotlin.math.sqrt(curve) + extension)
                                        }
                                        reusablePath.close()
                                        drawPath(reusablePath, Color.Black.copy(alpha = layerAlpha))
                                        previousAlpha = targetAlpha
                                    }
                                }
                            }
                        }
                        // Preserve a solid core even when a soft style is selected.
                        drawCircle(Color.Black, radius, center)
                    }
                    if (outline == null || bounds == null) {
                        drawCover()
                    } else {
                        val canvas = drawContext.canvas
                        if (alpha < 1f) {
                            layerPaint.alpha = alpha
                            canvas.saveLayer(bounds, layerPaint)
                        }
                        try {
                            clipPath(outline.path) {
                                if (shouldersOnly) clipRect(clipOp = ClipOp.Difference, block = drawCover)
                                else drawCover()
                            }
                        } finally {
                            if (alpha < 1f) canvas.restore()
                        }
                    }
                }
            },
    )
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

private fun piecewiseLerp(low: Float, mid: Float, high: Float, t: Float): Float =
    if (t <= 0.5f) lerpFloat(low, mid, t / 0.5f) else lerpFloat(mid, high, (t - 0.5f) / 0.5f)

private fun coverFadeAlpha(t: Float, curveExp: Float): Float {
    val smooth = (1f - t * t * (3f - 2f * t)).coerceIn(0f, 1f)
    return smooth.pow(curveExp)
}

// Both alternatives merge the camera into a solid top region with zero slope at
// either end of the fade, avoiding a visible ring or a hard capsule boundary.
private const val SOFT_CAMERA_COVER_SHADER = """
    uniform float uWidth;
    uniform float uCenterX;
    uniform float uSolidBottom;
    uniform float uCurveDepth;
    uniform float uFade;
    uniform float uCurveExp;

    half4 main(float2 coord) {
        float distance = clamp((coord.x - uCenterX) / max(uWidth, 1.0), -1.0, 1.0);
        float curve = 1.0 - distance * distance;
        float boundary = uSolidBottom + uCurveDepth * curve * curve;
        float raw = 1.0 - smoothstep(boundary, boundary + uFade, coord.y);
        float alpha = pow(max(raw, 0.0), uCurveExp);
        return half4(0.0, 0.0, 0.0, alpha);
    }
"""
