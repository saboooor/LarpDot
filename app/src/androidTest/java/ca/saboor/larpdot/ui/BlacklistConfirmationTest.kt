package ca.saboor.larpdot.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.LocalSubPageTopBarOwner
import ca.saboor.larpdot.ui.components.SubPageTopBarOwner
import ca.saboor.larpdot.ui.components.SubPageTopBarState
import ca.saboor.larpdot.ui.screens.AppBlacklistScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BlacklistConfirmationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun clearAllIncludesFilteredAppsAndWaitsForConfirmation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val initial = OverlayPreferences.getBlacklistedPackages(context)
        val enabled = OverlayPreferences.isAppBlacklistEnabled(context)
        val apps = setOf("example.visible", "example.hidden")
        val bar = mutableStateOf<SubPageTopBarState?>(null)
        val owner = SubPageTopBarOwner { _, state -> bar.value = state }
        try {
            OverlayPreferences.setAppBlacklistEnabled(context, true)
            OverlayPreferences.setBlacklistedPackages(context, apps)
            compose.setContent {
                MaterialTheme {
                    Column {
                        bar.value?.actions?.let { Row(content = it) }
                        CompositionLocalProvider(LocalSubPageTopBarOwner provides owner) {
                            AppBlacklistScreen(onBack = {})
                        }
                    }
                }
            }
            compose.onNode(hasSetTextAction()).performTextInput("example.visible")
            compose.onNodeWithText("Clear All").performClick()
            compose.runOnIdle { assertEquals(apps, OverlayPreferences.getBlacklistedPackages(context)) }
            compose.onNodeWithText("2 apps", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.runOnIdle { assertEquals(apps, OverlayPreferences.getBlacklistedPackages(context)) }

            compose.onNodeWithText("Clear All").performClick()
            compose.onNodeWithText("Clear list").performClick()
            compose.onNodeWithText("Clear All").assertDoesNotExist()
            compose.runOnIdle {
                assertTrue(OverlayPreferences.getBlacklistedPackages(context).isEmpty())
                assertTrue(OverlayPreferences.isAppBlacklistEnabled(context))
            }
        } finally {
            OverlayPreferences.setBlacklistedPackages(context, initial)
            OverlayPreferences.setAppBlacklistEnabled(context, enabled)
        }
    }
}
