package ca.saboor.larpdot.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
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
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.attachedIslandShape
import ca.saboor.larpdot.ui.overlay.drawAttachedIsland
import ca.saboor.larpdot.ui.overlay.islandFluidProgressBorder
import ca.saboor.larpdot.ui.theme.CompactIslandBackgroundColor
import ca.saboor.larpdot.ui.overlay.drawCameraCutoutOutline
import ca.saboor.larpdot.ui.overlay.squircleShape
import ca.saboor.larpdot.ui.theme.LarpIcons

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
        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
            Icon(LarpIcons.Close, contentDescription = "Close $title settings", modifier = Modifier.size(18.dp))
        }
    }
    LarpDivider()
}

private val MinimizedPreviewEdgeGap = 8.dp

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

    Canvas(modifier.width(span).height(diameter)) {
        val shoulder = minOf(3.dp.toPx(), size.width / 4f)
        val strokeWidth = 0.75.dp.toPx()
        val shape = attachedIslandShape(
            edge = CutoutEdge.TOP,
            extensionPx = (if (minimized) MinimizedPreviewEdgeGap.toPx() else 0f) + strokeWidth,
            radiusPx = size.height * if (mode == IslandCutoutMode.TEARDROP) 0.5f else 0.3f,
            teardrop = mode == IslandCutoutMode.TEARDROP,
            shoulderLimitPx = shoulder,
        )
        val body = Size(size.width - shoulder * 2f, size.height)
        val outline = shape.createOutline(body, layoutDirection, this) as Outline.Generic
        translate(left = shoulder) {
            drawPath(outline.path, Color(0xFF0D0D0D))
            drawPath(outline.path, Color(0x28FFFFFF), style = Stroke(strokeWidth))
        }
    }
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
        val shape = RoundedCornerShape(radius)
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
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clipToBounds()
            .padding(top = edgeGap),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val bodyWidth = width.coerceAtMost((maxWidth - 24.dp).coerceAtLeast(1.dp))
        val shape = with(density) {
            attachedIslandShape(
                edge = CutoutEdge.TOP,
                extensionPx = edgeGap.toPx(),
                radiusPx = cornerRadius.toPx(),
                teardrop = cutoutMode == IslandCutoutMode.TEARDROP,
                shoulderLimitPx = ((maxWidth - bodyWidth) / 2f).toPx(),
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
    blurEnabled: Boolean,
    cutoutMode: IslandCutoutMode,
    compactDepth: Dp,
): Shape {
    val density = LocalDensity.current
    if (cutoutMode.attachesToEdge) {
        val compactRadius = OverlayPreferences.compactCornerRadiusFlow.collectAsState().value.dp
        return with(density) {
            attachedIslandShape(
                edge = CutoutEdge.TOP,
                extensionPx = 0f,
                radiusPx = cornerRadiusDp.toPx(),
                teardrop = cutoutMode == IslandCutoutMode.TEARDROP,
                compactDepthPx = compactDepth.toPx(),
                compactRadiusPx = compactRadius.toPx(),
            )
        }
    }
    if (!squircleEnabled || blurEnabled) {
        return RoundedCornerShape(cornerRadiusDp)
    }
    val radiusPx = with(density) { cornerRadiusDp.toPx() }
    return squircleShape(radiusPx, 0.80f)
}
