@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.service.CustomColorMode
import ca.saboor.larpdot.service.CustomIslandColor
import ca.saboor.larpdot.service.DotAccessibilityService
import ca.saboor.larpdot.service.IslandBackdropLuminanceTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.BackdropBlurMode
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.ui.components.ExpandedIslandPreviewSurface
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpColorPickerButton
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpConfigurationPreview
import ca.saboor.larpdot.ui.components.LarpOptionGroupRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.PreviewCameraCutout
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.components.previewCardShape
import ca.saboor.larpdot.ui.components.rememberConfigurationPreviewTrack
import ca.saboor.larpdot.ui.components.rememberIslandPreviewChromeState
import ca.saboor.larpdot.ui.overlay.CameraCover
import ca.saboor.larpdot.ui.overlay.hasFullBackdropBlur
import ca.saboor.larpdot.ui.overlay.islandCutoutMode
import ca.saboor.larpdot.ui.overlay.rememberBackdropBlurAvailable
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.rememberDefaultExpandedIslandBackgroundColor
import ca.saboor.larpdot.ui.theme.rememberIslandMaterialYouBackgroundColor

private enum class AppearanceTab(val label: String) {
    MINIMIZED("Minimized"),
    EXPANDED("Expanded"),
}

@Composable
fun AppearanceScreen(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val cutoutConfig by OverlayPreferences.cutoutConfigFlow.collectAsState()
    val hardwareCutout = remember(context, configuration) { CutoutDetector.detectHardwareCutout(context) }
    val cutout = CutoutDetector.applyManualCutoutConfig(hardwareCutout, cutoutConfig, LocalDensity.current.density)
    val floatingIsland = islandCutoutMode(cutout) == IslandCutoutMode.ISLAND
    LaunchedEffect(configuration.screenWidthDp, configuration.screenHeightDp, configuration.orientation) {
        OverlayPreferences.syncCutoutProfileForDisplay(context)
    }

    var selectedTab by rememberSaveable { mutableStateOf(AppearanceTab.MINIMIZED) }
    var iconPriorityOpen by rememberSaveable { mutableStateOf(false) }
    val tabState = rememberSaveableStateHolder()
    val slideTravel = with(LocalDensity.current) { 20.dp.roundToPx() }

    AnimatedContent(
        targetState = iconPriorityOpen,
        modifier = modifier.fillMaxSize().clipToBounds(),
        transitionSpec = { LarpMotion.horizontalSlideTransition(if (targetState) 1 else -1, slideTravel) },
        label = "appearance_page",
    ) { showIconPriority ->
        if (showIconPriority) {
            StatusBarIconPriorityScreen(
                active = iconPriorityOpen,
                onBack = { iconPriorityOpen = false },
            )
        } else {
            Column(Modifier.fillMaxSize()) {
                SecondaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                    AppearanceTab.entries.forEach { tab ->
                        Tab(
                            selected = tab == selectedTab,
                            onClick = { selectedTab = tab },
                            text = { Text(tab.label) },
                        )
                    }
                }

                tabState.SaveableStateProvider(selectedTab.name) {
                    IslandPreviewSettingsList(
                        modifier = Modifier.weight(1f),
                        preview = {
                            when (selectedTab) {
                                AppearanceTab.MINIMIZED -> LarpConfigurationPreview(cutout)
                                AppearanceTab.EXPANDED -> ExpandedAppearancePreview(cutout)
                            }
                        },
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (selectedTab) {
                            AppearanceTab.MINIMIZED -> {
                                item(key = "minimized_island") {
                                    SectionHeader(title = "Minimized Island")
                                    MinimizedIslandAppearanceCard(
                                        floatingIsland = floatingIsland,
                                        onOpenStatusBarIconPriority = { iconPriorityOpen = true },
                                    )
                                }
                                item(key = "larp_configuration") {
                                    SectionHeader(title = LARP_CONFIGURATION_TITLE)
                                    LarpConfigurationCard(includeExpandedCornerRadius = false)
                                }
                            }
                            AppearanceTab.EXPANDED -> {
                                item(key = "expanded_island") {
                                    SectionHeader(title = "Expanded Island")
                                    ExpandedBackgroundAppearanceCard(cutout, floatingIsland)
                                    CameraCoverAppearanceCard()
                                }
                            }
                        }
                        if (selectedTab == AppearanceTab.MINIMIZED) {
                            item(key = "motion") {
                                SectionHeader(title = "Motion")
                                IslandIdleMotionCard()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedBackgroundAppearanceCard(cutout: CutoutInfo, floatingIsland: Boolean) {
    val context = LocalContext.current
    val squircleEnabled by OverlayPreferences.islandSquircleEnabled.collectAsState()
    val backgroundColorRgb by OverlayPreferences.islandBackgroundColorRgb.collectAsState()
    val backgroundColorMaterialYou by OverlayPreferences.islandBackgroundColorMaterialYou.collectAsState()
    val backgroundOpacity by OverlayPreferences.expandedBackgroundOpacity.collectAsState()
    val requestedBlur by OverlayPreferences.backdropBlurMode.collectAsState()
    val blurMode = if (requestedBlur == BackdropBlurMode.FULL && !hasFullBackdropBlur) BackdropBlurMode.LITE else requestedBlur
    val blurAvailable = rememberBackdropBlurAvailable()
    val roundedCornersRequired = requestedBlur.requiresRoundedCorners

    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (floatingIsland) {
                ExpandedCornerRadiusControls(cutout)
                LarpSwitchRow(
                    title = "Squircle corners",
                    checked = squircleEnabled && !roundedCornersRequired,
                    enabled = !roundedCornersRequired,
                    onCheckedChange = { OverlayPreferences.setIslandSquircleEnabled(context, it) },
                )
                AnimatedVisibility(roundedCornersRequired, enter = LarpMotion.reveal, exit = LarpMotion.conceal) {
                    Text(
                        "Turn off backdrop blur to use squircle corners.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                        shapes = IconButtonDefaults.shapes(),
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
            BackdropBlurOptions(blurMode, blurAvailable, backgroundOpacity)
        }
    }
}

@Composable
private fun BackdropBlurOptions(selected: BackdropBlurMode, available: Boolean, backgroundOpacity: Float) {
    val context = LocalContext.current
    val radius by OverlayPreferences.backdropBlurRadius.collectAsState()

    if (hasFullBackdropBlur) {
        LarpOptionGroupRow(
            title = "Backdrop blur",
            titleStyle = MaterialTheme.typography.titleSmall,
            options = BackdropBlurMode.entries,
            selected = selected,
            label = { it.label },
            onSelected = { OverlayPreferences.setBackdropBlurMode(context, it) },
        )
    } else {
        LarpSwitchRow(
            title = "Lite backdrop blur",
            checked = selected == BackdropBlurMode.LITE,
            onCheckedChange = { enabled ->
                OverlayPreferences.setBackdropBlurMode(context, if (enabled) BackdropBlurMode.LITE else BackdropBlurMode.OFF)
            },
        )
    }
    AnimatedVisibility(
        visible = selected != BackdropBlurMode.OFF,
        enter = LarpMotion.reveal,
        exit = LarpMotion.conceal,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CutoutSliderRow(
                label = "Blur amount",
                value = radius,
                valueRange = 5f..120f,
                unit = "dp",
                onValueChange = { OverlayPreferences.setBackdropBlurRadius(context, it) },
                onNudge = { OverlayPreferences.setBackdropBlurRadius(context, radius + it * 5f) },
            )
            val batterySaver by SystemEventManager.isBatterySaverActive.collectAsState()
            val note = when {
                batterySaver -> "Battery Saver keeps the island opaque while backdrop blur is on."
                !available -> "Islands stay opaque while Android backdrop blur is unavailable."
                backgroundOpacity >= 0.99f -> "Lower background opacity to see the blur."
                else -> null
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun MinimizedIslandAppearanceCard(
    floatingIsland: Boolean,
    onOpenStatusBarIconPriority: () -> Unit,
) {
    val context = LocalContext.current
    val dodgeStatusBarIcons by OverlayPreferences.dodgeStatusBarIconsFlow.collectAsState()
    val smallerBubblesMode by OverlayPreferences.smallerBubblesModeFlow.collectAsState()
    val islandSpacingDp by OverlayPreferences.islandSpacingDpFlow.collectAsState()
    LarpCard {
        if (floatingIsland) {
            IslandOutlineAppearanceSettings()
            LarpDivider()
        }
        LarpSwitchRow(
            title = "Dodge status bar icons",
            modifier = Modifier.semantics(mergeDescendants = true) {},
            subtitle = "Adjust islands and bubbles to avoid icons. Announcements can still cover them.",
            checked = dodgeStatusBarIcons,
            onCheckedChange = { OverlayPreferences.setDodgeStatusBarIcons(context, it) },
        )
        LarpDivider()
        HideRightStatusBarIconsSettings(
            showAccess = true,
            onOpenPriority = onOpenStatusBarIconPriority,
        )
        LarpDivider()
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
private fun IslandOutlineAppearanceSettings() {
    val context = LocalContext.current
    val tintIslandOutline by OverlayPreferences.tintIslandOutlineFlow.collectAsState()
    val islandOutlineMode by OverlayPreferences.islandOutlineModeFlow.collectAsState()
    val isAccessibilityConnected by DotAccessibilityService.isServiceConnected.collectAsState()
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

@Composable
private fun ExpandedAppearancePreview(cutout: CutoutInfo) {
    val cameraCoverStyle by OverlayPreferences.cameraCoverStyleFlow.collectAsState()
    val gradientEnd by OverlayPreferences.cameraCoverGradientEndFlow.collectAsState()
    val softness by OverlayPreferences.cameraCoverSoftnessFlow.collectAsState()
    val chrome = rememberIslandPreviewChromeState(cutout, outlineAccent = MaterialTheme.colorScheme.primary)
    val density = LocalDensity.current
    val cutoutMode = chrome.cutoutMode
    val diameter = chrome.cutoutDiameterDp
    val cameraCenterY = if (cutoutMode.attachesToEdge) diameter / 2f else maxOf(18.dp, diameter / 2f)
    val previewBackdrop = MaterialTheme.colorScheme.surfaceContainerHigh
    val backgroundColor = rememberDefaultExpandedIslandBackgroundColor().copy(alpha = chrome.backgroundOpacity)
    val surfaceColor = backgroundColor.compositeOver(previewBackdrop)
    val contentColor = if (surfaceColor.luminance() > 0.18f) Color.Black else Color.White

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().height(128.dp)
            .semantics { contentDescription = "Expanded island preview" }
            .clipToBounds().background(previewBackdrop)
            .padding(
                start = 12.dp,
                end = 12.dp,
                top = if (cutoutMode.attachesToEdge) 0.dp else 8.dp,
                bottom = 10.dp,
            ),
    ) {
        val centerX = maxWidth / 2f
        val radius = chrome.expandedCornerRadiusDp(cutout, density, maxWidth, maxHeight)
        val shape = previewCardShape(radius, chrome.squircleEnabled, cutoutMode)
        ExpandedIslandPreviewSurface(
            modifier = Modifier.fillMaxSize(),
            shape = shape,
            color = backgroundColor,
            attachedToEdge = cutoutMode.attachesToEdge,
        ) {
            Box(Modifier.fillMaxSize().clip(shape)) {
                CameraCover(
                    style = cameraCoverStyle,
                    centerX = centerX,
                    centerY = cameraCenterY,
                    diameter = diameter,
                    gradientEnd = gradientEnd,
                    softness = softness,
                    modifier = Modifier.fillMaxSize(),
                )
                AppearancePreviewTrack(
                    contentColor = contentColor,
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                )
                PreviewCameraCutout(
                    diameter = diameter,
                    mode = cutoutMode,
                    span = chrome.cutoutSpan,
                    modifier = Modifier.align(Alignment.TopCenter)
                        .offset(y = cameraCenterY - diameter / 2f),
                )
            }
        }
    }
}

@Composable
private fun AppearancePreviewTrack(contentColor: Color, modifier: Modifier = Modifier) {
    val track = rememberConfigurationPreviewTrack()
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val artworkModifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp))
        val artwork = track.albumArt
        if (artwork != null) {
            Image(
                bitmap = remember(artwork) { artwork.asImageBitmap() },
                contentDescription = null,
                modifier = artworkModifier,
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(artworkModifier.background(contentColor.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(LarpIcons.MusicNote, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title.ifBlank { "Now playing" },
                color = contentColor,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.artist.isNotBlank()) {
                Text(
                    text = track.artist,
                    color = contentColor.copy(alpha = 0.76f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = if (track.isPlaying) LarpIcons.Pause else LarpIcons.PlayArrow,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun CameraCoverAppearanceCard() {
    val context = LocalContext.current
    val cameraCoverStyle by OverlayPreferences.cameraCoverStyleFlow.collectAsState()
    val gradientEnd by OverlayPreferences.cameraCoverGradientEndFlow.collectAsState()
    val softness by OverlayPreferences.cameraCoverSoftnessFlow.collectAsState()

    LarpCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Camera Cover", style = MaterialTheme.typography.titleSmall)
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
private fun IslandIdleMotionCard() {
    val context = LocalContext.current
    val settings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    LarpCard {
        LarpSwitchRow(
            title = "Still when idle",
            checked = settings.stillWhenIdle,
            subtitle = "Pause compact island motion after five seconds. Touch the island to wake it.",
            onCheckedChange = { enabled ->
                val current = OverlayPreferences.notificationActivitySettingsFlow.value
                OverlayPreferences.setNotificationActivitySettings(context, current.copy(stillWhenIdle = enabled))
            },
        )
    }
}
