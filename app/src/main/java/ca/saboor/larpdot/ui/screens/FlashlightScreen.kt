@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.FlashlightPreviewElement
import ca.saboor.larpdot.ui.components.IslandElementGrid
import ca.saboor.larpdot.ui.components.IslandElementTile
import ca.saboor.larpdot.ui.components.IslandPreview
import ca.saboor.larpdot.ui.components.IslandPreviewInspectorHeader
import ca.saboor.larpdot.ui.components.IslandPreviewType
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpOptionGroupRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.motionItem

private fun flashlightElementLabel(element: FlashlightPreviewElement): String = when (element) {
    FlashlightPreviewElement.MINIMIZED_PILL -> "Minimized Left Side"
    FlashlightPreviewElement.MINIMIZED_RADIAL -> "Minimized Right Side"
    FlashlightPreviewElement.EXPANDED_BACKGROUND -> "Expanded Background"
    FlashlightPreviewElement.EXPANDED_BEAM -> "Beam Settings"
    FlashlightPreviewElement.EXPANDED_BUTTON -> "Flashlight Button"
    FlashlightPreviewElement.MISC -> "Misc"
}

private fun flashlightElementIcon(element: FlashlightPreviewElement) = when (element) {
    FlashlightPreviewElement.MINIMIZED_PILL, FlashlightPreviewElement.EXPANDED_BUTTON -> LarpIcons.FlashlightOn
    FlashlightPreviewElement.MINIMIZED_RADIAL -> LarpIcons.DonutLarge
    FlashlightPreviewElement.EXPANDED_BACKGROUND -> LarpIcons.Palette
    FlashlightPreviewElement.EXPANDED_BEAM -> LarpIcons.WbSunny
    FlashlightPreviewElement.MISC -> LarpIcons.Tune
}

@Composable
fun FlashlightScreen(
    cutoutInfo: CutoutInfo,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var selectedPreviewElement by rememberSaveable { mutableStateOf<FlashlightPreviewElement?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) FlashlightController.refreshHardware()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        FlashlightController.init(context)
        FlashlightController.refreshHardware()
    }

    val scrollState = rememberLazyListState()
    ScrollToInspectorEffect(
        scrollState = scrollState,
        selectedKey = selectedPreviewElement,
        inspectorIndex = 0,
    )

    fun showElementGrid() {
        selectedPreviewElement = null
        scrollState.requestScrollToItem(0)
    }

    fun selectElement(element: FlashlightPreviewElement) {
        if (selectedPreviewElement == element && element != FlashlightPreviewElement.EXPANDED_BUTTON) {
            showElementGrid()
        } else {
            selectedPreviewElement = element
        }
    }

    IslandPreviewSettingsList(
        modifier = modifier,
        state = scrollState,
        allowHiddenElements = true,
        preview = { showHiddenElements ->
            IslandPreview(
                cutoutInfo = cutoutInfo,
                type = IslandPreviewType.FLASHLIGHT,
                selectedFlashlightElement = selectedPreviewElement,
                onFlashlightElementClick = ::selectElement,
                showHiddenElements = showHiddenElements,
            )
        },
    ) {
        val element = selectedPreviewElement
        if (element == null) {
            item(key = "preview_elements") {
                IslandElementGrid(FlashlightPreviewElement.entries.map { entry ->
                    IslandElementTile(flashlightElementLabel(entry), flashlightElementIcon(entry)) { selectElement(entry) }
                })
            }
        } else {
            motionItem(key = "flashlight_inspector_${element.name}") {
                FlashlightPreviewInspectorCard(
                    element = element,
                    onDismiss = ::showElementGrid,
                )
            }
        }
    }
}

