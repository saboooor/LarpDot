package ca.saboor.larpdot.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.DEFAULT_STATUS_BAR_ICON_ENABLED_IDS
import ca.saboor.larpdot.service.DEFAULT_STATUS_BAR_ICON_ORDER
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.StatusBarHideableIcon
import ca.saboor.larpdot.ui.screens.AppearanceScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatusBarIconPriorityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun hideRightIconsToggleAndPriorityReorderPersist() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val oldEnabled = OverlayPreferences.hideRightStatusBarIconsFlow.value
        val oldOrder = OverlayPreferences.hideRightStatusBarIconOrderFlow.value
        val oldAllowed = OverlayPreferences.hideRightStatusBarIconEnabledIdsFlow.value
        try {
            OverlayPreferences.setHideRightStatusBarIcons(context, false)
            OverlayPreferences.setHideRightStatusBarIconOrder(context, DEFAULT_STATUS_BAR_ICON_ORDER)
            OverlayPreferences.setHideRightStatusBarIconEnabledIds(context, DEFAULT_STATUS_BAR_ICON_ENABLED_IDS)

            compose.setContent {
                MaterialTheme { AppearanceScreen() }
            }

            val hideSwitch = compose.onNode(
                isToggleable() and hasParent(hasText("Hide right status bar icons")),
            )
            hideSwitch.performScrollTo().assertIsOff().performClick()
            hideSwitch.assertIsOn()

            compose.onNodeWithText("Icon hide priority").performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText("Vibrate & mute").assertIsDisplayed()
            compose.onNodeWithText("Alarm").assertIsDisplayed()

            // Move Alarm above Vibrate & mute.
            compose.onNodeWithContentDescription("Move Alarm up").performClick()
            compose.runOnIdle {
                assertTrue(OverlayPreferences.hideRightStatusBarIconsFlow.value)
                assertEquals(StatusBarHideableIcon.ALARM, OverlayPreferences.hideRightStatusBarIconOrderFlow.value[0])
                assertEquals(StatusBarHideableIcon.VOLUME, OverlayPreferences.hideRightStatusBarIconOrderFlow.value[1])
            }
        } finally {
            OverlayPreferences.setHideRightStatusBarIcons(context, oldEnabled)
            OverlayPreferences.setHideRightStatusBarIconOrder(context, oldOrder)
            OverlayPreferences.setHideRightStatusBarIconEnabledIds(context, oldAllowed)
        }
    }
}
