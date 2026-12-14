package ca.saboor.larpdot.ui

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.SystemClock
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandSources
import ca.saboor.larpdot.service.CustomNotification
import ca.saboor.larpdot.service.IslandConfigurationBackup
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.ExpandedIslandPreview
import ca.saboor.larpdot.ui.components.MusicPreviewElement
import ca.saboor.larpdot.ui.components.RollingCounterText
import ca.saboor.larpdot.ui.overlay.ExpandedActivityPanel
import ca.saboor.larpdot.ui.overlay.ExpandedNotificationActivityContent
import ca.saboor.larpdot.ui.overlay.MusicLyricLine
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.overlay.ExpandedPlaybackControlsRow
import ca.saboor.larpdot.ui.overlay.rememberCustomIslandImageBitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverlayComponentsInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun lyricLineTransitionsFinishAndRespectReducedMotion() {
        var line by mutableStateOf("One")
        var reduceMotion by mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalIslandReducedMotion provides reduceMotion) {
                MusicLyricLine(line)
            }
        }
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle { line = "Two" }
        composeRule.mainClock.advanceTimeBy(48)
        composeRule.onNodeWithText("One").assertExists()
        composeRule.onNodeWithText("Two").assertExists()
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onNodeWithText("One").assertDoesNotExist()
        composeRule.onNodeWithText("Two").assertIsDisplayed()
        composeRule.runOnIdle {
            reduceMotion = true
            line = "Three"
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("Two").assertDoesNotExist()
        composeRule.onNodeWithText("Three").assertIsDisplayed()
    }

    @Test
    fun lyricsPreviewMovesIndependentlyAndOpensItsOwnEditor() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val visibility = OverlayPreferences.expandedElementVisibilityFlow.value
        val original = OverlayPreferences.getExpandedLyricsPosition(context)
        var tapped: MusicPreviewElement? = null
        val line = composeRule.onNodeWithText("Synced lyrics appear here")
        try {
            OverlayPreferences.setExpandedElementVisibility(context, visibility.copy(trackInfo = false, syncedLyrics = true))
            composeRule.setContent {
                val metrics = context.resources.displayMetrics
                MaterialTheme {
                    ExpandedIslandPreview(
                        cutoutInfo = CutoutInfo(metrics.widthPixels / 2f, 18f * metrics.density, 8f * metrics.density, true),
                        onElementClick = { tapped = it },
                    )
                }
            }
            fun bounds(position: OverlayPreferences.ExpandedLyricsPosition): androidx.compose.ui.geometry.Rect {
                composeRule.runOnIdle { OverlayPreferences.setExpandedLyricsPosition(context, position) }
                return line.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            }
            val left = bounds(OverlayPreferences.ExpandedLyricsPosition.TOP_LEFT)
            val right = bounds(OverlayPreferences.ExpandedLyricsPosition.TOP_RIGHT)
            assertTrue(left.right <= right.left)
            val info = bounds(OverlayPreferences.ExpandedLyricsPosition.BESIDE_ARTIST)
            val actions = bounds(OverlayPreferences.ExpandedLyricsPosition.BESIDE_APP_ACTIONS)
            val detached = bounds(OverlayPreferences.ExpandedLyricsPosition.BELOW_PLAYER)
            assertTrue(info.top < actions.top)
            assertTrue(actions.top < detached.top)
            line.performClick()
            composeRule.runOnIdle { assertEquals(MusicPreviewElement.LYRICS, tapped) }
        } finally {
            OverlayPreferences.setExpandedLyricsPosition(context, original)
            OverlayPreferences.setExpandedElementVisibility(context, visibility)
        }
    }

    @Test
    fun notificationRepostsKeepTheRenderedIconUntilItsPixelsChange() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packageName = "com.example.iconfixture"

        for (promoted in listOf(false, true)) {
            fun notice(progress: Int, changed: Boolean = false): StatusBarNotification {
                val notification = Notification.Builder(context, "icon-fixture")
                    .setContentTitle("Download $progress")
                    .setOngoing(true)
                    .setProgress(100, progress, false)
                    .setSmallIcon(fixtureIcon(changed))
                    .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", promoted) })
                    .build()
                return StatusBarNotification(
                    packageName, packageName, 42, null, 10000, 0, 0, notification,
                    UserHandle.getUserHandleForUid(10000), progress.toLong(),
                )
            }

            val first = notice(10)
            val key = first.key
            fun icon() = requireNotNull(
                NotificationActivityState.eligibleActivities.value.single { it.key == key }.notificationIcon,
            )
            try {
                NotificationActivityState.update(context, first, allowAnnouncement = false)
                val originalIcon = icon()
                NotificationActivityState.update(context, notice(20), allowAnnouncement = false)
                assertSame(originalIcon, icon())
                val activity = NotificationActivityState.eligibleActivities.value.single { it.key == key }
                assertEquals("Download 20", activity.title)
                assertEquals(
                    if (promoted) NotificationActivityKind.LIVE_UPDATE else NotificationActivityKind.PROGRESS,
                    activity.kind,
                )

                NotificationActivityState.update(context, notice(30, changed = true), allowAnnouncement = false)
                assertNotSame(originalIcon, icon())
            } finally {
                NotificationActivityState.remove(key)
            }
        }
    }

    @Test
    fun customNotificationIconStaysVisibleOnRepost() {
        var notification by mutableStateOf(
            CustomNotification(
                key = "fixture",
                packageName = "com.example.iconfixture",
                channelId = "test",
                title = "Download",
                text = "",
                postedAt = 1,
                actions = emptyList(),
                smallIcon = fixtureIcon(),
            ),
        )
        val rendered = mutableListOf<Bitmap?>()
        composeRule.setContent {
            val bitmap = rememberCustomIslandImageBitmap(
                source = CustomIslandImage.NOTIFICATION_ICON,
                sources = CustomIslandSources(
                    media = MediaTrackInfo(), activity = null, notification = notification,
                    activityNotification = null, appPackage = notification.packageName,
                ),
            )
            SideEffect { rendered.add(bitmap) }
        }
        composeRule.waitUntil(5_000) { composeRule.runOnUiThread { rendered.lastOrNull() != null } }
        val original = composeRule.runOnIdle {
            requireNotNull(rendered.last()).also {
                rendered.clear()
                notification = notification.copy(title = "Halfway", postedAt = 2, smallIcon = fixtureIcon())
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertTrue(rendered.isNotEmpty())
            assertTrue(rendered.all { it === original })
            rendered.clear()
            notification = notification.copy(title = "Done", postedAt = 3, smallIcon = fixtureIcon(changed = true))
        }
        composeRule.waitUntil(5_000) {
            composeRule.runOnUiThread { rendered.lastOrNull()?.let { it !== original } ?: false }
        }
        composeRule.runOnIdle { assertTrue(rendered.none { it == null }) }
    }

    private fun fixtureIcon(changed: Boolean = false): Icon = Icon.createWithBitmap(
        Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.WHITE)
            if (changed) setPixel(0, 0, android.graphics.Color.TRANSPARENT)
        },
    )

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
                var panel by remember { mutableStateOf(ExpandedActivityPanel.NONE) }
                ExpandedNotificationActivityContent(
                    activity = activity,
                    cardWidth = 320.dp,
                    panel = panel,
                    onOpenMuteOptions = { panel = ExpandedActivityPanel.MUTE },
                )
            }
        }

        composeRule.onNodeWithText("Recording screen").assertIsDisplayed()
        composeRule.onNodeWithText("RECORDING").assertIsDisplayed()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
            .performSemanticsAction(SemanticsActions.OnLongClick)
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
