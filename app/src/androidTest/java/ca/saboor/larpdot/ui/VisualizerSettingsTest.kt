package ca.saboor.larpdot.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.screens.VisualizerSettingsContent
import ca.saboor.larpdot.ui.theme.LarpDotTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class VisualizerSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun fallbackSwitchesAreIndependentAndOnlyPreviewShowsProviders() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preview = OverlayPreferences.isVisualizerPreviewFallbackEnabled(context)
        val bpm = OverlayPreferences.isVisualizerBpmFallbackEnabled(context)
        try {
            OverlayPreferences.setVisualizerPreviewFallbackEnabled(context, true)
            OverlayPreferences.setVisualizerBpmFallbackEnabled(context, true)
            compose.setContent {
                LarpDotTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        VisualizerSettingsContent(context)
                    }
                }
            }
            compose.onNodeWithText("Visualizer Mode").assertDoesNotExist()
            compose.onNodeWithText("Phone Audio").assertExists()
            compose.onNodeWithText("Device (Live)").assertDoesNotExist()
            compose.onNodeWithText("Deezer").assertExists()
            val switches = compose.onAllNodes(
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
            ).assertCountEquals(2)
            switches[0].assertIsOn().performScrollTo().performClick()
            compose.onNodeWithText("Deezer").assertDoesNotExist()
            switches[1].assertIsOn().performScrollTo().performClick()
            switches[0].assertIsOff().performScrollTo().performClick()
            switches[1].assertIsOff()
            compose.onNodeWithText("iTunes").assertExists()
            assertTrue(OverlayPreferences.isVisualizerPreviewFallbackEnabled(context))
            assertFalse(OverlayPreferences.isVisualizerBpmFallbackEnabled(context))
        } finally {
            OverlayPreferences.setVisualizerPreviewFallbackEnabled(context, preview)
            OverlayPreferences.setVisualizerBpmFallbackEnabled(context, bpm)
        }
    }
}
