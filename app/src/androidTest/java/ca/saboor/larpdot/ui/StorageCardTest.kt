package ca.saboor.larpdot.ui

import android.text.format.Formatter
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.IslandGlances
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.LiveActivitiesPreview
import ca.saboor.larpdot.ui.components.LiveActivityPreviewSample
import ca.saboor.larpdot.ui.screens.LiveActivitiesScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class StorageCardTest {
    @get:Rule val compose = createComposeRule()
    private val c = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun storagePreviewSeparatesAvailableAndUsedSpace() {
        compose.setContent {
            MaterialTheme { LiveActivitiesPreview(CutoutInfo(180f, 24f, 12f, true), LiveActivityPreviewSample.STORAGE) }
        }
        fun gb(amount: Long) = Formatter.formatShortFileSize(c, amount * 1_000_000_000L)
        compose.onNodeWithText(gb(6)).assertIsDisplayed()
        compose.onNodeWithText("${gb(6)} free").assertIsDisplayed()
        compose.onNodeWithText("${gb(122)} of ${gb(128)} used").assertIsDisplayed()
        compose.onNodeWithText("Storage settings").assertIsDisplayed()
    }

    @Test fun alwaysReadsTheDataVolumeAndOffWithdrawsTheCard() {
        val original = OverlayPreferences.getNotificationActivitySettings(c)
        fun current() = NotificationActivityState.eligibleActivities.value.firstOrNull { it.key == IslandGlances.STORAGE }
        try {
            OverlayPreferences.setNotificationActivitySettings(c, original.copy(enabled = true, storageThresholdPercent = 0))
            compose.setContent { MaterialTheme { LiveActivitiesScreen(CutoutInfo(180f, 24f, 12f, true)) } }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Free storage"))
            compose.onNodeWithText("Always").performClick()
            compose.waitUntil(5_000) { current() != null }
            val card = checkNotNull(current())
            val volume = android.os.Environment.getDataDirectory()
            val expected = 1f - volume.usableSpace.toFloat() / volume.totalSpace
            assertEquals(expected, checkNotNull(card.storageUsedFraction), .02f)
            assertTrue(card.text.orEmpty().contains(Formatter.formatShortFileSize(c, volume.totalSpace)))
            compose.onNodeWithText("Off").performClick()
            compose.waitUntil(5_000) { current() == null }
            assertEquals(0, OverlayPreferences.notificationActivitySettingsFlow.value.storageThresholdPercent)
        } finally {
            OverlayPreferences.setNotificationActivitySettings(c, original)
        }
    }
}
