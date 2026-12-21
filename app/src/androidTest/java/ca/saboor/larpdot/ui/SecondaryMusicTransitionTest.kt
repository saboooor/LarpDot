package ca.saboor.larpdot.ui

import android.graphics.Bitmap
import android.graphics.Color as Pixel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.CompactIslandFrame
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.IslandCandidate
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.IslandStack
import ca.saboor.larpdot.ui.overlay.IslandPressFeedback
import ca.saboor.larpdot.ui.overlay.IslandSurfaceOverlay
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.expandedMusicBounce
import ca.saboor.larpdot.ui.overlay.rememberIslandPressFeedback
import ca.saboor.larpdot.ui.overlay.rememberMusicIslandScale
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SecondaryMusicTransitionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun yarisOnlyChangesHeightWhilePlayingAndMotionIsAllowed() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val oldPulse = OverlayPreferences.isPulseEntireIslandEnabled(context)
        val oldAmount = OverlayPreferences.getPulseAmount(context)
        val song = MediaTrackInfo(title = "Why’s this dealer?", isPlaying = true)
        var track by mutableStateOf(song)
        var reduced by mutableStateOf(false)
        var scale: (() -> ScaleFactor)? = null
        compose.mainClock.autoAdvance = false
        try {
            OverlayPreferences.setPulseEntireIslandEnabled(context, false)
            OverlayPreferences.setPulseAmount(context, 1f)
            compose.setContent {
                CompositionLocalProvider(LocalIslandReducedMotion provides reduced) {
                    scale = rememberMusicIslandScale(track, active = true)
                    Box(Modifier.size(200.dp).expandedMusicBounce(track).testTag("player"))
                }
            }
            val times = mutableListOf<Long>()
            val samples = List(64) {
                compose.mainClock.advanceTimeByFrame()
                times += compose.mainClock.currentTime
                compose.runOnIdle {
                    val frame = requireNotNull(scale).invoke()
                    assertEquals(1f, frame.scaleX, 0f)
                    frame.scaleY
                }
            }
            assertEquals(0.70f, samples.min(), 0.002f)
            assertEquals(1f, samples.max(), 0.001f)
            // At 135 BPM successive contractions are 444 ms apart.
            val beats = samples.indices.filter { it > 0 && samples[it - 1] >= 0.85f && samples[it] < 0.85f }
            assertTrue(beats.size >= 2)
            assertEquals(444f, (times[beats[1]] - times[beats[0]]).toFloat(), 16f)

            val player = compose.onNodeWithTag("player")
            fun height(): Float {
                val bounds = player.fetchSemanticsNode().boundsInRoot
                assertEquals(with(compose.density) { 200.dp.roundToPx().toFloat() }, bounds.width, 0.01f)
                return bounds.height
            }
            player.performTouchInput { down(center) }
            compose.mainClock.advanceTimeByFrame()
            val heldHeight = height()
            repeat(5) {
                compose.mainClock.advanceTimeBy(64)
                assertEquals(heldHeight, height(), 0.01f)
            }
            player.performTouchInput { up() }
            val heights = List(16) {
                compose.mainClock.advanceTimeBy(32)
                height()
            }
            assertEquals(0.91f, heights.min() / heights.max(), 0.01f)
            fun assertStopped() {
                compose.mainClock.advanceTimeBy(64)
                compose.runOnIdle { assertNull(scale) }
            }
            compose.runOnIdle { track = song.copy(isPlaying = false) }
            assertStopped()
            compose.runOnIdle { track = song.copy(title = "Another track") }
            assertStopped()
            compose.runOnIdle {
                track = song
                reduced = true
            }
            assertStopped()
        } finally {
            OverlayPreferences.setPulseEntireIslandEnabled(context, oldPulse)
            OverlayPreferences.setPulseAmount(context, oldAmount)
        }
    }

    @Test fun holdTakesOverTheCurrentBeatAndReleasesItAfterwards() {
        var beat by mutableFloatStateOf(1.035f)
        lateinit var press: IslandPressFeedback
        compose.mainClock.autoAdvance = false
        compose.setContent {
            press = rememberIslandPressFeedback(
                identity = IslandType.MEDIA, pressedScale = 1.22f, pressDurationMs = 1000,
                idlePulseScale = { ScaleFactor(beat, beat) },
            )
            Box(Modifier.size(40.dp).then(press.modifier))
        }
        compose.onRoot().performTouchInput { down(center) }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle {
            val held = press.renderedScale()
            assertTrue(held.scaleX >= 1.035f)
            assertEquals(held.scaleX, held.scaleY, 0f)
            beat = 1f
            assertEquals(held, press.renderedScale())
        }
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1200)
        compose.runOnIdle {
            beat = 1.02f
            assertEquals(ScaleFactor(beat, beat), press.renderedScale())
        }
    }

    @Test fun compactGlowSettingWorksEvenOverFullBleedArtwork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val metrics = context.resources.displayMetrics
        val d = metrics.density
        val camera = CutoutInfo(metrics.widthPixels / 2f, 24f * d, 14f * d, true)
        val stack = IslandStack(listOf(
            IslandCandidate("light", 2, IslandSlot(IslandType.FLASHLIGHT)),
            IslandCandidate("music", 1, IslandSlot(IslandType.MEDIA)),
        ))
        val art = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(Pixel.BLACK) }
        val track = MediaTrackInfo(
            title = "Track", albumArt = art, isPlaying = true,
            artworkColors = MediaTrackInfo().artworkColors.copy(primary = Color.Green),
        )
        val oldStyle = OverlayPreferences.getMinimizedAlbumArtStyle(context)
        val oldGlow = OverlayPreferences.isShowMinimizedDominantColorGlowEnabled(context)
        lateinit var bubble: Rect
        compose.mainClock.autoAdvance = false
        try {
            OverlayPreferences.setMinimizedAlbumArtStyle(context, OverlayPreferences.AlbumArtStyle.FULL_BACKGROUND)
            OverlayPreferences.setShowMinimizedDominantColorGlowEnabled(context, true)
            compose.setContent {
                MaterialTheme {
                    CompactIslandOverlay(
                        cutoutInfo = camera, mediaInfo = track, visibleStack = stack, eligibleActivities = emptyList(),
                        onExpand = { _, _, _ -> }, onExitStateChanged = {}, preview = true,
                        onSecondaryFrameChanged = { _, frame -> bubble = frame.bounds },
                    )
                }
            }
            compose.mainClock.advanceTimeBy(1200)
            fun green() = Pixel.green(compose.onRoot().captureToImage().asAndroidBitmap().getPixel(
                (bubble.right - 3 * d).toInt(), bubble.center.y.toInt(),
            ))
            val lit = green()
            compose.runOnIdle { OverlayPreferences.setShowMinimizedDominantColorGlowEnabled(context, false) }
            compose.mainClock.advanceTimeBy(100)
            assertTrue("Full-bleed art covered the accent", lit > green() + 15)
        } finally {
            OverlayPreferences.setMinimizedAlbumArtStyle(context, oldStyle)
            OverlayPreferences.setShowMinimizedDominantColorGlowEnabled(context, oldGlow)
        }
    }

    @Test fun heldDotKeepsArtworkCenteredAndGlowFollowsTheOpeningShell() {
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val d = metrics.density
        val x = metrics.widthPixels / 2f
        val camera = CutoutInfo(x, 24f * d, 14f * d, true)
        val source = CompactIslandFrame(Rect(x + 65 * d, 10 * d, x + 93 * d, 38 * d), isSecondary = true)
        val art = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(Pixel.MAGENTA) }
        val track = MediaTrackInfo(
            title = "Track", artist = "Artist", albumArt = art, isPlaying = true,
            artworkColors = MediaTrackInfo().artworkColors.copy(primary = Color.Green),
        )
        var progress by mutableFloatStateOf(0f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    IslandSurfaceOverlay(
                        cutoutInfo = camera, mediaInfo = track, notificationActivity = null,
                        expandedType = IslandType.MEDIA, fromTinyDot = true, isExpanded = true,
                        sourceFrame = source, returnFrame = source, onCollapse = {},
                        onCompactHiddenChanged = {}, onExitFinished = {},
                        compactPressScale = ScaleFactor(1.22f, 1.22f), compactStretch = 0f, interactiveProgress = progress,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(64)
        var startGlowEdge = -1
        var previousCenter = source.bounds.center.x
        for (fraction in listOf(0f, 0.16f, 0.3f, 0.5f, 0.75f, 0.95f, 1f)) {
            compose.runOnUiThread { progress = fraction }
            compose.mainClock.advanceTimeByFrame()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val row = IntArray(image.width)
            var left = image.width
            var right = -1
            var glowEdge = -1
            for (y in 0 until minOf(image.height, (d * 250).toInt())) {
                image.getPixels(row, 0, row.size, 0, y, row.size, 1)
                for ((i, pixel) in row.withIndex()) {
                    if (Pixel.red(pixel) > 195 && Pixel.blue(pixel) > 195 && Pixel.green(pixel) < 60) {
                        left = minOf(left, i)
                        right = maxOf(right, i)
                    }
                    if (Pixel.green(pixel) - Pixel.red(pixel) > 15) glowEdge = maxOf(glowEdge, i)
                }
            }
            assertTrue("Artwork missing at $fraction", right >= left)
            val center = (left + right + 1) / 2f
            if (fraction == 0f) {
                assertEquals(source.bounds.center.x, center, d)
                assertTrue("Missing accent on the held dot", glowEdge > right)
                startGlowEdge = glowEdge
            } else if (fraction == 0.16f) {
                assertTrue("Glow stayed at the compact bounds", glowEdge > startGlowEdge + 2 * d)
            }
            assertTrue("Artwork moved right at $fraction", center <= previousCenter + 1.5f * d)
            previousCenter = center
        }
    }
}
