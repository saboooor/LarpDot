package ca.saboor.larpdot.ui

import android.app.Activity
import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.*
import ca.saboor.larpdot.test.R as TestR
import ca.saboor.larpdot.ui.overlay.BackdropBlurRegion
import ca.saboor.larpdot.ui.overlay.IslandBackdropBlurHost
import ca.saboor.larpdot.ui.overlay.LocalIslandBackdropBlurHost
import ca.saboor.larpdot.ui.overlay.expandedBackdrop
import ca.saboor.larpdot.ui.overlay.ExpandedImageBackground
import ca.saboor.larpdot.ui.overlay.DEFAULT_ISLAND_PRIORITY_ORDER
import ca.saboor.larpdot.ui.overlay.ExpandedIslandList
import ca.saboor.larpdot.ui.overlay.ExpandedListMorph
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import ca.saboor.larpdot.ui.overlay.expandedListWindowParams
import ca.saboor.larpdot.ui.overlay.excludeFingerprint
import ca.saboor.larpdot.ui.screens.ExpandedListSettings
import ca.saboor.larpdot.ui.screens.MiscScreen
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

    private fun show(
        ambient: Boolean, mixed: Boolean = false, maxCards: Int = 0, morph: ExpandedListMorph? = null,
        musicFirst: Boolean = false,
    ) {
        val charge = if (mixed) glance("system_charge", "Android", "Charging", "", "", 10)
            .copy(kind = NotificationActivityKind.BATTERY_CHARGING) else null
        val media = MediaTrackInfo(title = "Fixture song", artist = "Artist", durationMs = 180_000)
        compose.setContent {
            LarpDotTheme(darkTheme = true) {
                if (morph != null) LaunchedEffect(morph) {
                    morph.progress.animateTo(if (ambient) 1f else 0f, tween(400))
                }
                Box(Modifier.width(360.dp).background(androidx.compose.ui.graphics.Color.Black).testTag("list-window")) {
                    val custom = active.value
                    ExpandedIslandList(
                        stack = builtInIslandSlots(
                            music = mixed || musicFirst, flashlight = mixed, activity = charge, shortTerms = listOfNotNull(charge),
                            priorityOrder = if (musicFirst) listOf(IslandPriorityItem.MEDIA) +
                                custom.map { IslandPriorityItem.Custom(it.id) } else DEFAULT_ISLAND_PRIORITY_ORDER,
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

    @Test fun scrollBackToMusicWithInlineSkipButtons() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val skip = OverlayPreferences.expandedSkipPositionFlow.value
        val timestamps = OverlayPreferences.progressTimestampPlacementFlow.value
        try {
            OverlayPreferences.setExpandedSkipPosition(context, OverlayPreferences.ExpandedSkipPosition.BESIDE_PROGRESS)
            show(ambient = false, musicFirst = true)
            val list = compose.onNode(hasScrollToIndexAction())
            for (placement in OverlayPreferences.ProgressTimestampPlacement.entries) {
                OverlayPreferences.setProgressTimestampPlacement(context, placement)
                compose.onNodeWithText("Fixture song").assertIsDisplayed()
                list.performTouchInput { swipeUp() }
                compose.onNodeWithText("Fixture song").assertDoesNotExist()
                repeat(2) { list.performTouchInput { swipeDown() } }
                compose.onNodeWithText("Fixture song").assertIsDisplayed()
                compose.onNodeWithContentDescription("Next track").assertIsDisplayed()
            }
        } finally {
            OverlayPreferences.setProgressTimestampPlacement(context, timestamps)
            OverlayPreferences.setExpandedSkipPosition(context, skip)
        }
    }

    @Test fun lockSwipeCanBeCancelledAndDismissesOnlyTheSwipedCard() {
        show(ambient = false)
        val card = compose.onAllNodesWithTag("expanded-list-card")[1]
        card.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Dismiss").assertIsDisplayed()
        compose.onNodeWithText("Snooze 1h").assertDoesNotExist()
        compose.onNodeWithText("Mute channel").assertDoesNotExist()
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
        card.performTouchInput { swipeRight() }
        compose.onNodeWithText("Custom card 0").assertIsDisplayed()
        card.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Second page").assertIsDisplayed()
        card.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Dismiss").assertIsDisplayed()
    }

    @Test fun lockScreenPlayerSwipesMoveTrackLabelsInsteadOfOpeningDismiss() {
        active.value = emptyList()
        show(ambient = false, musicFirst = true)
        compose.onNodeWithContentDescription("Play").assertExists()
        val title = compose.onNodeWithText("Fixture song", useUnmergedTree = true)
        val card = compose.onNodeWithTag("expanded-list-card")
        for (direction in listOf(-1f, 1f)) {
            val original = title.fetchSemanticsNode().boundsInRoot
            val y = original.center.y - card.fetchSemanticsNode().boundsInRoot.top
            card.performTouchInput {
                down(center.copy(y = y))
                moveBy(androidx.compose.ui.geometry.Offset(direction * 56.dp.toPx(), 0f))
            }
            compose.waitForIdle()
            val moved = title.fetchSemanticsNode().boundsInRoot
            assertTrue("Track labels should follow the finger: $original -> $moved",
                (moved.center.x - original.center.x) * direction > 1f)
            card.performTouchInput { up() }
            compose.onNodeWithText("Dismiss").assertDoesNotExist()
            compose.runOnIdle { assertNull(dismissed) }
        }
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

    private fun showNotification(liveActivity: Boolean, ambient: Boolean = true, channel: String? = null) {
        compose.setContent {
            val item = route.value
            val activity = if (liveActivity) {
                glance(item.key, "Transit", item.title, "", "", item.postedAt, owner = item.packageName)
                    .copy(kind = NotificationActivityKind.LIVE_UPDATE, channelId = channel)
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
                    ambient = ambient, cornerRadiusPx = 50f, layout = ExpandedListLayout(),
                    onDismiss = { slot, _ -> dismissed = slot.activityKey },
                )
            }
        }
    }

    private val route by lazy { mutableStateOf(routeNotification(Color.MAGENTA)) }

    @Test fun lockSwipeGroupFillsTheCardAndSilencesWithoutDismissing() {
        val channel = "test_swipe_channel"
        val item = route.value
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val card = compose.onNodeWithTag("expanded-list-card")
        showNotification(liveActivity = true, ambient = false, channel = channel)
        try {
            card.performTouchInput { swipeLeft() }
            val bounds = card.fetchSemanticsNode().boundsInRoot
            val rows = listOf("Dismiss", "Snooze 1h", "Mute channel").map {
                compose.onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            }
            assertEquals(bounds.top, rows.first().top, 1f)
            assertEquals(bounds.bottom, rows.last().bottom, 1f)
            rows.zipWithNext().forEach { (above, below) ->
                assertTrue(above.bottom < below.top)
                assertEquals(above.height, below.height, 1f)
            }
            compose.onNodeWithText("Snooze 1h").performClick()
            compose.onNodeWithText("Dismiss").assertDoesNotExist()
            assertTrue(ActivityMuteStore.isSnoozed(item.key))
            assertFalse(ActivityMuteStore.isChannelMuted(item.packageName, channel))
            ActivityMuteStore.clearSnooze(item.key)
            card.performTouchInput { swipeLeft() }
            compose.onNodeWithText("Mute channel").performClick()
            compose.onNodeWithText("Dismiss").assertDoesNotExist()
            assertTrue(ActivityMuteStore.isChannelMuted(item.packageName, channel))
            assertNull(dismissed)
        } finally {
            ActivityMuteStore.clearSnooze(item.key)
            ActivityMuteStore.unmuteChannel(context, ActivityMuteStore.channelKey(item.packageName, channel))
        }
    }

    @Test fun lockNotificationWithoutChannelOnlyOffersDismissAndSnooze() {
        showNotification(liveActivity = true, ambient = false)
        compose.onNodeWithTag("expanded-list-card").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Snooze 1h").assertIsDisplayed()
        compose.onNodeWithText("Mute channel").assertDoesNotExist()
        compose.onNodeWithText("Dismiss").performClick()
        compose.runOnIdle { assertEquals(route.value.key, dismissed) }
    }

    private fun assertAmbientRoute(color: Int) {
        // Only the 48dp body should remain. The app's button would add another 48dp.
        val body = compose.onNodeWithContentDescription("Notification content")
            .assertIsDisplayed().assertHasNoClickAction().assertHeightIsEqualTo(48.dp)
        val image = body.captureToImage().asAndroidBitmap()
        assertEquals(color, image.getPixel(image.width / 4, image.height / 2))
    }

    @Test fun ambientCustomIslandRendersRemoteLayoutUpdatesAndFallsBackToText() {
        showNotification(liveActivity = false)
        assertAmbientRoute(Color.MAGENTA)
        compose.runOnIdle { route.value = routeNotification(Color.BLUE) }
        assertAmbientRoute(Color.BLUE)
        compose.runOnIdle { route.value = route.value.copy(customContentView = null, text = "Boarding now") }
        compose.onNodeWithText("Next departure\nBoarding now").assertIsDisplayed()
        compose.runOnIdle { route.value = route.value.copy(visibility = Notification.VISIBILITY_PRIVATE) }
        compose.onNodeWithText("Boarding now", substring = true).assertDoesNotExist()
    }

    @Test fun ambientLiveActivityIncludesTheCustomBodyOnlyWhenAllowed() {
        showNotification(liveActivity = true)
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

    @Test fun singleMusicCardMorphsAndReversesWithoutFadingOrReplacingTheTitle() {
        val d = compose.density.density
        val layout = ExpandedListLayout(heightPercent = 80)
        val bounds = layout.bounds((360 * d).toInt(), (640 * d).toInt(), d)
        val movement = ExpandedListMorph(bounds, bounds, false, false, 0f)
        val ambient = mutableStateOf(false)
        val transition = mutableStateOf<ExpandedListMorph?>(null)
        val media = MediaTrackInfo(title = "Morph title", artist = "Artist", durationMs = 180_000)
        val stack = builtInIslandSlots(true, false, null, emptyList())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LarpDotTheme(darkTheme = true) {
                Box(Modifier.width((bounds.width / d).dp).background(androidx.compose.ui.graphics.Color.White)) {
                    ExpandedIslandList(
                        stack, media, emptyList(), null, emptyList(), emptyMap(), LockScreenNotificationPolicy(),
                        ambient = ambient.value, cornerRadiusPx = 72f, layout = layout, morph = transition.value,
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        val card = compose.onNodeWithTag("expanded-list-card")
        val title = compose.onNodeWithText("Morph title")
        val id = title.fetchSemanticsNode().id
        val start = card.fetchSemanticsNode().size.height
        fun sample(toAmbient: Boolean, p: Float): Int {
            compose.runOnIdle {
                ambient.value = toAmbient
                transition.value = movement
                runBlocking { movement.progress.snapTo(p) }
            }
            compose.mainClock.advanceTimeByFrame()
            assertEquals(id, title.fetchSemanticsNode().id)
            return card.fetchSemanticsNode().size.height
        }
        val middle = sample(true, 0.5f)
        assertEquals(middle.toFloat(), sample(false, 0.5f).toFloat(), 2f)
        assertEquals(start.toFloat(), sample(false, 0f).toFloat(), 2f)
        val end = sample(true, 1f)
        assertTrue("Expected the shell to follow the controls: $start, $middle, $end", start > middle && middle > end)
        compose.runOnIdle { transition.value = null }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(end.toFloat(), card.fetchSemanticsNode().size.height.toFloat(), 2f)
    }

    @Test fun musicControlsOnlyBelongToTheLockScreenDuringWakeAndSleep() {
        val lock = ExpandedListLayout(anchorBottom = true, bottomPercent = 0)
        val aod = ExpandedListLayout(maxCards = 1, widthPercent = 85)
        val d = compose.density.density
        fun bounds(layout: ExpandedListLayout) = layout.bounds((360 * d).toInt(), (600 * d).toInt(), d)
        val movement = ExpandedListMorph(bounds(lock), bounds(aod), true, false, 1f)
        val ambient = mutableStateOf(true)
        val transition = mutableStateOf<ExpandedListMorph?>(null)
        val track = MediaTrackInfo(title = "Test player", artist = "Test artist", durationMs = 180_000)
        val stack = builtInIslandSlots(true, false, null, emptyList())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LarpDotTheme(darkTheme = true) {
                ExpandedIslandList(
                    stack, track, emptyList(), null, emptyList(), emptyMap(), LockScreenNotificationPolicy(),
                    ambient = ambient.value, cornerRadiusPx = 72f, layout = if (ambient.value) aod else lock,
                    morph = transition.value,
                )
            }
        }
        val play = compose.onNodeWithContentDescription("Play")
        play.assertDoesNotExist()
        compose.runOnIdle {
            ambient.value = false
            transition.value = movement
            runBlocking { movement.progress.snapTo(.5f) }
        }
        compose.mainClock.advanceTimeByFrame()
        play.assertExists()
        compose.runOnIdle { ambient.value = true }
        compose.mainClock.advanceTimeByFrame()
        play.assertDoesNotExist()
        compose.runOnIdle { transition.value = null }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Test player").assertExists()
        compose.onNodeWithContentDescription("Play", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun rapidPowerReversalsKeepTheScrolledListAndReleaseLockControls() {
        val lock = ExpandedListLayout(anchorBottom = true, heightPercent = 65, bottomPercent = 0)
        val aod = lock.copy(blackWithOutline = true, heightPercent = 80)
        val d = compose.density.density
        fun bounds(layout: ExpandedListLayout) = layout.bounds((360 * d).toInt(), (640 * d).toInt(), d)
        val ambient = mutableStateOf(false)
        val transition = mutableStateOf<ExpandedListMorph?>(null)
        val stack = builtInIslandSlots(true, false, null, emptyList(), customIslands = cards,
            priorityOrder = listOf(IslandPriorityItem.MEDIA) + cards.map { IslandPriorityItem.Custom(it.id) })
        val track = MediaTrackInfo(title = "Player", artist = "Artist", durationMs = 180_000)
        compose.setContent {
            LarpDotTheme(darkTheme = true) {
                ExpandedIslandList(
                    stack, track, emptyList(), null, cards, emptyMap(), LockScreenNotificationPolicy(),
                    ambient = ambient.value, cornerRadiusPx = 72f, layout = if (ambient.value) aod else lock,
                    morph = transition.value, onDismiss = { _, _ -> },
                )
            }
        }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(5)
        compose.onNodeWithText("Custom card 4").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        val movement = ExpandedListMorph(bounds(lock), bounds(aod), true, true, 0f, bounds(lock).height)
        repeat(12) { index ->
            compose.runOnIdle {
                transition.value = movement
                ambient.value = index % 2 == 0
                runBlocking { movement.progress.snapTo(if (ambient.value) .75f else .25f) }
            }
            compose.mainClock.advanceTimeBy(48)
            compose.onNodeWithText("Custom card 4").assertIsDisplayed()
        }
        compose.runOnIdle {
            ambient.value = true
            transition.value = null
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Dismiss").assertDoesNotExist()
        compose.runOnIdle { ambient.value = false }
        compose.mainClock.autoAdvance = true
        list.performScrollToIndex(0)
        compose.onNodeWithContentDescription("Play").assertIsDisplayed()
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
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                ExpandedIslandList(
                    stack = builtInIslandSlots(false, false, null, emptyList(), customIslands = items),
                    media = MediaTrackInfo(), activities = emptyList(), currentActivity = null, customIslands = items,
                    notifications = emptyMap(), policy = LockScreenNotificationPolicy(), cornerRadiusPx = 72f,
                    ambient = ambient.value, layout = if (ambient.value) aod else lock, morph = morph,
                )
            }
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

    @Test fun listPriorityChangesOnlyTheExpandedOrderAndPreservesTheSelectedLayout() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val mode = OverlayPreferences.getExpandedIslandList(context)
        val compact = OverlayPreferences.getIslandPriorityOrder(context)
        val list = OverlayPreferences.getExpandedListPriorityOrder(context)
        try {
            OverlayPreferences.setExpandedIslandList(context, ExpandedIslandListMode.BOTH)
            OverlayPreferences.setExpandedListPriorityOrder(context, DEFAULT_ISLAND_PRIORITY_ORDER)
            compose.setContent { LarpDotTheme { MiscScreen() } }
            compose.onNodeWithText("AOD layout").performScrollTo().performClick()
            compose.onNodeWithText("List priority").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Move Music up").performScrollTo().performClick()
            compose.waitForIdle()
            val edited = OverlayPreferences.getExpandedListPriorityOrder(context)
            assertTrue(edited.indexOf(IslandPriorityItem.MEDIA) < edited.indexOf(IslandPriorityItem.LIVE_ACTIVITIES))
            assertEquals(compact, OverlayPreferences.getIslandPriorityOrder(context))
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            compose.onNodeWithText("Black background with outline").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Lock screen layout").performScrollTo().performClick()
            compose.onNodeWithText("List priority").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Move Music down").performScrollTo().performClick()
            compose.waitForIdle()
            val updated = OverlayPreferences.getExpandedListPriorityOrder(context)
            assertTrue(updated.indexOf(IslandPriorityItem.MEDIA) > updated.indexOf(IslandPriorityItem.LIVE_ACTIVITIES))
            assertEquals(compact, OverlayPreferences.getIslandPriorityOrder(context))
        } finally {
            compose.runOnIdle {
                OverlayPreferences.setExpandedListPriorityOrder(context, list)
                OverlayPreferences.setExpandedIslandList(context, mode)
            }
        }
    }

    @Test fun miscShowsBothListLayoutsAndAdditionalFeatures() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = OverlayPreferences.getExpandedIslandList(context)
        try {
            OverlayPreferences.setExpandedIslandList(context, ExpandedIslandListMode.OFF)
            compose.setContent { LarpDotTheme { MiscScreen() } }
            compose.onNodeWithText("Expanded Island List").assertIsDisplayed()
            compose.onNodeWithText("Both").performScrollTo().performClick()
            compose.onNodeWithText("Lock screen layout").assertExists()
            compose.onNodeWithText("AOD layout").performScrollTo().performClick()
            compose.onNodeWithText("Black background with outline").performScrollTo().assertIsDisplayed()
            compose.onNode(hasScrollToIndexAction()).performScrollToKey("additional_features")
            compose.onNodeWithText("Additional Features").assertIsDisplayed()
            compose.onNodeWithText("Breadcrumbs").assertIsDisplayed()
            compose.onNodeWithText("Automation & Tasker Intents").performScrollTo().assertIsDisplayed()
            assertEquals(ExpandedIslandListMode.BOTH, OverlayPreferences.getExpandedIslandList(context))
        } finally {
            compose.runOnIdle { OverlayPreferences.setExpandedIslandList(context, original) }
        }
    }

    private fun tapScreen(x: Int, y: Int) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.sendPointerSync(event)
            event.recycle()
        }
        compose.waitForIdle()
    }

    @Test @SdkSuppress(minSdkVersion = 33)
    fun sensorOpeningPassesTouchesToTheWindowBelowAndKeepsOtherControlsActive() {
        lateinit var activity: Activity
        var under = 0
        var over = 0
        compose.setContent {
            activity = checkNotNull(LocalActivity.current)
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Blue).clickable { under++ })
        }
        val owner = OverlayLifecycleOwner()
        val enabled = mutableStateOf(true)
        val screen = activity.windowManager.currentWindowMetrics.bounds
        val x = screen.centerX()
        val y = screen.centerY()
        val panel = compose.runOnIdle {
            val view = ComposeView(activity)
            owner.attach(view)
            owner.onCreate()
            view.setContent {
                val mask = if (enabled.value) Modifier.excludeFingerprint(
                    sensor = IntRect(x - 60, y - 60, x + 60, y + 60),
                ) else Modifier
                Box(mask.fillMaxSize().background(androidx.compose.ui.graphics.Color.Red).clickable { over++ })
            }
            activity.windowManager.addView(view, WindowManager.LayoutParams(
                400, 400, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                android.graphics.PixelFormat.TRANSLUCENT,
            ))
            view
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            compose.waitForIdle()
            // The panel and activity are committed on separate surfaces.
            compose.waitUntil(timeoutMillis = 3000) {
                val frame = instrumentation.uiAutomation.takeScreenshot()
                val visible = frame.getPixel(x, y) == Color.BLUE && frame.getPixel(x + 120, y) == Color.RED &&
                    frame.getPixel(x - 130, y) == Color.RED
                frame.recycle()
                visible
            }
            tapScreen(x, y)
            assertEquals(1, under)
            tapScreen(x + 120, y)
            assertEquals(1, over)
            enabled.value = false
            tapScreen(x, y)
            tapScreen(x - 130, y)
            assertEquals(3, over)
        } finally {
            compose.runOnIdle {
                activity.windowManager.removeViewImmediate(panel)
                owner.onDestroy()
            }
        }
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
            compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch) and
                hasAnyAncestor(hasTestTag("aod-outline-setting"))).performClick()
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

    @Test @SdkSuppress(minSdkVersion = 31)
    fun fingerprintOpeningReassignsTheBlurWindowAndOpacityTogether() {
        lateinit var activity: Activity
        compose.setContent { activity = checkNotNull(LocalActivity.current) }
        val first = BackdropBlurRegion("first")
        val second = BackdropBlurRegion("second")
        val mode = OverlayPreferences.BackdropBlurMode.LITE
        val backdrop = expandedBackdrop(.25f, mode, false, mode)
        val host = compose.runOnIdle {
            checkNotNull(IslandBackdropBlurHost.attach(
                activity, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                activity.window.decorView, listCapacity = 1,
            ))
        }
        fun expect(firstAlpha: Float, secondAlpha: Float) {
            compose.waitUntil(3000) {
                backdrop.opacityFor(first) == firstAlpha && backdrop.opacityFor(second) == secondAlpha
            }
        }
        try {
            compose.runOnIdle {
                host.update(first, IntRect(20, 100, 320, 250), 32f, 24f)
                host.update(second, IntRect(20, 280, 320, 430), 32f, 24f)
            }
            expect(.25f, 1f)
            compose.runOnIdle { host.fingerprintBounds = IntRect(120, 120, 180, 180) }
            expect(1f, .25f)
            compose.runOnIdle { host.setAmbientProgress(1f) }
            expect(1f, 1f)
            compose.runOnIdle {
                host.fingerprintBounds = null
                host.clipBounds = IntRect(0, 260, 340, 480)
                host.setAmbientProgress(0f)
            }
            expect(1f, .25f)
            compose.runOnIdle { host.clipBounds = null }
            expect(.25f, 1f)
        } finally {
            compose.runOnIdle { host.close() }
        }
        expect(1f, 1f)
    }

    @Test @SdkSuppress(minSdkVersion = 33)
    fun onlyTheCardCrossingTheSensorBecomesOpaque() {
        lateinit var activity: Activity
        val host = mutableStateOf<IslandBackdropBlurHost?>(null)
        val pair = cards.take(2).map { it.copy(backgroundColor = OverlayPreferences.IslandBackgroundColorSetting(
            mode = OverlayPreferences.IslandBackgroundColorMode.CUSTOM, rgb = 0xff0000,
        )) }
        val stack = builtInIslandSlots(false, false, null, emptyList(), customIslands = pair)
        compose.setContent {
            activity = checkNotNull(LocalActivity.current)
            val backdrop = host.value ?: return@setContent
            CompositionLocalProvider(LocalIslandBackdropBlurHost provides backdrop) {
                LarpDotTheme(darkTheme = true) {
                    Box(Modifier.width(360.dp).background(androidx.compose.ui.graphics.Color.Black)) {
                        ExpandedIslandList(
                            stack, MediaTrackInfo(), emptyList(), null, pair, emptyMap(),
                            LockScreenNotificationPolicy(), ambient = false, cornerRadiusPx = 72f,
                            layout = ExpandedListLayout(),
                        )
                    }
                }
            }
        }
        org.junit.Assume.assumeTrue(activity.windowManager.isCrossWindowBlurEnabled)
        val opening = OverlayPreferences.getFingerprintOpening(activity)
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        val blur = OverlayPreferences.backdropBlurMode.value
        fun red(index: Int): Int {
            val bitmap = compose.onAllNodesWithTag("expanded-list-card")[index].captureToImage().asAndroidBitmap()
            return Color.red(bitmap.getPixel(bitmap.width / 2, bitmap.height / 6))
        }
        try {
            compose.runOnIdle {
                OverlayPreferences.setFingerprintOpening(activity, opening.copy(enabled = true))
                OverlayPreferences.setBackdropBlurMode(activity, OverlayPreferences.BackdropBlurMode.FULL)
                OverlayPreferences.setExpandedBackgroundOpacity(activity, .25f)
                host.value = checkNotNull(IslandBackdropBlurHost.attach(
                    activity, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                    activity.window.decorView, listCapacity = 2,
                ))
            }
            compose.waitUntil(3000) { red(0) in 62..66 && red(1) in 62..66 }
            compose.runOnIdle {
                val top = WindowInspector.getGlobalWindowViews().mapNotNull {
                    (it.layoutParams as? WindowManager.LayoutParams)?.takeIf { params ->
                        params.title.toString().startsWith("LarpDot backdrop LIST_") && params.alpha > 0f
                    }
                }.minBy { it.y }
                host.value!!.fingerprintBounds = IntRect(top.x, top.y, top.x + top.width, top.y + top.height)
            }
            compose.waitUntil(3000) { red(0) == 255 && red(1) in 62..66 }
            compose.runOnIdle { host.value!!.fingerprintBounds = null }
            compose.waitUntil(3000) { red(0) in 62..66 && red(1) in 62..66 }
            assertEquals(.25f, OverlayPreferences.expandedBackgroundOpacity.value, 0f)
        } finally {
            compose.runOnIdle {
                host.value?.close()
                host.value = null
                OverlayPreferences.setFingerprintOpening(activity, opening)
                OverlayPreferences.setBackdropBlurMode(activity, blur)
                OverlayPreferences.setExpandedBackgroundOpacity(activity, opacity)
            }
        }
    }

    @Test @SdkSuppress(minSdkVersion = 33)
    fun lockListStaysOpaqueWithoutABlurHostUnlessBlurIsOff() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val opening = OverlayPreferences.getFingerprintOpening(context)
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        val blur = OverlayPreferences.backdropBlurMode.value
        try {
            // The opening requires a window even in the Full build. This test has no host.
            OverlayPreferences.setFingerprintOpening(context, opening.copy(enabled = true))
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
                val redOnBlack = Color.red(pixel) * Color.alpha(pixel) / 255f
                val opaque = mode != OverlayPreferences.BackdropBlurMode.OFF
                assertEquals("${mode.label} pixel=${pixel.toUInt().toString(16)}", if (opaque) 255f else 64f, redOnBlack, 2f)
                assertEquals(.25f, OverlayPreferences.expandedBackgroundOpacity.value, 0f)
            }
        } finally {
            OverlayPreferences.setFingerprintOpening(context, opening)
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
                assertEquals(0f, params.preferredRefreshRate, 0f)
            }
            if (Build.VERSION.SDK_INT >= 34) {
                compose.waitUntil(timeoutMillis = 3_000) {
                    (initial.layoutParams as WindowManager.LayoutParams).preferredRefreshRate == 1f
                }
            }
            compose.runOnIdle {
                controller.show(OverlayPresentation.LOCK_LIST)
                assertSame(initial, panel())
                assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, initial.importantForAccessibility)
                val params = initial.layoutParams as WindowManager.LayoutParams
                assertEquals(0, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                assertEquals(0f, params.preferredRefreshRate, 0f)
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

    @Test fun ambientCardKeepsItsHeightWhenRemeasuredAtTheWrappedWindowSize() {
        // At 537 dpi, two individually rounded 4 dp insets use 26 px, while 8 dp rounds to 27.
        val density = Density(537 / 160f)
        val limit = mutableStateOf(600.dp)
        val custom = cards.take(1)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides density) {
                Box(Modifier.width(320.dp).heightIn(max = limit.value).testTag("window")) {
                    ExpandedIslandList(
                        stack = builtInIslandSlots(false, false, null, emptyList(), customIslands = custom),
                        media = MediaTrackInfo(), activities = emptyList(), currentActivity = null,
                        customIslands = custom, notifications = emptyMap(), policy = LockScreenNotificationPolicy(),
                        ambient = true, cornerRadiusPx = 72f, layout = ExpandedListLayout(anchorBottom = true),
                    )
                }
            }
        }
        val window = compose.onNodeWithTag("window")
        val card = compose.onNodeWithTag("expanded-list-card")
        val natural = card.fetchSemanticsNode().size
        val wrapped = window.fetchSemanticsNode().size
        compose.runOnIdle { limit.value = with(density) { wrapped.height.toDp() } }
        assertEquals(natural, card.fetchSemanticsNode().size)
        assertEquals(wrapped, window.fetchSemanticsNode().size)
    }

    @Test @SdkSuppress(minSdkVersion = 33)
    fun fingerprintDodgeMovesTextAndReturnsToTheSavedAnchor() {
        lateinit var activity: Activity
        compose.setContent { activity = checkNotNull(LocalActivity.current) }
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
        val controller = compose.runOnIdle { IslandOverlayViewController(activity, type) }
        val original = OverlayPreferences.getFingerprintOpening(activity)
        val layout = OverlayPreferences.getExpandedListLayout(activity, false)
        val ambientLayout = OverlayPreferences.getExpandedListLayout(activity, true)
        val id = checkNotNull(CustomIslandStore.create())
        val screen = ca.saboor.larpdot.ui.overlay.expandedListScreenSize(activity)
        val opening = FingerprintOpening(true, 35f)
        val sensor = opening.bounds(screen, android.view.Surface.ROTATION_0)
        fun panel() = WindowInspector.getGlobalWindowViews().single {
            (it.layoutParams as? WindowManager.LayoutParams)?.type == type
        }
        fun y() = (panel().layoutParams as WindowManager.LayoutParams).y
        try {
            CustomIslandStore.editComponents(id) { cards.first().components }
            CustomIslandStore.setVisibility(id, CustomIslandVisibility.ALWAYS)
            CustomIslandStore.setIslandActive(id, true)
            for (bottom in listOf(false, true)) {
                val saved = ExpandedListLayout(topPercent = 62, bottomPercent = 32, anchorBottom = bottom)
                compose.runOnIdle {
                    OverlayPreferences.setFingerprintOpening(activity, opening.copy(enabled = false))
                    OverlayPreferences.setExpandedListLayout(activity, false, saved)
                    OverlayPreferences.setExpandedListLayout(activity, true, saved)
                    controller.show(OverlayPresentation.LOCK_LIST)
                }
                val start = compose.runOnIdle { y() }
                compose.runOnIdle { OverlayPreferences.setFingerprintOpening(activity, opening) }
                compose.waitUntil(3000) { compose.runOnUiThread { y() != start } }
                compose.waitForIdle()
                val label = compose.onNodeWithText("Custom card 0", useUnmergedTree = true).fetchSemanticsNode()
                val top = label.positionOnScreen.y
                assertTrue("Text at $top, sensor $sensor", top >= sensor.bottom || top + label.size.height <= sensor.top)
                assertEquals(saved, OverlayPreferences.getExpandedListLayout(activity, false))
                compose.runOnIdle { OverlayPreferences.setFingerprintOpening(activity, opening.copy(enabled = false)) }
                compose.waitUntil(3000) { compose.runOnUiThread { y() == start } }
                compose.runOnIdle { controller.show(OverlayPresentation.AMBIENT_LIST) }
                compose.waitForIdle()
                compose.runOnIdle { OverlayPreferences.setFingerprintOpening(activity, opening) }
                compose.waitUntil(3000) { compose.runOnUiThread { y() != start } }
                compose.waitForIdle()
                val ambient = compose.onNodeWithText("Custom card 0", useUnmergedTree = true).fetchSemanticsNode()
                val ambientTop = ambient.positionOnScreen.y
                assertTrue("AOD text at $ambientTop, sensor $sensor",
                    ambientTop >= sensor.bottom || ambientTop + ambient.size.height <= sensor.top)
                compose.runOnIdle { controller.destroy() }
            }
        } finally {
            compose.runOnUiThread { controller.destroy() }
            CustomIslandStore.remove(id)
            OverlayPreferences.setFingerprintOpening(activity, original)
            OverlayPreferences.setExpandedListLayout(activity, false, layout)
            OverlayPreferences.setExpandedListLayout(activity, true, ambientLayout)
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
                val exit = scope.launch { host.onSystemPanelOpening() }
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

    @Test fun ambientProgressAndTextLandInOneFrame() {
        val progress = mutableStateOf(14)
        val download = glance("system_download", "App", "Download", "", "", 1)
            .copy(kind = NotificationActivityKind.PROGRESS, progressMax = 100)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val activity = download.copy(progress = progress.value, text = "File ${progress.value}")
            LarpDotTheme(darkTheme = true) {
                ExpandedIslandList(
                    stack = builtInIslandSlots(false, false, activity, emptyList(), includeAllActivities = true),
                    media = MediaTrackInfo(), activities = listOf(activity), currentActivity = activity,
                    customIslands = emptyList(), notifications = emptyMap(), policy = LockScreenNotificationPolicy(),
                    ambient = true, cornerRadiusPx = 60f, layout = ExpandedListLayout(),
                )
            }
        }
        compose.mainClock.advanceTimeBy(500)
        fun image() = compose.onNodeWithTag("expanded-list-card").captureToImage().asAndroidBitmap()
        val before = image()
        compose.runOnIdle { progress.value = 82 }
        compose.mainClock.advanceTimeByFrame()
        val changed = image()
        assertFalse(before.sameAs(changed))
        compose.mainClock.advanceTimeBy(700)
        assertTrue("Progress kept animating after the AOD update", changed.sameAs(image()))
    }

    @Test fun ambientIsOpaqueAndDoesNotTakeInputOrKeepTheScreenAwake() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        val params = expandedListWindowParams(context, type, ambient = true)
        val lock = expandedListWindowParams(context, type, ambient = false)
        assertEquals(1f, params.alpha, 0f)
        assertEquals(if (Build.VERSION.SDK_INT >= 34) 1f else 0f, params.preferredRefreshRate, 0f)
        assertEquals(0f, lock.preferredRefreshRate, 0f)
        val sameBounds = WindowManager.LayoutParams().apply { copyFrom(params) }
        assertFalse(params.geometryDiffersFrom(sameBounds))
        sameBounds.preferredRefreshRate = 60f
        assertTrue(params.geometryDiffersFrom(sameBounds))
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
