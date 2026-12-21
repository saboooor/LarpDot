package ca.saboor.larpdot.ui

import android.graphics.Bitmap
import android.graphics.Color as Pixel
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.ui.overlay.*
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CampfireHandoffTest {
    @get:Rule val compose = createComposeRule()
    private val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
    private val d = metrics.density
    private val x = metrics.widthPixels / 2f
    private val camera = CutoutInfo(x, 24 * d, 14 * d, true)
    private val island = CustomIsland("campfire", visibility = CustomIslandVisibility.SWIPE_DOWN, showCampfire = true)

    private fun Bitmap.panelWidthAt(y: Float): Int {
        val row = IntArray(width)
        getPixels(row, 0, width, 0, y.toInt(), width, 1)
        val left = row.indexOfFirst { Pixel.red(it) < 60 }
        val right = row.indexOfLast { Pixel.red(it) < 60 }
        assertTrue("Missing island at $y", left >= 0 && right > left)
        return right - left + 1
    }

    @Test fun recordingAndTintSurviveTheFirstFrameAndComeBackOnReversal() {
        val recording = NotificationActivityInfo(
            "rec", "test.recorder", "Recorder", "Screen recording", "", NotificationActivityKind.TIMER,
            null, null, false, SystemClock.elapsedRealtime() - 5000L, false, 1L, null, emptyList(),
            notificationColor = Pixel.RED,
        )
        val stack = IslandStack(listOf(IslandCandidate("rec", 1, IslandSlot(IslandType.NOTIFICATION_ACTIVITY, "rec"))))
        var pull by mutableStateOf<Float?>(null)
        var expanded by mutableStateOf(false)
        var collapses = 0
        var hidden by mutableStateOf(false)
        lateinit var frame: CompactIslandFrame
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalIslandReducedMotion provides false) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        val progress = if (pull != null || expanded) remember { mutableFloatStateOf(0f) } else null
                        val outline = remember { mutableFloatStateOf(1f) }
                        CompactIslandOverlay(
                            cutoutInfo = camera, mediaInfo = MediaTrackInfo(), visibleStack = stack,
                            notificationActivity = recording, eligibleActivities = listOf(recording),
                            preview = true, isExpanded = progress != null, hideCompactPill = hidden,
                            onExpand = { _, _, _ -> }, onExitStateChanged = {}, onCompactFrameChanged = { frame = it },
                            compactOutlineVisibility = outline, campfireProgress = progress,
                        )
                        if (progress != null) IslandSurfaceOverlay(
                            cutoutInfo = camera, mediaInfo = MediaTrackInfo(), notificationActivity = null,
                            expandedType = IslandType.CUSTOM, fromTinyDot = false, isExpanded = expanded,
                            sourceFrame = frame, returnFrame = frame, configuredCustomIsland = island,
                            onCollapse = { collapses++ }, onCompactHiddenChanged = { hidden = it }, onExitFinished = {},
                            compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f,
                            compactOutlineVisibility = outline, campfireProgress = progress, interactiveProgress = pull,
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1500)
        // Measure red in the icon and along the top edge separately. The neutral
        // search text and black background cannot satisfy either assertion.
        fun samples(p: Float?): Pair<Int, Int> {
            compose.runOnUiThread { pull = p }
            compose.mainClock.advanceTimeBy(80)
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            fun red(left: Float, top: Float, right: Float, bottom: Float): Int {
                var max = 0
                for (y in top.toInt()..bottom.toInt()) for (x in left.toInt()..right.toInt()) {
                    val color = bitmap.getPixel(x, y)
                    max = maxOf(max, Pixel.red(color) - Pixel.blue(color))
                }
                return max
            }
            val bounds = frame.bounds
            return red(bounds.left, bounds.center.y - 5 * d, x - 5 * d, bounds.center.y + 5 * d) to
                red(x - 5 * d, bounds.top - 3 * d, x + 5 * d, bounds.top + 4 * d)
        }
        val idle = samples(null)
        val early = samples(.12f)
        val later = samples(.29f)
        val covered = samples(.65f)
        val returning = samples(.12f)
        val trace = "Red icon and outline: $idle $early $later $covered $returning"
        assertTrue(trace, idle.first > 80 && idle.second > 6)
        assertTrue(trace, early.first > idle.first * .65f && early.second > idle.second * .55f)
        assertTrue(trace, later.first in 5 until early.first && later.second in 4..early.second)
        assertTrue(trace, covered.first < 8)
        assertEquals(trace, early.first.toFloat(), returning.first.toFloat(), 6f)
        assertEquals(trace, early.second.toFloat(), returning.second.toFloat(), 4f)

        // Keeping the live row above the shell must leave the open panel interactive.
        compose.runOnUiThread {
            expanded = true
            pull = null
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onRoot().performTouchInput {
            down(Offset(x, 130 * d))
            moveBy(Offset(0f, -22 * d))
            moveBy(Offset(0f, -40 * d))
            up()
        }
        compose.runOnIdle { assertEquals(1, collapses) }
    }

    @Test fun theFlameAndSearchGrowTogetherWithoutClippingOnShortCards() = checkHeader(1f)

    @Test fun largeTextStaysClearOfTheFlameDuringThePull() = checkHeader(2f)

    private fun checkHeader(fontScale: Float) {
        val source = CompactIslandFrame(Rect(x - 14 * d, 10 * d, x + 14 * d, 38 * d))
        var pull by mutableFloatStateOf(.4f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(d, fontScale),
                LocalIslandReducedMotion provides false,
                LocalIslandStill provides true,
            ) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        IslandSurfaceOverlay(
                            cutoutInfo = camera, mediaInfo = MediaTrackInfo(), notificationActivity = null,
                            expandedType = IslandType.CUSTOM, fromTinyDot = false, isExpanded = false,
                            sourceFrame = source, returnFrame = source, configuredCustomIsland = island,
                            onCollapse = {}, onCompactHiddenChanged = {}, onExitFinished = {},
                            compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f, interactiveProgress = pull,
                        )
                    }
                }
            }
        }
        data class Sample(val searchWidth: Float, val searchHeight: Float, val flameArea: Long, val panelWidth: Int)
        fun measure(progress: Float): Sample {
            compose.runOnUiThread { pull = progress }
            compose.mainClock.advanceTimeBy(100)
            val search = compose.onNodeWithText("Search apps", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val frame = compose.onRoot().captureToImage().asAndroidBitmap()
            val flame = (0 until frame.height / 2).filter {
                val pixel = frame.getPixel(frame.width / 2, it)
                Pixel.red(pixel) - Pixel.blue(pixel) > 70 && Pixel.green(pixel) > 40
            }
            assertTrue("Fire clipped at $progress", flame.isNotEmpty())
            assertTrue("Flame starts at ${flame.first()} below label $search at $progress", flame.first() >= search.bottom - 2f)
            val width = frame.panelWidthAt(search.center.y)
            // Just before the panel opens, the sky is compressed but the label
            // is sharp. The rest of the input line should stay clear of stars.
            if (progress == .7f) {
                val left = maxOf(search.right.toInt() + 3, frame.width / 2)
                val right = frame.width / 2 + width / 3
                val clear = (search.top.toInt() + 2 until search.bottom.toInt() - 2).all { y ->
                    (left until right).all { x -> Pixel.red(frame.getPixel(x, y)) < 60 }
                }
                assertTrue("Artwork crossed the search line during the pull", clear)
            }
            val bottom = (frame.height / 2 downTo 0).first { Pixel.red(frame.getPixel(frame.width / 2, it)) < 100 }
            assertTrue("Fire touches the moving mask at $progress", bottom > flame.last() + 2)
            // Defocus softens the edges. Integrating the warm pixels counts the
            // softened outline too, and detects a fire cropped by the moving mask.
            val radius = width / 9
            val row = IntArray(2 * radius)
            val area = (search.bottom.toInt()..bottom).sumOf { y ->
                frame.getPixels(row, 0, row.size, frame.width / 2 - radius, y, row.size, 1)
                row.sumOf { (Pixel.red(it) - Pixel.blue(it)).coerceAtLeast(0).toLong() }
            }
            return Sample(search.width, search.height, area, width)
        }
        val full = measure(1f)
        for (progress in listOf(.25f, .45f, .7f, .45f)) {
            val sample = measure(progress)
            val scale = sample.panelWidth.toFloat() / full.panelWidth
            assertEquals("Search width at $progress", full.searchWidth * scale, sample.searchWidth, 2f)
            assertEquals("Search height at $progress", full.searchHeight * scale, sample.searchHeight, 2f)
            val flameScale = sqrt(sample.flameArea.toFloat() / full.flameArea)
            assertEquals("Flame scale at $progress", scale, flameScale, .02f)
        }
    }

    @Test fun releaseSpringsPastTheFinalSizeAndSettles() {
        val source = CompactIslandFrame(Rect(x - 14 * d, 10 * d, x + 14 * d, 38 * d))
        var pull by mutableStateOf<Float?>(.38f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalIslandReducedMotion provides false) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        IslandSurfaceOverlay(
                            cutoutInfo = camera, mediaInfo = MediaTrackInfo(), notificationActivity = null,
                            expandedType = IslandType.CUSTOM, fromTinyDot = false, isExpanded = pull == null,
                            sourceFrame = source, returnFrame = source, configuredCustomIsland = island,
                            onCollapse = {}, onCompactHiddenChanged = {}, onExitFinished = {},
                            compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f,
                            interactiveProgress = pull, interactiveReleaseVelocity = 2f,
                        )
                    }
                }
            }
        }
        val searchRatios = mutableListOf<Float>()
        fun bottom(): Float {
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            val label = compose.onNodeWithText("Search apps", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            searchRatios += label.width / bitmap.panelWidthAt(label.center.y)
            return (bitmap.height - 1 downTo 0).first { Pixel.red(bitmap.getPixel(bitmap.width / 2, it)) < 110 } / d
        }
        compose.mainClock.advanceTimeBy(200)
        val held = bottom()
        compose.runOnUiThread { pull = null }
        val trace = List(15) { compose.mainClock.advanceTimeBy(32); bottom() }
        compose.mainClock.advanceTimeBy(850)
        val resting = bottom()
        assertTrue("Release from $held to $resting: $trace", trace.max() > resting + 2 && trace.max() < resting * 1.10f)
        assertTrue(held < resting)
        assertEquals(resting, trace.last(), 2f)
        for (ratio in searchRatios) {
            assertEquals("Search detached during bounce: $searchRatios", searchRatios.last(), ratio, .005f)
        }
    }
}
