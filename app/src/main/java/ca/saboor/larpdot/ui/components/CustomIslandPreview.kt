@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandPosition
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.CustomIslandSources
import ca.saboor.larpdot.service.CustomIslandTapAction
import ca.saboor.larpdot.ui.overlay.customIslandSources
import ca.saboor.larpdot.ui.overlay.rememberCustomExpandedWidths
import ca.saboor.larpdot.ui.overlay.CustomIslandImageContent
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.IslandPageNavigation
import ca.saboor.larpdot.ui.overlay.CampfireLayout
import ca.saboor.larpdot.ui.overlay.CameraCover
import ca.saboor.larpdot.ui.overlay.CustomExpandedWingIcon
import ca.saboor.larpdot.ui.overlay.CustomExpandedWingLayout
import ca.saboor.larpdot.ui.overlay.CustomIslandExpandedBackground
import ca.saboor.larpdot.ui.overlay.CustomIslandWidget
import ca.saboor.larpdot.ui.overlay.CustomIslandWings
import ca.saboor.larpdot.ui.overlay.CustomExpandedComponents
import ca.saboor.larpdot.ui.overlay.CustomWingText
import ca.saboor.larpdot.ui.overlay.customWidgetWingInset
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.rememberExpandedIslandColor
import ca.saboor.larpdot.ui.overlay.image
import ca.saboor.larpdot.ui.overlay.rememberCustomIslandCompactExtra
import ca.saboor.larpdot.ui.overlay.rememberCustomIslandDominantColor
import ca.saboor.larpdot.ui.overlay.rememberCustomIslandOutlineAccent
import ca.saboor.larpdot.ui.overlay.rememberCustomIslandPlaceholderValues
import ca.saboor.larpdot.ui.overlay.secondaryBubbleIconSize
import ca.saboor.larpdot.ui.overlay.withoutBlankWingText
import ca.saboor.larpdot.ui.theme.LarpIcons

private val CustomExpandedWingPreviewShape = RoundedCornerShape(12.dp)

