@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CompactContentAlignment
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.cutout.manualCutoutHorizontalOffsetRange
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpConfigurationPreview
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpOptionGroupRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.overlay.expandedIslandCornerRadius
import ca.saboor.larpdot.ui.overlay.expandedTopEdgePanelTop
import ca.saboor.larpdot.ui.overlay.islandCameraGeometry
import ca.saboor.larpdot.ui.overlay.rememberExpandedSquircleEnabled
import ca.saboor.larpdot.ui.theme.LarpIcons

internal const val LARP_CONFIGURATION_TITLE = "Larp configuration"

@Composable
internal fun LarpConfigurationSettingsPreview() {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    LaunchedEffect(configuration.screenWidthDp, configuration.screenHeightDp, configuration.orientation) {
        OverlayPreferences.syncCutoutProfileForDisplay(context)
    }
    val config by OverlayPreferences.cutoutConfigFlow.collectAsState()
    val hardwareCutout = remember(context, configuration) { CutoutDetector.detectHardwareCutout(context) }
    LarpConfigurationPreview(CutoutDetector.applyManualCutoutConfig(hardwareCutout, config, LocalDensity.current.density))
}

@Composable
internal fun LarpConfigurationCard(includeExpandedCornerRadius: Boolean = true) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val config by OverlayPreferences.cutoutConfigFlow.collectAsState()
    val hardwareCutout = remember(context, configuration) { CutoutDetector.detectHardwareCutout(context) }
    val cutout = CutoutDetector.applyManualCutoutConfig(hardwareCutout, config, density.density)
    val defaultDiameterDp = with(density) { (hardwareCutout.radiusPx * 2f).toDp() }.value
    val cutoutMode by OverlayPreferences.islandCutoutModeFlow.collectAsState()
    val attachSecondaryBubbles by OverlayPreferences.attachSecondaryBubblesFlow.collectAsState()
    val compactCornerRadius by OverlayPreferences.compactCornerRadiusFlow.collectAsState()
    val notchUpperCornerRadius by OverlayPreferences.notchUpperCornerRadiusFlow.collectAsState()
    val notchLowerCornerRadius by OverlayPreferences.notchLowerCornerRadiusFlow.collectAsState()
    val resolvedMode = if (cutoutMode == IslandCutoutMode.AUTO) cutout.detectedMode else cutoutMode
    val cameraGeometry = islandCameraGeometry(cutout.radiusPx, density.density)
    val displayWidthPx = LocalWindowInfo.current.containerSize.width
    val horizontalOffsetRange = with(density) {
        val attachedHalfWidth = cutout.boundingRect?.takeIf { resolvedMode.attachesToEdge }
            ?.width()?.toDp()?.value?.div(2f) ?: 0f
        manualCutoutHorizontalOffsetRange(
            centerX = hardwareCutout.centerX.toDp().value,
            displayWidth = if (displayWidthPx > 0) displayWidthPx.toDp().value else configuration.screenWidthDp.toFloat(),
            radius = maxOf(cameraGeometry.diameter / 2f, attachedHalfWidth),
        )
    }
    val hardwareDepth = cutout.boundingRect?.takeIf { resolvedMode.attachesToEdge }?.let { bounds ->
        if (cutout.edge == CutoutEdge.LEFT || cutout.edge == CutoutEdge.RIGHT) bounds.width() else bounds.height()
    } ?: 0
    val compactDepth = maxOf(cameraGeometry.thickness, hardwareDepth / density.density)
    val maxCompactRadius = (compactDepth / 2f).coerceAtMost(36f)
    val visibleCompactRadius = compactCornerRadius.coerceAtMost(maxCompactRadius)

    LarpCard {
        LarpConnectedButtons(
            options = IslandCutoutMode.entries.map { mode ->
                LarpButtonOption(
                    label = mode.label,
                    checked = cutoutMode == mode,
                    onCheckedChange = { OverlayPreferences.setIslandCutoutMode(context, mode) },
                )
            },
        )
        if (cutoutMode == IslandCutoutMode.AUTO) {
            Text("Detected ${resolvedMode.label.lowercase()} shape", style = MaterialTheme.typography.bodySmall)
        }
        if (resolvedMode.attachesToEdge) {
            LarpSwitchRow(
                title = "Attach secondary bubbles",
                checked = attachSecondaryBubbles,
                onCheckedChange = { OverlayPreferences.setAttachSecondaryBubbles(context, it) },
            )
        }
        if (resolvedMode.attachesToEdge) {
            val radiusRange = 0f..OverlayPreferences.MAX_COMPACT_CORNER_RADIUS
            CutoutSliderRow(
                label = "Upper corner radius",
                value = notchUpperCornerRadius,
                valueRange = radiusRange,
                unit = "dp",
                onValueChange = { OverlayPreferences.setNotchUpperCornerRadius(context, it) },
                onNudge = { OverlayPreferences.setNotchUpperCornerRadius(context, notchUpperCornerRadius + it) },
            )
            CutoutSliderRow(
                label = "Lower corner radius",
                value = notchLowerCornerRadius,
                valueRange = radiusRange,
                unit = "dp",
                onValueChange = { OverlayPreferences.setNotchLowerCornerRadius(context, it) },
                onNudge = { OverlayPreferences.setNotchLowerCornerRadius(context, notchLowerCornerRadius + it) },
            )
            Text("Applies to compact and expanded notches", style = MaterialTheme.typography.bodySmall)
        } else {
            CutoutSliderRow(
                label = "Compact corner radius",
                value = visibleCompactRadius,
                valueRange = 0f..maxCompactRadius,
                unit = "dp",
                onValueChange = { OverlayPreferences.setCompactCornerRadius(context, it) },
                onNudge = { OverlayPreferences.setCompactCornerRadius(context, (visibleCompactRadius + it).coerceIn(0f, maxCompactRadius)) },
            )
            if (includeExpandedCornerRadius) {
                ExpandedCornerRadiusControls(cutout)
            }
        }

        LarpDivider()
        LarpOptionGroupRow(
            title = "Content alignment",
            subtitle = "Place the compact island content on one side of the cutout",
            options = CompactContentAlignment.entries,
            selected = config.compactContentAlignment,
            label = { alignment ->
                when {
                    configuration.orientation != Configuration.ORIENTATION_LANDSCAPE -> alignment.label
                    alignment == CompactContentAlignment.LEFT -> "Above"
                    alignment == CompactContentAlignment.RIGHT -> "Below"
                    else -> alignment.label
                }
            },
            onSelected = { OverlayPreferences.setCutoutConfig(context, config.copy(compactContentAlignment = it)) },
        )

        LarpDivider()
        Text("Cutout alignment", style = MaterialTheme.typography.titleSmall)
        CutoutAlignmentControls(
            config = config,
            defaultDiameterDp = defaultDiameterDp,
            horizontalOffsetRange = horizontalOffsetRange,
        )
    }
}

