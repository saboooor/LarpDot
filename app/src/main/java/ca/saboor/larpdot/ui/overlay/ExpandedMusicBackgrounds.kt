package ca.saboor.larpdot.ui.overlay

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.*
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.OverlayPreferences
import kotlin.math.roundToInt

// Only the blurred copy is downsampled. Keep the crop, blur radius and final bounds in
// screen pixels while reducing the offscreen buffer and both blur passes to a quarter per axis.
internal fun Modifier.blurredArtwork(radius: Dp): Modifier = layout { measurable, constraints ->
    if (!constraints.hasFixedWidth || !constraints.hasFixedHeight) {
        val image = measurable.measure(constraints)
        return@layout layout(image.width, image.height) { image.place(0, 0) }
    }
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val image = measurable.measure(Constraints.fixed((width / 4).coerceAtLeast(1), (height / 4).coerceAtLeast(1)))
    layout(width, height) {
        image.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = width.toFloat() / image.width
            scaleY = height.toFloat() / image.height
        }
    }
}.blur(radius / 4)

@Composable
internal fun ExpandedImageBackground(
    bitmap: Bitmap?,
    style: OverlayPreferences.ExpandedBackgroundStyle,
    isVertical: Boolean = false,
    backgroundOpacity: Float = 1f,
    tint: Color? = null,
    particleColor: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    val supportedStyle = supportedExpandedArtworkStyle(style)
    if (supportedStyle == OverlayPreferences.ExpandedBackgroundStyle.PARTICLES) {
        ParticleBackground(modifier.graphicsLayer { alpha = backgroundOpacity }, particleColor)
        return
    }
    if (bitmap == null || supportedStyle == OverlayPreferences.ExpandedBackgroundStyle.NONE) return
    val density = LocalDensity.current
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val colorFilter = remember(tint) { tint?.let(ColorFilter::tint) }

    Box(modifier.graphicsLayer { alpha = backgroundOpacity }) {
        when (supportedStyle) {
            OverlayPreferences.ExpandedBackgroundStyle.PARTICLES, OverlayPreferences.ExpandedBackgroundStyle.NONE -> Unit
            OverlayPreferences.ExpandedBackgroundStyle.FULL_BACKGROUND,
            OverlayPreferences.ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND -> {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.15f
                            scaleY = 1.15f
                            // Short cards have less cropped artwork available above the top edge.
                            val overscan = size.height * (scaleY - 1f) / 2f
                            translationY = minOf(22.dp.toPx(), (overscan - 1f).coerceAtLeast(0f))
                        }
                        .then(
                            if (supportedStyle == OverlayPreferences.ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND) {
                                Modifier.blurredArtwork(24.dp)
                            } else Modifier
                        ),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    colorFilter = colorFilter,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Black.copy(alpha = 0.45f),
                                    0.40f to Color.Black.copy(alpha = 0.58f),
                                    1.00f to Color.Black.copy(alpha = 0.75f),
                                )
                            )
                        )
                )
            }
            OverlayPreferences.ExpandedBackgroundStyle.BASIC_FADED,
            OverlayPreferences.ExpandedBackgroundStyle.BLENDED -> {
                val isBlended = supportedStyle == OverlayPreferences.ExpandedBackgroundStyle.BLENDED
                val side = minOf(imageBitmap.width, imageBitmap.height)
                val cropX = (imageBitmap.width - side) / 2
                val cropY = (imageBitmap.height - side) / 2
                val eighth = (side / 8).coerceAtLeast(1)

                if (isVertical) {
                    val alphaStops = if (isBlended) {
                        ExpandedVerticalBlendedAlphaStops
                    } else {
                        ExpandedVerticalFadedAlphaStops
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithCache {
                                val verticalFade = Brush.verticalGradient(colorStops = alphaStops)
                                onDrawWithContent {
                                    drawContent()
                                    if (isBlended) drawRect(Color.Black.copy(alpha = 0.35f))
                                    drawRect(
                                        brush = verticalFade,
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            },
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (isBlended) {
                                        Modifier.progressiveBlur(
                                            direction = 2,
                                            maxBlurDp = 40.dp,
                                            startFraction = 0.20f,
                                        )
                                    } else Modifier
                                ),
                        ) {
                            drawVerticalAlbumWithReflection(imageBitmap, cropX, cropY, side, eighth, colorFilter)
                        }
                    }
                } else {
                    val realArtHeight = 190.dp
                    val topReflectionHeight = 30.dp
                    val totalArtWidth = if (isBlended) realArtHeight * 1.5f else realArtHeight
                    val topSeamPx = with(density) { topReflectionHeight.toPx() }
                    val realArtPx = with(density) { realArtHeight.toPx() }

                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(totalArtWidth)
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithCache {
                                val fadeBrush = if (isBlended) {
                                    Brush.horizontalGradient(ExpandedHorizontalBlendedColors)
                                } else {
                                    Brush.horizontalGradient(colorStops = ExpandedHorizontalFadedStops)
                                }
                                // The reflected artwork ends below the cover. Fade that edge into the card.
                                val artworkBottom = topSeamPx + realArtPx
                                val bottomFade = Brush.verticalGradient(
                                    colors = listOf(Color.White, Color.Transparent),
                                    startY = artworkBottom - 48.dp.toPx(),
                                    endY = artworkBottom,
                                )
                                onDrawWithContent {
                                    drawContent()
                                    if (isBlended) drawRect(Color.Black.copy(alpha = 0.35f))
                                    drawRect(brush = fadeBrush, blendMode = BlendMode.DstIn)
                                    drawRect(brush = bottomFade, blendMode = BlendMode.DstIn)
                                }
                            },
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .progressiveBlur(
                                    direction = 3,
                                    maxBlurDp = 48.dp,
                                    topSeamPx = topSeamPx,
                                    rightSeamPx = if (isBlended) realArtPx else 99999f,
                                ),
                        ) {
                            drawHorizontalAlbumWithReflections(
                                bitmap = imageBitmap,
                                cropX = cropX,
                                cropY = cropY,
                                side = side,
                                eighth = eighth,
                                realArtW = if (isBlended) realArtPx.coerceAtMost(size.width) else size.width,
                                realArtH = realArtPx,
                                topRefH = topSeamPx,
                                includeRightAndCorner = isBlended,
                                colorFilter = colorFilter,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawVerticalAlbumWithReflection(
    bitmap: ImageBitmap,
    cropX: Int,
    cropY: Int,
    side: Int,
    eighth: Int,
    colorFilter: ColorFilter? = null,
) {
    val artW = size.width
    val topSpace = size.height - artW
    if (topSpace <= 0f) {
        val visibleFraction = (size.height / artW).coerceIn(0f, 1f)
        val visibleSrcHeight = (side * visibleFraction).roundToInt()
        val srcY = cropY + (side - visibleSrcHeight)
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX, srcY),
            srcSize = IntSize(side, visibleSrcHeight),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(artW.roundToInt(), size.height.roundToInt()),
            colorFilter = colorFilter,
        )
    } else {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX, cropY),
            srcSize = IntSize(side, side),
            dstOffset = IntOffset(0, topSpace.roundToInt()),
            dstSize = IntSize(artW.roundToInt(), artW.roundToInt()),
            colorFilter = colorFilter,
        )
        scale(scaleX = 1f, scaleY = -1f, pivot = Offset(artW / 2f, topSpace / 2f)) {
            drawImage(
                image = bitmap,
                srcOffset = IntOffset(cropX, cropY),
                srcSize = IntSize(side, eighth),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(artW.roundToInt(), topSpace.roundToInt()),
                colorFilter = colorFilter,
            )
        }
    }
}

