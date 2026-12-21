package ca.saboor.larpdot.ui

import android.graphics.Color as Pixel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.IslandCandidate
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.IslandStack
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.rememberIslandPanelReveal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class IslandContinuityTest {
    @get:Rule val compose = createComposeRule()
    private val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
    private val d = metrics.density
    private val camera = CutoutInfo(metrics.widthPixels / 2f, 24f * d, 14f * d, true)
    private fun recording(name: String) = NotificationActivityInfo(
        name, "test.recorder", name, "Voice recording", "", NotificationActivityKind.TIMER,
        null, null, false, null, false, 1L, null, emptyList(),
    )
    private val first = recording("First")
    private val second = recording("Second")
    private var visible by mutableStateOf(listOf(first, second))
    private var expanding by mutableStateOf<IslandSlot?>(null)
    private lateinit var main: Rect
    private lateinit var bubble: Rect
    private var secondary: IslandSlot? = null
    private val released = mutableListOf<IslandSlot>()

    private fun show(preview: Boolean = true) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val stack = IslandStack(visible.map {
                IslandCandidate(it.key, 1, IslandSlot(IslandType.NOTIFICATION_ACTIVITY, it.key))
            })
            Box(Modifier.fillMaxWidth().height(60.dp).background(Color.White)) {
                CompactIslandOverlay(
                    cutoutInfo = camera, mediaInfo = MediaTrackInfo(), visibleStack = stack,
                    eligibleActivities = visible, notificationActivity = visible.firstOrNull(),
                    isExpanded = expanding != null, hiddenSecondarySlot = expanding,
                    onExpand = { _, _, _ -> }, onExitStateChanged = {}, preview = preview,
                    onCompactFrameChanged = { main = it.bounds },
                    onSecondaryFrameChanged = { slot, frame ->
                        secondary = slot
                        bubble = frame.bounds
                    },
                    onSecondaryFrameRemoved = { slot ->
                        if (slot == secondary) secondary = null
                        released += slot
                    },
                )
            }
        }
        compose.mainClock.advanceTimeBy(1600)
        compose.waitForIdle()
    }

    // Measure the outer edge of the rendered shell, including the part between
    // the two islands that has no touch target during a liquid merge.
    private fun edge(left: Boolean = false): Float {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val y = main.center.y.toInt()
        val pixels = if (left) 0 until bitmap.width else bitmap.width - 1 downTo 0
        return pixels.first { x -> Pixel.red(bitmap.getPixel(x, y)) < 100 } / d
    }

    @Test fun removingThePreviousActivityKeepsItsIconUntilTheCrossfadeEnds() {
        visible = listOf(first)
        show()
        compose.runOnIdle { visible = listOf(second) }
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription(second.appName, useUnmergedTree = true).assertExists()
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription(second.appName, useUnmergedTree = true).assertExists()
    }

    @Test fun promotionMergesTheSideBubbleAndReversesFromItsCurrentWidth() {
        show()
        val start = edge()
        assertEquals(second.key, secondary?.activityKey)
        compose.runOnIdle { visible = listOf(second) }
        val closing = List(10) {
            compose.mainClock.advanceTimeByFrame()
            edge()
        }
        assertEquals(start, closing.first(), 1f)
        assertTrue("No merge before reversal $closing", closing.last() < start - 3f)
        assertEquals(null, secondary)
        assertEquals(listOf(second.key), released.map { it.activityKey })
        compose.runOnIdle { visible = listOf(first, second) }
        val reopening = List(32) {
            compose.mainClock.advanceTimeByFrame()
            edge()
        }
        val edges = closing + reopening
        assertTrue("Jump in merge $edges", edges.zipWithNext().all { (a, b) -> abs(a - b) < 9f })
        compose.mainClock.advanceTimeBy(1400)
        assertEquals(start, edge(), 1f)
        assertEquals(second.key, secondary?.activityKey)
    }

    @Test fun equalWidthActivitiesExchangeRolesWithoutLosingTheSideShell() {
        show()
        val start = edge()
        compose.runOnIdle { visible = listOf(second, first) }
        repeat(16) {
            compose.mainClock.advanceTimeBy(32)
            assertEquals("Shell moved on frame $it", start, edge(), 1f)
        }
        assertEquals(first.key, secondary?.activityKey)
        assertEquals(listOf(second.key), released.map { it.activityKey })
    }

    @Test fun grabbingAClosingDetailsPillContinuesFromItsVisibleWidth() {
        visible = listOf(first, second.copy(kind = NotificationActivityKind.LIVE_UPDATE, shortCriticalText = "Pick up in"))
        show(preview = false)
        val closed = compose.runOnIdle { bubble }
        val root = compose.onRoot()
        root.performTouchInput {
            down(closed.center)
            moveBy(Offset(32f * d, 0f))
        }
        compose.mainClock.advanceTimeByFrame()
        root.performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(48)
        val settling = compose.runOnIdle { bubble }
        assertTrue("Expected a partial reveal", settling.width > closed.width + 12f * d)
        root.performTouchInput {
            down(settling.center)
            moveBy(Offset(11f * d, 0f))
        }
        compose.mainClock.advanceTimeByFrame()
        val grabbed = compose.runOnIdle { bubble }
        root.performTouchInput { cancel() }
        assertEquals(settling.width / d, grabbed.width / d, 6f)
        compose.mainClock.advanceTimeBy(1000)
        assertEquals(closed.width, compose.runOnIdle { bubble.width }, 1f)
    }

    @Test fun grabbingAClosingPanelAppliesNewTravelToTheVisibleReveal() {
        var pull by mutableStateOf<Float?>(55f)
        var position = 0f
        compose.mainClock.autoAdvance = false
        compose.setContent {
            position = rememberIslandPanelReveal(open = false, pullDistance = pull, fullTravel = 100f, releaseVelocity = 0f)
        }
        compose.mainClock.advanceTimeBy(64)
        assertEquals(.55f, position, .001f)
        compose.runOnIdle { pull = null }
        compose.mainClock.advanceTimeBy(64)
        val settling = compose.runOnIdle { position }
        assertTrue(settling in 0.1f..0.54f)
        compose.runOnIdle { pull = 3f }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(settling + .03f, position, .001f)
        compose.runOnIdle { pull = 6f }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(settling + .06f, position, .001f)
        compose.runOnIdle { pull = null }
        compose.mainClock.advanceTimeBy(1200)
        assertEquals(0f, position, .001f)
    }

    @Test fun expandingOneBubbleDoesNotInterruptTheOppositeBubble() {
        show()
        val right = checkNotNull(secondary)
        val start = edge(left = true)
        compose.runOnIdle { visible = listOf(first, second, recording("Third")) }
        compose.mainClock.advanceTimeBy(176)
        val before = edge(left = true)
        assertTrue("Expected a growing left bubble", before < start - 2f)
        compose.runOnIdle { expanding = right }
        compose.mainClock.advanceTimeByFrame()
        val during = edge(left = true)
        assertTrue("The left bubble disappeared during expansion", during <= before + 1f)
        compose.mainClock.advanceTimeBy(900)
        assertTrue(edge(left = true) < during - 4f)
    }
}
