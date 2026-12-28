package ca.saboor.larpdot.ui

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onChildAt
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.AnnouncementReading
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandNotifications
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomNotificationCondition
import ca.saboor.larpdot.service.CustomNotificationRule
import ca.saboor.larpdot.service.IslandAnnouncementState
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.AnnouncementMarquee
import ca.saboor.larpdot.ui.components.LocalAnnouncementMarquee
import ca.saboor.larpdot.ui.components.LocalIslandTextWidthAnimating
import ca.saboor.larpdot.ui.overlay.AnnouncementRevealText
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.IslandCandidate
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.IslandStack
import ca.saboor.larpdot.ui.overlay.IslandType
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AnnouncementTransitionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun announcementKeepsTheIconStillAndRetracesTheCapture() = checkTransition(constrained = false)

    @Test fun constrainedAnnouncementScalesTheCaptureWithTheWing() = checkTransition(constrained = true)

    @Test fun secondaryAnnouncementShowsTheCountdownOnlyOnce() = checkTransition(constrained = false, secondary = true)

    @Test fun closingAScrollingAnnouncementDoesNotFlashTheStartOfTheMessage() {
        val text = "Go in 10 minutes to catch the next train from Central Station"
        val reader = AnnouncementMarquee(AnnouncementReading(), setOf(text))
        var closing by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(
                LocalAnnouncementMarquee provides reader.takeUnless { closing },
                LocalIslandTextWidthAnimating provides closing,
            ) {
                AnnouncementRevealText(
                    text = text, color = Color.White, style = MaterialTheme.typography.labelMedium,
                    highlightRange = 6..11, reveal = if (closing) 0.85f else 1f,
                    isExiting = closing, targetWidth = if (closing) null else 100.dp,
                    modifier = Modifier.width(if (closing) 90.dp else 100.dp),
                    initialDelayMillis = 0, velocity = 80.dp,
                )
            }
        }
        fun scrollX() = compose.onNodeWithText(text, useUnmergedTree = true).onChildAt(0)
            .fetchSemanticsNode().layoutInfo.coordinates.positionInRoot().x
        compose.mainClock.advanceTimeBy(800)
        val scrolled = scrollX()
        assertTrue(scrolled < 0f)
        compose.runOnIdle { closing = true }
        compose.mainClock.advanceTimeBy(64)
        assertTrue(scrollX() <= scrolled)
    }

    private fun checkTransition(constrained: Boolean, secondary: Boolean = false) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val metrics = context.resources.displayMetrics
        val d = metrics.density
        val camera = CutoutInfo(metrics.widthPixels / 2f, 24f * d, 14f * d, true)
        val island = CustomIsland(
            id = "transit",
            left = CustomIslandSlot(icon = CustomIslandIcon.NAVIGATION, width = 24, height = 24),
            right = CustomIslandSlot(text = "{eta}", width = 60, height = 24),
            visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.NOTIFICATION,
            notificationRule = CustomNotificationRule(
                packageName = context.packageName, matchChannel = false,
                conditions = listOf(CustomNotificationCondition(pattern = "/Go in (?<eta>1[02] min)utes/")),
            ),
        )
        val stack = IslandStack(buildList {
            if (secondary) add(IslandCandidate("light", 2, IslandSlot(IslandType.FLASHLIGHT)))
            add(IslandCandidate(island.id, 1, IslandSlot(IslandType.CUSTOM, customIslandId = island.id)))
        })
        val notification = Notification.Builder(context, "transit").setContentTitle("Go in 10 minutes").build()
        val notice = StatusBarNotification(context.packageName, context.packageName, 1, null,
            Process.myUid(), Process.myPid(), 0, notification, Process.myUserHandle(), 1L)
        val oldWidth = OverlayPreferences.minimizedMaxWidthPercent.value
        lateinit var pill: Rect
        compose.mainClock.autoAdvance = false
        try {
            // Reserve roughly 113 dp on the right for the constrained case, including insets.
            val room = metrics.widthPixels / (2f * d) - 14f
            val percent = if (constrained) (113f / room * 100f).coerceIn(40f, 100f) else 100f
            OverlayPreferences.setMinimizedMaxWidthPercent(context, percent)
            CustomIslandNotifications.post(notice, allowAnnouncement = false)
            compose.setContent {
                MaterialTheme {
                    CompactIslandOverlay(
                        cutoutInfo = camera, mediaInfo = MediaTrackInfo(), visibleStack = stack,
                        eligibleActivities = emptyList(), customIslands = listOf(island),
                        onExpand = { _, _, _ -> }, onExitStateChanged = {},
                        onCompactFrameChanged = { pill = it.bounds },
                    )
                }
            }
            fun capture() = compose.onNodeWithText("1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            compose.mainClock.advanceTimeBy(1500)
            fun announce(title: String? = null) = compose.runOnIdle {
                if (title != null) {
                    notification.extras.putCharSequence(Notification.EXTRA_TITLE, title)
                    CustomIslandNotifications.post(notice, allowAnnouncement = false)
                }
                IslandAnnouncementState.announceCustomNotification(
                    CustomIslandNotifications.active.value.getValue(notice.key), setOf(island.id), 60_000,
                )
            }
            if (secondary) {
                announce()
                compose.mainClock.advanceTimeBy(900)
                compose.onNodeWithText("Go in ", useUnmergedTree = true).assertExists()
                // A second copy in the right wing would make the single-node lookup fail.
                assertTrue(capture().width > 0)
                return
            }
            val idle = capture()
            val left = pill.left
            fun sample(frames: Int) = List(frames) {
                compose.mainClock.advanceTimeBy(32)
                val digit = capture()
                assertEquals(left, pill.left, 1f)
                assertEquals(idle.center.y, digit.center.y, 1f)
                digit
            }
            announce()
            val opening = sample(26)
            assertTrue(opening.last().left > idle.left + 4 * d)
            val open = opening.last()
            if (!constrained) assertEquals(idle.width, open.width, 1f)
            compose.runOnIdle { IslandAnnouncementState.dismissCustomNotification() }
            val closing = sample(26)
            for (path in listOf(opening, closing.reversed())) {
                for ((a, b) in path.zipWithNext()) {
                    assertTrue("Capture moved backwards: $a -> $b", b.left >= a.left - d)
                    assertTrue("Digit size jumped: $a -> $b", abs(b.width - a.width) <= abs(open.width - idle.width) * 0.4f + 0.5f)
                }
            }
            assertEquals(idle.left, closing.last().left, 1f)

            // Reverse while closing. Restarting the reveal would put the digit back at idle.
            announce()
            compose.mainClock.advanceTimeBy(900)
            compose.runOnIdle { IslandAnnouncementState.dismissCustomNotification() }
            compose.mainClock.advanceTimeBy(96)
            val interrupted = capture()
            announce()
            compose.mainClock.advanceTimeByFrame()
            assertTrue(capture().left >= interrupted.left - (open.left - idle.left) * 0.25f)
            compose.mainClock.advanceTimeBy(900)
            assertEquals(open.left, capture().left, 1f)

            // Updating the second digit must not replay the reveal around the first one.
            announce("Go in 12 minutes")
            compose.mainClock.advanceTimeBy(64)
            assertEquals(open.left, capture().left, d)
            compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithText("2", useUnmergedTree = true).assertExists()
        } finally {
            IslandAnnouncementState.dismissCustomNotification()
            CustomIslandNotifications.remove(notice.key)
            OverlayPreferences.setMinimizedMaxWidthPercent(context, oldWidth)
        }
    }
}
