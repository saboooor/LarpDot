package ca.saboor.larpdot.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.IslandGlances
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.WorldClockInfo
import ca.saboor.larpdot.ui.overlay.WorldClockPanel
import ca.saboor.larpdot.ui.screens.LiveActivitiesScreen
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WorldClockTest {
    @get:Rule val compose = createComposeRule()

    @Test fun chooseCityPublishChangeAndDisable() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val original = OverlayPreferences.getNotificationActivitySettings(c)
        fun current() = NotificationActivityState.eligibleActivities.value.firstOrNull { it.key == IslandGlances.WORLD_CLOCK }
        try {
            OverlayPreferences.setNotificationActivitySettings(c,
                original.copy(enabled = true, worldClockEnabled = false, worldClockZone = ""))
            compose.setContent { MaterialTheme { LiveActivitiesScreen(CutoutInfo(180f, 24f, 12f, true)) } }
            fun select(title: String) {
                compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title))
                compose.onNodeWithText(title).performClick()
            }
            fun choose(city: String) {
                compose.onNode(hasSetTextAction()).performTextReplacement(city.lowercase())
                compose.waitUntil(5_000) { compose.onAllNodes(hasText(city)).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(city).performClick()
                compose.waitUntil(5_000) { current()?.title == city }
            }
            select("World clock")
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("World clock").assertIsOff()
            select("World clock")
            choose("New York")
            select("New York")
            choose("Tokyo")
            select("World clock")
            compose.waitUntil(5_000) { current() == null }
            assertEquals("Asia/Tokyo", OverlayPreferences.notificationActivitySettingsFlow.value.worldClockZone)
            select("World clock")
            compose.onNodeWithText("World clock").assertIsOn()
            compose.waitUntil(5_000) { current()?.title == "Tokyo" }
        } finally {
            OverlayPreferences.setNotificationActivitySettings(c, original)
        }
    }

    @Test fun stepThroughMidnightKeepTheOffsetOnATickAndReset() {
        val now = mutableStateOf(WorldClockInfo(ZonedDateTime.parse("2026-12-31T14:45Z"), ZoneId.of("Asia/Tokyo"), true))
        compose.setContent { MaterialTheme { WorldClockPanel(now.value, 0.dp, Modifier) } }
        compose.onNodeWithText("23:45").assertIsDisplayed()
        compose.onNodeWithContentDescription("One hour later").performClick()
        compose.onNodeWithText("00:45").assertIsDisplayed()
        compose.onNodeWithText("15:45").assertIsDisplayed()
        compose.runOnIdle { now.value = now.value.copy(local = now.value.local.plusMinutes(1)) }
        compose.onNodeWithText("00:46").assertIsDisplayed()
        compose.onNodeWithText("+1 h · Reset").performClick()
        compose.onNodeWithText("23:46").assertIsDisplayed()
        compose.onNodeWithContentDescription("One hour earlier").performClick()
        compose.onNodeWithText("22:46").assertIsDisplayed()
        compose.runOnIdle { now.value = now.value.copy(zone = ZoneId.of("Asia/Kolkata")) }
        compose.onNodeWithText("Now").assertIsDisplayed()
        compose.onNodeWithText("20:16").assertIsDisplayed()
    }
}
