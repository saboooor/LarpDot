package ca.saboor.larpdot.ui

import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.CustomComponentKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandComponent
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.ui.components.CustomIslandPreview
import ca.saboor.larpdot.ui.overlay.CampfireApp
import ca.saboor.larpdot.ui.overlay.CampfireAppSearch
import ca.saboor.larpdot.ui.overlay.CampfireLayout
import ca.saboor.larpdot.ui.overlay.CampfireMotion
import ca.saboor.larpdot.ui.overlay.CampfireScene
import ca.saboor.larpdot.ui.overlay.CampfireSearchResults
import ca.saboor.larpdot.ui.overlay.CustomIslandPages
import ca.saboor.larpdot.ui.overlay.ExpandedCustomIslandContent
import ca.saboor.larpdot.ui.overlay.campfireResultSpace
import ca.saboor.larpdot.ui.overlay.islandSideSwipe
import ca.saboor.larpdot.ui.overlay.rememberCampfireSearchProgress
import ca.saboor.larpdot.ui.overlay.rememberCustomExpandedWidths
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import android.graphics.Color as Pixel

private val cameraCenterY = 24.dp
private val cameraRadius = 14.dp

@androidx.compose.runtime.Composable
internal fun CampfireTestOverlay(island: CustomIsland, onLaunch: () -> Unit = {}, onFocus: (Boolean) -> Unit = {},
    pull: Float? = null, onBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {}) {
    val x = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics.widthPixels / 2f
    val y = with(LocalDensity.current) { cameraCenterY.toPx() }
    val radius = with(LocalDensity.current) { cameraRadius.toPx() }
    ca.saboor.larpdot.ui.overlay.IslandSurfaceOverlay(
        cutoutInfo = CutoutInfo(x, y, radius, true),
        mediaInfo = ca.saboor.larpdot.media.MediaTrackInfo(), notificationActivity = null,
        expandedType = ca.saboor.larpdot.ui.overlay.IslandType.CUSTOM, fromTinyDot = false,
        isExpanded = pull == null, interactiveProgress = pull,
        sourceFrame = ca.saboor.larpdot.ui.overlay.CompactIslandFrame(Rect(Offset(x, y), radius)),
        returnFrame = null, onCollapse = onLaunch, onCompactHiddenChanged = {}, onExitFinished = {},
        compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f, configuredCustomIsland = island,
        onRequestKeyboardFocus = onFocus, onExpandedBoundsChanged = onBounds,
    )
}

@RunWith(AndroidJUnit4::class)
class CampfireInteractionTest {
    @get:Rule val compose = createComposeRule()

    private val island = CustomIsland(
        id = "swipe-down", visibility = CustomIslandVisibility.SWIPE_DOWN, showCampfire = true,
        components = listOf(CustomIslandComponent(id = "note", kind = CustomComponentKind.TEXT, text = "Trail notes")),
    )

    @Test fun liveIslandScrollsToComponentsBelowCampfire() {
        compose.setContent {
            MaterialTheme {
                ExpandedCustomIslandContent(island, 24.dp, true, Modifier.heightIn(max = 165.dp))
            }
        }
        compose.onNodeWithText("Search apps").assertIsDisplayed()
        compose.onNodeWithText("Trail notes").performScrollTo().assertIsDisplayed()
    }

