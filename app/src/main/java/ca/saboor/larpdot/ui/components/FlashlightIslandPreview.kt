package ca.saboor.larpdot.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.CameraCover
import ca.saboor.larpdot.ui.overlay.CompactFlashlightContent
import ca.saboor.larpdot.ui.overlay.ExpandedFlashlightAmbientGlow
import ca.saboor.larpdot.ui.overlay.ExpandedFlashlightContent
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.compactRadialGaugeExtraDp
import ca.saboor.larpdot.ui.overlay.islandFluidProgressBorder
import ca.saboor.larpdot.ui.overlay.rememberCompactFlashlightStatus
import ca.saboor.larpdot.ui.overlay.rememberCompactStatusExtraDp
import ca.saboor.larpdot.ui.overlay.rememberExpandedIslandColor
import ca.saboor.larpdot.ui.theme.LarpMotion

enum class FlashlightPreviewElement {
    MINIMIZED_PILL,
    MINIMIZED_RADIAL,
    EXPANDED_BACKGROUND,
    EXPANDED_BEAM,
    EXPANDED_BUTTON,
    MISC,
}

/**
 * Authentic live preview of the Flashlight Dynamic Island
 * (compact pill and morphing expanded card isolated in separate scopes so animating the
 * expanded card never recomposes the compact pill).
 */
