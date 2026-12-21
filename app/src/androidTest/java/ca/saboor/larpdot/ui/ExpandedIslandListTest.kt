package ca.saboor.larpdot.ui

import android.app.Activity
import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Color
import android.os.PowerManager
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.widget.RemoteViews
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.*
import ca.saboor.larpdot.test.R as TestR
import ca.saboor.larpdot.ui.overlay.ExpandedImageBackground
import ca.saboor.larpdot.ui.overlay.ExpandedIslandList
import ca.saboor.larpdot.ui.overlay.ExpandedListMorph
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import ca.saboor.larpdot.ui.overlay.expandedListWindowParams
import ca.saboor.larpdot.ui.screens.ExpandedListSettings
import ca.saboor.larpdot.ui.theme.LarpDotTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExpandedIslandListTest {
    @get:Rule val compose = createComposeRule()

    private val hide = "Hide islands until the next lock"
    private val cards = List(16) { index ->
        CustomIsland("card$index", visibility = CustomIslandVisibility.ALWAYS, components = listOf(
            CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Custom card $index"),
        ))
    }

    private fun show(ambient: Boolean, mixed: Boolean = false, maxCards: Int = 0, morph: ExpandedListMorph? = null) {
        val charge = if (mixed) glance("system_charge", "Android", "Charging", "", "", 10)
            .copy(kind = NotificationActivityKind.BATTERY_CHARGING) else null
        val media = MediaTrackInfo(title = "Fixture song", artist = "Artist")
        compose.setContent {
            LarpDotTheme(darkTheme = true) {
                if (morph != null) LaunchedEffect(morph) {
                    morph.progress.animateTo(if (ambient) 1f else 0f, tween(400))
                }
                Box(Modifier.width(360.dp).background(androidx.compose.ui.graphics.Color.Black).testTag("list-window")) {
                    val custom = active.value
                    ExpandedIslandList(
                        stack = builtInIslandSlots(
                            music = mixed, flashlight = mixed, activity = charge, shortTerms = listOfNotNull(charge),
                            customIslands = custom, deviceLocked = true, includeAllActivities = true,
                        ),
                        media = media, activities = listOfNotNull(charge), currentActivity = charge,
                        customIslands = custom, notifications = emptyMap(), policy = LockScreenNotificationPolicy(),
                        ambient = ambient, cornerRadiusPx = 72f,
                        layout = ExpandedListLayout(maxCards = maxCards, blackWithOutline = outlined.value),
                        morph = morph,
                        onDismiss = { slot, _ -> dismissed = slot.customIslandId ?: slot.activityKey ?: slot.type.name },
                    )
                }
            }
        }
    }

    private var dismissed: String? = null
    private val active = mutableStateOf(cards)
    private val outlined = mutableStateOf(false)

    private fun assertUniformCardWidth() {
        val measured = compose.onAllNodesWithTag("expanded-list-card").fetchSemanticsNodes()
        val expected = requireNotNull(measured.first().parent).size.width
        measured.forEach { assertEquals(expected, it.size.width) }
    }

    @Test fun lockListScrollsThroughMixedCardsWithoutCloseButton() {
        val narrow = cards.first().copy(main = cards.first().main.copy(autoWidth = false, width = 128))
        active.value = listOf(narrow) + cards.drop(1)
        show(ambient = false, mixed = true)
        compose.onNodeWithText("Custom card 0").assertIsDisplayed()
        assertUniformCardWidth()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(cards.lastIndex)
        compose.onNodeWithText("Custom card 15").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("media")
        compose.onNodeWithText("Fixture song").assertIsDisplayed()
        assertUniformCardWidth()
        compose.onNodeWithContentDescription(hide).assertDoesNotExist()
    }

    @Test fun lockSwipeCanBeCancelledAndDismissesOnlyTheSwipedCard() {
        show(ambient = false)
        val card = compose.onAllNodesWithTag("expanded-list-card")[1]
        card.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Dismiss").assertIsDisplayed()
        card.performTouchInput { swipeRight() }
        compose.onNodeWithText("Dismiss").assertDoesNotExist()
        compose.runOnIdle { assertNull(dismissed) }
        card.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Dismiss").performClick()
        compose.runOnIdle { assertEquals("card1", dismissed) }
    }

    @Test fun customPagesScrollBeforeRevealingDismiss() {
        val first = cards.first()
        active.value = listOf(first.copy(
            extraPages = listOf("second"),
            components = first.components + CustomIslandComponent(
                kind = CustomComponentKind.TEXT, text = "Second page", pageId = "second",
            ),
        ))
        show(ambient = false)
        val card = compose.onNodeWithTag("expanded-list-card")
        card.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Second page").assertIsDisplayed()
        compose.onNodeWithText("Dismiss").assertDoesNotExist()
        card.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Dismiss").assertIsDisplayed()
    }

    @Test fun lockScreenHasPlaybackControlsAndCanDismissThePlayer() {
        active.value = emptyList()
        show(ambient = false, mixed = true)
        compose.onNodeWithContentDescription("Play").assertExists()
        compose.onNodeWithText("Fixture song").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Dismiss").performClick()
        compose.runOnIdle { assertEquals("MEDIA", dismissed) }
    }

    @Test fun fadeFollowsScrollableEdgesAndClearsAtBothEnds() {
        val red = OverlayPreferences.IslandBackgroundColorSetting(
            mode = OverlayPreferences.IslandBackgroundColorMode.CUSTOM, rgb = 0xff0000,
        )
        active.value = cards.map { it.copy(backgroundColor = red) }
        show(ambient = false)
        val list = compose.onNode(hasScrollToIndexAction())
        fun edgeRed(top: Boolean): Int {
            val bitmap = compose.onNodeWithTag("list-window").captureToImage().asAndroidBitmap()
            return Color.red(bitmap.getPixel(bitmap.width / 2, if (top) 2 else bitmap.height - 3))
        }
        val start = edgeRed(true)
        assertTrue(start > 80)
        assertTrue(edgeRed(false) < start / 2)
        list.performScrollToIndex(3)
        assertTrue(edgeRed(true) < start / 2)
        list.performScrollToIndex(cards.lastIndex)
        assertTrue(edgeRed(false) > start / 2)
    }

    @Test fun ambientHidesButtonsAndSkipsEmptyCardsBeforeApplyingLimit() {
        val buttons = CustomIslandComponent(kind = CustomComponentKind.BUTTONS)
        active.value = listOf(cards.first().copy(components = listOf(buttons)), cards[1])
        show(ambient = true, maxCards = 1)
        compose.onNodeWithText("Custom card 1").assertIsDisplayed()
        compose.onNodeWithTag("expanded-list-card").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Dismiss").assertDoesNotExist()
        compose.runOnIdle { assertNull(dismissed) }
    }

    private fun routeNotification(color: Int): CustomNotification {
        val pkg = InstrumentationRegistry.getInstrumentation().context.packageName
        val view = RemoteViews(pkg, TestR.layout.notification_fixture).apply {
            setTextViewText(TestR.id.route, "Platform 4")
            setInt(TestR.id.route, "setBackgroundColor", color)
        }
        return CustomNotification(
            "route", pkg, "transit", "Next departure", "", 1L, emptyList(),
            visibility = Notification.VISIBILITY_PUBLIC, customContentView = view,
        )
    }

    private fun showAmbientNotification(liveActivity: Boolean) {
        compose.setContent {
            val item = route.value
            val activity = if (liveActivity) {
                glance(item.key, "Transit", item.title, "", "", item.postedAt, owner = item.packageName)
                    .copy(kind = NotificationActivityKind.LIVE_UPDATE)
            } else null
            val island = if (liveActivity) null else CustomIsland(
                id = "transit", visibility = CustomIslandVisibility.CONDITIONAL,
                condition = CustomIslandCondition.NOTIFICATION,
                notificationRule = CustomNotificationRule(packageName = item.packageName),
                components = listOf(CustomIslandComponent(kind = CustomComponentKind.NOTIFICATION_CONTENT)),
            )
            LarpDotTheme(darkTheme = true) {
                ExpandedIslandList(
                    stack = builtInIslandSlots(
                        false, false, activity, emptyList(), custom = island, matchingNotification = true,
                        deviceLocked = true, includeAllActivities = true,
                    ),
                    media = MediaTrackInfo(), activities = listOfNotNull(activity), currentActivity = activity,
                    customIslands = listOfNotNull(island), notifications = mapOf(item.key to item),
                    policy = LockScreenNotificationPolicy(showNotifications = true),
                    ambient = true, cornerRadiusPx = 50f, layout = ExpandedListLayout(),
                )
            }
        }
    }

    private val route by lazy { mutableStateOf(routeNotification(Color.MAGENTA)) }

    private fun assertAmbientRoute(color: Int) {
        // Only the 48dp body should remain. The app's button would add another 48dp.
        val body = compose.onNodeWithContentDescription("Notification content")
            .assertIsDisplayed().assertHasNoClickAction().assertHeightIsEqualTo(48.dp)
        val image = body.captureToImage().asAndroidBitmap()
        assertEquals(color, image.getPixel(image.width / 4, image.height / 2))
    }

    @Test fun ambientCustomIslandRendersRemoteLayoutUpdatesAndFallsBackToText() {
        showAmbientNotification(liveActivity = false)
        assertAmbientRoute(Color.MAGENTA)
        compose.runOnIdle { route.value = routeNotification(Color.BLUE) }
        assertAmbientRoute(Color.BLUE)
        compose.runOnIdle { route.value = route.value.copy(customContentView = null, text = "Boarding now") }
        compose.onNodeWithText("Next departure\nBoarding now").assertIsDisplayed()
        compose.runOnIdle { route.value = route.value.copy(visibility = Notification.VISIBILITY_PRIVATE) }
        compose.onNodeWithText("Boarding now", substring = true).assertDoesNotExist()
    }

    @Test fun ambientLiveActivityIncludesTheCustomBodyOnlyWhenAllowed() {
        showAmbientNotification(liveActivity = true)
        assertAmbientRoute(Color.MAGENTA)
        compose.runOnIdle { route.value = route.value.copy(visibility = Notification.VISIBILITY_PRIVATE) }
        compose.onNodeWithContentDescription("Notification content").assertDoesNotExist()
    }

    @Test fun ambientKeepsMusicAndFlashlightWithoutTheirButtons() {
        active.value = emptyList()
        show(ambient = true, mixed = true)
        compose.onNodeWithText("Fixture song").assertExists()
        compose.onNodeWithContentDescription("Play").assertDoesNotExist()
        compose.onNodeWithContentDescription("Turn on flashlight").assertDoesNotExist()
        compose.onNodeWithContentDescription("Turn On").assertDoesNotExist()
    }

    @Test fun shortCardsKeepArtworkAtTheTopEdge() {
        val art = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val styles = listOf(
            OverlayPreferences.ExpandedBackgroundStyle.FULL_BACKGROUND,
            OverlayPreferences.ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND,
        )
        compose.setContent {
            Column {
                styles.forEach { style ->
                    ExpandedImageBackground(art, style, modifier = Modifier.size(260.dp, 80.dp).testTag(style.name))
                }
            }
        }
        styles.forEach { style ->
            val bitmap = compose.onNodeWithTag(style.name).captureToImage().asAndroidBitmap()
            val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 32)
            assertTrue("$style should cover the top edge", Color.red(pixel) - Color.green(pixel) > 80)
        }
    }

    @Test fun lockListResizesGraduallyWhenCardsArrive() {
        compose.mainClock.autoAdvance = false
        active.value = cards.take(1)
        show(ambient = false)
        compose.mainClock.advanceTimeBy(1000)
        fun height() = compose.onNodeWithTag("list-window").fetchSemanticsNode().size.height
        val initial = height()
        compose.runOnIdle { active.value = cards.take(3) }
        compose.mainClock.advanceTimeBy(80)
        val during = height()
        compose.mainClock.advanceTimeBy(1000)
        val final = height()
        assertTrue("Expected smooth growth: $initial -> $during -> $final", during in (initial + 1) until final)
    }

    @Test fun ambientTransitionMovesAndResizesTheViewportTogether() {
        val density = compose.density.density
        fun bounds(layout: ExpandedListLayout) = layout.bounds((360 * density).toInt(), (480 * density).toInt(), density)
        val lock = bounds(ExpandedListLayout(topPercent = 7, heightPercent = 40))
        val aod = bounds(ExpandedListLayout(
            anchorBottom = true, bottomPercent = 8, heightPercent = 60, widthPercent = 80, horizontalPercent = 100,
        ))
        compose.mainClock.autoAdvance = false
        show(ambient = true, morph = ExpandedListMorph(lock, aod, false, true, 0f))
        fun viewport() = compose.onAllNodesWithTag("expanded-list-card").fetchSemanticsNodes()
            .map { it.boundsInRoot }.filterNot { it.isEmpty }.let { it.first().copy(bottom = it.last().bottom) }
        val start = viewport()
        compose.mainClock.advanceTimeBy(140)
        val middle = viewport()
        compose.mainClock.advanceTimeBy(500)
        val end = viewport()
        assertTrue(start.left < middle.left && middle.left < end.left)
        assertTrue(start.top < middle.top && middle.top < end.top)
        assertTrue(start.width > middle.width && middle.width > end.width)
        assertTrue(start.height < middle.height && middle.height < end.height)
        assertEquals(lock.height.toFloat(), start.height, 1f)
        assertEquals(aod.height - 8 * density, end.height, 2f)
    }

    @Test fun shortListDoesNotOvershootWhenTheAnchorChangesOnSleep() {
        assertDirectPath(ambient = true)
    }

    @Test fun shortListDoesNotOvershootWhenTheAnchorChangesOnWake() {
        assertDirectPath(ambient = false)
    }

    @Test fun reversingMidwayKeepsTheVisiblePositionWithDifferentBottomAnchoredCardCounts() {
        val density = compose.density.density
        val lock = ExpandedListLayout(anchorBottom = true, bottomPercent = 30, heightPercent = 60)
        val aod = ExpandedListLayout(anchorBottom = true, bottomPercent = 10, heightPercent = 60, maxCards = 1)
        fun bounds(layout: ExpandedListLayout) = layout.bounds((360 * density).toInt(), (480 * density).toInt(), density)
        val morph = ExpandedListMorph(bounds(lock), bounds(aod), true, true, 0f, bounds(lock).height)
        val ambient = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val items = active.value
            ExpandedIslandList(
                stack = builtInIslandSlots(false, false, null, emptyList(), customIslands = items),
                media = MediaTrackInfo(), activities = emptyList(), currentActivity = null, customIslands = items,
                notifications = emptyMap(), policy = LockScreenNotificationPolicy(), cornerRadiusPx = 72f,
                ambient = ambient.value, layout = if (ambient.value) aod else lock, morph = morph,
            )
        }
        fun firstTop() = compose.onAllNodesWithTag("expanded-list-card")
            .fetchSemanticsNodes().first().boundsInRoot.top
        compose.runOnIdle { runBlocking { morph.progress.snapTo(0.45f) } }
        compose.mainClock.advanceTimeByFrame()
        val before = firstTop()
        compose.runOnIdle { ambient.value = false }
        compose.mainClock.advanceTimeByFrame()
        assertEquals("First wake frame lost the height of the ambient row", before, firstTop(), 1f)
        compose.runOnIdle { runBlocking { morph.progress.snapTo(0.25f) } }
        compose.mainClock.advanceTimeByFrame()
        val returning = firstTop()
        assertTrue(returning < before)
        compose.runOnIdle { ambient.value = true }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(returning, firstTop(), 1f)
    }

    @Test fun smallerAmbientListStartsAtTheVisibleTopOfTheLockStack() {
        val density = compose.density.density
        fun bounds(layout: ExpandedListLayout) = layout.bounds((360 * density).toInt(), (480 * density).toInt(), density)
        val lock = bounds(ExpandedListLayout(anchorBottom = true, heightPercent = 60))
        val aod = bounds(ExpandedListLayout(topPercent = 65))
        val height = (180 * density).toInt()
        val morph = ExpandedListMorph(lock, aod, true, false, 0f, sourceHeight = height)
        compose.mainClock.autoAdvance = false
        show(ambient = true, maxCards = 1, morph = morph)
        val first = compose.onNodeWithTag("expanded-list-card").fetchSemanticsNode().boundsInRoot
        assertEquals((lock.top + lock.height - height - morph.area.top).toFloat(), first.top, 1f)
    }

    private fun assertDirectPath(ambient: Boolean) {
        val density = compose.density.density
        fun bounds(layout: ExpandedListLayout) = layout.bounds((360 * density).toInt(), (480 * density).toInt(), density)
        val lock = bounds(ExpandedListLayout(topPercent = 30, heightPercent = 60))
        val aod = bounds(ExpandedListLayout(anchorBottom = true, bottomPercent = 56, heightPercent = 18))
        val morph = ExpandedListMorph(lock, aod, false, true, if (ambient) 0f else 1f)
        compose.mainClock.autoAdvance = false
        active.value = cards.take(1)
        show(ambient = ambient, morph = morph)
        val positions = List(30) {
            val y = compose.onNodeWithTag("expanded-list-card").fetchSemanticsNode().boundsInRoot.top
            compose.mainClock.advanceTimeByFrame()
            y
        }
        val ascending = positions.first() < positions.last()
        assertTrue("Expected intermediate positions: $positions", positions.distinct().size > 5)
        assertTrue("Card reversed during the transition: $positions", positions.zipWithNext().all { (a, b) ->
            if (ascending) a <= b else a >= b
        })
    }

    @Test @SdkSuppress(minSdkVersion = 34)
    fun windowManagerDoesNotAnimateOverTheListMotion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        val lock = ExpandedListLayout().bounds(1080, 2400, 3f)
        val aod = ExpandedListLayout(topPercent = 62).bounds(1080, 2400, 3f)
        val morph = ExpandedListMorph(lock, aod, false, false, 0f)
        for (ambient in listOf(false, true)) {
            assertFalse(expandedListWindowParams(context, type, ambient).canPlayMoveAnimation())
            assertFalse(expandedListWindowParams(context, type, ambient, morph).canPlayMoveAnimation())
        }
    }

    @Test fun limitFollowsPriorityAsIslandsDisappear() {
        show(ambient = false, maxCards = 2)
        compose.onNodeWithText("Custom card 1").assertIsDisplayed()
        compose.onNodeWithText("Custom card 2").assertDoesNotExist()
        compose.runOnIdle { active.value = cards.drop(1) }
        compose.onNodeWithText("Custom card 2").assertIsDisplayed()
        compose.onNodeWithText("Custom card 3").assertDoesNotExist()
    }

    @Test fun previewDragAndCardLimitOnlyChangeTheSelectedDisplay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val lock = OverlayPreferences.getExpandedListLayout(context, false)
        val ambient = OverlayPreferences.getExpandedListLayout(context, true)
        try {
            OverlayPreferences.setExpandedListLayout(context, false, ExpandedListLayout(maxCards = 3))
            compose.setContent {
                LarpDotTheme { Column { ExpandedListSettings(ExpandedIslandListMode.BOTH) } }
            }
            compose.onNodeWithContentDescription("Decrease Maximum islands").performClick()
            compose.onNodeWithContentDescription("Island list position preview").performTouchInput { swipeDown() }
            val changed = OverlayPreferences.getExpandedListLayout(context, false)
            assertEquals(2, changed.maxCards)
            assertTrue(changed.topPercent > 21)
            compose.onNodeWithText("Black background with outline").assertDoesNotExist()
            compose.onNodeWithText("AOD layout").performClick()
            compose.onNodeWithText("Reset layout").performClick()
            compose.onNodeWithText("Black background with outline").assertIsDisplayed()
            compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).performClick()
            assertTrue(OverlayPreferences.getExpandedListLayout(context, true).blackWithOutline)
            compose.onNodeWithText("Bottom").performClick()
            compose.onNodeWithText("Distance from bottom").assertIsDisplayed()
            compose.onNodeWithContentDescription("Island list position preview").performTouchInput { swipeUp() }
            val anchored = OverlayPreferences.getExpandedListLayout(context, true)
            assertTrue(anchored.anchorBottom)
            assertTrue(anchored.bottomPercent > ExpandedListLayout().bottomPercent)
            assertEquals(changed, OverlayPreferences.getExpandedListLayout(context, false))
            val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            val params = expandedListWindowParams(context, type, ambient = true)
            assertEquals(Gravity.BOTTOM, params.gravity and Gravity.VERTICAL_GRAVITY_MASK)
            assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, params.height)
            val top = expandedListWindowParams(context, type, ambient = false)
            assertEquals(Gravity.TOP, top.gravity and Gravity.VERTICAL_GRAVITY_MASK)
            compose.onNodeWithText("Top").performClick()
            compose.onNodeWithText("Distance from top").assertIsDisplayed()
            compose.onNodeWithText("Bottom").performClick()
            assertEquals(anchored, OverlayPreferences.getExpandedListLayout(context, true))
            compose.onNodeWithText("Reset layout").performClick()
            assertEquals(changed, OverlayPreferences.getExpandedListLayout(context, false))
            assertEquals(ExpandedListLayout(), OverlayPreferences.getExpandedListLayout(context, true))
        } finally {
            OverlayPreferences.setExpandedListLayout(context, false, lock)
            OverlayPreferences.setExpandedListLayout(context, true, ambient)
        }
    }

    @Test fun lastActiveIslandFadesWhileItsControlsAreAlreadyGone() {
        compose.mainClock.autoAdvance = false
        val red = OverlayPreferences.IslandBackgroundColorSetting(
            mode = OverlayPreferences.IslandBackgroundColorMode.CUSTOM, rgb = 0xff0000,
        )
        active.value = listOf(cards.first().copy(backgroundColor = red))
        show(ambient = false)
        compose.mainClock.advanceTimeBy(1000)
        fun redChannel(): Int {
            val bitmap = compose.onNodeWithTag("list-window").captureToImage().asAndroidBitmap()
            return Color.red(bitmap.getPixel(bitmap.width / 2, bitmap.height / 4))
        }
        val before = redChannel()
        compose.runOnIdle { active.value = emptyList() }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("Custom card 0").assertDoesNotExist()
        val during = redChannel()
        assertTrue("Expected a partial fade from $before, got $during", during in 1 until before)
        compose.mainClock.advanceTimeBy(1000)
        compose.onNode(hasScrollToIndexAction()).assertDoesNotExist()
        assertEquals(0, compose.onNodeWithTag("list-window").fetchSemanticsNode().size.height)
    }

    @Test fun removingLastActiveIslandLeavesNoOverlayControls() {
        show(ambient = false)
        compose.runOnIdle { active.value = cards.drop(1) }
        compose.onNodeWithText("Custom card 0").assertDoesNotExist()
        compose.onNodeWithText("Custom card 1").assertIsDisplayed()
        compose.runOnIdle { active.value = emptyList() }
        compose.onNodeWithContentDescription(hide).assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).assertDoesNotExist()
    }

    @Test fun lockListOpacityTracksBlurSelectionAndPowerMode() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val power = context.getSystemService(PowerManager::class.java)
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        val blur = OverlayPreferences.backdropBlurMode.value
        try {
            OverlayPreferences.setExpandedBackgroundOpacity(context, .25f)
            active.value = listOf(cards.first().copy(backgroundColor = OverlayPreferences.IslandBackgroundColorSetting(
                mode = OverlayPreferences.IslandBackgroundColorMode.CUSTOM, rgb = 0xff0000,
            )))
            show(ambient = false)
            val card = compose.onNodeWithTag("expanded-list-card")
            for (mode in OverlayPreferences.BackdropBlurMode.entries) {
                compose.runOnIdle { OverlayPreferences.setBackdropBlurMode(context, mode) }
                val image = card.captureToImage().asAndroidBitmap()
                val pixel = image.getPixel(image.width / 2, image.height / 6)
                // Full blur clears the window behind the tint. Compare over the same
                // black backing whether the capture kept alpha or already composited it.
                val redOnBlack = Color.red(pixel) * Color.alpha(pixel) / 255f
                val opaque = power.isPowerSaveMode && mode != OverlayPreferences.BackdropBlurMode.OFF
                assertEquals("${mode.label} pixel=${pixel.toUInt().toString(16)}", if (opaque) 255f else 64f, redOnBlack, 2f)
                assertEquals(.25f, OverlayPreferences.expandedBackgroundOpacity.value, 0f)
            }
        } finally {
            OverlayPreferences.setExpandedBackgroundOpacity(context, opacity)
            OverlayPreferences.setBackdropBlurMode(context, blur)
        }
    }

    @Test fun ambientIgnoresTransparencyAndCanReplaceCardColorWithBlackAndAnOutline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        val tint = OverlayPreferences.tintIslandOutlineFlow.value
        try {
            OverlayPreferences.setExpandedBackgroundOpacity(context, .25f)
            OverlayPreferences.setTintIslandOutlineEnabled(context, false)
            active.value = listOf(cards.first().copy(backgroundColor = OverlayPreferences.IslandBackgroundColorSetting(
                mode = OverlayPreferences.IslandBackgroundColorMode.CUSTOM, rgb = 0xff0000,
            )))
            show(ambient = true)
            val card = compose.onNodeWithTag("expanded-list-card")
            fun sample(): Int {
                val bitmap = card.captureToImage().asAndroidBitmap()
                return bitmap.getPixel(bitmap.width / 2, bitmap.height / 6)
            }
            assertEquals(Color.RED, sample())
            compose.runOnIdle { outlined.value = true }
            assertEquals(Color.BLACK, sample())
            // The shared minimized outline is drawn just outside the card.
            val window = compose.onNodeWithTag("list-window")
            val bitmap = window.captureToImage().asAndroidBitmap()
            val bounds = card.fetchSemanticsNode().boundsInRoot
            val origin = window.fetchSemanticsNode().boundsInRoot
            val center = (bounds.center.x - origin.left).toInt()
            val top = (bounds.top - origin.top).toInt()
            assertTrue((0 until top).any { Color.red(bitmap.getPixel(center, it)) > 10 })
        } finally {
            OverlayPreferences.setExpandedBackgroundOpacity(context, opacity)
            OverlayPreferences.setTintIslandOutlineEnabled(context, tint)
        }
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    fun switchingBetweenLockAndAmbientUpdatesTheAttachedWindowImmediately() {
        lateinit var activity: Activity
        compose.setContent { activity = checkNotNull(LocalActivity.current) }
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
        val controller = compose.runOnIdle { IslandOverlayViewController(activity, type) }
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        fun panel() = WindowInspector.getGlobalWindowViews().single {
            (it.layoutParams as? WindowManager.LayoutParams)?.type == type
        }
        try {
            val initial = compose.runOnIdle {
                OverlayPreferences.setExpandedBackgroundOpacity(activity, 1f)
                controller.show(OverlayPresentation.LOCK_LIST)
                panel()
            }
            compose.runOnIdle {
                controller.show(OverlayPresentation.AMBIENT_LIST)
                assertSame(initial, panel())
                assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, initial.importantForAccessibility)
                val params = initial.layoutParams as WindowManager.LayoutParams
                assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
            }
            compose.runOnIdle {
                controller.show(OverlayPresentation.LOCK_LIST)
                assertSame(initial, panel())
                assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, initial.importantForAccessibility)
                val params = initial.layoutParams as WindowManager.LayoutParams
                assertEquals(0, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                controller.destroy()
                assertFalse(initial.isAttachedToWindow)
            }
        } finally {
            compose.runOnIdle { controller.destroy() }
            OverlayPreferences.setExpandedBackgroundOpacity(activity, opacity)
        }
    }

    @Test @SdkSuppress(minSdkVersion = 31)
    fun powerButtonKeepsTheBlurredListAttachedAndNeverRestoresAHiddenList() {
        lateinit var activity: Activity
        compose.setContent { activity = checkNotNull(LocalActivity.current) }
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
        val host = OverlayHostCoordinator()
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        val blur = OverlayPreferences.backdropBlurMode.value
        val lock = OverlayPreferences.getExpandedListLayout(activity, false)
        val aod = OverlayPreferences.getExpandedListLayout(activity, true)
        fun panel() = WindowInspector.getGlobalWindowViews().singleOrNull {
            (it.layoutParams as? WindowManager.LayoutParams)?.type == type &&
                (it is ComposeView || it is ViewGroup && it.descendants.any { child -> child is ComposeView })
        }
        fun pendingDisplay() = runBlocking {
            val request = OverlayVisibilityPolicy.request(
                true, false, true, Display.STATE_ON, ExpandedIslandListMode.BOTH, secure = true,
            )
            host.hide(pendingDisplayState = request.pendingDisplayState)
        }
        try {
            val initial = compose.runOnIdle {
                OverlayPreferences.setExpandedBackgroundOpacity(activity, 0.6f)
                OverlayPreferences.setBackdropBlurMode(activity, OverlayPreferences.BackdropBlurMode.LITE)
                OverlayPreferences.setExpandedListLayout(activity, false, ExpandedListLayout(maxCards = 1))
                OverlayPreferences.setExpandedListLayout(activity, true, ExpandedListLayout(topPercent = 60))
                host.attach(activity, type)
                runBlocking { host.show(OverlayPresentation.LOCK_LIST) }
                checkNotNull(panel())
            }
            compose.runOnIdle {
                pendingDisplay()
                assertSame(initial, panel())
                val params = initial.layoutParams as WindowManager.LayoutParams
                assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
                assertTrue(params.height > 0)
            }
            compose.runOnIdle {
                runBlocking { host.show(OverlayPresentation.AMBIENT_LIST) }
                pendingDisplay()
                assertSame(initial, panel())
                runBlocking { host.show(OverlayPresentation.LOCK_LIST) }
                assertSame(initial, panel())
            }
            compose.runOnIdle {
                runBlocking { host.hide(immediate = true) }
                pendingDisplay()
                assertNull(panel())
                assertFalse(initial.isAttachedToWindow)
            }
        } finally {
            compose.runOnIdle { host.destroy() }
            OverlayPreferences.setExpandedListLayout(activity, false, lock)
            OverlayPreferences.setExpandedListLayout(activity, true, aod)
            OverlayPreferences.setBackdropBlurMode(activity, blur)
            OverlayPreferences.setExpandedBackgroundOpacity(activity, opacity)
        }
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    fun hideReleasesInputBeforeDetachingAndCanReverseOnTheSameWindow() {
        lateinit var activity: Activity
        compose.setContent { activity = checkNotNull(LocalActivity.current) }
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
        val host = OverlayHostCoordinator()
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        val id = checkNotNull(CustomIslandStore.create())
        fun panel() = WindowInspector.getGlobalWindowViews().single {
            (it.layoutParams as? WindowManager.LayoutParams)?.type == type
        }
        fun View.touchable() = (layoutParams as WindowManager.LayoutParams).flags and
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE == 0
        try {
            CustomIslandStore.editComponents(id) { cards.first().components }
            CustomIslandStore.setVisibility(id, CustomIslandVisibility.ALWAYS)
            CustomIslandStore.setIslandActive(id, true)
            val initial = compose.runOnIdle {
                OverlayPreferences.setExpandedBackgroundOpacity(activity, 1f)
                host.attach(activity, type)
                runBlocking { host.show(OverlayPresentation.LOCK_LIST) }
                panel()
            }
            compose.runOnIdle {
                assertTrue(initial.height > 0 && initial.touchable())
                val exit = scope.launch { host.onShadeOpening() }
                assertTrue(exit.isActive && initial.isAttachedToWindow)
                assertFalse(initial.touchable())
                assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, initial.importantForAccessibility)
                exit.cancel()
                runBlocking { host.show(OverlayPresentation.LOCK_LIST) }
                assertSame(initial, panel())
                assertTrue(initial.touchable())
                assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, initial.importantForAccessibility)
            }
            val hide = compose.runOnIdle {
                scope.launch { host.hide() }.also {
                    assertTrue(it.isActive && initial.isAttachedToWindow)
                    assertFalse(initial.touchable())
                }
            }
            compose.waitUntil(timeoutMillis = 2000) { hide.isCompleted }
            compose.runOnIdle { assertFalse(initial.isAttachedToWindow) }
        } finally {
            scope.cancel()
            compose.runOnIdle { host.destroy() }
            CustomIslandStore.remove(id)
            OverlayPreferences.setExpandedBackgroundOpacity(activity, opacity)
        }
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    fun reversingTheTransitionRestoresTheBoundedInteractiveLockWindow() {
        lateinit var activity: Activity
        compose.setContent { activity = checkNotNull(LocalActivity.current) }
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
        val controller = compose.runOnIdle { IslandOverlayViewController(activity, type) }
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        val lock = OverlayPreferences.getExpandedListLayout(activity, false)
        val aod = OverlayPreferences.getExpandedListLayout(activity, true)
        fun params() = WindowInspector.getGlobalWindowViews().mapNotNull { it.layoutParams as? WindowManager.LayoutParams }
            .single { it.type == type }
        try {
            compose.mainClock.autoAdvance = false
            compose.runOnIdle {
                OverlayPreferences.setExpandedBackgroundOpacity(activity, 1f)
                OverlayPreferences.setExpandedListLayout(activity, false, ExpandedListLayout(topPercent = 10, heightPercent = 40))
                OverlayPreferences.setExpandedListLayout(activity, true, ExpandedListLayout(anchorBottom = true, heightPercent = 60))
                controller.show(OverlayPresentation.LOCK_LIST)
            }
            compose.mainClock.advanceTimeBy(800)
            compose.runOnIdle {
                controller.show(OverlayPresentation.AMBIENT_LIST)
                assertTrue(params().height > 0)
                assertTrue(params().flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
            }
            compose.mainClock.advanceTimeBy(100)
            compose.runOnIdle { controller.show(OverlayPresentation.LOCK_LIST) }
            compose.mainClock.advanceTimeBy(1000)
            compose.runOnIdle {
                assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, params().height)
                assertEquals(0, params().flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                assertEquals(expandedListWindowParams(activity, type, false).y, params().y)
                controller.show(OverlayPresentation.AMBIENT_LIST)
            }
            compose.mainClock.advanceTimeBy(1000)
            compose.runOnIdle {
                assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, params().height)
                assertEquals(Gravity.BOTTOM, params().gravity and Gravity.VERTICAL_GRAVITY_MASK)
                assertTrue(params().flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
            }
        } finally {
            compose.runOnIdle { controller.destroy() }
            OverlayPreferences.setExpandedListLayout(activity, false, lock)
            OverlayPreferences.setExpandedListLayout(activity, true, aod)
            OverlayPreferences.setExpandedBackgroundOpacity(activity, opacity)
        }
    }

    @Test fun ambientIsOpaqueAndDoesNotTakeInputOrKeepTheScreenAwake() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        val params = expandedListWindowParams(context, type, ambient = true)
        val lock = expandedListWindowParams(context, type, ambient = false)
        assertEquals(1f, params.alpha, 0f)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertEquals(0, params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        assertEquals(0, lock.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        show(ambient = true)
        assertUniformCardWidth()
        compose.onNodeWithText("Custom card 0").assertIsDisplayed()
        compose.onNodeWithContentDescription(hide).assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).assertDoesNotExist()
    }
}