@Composable
private fun FlashlightPreviewInspectorCard(
    element: FlashlightPreviewElement,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val leftSide by OverlayPreferences.minimizedFlashlightLeftSideFlow.collectAsState()
    val rightSide by OverlayPreferences.minimizedFlashlightRightSideFlow.collectAsState()
    fun sideIcon(side: OverlayPreferences.MinimizedFlashlightSideContent) = when (side) {
        OverlayPreferences.MinimizedFlashlightSideContent.ICON -> LarpIcons.FlashlightOn
        OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS -> LarpIcons.DonutLarge
        OverlayPreferences.MinimizedFlashlightSideContent.PERCENTAGE -> LarpIcons.BrightnessMedium
    }
    val icon = when (element) {
        FlashlightPreviewElement.MINIMIZED_PILL -> sideIcon(leftSide)
        FlashlightPreviewElement.MINIMIZED_RADIAL -> sideIcon(rightSide)
        else -> flashlightElementIcon(element)
    }

    LarpCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IslandPreviewInspectorHeader(flashlightElementLabel(element), icon, onDismiss)

            when (element) {
                FlashlightPreviewElement.MINIMIZED_PILL, FlashlightPreviewElement.MINIMIZED_RADIAL -> {
                    val isLeft = element == FlashlightPreviewElement.MINIMIZED_PILL
                    val selectedSide = if (isLeft) leftSide else rightSide
                    LarpConnectedButtons(
                        options = OverlayPreferences.MinimizedFlashlightSideContent.entries.map { option ->
                            LarpButtonOption(option.label, checked = selectedSide == option) {
                                if (isLeft) OverlayPreferences.setMinimizedFlashlightLeftSide(context, option)
                                else OverlayPreferences.setMinimizedFlashlightRightSide(context, option)
                            }
                        },
                    )
                }

                FlashlightPreviewElement.EXPANDED_BACKGROUND -> {
                    val backgroundColor by OverlayPreferences.flashlightExpandedBackgroundColorFlow.collectAsState()
                    ExpandedBackgroundColorSettings(
                        setting = backgroundColor,
                        onChange = { OverlayPreferences.setFlashlightExpandedBackgroundColor(context, it) },
                    )
                }

                FlashlightPreviewElement.EXPANDED_BEAM -> {
                    val beamStyle by OverlayPreferences.flashlightBeamStyleFlow.collectAsState()
                    val orientation by OverlayPreferences.flashlightOrientationFlow.collectAsState()
                    val showStepDots by OverlayPreferences.showFlashlightStepDotsFlow.collectAsState()
                    LarpOptionGroupRow(
                        title = "Beam Style",
                        options = OverlayPreferences.FlashlightBeamStyle.entries,
                        selected = beamStyle,
                        label = { it.label },
                        onSelected = { OverlayPreferences.setFlashlightBeamStyle(context, it) },
                    )
                    LarpDivider()
                    LarpOptionGroupRow(
                        title = "Orientation",
                        options = OverlayPreferences.FlashlightOrientation.entries,
                        selected = orientation,
                        label = { it.label },
                        onSelected = { OverlayPreferences.setFlashlightOrientation(context, it) },
                    )
                    LarpDivider()
                    LarpSwitchRow(
                        title = "Brightness Dots",
                        subtitle = "Show step dots along the brightness control",
                        checked = showStepDots,
                        onCheckedChange = { OverlayPreferences.setShowFlashlightStepDotsEnabled(context, it) },
                    )
                }

                FlashlightPreviewElement.EXPANDED_BUTTON -> {
                    val showExpandedOutline by OverlayPreferences.showExpandedFlashlightOutlineFlow.collectAsState()
                    LarpSwitchRow(
                        title = "Radial Progress",
                        checked = showExpandedOutline,
                        onCheckedChange = { OverlayPreferences.setShowExpandedFlashlightOutlineEnabled(context, it) },
                    )
                }

                FlashlightPreviewElement.MISC -> FlashlightBehaviourSettings()
            }
        }
    }
}

@Composable
internal fun FlashlightBehaviourSettings() {
    val context = LocalContext.current
    val alwaysShowSecondaryInfo by OverlayPreferences.flashlightAlwaysShowSecondaryInfoFlow.collectAsState()
    val collapseRightWing by OverlayPreferences.flashlightCollapseRightWingFlow.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SecondaryBubbleBehaviorSwitches(
            alwaysShowSecondaryInfo = alwaysShowSecondaryInfo,
            collapseRightWing = collapseRightWing,
            secondaryInfoSubtitle = "Keep brightness info visible when Flashlight is in a secondary dot",
            onAlwaysShowSecondaryInfoChange = { OverlayPreferences.setFlashlightAlwaysShowSecondaryInfoEnabled(context, it) },
            onCollapseRightWingChange = { OverlayPreferences.setFlashlightCollapseRightWingEnabled(context, it) },
            showDividerBetween = true,
            titleCase = true,
        )
        LarpDivider()
        FlashlightHardwareSection()
    }
}

@Composable
private fun FlashlightHardwareSection() {
    val context = LocalContext.current
    val isBoostSupported by FlashlightController.isBoostSupported.collectAsState()
    val boostEnabled by OverlayPreferences.flashlightBoostFlow.collectAsState()
    val flashlightError by FlashlightController.lastError.collectAsState()
    var hasCameraPermission by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var pendingCameraAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted || context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val action = pendingCameraAction
        pendingCameraAction = null
        if (granted) {
            FlashlightController.refreshHardware()
            action?.invoke()
        }
    }

    fun runWithCameraPermission(requirePermission: Boolean = true, action: () -> Unit) {
        if (requirePermission && context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingCameraAction = action
            cameraPermission.launch(Manifest.permission.CAMERA)
        } else {
            action()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (flashlightError != null) {
            Text(
                text = flashlightError!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Column {
            SectionHeader(title = "Brightness Boost")
            LarpCard {
                LarpSwitchRow(
                    title = "Camera Boost",
                    subtitle = when {
                        isBoostSupported -> "Allows brightness above 100% using the camera. No photos or video are saved."
                        !hasCameraPermission -> "Grant camera permission to check boost support on this device."
                        else -> "Not supported on this device."
                    },
                    checked = boostEnabled && isBoostSupported,
                    enabled = isBoostSupported,
                    onCheckedChange = { enabled ->
                        runWithCameraPermission(requirePermission = enabled) {
                            FlashlightController.setBoostEnabled(enabled)
                        }
                    },
                )
                if (!isBoostSupported) {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = {
                            runWithCameraPermission { FlashlightController.refreshHardware() }
                        },
                    ) {
                        Icon(LarpIcons.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Check camera support")
                    }
                }
            }
        }
    }
}
