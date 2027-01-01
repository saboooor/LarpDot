@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.LARPDOT_CATALOG_BASE_URL
import ca.saboor.larpdot.ui.components.PredictiveContent
import ca.saboor.larpdot.ui.components.SetupPermissions
import ca.saboor.larpdot.ui.components.rememberBackProgress
import ca.saboor.larpdot.ui.overlay.drawCameraCutoutOutline
import ca.saboor.larpdot.ui.overlay.islandCutoutMode
import ca.saboor.larpdot.ui.theme.LarpIcons

private enum class SetupStep(val title: String, val description: String) {
    PERMISSIONS("Permissions", "LarpDot needs certain permissions to work as intended"),
    SHIZUKU("Shizuku", "Grant access once. LarpDot uses Shizuku whenever it’s running and a supported feature needs it."),
    CONFIGURATION(
        LARP_CONFIGURATION_TITLE,
        "Usually this doesnt need to be changed but some devices dont tell us what the proper cutout type or position is, so if the island doesn't match your cutout, use the controls below",
    ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SetupScreen(cutoutInfo: CutoutInfo, onClose: () -> Unit, onStartTour: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(SetupStep.PERMISSIONS) }
    val pages = rememberSaveableStateHolder()
    val permissionsStep = step == SetupStep.PERMISSIONS
    val uriHandler = LocalUriHandler.current
    val onBack: () -> Unit = {
        if (permissionsStep) onClose() else step = SetupStep.PERMISSIONS
    }
    val dismiss = rememberBackProgress(step, enabled = permissionsStep, onBack = onClose)

    Box(Modifier.fillMaxSize().graphicsLayer {
        val fraction = dismiss.value
        translationY = size.height * .1f * fraction
        scaleX = 1f - .08f * fraction
        scaleY = scaleX
        alpha = 1f - .4f * fraction
    }) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = { Text(step.title) },
                    navigationIcon = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) {
                            Icon(
                                imageVector = if (permissionsStep) LarpIcons.Close else LarpIcons.ArrowBack,
                                contentDescription = if (permissionsStep) "Close setup" else "Back",
                            )
                        }
                    },
                )
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (permissionsStep) {
                            TextButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = { uriHandler.openUri("$LARPDOT_CATALOG_BASE_URL/privacy/") },
                            ) {
                                Text("Privacy policy")
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            onClick = {
                                when (step) {
                                    SetupStep.PERMISSIONS -> step = SetupStep.CONFIGURATION
                                    SetupStep.SHIZUKU -> onBack()
                                    SetupStep.CONFIGURATION -> onStartTour()
                                }
                            },
                        ) {
                            Text(when (step) {
                                SetupStep.PERMISSIONS -> "Next"
                                SetupStep.SHIZUKU -> "Done"
                                SetupStep.CONFIGURATION -> "Take a tour"
                            })
                        }
                    }
                }
            },
        ) { innerPadding ->
            PredictiveContent(
                page = step,
                backPage = SetupStep.PERMISSIONS,
                onBack = onBack,
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) { page ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    pages.SaveableStateProvider(page.name) {
                        IslandPreviewSettingsList(
                            modifier = Modifier.widthIn(max = 640.dp),
                            preview = if (page == SetupStep.CONFIGURATION) ({ LarpConfigurationSettingsPreview() }) else null,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        ) {
                            item {
                                Text(
                                    text = page.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            when (page) {
                                SetupStep.PERMISSIONS -> item { SetupPermissions { step = SetupStep.SHIZUKU } }
                                SetupStep.SHIZUKU -> item { ShizukuSettings() }
                                SetupStep.CONFIGURATION -> item { LarpConfigurationCard() }
                            }
                        }
                    }
                }
            }
        }
        if (step == SetupStep.CONFIGURATION) {
            val mode = islandCutoutMode(cutoutInfo)
            val color = MaterialTheme.colorScheme.primary
            Canvas(Modifier.matchParentSize()) { drawCameraCutoutOutline(cutoutInfo, mode, color) }
        }
    }
}
