package ca.saboor.larpdot.ui

import android.graphics.Bitmap
import android.graphics.Color as Pixel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onChildAt
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CompactContentAlignment
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.HotspotUsage
import ca.saboor.larpdot.service.IslandAnnouncementState
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.StatusBarIconBounds
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.CompactNotificationActivityContent
import ca.saboor.larpdot.ui.overlay.IslandCandidate
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.IslandStack
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.compactActivityLeadingWidth
import ca.saboor.larpdot.ui.overlay.compactContentGap
import ca.saboor.larpdot.ui.overlay.rememberIslandPanelReveal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ceil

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
    private var mainVisible = false
    private lateinit var bubble: Rect
    private var secondary: IslandSlot? = null
    private val released = mutableListOf<IslandSlot>()
    private val bubbles = mutableMapOf<IslandSlot, Rect>()

    private fun show(preview: Boolean = true, cutout: CutoutInfo = camera, custom: CustomIsland? = null) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val stack = IslandStack(buildList {
                if (custom != null) add(IslandCandidate(custom.id, 1, IslandSlot(IslandType.CUSTOM, customIslandId = custom.id)))
                visible.mapTo(this) { IslandCandidate(it.key, 1, IslandSlot(IslandType.NOTIFICATION_ACTIVITY, it.key)) }
            })
            Box(Modifier.fillMaxWidth().height(60.dp).background(Color.White)) {
                CompactIslandOverlay(
                    cutoutInfo = cutout, mediaInfo = MediaTrackInfo(), visibleStack = stack,
                    customIslands = listOfNotNull(custom),
                    eligibleActivities = visible, notificationActivity = visible.firstOrNull(),
                    isExpanded = expanding != null, hiddenSecondarySlot = expanding,
                    onExpand = { _, _, _ -> }, onExitStateChanged = {}, preview = preview,
                    onCompactFrameChanged = {
                        main = it.bounds
                        mainVisible = true
                    },
                    onCompactFrameRemoved = { mainVisible = false },
                    onSecondaryFrameChanged = { slot, frame ->
                        secondary = slot
                        bubble = frame.bounds
                        bubbles[slot] = frame.bounds
                    },
                    onSecondaryFrameRemoved = { slot ->
                        if (slot == secondary) secondary = null
                        released += slot
                        bubbles.remove(slot)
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

    private fun setStatusRoom(left: Int, right: Int, half: Int = camera.radiusPx.toInt()) {
        val center = camera.centerX.toInt()
        val bottom = (38 * d).toInt()
        StatusBarIconBounds.visible.value = listOf(
            IntRect(0, 0, center - half - ((left + 3) * d).toInt(), bottom),
            IntRect(center + half + ((right + 3) * d).toInt(), 0, metrics.widthPixels, bottom),
        )
    }

    private fun statusRoom(left: Int, right: Int, half: Int = camera.radiusPx.toInt()) {
        setStatusRoom(left, right, half)
        compose.mainClock.advanceTimeBy(1600)
        compose.waitForIdle()
    }

    // Include the label's outer inset when making room for both items at large font scales.
    private fun roomForPair(icon: Rect, label: Rect) =
        ceil((icon.width + main.right - label.left) / d + compactContentGap.value).toInt()

    @Test fun sideChangesPassThroughTheCameraInBothDirectionsAndCanReverse() {
        val previous = StatusBarIconBounds.visible.value
        // Exercise half-pixel edges even on displays where 28 dp is an even number of pixels.
        val cutout = camera.copy(centerX = camera.centerX.toInt().toFloat(), radiusPx = camera.radiusPx.toInt() + 0.5f)
        val diameter = cutout.radiusPx * 2f
        val icon = compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true)
        fun advance(ms: Long): Rect {
            compose.mainClock.advanceTimeBy(ms)
            compose.waitForIdle()
            return main
        }
        try {
            visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE))
            setStatusRoom(80, 2)
            show(preview = false, cutout = cutout)
            for (right in listOf(true, false)) {
                val start = main
                if (right) setStatusRoom(2, 80) else setStatusRoom(80, 2)
                val frames = List(38) { advance(16) }
                val end = advance(1200)
                val smallest = frames.indices.minBy { frames[it].width }
                assertEquals("Camera at the handoff", diameter, frames[smallest].width, 2f)
                assertTrue(frames.take(smallest).any { it.width > diameter + 2 && it.width < start.width - 2 })
                assertTrue(frames.drop(smallest).any { it.width > diameter + 2 && it.width < end.width - 2 })
                val mark = icon.fetchSemanticsNode().boundsInRoot
                if (right) assertTrue(mark.left >= cutout.centerX + cutout.radiusPx)
                else assertTrue(mark.right <= cutout.centerX - cutout.radiusPx)
            }
            val original = main
            setStatusRoom(2, 80)
            val partial = advance(96)
            assertTrue(partial.width < original.width && partial.width > diameter)
            setStatusRoom(80, 2)
            val reversed = advance(16)
            assertTrue(reversed.width < original.width && reversed.width > diameter)
            assertEquals(original.left, advance(1200).left, 1f)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun crowdedNotchHidesUntilThereIsRoomForContentAgain() {
        val center = camera.centerX.toInt()
        val half = (26 * d).toInt()
        val bottom = (38 * d).toInt()
        val notch = camera.copy(
            boundingRect = android.graphics.Rect(center - half, 0, center + half, bottom),
            detectedMode = IslandCutoutMode.NOTCH,
        )
        val previous = StatusBarIconBounds.visible.value
        fun shellPixel() = compose.onRoot().captureToImage().asAndroidBitmap().getPixel(center, (12 * d).toInt())
        try {
            visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE))
            StatusBarIconBounds.visible.value = emptyList()
            show(preview = false, cutout = notch)
            assertEquals(Pixel.BLACK, shellPixel())
            statusRoom(1, 1, half)
            assertEquals("No room for either side", Pixel.WHITE, shellPixel())
            StatusBarIconBounds.visible.value = emptyList()
            compose.mainClock.advanceTimeBy(1600)
            assertEquals(Pixel.BLACK, shellPixel())
            compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true).assertExists()
            compose.runOnIdle { visible = emptyList() }
            compose.mainClock.advanceTimeBy(1600)
            assertEquals("Idle notch", Pixel.WHITE, shellPixel())
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun iconOnlyNotchUsesTheFreeSideOrGetsOutOfTheWay() {
        val center = camera.centerX.toInt()
        val half = (18 * d).toInt()
        val bottom = (38 * d).toInt()
        val notch = camera.copy(
            boundingRect = android.graphics.Rect(center - half, 0, center + half, bottom),
            detectedMode = IslandCutoutMode.NOTCH,
        )
        val previous = StatusBarIconBounds.visible.value
        val iconOnly = first.copy(kind = NotificationActivityKind.LIVE_UPDATE)
        try {
            visible = listOf(iconOnly)
            show(preview = false, cutout = notch)
            val icon = compose.onNodeWithContentDescription(iconOnly.appName, useUnmergedTree = true)
            val original = icon.fetchSemanticsNode().boundsInRoot
            assertTrue(original.right <= center - half && original.width > 0)
            statusRoom(1, 26, half)
            val moved = icon.fetchSemanticsNode().boundsInRoot
            assertTrue("Icon should move clear of the camera: $moved", moved.left >= center + half)
            assertEquals(original.width, moved.width, 1f)
            assertTrue(main.right - moved.right >= 3 * d)
            statusRoom(15, 60, half)
            assertEquals(original.width, icon.fetchSemanticsNode().boundsInRoot.width, 1f)
            statusRoom(1, 17, half)
            val narrow = icon.fetchSemanticsNode().boundsInRoot
            assertTrue(narrow.left >= center + half && narrow.width > 0f)
            assertTrue(main.right - narrow.right >= 3 * d)
            statusRoom(1, 1, half)
            icon.assertDoesNotExist()
            assertEquals(Pixel.WHITE, compose.onRoot().captureToImage().asAndroidBitmap().getPixel(center, (12 * d).toInt()))
            statusRoom(26, 1, half)
            assertEquals(original.left, icon.fetchSemanticsNode().boundsInRoot.left, 1f)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun rightOnlyCustomIconMovesLeftAndReturnsWithItsPadding() {
        val previous = StatusBarIconBounds.visible.value
        val custom = CustomIsland("star", right = CustomIslandSlot(CustomIslandIcon.STAR, width = 24, height = 24))
        val slot = IslandSlot(IslandType.CUSTOM, customIslandId = custom.id)
        val stack = IslandStack(listOf(IslandCandidate(custom.id, 1, slot)))
        try {
            StatusBarIconBounds.visible.value = emptyList()
            compose.mainClock.autoAdvance = false
            compose.setContent {
                CompactIslandOverlay(
                    cutoutInfo = camera, mediaInfo = MediaTrackInfo(), visibleStack = stack,
                    eligibleActivities = emptyList(), customIslands = listOf(custom),
                    onExpand = { _, _, _ -> }, onExitStateChanged = {},
                    onCompactFrameChanged = { main = it.bounds },
                )
            }
            val icon = compose.onNodeWithContentDescription(CustomIslandIcon.STAR.label, useUnmergedTree = true)
            statusRoom(90, 90)
            val initial = icon.fetchSemanticsNode().boundsInRoot
            assertTrue(initial.left >= camera.centerX + camera.radiusPx)
            val padding = main.right - initial.right
            statusRoom(55, 2)
            val left = icon.fetchSemanticsNode().boundsInRoot
            assertTrue(left.right <= camera.centerX - camera.radiusPx)
            assertEquals(initial.width, left.width, 1f)
            assertEquals(padding, left.left - main.left, 1f)
            statusRoom(17, 2)
            val small = icon.fetchSemanticsNode().boundsInRoot
            assertTrue(small.right <= camera.centerX - camera.radiusPx && small.width > 0f)
            statusRoom(90, 90)
            assertEquals(initial.left, icon.fetchSemanticsNode().boundsInRoot.left, 1f)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun bothWingsFollowTheFreeSideThenSplitAgain() {
        val previous = StatusBarIconBounds.visible.value
        val center = camera.centerX.toInt()
        val half = camera.radiusPx.toInt()
        val icon = compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true)
        val status = compose.onNodeWithText("Timer", useUnmergedTree = true)
        try {
            visible = listOf(first)
            StatusBarIconBounds.visible.value = emptyList()
            show(preview = false)
            val originalIcon = icon.fetchSemanticsNode().boundsInRoot
            val originalStatus = status.fetchSemanticsNode().boundsInRoot
            val free = maxOf(82, roomForPair(originalIcon, originalStatus))
            assertTrue(originalIcon.right <= center - half && originalStatus.left >= center + half)
            for (onRight in listOf(true, false)) {
                if (onRight) statusRoom(4, free) else statusRoom(free, 4)
                val mark = icon.fetchSemanticsNode().boundsInRoot
                val label = status.fetchSemanticsNode().boundsInRoot
                val bounds = "main=$main icon=$mark status=$label"
                assertTrue(bounds, mark.right < label.left)
                assertEquals(bounds, originalIcon.width, mark.width, 1f)
                assertTrue(bounds, label.width >= originalStatus.width - 1f)
                if (onRight) {
                    assertEquals(bounds, (center - half).toFloat(), main.left, 1f)
                    assertTrue(bounds, mark.left >= center + half && main.right <= center + half + free * d + 1)
                } else {
                    assertEquals(bounds, (center + half).toFloat(), main.right, 1f)
                    assertTrue(bounds, label.right <= center - half && main.left >= center - half - free * d - 1)
                }
            }
            statusRoom(100, 100)
            assertEquals(originalIcon.left, icon.fetchSemanticsNode().boundsInRoot.left, 1f)
            assertEquals(originalStatus.right, status.fetchSemanticsNode().boundsInRoot.right, 1f)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun wideNotificationIconShrinksOnItsOwnSideBeforeJoiningTheLabel() {
        val previous = StatusBarIconBounds.visible.value
        val logo = Bitmap.createBitmap(90, 54, Bitmap.Config.ARGB_8888).apply { eraseColor(Pixel.WHITE) }
        val icon = compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true)
        val status = compose.onNodeWithText("Working", useUnmergedTree = true)
        try {
            visible = listOf(first.copy(
                kind = NotificationActivityKind.LIVE_UPDATE, notificationIcon = logo, shortCriticalText = "Working",
            ))
            setStatusRoom(100, 80)
            show(preview = false)
            val full = icon.fetchSemanticsNode().boundsInRoot
            val padding = full.left - main.left
            val fullLabel = status.fetchSemanticsNode().boundsInRoot
            val free = maxOf(80, roomForPair(full, fullLabel))
            // With clock seconds, the overflow slot can leave only 15 dp including padding.
            for (room in listOf(20, 17, 12)) {
                statusRoom(room, 80)
                val mark = icon.fetchSemanticsNode().boundsInRoot
                val label = status.fetchSemanticsNode().boundsInRoot
                val bounds = "main=$main icon=$mark label=$label"
                val edge = StatusBarIconBounds.visible.value.first().right
                assertTrue(bounds, main.left >= edge - 1f)
                assertEquals(bounds, padding, mark.left - main.left, 1f)
                assertTrue(bounds, mark.right <= camera.centerX - camera.radiusPx + 1f)
                assertEquals(bounds, camera.centerX - camera.radiusPx - edge - padding, mark.width, 2f)
                assertTrue(bounds, label.left >= camera.centerX + camera.radiusPx - 1f)
                assertEquals(bounds, fullLabel.width, label.width, 1f)
                // A narrower clock digit should leave the fitted logo in place.
                statusRoom(room + 3, 80)
                assertEquals(bounds, mark, icon.fetchSemanticsNode().boundsInRoot)
            }
            // When neither side can hold the pair, the label must not squeeze the logo away.
            statusRoom(0, 0)
            val crowded = icon.fetchSemanticsNode().boundsInRoot
            assertEquals(camera.radiusPx - padding, crowded.width, 2f)
            assertTrue(crowded.right <= camera.centerX - camera.radiusPx + 1f)
            assertTrue(status.fetchSemanticsNode().boundsInRoot.left >= camera.centerX + camera.radiusPx - 1f)
            statusRoom(4, free)
            val moved = icon.fetchSemanticsNode().boundsInRoot
            assertTrue(moved.left >= camera.centerX + camera.radiusPx - 1f)
            assertEquals(full.width, moved.width, 1f)
            statusRoom(100, 80)
            assertEquals(full, icon.fetchSemanticsNode().boundsInRoot)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun largeSystemFontsKeepTheFullCounterInsideASmallPill() {
        val item = first.copy(kind = NotificationActivityKind.LIVE_UPDATE, shortCriticalText = "8.0 GB")
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(d, fontScale = 1.45f)) {
                CompactNotificationActivityContent(item, 16.dp, Modifier.fillMaxWidth().height(16.dp))
            }
        }
        for (digit in listOf("8", "0", "B")) {
            val results = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(digit, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val glyph = results.single()
            assertTrue(glyph.size.height <= 16 * d + .5f)
            assertTrue(
                "Clipped $digit at ${glyph.size}, line height ${glyph.getLineBottom(0)}, font ${glyph.layoutInput.style.fontSize}",
                !glyph.didOverflowHeight,
            )
        }
    }

    @Test fun shortPercentagesUseLargerDigitsAndKeepThePercentSignInsideThePill() {
        visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE, shortCriticalText = "78%"))
        show()
        fun layout(glyph: String): TextLayoutResult {
            val results = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(glyph, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            return results.single()
        }
        val digit = layout("8")
        val percent = layout("%")
        assertTrue(digit.layoutInput.style.fontSize.value > 15f)
        assertTrue(percent.layoutInput.style.fontSize.value < digit.layoutInput.style.fontSize.value)
        // The paragraph can span the remaining row. Check each glyph against its own slot.
        for (glyph in listOf(layout("7"), digit, percent)) {
            assertTrue(glyph.getLineRight(0) <= glyph.size.width + 0.5f)
            assertTrue(glyph.getLineLeft(0) >= -0.5f)
            assertTrue(!glyph.didOverflowHeight)
        }
        val end = compose.onNodeWithText("%", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(end.right <= main.right - 5f * d)
    }

    @Test fun clockTicksDoNotMoveTheIslandBackAndForthAcrossTheCamera() {
        val previous = StatusBarIconBounds.visible.value
        val icon = compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true)
        try {
            visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE))
            setStatusRoom(100, 100)
            show(preview = false)
            val normal = main
            val width = kotlin.math.ceil((camera.centerX - camera.radiusPx - normal.left) / d).toInt()
            statusRoom(width + 1, 100)
            val (clock, systemIcons) = StatusBarIconBounds.visible.value
            // Change only the clock edge, rounding the change once on fractional-density screens.
            for (extra in listOf(2, 1, 2, 0)) {
                StatusBarIconBounds.visible.value = listOf(clock.copy(right = clock.right + (extra * d).toInt()), systemIcons)
                compose.mainClock.advanceTimeBy(1000)
                compose.waitForIdle()
                assertEquals("Clock grew by $extra dp", normal, main)
            }
            statusRoom(width - 4, 100)
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.left >= camera.centerX + camera.radiusPx)
            val moved = main
            statusRoom(width + 1, 100)
            assertEquals(moved, main)
            // A real change on the other side must still take effect on the same tick.
            statusRoom(width, 3)
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.right <= camera.centerX - camera.radiusPx)
            statusRoom(100, 100)
            assertEquals(normal, main)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun clockTicksKeepGroupedBubblesOnTheirSideUntilSpaceOpens() {
        val previous = StatusBarIconBounds.visible.value
        val icon = compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true)
        try {
            visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE), second, recording("Third"))
            setStatusRoom(12, 54)
            show(preview = false)
            val grouped = main
            val dots = bubbles.toMap()
            assertEquals(2, dots.size)
            assertTrue(dots.values.all { it.left >= grouped.right })
            // The whole stack normally switches sides at half the 28 dp camera diameter.
            for (left in listOf(15, 13, 17, 14)) {
                statusRoom(left, 54)
                assertEquals(grouped, main)
                assertEquals(dots, bubbles)
            }
            statusRoom(30, 54)
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.right <= camera.centerX - camera.radiusPx)
            assertEquals(dots.keys, bubbles.keys)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun bubbleTakesUpSpareSpaceBesideTheIconWithoutShrinkingTheLabel() {
        val previous = StatusBarIconBounds.visible.value
        val update = first.copy(kind = NotificationActivityKind.LIVE_UPDATE, shortCriticalText = "27 min")
        val icon = compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true)
        try {
            visible = listOf(update)
            setStatusRoom(135, 80)
            show(preview = false)
            val original = main
            val mark = icon.fetchSemanticsNode().boundsInRoot
            compose.runOnIdle { visible = listOf(update, second) }
            // The growing bubble fills the vacated space. The outer edge
            // shouldn't pull in before growing or kick out before merging.
            compose.mainClock.advanceTimeBy(128)
            assertTrue(edge(left = true) <= original.left / d + 1f)
            statusRoom(135, 80)
            val moved = icon.fetchSemanticsNode().boundsInRoot
            val bounds = "before=$original after=$main bubble=$bubble icon=$moved"
            assertTrue(bounds, bubble.right < main.left && moved.left > mark.left + d)
            assertEquals(bounds, mark.width, moved.width, 1f)
            assertEquals(bounds, mark.left - original.left, moved.left - main.left, 1f)
            assertTrue(bounds, moved.right <= camera.centerX - camera.radiusPx + 1f)
            assertEquals(bounds, original.right, main.right, 1f)

            // A full status bar on the other side still leaves room for the icon.
            val occupied = ceil((camera.centerX - camera.radiusPx - bubble.left) / d).toInt()
            statusRoom(maxOf(80, occupied), 30)
            assertEquals(moved, icon.fetchSemanticsNode().boundsInRoot)
            assertEquals(original.right, main.right, 1f)
            statusRoom(135, 80)
            val outer = edge(left = true)
            compose.runOnIdle { visible = listOf(update) }
            compose.mainClock.advanceTimeBy(112)
            assertTrue(edge(left = true) >= outer - 1f)
            statusRoom(135, 80)
            assertEquals(original, main)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun rightBubbleBalancesACustomIconEvenWithoutStatusBarBounds() {
        val custom = CustomIsland(
            "trip", left = CustomIslandSlot(text = "27 min", width = 90, height = 24),
            right = CustomIslandSlot(CustomIslandIcon.STAR, width = 24, height = 24),
        )
        visible = emptyList()
        show(custom = custom)
        val icon = compose.onNodeWithContentDescription(CustomIslandIcon.STAR.label, useUnmergedTree = true)
        val original = main
        val mark = icon.fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { visible = listOf(second) }
        compose.mainClock.advanceTimeBy(1600)
        compose.waitForIdle()
        val moved = icon.fetchSemanticsNode().boundsInRoot
        val bounds = "before=$original after=$main bubble=$bubble icon=$moved"
        assertTrue(bounds, bubble.left > main.right && moved.right < mark.right - d)
        assertEquals(bounds, mark.width, moved.width, 1f)
        assertEquals(bounds, original.right - mark.right, main.right - moved.right, 1f)
        assertTrue(bounds, moved.left >= camera.centerX + camera.radiusPx - 1f)
        assertEquals(bounds, original.left, main.left, 1f)
    }

    @Test fun announcingBesideABubbleDoesNotSnapTheIconSideToItsNewWidth() {
        val previous = StatusBarIconBounds.visible.value
        val update = first.copy(
            kind = NotificationActivityKind.LIVE_UPDATE,
            title = "Your train is approaching the station", shortCriticalText = "27 min",
        )
        try {
            visible = listOf(update, second)
            setStatusRoom(135, 80)
            show(preview = false)
            val original = main
            compose.runOnIdle { IslandAnnouncementState.announceActivity(update, durationMs = 30_000L) }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            assertEquals(original.left, main.left, 1f)
            statusRoom(135, 80)
            val banner = main
            assertTrue(banner.left < original.left - 10 * d)
            compose.runOnIdle { IslandAnnouncementState.dismissLiveUpdate() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            assertEquals(banner.left, main.left, 1f)
            statusRoom(135, 80)
            assertEquals(original, main)
        } finally {
            IslandAnnouncementState.dismissLiveUpdate()
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun statusIconChangesKeepTheGroupCenteredAndTheLabelScrolling() {
        val previous = StatusBarIconBounds.visible.value
        val label = "Your stop is approaching in fifteen minutes"
        val text = compose.onNodeWithText(label, useUnmergedTree = true)
        fun labelX() = text.onChildAt(0).fetchSemanticsNode().layoutInfo.coordinates.positionInRoot().x
        try {
            visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE, shortCriticalText = label), second)
            setStatusRoom(145, 68)
            show(preview = false)
            statusRoom(145, 68)
            assertTrue("Expected a bubble on the left: $bubble, $main", bubble.right <= main.left)
            assertEquals("Group $bubble $main", camera.centerX, (bubble.left + main.right) / 2f, 1f)
            val initialWidth = main.width
            val initialX = labelX()
            for (room in listOf(65, 68, 65)) {
                setStatusRoom(145, room)
                compose.mainClock.advanceTimeBy(800)
                compose.waitForIdle()
                assertEquals("Group $bubble $main", camera.centerX, (bubble.left + main.right) / 2f, 1f)
            }
            assertTrue("Expected a resize: $main", main.width < initialWidth - d)
            assertTrue("Label restarted at ${labelX()} from $initialX", labelX() < initialX - 45 * d)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun compactTextMovesBeforeCoveringIconsAndKeepsSixCharactersWhenBothSidesAreFull() {
        val previous = StatusBarIconBounds.visible.value
        val end = camera.centerX + camera.radiusPx
        val start = camera.centerX - camera.radiusPx
        val update = first.copy(kind = NotificationActivityKind.LIVE_UPDATE)
        fun label(value: String) {
            visible = listOf(update.copy(shortCriticalText = value))
        }
        try {
            label("Pickup")
            StatusBarIconBounds.visible.value = emptyList()
            show(preview = false)
            val six = main.right - end
            val long = "Pickup in fifteen minutes"
            compose.runOnIdle { label(long) }
            statusRoom(100, 10)
            assertTrue("Should move left before covering icons: $main", main.right <= end + 1f && main.left >= start - 101 * d)
            statusRoom(24, 11)
            assertTrue("Expected six letters: $six, got $main", main.right - end >= six - 1f)
            assertTrue("Expected a shortened marquee: $main", main.right - end < six + 5 * d)
            statusRoom(0, 0)
            assertTrue(mainVisible && main.right - end >= six - 1f)
            compose.runOnIdle { label("OK") }
            statusRoom(0, 0)
            val short = main.right - end
            assertTrue("Short label $short vs six letters $six", short in 10 * d..(six - 5 * d))
            statusRoom(100, 100)
            assertEquals(short, main.right - end, 2 * d)
            compose.runOnIdle { label("I") }
            statusRoom(0, 0)
            assertTrue("Single letter should remain visible: $main", mainVisible && main.right - end in 1f..short)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun loneCustomTextCanUseEitherSideAndKeepsItsWidthUnderPressure() {
        val previous = StatusBarIconBounds.visible.value
        val title = "Delivering your order"
        val custom = CustomIsland("label", right = CustomIslandSlot(text = title, width = 90, height = 24))
        val slot = IslandSlot(IslandType.CUSTOM, customIslandId = custom.id)
        val stack = IslandStack(listOf(IslandCandidate(custom.id, 1, slot)))
        try {
            StatusBarIconBounds.visible.value = emptyList()
            compose.mainClock.autoAdvance = false
            compose.setContent {
                CompactIslandOverlay(
                    cutoutInfo = camera, mediaInfo = MediaTrackInfo(), visibleStack = stack,
                    eligibleActivities = emptyList(), customIslands = listOf(custom),
                    onExpand = { _, _, _ -> }, onExitStateChanged = {},
                    onCompactFrameChanged = { main = it.bounds },
                )
            }
            val text = compose.onNodeWithText(title, useUnmergedTree = true)
            statusRoom(100, 5)
            assertTrue(text.fetchSemanticsNode().boundsInRoot.right <= camera.centerX - camera.radiusPx + 1f)
            statusRoom(30, 5)
            val left = text.fetchSemanticsNode().boundsInRoot
            assertTrue("Crowded leading label: $left", left.width > 34 * d && left.right <= camera.centerX - camera.radiusPx + 1f)
            statusRoom(5, 30)
            val right = text.fetchSemanticsNode().boundsInRoot
            assertTrue("Crowded trailing label: $right", right.left >= camera.centerX + camera.radiusPx - 1f)
            assertEquals(left.width, right.width, 2f)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun longTrackTitleKeepsTheSameReadableWindowOnEitherSide() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = OverlayPreferences
        val oldLeft = prefs.getMinimizedMusicLeftSide(context)
        val oldRight = prefs.getMinimizedMusicRightSide(context)
        val previous = StatusBarIconBounds.visible.value
        val stack = IslandStack(listOf(IslandCandidate("music", 1, IslandSlot(IslandType.MEDIA))))
        val media = MediaTrackInfo(title = "Moving In Stereo", durationMs = 180_000)
        val title = compose.onNodeWithText(media.title, useUnmergedTree = true)
        val cover = compose.onNodeWithContentDescription("Music artwork placeholder", useUnmergedTree = true)
        val song = OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE
        val art = OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART
        try {
            prefs.setMinimizedMusicLeftSide(context, art)
            prefs.setMinimizedMusicRightSide(context, song)
            StatusBarIconBounds.visible.value = emptyList()
            compose.mainClock.autoAdvance = false
            compose.setContent {
                CompactIslandOverlay(
                    cutoutInfo = camera, mediaInfo = media, visibleStack = stack,
                    eligibleActivities = emptyList(), onExpand = { _, _, _ -> }, onExitStateChanged = {},
                    onCompactFrameChanged = { main = it.bounds },
                )
            }
            statusRoom(140, 140)
            val full = title.fetchSemanticsNode().boundsInRoot
            val artSize = cover.fetchSemanticsNode().boundsInRoot.size
            statusRoom(28, 8)
            val right = title.fetchSemanticsNode().boundsInRoot
            assertTrue("Full $full, narrow $right", right.width in 40 * d..(full.width - 20 * d))
            assertTrue(right.left >= camera.centerX + camera.radiusPx - 1f)
            statusRoom(86, 5)
            val together = title.fetchSemanticsNode().boundsInRoot
            assertTrue("Moved $together, split $right", together.right <= camera.centerX - camera.radiusPx + 1f &&
                together.width >= right.width - 1f)
            assertEquals(artSize, cover.fetchSemanticsNode().boundsInRoot.size)
            compose.runOnIdle {
                prefs.setMinimizedMusicLeftSide(context, song)
                prefs.setMinimizedMusicRightSide(context, art)
            }
            statusRoom(8, 28)
            val left = title.fetchSemanticsNode().boundsInRoot
            assertTrue("Left=$left, right=$right, main=$main, camera=$camera", left.right <= camera.centerX - camera.radiusPx + 1f)
            assertEquals(right.width, left.width, 2f)
            statusRoom(0, 0)
            val crowdedArt = cover.fetchSemanticsNode().boundsInRoot
            assertTrue(crowdedArt.left >= camera.centerX + camera.radiusPx - 1f && crowdedArt.width > 0f)
            assertEquals(left.width, title.fetchSemanticsNode().boundsInRoot.width, 2f)
        } finally {
            prefs.setMinimizedMusicLeftSide(context, oldLeft)
            prefs.setMinimizedMusicRightSide(context, oldRight)
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun musicStaysSplitWhenOnlyThePaddedContentFits() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val previous = StatusBarIconBounds.visible.value
        val spacing = OverlayPreferences.getIslandSpacingDp(context)
        val stack = IslandStack(listOf(IslandCandidate("music", 1, IslandSlot(IslandType.MEDIA))))
        val media = MediaTrackInfo(title = "Song", durationMs = 180_000)
        val art = compose.onNodeWithContentDescription("Music artwork placeholder", useUnmergedTree = true)
        try {
            StatusBarIconBounds.visible.value = emptyList()
            compose.mainClock.autoAdvance = false
            compose.setContent {
                CompactIslandOverlay(
                    cutoutInfo = camera, mediaInfo = media, visibleStack = stack,
                    eligibleActivities = emptyList(), onExpand = { _, _, _ -> }, onExitStateChanged = {},
                    onCompactFrameChanged = { main = it.bounds },
                )
            }
            statusRoom(100, 100)
            val normal = main
            val cover = art.fetchSemanticsNode().boundsInRoot
            val leftEdge = camera.centerX - camera.radiusPx
            val rightEdge = camera.centerX + camera.radiusPx
            assertTrue(cover.right <= leftEdge + 1f)
            // A notification overflow slot can leave exactly one padded ring of
            // space. The same situation can occur beside the system icons.
            for (tightLeft in listOf(true, false)) {
                val left = if (tightLeft) kotlin.math.floor(normal.left).toInt() else (leftEdge - 43 * d).toInt()
                val right = if (tightLeft) (rightEdge + 43 * d).toInt() else kotlin.math.ceil(normal.right).toInt()
                StatusBarIconBounds.visible.value = listOf(
                    IntRect(0, 0, left, (40 * d).toInt()),
                    IntRect(right, 0, metrics.widthPixels, (40 * d).toInt()),
                )
                for (gap in listOf(0f, 24f)) {
                    compose.runOnIdle { OverlayPreferences.setIslandSpacingDp(context, gap) }
                    compose.mainClock.advanceTimeBy(1600)
                    compose.waitForIdle()
                    val label = "left=$left right=$right spacing=$gap frame=$main"
                    assertEquals(label, normal.left, main.left, 1f)
                    assertEquals(label, normal.right, main.right, 1f)
                    assertEquals(label, cover, art.fetchSemanticsNode().boundsInRoot)
                }
            }
            // A little less room still fits the cover better here than beside
            // the visualizer. A truly blocked side must still move and return.
            statusRoom(20, 40)
            assertTrue(art.fetchSemanticsNode().boundsInRoot.right <= leftEdge + 1f)
            statusRoom(2, 40)
            assertTrue(art.fetchSemanticsNode().boundsInRoot.left >= rightEdge - 1f)
            statusRoom(20, 40)
            assertTrue(art.fetchSemanticsNode().boundsInRoot.right <= leftEdge + 1f)
        } finally {
            StatusBarIconBounds.visible.value = previous
            OverlayPreferences.setIslandSpacingDp(context, spacing)
        }
    }

    @Test fun musicAndFlashlightAdaptToEitherCrowdedSide() {
        val previous = StatusBarIconBounds.visible.value
        var type by mutableStateOf(IslandType.MEDIA)
        try {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                val stack = IslandStack(listOf(IslandCandidate(type.name, 1, IslandSlot(type))))
                CompactIslandOverlay(
                    cutoutInfo = camera, mediaInfo = MediaTrackInfo(title = "Track"), visibleStack = stack,
                    eligibleActivities = emptyList(), onExpand = { _, _, _ -> }, onExitStateChanged = {},
                    onCompactFrameChanged = { main = it.bounds },
                )
            }
            for (owner in listOf(IslandType.MEDIA, IslandType.FLASHLIGHT)) {
                compose.runOnIdle { type = owner }
                statusRoom(2, 108)
                assertEquals(owner.name, camera.centerX - camera.radiusPx, main.left, 1f)
                assertTrue(main.right > camera.centerX + camera.radiusPx + 25 * d)
                statusRoom(108, 2)
                assertEquals(owner.name, camera.centerX + camera.radiusPx, main.right, 1f)
                assertTrue(main.left < camera.centerX - camera.radiusPx - 25 * d)
            }
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun secondaryAnnouncementReleasesTheOccupiedWingWithoutMovingTheBubble() {
        val previous = StatusBarIconBounds.visible.value
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val previousWidth = OverlayPreferences.minimizedMaxWidthPercent.value
        try {
            // Leave room for both the timer status and the announcement text.
            OverlayPreferences.setMinimizedMaxWidthPercent(context, 80f)
            visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE), second)
            StatusBarIconBounds.visible.value = listOf(
                IntRect((camera.centerX + 90 * d).toInt(), 0, metrics.widthPixels, (38 * d).toInt()),
            )
            show(preview = false)
            val icon = compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true)
            assertTrue(bubble.right <= main.left)
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.right <= camera.centerX - camera.radiusPx)
            val closed = bubble
            compose.runOnIdle { IslandAnnouncementState.announceActivity(second, durationMs = 30_000L) }
            compose.mainClock.advanceTimeBy(1600)
            assertTrue(bubble.width > closed.width)
            assertTrue(bubble.right <= main.left)
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.left >= camera.centerX + camera.radiusPx)
            compose.runOnIdle { IslandAnnouncementState.dismissLiveUpdate() }
            compose.mainClock.advanceTimeBy(1600)
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.right <= camera.centerX - camera.radiusPx)
        } finally {
            IslandAnnouncementState.dismissLiveUpdate()
            StatusBarIconBounds.visible.value = previous
            OverlayPreferences.setMinimizedMaxWidthPercent(context, previousWidth)
        }
    }

    @Test fun secondaryAnnouncementIgnoresIconsAndStaysOnItsOriginalSide() {
        val previous = StatusBarIconBounds.visible.value
        val message = second.copy(
            kind = NotificationActivityKind.LIVE_UPDATE,
            title = "Your train is arriving at Central Station in ten minutes",
        )
        try {
            visible = listOf(first, message)
            setStatusRoom(54, 2)
            show(preview = false)
            val closed = bubble
            assertTrue(closed.right <= main.left)
            compose.runOnIdle { IslandAnnouncementState.announceActivity(message, durationMs = 30_000L) }
            statusRoom(54, 2)
            val banner = bubble
            assertTrue("Expected announcement beyond icon gap, got $banner from $closed, main=$main", banner.width > 54 * d)
            assertTrue(banner.right <= camera.centerX - camera.radiusPx + 1f)
            statusRoom(0, 0)
            assertEquals(banner, bubble)
            statusRoom(2, 120)
            assertEquals(banner, bubble)
            assertTrue(released.isEmpty())

            compose.runOnIdle { IslandAnnouncementState.dismissLiveUpdate() }
            statusRoom(2, 120)
            assertEquals(closed.width, bubble.width, 1f)
            assertTrue(bubble.left >= main.right)
        } finally {
            IslandAnnouncementState.dismissLiveUpdate()
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun disablingIconDodgingRestoresTheMainIslandAndDynamicBubbleImmediately() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val previous = StatusBarIconBounds.visible.value
        val previousMode = OverlayPreferences.getSmallerBubblesMode(context)
        val previousDodge = OverlayPreferences.dodgeStatusBarIconsFlow.value
        try {
            OverlayPreferences.setDodgeStatusBarIcons(context, true)
            OverlayPreferences.setSmallerBubblesMode(context, OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE)
            visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE), second)
            setStatusRoom(0, 0)
            show(preview = false)
            assertTrue(!mainVisible)
            assertEquals(22.4f * d, bubble.width, 1f)

            compose.runOnIdle { OverlayPreferences.setDodgeStatusBarIcons(context, false) }
            compose.mainClock.advanceTimeBy(1600)
            compose.waitForIdle()
            assertTrue(mainVisible)
            assertEquals(28f * d, bubble.width, 1f)
            val fullMain = main
            val fullBubble = bubble
            statusRoom(4, 126)
            assertEquals(fullMain, main)
            assertEquals(fullBubble, bubble)

            compose.runOnIdle { OverlayPreferences.setDodgeStatusBarIcons(context, true) }
            compose.mainClock.advanceTimeBy(1600)
            compose.waitForIdle()
            assertTrue(main.left >= camera.centerX - camera.radiusPx - 1f && bubble.left > main.right)
        } finally {
            StatusBarIconBounds.visible.value = previous
            OverlayPreferences.setSmallerBubblesMode(context, previousMode)
            OverlayPreferences.setDodgeStatusBarIcons(context, previousDodge)
        }
    }

    @Test fun dynamicBubbleStaysRoundAndVisibleEvenWithNoFreeSpace() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val previousMode = OverlayPreferences.getSmallerBubblesMode(context)
        val previous = StatusBarIconBounds.visible.value
        try {
            OverlayPreferences.setSmallerBubblesMode(context, OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE)
            setStatusRoom(120, 120)
            show(preview = false)
            val full = bubble.width
            assertEquals(28f * d, full, 1f)
            setStatusRoom(18, 18)
            repeat(16) {
                compose.mainClock.advanceTimeBy(16)
                compose.waitForIdle()
                assertEquals(bubble.width, bubble.height, 1f)
            }
            statusRoom(0, 0)
            assertEquals(second.key, secondary?.activityKey)
            assertEquals(full * 0.8f, bubble.width, 1f)
            assertEquals(bubble.width, bubble.height, 1f)
            statusRoom(120, 120)
            assertEquals(full, bubble.width, 1f)
            assertTrue(released.isEmpty())

            OverlayPreferences.setSmallerBubblesMode(context, OverlayPreferences.SmallerBubblesMode.OFF)
            statusRoom(0, 0)
            assertEquals(second.key, secondary?.activityKey)
            assertEquals(full, bubble.width, 1f)
        } finally {
            StatusBarIconBounds.visible.value = previous
            OverlayPreferences.setSmallerBubblesMode(context, previousMode)
        }
    }

    @Test fun crowdedSideKeepsBothDotsAndThePrimaryIcon() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val previousMode = OverlayPreferences.getSmallerBubblesMode(context)
        val previous = StatusBarIconBounds.visible.value
        try {
            OverlayPreferences.setSmallerBubblesMode(context, OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE)
            val third = recording("Third")
            visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE), second, third)
            setStatusRoom(20, 54)
            show(preview = false)
            val icon = compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true)
            // The primary can still use 20 dp. Only a gap below half the
            // camera diameter forces the entire stack onto the other side.
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.right <= camera.centerX - camera.radiusPx)
            assertEquals(setOf(second.key, third.key), bubbles.keys.map { it.activityKey }.toSet())
            statusRoom(6, 54)
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.left >= camera.centerX + camera.radiusPx)
            assertEquals(setOf(second.key, third.key), bubbles.keys.map { it.activityKey }.toSet())
            val dots = bubbles.values.sortedBy { it.left }
            assertTrue(dots.first().left >= main.right && dots.last().left >= dots.first().right)
            for (dot in dots) {
                assertEquals(22.4f * d, dot.width, 1f)
                assertEquals(dot.width, dot.height, 1f)
            }
        } finally {
            StatusBarIconBounds.visible.value = previous
            OverlayPreferences.setSmallerBubblesMode(context, previousMode)
        }
    }

    @Test fun longPrimaryAnnouncementIgnoresIconsAndKeepsItsNeighbors() {
        val previous = StatusBarIconBounds.visible.value
        val message = first.copy(kind = NotificationActivityKind.LIVE_UPDATE,
            title = "Your train is arriving at Central Station in ten minutes")
        try {
            visible = listOf(message, second)
            setStatusRoom(0, 0)
            show(preview = false)
            assertTrue(!mainVisible)
            compose.runOnIdle { IslandAnnouncementState.announceActivity(message, durationMs = 30_000L) }
            statusRoom(0, 0)
            assertTrue(mainVisible)
            val banner = main
            assertTrue(banner.width > 90 * d)
            statusRoom(120, 2)
            assertEquals(banner, main)
            statusRoom(180, 180)
            assertEquals(banner, main)
            assertEquals(second.key, secondary?.activityKey)
            assertTrue(released.isEmpty())
            assertTrue(bubble.right <= main.left || bubble.left >= main.right)
            statusRoom(0, 0)
            compose.runOnIdle { IslandAnnouncementState.dismissLiveUpdate() }
            statusRoom(0, 0)
            assertTrue(!mainVisible)
        } finally {
            IslandAnnouncementState.dismissLiveUpdate()
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun sideBubbleFollowsTheWingsWithoutTakingThePrimarySlot() {
        val previous = StatusBarIconBounds.visible.value
        try {
            show(preview = false)
            statusRoom(4, 126)
            assertEquals(second.key, secondary?.activityKey)
            assertTrue(main.left >= camera.centerX - camera.radiusPx - 1f && bubble.left > main.right)
            statusRoom(126, 4)
            assertEquals(second.key, secondary?.activityKey)
            assertTrue(main.right <= camera.centerX + camera.radiusPx + 1f && bubble.right < main.left)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun fixedLeftAlignmentIgnoresOpenSpaceOnTheRight() {
        val previous = StatusBarIconBounds.visible.value
        try {
            visible = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE))
            show(preview = false, cutout = camera.copy(compactContentAlignment = CompactContentAlignment.LEFT))
            statusRoom(4, 120)
            compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true).assertDoesNotExist()
            statusRoom(90, 120)
            assertEquals(camera.centerX + camera.radiusPx, main.right, 1f)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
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

    @Test fun hotspotUpdatesStopOnceTheLastIslandHasClosed() {
        val listeners = HotspotUsage.summary.subscriptionCount
        val before = listeners.value
        visible = listOf(first.copy(
            key = SystemEventManager.SYSTEM_STATUS_HOTSPOT_KEY,
            kind = NotificationActivityKind.SYSTEM_STATUS,
        ))
        show()
        assertTrue(listeners.value > before)
        compose.runOnIdle { visible = emptyList() }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()
        assertTrue(listeners.value > before)
        compose.mainClock.advanceTimeBy(1600)
        compose.waitForIdle()
        assertEquals(before, listeners.value)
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

    @Test fun promotingABubbleIntoGroupedWingsKeepsBothEdgesContinuous() {
        val previous = StatusBarIconBounds.visible.value
        val promoted = second.copy(kind = NotificationActivityKind.LIVE_UPDATE, shortCriticalText = "8 live")
        val pair = listOf(first.copy(kind = NotificationActivityKind.LIVE_UPDATE), promoted)
        // Put the resting edge on a rounding boundary even on an integer-density screen.
        val edge = camera.centerX - camera.radiusPx - compactActivityLeadingWidth(pair.first(), 28.dp).value * d
        val cutout = camera.copy(centerX = camera.centerX + (0.5f - edge % 1f))
        fun advance(): Rect {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            return main
        }
        fun checkEdges(start: Rect, promoting: Boolean) {
            var last = start
            repeat(36) { frame ->
                val next = advance()
                assertTrue("Jump from $last to $next on frame $frame",
                    maxOf(abs(last.left - next.left), abs(last.right - next.right)) < 10 * d)
                last = next
                if (promoting && frame == 3) {
                    // The side icon is still visible. Its main label must wait.
                    compose.onNodeWithText("8 live", useUnmergedTree = true).assertDoesNotExist()
                    compose.onNodeWithContentDescription(first.appName, useUnmergedTree = true).assertExists()
                }
            }
            compose.mainClock.advanceTimeBy(1200)
            compose.waitForIdle()
        }
        try {
            visible = pair
            StatusBarIconBounds.visible.value = emptyList()
            show(preview = false, cutout = cutout)
            for (left in listOf(true, false)) {
                val start = main
                assertEquals(promoted.key, secondary?.activityKey)
                compose.runOnIdle {
                    visible = listOf(promoted)
                    if (left) setStatusRoom(140, 6) else setStatusRoom(6, 140)
                }
                checkEdges(start, promoting = true)
                compose.onNodeWithText("8 live", useUnmergedTree = true).assertExists()
                if (left) assertEquals(cutout.centerX + cutout.radiusPx, main.right, 1f)
                else assertEquals(cutout.centerX - cutout.radiusPx, main.left, 1f)
                val grouped = main
                compose.runOnIdle {
                    visible = pair
                    StatusBarIconBounds.visible.value = emptyList()
                }
                checkEdges(grouped, promoting = false)
                assertEquals(start, main)
            }
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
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