    @Test fun editorLetsYouSelectComponentsBelowCampfire() {
        var selected: String? = null
        compose.setContent {
            MaterialTheme {
                CustomIslandPreview(island, CutoutInfo(180f, 24f, 12f, true), null, null,
                    onSelectComponent = { selected = it }, onAddComponent = {}, onSelect = {})
            }
        }
        compose.onNodeWithText("Search apps").assertIsDisplayed()
        compose.onNodeWithText("Trail notes").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("note", selected) }
    }

    @Test fun swipeDownIslandPagesTrackSwipesAndKeepCampfireOnFirstPage() {
        val paged = island.copy(extraPages = listOf("details"), components = island.components +
            CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Weather", pageId = "details"))
        var dismissRequests = 0
        compose.setContent {
            MaterialTheme {
                val pager = rememberPagerState { paged.pageIds.size }
                Box(Modifier.islandSideSwipe(paged.id,
                    onSwipeLeft = if (pager.settledPage == pager.pageCount - 1) ({ dismissRequests++ }) else null,
                    onSwipeRight = null, prioritizeOverVerticalScroll = true, passUnsupportedDirection = true)) {
                    ExpandedCustomIslandContent(paged, 24.dp, true, Modifier.heightIn(max = 350.dp), pagerState = pager)
                }
            }
        }
        compose.onNodeWithText("Trail notes").performTouchInput { swipeLeft() }
        compose.onNodeWithContentDescription("Page 2 of 2").assertIsSelected()
        compose.onNodeWithText("Weather").assertIsDisplayed().performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(1, dismissRequests) }
        compose.onNodeWithText("Weather").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(1, dismissRequests) }
        compose.onNodeWithContentDescription("Page 1 of 2").assertIsSelected()
        compose.onNodeWithContentDescription("Page 2 of 2").performClick()
        compose.onNodeWithText("Weather").assertIsDisplayed()
        compose.onNodeWithContentDescription("Page 1 of 2").performClick()
        compose.onNodeWithText("Search apps").assertIsDisplayed()
    }

    @Test fun pageHeightTracksHeldSwipeAndReversesBeforeRelease() {
        val pages = island.copy(extraPages = listOf("short"))
        compose.setContent {
            Box(Modifier.width(260.dp).testTag("paged island")) {
                CustomIslandPages(pages, interactive = true, pagerState = null) { id, _ ->
                    Spacer(Modifier.height(if (id.isEmpty()) 200.dp else 80.dp))
                }
            }
        }
        val panel = compose.onNodeWithTag("paged island")
        fun height() = panel.getUnclippedBoundsInRoot().let { it.bottom - it.top }
        val tall = height()
        panel.performTouchInput {
            down(Offset(width * .85f, 30f))
            moveBy(Offset(-width * .16f, 0f))
            moveBy(Offset(-width * .30f, 0f))
        }
        val midway = height()
        assertTrue("Height while held: $midway (started at $tall)", midway < tall - 20.dp && midway > tall - 100.dp)
        panel.performTouchInput { moveBy(Offset(width * .17f, 0f)) }
        assertTrue(height() > midway + 10.dp)
        panel.performTouchInput { cancel() }

        compose.onNodeWithContentDescription("Page 2 of 2").performClick()
        compose.onNodeWithContentDescription("Page 2 of 2").assertIsSelected()
        val short = height()
        panel.performTouchInput {
            down(Offset(width * .15f, 30f))
            moveBy(Offset(width * .16f, 0f))
            moveBy(Offset(width * .30f, 0f))
        }
        assertTrue(height() > short + 20.dp && height() < tall - 10.dp)
        panel.performTouchInput { up() }
    }

    @Test fun campfireAnimatesOverTheIslandColorAndHonorsReducedMotion() {
        val reduced = mutableStateOf(false)
        val scene = compose.onNodeWithTag("fire")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalIslandReducedMotion provides reduced.value) {
                CampfireScene(Modifier.size(150.dp, 84.dp).background(Color.Magenta).testTag("fire"))
            }
        }
        fun frame() = scene.captureToImage().asAndroidBitmap()
        compose.mainClock.advanceTimeBy(100)
        val first = frame()
        assertEquals(android.graphics.Color.MAGENTA, first.getPixel(first.width / 2, first.height - 1))
        compose.mainClock.advanceTimeBy(450)
        assertFalse(first.sameAs(frame()))
        compose.runOnUiThread { reduced.value = true }
        compose.mainClock.advanceTimeBy(64)
        val still = frame()
        compose.mainClock.advanceTimeBy(450)
        assertTrue(still.sameAs(frame()))
    }

    @Test fun campfireRespectsLayoutPaddingInOverlayAndPreview() {
        val padding = mutableIntStateOf(0)
        val preview = mutableStateOf(false)
        compose.setContent {
            val configured = island.copy(main = island.main.copy(paddingX = padding.intValue, paddingY = padding.intValue))
            MaterialTheme {
                if (preview.value) {
                    CustomIslandPreview(configured, CutoutInfo(180f, 24f, 12f, true), null, null,
                        onSelectComponent = {}, onAddComponent = {}, onSelect = {})
                } else {
                    ExpandedCustomIslandContent(configured, 0.dp, false, Modifier.width(320.dp))
                }
            }
        }
        for (inPreview in listOf(false, true)) {
            compose.runOnIdle { preview.value = inPreview; padding.intValue = 0 }
            val search = compose.onNodeWithText("Search apps")
            val before = search.getUnclippedBoundsInRoot()
            compose.runOnIdle { padding.intValue = 8 }
            val standard = search.getUnclippedBoundsInRoot()
            // The preview includes the lens. With no cutout, keep the normal top margin.
            assertEquals(if (inPreview) 0f else 8f, (standard.top - before.top).value, 1f)
            compose.runOnIdle { padding.intValue = 18 }
            val after = search.getUnclippedBoundsInRoot()
            assertEquals(18f, (after.left - before.left).value, 1f)
            assertEquals(10f, (after.top - standard.top).value, 1f)
        }
    }

    @Test fun searchIsTransparentAtTheTopAndTheFireIsCenteredBelowIt() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        var focusRequested = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp).background(Color.Magenta).testTag("overview")) {
                    CampfireLayout(true, 32.dp, interactive = false, preview = true,
                        keyboardFocus = { focusRequested = it }, slot = island.main) { }
                }
            }
        }
        val now = java.util.Date()
        compose.onNodeWithText(android.text.format.DateFormat.getTimeFormat(context).format(now)).assertDoesNotExist()
        compose.onNodeWithText(android.text.format.DateFormat.getLongDateFormat(context).format(now)).assertDoesNotExist()
        val search = compose.onNodeWithText("Search apps", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals("Label should begin immediately below the lens", 32f, search.top.value, 1f)
        val frame = compose.onNodeWithTag("overview").captureToImage().asAndroidBitmap()
        val row = with(compose.density) { ((search.top + search.bottom) / 2).roundToPx() }
        assertEquals(android.graphics.Color.MAGENTA, frame.getPixel(frame.width * 4 / 5, row))
        val start = with(compose.density) { search.bottom.roundToPx() }
        val bottom = with(compose.density) { 170.dp.roundToPx() }
        val center = (start until minOf(bottom, frame.height)).count {
            val pixel = frame.getPixel(frame.width / 2, it)
            android.graphics.Color.red(pixel) > 200 && android.graphics.Color.green(pixel) > 60 &&
                android.graphics.Color.blue(pixel) < 180
        }
        assertTrue("Expected a centered flame under the search field", center > 5)
        compose.onAllNodes(isFocused()).assertCountEquals(0)
        assertFalse(focusRequested)
    }

    @Test fun typingSoftensOnlyTheArtworkAndClearingRestoresIt() {
        val query = mutableStateOf("")
        val reduced = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalIslandStill provides true, LocalIslandReducedMotion provides reduced.value) {
                    Box(Modifier.width(320.dp).background(Color.Black).testTag("header")) {
                        // Drive the query directly so the system keyboard's window
                        // animation cannot interfere with these frame captures.
                        CampfireLayout(true, 28.dp, interactive = false, slot = island.main,
                            search = CampfireAppSearch(query.value, {}, emptyList(),
                                launch = {}, showAppInfo = {},
                                progress = rememberCampfireSearchProgress(query.value.isNotBlank()))) {}
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val line = compose.onNodeWithText("Search apps", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val header = compose.onNodeWithTag("header")
        // A fade alone scales the brightest pixel and the sharpest edge equally.
        // Compare their ratio to check for actual defocus in the flame.
        data class Scene(val height: Int, val peak: Int, val edge: Int)
        fun scene(text: String, millis: Long = 500): Scene {
            compose.runOnUiThread { query.value = text }
            compose.mainClock.advanceTimeBy(millis)
            val frame = header.captureToImage().asAndroidBitmap()
            val radius = with(compose.density) { 32.dp.roundToPx() }
            val row = IntArray(2 * radius)
            var peak = 0
            var edge = 0
            for (y in line.bottom.toInt() until frame.height) {
                frame.getPixels(row, 0, row.size, frame.width / 2 - radius, y, row.size, 1)
                var previous = 0
                for (pixel in row) {
                    val warmth = Pixel.red(pixel) - Pixel.blue(pixel)
                    peak = maxOf(peak, warmth)
                    edge = maxOf(edge, abs(warmth - previous))
                    previous = warmth
                }
            }
            return Scene(frame.height, peak, edge)
        }
        val clear = scene("")
        assertTrue("Missing flame for an empty query ($clear)", clear.peak > 100)
        // A space replaces the placeholder with a clear button. Compare the
        // same field contents across motion modes for pixel-exact assertions.
        val blank = scene(" ")
        assertEquals(clear.height, blank.height)
        assertTrue("Missing flame for a blank query ($blank)", blank.peak > 100)
        assertEquals(clear, scene(""))
        val mid = scene("M", 96)
        assertTrue("Expected a gradual transition from $clear to $mid", mid.peak in 1 until clear.peak)
        if (Build.VERSION.SDK_INT >= 31) {
            assertTrue("Expected the edges to soften from $clear to $mid", mid.edge * clear.peak < clear.edge * mid.peak)
        }
        val hidden = scene("Ma")
        assertEquals(0, hidden.peak)
        assertTrue("Scene should release its space", hidden.height < clear.height)
        assertTrue("Height must follow the blur without waiting for it", mid.height in (hidden.height + 1) until clear.height)
        val restoring = scene("", 96)
        assertTrue("Clearing should bring the fire back gradually", restoring.peak in 1 until clear.peak)
        assertTrue("Clearing should restore space gradually", restoring.height in (hidden.height + 1) until clear.height)
        val caught = scene("M", 16)
        assertTrue("Reversing must catch the visible frame", caught.height in (hidden.height + 1) until clear.height)
        assertEquals(hidden, scene("Maps"))
        assertEquals(clear, scene(""))
        compose.runOnUiThread { reduced.value = true }
        assertEquals(hidden, scene("Maps", 48))
        assertEquals(blank, scene(" ", 48))
        assertEquals(clear, scene("", 48))
    }

    @Test fun campfireUsesTheAvailableWidthAndRespectsManualSizes() {
        var widths = emptyList<Float>()
        compose.setContent {
            val manual = island.copy(main = island.main.copy(autoWidth = false, width = 220, paddingX = 8))
            widths = listOf(
                rememberCustomExpandedWidths(island, 412.dp, 32.dp).card.value,
                rememberCustomExpandedWidths(island, 276.dp, 32.dp, preview = true).card.value,
                rememberCustomExpandedWidths(manual, 412.dp, 32.dp).card.value,
                rememberCustomExpandedWidths(manual, 200.dp, 32.dp).card.value,
            )
        }
        compose.runOnIdle { assertEquals(listOf(412f, 276f, 236f, 200f), widths) }
    }

    @Test fun searchFollowsThePullAndWaitsForCommitBeforeRequestingFocus() {
        val pull = mutableStateOf<Float?>(.5f)
        var requested = false
        compose.setContent {
            CompositionLocalProvider(LocalIslandReducedMotion provides false) {
                MaterialTheme {
                    CampfireTestOverlay(island, onFocus = { if (it) requested = true }, pull = pull.value)
                }
            }
        }
        val search = compose.onNodeWithText("Search apps")
        val halfway = search.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { pull.value = .85f }
        val almostOpen = search.fetchSemanticsNode().boundsInRoot
        // The top stays at the lens while the field grows down with the island.
        val lensBottom = with(compose.density) { (cameraCenterY + cameraRadius).toPx() }
        assertEquals(lensBottom, halfway.top, 1f)
        assertEquals(lensBottom, almostOpen.top, 1f)
        assertTrue(almostOpen.bottom > halfway.bottom)
        assertTrue(almostOpen.width > halfway.width)
        compose.runOnIdle { pull.value = 0f }
        compose.runOnIdle { pull.value = .5f }
        assertEquals(halfway, search.fetchSemanticsNode().boundsInRoot)
        compose.onAllNodes(isFocused()).assertCountEquals(0)
        compose.runOnIdle {
            assertFalse(requested)
            pull.value = null
        }
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle { assertTrue(requested) }
    }

    @Test fun customContentGrowsWhenTheCampfireOverviewIsOff() {
        val pull = mutableStateOf<Float?>(.5f)
        var cardWidth = 0f
        compose.setContent {
            CompositionLocalProvider(LocalIslandReducedMotion provides false) {
                MaterialTheme {
                    CampfireTestOverlay(island.copy(showCampfire = false), pull = pull.value, onBounds = { cardWidth = it.width })
                }
            }
        }
        compose.onNodeWithText("Search apps").assertDoesNotExist()
        val note = compose.onNodeWithText("Trail notes")
        val midway = note.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.width
        compose.runOnIdle { pull.value = null }
        val full = note.fetchSemanticsNode().boundsInRoot.width
        val diameter = with(compose.density) { 2 * cameraRadius.toPx() }
        assertTrue(cardWidth > diameter)
        val midwayWidth = diameter + (cardWidth - diameter) * CampfireMotion.width(.5f)
        assertEquals(full * midwayWidth / cardWidth, midway, 2f)
    }

    @Test fun reducedMotionWaitsForReleaseAndShowsTheWholeCard() {
        val pull = mutableStateOf<Float?>(.75f)
        compose.setContent {
            CompositionLocalProvider(LocalIslandReducedMotion provides true) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        CampfireTestOverlay(island, pull = pull.value)
                    }
                }
            }
        }
        fun panelColor(): Int {
            val frame = compose.onRoot().captureToImage().asAndroidBitmap()
            val y = with(compose.density) { 52.dp.roundToPx() }
            return android.graphics.Color.red(frame.getPixel(frame.width / 2, y))
        }
        assertEquals(255, panelColor())
        compose.runOnIdle { pull.value = null }
        compose.onNodeWithText("Search apps").assertIsDisplayed()
        assertTrue(panelColor() < 80)
    }

    @Test fun swipingUpOnAShortFeedCollapsesInsteadOfScrollingInPlace() {
        var collapses = 0
        compose.setContent {
            MaterialTheme {
                CampfireTestOverlay(island.copy(extraPages = listOf("second")), onLaunch = { collapses++ })
            }
        }
        val note = compose.onNodeWithText("Trail notes").assertIsDisplayed()
        val field = compose.onNode(hasSetTextAction())
        val opened = field.fetchSemanticsNode().boundsInRoot
        note.performTouchInput {
            down(center)
            moveBy(Offset(0f, -22.dp.toPx()))
            moveBy(Offset(0f, -30.dp.toPx()))
        }
        compose.runOnIdle { assertEquals(0, collapses) }
        val dragged = field.fetchSemanticsNode().boundsInRoot
        assertEquals(opened.top, dragged.top, 1f)
        assertTrue("Search should shrink during the drag from $opened to $dragged",
            dragged.bottom < opened.bottom && dragged.width < opened.width)
        note.performTouchInput { up() }
        compose.runOnIdle { assertEquals(1, collapses) }
    }

    @Test fun holdingASearchResultOpensAppInfoWithoutLaunchingTheApp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val launcher = checkNotNull(context.getSystemService(LauncherApps::class.java))
        val activity = launcher.getActivityList(context.packageName, Process.myUserHandle()).first()
        val app = CampfireApp(activity, "Demo", "Demo", "")
        val launches = mutableListOf<CampfireApp>()
        val details = mutableListOf<CampfireApp>()
        val enabled = mutableStateOf(true)
        val search = CampfireAppSearch("Demo", {}, listOf(app),
            launch = launches::add, showAppInfo = details::add, progress = mutableStateOf(1f))
        compose.setContent { MaterialTheme { CampfireSearchResults(search, enabled = enabled.value) } }

        val result = compose.onNodeWithText("Demo")
        assertEquals("App info", result.fetchSemanticsNode().config[SemanticsActions.OnLongClick].label)
        result.performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals(listOf(app), details)
            assertTrue(launches.isEmpty())
        }
        result.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(listOf(app), launches)
            assertEquals(1, details.size)
            enabled.value = false
        }
        result.assertIsNotEnabled()
    }

    @Test fun searchIsReadyOnOpenAndClearingRestoresTheOverview() {
        var keyboard = false
        var bounds = androidx.compose.ui.geometry.Rect.Zero
        compose.setContent {
            MaterialTheme {
                CampfireTestOverlay(island.copy(extraPages = listOf("second")), onFocus = { keyboard = it }, onBounds = { bounds = it })
            }
        }
        val field = compose.onNode(hasSetTextAction())
        compose.onNodeWithText("Trail notes").assertExists()
        compose.onNodeWithContentDescription("Page 1 of 2").assertExists()
        compose.onNodeWithText("Campfire").assertDoesNotExist()
        compose.onNodeWithText("Battery").assertDoesNotExist()
        compose.onNodeWithText("Active islands").assertDoesNotExist()
        val fieldBounds = field.assertIsFocused().fetchSemanticsNode().boundsInRoot
        assertTrue("Small search target ($fieldBounds)", fieldBounds.height >= with(compose.density) { 48.dp.roundToPx() })
        val input = field.captureToImage().asAndroidBitmap()
        // Focus must not reintroduce the grey capsule behind the field.
        assertEquals(android.graphics.Color.BLACK, input.getPixel(input.width * 4 / 5, input.height / 2))
        field.performTextInput("nonexistent-app-854371")
        compose.waitUntil(8_000) { compose.onAllNodesWithText("No matching apps").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(fieldBounds, field.assertIsFocused().fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText("Trail notes").assertDoesNotExist()
        compose.onNodeWithContentDescription("Page 1 of 2").assertDoesNotExist()
        val result = compose.onNodeWithText("No matching apps").assertIsDisplayed()
        val resultBounds = result.fetchSemanticsNode().boundsInRoot
        val gap = resultBounds.top - field.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("Search results must move up under the field", gap > 0f && gap < with(compose.density) { 60.dp.toPx() })
        compose.runOnIdle {
            assertTrue(keyboard)
            assertTrue("Result must be inside the overlay touch bounds", bounds.contains(resultBounds.center))
        }
        field.performTextReplacement("ld")
        compose.waitUntil(8_000) { compose.onAllNodesWithText("LarpDot").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("LarpDot").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear search").performTouchInput { click() }
        compose.onNodeWithText("Search apps").assertIsDisplayed()
        compose.onNodeWithText("No matching apps").assertDoesNotExist()
        compose.onNodeWithText("Trail notes").assertExists()
        compose.onNodeWithContentDescription("Page 1 of 2").assertExists()
        assertEquals(fieldBounds, field.assertIsFocused().fetchSemanticsNode().boundsInRoot)
    }
    @Test fun tappingDetachedResultLaunchesApp() = verifySearchLaunch(useKeyboard = false)

    @Test fun movingKeyboardCapsTheResultsWithoutMovingTheirTop() {
        val keyboardTop = mutableIntStateOf(400)
        val above = mutableStateOf(false)
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                Spacer(Modifier.testTag("results")
                    .campfireResultSpace(above.value, 70.dp, 50.dp) { keyboardTop.intValue.dp.roundToPx() }
                    .size(width = 120.dp, height = 206.dp))
            }
        }
        val results = compose.onNodeWithTag("results")
        val top = results.getUnclippedBoundsInRoot().top
        fun assertSpace(keyboardY: Int, expectedHeight: Float) {
            compose.runOnIdle { keyboardTop.intValue = keyboardY }
            val bounds = results.getUnclippedBoundsInRoot()
            assertEquals(top, bounds.top)
            assertEquals(expectedHeight, (bounds.bottom - top).value, 1f)
        }
        assertSpace(400, 206f)
        assertSpace(220, 92f)
        assertSpace(142, 14f)
        assertSpace(115, 0f)
        assertSpace(220, 92f)
        compose.runOnIdle { above.value = true }
        assertSpace(400, 62f)
    }

    @Test fun firstResultTracksTheHeaderOnAClearAndImmediateRetype() {
        compose.setContent {
            MaterialTheme { CampfireTestOverlay(island.copy(extraPages = listOf("second"))) }
        }
        val field = compose.onNode(hasSetTextAction()).assertIsFocused()
        val fixed = field.getUnclippedBoundsInRoot()
        val text = "nonexistent-app-854371"
        field.performTextInput(text)
        compose.waitUntil(8_000) { compose.onAllNodesWithText("No matching apps").fetchSemanticsNodes().isNotEmpty() }
        val result = compose.onNodeWithText("No matching apps").assertIsDisplayed()
        val resting = result.getUnclippedBoundsInRoot().top.value
        compose.mainClock.autoAdvance = false
        fun sample(ms: Long): Float {
            compose.mainClock.advanceTimeBy(ms)
            assertEquals(fixed, field.assertIsFocused().getUnclippedBoundsInRoot())
            return result.getUnclippedBoundsInRoot().top.value
        }
        field.performTextClearance()
        val early = sample(64)
        val reversing = sample(48)
        assertTrue("Results must follow the returning fire", early > resting && reversing > early)
        field.performTextInput(text)
        val caught = sample(16)
        assertTrue("Retyping must keep the moving result", caught >= reversing - 1f)
        val returning = sample(112)
        assertTrue("Result should return once without jumping", returning in resting..caught)
        assertEquals(resting, sample(650), 1f)
    }

    @Test fun keyboardGoLaunchesFirstDetachedResult() = verifySearchLaunch(useKeyboard = true)

    private fun verifySearchLaunch(useKeyboard: Boolean) {
        val launched = java.util.concurrent.atomic.AtomicBoolean(false)
        compose.setContent { MaterialTheme { CampfireTestOverlay(island, onLaunch = { launched.set(true) }) } }
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("LarpD")
        compose.waitUntil(8_000) { compose.onAllNodesWithText("LarpDot").fetchSemanticsNodes().isNotEmpty() }
        if (useKeyboard) field.performImeAction()
        else compose.onNodeWithText("LarpDot").performTouchInput { click() }
        compose.waitUntil(5_000) { launched.get() }
    }

}
