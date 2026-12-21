package ca.saboor.larpdot.ui

import android.content.res.Configuration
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CompactContentAlignment
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.IslandCandidate
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.IslandStack
import ca.saboor.larpdot.ui.overlay.IslandType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BubbleMorphTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bubblesSplitAndMergeOnBothSides() = checkMorph(vertical = false)

    @Test fun bubblesSplitAndMergeAboveAndBelowTheCamera() = checkMorph(vertical = true)

    @Test fun outerBubbleLeavesExistingArtworkVisible() = checkMorph(vertical = false, outer = true)

    private fun checkMorph(vertical: Boolean, outer: Boolean = false) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val metrics = context.resources.displayMetrics
        val d = metrics.density
        val camera = when {
            vertical -> CutoutInfo(24f * d, 130f * d, 14f * d, true, edge = CutoutEdge.LEFT)
            outer -> CutoutInfo(48f * d, 24f * d, 14f * d, true, compactContentAlignment = CompactContentAlignment.RIGHT)
            else -> CutoutInfo(metrics.widthPixels / 2f, 24f * d, 14f * d, true)
        }
        val island = CustomIsland(
            id = "navigation",
            left = CustomIslandSlot(icon = CustomIslandIcon.NAVIGATION, width = 24, height = 24),
            right = CustomIslandSlot(text = "1", width = 24, height = 24),
        )
        val light = IslandCandidate("light", 3, IslandSlot(IslandType.FLASHLIGHT))
        val music = IslandCandidate("music", 2, IslandSlot(IslandType.MEDIA))
        val custom = IslandCandidate(island.id, 1, IslandSlot(IslandType.CUSTOM, customIslandId = island.id))
        val initialStack = IslandStack(if (outer) listOf(light, music) else listOf(light))
        val fullStack = IslandStack(listOf(light, music, custom))
        val art = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888).apply { eraseColor(Pixel.RED) }
        val track = MediaTrackInfo(title = "Track", albumArt = art, isPlaying = false)
        var show by mutableStateOf(false)
        lateinit var pill: Rect
        lateinit var musicBounds: Rect
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                orientation = if (vertical) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
            }
            CompositionLocalProvider(LocalConfiguration provides config) {
                Box(Modifier.fillMaxWidth().height(if (vertical) 260.dp else 58.dp).background(Color.White)) {
                    CompactIslandOverlay(
                        cutoutInfo = camera, mediaInfo = track, eligibleActivities = emptyList(),
                        customIslands = listOf(island), onExpand = { _, _, _ -> }, onExitStateChanged = {},
                        onCompactFrameChanged = { pill = it.bounds }, preview = true,
                        onSecondaryFrameChanged = { slot, frame -> if (slot.type == IslandType.MEDIA) musicBounds = frame.bounds },
                        visibleStack = if (show) fullStack else initialStack,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(1200)
        val initial = compose.runOnIdle { pill }
        val across = if (vertical) initial.left.toInt() until initial.right.toInt()
            else initial.top.toInt() until initial.bottom.toInt()
        val probes = when {
            vertical -> listOf(initial.top - d, initial.bottom + d)
            outer -> listOf(musicBounds.right + d)
            else -> listOf(initial.left - d, initial.right + d)
        }

        // Measure the dark connection one dp outside each shell that sprouts a bubble.
        // A separate circle sliding out from behind it cannot fill the entire cross section.
        fun capture() = compose.onRoot().captureToImage().asAndroidBitmap()
        fun artworkVisible(image: Bitmap): Boolean {
            val center = musicBounds.center
            val pixel = image.getPixel((center.x + 4f * d).toInt(), center.y.toInt())
            return Pixel.red(pixel) > 200 && Pixel.green(pixel) < 60
        }
        fun sample(): List<Float> {
            val image = capture()
            assertEquals("Camera shifted during the split", initial, pill)
            if (outer) assertTrue("The new bubble covered existing artwork", artworkVisible(image))
            return probes.map { edge ->
                val filled = across.count { x ->
                    val pixel = if (vertical) image.getPixel(x, edge.toInt()) else image.getPixel(edge.toInt(), x)
                    Pixel.red(pixel) < 100
                }
                filled.toFloat() / across.count()
            }
        }

        for (entering in listOf(true, false)) {
            compose.runOnIdle { show = entering }
            val frames = List(if (entering) 12 else 17) {
                compose.mainClock.advanceTimeBy(if (entering) 64L else 32L)
                sample()
            }
            compose.mainClock.advanceTimeBy(1100)
            assertTrue(sample().all { it == 0f })
            for (side in probes.indices) {
                val widths = frames.map { it[side] }.let { if (entering) it else it.reversed() }
                val full = widths.indexOfFirst { it > 0.85f }
                assertTrue("Missing extension: $widths", full >= 0)
                assertTrue("Missing pinch: $widths", widths.drop(full).any { it in 0.05f..0.65f })
                assertEquals(0f, widths.last(), 0f)
            }
            assertEquals("Artwork visibility", outer || entering, artworkVisible(capture()))
        }
    }
}