@Composable
internal fun ExpandedCornerRadiusControls(cutout: CutoutInfo) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val preferredRadius by OverlayPreferences.islandCornerRadius.collectAsState()
    val radius = expandedIslandCornerRadius(
        preferredRadius = preferredRadius,
        displayRadius = cutout.displayCornerRadiusPx / density,
        squircle = rememberExpandedSquircleEnabled(),
        topInset = expandedTopEdgePanelTop(null, cutout.manualOffsetY),
    )
    val range = 0f..100f
    Column {
        CutoutSliderRow(
            label = "Expanded corner radius",
            value = radius,
            valueRange = range,
            unit = "dp",
            onValueChange = { OverlayPreferences.setIslandCornerRadius(context, it) },
            onNudge = { OverlayPreferences.setIslandCornerRadius(context, (radius + it).coerceIn(range)) },
        )
        TextButton(
            shapes = ButtonDefaults.shapes(),
            enabled = preferredRadius >= 0f,
            onClick = { OverlayPreferences.setIslandCornerRadius(context, OverlayPreferences.AUTO_ISLAND_CORNER_RADIUS) },
        ) {
            Text(if (preferredRadius < 0f) "Automatic radius" else "Reset to automatic")
        }
    }
}

@Composable
private fun CutoutAlignmentControls(
    config: OverlayPreferences.CutoutConfig,
    defaultDiameterDp: Float,
    horizontalOffsetRange: ClosedFloatingPointRange<Float>,
) {
    val context = LocalContext.current
    val activeProfileKey by OverlayPreferences.activeCutoutProfileKeyFlow.collectAsState()
    val savedProfiles by OverlayPreferences.cutoutProfilesFlow.collectAsState()
    val defaults = OverlayPreferences.CutoutConfig(compactContentAlignment = config.compactContentAlignment)
    val alignment = if (config.isManualEnabled) config else defaults
    val currentDiameter = alignment.customDiameterDp.takeIf { it > 0f } ?: defaultDiameterDp
    val diameterRange = 16f..40f
    val verticalOffsetRange = -40f..60f

    fun updateAlignment(newConfig: OverlayPreferences.CutoutConfig) {
        val hasAdjustment = newConfig.offsetX != 0f || newConfig.offsetY != 0f || newConfig.customDiameterDp > 0f
        OverlayPreferences.setCutoutConfig(context, newConfig.copy(isManualEnabled = hasAdjustment))
    }

    if (activeProfileKey.isNotBlank()) {
        val display = OverlayPreferences.formatDisplayProfileLabel(activeProfileKey)
        Text(
            text = if (savedProfiles.size > 1) "$display • ${savedProfiles.size} profiles saved" else display,
            style = MaterialTheme.typography.bodySmall,
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CutoutSliderRow(
            label = "Horizontal Offset",
            value = alignment.offsetX,
            valueRange = horizontalOffsetRange,
            unit = "dp",
            onValueChange = { updateAlignment(alignment.copy(offsetX = it)) },
            onNudge = { delta ->
                updateAlignment(alignment.copy(offsetX = (alignment.offsetX + delta).coerceIn(horizontalOffsetRange)))
            },
        )

        CutoutSliderRow(
            label = "Vertical Offset",
            value = alignment.offsetY,
            valueRange = verticalOffsetRange,
            unit = "dp",
            onValueChange = { updateAlignment(alignment.copy(offsetY = it)) },
            onNudge = { delta ->
                updateAlignment(alignment.copy(offsetY = (alignment.offsetY + delta).coerceIn(verticalOffsetRange)))
            },
        )

        fun setDiameter(value: Float) {
            val override = if (value == defaultDiameterDp) 0f else value
            updateAlignment(alignment.copy(customDiameterDp = override))
        }

        CutoutSliderRow(
            label = "Cutout Diameter",
            value = currentDiameter,
            valueRange = diameterRange,
            unit = "dp",
            onValueChange = ::setDiameter,
            onNudge = { delta -> setDiameter((currentDiameter + delta).coerceIn(diameterRange)) },
        )

        OutlinedButton(
            shapes = ButtonDefaults.shapes(),
            onClick = { OverlayPreferences.setCutoutConfig(context, defaults) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = LarpIcons.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text("Reset alignment")
        }
    }

    val isDebugMode by OverlayPreferences.isDebugModeFlow.collectAsState()
    LarpSwitchRow(
        title = "Show Cutout Outline",
        icon = LarpIcons.BugReport,
        checked = isDebugMode,
        onCheckedChange = { OverlayPreferences.setDebugModeEnabled(context, it) },
    )
}