@Composable
internal fun CustomIslandPreview(
    configuredIsland: CustomIsland,
    cutoutInfo: CutoutInfo,
    selected: CustomIslandPosition?,
    selectedComponentId: String?,
    onSelectComponent: (String) -> Unit,
    onAddComponent: () -> Unit,
    onSelect: (CustomIslandPosition) -> Unit,
    showHiddenElements: Boolean = false,
    pageId: String = "",
    onPageChange: ((String) -> Unit)? = null,
) {
    val sources = customIslandSources(configuredIsland)
    val dominantColor = rememberCustomIslandDominantColor(configuredIsland, sources).first
    val placeholderValues = rememberCustomIslandPlaceholderValues(configuredIsland, sources, preview = true)
    val island = configuredIsland.copy(
        left = configuredIsland.left.withoutBlankWingText(placeholderValues),
        right = configuredIsland.right.withoutBlankWingText(placeholderValues),
        expandedLeft = configuredIsland.expandedLeft.withoutBlankWingText(placeholderValues),
        expandedRight = configuredIsland.expandedRight.withoutBlankWingText(placeholderValues),
    )
    val showCampfire = island.usesCampfire && pageId.isEmpty()
    val components = island.componentsOnPage(pageId)
    val appOverride = island.tapAppPackage.takeIf { island.tapAction == CustomIslandTapAction.OPEN_APP }
    val density = LocalDensity.current
    val backgroundColor = rememberExpandedIslandColor(IslandType.CUSTOM, custom = island)
    val cameraCoverStyle by OverlayPreferences.cameraCoverStyleFlow.collectAsState()
    val chrome = rememberIslandPreviewChromeState(
        cutoutInfo = cutoutInfo,
        outlineAccent = rememberCustomIslandOutlineAccent(island),
    )
    val cutoutMode = chrome.cutoutMode
    val diameter = chrome.cutoutDiameterDp
    val cutoutSpan = chrome.cutoutSpan
    val outline = chrome.outline

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val compactExtra = rememberCustomIslandCompactExtra(
            island = island,
            thickness = diameter,
            preview = true,
            placeholderValues = placeholderValues,
        )
        val compactWidth = (cutoutSpan + compactExtra).coerceAtMost(maxWidth)
        val widths = rememberCustomExpandedWidths(
            island, maxWidth, diameter,
            preview = true,
            previewSources = sources,
            showEmptyWings = showHiddenElements,
        )
        val cardWidth = widths.card
        val fitContent = island.main.autoWidth
        val previewTop = if (cutoutMode.attachesToEdge) 0.dp else 14.dp
        val cameraTop = (with(density) { cutoutInfo.centerY.toDp() } - diameter / 2 - previewTop).coerceAtLeast(0.dp)
        val radius = chrome.expandedCornerRadiusDp(cutoutInfo, density)
        val cardShape = previewCardShape(
            radius,
            chrome.squircleEnabled,
            cutoutMode,
        )

        @Composable
        fun ExpandedWing(slot: CustomIslandSlot, position: CustomIslandPosition, width: Dp) {
            CustomExpandedWingPreview(
                slot = slot,
                position = position,
                selected = selected,
                onSelect = onSelect,
                sources = sources,
                placeholderValues = placeholderValues,
                appOverride = appOverride,
                dominantColor = dominantColor,
                modifier = if (width.isSpecified) Modifier.width(width) else Modifier,
            )
        }

        val addComponent: @Composable () -> Unit = {
            FilledTonalIconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = onAddComponent,
                modifier = Modifier.appTourTarget(AppTourStep.ADD_COMPONENT),
            ) {
                Icon(LarpIcons.Add, contentDescription = "Add component")
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!island.isSwipeDownOnly) {
                MinimizedIslandPreviewSurface(
                    cutoutInfo = cutoutInfo,
                    cutoutMode = cutoutMode,
                    width = compactWidth,
                    height = diameter,
                    cornerRadius = chrome.compactCornerRadius,
                    outlineColor = outline,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CustomIslandWings(
                            diameter,
                            island,
                            cutoutSpan = cutoutSpan,
                            left = {
                                if (showHiddenElements || island.left.hasContent) {
                                    CustomWingPreview(island.left, CustomIslandPosition.LEFT, diameter, selected, onSelect, sources, placeholderValues, appOverride, dominantColor)
                                }
                            },
                            right = {
                                if (showHiddenElements || island.right.hasContent) {
                                    CustomWingPreview(island.right, CustomIslandPosition.RIGHT, diameter, selected, onSelect, sources, placeholderValues, appOverride, dominantColor)
                                }
                            },
                        )
                        MinimizedPreviewCutout(diameter, cutoutMode, cutoutSpan)
                    }
                }
            }

            ExpandedIslandPreviewSurface(
                modifier = Modifier.width(cardWidth).heightIn(max = 360.dp).then(
                    if (outline.alpha > 0f) Modifier.border(0.75.dp, outline, cardShape) else Modifier
                ),
                shape = cardShape,
                color = backgroundColor.copy(alpha = chrome.backgroundOpacity),
                attachedToEdge = cutoutMode.attachesToEdge,
            ) {
                Box(Modifier.fillMaxWidth()) {
                    CustomIslandExpandedBackground(
                        island = island,
                        sources = sources,
                        backgroundOpacity = chrome.backgroundOpacity,
                        preview = true,
                        dominantColor = dominantColor,
                        modifier = Modifier.matchParentSize().clip(cardShape),
                    )
                    CameraCover(
                        style = cameraCoverStyle,
                        centerX = cardWidth / 2f,
                        centerY = cameraTop + diameter / 2f,
                        diameter = diameter,
                        modifier = Modifier.matchParentSize().clip(cardShape),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.weight(1f, fill = false).then(if (showCampfire) Modifier.clip(cardShape) else Modifier)) {
                            CampfireLayout(showCampfire, cameraTop + diameter, interactive = false, preview = true,
                                cameraX = cardWidth / 2, cameraSpan = cutoutSpan, slot = island.main) { componentInset ->
                                if (showCampfire && fitContent && components.isEmpty() &&
                                    !island.expandedLeft.hasContent && !island.expandedRight.hasContent) return@CampfireLayout
                                CustomExpandedWingLayout(
                                    slot = island.main,
                                    topInset = componentInset,
                                    contentBelowWings = widths.contentBelowWings,
                                    scrollsWithCampfire = showCampfire,
                                    leftWing = if (island.expandedLeft.hasContent || showHiddenElements && !fitContent) {
                                        { ExpandedWing(island.expandedLeft, CustomIslandPosition.EXPANDED_LEFT, widths.leftWing) }
                                    } else null,
                                    rightWing = if (island.expandedRight.hasContent || showHiddenElements && !fitContent) {
                                        { ExpandedWing(island.expandedRight, CustomIslandPosition.EXPANDED_RIGHT, widths.rightWing) }
                                    } else null,
                                ) { centerModifier ->
                                    Column(
                                        modifier = centerModifier,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        if (components.isNotEmpty()) {
                                            CustomExpandedComponents(
                                                island,
                                                if (showCampfire) Modifier.fillMaxWidth() else Modifier.weight(1f, fill = false).fillMaxWidth(),
                                                interactive = false,
                                                preview = true,
                                                pageId = pageId,
                                                selectedComponentId = selectedComponentId,
                                                onSelectComponent = onSelectComponent,
                                            )
                                        }
                                        if (!fitContent) addComponent()
                                    }
                                }
                            }
                        }
                        if (island.extraPages.isNotEmpty()) {
                            val ids = island.pageIds
                            IslandPageNavigation(ids.indexOf(pageId).coerceAtLeast(0), ids.size, onPageChange != null, overlay = true) {
                                onPageChange?.invoke(ids[it])
                            }
                        }
                    }
                    PreviewCameraCutout(
                        diameter = diameter,
                        mode = cutoutMode,
                        span = cutoutSpan,
                        modifier = Modifier.align(Alignment.TopCenter)
                            .offset(y = if (cutoutMode.attachesToEdge) 0.dp else cameraTop),
                    )
                }
            }
            if (fitContent) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showHiddenElements && !island.expandedLeft.hasContent) {
                        ExpandedWing(island.expandedLeft, CustomIslandPosition.EXPANDED_LEFT, Dp.Unspecified)
                    }
                    addComponent()
                    if (showHiddenElements && !island.expandedRight.hasContent) {
                        ExpandedWing(island.expandedRight, CustomIslandPosition.EXPANDED_RIGHT, Dp.Unspecified)
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomExpandedWingPreview(
    slot: CustomIslandSlot,
    position: CustomIslandPosition,
    selected: CustomIslandPosition?,
    onSelect: (CustomIslandPosition) -> Unit,
    sources: CustomIslandSources?,
    placeholderValues: Map<String, String>,
    appOverride: String?,
    dominantColor: Color?,
    modifier: Modifier = Modifier,
) {
    val highlight = selected == position
    val borderColor = if (highlight) MaterialTheme.colorScheme.primary else Color(0x33FFFFFF)
    val wingModifier = if (slot.text != null) {
        modifier.widthIn(min = 48.dp, max = 140.dp)
    } else {
        modifier.width(48.dp)
    }
    Box(
        modifier = wingModifier
            .height(48.dp)
            .border(if (highlight) 2.dp else 1.dp, borderColor, CustomExpandedWingPreviewShape)
            .clickable(onClickLabel = "Edit ${position.label.lowercase()}", role = Role.Button) { onSelect(position) },
        contentAlignment = Alignment.Center,
    ) {
        CustomExpandedWingIcon(
            slot = slot,
            sources = sources,
            appOverride = appOverride,
            preview = true,
            placeholderValues = placeholderValues,
            dominantColor = dominantColor,
        )
    }
}

@Composable
private fun CustomWingPreview(
    slot: CustomIslandSlot,
    position: CustomIslandPosition,
    diameter: Dp,
    selected: CustomIslandPosition?,
    onSelect: (CustomIslandPosition) -> Unit,
    sources: CustomIslandSources?,
    placeholderValues: Map<String, String>,
    appOverride: String?,
    dominantColor: Color?,
) {
    val highlight = selected == position
    Box(
        modifier = Modifier.fillMaxSize()
            .border(1.5.dp, if (highlight) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
            .clickable(onClickLabel = "Edit ${position.label.lowercase()}", role = Role.Button) { onSelect(position) },
        contentAlignment = if (position == CustomIslandPosition.LEFT) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        CustomSlotPreview(
            slot = slot,
            modifier = Modifier.width(slot.width.dp).fillMaxHeight(),
            iconSize = secondaryBubbleIconSize(diameter),
            sources = sources,
            placeholderValues = placeholderValues,
            appOverride = appOverride,
            dominantColor = dominantColor,
        )
    }
}

@Composable
private fun CustomSlotPreview(
    slot: CustomIslandSlot,
    modifier: Modifier = Modifier,
    iconSize: Dp,
    sources: CustomIslandSources?,
    placeholderValues: Map<String, String>,
    appOverride: String?,
    dominantColor: Color?,
) {
    val widgetId = slot.widgetId
    val provider = remember(widgetId) { widgetId?.let(CustomIslandWidgets::info) }
    val iconModifier = Modifier.size(iconSize)
    val iconTint = resolveCustomIslandColor(slot.iconColor, MaterialTheme.colorScheme.primary, dominantColor)
    when {
        widgetId != null && provider != null -> Box(Modifier.padding(vertical = customWidgetWingInset)) {
            CustomIslandWidget(widgetId, interactive = false, modifier = modifier, colorKey = slot.colorKey)
        }
        slot.text != null -> CustomWingText(
            slot = slot,
            placeholderValues = placeholderValues,
            maxLines = 1,
            dominantColor = dominantColor,
            modifier = Modifier,
        )
        slot.image != null && sources != null -> CustomIslandImageContent(
            slot.image,
            sources,
            iconModifier,
            compact = true,
            preview = true,
            appOverride = appOverride,
            tint = if (slot.image == CustomIslandImage.NOTIFICATION_ICON) iconTint else null,
        )
        slot.icon != null -> Icon(slot.icon.image, slot.icon.label, iconModifier, iconTint)
        widgetId != null -> Icon(LarpIcons.Apps, "Widget unavailable", iconModifier, MaterialTheme.colorScheme.outline)
        else -> Icon(LarpIcons.Add, "Empty", iconModifier, MaterialTheme.colorScheme.outline)
    }
}
