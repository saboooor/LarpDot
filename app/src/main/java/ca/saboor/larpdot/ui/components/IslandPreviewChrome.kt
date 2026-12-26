@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.toArgb
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.dynamicIslandOutlineStrength
import ca.saboor.larpdot.service.resolveIslandOutlineStrength
import ca.saboor.larpdot.ui.overlay.attachedIslandShape
import ca.saboor.larpdot.ui.overlay.drawAttachedIsland
import ca.saboor.larpdot.ui.overlay.expandedIslandCornerRadius
import ca.saboor.larpdot.ui.overlay.expandedTopEdgePanelTop
import ca.saboor.larpdot.ui.overlay.islandCameraGeometry
import ca.saboor.larpdot.ui.overlay.islandCutoutMode
import ca.saboor.larpdot.ui.overlay.islandFluidProgressBorder
import ca.saboor.larpdot.ui.overlay.islandOutlineColor
import ca.saboor.larpdot.ui.overlay.rememberExpandedBackgroundOpacity
import ca.saboor.larpdot.ui.overlay.rememberExpandedSquircleEnabled
import ca.saboor.larpdot.ui.theme.CompactIslandBackgroundColor
import ca.saboor.larpdot.ui.overlay.drawCameraCutoutOutline
import ca.saboor.larpdot.ui.overlay.expandedCardShape
import ca.saboor.larpdot.ui.theme.LarpIcons

internal data class IslandPreviewChromeState(
    val cutoutMode: IslandCutoutMode,
    val cutoutDiameterDp: Dp,
    val cutoutSpan: Dp,
    val compactThickness: Dp,
    val compactCornerRadius: Dp,
    val cornerRadius: Float,
    val squircleEnabled: Boolean,
    val backgroundOpacity: Float,
    val outline: Color,
) {
    fun expandedCornerRadiusDp(
        cutoutInfo: CutoutInfo,
        density: Density,
        cardWidth: Dp? = null,
        cardHeight: Dp? = null,
    ): Dp {
        if (cutoutMode.attachesToEdge) return compactCornerRadius
        val base = expandedIslandCornerRadius(
            preferredRadius = cornerRadius,
            displayRadius = with(density) { cutoutInfo.displayCornerRadiusPx.toDp().value },
            squircle = squircleEnabled,
            topInset = expandedTopEdgePanelTop(null, cutoutInfo.manualOffsetY),
        ).dp
        return if (cardWidth == null || cardHeight == null) {
            base
        } else {
            base.coerceAtMost(minOf(cardWidth, cardHeight) / 2f)
        }
    }
}

@Composable
internal fun rememberIslandPreviewChromeState(
    cutoutInfo: CutoutInfo,
    outlineAccent: Color = Color.White,
): IslandPreviewChromeState {
    val density = LocalDensity.current
    val cutoutMode = islandCutoutMode(cutoutInfo)
    val cameraGeometry = islandCameraGeometry(cutoutInfo.radiusPx, density.density)
    val cutoutDiameterDp = cameraGeometry.diameter.dp
    val cutoutSpan = previewCutoutSpan(cutoutInfo, cutoutMode, cutoutDiameterDp, density)
    val compactRadiusFlow = if (cutoutMode.attachesToEdge) OverlayPreferences.notchLowerCornerRadiusFlow
        else OverlayPreferences.compactCornerRadiusFlow
    val compactCornerRadius by compactRadiusFlow.collectAsState()
    val cornerRadius by OverlayPreferences.islandCornerRadius.collectAsState()
    val squircleEnabled = rememberExpandedSquircleEnabled()
    val outline = previewIslandOutlineColor(
        cutoutMode = cutoutMode,
        backgroundArgb = MaterialTheme.colorScheme.background.toArgb(),
        accent = outlineAccent,
    )
    return IslandPreviewChromeState(
        cutoutMode = cutoutMode,
        cutoutDiameterDp = cutoutDiameterDp,
        cutoutSpan = cutoutSpan,
        compactThickness = cameraGeometry.thickness.dp,
        compactCornerRadius = compactCornerRadius.dp,
        cornerRadius = cornerRadius,
        squircleEnabled = squircleEnabled,
        backgroundOpacity = rememberExpandedBackgroundOpacity(),
        outline = outline,
    )
}