private fun DrawScope.drawHorizontalAlbumWithReflections(
    bitmap: ImageBitmap,
    cropX: Int,
    cropY: Int,
    side: Int,
    eighth: Int,
    realArtW: Float,
    realArtH: Float,
    topRefH: Float,
    includeRightAndCorner: Boolean,
    colorFilter: ColorFilter? = null,
) {
    drawImage(
        image = bitmap,
        srcOffset = IntOffset(cropX, cropY),
        srcSize = IntSize(side, side),
        dstOffset = IntOffset(0, topRefH.roundToInt()),
        dstSize = IntSize(realArtW.roundToInt(), realArtH.roundToInt()),
        colorFilter = colorFilter,
    )
    scale(scaleX = 1f, scaleY = -1f, pivot = Offset(realArtW / 2f, topRefH / 2f)) {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX, cropY),
            srcSize = IntSize(side, eighth),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(realArtW.roundToInt(), topRefH.roundToInt()),
            colorFilter = colorFilter,
        )
    }
    val rightRefW = size.width - realArtW
    if (!includeRightAndCorner || rightRefW.roundToInt() <= 0) return
    scale(scaleX = -1f, scaleY = 1f, pivot = Offset(realArtW + rightRefW / 2f, topRefH + realArtH / 2f)) {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX + side - eighth, cropY),
            srcSize = IntSize(eighth, side),
            dstOffset = IntOffset(realArtW.roundToInt(), topRefH.roundToInt()),
            dstSize = IntSize(rightRefW.roundToInt(), realArtH.roundToInt()),
            colorFilter = colorFilter,
        )
    }
    scale(scaleX = -1f, scaleY = -1f, pivot = Offset(realArtW + rightRefW / 2f, topRefH / 2f)) {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(cropX + side - eighth, cropY),
            srcSize = IntSize(eighth, eighth),
            dstOffset = IntOffset(realArtW.roundToInt(), 0),
            dstSize = IntSize(rightRefW.roundToInt(), topRefH.roundToInt()),
            colorFilter = colorFilter,
        )
    }
}

