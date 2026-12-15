package ca.saboor.larpdot.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.media.UpNextTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.*
import ca.saboor.larpdot.ui.overlay.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class IslandTransitionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun blurredMusicBackdropKeepsItsBoundsAndSoftensTheCenter() {
        if (!supportsRenderBlur()) return
        compose.setContent {
            Canvas(Modifier.size(137.dp, 61.dp).blurredArtwork(18.dp)) {
                drawRect(Color.Red)
                drawRect(Color.Blue, topLeft = Offset(center.x, 0f))
            }
        }
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val center = image.getPixel(image.width / 2, image.height / 2)
        assertTrue(android.graphics.Color.red(center) in 45..210)
        assertTrue(android.graphics.Color.blue(center) in 45..210)
        assertTrue(android.graphics.Color.red(image.getPixel(2, 2)) > 220)
        assertTrue(android.graphics.Color.blue(image.getPixel(image.width - 3, image.height - 3)) > 220)
    }

    @Test fun controlsGatherAtTheCenterAndRetraceTheirPathWithoutShrinking() {
        var gather by mutableFloatStateOf(0f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            IslandTextMotionBox(null, null, Modifier.size(100.dp).background(Color.Black), gather) {
                Box(Modifier.align(Alignment.TopStart).size(10.dp).islandSpread().background(Color.Red))
                Box(Modifier.align(Alignment.BottomEnd).size(10.dp).islandSpread().background(Color.Blue))
            }
        }
        for (fraction in listOf(0f, .5f, 1f, .5f, 0f)) {
            compose.runOnUiThread { gather = fraction }
            compose.mainClock.advanceTimeByFrame()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            fun sample(position: Float): Int {
                val coordinate = (position * image.width).toInt()
                return image.getPixel(coordinate, coordinate)
            }
            val center = .95f - .45f * fraction
            assertTrue(android.graphics.Color.blue(sample(center - .035f)) > 230)
            assertTrue(android.graphics.Color.blue(sample(center + .035f)) > 230)
            if (fraction < 1f) assertTrue(android.graphics.Color.red(sample(1f - center)) > 230)
            if (fraction > 0f) assertEquals(android.graphics.Color.BLACK, sample(.95f))
        }
    }

    @Test fun firstMovingFrameUsesTheVisibleEndpoint() {
        var progress by mutableFloatStateOf(1f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val motion = rememberIslandElementMotion { progress }
            val path = IslandElementPath(Offset.Zero, Offset.Zero, Offset(500f, 500f), 8f, 10f, false)
            Box(Modifier.size(90.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                @Composable fun endpoint(anchor: IslandElementAnchor, color: Color) {
                    Box(Modifier.matchParentSize().elementMotionContainer(listOf(anchor)), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(30.dp).graphicsLayer().morphingElement(anchor).background(color))
                    }
                }
                endpoint(motion.compact, Color.Red)
                endpoint(motion.expanded, Color.Blue)
                TravelingIslandElement(motion, path, Modifier.matchParentSize())
            }
        }
        compose.mainClock.advanceTimeBy(64)
        compose.runOnUiThread { progress = 0.97f }
        compose.mainClock.advanceTimeByFrame()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val pixel = image.getPixel(image.width / 2, image.height / 2)
        assertTrue("Expanded icon flashed or vanished", android.graphics.Color.blue(pixel) > 230)
    }

    @Test fun swipeKeepsMovingWhileWaitingForThePlayer() {
        var track by mutableStateOf(MediaTrackInfo(title = "First"))
        lateinit var swipe: TrackArtworkSwipe
        compose.mainClock.autoAdvance = false
        compose.setContent {
            swipe = requireNotNull(rememberTrackArtworkSwipe(track, enabled = true, slideTrackInfo = true))
        }
        compose.runOnIdle {
            swipe.measure(160)
            swipe.drag(60f)
            swipe.commit(track, direction = 1, velocity = 650f)
        }
        val start = swipe.fraction
        compose.mainClock.advanceTimeBy(96)
        assertTrue(swipe.fraction > start && swipe.fraction < 1f)
        compose.runOnUiThread { track = MediaTrackInfo(title = "Second") }
        compose.mainClock.advanceTimeBy(1600)
        compose.runOnIdle {
            assertEquals(1, swipe.trackLabelRevision)
            assertEquals(0f, swipe.fraction, 0f)
        }
    }

    @Test fun swipeDownReversalRestoresCompactContentBeforeHandoff() {
        var pull by mutableStateOf<Float?>(.12f)
        var hidden = false
        var exits = 0
        val source = CompactIslandFrame(Rect(150f, 10f, 260f, 50f))
        val island = CustomIsland(
            "swipe-down", visibility = CustomIslandVisibility.SWIPE_DOWN,
            components = listOf(CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Hello")),
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                IslandSurfaceOverlay(
                    cutoutInfo = CutoutInfo(205f, 30f, 12f, true),
                    mediaInfo = MediaTrackInfo(),
                    notificationActivity = null,
                    expandedType = IslandType.CUSTOM,
                    fromTinyDot = false,
                    isExpanded = false,
                    sourceFrame = source,
                    returnFrame = source,
                    onCollapse = {},
                    onCompactHiddenChanged = { hidden = it },
                    onExitFinished = { exits++ },
                    compactPressScale = 1f,
                    compactStretch = 0f,
                    configuredCustomIsland = island,
                    interactiveProgress = pull,
                )
            }
        }
        compose.mainClock.advanceTimeBy(64)
        assertTrue(!hidden)
        compose.runOnUiThread { pull = .72f }
        compose.mainClock.advanceTimeBy(64)
        assertTrue(hidden)
        compose.runOnUiThread { pull = .14f }
        compose.mainClock.advanceTimeBy(64)
        assertTrue(!hidden)
        assertEquals(0, exits)
        compose.runOnUiThread { pull = null }
        compose.mainClock.advanceTimeBy(1600)
        compose.runOnIdle { assertEquals(1, exits) }
    }

    @Test fun everyIslandCompletesCollapseAfterExpansion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val metrics = context.resources.displayMetrics
        val d = metrics.density
        val x = metrics.widthPixels / 2f
        val camera = CutoutInfo(x, 24f * d, 8f * d, true)
        val primary = CompactIslandFrame(Rect(x - 56 * d, 10 * d, x + 56 * d, 38 * d))
        val secondary = CompactIslandFrame(Rect(x + 85 * d, 10 * d, x + 113 * d, 38 * d), isSecondary = true)
        val art = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(0xffff00ff.toInt()) }
        val track = MediaTrackInfo(title = "Track", artist = "Artist", albumArt = art, durationMs = 120000,
            upNext = UpNextTrackInfo(title = "Next song", artist = "Artist", albumArt = art))
        val custom = CustomIsland("test", components = listOf(CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Hello")))
        val cases = listOf(IslandType.MEDIA, IslandType.FLASHLIGHT, IslandType.CUSTOM).map { it to null } +
            NotificationActivityKind.entries.map { kind ->
                IslandType.NOTIFICATION_ACTIVITY to NotificationActivityInfo(
                    "test", "android", "Example", "Recording", "In progress", kind,
                    42.takeIf { kind == NotificationActivityKind.LIVE_UPDATE }, 100, false, SystemClock.elapsedRealtime() - 12000, false, System.currentTimeMillis(),
                    null, emptyList(), notificationColor = 0xff00bb44.toInt(),
                )
            }
        var scene by mutableIntStateOf(0)
        var expanded by mutableStateOf(true)
        var exits = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    key(scene) {
                        val (type, activity) = cases[scene]
                        val source = if (scene % 2 == 0) primary else secondary
                        IslandSurfaceOverlay(
                            cutoutInfo = camera,
                            mediaInfo = if (type == IslandType.MEDIA) track else MediaTrackInfo(),
                            notificationActivity = activity,
                            expandedType = type,
                            fromTinyDot = source.isSecondary,
                            isExpanded = expanded,
                            sourceFrame = source,
                            returnFrame = source,
                            onCollapse = {},
                            onCompactHiddenChanged = {},
                            onExitFinished = { exits++ },
                            compactPressScale = 1f,
                            compactStretch = 0f,
                            configuredCustomIsland = custom.takeIf { type == IslandType.CUSTOM },
                        )
                    }
                }
            }
        }
        for (index in cases.indices) {
            compose.runOnUiThread { scene = index; expanded = true }
            compose.mainClock.advanceTimeBy(1200)
            compose.waitForIdle()
            compose.runOnUiThread { expanded = false }
            compose.mainClock.advanceTimeBy(64)
            assertEquals("Premature handoff for ${cases[index]}", index, exits)
            compose.mainClock.advanceTimeBy(1200)
            compose.waitForIdle()
            assertEquals(cases[index].toString(), index + 1, exits)
        }
    }
}