@Composable
fun FlashlightIslandPreview(
    cutoutInfo: CutoutInfo,
    modifier: Modifier = Modifier,
    selectedElement: FlashlightPreviewElement? = null,
    onElementClick: ((FlashlightPreviewElement) -> Unit)? = null,
    showHiddenElements: Boolean = false,
) {
    val chrome = rememberIslandPreviewChromeState(cutoutInfo)
    val clickHandlers = remember(onElementClick) {
        if (onElementClick == null) emptyMap()
        else FlashlightPreviewElement.entries.associateWith { element -> { onElementClick(element) } }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlashlightCompactPreview(
            cutoutInfo = cutoutInfo,
            chrome = chrome,
            selectedElement = selectedElement,
            clickHandlers = clickHandlers,
        )
        FlashlightExpandedPreview(
            cutoutInfo = cutoutInfo,
            chrome = chrome,
            selectedElement = selectedElement,
            clickHandlers = clickHandlers,
            showHiddenElements = showHiddenElements,
        )
        if (onElementClick != null) {
            Text(
                text = "Tap any element or empty space to customize; tap the flashlight icon to toggle, drag to adjust brightness",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun FlashlightCompactPreview(
    cutoutInfo: CutoutInfo,
    chrome: IslandPreviewChromeState,
    selectedElement: FlashlightPreviewElement?,
    clickHandlers: Map<FlashlightPreviewElement, () -> Unit>,
) {
    val leftSide by OverlayPreferences.minimizedFlashlightLeftSideFlow.collectAsState()
    val rightSide by OverlayPreferences.minimizedFlashlightRightSideFlow.collectAsState()
    val hasRadial = leftSide == OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS ||
        rightSide == OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS
    val cutoutMode = chrome.cutoutMode
    val cutoutDiameterDp = chrome.cutoutDiameterDp
    val cutoutSpan = chrome.cutoutSpan
    val flashlightStatus = rememberCompactFlashlightStatus()
    val compactExtraDp = maxOf(
        if (hasRadial) compactRadialGaugeExtraDp(cutoutDiameterDp) else 0.dp,
        rememberCompactStatusExtraDp(flashlightStatus).coerceAtLeast(56.dp),
    )
    val compactWidth = cutoutSpan + compactExtraDp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        MinimizedIslandPreviewSurface(
            cutoutInfo = cutoutInfo,
            cutoutMode = cutoutMode,
            width = compactWidth,
            height = cutoutDiameterDp,
            cornerRadius = chrome.compactCornerRadius,
            outlineColor = chrome.outline,
            selected = selectedElement == FlashlightPreviewElement.MINIMIZED_PILL,
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CompactFlashlightContent(
                    cutoutDiameterDp = cutoutDiameterDp,
                    cutoutSpan = cutoutSpan,
                    status = flashlightStatus,
                    leftSide = leftSide,
                    rightSide = rightSide,
                    onIconClick = clickHandlers[FlashlightPreviewElement.MINIMIZED_PILL],
                    onRadialClick = clickHandlers[FlashlightPreviewElement.MINIMIZED_RADIAL],
                    onBackgroundClick = clickHandlers[FlashlightPreviewElement.MINIMIZED_PILL],
                    highlightIcon = selectedElement == FlashlightPreviewElement.MINIMIZED_PILL,
                    highlightRadial = selectedElement == FlashlightPreviewElement.MINIMIZED_RADIAL,
                )
                PreviewCameraCutout(
                    diameter = cutoutDiameterDp,
                    mode = cutoutMode,
                    span = cutoutSpan,
                    modifier = Modifier.align(if (cutoutMode.attachesToEdge) Alignment.TopCenter else Alignment.Center),
                    minimized = true,
                )
            }
        }
    }
}

@Composable
private fun FlashlightExpandedPreview(
    cutoutInfo: CutoutInfo,
    chrome: IslandPreviewChromeState,
    selectedElement: FlashlightPreviewElement?,
    clickHandlers: Map<FlashlightPreviewElement, () -> Unit>,
    showHiddenElements: Boolean,
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val beamStyle by OverlayPreferences.flashlightBeamStyleFlow.collectAsState()
    val orientation by OverlayPreferences.flashlightOrientationFlow.collectAsState()
    val cameraCoverStyle by OverlayPreferences.cameraCoverStyleFlow.collectAsState()
    val backgroundColor = rememberExpandedIslandColor(IslandType.FLASHLIGHT)
    val cutoutMode = chrome.cutoutMode
    val cutoutDiameterDp = chrome.cutoutDiameterDp
    val cutoutSpan = chrome.cutoutSpan

    val screenWidthDp = configuration.screenWidthDp.dp
    val isHorizontal = orientation == OverlayPreferences.FlashlightOrientation.HORIZONTAL
    val targetCardWidth = if (isHorizontal) screenWidthDp - 32.dp else minOf(screenWidthDp - 96.dp, 220.dp)
    val targetCardHeight = if (isHorizontal) {
        cutoutDiameterDp + if (beamStyle == OverlayPreferences.FlashlightBeamStyle.SLIDER) 64.dp else 96.dp
    } else {
        290.dp
    }
    val previewCardWidth by animateDpAsState(
        targetValue = targetCardWidth,
        animationSpec = LarpMotion.resize(),
        label = "flashlight_preview_width",
    )
    val previewCardHeight by animateDpAsState(
        targetValue = targetCardHeight,
        animationSpec = LarpMotion.resize(),
        label = "flashlight_preview_height",
    )
    val cameraTop = if (cutoutMode.attachesToEdge) 0.dp else (18.dp - cutoutDiameterDp / 2f).coerceAtLeast(0.dp)
    val topContentInsetDp = if (cutoutMode.attachesToEdge) {
        cutoutDiameterDp + 4.dp
    } else {
        cameraTop + cutoutDiameterDp
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val cardWidth = previewCardWidth.coerceIn(1.dp, maxWidth.coerceAtLeast(1.dp))
        val cardLeft = (screenWidthDp - cardWidth) / 2f
        val markerWidth = cutoutSpan.coerceAtMost(cardWidth)
        val deviceCameraX = with(density) { cutoutInfo.centerX.toDp() }
        val cameraLeft = (deviceCameraX - cardLeft - markerWidth / 2f).coerceIn(0.dp, cardWidth - markerWidth)
        val expandedCornerRadiusDp = chrome.expandedCornerRadiusDp(cutoutInfo, density, cardWidth, previewCardHeight)
        val containerShape = previewCardShape(expandedCornerRadiusDp, chrome.squircleEnabled, cutoutMode)
        ExpandedIslandPreviewSurface(
            modifier = Modifier
                .width(cardWidth)
                .height(previewCardHeight)
                .semantics { contentDescription = "Expanded flashlight preview" }
                .islandFluidProgressBorder(
                    progressFraction = 0f,
                    cornerRadius = expandedCornerRadiusDp,
                    shape = containerShape,
                    strokeWidth = if (selectedElement == FlashlightPreviewElement.EXPANDED_BACKGROUND) 1.5.dp else 0.75.dp,
                    trackColor = when {
                        selectedElement == FlashlightPreviewElement.EXPANDED_BACKGROUND -> MaterialTheme.colorScheme.primary
                        else -> chrome.outline
                    },
                    progressColor = Color.Transparent,
                ),
            shape = containerShape,
            color = backgroundColor.copy(alpha = chrome.backgroundOpacity),
            attachedToEdge = cutoutMode.attachesToEdge,
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopStart,
            ) {
                ExpandedFlashlightAmbientGlow(
                    isHorizontal = isHorizontal,
                    modifier = Modifier.matchParentSize().clip(containerShape),
                )
                CameraCover(
                    style = cameraCoverStyle,
                    centerX = cameraLeft + markerWidth / 2f,
                    centerY = cameraTop + cutoutDiameterDp / 2f,
                    diameter = cutoutDiameterDp,
                    modifier = Modifier.matchParentSize().clip(containerShape),
                )
                ExpandedFlashlightContent(
                    topContentInset = topContentInsetDp,
                    onBackgroundClick = clickHandlers[FlashlightPreviewElement.EXPANDED_BACKGROUND],
                    onBeamClick = clickHandlers[FlashlightPreviewElement.EXPANDED_BEAM],
                    onButtonClick = clickHandlers[FlashlightPreviewElement.EXPANDED_BUTTON],
                    highlightBeam = selectedElement == FlashlightPreviewElement.EXPANDED_BEAM,
                    highlightButton = selectedElement == FlashlightPreviewElement.EXPANDED_BUTTON,
                    backgroundShape = containerShape,
                    drawAmbientGlow = false,
                    showHiddenElements = showHiddenElements,
                )

                PreviewCameraCutout(
                    diameter = cutoutDiameterDp,
                    mode = cutoutMode,
                    span = markerWidth,
                    modifier = Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(x = cameraLeft, y = cameraTop),
                )
            }
        }
    }
}