@Composable
internal fun ExpandedDominantGlowLayer(
    accentColor: Color,
    glowSides: OverlayPreferences.ExpandedGlowSides,
    glowAlphaProvider: () -> Float,
    modifier: Modifier,
) {
    Box(
        modifier = modifier.drawWithCache {
            val leftGradient = Brush.horizontalGradient(
                colorStops = arrayOf(0.00f to accentColor, 0.40f to Color.Transparent)
            )
            val rightGradient = Brush.horizontalGradient(
                colorStops = arrayOf(0.60f to Color.Transparent, 1.00f to accentColor)
            )
            val bottomGradient = Brush.verticalGradient(
                colorStops = arrayOf(0.40f to Color.Transparent, 1.00f to accentColor)
            )
            val topGradient = Brush.verticalGradient(
                colorStops = arrayOf(0.00f to accentColor, 0.40f to Color.Transparent)
            )
            onDrawBehind {
                val alpha = glowAlphaProvider()
                if (glowSides.left) drawRect(leftGradient, alpha = alpha)
                if (glowSides.right) drawRect(rightGradient, alpha = alpha)
                if (glowSides.bottom) drawRect(bottomGradient, alpha = alpha)
                if (glowSides.top) drawRect(topGradient, alpha = alpha)
            }
        }
    )
}

private val ExpandedVerticalBlendedAlphaStops = arrayOf(
    0.00f to Color.Transparent,
    0.20f to Color.Transparent,
    0.50f to Color.White.copy(alpha = 0.45f),
    0.80f to Color.White.copy(alpha = 0.85f),
    1.00f to Color.White,
)
private val ExpandedVerticalFadedAlphaStops = arrayOf(
    0.00f to Color.Transparent,
    0.20f to Color.Transparent,
    0.50f to Color.White.copy(alpha = 0.30f),
    0.80f to Color.White.copy(alpha = 0.65f),
    1.00f to Color.White.copy(alpha = 0.70f),
)
private val ExpandedHorizontalBlendedColors = listOf(Color.White, Color.Transparent)
private val ExpandedHorizontalFadedStops = arrayOf(
    0.00f to Color.White.copy(alpha = 0.65f),
    1.00f to Color.Transparent,
)


@Composable
private fun ParticleBackground(modifier: Modifier, tint: Color) {
    val still = ca.saboor.larpdot.ui.theme.LocalIslandStill.current || ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion.current
    val phase = if (still) null else rememberInfiniteTransition(label = "Music particles").animateFloat(
        0f, 1f, infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "Particle drift",
    )
    val points = remember {
        val random = kotlin.random.Random(67)
        List(52) { Triple(random.nextFloat(), random.nextFloat(), 0.4f + random.nextFloat()) }
    }
    Canvas(modifier) {
        val time = phase?.value ?: 0f
        points.forEach { (x, y, weight) ->
            val angle = (time + x) * 2f * Math.PI
            val center = Offset(size.width * x + (kotlin.math.sin(angle) * 8.dp.toPx()).toFloat(),
                size.height * ((1f + y - time) % 1f))
            drawCircle(tint.copy(alpha = .15f + weight * .27f), weight * 1.7.dp.toPx(), center)
        }
    }
}
