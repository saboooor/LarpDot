package ca.saboor.larpdot.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.service.CustomColorMode
import ca.saboor.larpdot.service.CustomIslandColor
import ca.saboor.larpdot.service.DotAccessibilityService
import ca.saboor.larpdot.service.IslandBackdropLuminanceTracker
import ca.saboor.larpdot.service.IslandBackupConfig
import ca.saboor.larpdot.service.IslandConfigurationBackup
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpColorPickerButton
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.PreviewCameraCutout
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.components.rememberIslandPreviewChromeState
import ca.saboor.larpdot.ui.overlay.CameraCover
import ca.saboor.larpdot.ui.overlay.attachedIslandShape
import ca.saboor.larpdot.ui.overlay.drawAttachedIsland
import ca.saboor.larpdot.ui.overlay.expandedIslandCornerRadius
import ca.saboor.larpdot.ui.overlay.islandCameraGeometry
import ca.saboor.larpdot.ui.overlay.rememberBackdropBlurAvailable
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.rememberIslandMaterialYouBackgroundColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AppearanceScreen(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val cutout = remember(context, configuration) { CutoutDetector.detect(context) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "compact_island") {
            SectionHeader(title = "Compact Island")
            CompactIslandAppearanceCard(cutout = cutout)
        }

        item(key = "expanded_background") {
            SectionHeader(title = "Expanded Background")
            ExpandedBackgroundAppearanceCard(cutout = cutout)
        }

        item(key = "bubbles") {
            SectionHeader(title = "Bubbles")
            BubblesAppearanceCard()
        }

        item(key = "camera_cover") {
            SectionHeader(title = "Camera Cover")
            CameraCoverAppearanceCard(cutout = cutout)
        }

        item(key = "animation_speed") {
            SectionHeader(title = "Animation Speed")
            AnimationSpeedAppearanceCard()
        }

        item(key = "backup") {
            SectionHeader(title = "Backup")
            BackupAppearanceCard()
        }
    }
}

@Composable
private fun CompactIslandAppearanceCard(cutout: CutoutInfo) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val cutoutMode by OverlayPreferences.islandCutoutModeFlow.collectAsState()
    val attachSecondaryBubbles by OverlayPreferences.attachSecondaryBubblesFlow.collectAsState()
    val compactCornerRadius by OverlayPreferences.compactCornerRadiusFlow.collectAsState()

    val resolvedMode = if (cutoutMode == IslandCutoutMode.AUTO) cutout.detectedMode else cutoutMode
    val hardwareDepth = cutout.boundingRect?.takeIf { resolvedMode.attachesToEdge }?.let { bounds ->
        if (cutout.edge == CutoutEdge.LEFT || cutout.edge == CutoutEdge.RIGHT) bounds.width() else bounds.height()
    } ?: 0
    val compactDepth = maxOf(islandCameraGeometry(cutout.radiusPx, density.density).thickness, hardwareDepth / density.density)
    val maxCompactRadius = if (resolvedMode == IslandCutoutMode.TEARDROP) {
        compactDepth.coerceAtMost(OverlayPreferences.MAX_COMPACT_CORNER_RADIUS)
    } else (compactDepth / 2f).coerceAtMost(36f)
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
            maxButtonsPerRow = 2,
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
        val previewDepth = compactDepth.coerceAtMost(56f).dp
        val previewWidth = if (resolvedMode == IslandCutoutMode.TEARDROP) maxOf(68.dp, previewDepth * 2) else 116.dp
        val previewGap = 12.dp
        Box(
            Modifier.fillMaxWidth().height(previewDepth + previewGap)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).clipToBounds(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val previewColor = Color.Black
            val previewShell = if (resolvedMode.attachesToEdge) {
                val shape = remember(density, previewGap, visibleCompactRadius, resolvedMode) {
                    with(density) {
                        attachedIslandShape(
                            edge = CutoutEdge.TOP,
                            extensionPx = previewGap.toPx(),
                            radiusPx = visibleCompactRadius.dp.toPx(),
                            teardrop = resolvedMode == IslandCutoutMode.TEARDROP,
                            shoulderLimitPx = (previewGap / 2f).toPx(),
                        )
                    }
                }
                Modifier.drawAttachedIsland(shape, previewColor)
            } else Modifier.background(previewColor, RoundedCornerShape(visibleCompactRadius.dp))
            Box(Modifier.width(previewWidth).height(previewDepth).then(previewShell))
            if (resolvedMode.attachesToEdge) {
                val bubbleSize = (previewDepth * 0.65f).coerceAtMost(28.dp)
                val insetY = (previewDepth - bubbleSize) / 2f
                val sideOffset = (previewWidth + bubbleSize) / 2f + previewGap
                val bubbleShell = if (attachSecondaryBubbles) {
                    val shape = remember(density, previewGap, insetY, bubbleSize, resolvedMode) {
                        with(density) {
                            attachedIslandShape(
                                edge = CutoutEdge.TOP,
                                extensionPx = (previewGap + insetY).toPx(),
                                radiusPx = (bubbleSize / 2f).toPx(),
                                teardrop = resolvedMode == IslandCutoutMode.TEARDROP,
                                shoulderLimitPx = (previewGap / 2f - 1.dp).toPx(),
                            )
                        }
                    }
                    Modifier.drawAttachedIsland(shape, previewColor)
                } else Modifier.background(previewColor, CircleShape)
                Box(Modifier.absoluteOffset(x = -sideOffset, y = -insetY).size(bubbleSize).then(bubbleShell))
                Box(Modifier.absoluteOffset(x = sideOffset, y = -insetY).size(bubbleSize).then(bubbleShell))
            }
        }
        CutoutSliderRow(
            label = "Compact corner radius",
            value = visibleCompactRadius,
            valueRange = 0f..maxCompactRadius,
            unit = "dp",
            onValueChange = { OverlayPreferences.setCompactCornerRadius(context, it) },
            onNudge = { OverlayPreferences.setCompactCornerRadius(context, (visibleCompactRadius + it).coerceIn(0f, maxCompactRadius)) },
        )
    }
}

