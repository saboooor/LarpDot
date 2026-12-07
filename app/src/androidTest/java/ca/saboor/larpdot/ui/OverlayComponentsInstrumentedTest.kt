package ca.saboor.larpdot.ui

import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.IslandConfigurationBackup
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.RollingCounterText
import ca.saboor.larpdot.ui.overlay.ExpandedNotificationActivityContent
import ca.saboor.larpdot.ui.overlay.ExpandedPlaybackControlsRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverlayComponentsInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun screenRecordingExpandedCardDisplaysLiveBadgeAndMuteOptions() {
        val activity = NotificationActivityInfo(
            key = "rec_test_1",
            packageName = "com.android.systemui",
            appName = "System UI",
            title = "Recording screen",
            text = "Tap to stop",
            kind = NotificationActivityKind.SCREEN_RECORDING,
            progress = null,
            progressMax = null,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = SystemClock.elapsedRealtime() - 12_000L,
            chronometerCountsDown = false,
            postedAtMillis = System.currentTimeMillis(),
            contentIntent = null,
            actions = emptyList(),
            channelId = "screen_record",
        )

        composeRule.setContent {
            MaterialTheme {
                ExpandedNotificationActivityContent(
                    activity = activity,
                    cardWidth = 320.dp,
                )
            }
        }

        composeRule.onNodeWithText("Recording screen").assertIsDisplayed()
        composeRule.onNodeWithText("RECORDING").assertIsDisplayed()
        composeRule.onNodeWithText("Mute").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Snooze 1h").assertIsDisplayed()
        composeRule.onNodeWithText("Mute channel").assertIsDisplayed()
    }

    @Test
    fun fullBackupAndCutoutProfilesPersistAcrossAndroidSharedPreferences() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originalProfile = OverlayPreferences.CutoutConfig(
            isManualEnabled = true,
            offsetX = 3f,
            offsetY = -2f,
            customDiameterDp = 28f,
        )
        OverlayPreferences.setCutoutConfig(context, originalProfile)
        OverlayPreferences.setBlacklistedPackages(context, setOf("com.example.alpha"))
        OverlayPreferences.setMutedNotificationChannels(context, setOf("com.example.alpha|promo"))
        OverlayPreferences.setAutomationIntentsEnabled(context, true)

        val exportedJson = IslandConfigurationBackup.exportFromPreferences(
            context = context,
            includeCustomIslands = true,
            includeBlacklist = true,
            includeCutout = true,
        )
        val parsed = IslandConfigurationBackup.fromJson(exportedJson)
        assertNotNull(parsed)

        // Mutate preferences before restoring to prove single-transaction restore works end-to-end.
        OverlayPreferences.resetActiveCutoutProfile(context)
        OverlayPreferences.setBlacklistedPackages(context, emptySet())
        OverlayPreferences.setMutedNotificationChannels(context, emptySet())
        OverlayPreferences.setAutomationIntentsEnabled(context, false)

        val summary = IslandConfigurationBackup.applyToPreferences(
            context = context,
            config = parsed!!,
            includeCutout = true,
            includeCustomIslands = true,
            includeBlacklist = true,
        )

        assertTrue(summary.restoredCutoutProfiles >= 1)
        assertEquals(1, summary.restoredBlacklistedApps)
        assertEquals(1, summary.restoredMutedChannels)
        assertEquals(originalProfile, OverlayPreferences.getCutoutConfig(context))
        assertEquals(setOf("com.example.alpha"), OverlayPreferences.getBlacklistedPackages(context))
        assertEquals(setOf("com.example.alpha|promo"), OverlayPreferences.getMutedNotificationChannels(context))
        assertTrue(OverlayPreferences.isAutomationIntentsEnabled(context))
    }

    @Test
    fun rollingCounterTextTransitionsAcrossDigitCountChangesCleanly() {
        var timerText by mutableStateOf("9:59")
        composeRule.setContent {
            MaterialTheme {
                RollingCounterText(text = timerText)
            }
        }
        composeRule.waitForIdle()
        timerText = "10:00"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1").assertIsDisplayed()
        composeRule.onNodeWithText(":").assertIsDisplayed()
    }

    @Test
    fun expandedPlaybackControlsMorphBetweenPlayAndPauseWithoutBlockingClicks() {
        var isPlaying by mutableStateOf(false)
        var nextClicks = 0
        composeRule.setContent {
            MaterialTheme {
                ExpandedPlaybackControlsRow(
                    isPlaying = isPlaying,
                    accentColor = Color.White,
                    style = OverlayPreferences.PlaybackControlsStyle(),
                    skipWidth = 44.dp,
                    skipHeight = 40.dp,
                    skipIconSize = 24.dp,
                    playWidth = 52.dp,
                    playHeight = 46.dp,
                    playIconSize = 28.dp,
                    defaultSpacing = 12.dp,
                    bpmPulseScale = { 1f },
                    onPrevious = {},
                    onPlayPause = { isPlaying = !isPlaying },
                    onNext = { nextClicks++ },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Play").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(isPlaying)
        composeRule.onNodeWithContentDescription("Pause").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Next track").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, nextClicks)
    }
}
