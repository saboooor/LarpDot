package ca.saboor.larpdot.ui

import android.app.Activity
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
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
import org.junit.Assume.assumeTrue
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

    @Test fun campfireGrowsFromTheCameraDot() = checkCampfireGrowth(live = false)

    @Test fun campfireGrowsFromTheLiveIsland() = checkCampfireGrowth(live = true)

    private fun checkCampfireGrowth(live: Boolean) {
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val d = metrics.density
        val x = metrics.widthPixels / 2f
        // An asymmetric island catches a jump to the final screen center on the first pull.
        val origin = if (live) Rect(x - 80 * d, 8 * d, x + 40 * d, 36 * d)
            else Rect(x - 12 * d, 10 * d, x + 12 * d, 34 * d)
        val source = CompactIslandFrame(origin)
        val island = CustomIsland("campfire", visibility = CustomIslandVisibility.SWIPE_DOWN, showCampfire = true)
        var pull by mutableFloatStateOf(.1f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    IslandSurfaceOverlay(
                        cutoutInfo = CutoutInfo(x, 22 * d, 12 * d, true),
                        mediaInfo = MediaTrackInfo(), notificationActivity = null,
                        expandedType = IslandType.CUSTOM, fromTinyDot = false, isExpanded = false,
                        sourceFrame = source, returnFrame = source,
                        onCollapse = {}, onCompactHiddenChanged = {}, onExitFinished = {},
                        compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f,
                        configuredCustomIsland = island, interactiveProgress = pull,
                    )
                }
            }
        }
        data class Sample(val left: Int, val right: Int, val search: Rect) {
            val width get() = (right - left).toFloat()
        }
        fun edges(progress: Float): Sample {
            compose.runOnUiThread { pull = progress }
            compose.mainClock.advanceTimeBy(64)
            val frame = compose.onRoot().captureToImage().asAndroidBitmap()
            // Scan across the rounded sides. Translucent material over white cannot pass.
            val row = IntArray(frame.width)
            var left = frame.width
            var right = 0
            for (y in 0 until minOf(frame.height, (150 * d).toInt()) step 3) {
                frame.getPixels(row, 0, frame.width, 0, y, frame.width, 1)
                val start = row.indexOfFirst { android.graphics.Color.red(it) < 40 }
                if (start < 0) continue
                left = minOf(left, start)
                right = maxOf(right, row.indexOfLast { android.graphics.Color.red(it) < 40 } + 1)
            }
            assertTrue("Missing opaque shell at progress=$progress", right > left)
            // Measure the text itself. The field's larger touch padding can extend
            // above the scroll viewport when the two rows draw close together.
            val label = compose.onNodeWithText("Search apps", useUnmergedTree = true)
            return Sample(left, right, label.fetchSemanticsNode().boundsInRoot)
        }
        compose.mainClock.advanceTimeBy(160)
        val samples = listOf(.1f, .28f, .5f, .82f, 1f, .5f, .28f, .1f).map { it to edges(it) }
        val full = samples.first { it.first == 1f }.second
        assertTrue(full.width > origin.width)
        for ((progress, bounds) in samples) {
            val growth = CampfireMotion.width(progress)
            assertEquals("Left at $progress", origin.left + (full.left - origin.left) * growth, bounds.left.toFloat(), 2 * d)
            assertEquals("Right at $progress", origin.right + (full.right - origin.right) * growth, bounds.right.toFloat(), 2 * d)
            // The label's size and inset must follow the *rendered* panel, even
            // when the same pull starts with a much wider, off-center island.
            if (progress >= .28f) {
                val scale = bounds.width / full.width
                assertEquals("Search width at $progress", full.search.width * scale, bounds.search.width, 2f)
                assertEquals("Search inset at $progress", (full.search.left - full.left) * scale,
                    bounds.search.left - bounds.left, 2f)
                assertEquals("Search height at $progress", full.search.height * scale, bounds.search.height, 2f)
            }
        }
    }

    @Test fun tallCampfireBottomEdgeTracksPixelsThroughAHoldAndReversal() {
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val d = metrics.density
        val x = metrics.widthPixels / 2f
        val source = CompactIslandFrame(Rect(x - 50 * d, 8 * d, x + 50 * d, 34 * d))
        val island = CustomIsland("swipe-down", visibility = CustomIslandVisibility.SWIPE_DOWN,
            showCampfire = true, components = List(12) { CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Row $it") })
        val pull = SwipeDownPull(initialDyPx = 130 * d, triggerRangePx = 120 * d)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    IslandSurfaceOverlay(
                        cutoutInfo = CutoutInfo(x, 21 * d, 13 * d, true),
                        mediaInfo = MediaTrackInfo(), notificationActivity = null,
                        expandedType = IslandType.CUSTOM, fromTinyDot = false, isExpanded = false,
                        sourceFrame = source, returnFrame = source,
                        onCollapse = {}, onCompactHiddenChanged = {}, onExitFinished = {},
                        compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f,
                        configuredCustomIsland = island,
                        interactiveProgress = pull.progress, onPullTravelMeasured = pull::measureTravel,
                    )
                }
            }
        }
        fun assertBottom(dragDp: Float) {
            val frame = compose.onRoot().captureToImage().asAndroidBitmap()
            val edge = (frame.height - 1 downTo 0).first {
                android.graphics.Color.red(frame.getPixel(frame.width / 2, it)) < 150
            }
            assertEquals("Bottom edge after dragging $dragDp dp", 34f + dragDp, (edge + 1) / d, 2f)
        }
        compose.mainClock.advanceTimeBy(160)
        assertBottom(130f)
        for (distance in listOf(190f, 225f, 160f)) {
            compose.runOnUiThread { pull.dragTo(distance * d) }
            compose.mainClock.advanceTimeBy(32)
            assertBottom(distance)
        }
        compose.mainClock.advanceTimeBy(700)
        assertBottom(160f)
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
                    compactPressScale = ScaleFactor(1f, 1f),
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

    @Test @SdkSuppress(minSdkVersion = 31)
    fun nativeBlurTracksTheDrawableLifetime() {
        assumeTrue(hasFullBackdropBlur && isFullBackdropBlurAvailable())
        val region = BackdropBlurRegion("native")
        val mode = OverlayPreferences.BackdropBlurMode.FULL
        val backdrop = expandedBackdrop(.4f, mode, false, mode)
        var radius by mutableFloatStateOf(24f)
        compose.setContent {
            if (radius >= 0f) IslandBackdropBlur(
                region, mode, radius, backdropBlurCorners(12f, null), Modifier.size(100.dp, 64.dp),
            )
        }
        compose.waitUntil(3000) { backdrop.opacityFor(region) == .4f }
        compose.runOnIdle { radius = 0f }
        compose.waitUntil(3000) { backdrop.opacityFor(region) == 1f }
        compose.runOnIdle { radius = 20f }
        compose.waitUntil(3000) { backdrop.opacityFor(region) == .4f }
        compose.runOnIdle { radius = -1f }
        compose.waitUntil(3000) { backdrop.opacityFor(region) == 1f }
    }

    @Test @SdkSuppress(minSdkVersion = 31)
    fun musicBlurWindowsStaySizedThroughOvershootAndHideAsCollapseStarts() {
        lateinit var activity: Activity
        var host by mutableStateOf<IslandBackdropBlurHost?>(null)
        var expanded by mutableStateOf(true)
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        val blur = OverlayPreferences.backdropBlurMode.value
        val elements = OverlayPreferences.expandedElementVisibilityFlow.value
        fun backdrops() = WindowInspector.getGlobalWindowViews().mapNotNull {
            val params = it.layoutParams as? WindowManager.LayoutParams ?: return@mapNotNull null
            params.takeIf { it.title.toString().startsWith("LarpDot backdrop ") }
        }
        val sizes = mutableMapOf<String, Pair<Int, Int>>()

        compose.mainClock.autoAdvance = false
        compose.setContent {
            activity = checkNotNull(LocalActivity.current)
            val backdrop = host ?: return@setContent
            val metrics = activity.resources.displayMetrics
            val d = metrics.density
            val x = metrics.widthPixels / 2f
            val source = CompactIslandFrame(Rect(x + 65 * d, 10 * d, x + 93 * d, 38 * d), isSecondary = true)
            val track = MediaTrackInfo(title = "Playing", artist = "Artist", durationMs = 120000,
                upNext = UpNextTrackInfo(title = "Next song", artist = "Artist"))
            CompositionLocalProvider(LocalIslandBackdropBlurHost provides backdrop) {
                MaterialTheme {
                    IslandSurfaceOverlay(
                        cutoutInfo = CutoutInfo(x, 24f * d, 8f * d, true),
                        mediaInfo = track, notificationActivity = null,
                        expandedType = IslandType.MEDIA, fromTinyDot = true, isExpanded = expanded,
                        sourceFrame = source, returnFrame = source, onCollapse = {},
                        onCompactHiddenChanged = {}, onExitFinished = {},
                        compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        assumeTrue(activity.windowManager.isCrossWindowBlurEnabled)
        try {
            compose.runOnIdle {
                OverlayPreferences.setBackdropBlurMode(activity, OverlayPreferences.BackdropBlurMode.LITE)
                OverlayPreferences.setExpandedBackgroundOpacity(activity, 0.6f)
                OverlayPreferences.setExpandedElementVisibility(activity, elements.copy(upNext = true))
                host = checkNotNull(IslandBackdropBlurHost.attach(
                    activity, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL, activity.window.decorView,
                ))
            }
            // Check the actual window dimensions as the player bounces past its final size.
            repeat(25) {
                compose.mainClock.advanceTimeBy(32)
                compose.runOnIdle {
                    for (window in backdrops().filter { it.alpha > 0f }) {
                        val size = window.width to window.height
                        assertEquals(sizes.getOrPut(window.title.toString()) { size }, size)
                    }
                }
            }
            compose.runOnIdle {
                assertEquals(setOf("LarpDot backdrop EXPANDED", "LarpDot backdrop UP_NEXT"), sizes.keys)
                assertEquals(2, backdrops().count { it.alpha > 0f })
                expanded = false
            }
            compose.mainClock.advanceTimeBy(64)
            compose.onNodeWithText("Playing", useUnmergedTree = true).assertIsDisplayed()
            compose.runOnIdle {
                for (window in backdrops()) {
                    assertEquals(0f, window.alpha, 0f)
                    assertTrue(window.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
                    assertEquals(sizes[window.title.toString()], window.width to window.height)
                }
            }
        } finally {
            compose.runOnIdle { host?.close() }
            OverlayPreferences.setExpandedElementVisibility(activity, elements)
            OverlayPreferences.setExpandedBackgroundOpacity(activity, opacity)
            OverlayPreferences.setBackdropBlurMode(activity, blur)
        }
    }

    @Test fun dismissDuringSnapBackInheritsTheMovingEdgeVelocity() {
        var expanded by mutableStateOf(true)
        lateinit var motion: IslandExpansionMotion
        compose.mainClock.autoAdvance = false
        compose.setContent {
            motion = rememberIslandExpansionMotion(
                expanded = expanded, swipeDown = false, reduced = false, measured = true,
                interactiveProgress = null, pullVelocity = 0f, activity = false, backgroundOpacity = 1f,
                onCompactHidden = {}, onExitFinished = {},
            )
        }
        compose.mainClock.advanceTimeBy(1500)
        compose.runOnUiThread {
            motion.pullUp(distance = -75f, travel = 100f)
            motion.release(collapsed = false, velocity = 0f, travel = 100f)
        }
        compose.mainClock.advanceTimeBy(48)
        compose.runOnUiThread { expanded = false }
        compose.mainClock.advanceTimeByFrame()
        val caught = compose.runOnUiThread { motion.raw }
        assertTrue("The edge should be returning when dismissed, got $caught", caught in 0.26f..0.95f)
        // The collapse spring should brake the incoming motion before reversing.
        val next = List(2) {
            compose.mainClock.advanceTimeByFrame()
            compose.runOnUiThread { motion.raw }
        }
        assertTrue("Expected momentum after $caught, got $next", next.max() > caught)
        compose.mainClock.advanceTimeBy(1500)
        assertEquals(0f, compose.runOnUiThread { motion.raw }, .0001f)
    }

    @Test fun catchingAnExpandedCardDuringSnapBackPreservesItsCurrentSize() {
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val d = metrics.density
        val x = metrics.widthPixels / 2f
        val source = CompactIslandFrame(Rect(x - 45 * d, 10 * d, x + 45 * d, 38 * d))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    IslandSurfaceOverlay(
                        cutoutInfo = CutoutInfo(x, 24 * d, 14 * d, true),
                        mediaInfo = MediaTrackInfo(title = "Track", artist = "Artist"),
                        notificationActivity = null, expandedType = IslandType.MEDIA,
                        fromTinyDot = false, isExpanded = true,
                        sourceFrame = source, returnFrame = source,
                        onCollapse = {}, onCompactHiddenChanged = {}, onExitFinished = {},
                        compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f,
                    )
                }
            }
        }
        val root = compose.onRoot()
        fun width(): Float {
            val image = root.captureToImage().asAndroidBitmap()
            val y = (44 * d).toInt()
            fun inShell(i: Int) = android.graphics.Color.red(image.getPixel(i, y)) < 140
            return ((image.width - 1 downTo 0).first(::inShell) - (0 until image.width).first(::inShell) + 1) / d
        }
        compose.mainClock.advanceTimeBy(1200)
        val open = width()
        root.performTouchInput {
            down(Offset(x, 85f * d))
            moveBy(Offset(0f, -46f * d))
        }
        compose.mainClock.advanceTimeByFrame()
        root.performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(48)
        val returning = width()
        assertTrue("Expected a partial collapse, open=$open returning=$returning", returning < open - 15f)
        root.performTouchInput {
            down(Offset(x, 85f * d))
            moveBy(Offset(0f, -10f * d))
        }
        compose.mainClock.advanceTimeByFrame()
        val grabbed = width()
        root.performTouchInput { cancel() }
        assertEquals(returning, grabbed, 10f)
        compose.mainClock.advanceTimeBy(1000)
        assertEquals(open, width(), 1f)
    }

    @Test fun fullyOpenedCardReturnsDirectlyToTheNewBubblePosition() = checkDirectReturn(openingMs = 1200)

    @Test fun interruptedOpeningReturnsDirectlyToTheNewBubblePosition() = checkDirectReturn(openingMs = 112)

    private fun checkDirectReturn(openingMs: Long) {
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val d = metrics.density
        val x = metrics.widthPixels / 2f
        fun bubble(offset: Float) = CompactIslandFrame(
            Rect(x + (offset - 14) * d, 10 * d, x + (offset + 14) * d, 38 * d), isSecondary = true,
        )
        val source = bubble(88f)
        val destination = bubble(-88f)
        var expanded by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    IslandSurfaceOverlay(
                        cutoutInfo = CutoutInfo(x, 24 * d, 14 * d, true),
                        mediaInfo = MediaTrackInfo(title = "Track", artist = "Artist"),
                        notificationActivity = null, expandedType = IslandType.MEDIA,
                        fromTinyDot = true, isExpanded = expanded,
                        sourceFrame = source, returnFrame = if (expanded) source else destination,
                        onCollapse = {}, onCompactHiddenChanged = {}, onExitFinished = {},
                        compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f,
                    )
                }
            }
        }
        fun center(): Float {
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val y = (24 * d).toInt()
            fun inShell(i: Int) = android.graphics.Color.red(image.getPixel(i, y)) < 140
            val left = (0 until image.width).first(::inShell)
            val right = (image.width - 1 downTo 0).first(::inShell)
            return ((left + right + 1) / 2f - x) / d
        }
        compose.mainClock.advanceTimeBy(openingMs)
        val start = center()
        if (openingMs < 1200) assertTrue("Expected a partial opening, center=$start", start in 1f..85f)
        compose.runOnIdle { expanded = false }
        val centers = listOf(start) + List(20) {
            compose.mainClock.advanceTimeBy(32)
            center()
        }
        assertTrue("Detour toward the previous bubble $centers", centers.zipWithNext().all { (a, b) -> b <= a + 1f })
        assertEquals(-88f, centers.last(), 1f)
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
                            compactPressScale = ScaleFactor(1f, 1f),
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
            if (cases[index].first == IslandType.MEDIA) {
                compose.onNodeWithText("Next song", useUnmergedTree = true).assertIsDisplayed()
            }
            compose.runOnUiThread { expanded = false }
            compose.mainClock.advanceTimeBy(64)
            assertEquals("Premature handoff for ${cases[index]}", index, exits)
            compose.mainClock.advanceTimeBy(1200)
            compose.waitForIdle()
            assertEquals(cases[index].toString(), index + 1, exits)
        }
    }
}
