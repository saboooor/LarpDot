package ca.saboor.larpdot.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import ca.saboor.larpdot.ui.overlay.islandCameraGeometry
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlin.math.roundToInt

internal const val LARP_CONFIGURATION_TITLE = "Larp configuration"

@Composable
internal fun LarpConfigurationCard() {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    LaunchedEffect(configuration.screenWidthDp, configuration.screenHeightDp, configuration.orientation) {
        OverlayPreferences.syncCutoutProfileForDisplay(context)
    }
    val config by OverlayPreferences.cutoutConfigFlow.collectAsState()
    val hardwareCutout = remember(context, configuration) { CutoutDetector.detectHardwareCutout(context) }
    val cutout = CutoutDetector.applyManualCutoutConfig(hardwareCutout, config, density.density)
    val defaultDiameterDp = with(density) { (hardwareCutout.radiusPx * 2f).toDp() }.value.roundToInt()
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
        LarpConfigurationPreview(cutout)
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
private fun CutoutAlignmentControls(
    config: OverlayPreferences.CutoutConfig,
    defaultDiameterDp: Int,
    horizontalOffsetRange: ClosedFloatingPointRange<Float>,
) {
    val context = LocalContext.current
    val activeProfileKey by OverlayPreferences.activeCutoutProfileKeyFlow.collectAsState()
    val savedProfiles by OverlayPreferences.cutoutProfilesFlow.collectAsState()
    val onConfigChange: (OverlayPreferences.CutoutConfig) -> Unit = { newConfig ->
        OverlayPreferences.setCutoutConfig(context, newConfig)
    }

    LarpSwitchRow(
        title = "Manual Alignment",
        subtitle = activeProfileKey.takeIf { it.isNotBlank() }?.let { key ->
            val base = "Display: ${OverlayPreferences.formatDisplayProfileLabel(key)}"
            if (savedProfiles.size > 1) "$base • ${savedProfiles.size} profiles saved" else base
        },
        icon = LarpIcons.Tune,
        checked = config.isManualEnabled,
        onCheckedChange = { onConfigChange(config.copy(isManualEnabled = it)) },
    )

    LarpDivider()

    val isDebugMode by OverlayPreferences.isDebugModeFlow.collectAsState()
    LarpSwitchRow(
        title = "Show Cutout Outline",
        icon = LarpIcons.BugReport,
        checked = isDebugMode,
        onCheckedChange = { OverlayPreferences.setDebugModeEnabled(context, it) },
    )

    AnimatedVisibility(
        visible = config.isManualEnabled,
        enter = LarpMotion.reveal,
        exit = LarpMotion.conceal,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CutoutSliderRow(
                label = "Horizontal Offset",
                value = config.offsetX,
                valueRange = horizontalOffsetRange,
                unit = "dp",
                onValueChange = { onConfigChange(config.copy(offsetX = it)) },
                onNudge = { delta ->
                    val newX = (config.offsetX + delta).coerceIn(horizontalOffsetRange)
                    onConfigChange(config.copy(offsetX = newX))
                },
            )

            CutoutSliderRow(
                label = "Vertical Offset",
                value = config.offsetY,
                valueRange = -40f..60f,
                unit = "dp",
                onValueChange = { onConfigChange(config.copy(offsetY = it)) },
                onNudge = { delta ->
                    val newY = (config.offsetY + delta).coerceIn(-40f, 60f)
                    onConfigChange(config.copy(offsetY = newY))
                },
            )

            val currentDiameter = if (config.customDiameterDp > 0f) config.customDiameterDp else defaultDiameterDp.toFloat()
            CutoutSliderRow(
                label = "Cutout Diameter",
                value = currentDiameter,
                valueRange = 16f..40f,
                unit = "dp",
                onValueChange = { onConfigChange(config.copy(customDiameterDp = it)) },
                onNudge = { delta ->
                    val newDiameter = (currentDiameter + delta).coerceIn(16f, 40f)
                    onConfigChange(config.copy(customDiameterDp = newDiameter))
                },
            )

            OutlinedButton(
                onClick = {
                    onConfigChange(
                        config.copy(
                            offsetX = 0f,
                            offsetY = 0f,
                            customDiameterDp = defaultDiameterDp.toFloat(),
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = LarpIcons.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Reset to Default")
            }
        }
    }
}