@Composable
private fun ExpandedBackgroundAppearanceCard(cutout: CutoutInfo) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val cutoutMode by OverlayPreferences.islandCutoutModeFlow.collectAsState()
    val resolvedMode = if (cutoutMode == IslandCutoutMode.AUTO) cutout.detectedMode else cutoutMode
    val tintIslandOutline by OverlayPreferences.tintIslandOutlineFlow.collectAsState()
    val islandOutlineMode by OverlayPreferences.islandOutlineModeFlow.collectAsState()
    val isAccessibilityConnected by DotAccessibilityService.isServiceConnected.collectAsState()
    val cornerRadius by OverlayPreferences.islandCornerRadius.collectAsState()
    val squircleEnabled by OverlayPreferences.islandSquircleEnabled.collectAsState()
    val backgroundColorRgb by OverlayPreferences.islandBackgroundColorRgb.collectAsState()
    val backgroundColorMaterialYou by OverlayPreferences.islandBackgroundColorMaterialYou.collectAsState()
    val backgroundOpacity by OverlayPreferences.expandedBackgroundOpacity.collectAsState()
    val savedBlurSetting by OverlayPreferences.backdropBlurEnabled.collectAsState()
    val blurRadius by OverlayPreferences.backdropBlurRadius.collectAsState()
    val blurAvailable = rememberBackdropBlurAvailable()
    val blurEnabled = blurAvailable && savedBlurSetting

    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LarpSwitchRow(
                title = "Automatic expanded corner radius",
                checked = cornerRadius < 0f,
                onCheckedChange = { automatic ->
                    val autoRadius = OverlayPreferences.AUTO_ISLAND_CORNER_RADIUS
                    val manualRadius = expandedIslandCornerRadius(autoRadius, cutout.displayCornerRadiusPx / density.density)
                    OverlayPreferences.setIslandCornerRadius(context, if (automatic) autoRadius else manualRadius)
                },
            )
            if (cornerRadius >= 0f) {
                CutoutSliderRow(
                    label = "Expanded corner radius",
                    value = cornerRadius,
                    valueRange = 0f..100f,
                    unit = "dp",
                    onValueChange = { OverlayPreferences.setIslandCornerRadius(context, it) },
                    onNudge = { OverlayPreferences.setIslandCornerRadius(context, (cornerRadius + it).coerceIn(0f, 100f)) },
                )
            }
            if (resolvedMode == IslandCutoutMode.ISLAND) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Island outline",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    LarpConnectedButtons(
                        options = OverlayPreferences.IslandOutlineMode.entries.map { mode ->
                            LarpButtonOption(
                                checked = islandOutlineMode == mode,
                                label = mode.label,
                                onCheckedChange = { OverlayPreferences.setIslandOutlineMode(context, mode) },
                            )
                        },
                    )
                    LarpSwitchRow(
                        title = "Tint outline with island color",
                        checked = tintIslandOutline,
                        enabled = islandOutlineMode != OverlayPreferences.IslandOutlineMode.OFF,
                        onCheckedChange = { OverlayPreferences.setTintIslandOutlineEnabled(context, it) },
                    )
                    AnimatedVisibility(
                        visible = islandOutlineMode == OverlayPreferences.IslandOutlineMode.DYNAMIC,
                        enter = LarpMotion.reveal,
                        exit = LarpMotion.conceal,
                    ) {
                        val note = when {
                            !IslandBackdropLuminanceTracker.isSupported() ->
                                "Dynamic outline requires Android 11 or higher."
                            !isAccessibilityConnected ->
                                "Enable the Accessibility Service to adjust the outline to the background."
                            else ->
                                "The outline is strongest on black and fades as the background gets lighter."
                        }
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            LarpSwitchRow(
                title = "Squircle corners",
                checked = squircleEnabled && !blurEnabled,
                enabled = !blurEnabled,
                onCheckedChange = { OverlayPreferences.setIslandSquircleEnabled(context, it) },
            )
            AnimatedVisibility(blurEnabled, enter = LarpMotion.reveal, exit = LarpMotion.conceal) {
                Text(
                    "Turn off backdrop blur to use squircle corners.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LarpColorPickerButton(
                    label = "Expanded background color",
                    selection = CustomIslandColor(
                        mode = if (backgroundColorMaterialYou) CustomColorMode.MATERIAL_YOU else CustomColorMode.CUSTOM,
                        rgb = backgroundColorRgb,
                    ),
                    materialYouColor = rememberIslandMaterialYouBackgroundColor(),
                    onSelectionChange = { choice ->
                        val useMaterialYou = choice.mode == CustomColorMode.MATERIAL_YOU
                        OverlayPreferences.setIslandBackgroundColorMaterialYou(context, useMaterialYou)
                        if (!useMaterialYou) {
                            OverlayPreferences.setIslandBackgroundColorRgb(context, choice.rgb)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                if (backgroundColorMaterialYou || backgroundColorRgb != 0x000000) {
                    IconButton(
                        onClick = {
                            OverlayPreferences.setIslandBackgroundColorMaterialYou(context, false)
                            OverlayPreferences.setIslandBackgroundColorRgb(context, 0x000000)
                        },
                    ) {
                        Icon(
                            imageVector = LarpIcons.RestartAlt,
                            contentDescription = "Reset background color to black",
                        )
                    }
                }
            }
            CutoutSliderRow(
                label = "Expanded background opacity",
                value = backgroundOpacity * 100f,
                valueRange = 0f..100f,
                unit = "%",
                onValueChange = { OverlayPreferences.setExpandedBackgroundOpacity(context, it / 100f) },
                onNudge = { OverlayPreferences.setExpandedBackgroundOpacity(context, backgroundOpacity + it / 100f) },
            )
            if (blurAvailable) {
                LarpSwitchRow(
                    title = "Backdrop blur",
                    checked = blurEnabled,
                    onCheckedChange = { OverlayPreferences.setBackdropBlurEnabled(context, it) },
                )
                AnimatedVisibility(
                    visible = blurEnabled,
                    enter = LarpMotion.reveal,
                    exit = LarpMotion.conceal,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CutoutSliderRow(
                            label = "Blur amount",
                            value = blurRadius,
                            valueRange = 5f..120f,
                            unit = "dp",
                            onValueChange = { OverlayPreferences.setBackdropBlurRadius(context, it) },
                            onNudge = { OverlayPreferences.setBackdropBlurRadius(context, blurRadius + it * 5f) },
                        )
                        if (backgroundOpacity >= 0.99f) {
                            Text(
                                "Lower background opacity to see the blur.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BubblesAppearanceCard() {
    val context = LocalContext.current
    val smallerBubblesMode by OverlayPreferences.smallerBubblesModeFlow.collectAsState()
    val islandSpacingDp by OverlayPreferences.islandSpacingDpFlow.collectAsState()
    LarpCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Smaller secondary bubbles",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            LarpConnectedButtons(
                options = OverlayPreferences.SmallerBubblesMode.entries.map { mode ->
                    LarpButtonOption(
                        checked = smallerBubblesMode == mode,
                        label = mode.label,
                        onCheckedChange = { OverlayPreferences.setSmallerBubblesMode(context, mode) },
                    )
                },
            )
        }

        LarpDivider()

        CutoutSliderRow(
            label = "Space between islands",
            value = islandSpacingDp,
            valueRange = 0f..24f,
            unit = "dp",
            onValueChange = { OverlayPreferences.setIslandSpacingDp(context, it) },
            onNudge = { OverlayPreferences.setIslandSpacingDp(context, islandSpacingDp + it) },
        )
    }
}

@Composable
private fun CameraCoverAppearanceCard(cutout: CutoutInfo) {
    val context = LocalContext.current
    val cameraCoverStyle by OverlayPreferences.cameraCoverStyleFlow.collectAsState()
    val gradientEnd by OverlayPreferences.cameraCoverGradientEndFlow.collectAsState()
    val softness by OverlayPreferences.cameraCoverSoftnessFlow.collectAsState()
    val chrome = rememberIslandPreviewChromeState(cutout)
    val previewShape = RoundedCornerShape(24.dp)
    val cutoutDiameterDp = chrome.cutoutDiameterDp
    val cutoutSpan = chrome.cutoutSpan
    val cutoutMode = chrome.cutoutMode
    val punchHoleCenterYDp = if (cutoutMode.attachesToEdge) cutoutDiameterDp / 2f else 18.dp
    val backdropBrush = remember {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF4A2574),
                Color(0xFF28559A),
                Color(0xFF1D7874),
            ),
        )
    }

    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
                    .clip(previewShape)
                    .background(backdropBrush)
                    .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), previewShape),
            ) {
                val centerX = maxWidth / 2f
                // Subtle placeholder expanded island content so the cover's fade into content is obvious.
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.22f)),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.58f)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.45f)),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.38f)
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.28f)),
                        )
                    }
                }

                CameraCover(
                    style = cameraCoverStyle,
                    centerX = centerX,
                    centerY = punchHoleCenterYDp,
                    diameter = cutoutDiameterDp,
                    gradientEnd = gradientEnd,
                    softness = softness,
                    modifier = Modifier.fillMaxSize(),
                )

                PreviewCameraCutout(
                    diameter = cutoutDiameterDp,
                    mode = cutoutMode,
                    span = cutoutSpan,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = if (cutoutMode.attachesToEdge) 0.dp else punchHoleCenterYDp - cutoutDiameterDp / 2f),
                )
            }

            LarpConnectedButtons(
                options = OverlayPreferences.CameraCoverStyle.entries.map { style ->
                    LarpButtonOption(
                        checked = cameraCoverStyle == style,
                        label = style.label,
                        onCheckedChange = { OverlayPreferences.setCameraCoverStyle(context, style) },
                    )
                },
                maxButtonsPerRow = 3,
            )

            AnimatedVisibility(
                visible = cameraCoverStyle != OverlayPreferences.CameraCoverStyle.NONE,
                enter = LarpMotion.reveal,
                exit = LarpMotion.conceal,
            ) {
                CutoutSliderRow(
                    label = "Edge softness",
                    value = softness * 100f,
                    valueRange = 0f..100f,
                    unit = "%",
                    onValueChange = { OverlayPreferences.setCameraCoverSoftness(context, it / 100f) },
                    onNudge = { OverlayPreferences.setCameraCoverSoftness(context, ((softness * 100f) + it).coerceIn(0f, 100f) / 100f) },
                )
            }

            AnimatedVisibility(
                visible = cameraCoverStyle == OverlayPreferences.CameraCoverStyle.GRADIENT,
                enter = LarpMotion.reveal,
                exit = LarpMotion.conceal,
            ) {
                CutoutSliderRow(
                    label = "Gradient end",
                    value = gradientEnd * 100f,
                    valueRange = 25f..100f,
                    unit = "%",
                    onValueChange = { OverlayPreferences.setCameraCoverGradientEnd(context, it / 100f) },
                    onNudge = { OverlayPreferences.setCameraCoverGradientEnd(context, ((gradientEnd * 100f) + it).coerceIn(25f, 100f) / 100f) },
                )
            }

            Text(
                text = cameraCoverStyle.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AnimationSpeedAppearanceCard() {
    val context = LocalContext.current
    val animationSpeed by OverlayPreferences.animationSpeedFlow.collectAsState()
    LarpCard {
        LarpConnectedButtons(
            options = OverlayPreferences.AnimationSpeed.entries.map { option ->
                LarpButtonOption(
                    checked = animationSpeed == option,
                    label = option.label,
                    onCheckedChange = { OverlayPreferences.setAnimationSpeed(context, option) },
                )
            },
        )
    }
}

@Composable
private fun BackupAppearanceCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showResetDialog by remember { mutableStateOf(false) }
    var includeCustomIslands by remember { mutableStateOf(true) }
    var includeBlacklist by remember { mutableStateOf(true) }
    var includeCutout by remember { mutableStateOf(true) }

    fun formatRestoreMessage(summary: ca.saboor.larpdot.service.BackupRestoreSummary): String {
        val extras = buildList {
            if (summary.restoredCustomIslands > 0) add("${summary.restoredCustomIslands} custom islands")
            if (summary.restoredBlacklistedApps > 0) add("${summary.restoredBlacklistedApps} blacklisted apps")
            if (summary.restoredMutedChannels > 0) add("${summary.restoredMutedChannels} muted channels")
            if (summary.restoredCutoutProfiles > 1) add("${summary.restoredCutoutProfiles} display profiles")
        }
        return if (extras.isEmpty()) "Backup imported" else "Backup imported (${extras.joinToString(", ")})"
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = IslandConfigurationBackup.exportFromPreferences(
                        context = context,
                        includeCustomIslands = includeCustomIslands,
                        includeBlacklist = includeBlacklist,
                        includeCutout = includeCutout,
                    )
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    true
                }.getOrDefault(false)
            }
            Toast.makeText(
                context,
                if (ok) "Backup exported" else "Failed to export backup",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val config = withContext(Dispatchers.IO) {
                runCatching {
                    val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: return@runCatching null
                    IslandConfigurationBackup.fromJson(json)
                }.getOrNull()
            }
            val message = if (config != null) {
                val summary = IslandConfigurationBackup.applyToPreferences(
                    context = context,
                    config = config,
                    includeCutout = includeCutout,
                    includeCustomIslands = includeCustomIslands,
                    includeBlacklist = includeBlacklist,
                )
                formatRestoreMessage(summary)
            } else {
                "Invalid backup file"
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LarpSwitchRow(
                title = "Include custom islands",
                subtitle = "Backs up portable custom islands (device widgets excluded)",
                checked = includeCustomIslands,
                onCheckedChange = { includeCustomIslands = it },
            )
            LarpSwitchRow(
                title = "Include blacklist & muted channels",
                subtitle = "Includes hidden apps and muted notification channels",
                checked = includeBlacklist,
                onCheckedChange = { includeBlacklist = it },
            )
            LarpSwitchRow(
                title = "Include display cutout profiles",
                subtitle = "Includes saved manual cutout offsets per screen size",
                checked = includeCutout,
                onCheckedChange = { includeCutout = it },
            )
            LarpDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ca.saboor.larpdot.ui.components.LarpIconOutlinedButton(
                    icon = LarpIcons.Upload,
                    label = "Export",
                    onClick = { exportBackupLauncher.launch("larpdot-backup.json") },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
                ca.saboor.larpdot.ui.components.LarpIconOutlinedButton(
                    icon = LarpIcons.Download,
                    label = "Import",
                    onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ca.saboor.larpdot.ui.components.LarpIconOutlinedButton(
                    icon = LarpIcons.ContentCopy,
                    label = "Copy",
                    onClick = {
                        val json = IslandConfigurationBackup.exportFromPreferences(
                            context = context,
                            includeCustomIslands = includeCustomIslands,
                            includeBlacklist = includeBlacklist,
                            includeCutout = includeCutout,
                        )
                        copyTextToClipboard(context, "LarpDot Backup", json)
                        Toast.makeText(context, "Backup copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
                ca.saboor.larpdot.ui.components.LarpIconOutlinedButton(
                    icon = LarpIcons.Download,
                    label = "Paste",
                    onClick = {
                        val pasted = readTextFromClipboard(context)
                        val config = IslandConfigurationBackup.fromJson(pasted)
                        if (config != null) {
                            val summary = IslandConfigurationBackup.applyToPreferences(
                                context = context,
                                config = config,
                                includeCutout = includeCutout,
                                includeCustomIslands = includeCustomIslands,
                                includeBlacklist = includeBlacklist,
                            )
                            Toast.makeText(context, formatRestoreMessage(summary), Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Invalid backup data", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    iconSize = 16.dp,
                )
            }
            ca.saboor.larpdot.ui.components.LarpIconOutlinedButton(
                icon = LarpIcons.RestartAlt,
                label = "Reset to Defaults",
                onClick = { showResetDialog = true },
                modifier = Modifier.fillMaxWidth(),
                iconSize = 16.dp,
            )
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            icon = { Icon(LarpIcons.RestartAlt, contentDescription = null) },
            title = { Text("Reset settings?") },
            text = {
                Text(
                    "This restores default appearance, music, flashlight, and priority settings. Your camera cutout calibration and custom islands will be kept.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        IslandConfigurationBackup.applyToPreferences(
                            context = context,
                            config = IslandBackupConfig(),
                            includeCutout = false,
                            includeCustomIslands = false,
                            includeBlacklist = false,
                        )
                        showResetDialog = false
                        Toast.makeText(context, "Reset to defaults", Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