@Composable
internal fun previewIslandOutlineColor(
    cutoutMode: IslandCutoutMode,
    backgroundArgb: Int,
    accent: Color = Color.White,
): Color {
    if (cutoutMode.attachesToEdge) return Color.Transparent
    val mode by OverlayPreferences.islandOutlineModeFlow.collectAsState()
    val tintOutline by OverlayPreferences.tintIslandOutlineFlow.collectAsState()
    val dynamicStrength = remember(backgroundArgb) { dynamicIslandOutlineStrength(listOf(backgroundArgb)) }
    return islandOutlineColor(
        resolveIslandOutlineStrength(mode, dynamicStrength),
        color = if (tintOutline) accent else Color.White,
    )
}

@Composable
internal fun IslandPreviewInspectorHeader(title: String, icon: ImageVector, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onDismiss, modifier = Modifier.size(32.dp)) {
            Icon(LarpIcons.Close, contentDescription = "Close $title settings", modifier = Modifier.size(18.dp))
        }
    }
    LarpDivider()
}

private val MinimizedPreviewEdgeGap = 8.dp

@Composable
internal fun BoxScope.MinimizedPreviewCutout(diameter: Dp, mode: IslandCutoutMode, span: Dp) {
    PreviewCameraCutout(
        diameter = diameter,
        mode = mode,
        span = span,
        modifier = Modifier.align(if (mode.attachesToEdge) Alignment.TopCenter else Alignment.Center),
        minimized = true,
    )
}

/** Shared camera or edge cutout shown in the in-app island previews. */
@Composable
internal fun PreviewCameraCutout(
    diameter: Dp,
    mode: IslandCutoutMode,
    span: Dp,
    modifier: Modifier = Modifier,
    minimized: Boolean = false,
) {
    if (!mode.attachesToEdge) {
        Canvas(modifier.size(diameter)) {
            val radius = size.minDimension / 2f
            drawCircle(Color(0xFF0D0D0D), radius = radius)
            drawCameraCutoutOutline(center, radius)
        }
        return
    }

    Spacer(
        modifier
            .width(span)
            .height(diameter)
            .drawWithCache {
                val shoulder = minOf(3.dp.toPx(), size.width / 4f)
                val strokeWidth = 0.75.dp.toPx()
                val stroke = Stroke(strokeWidth)
                val shape = attachedIslandShape(
                    edge = CutoutEdge.TOP,
                    extensionPx = (if (minimized) MinimizedPreviewEdgeGap.toPx() else 0f) + strokeWidth,
                    lowerRadiusPx = size.height * 0.3f,
                    upperRadiusPx = shoulder,
                    shoulderLimitPx = shoulder,
                )
                val body = Size(size.width - shoulder * 2f, size.height)
                val outline = shape.createOutline(body, layoutDirection, this) as Outline.Generic
                onDrawBehind {
                    translate(left = shoulder) {
                        drawPath(outline.path, Color(0xFF0D0D0D))
                        drawPath(outline.path, Color(0x28FFFFFF), style = stroke)
                    }
                }
            },
    )
}

