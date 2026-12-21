package ca.saboor.larpdot.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.rememberPagerState
import ca.saboor.larpdot.ui.overlay.islandSideSwipe
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import ca.saboor.larpdot.ui.overlay.CustomIslandPages
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.CustomComponentKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandComponent
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.ui.components.CustomIslandPreview
import ca.saboor.larpdot.ui.overlay.ExpandedCustomIslandContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.saboor.larpdot.ui.overlay.Campfire
import ca.saboor.larpdot.ui.overlay.CampfireScene
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@androidx.compose.runtime.Composable
internal fun CampfireTestOverlay(island: CustomIsland, onLaunch: () -> Unit = {}, onFocus: (Boolean) -> Unit = {},
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {}) {
    val x = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics.widthPixels / 2f
    ca.saboor.larpdot.ui.overlay.IslandSurfaceOverlay(
        cutoutInfo = CutoutInfo(x, 32f, 16f, true),
        mediaInfo = ca.saboor.larpdot.media.MediaTrackInfo(), notificationActivity = null,
        expandedType = ca.saboor.larpdot.ui.overlay.IslandType.CUSTOM, fromTinyDot = false, isExpanded = true,
        sourceFrame = ca.saboor.larpdot.ui.overlay.CompactIslandFrame(androidx.compose.ui.geometry.Rect(x - 16, 16f, x + 16, 48f)),
        returnFrame = null, onCollapse = onLaunch, onCompactHiddenChanged = {}, onExitFinished = {},
        compactPressScale = ScaleFactor(1f, 1f), compactStretch = 1f, configuredCustomIsland = island,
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
            compose.runOnIdle { padding.intValue = 18 }
            val after = search.getUnclippedBoundsInRoot()
            assertEquals(18f, (after.left - before.left).value, 1f)
            assertEquals(18f, (after.top - before.top).value, 1f)
        }
    }

    @Test fun previewPlacesClockBesideCameraAndLeavesSearchUnfocused() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        var focusRequested = false
        compose.setContent {
            MaterialTheme {
                Campfire(Modifier.width(320.dp), interactive = false, preview = true, keyboardFocus = { focusRequested = it },
                    cameraX = 160.dp, cameraSpan = 32.dp, cameraBottom = 38.dp)
            }
        }
        val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date())
        val clock = compose.onNodeWithText(time).getUnclippedBoundsInRoot()
        assertTrue(clock.right <= 144.dp && clock.top < 38.dp)
        val date = android.text.format.DateFormat.getLongDateFormat(context).format(java.util.Date())
        val dateBounds = compose.onNodeWithText(date).getUnclippedBoundsInRoot()
        assertEquals(clock.top.value, (84.dp - dateBounds.bottom).value, 1f)
        val search = compose.onNodeWithText("Search apps")
        assertTrue(search.getUnclippedBoundsInRoot().top >= clock.bottom)
        compose.onAllNodes(isFocused()).assertCountEquals(0)
        assertFalse(focusRequested)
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
        compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("nonexistent-app-854371")
        compose.waitUntil(8_000) { compose.onAllNodesWithText("No matching apps").fetchSemanticsNodes().isNotEmpty() }
        field.assertIsFocused()
        compose.onNodeWithText("Trail notes").assertDoesNotExist()
        compose.onNodeWithContentDescription("Page 1 of 2").assertDoesNotExist()
        val result = compose.onNodeWithText("No matching apps").assertIsDisplayed()
        val resultBounds = result.fetchSemanticsNode().boundsInRoot
        assertTrue(resultBounds.top > field.fetchSemanticsNode().boundsInRoot.bottom)
        compose.runOnIdle {
            assertTrue(keyboard)
            assertTrue("Result must be inside the overlay touch bounds", bounds.contains(resultBounds.center))
        }
        field.performTextReplacement("LarpD")
        compose.waitUntil(8_000) { compose.onAllNodesWithText("LarpDot").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("LarpDot").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithText("Search apps").assertIsDisplayed()
        compose.onNodeWithText("No matching apps").assertDoesNotExist()
        compose.onNodeWithText("Trail notes").assertExists()
        compose.onNodeWithContentDescription("Page 1 of 2").assertExists()
        field.assertIsFocused()
    }
    @Test fun tappingDetachedResultLaunchesApp() = verifySearchLaunch(useKeyboard = false)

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
