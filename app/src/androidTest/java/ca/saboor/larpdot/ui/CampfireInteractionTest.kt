package ca.saboor.larpdot.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.rememberPagerState
import ca.saboor.larpdot.ui.overlay.islandSideSwipe
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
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
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.IslandType
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
        compose.onNodeWithText("Campfire").assertIsDisplayed()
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
        compose.onNodeWithText("Campfire").assertIsDisplayed()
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
        compose.onNodeWithText("Campfire").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Page 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("Weather").assertIsDisplayed().performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(1, dismissRequests) }
        compose.onNodeWithText("Weather").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(1, dismissRequests) }
        compose.onNodeWithText("Page 1 of 2").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next page").performClick()
        compose.onNodeWithText("Weather").assertIsDisplayed()
        compose.onNodeWithContentDescription("Previous page").performClick()
        compose.onNodeWithText("Campfire").assertIsDisplayed()
    }

    @Test fun opensActiveIslandAndFiltersInstalledApps() {
        val slot = IslandSlot(IslandType.FLASHLIGHT)
        var opened: IslandSlot? = null
        var keyboard = false
        compose.setContent {
            MaterialTheme {
                Campfire(Modifier, interactive = true, keyboardFocus = { keyboard = it },
                    slots = listOf(slot), onSlot = { opened = it })
            }
        }
        compose.onNodeWithText("Flashlight").performClick()
        compose.runOnIdle { assertEquals(slot, opened) }
        compose.onNodeWithContentDescription("Search apps").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("nonexistent-app-854371")
        compose.waitUntil(8_000) { compose.onAllNodesWithText("No matching apps").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { assertTrue(keyboard) }
        compose.onNodeWithContentDescription("Done").performClick()
        compose.runOnIdle { assertFalse(keyboard) }
    }
}