@Composable
internal fun MinimizedIslandPreviewSurface(
    cutoutInfo: CutoutInfo,
    cutoutMode: IslandCutoutMode,
    width: Dp,
    height: Dp,
    cornerRadius: Dp,
    outlineColor: Color,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!cutoutMode.attachesToEdge) {
        val radius = cornerRadius.coerceAtMost(height / 2f)
        val shape = remember(radius) { RoundedCornerShape(radius) }
        Surface(
            modifier = Modifier.width(width).height(height).then(modifier).islandFluidProgressBorder(
                progressFraction = 0f,
                cornerRadius = radius,
                shape = shape,
                strokeWidth = if (selected) 1.5.dp else 0.75.dp,
                trackColor = if (selected) MaterialTheme.colorScheme.primary else outlineColor,
                progressColor = Color.Transparent,
            ),
            shape = shape,
            color = CompactIslandBackgroundColor,
            shadowElevation = 6.dp,
            content = content,
        )
        return
    }

    val density = LocalDensity.current
    val horizontalCutout = cutoutInfo.edge == CutoutEdge.TOP || cutoutInfo.edge == CutoutEdge.BOTTOM
    val hardwareDepth = cutoutInfo.boundingRect?.let { if (horizontalCutout) it.height() else it.width() } ?: 0
    val bodyHeight = maxOf(height, with(density) { hardwareDepth.toDp() })
    // This is a portrait preview even while the settings window is in landscape.
    val edgeGap = MinimizedPreviewEdgeGap
    val upperRadiusDp by OverlayPreferences.notchUpperCornerRadiusFlow.collectAsState()
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clipToBounds()
            .padding(top = edgeGap),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val bodyWidth = width.coerceAtMost((maxWidth - 24.dp).coerceAtLeast(1.dp))
        val shoulderLimitPx = with(density) { ((maxWidth - bodyWidth) / 2f).toPx() }
        val edgeGapPx = with(density) { edgeGap.toPx() }
        val radiusPx = with(density) { cornerRadius.toPx() }
        val upperRadiusPx = with(density) { upperRadiusDp.dp.toPx() }
        val shape = remember(edgeGapPx, radiusPx, upperRadiusPx, shoulderLimitPx) {
            attachedIslandShape(
                edge = CutoutEdge.TOP,
                extensionPx = edgeGapPx,
                lowerRadiusPx = radiusPx,
                upperRadiusPx = upperRadiusPx,
                shoulderLimitPx = shoulderLimitPx,
            )
        }
        Box(
            Modifier.width(bodyWidth).height(bodyHeight).then(modifier)
                .drawAttachedIsland(shape, CompactIslandBackgroundColor),
        ) {
            Box(Modifier.fillMaxSize().clip(shape)) { content() }
        }
    }
}

internal fun previewCutoutSpan(
    cutoutInfo: CutoutInfo,
    cutoutMode: IslandCutoutMode,
    cameraDiameter: Dp,
    density: Density,
): Dp {
    val bounds = cutoutInfo.boundingRect?.takeIf { cutoutMode.attachesToEdge } ?: return cameraDiameter
    val physicalSpan = when (cutoutInfo.edge) {
        CutoutEdge.TOP, CutoutEdge.BOTTOM -> bounds.width()
        CutoutEdge.LEFT, CutoutEdge.RIGHT -> bounds.height()
    }
    return maxOf(cameraDiameter, with(density) { physicalSpan.toDp() })
}

@Composable
internal fun ExpandedIslandPreviewSurface(
    modifier: Modifier,
    shape: Shape,
    color: Color,
    attachedToEdge: Boolean,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides contentColorFor(color)) {
        val shell = if (attachedToEdge) Modifier.drawAttachedIsland(shape, color)
        else Modifier.shadow(14.dp, shape, clip = false).background(color, shape)
        Box(modifier.then(shell)) {
            Box(Modifier.clipToBounds()) { content() }
        }
    }
}

/** Draws attached modes at the top edge of the preview, in portrait orientation. */
@Composable
internal fun previewCardShape(
    cornerRadiusDp: Dp,
    squircleEnabled: Boolean,
    cutoutMode: IslandCutoutMode,
): Shape {
    val density = LocalDensity.current
    if (cutoutMode.attachesToEdge) {
        val radiusPx = with(density) { cornerRadiusDp.toPx() }
        val upperRadiusDp by OverlayPreferences.notchUpperCornerRadiusFlow.collectAsState()
        val upperRadiusPx = with(density) { upperRadiusDp.dp.toPx() }
        return remember(radiusPx, upperRadiusPx) {
            attachedIslandShape(
                edge = CutoutEdge.TOP,
                extensionPx = 0f,
                lowerRadiusPx = radiusPx,
                upperRadiusPx = upperRadiusPx,
            )
        }
    }
    return remember(density, cornerRadiusDp, squircleEnabled) {
        density.expandedCardShape(cornerRadiusDp, rounded = !squircleEnabled)
    }
}
