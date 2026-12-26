package ca.saboor.larpdot.ui

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.widget.RemoteViews
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.media.MediaSessionAction
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.*
import ca.saboor.larpdot.test.R as TestR
import ca.saboor.larpdot.ui.overlay.*
import ca.saboor.larpdot.ui.theme.LarpDotTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExpandedListMorphTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val lock = ExpandedListLayout(anchorBottom = true, bottomPercent = 0, heightPercent = 65)
    private var aod = lock.copy(heightPercent = 80, blackWithOutline = true)
    private val ambient = mutableStateOf(false)
    private val move = mutableStateOf<ExpandedListMorph?>(null)
    private var windowHeight = 0

    private fun bounds(layout: ExpandedListLayout) = with(compose.density) {
        layout.bounds(400.dp.roundToPx(), 620.dp.roundToPx(), density)
    }

    // The window wraps the moving stack and keeps the lower of the two bottom anchors.
    private fun show(
        media: MediaTrackInfo = MediaTrackInfo(),
        custom: List<CustomIsland> = emptyList(),
        activity: NotificationActivityInfo? = null,
        flashlight: Boolean = false,
        notification: CustomNotification? = null,
        musicFirst: Boolean = false,
    ) {
        val stack = builtInIslandSlots(media.hasMedia, flashlight, activity, emptyList(), customIslands = custom,
            priorityOrder = if (musicFirst) listOf(IslandPriorityItem.MEDIA) +
                custom.map { IslandPriorityItem.Custom(it.id) } else DEFAULT_ISLAND_PRIORITY_ORDER,
            matchingNotificationIds = if (notification == null) emptySet() else custom.map { it.id }.toSet(),
            includeAllActivities = true)
        val notifications = listOfNotNull(notification).associateBy { it.key }
        val lockBounds = bounds(lock)
        val aodBounds = bounds(aod).withDriftSpace(compose.density.density)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LarpDotTheme(darkTheme = true) {
                val onAod = ambient.value
                val morph = move.value
                val bounds = if (onAod) aodBounds else lockBounds
                Box(Modifier.size(400.dp, 620.dp).layout { measurable, constraints ->
                    val area = morph?.area
                    val list = measurable.measure(Constraints.fixedWidth(area?.width ?: bounds.width)
                        .copy(maxHeight = area?.height ?: bounds.height))
                    windowHeight = list.height
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        list.place(area?.left ?: bounds.left, (area?.bottom ?: (bounds.top + bounds.height)) - list.height)
                    }
                }) {
                    ExpandedIslandList(
                        stack, media, listOfNotNull(activity), activity, custom, notifications,
                        LockScreenNotificationPolicy(showNotifications = true),
                        ambient = onAod, cornerRadiusPx = 72f, layout = if (onAod) aod else lock, morph = morph,
                        onDismiss = { _, _ -> },
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()
    }

    private fun start() = ExpandedListMorph(
        bounds(lock), bounds(aod).withDriftSpace(compose.density.density), true, true,
        if (ambient.value) 1f else 0f, sourceHeight = windowHeight,
        lockLayout = lock, ambientLayout = aod,
    )

    private fun sample(toAod: Boolean, morph: ExpandedListMorph?, progress: Float) {
        compose.runOnIdle {
            ambient.value = toAod
            move.value = morph
            if (morph != null) runBlocking { morph.progress.snapTo(progress) }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private fun geometry(): List<Rect> = listOf(
        compose.onNodeWithTag("expanded-list-card").fetchSemanticsNode().boundsInRoot,
        compose.onNodeWithText("Sample song", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot,
        compose.onNodeWithContentDescription("Album art").fetchSemanticsNode().boundsInRoot,
    )

    private fun assertSameFrame(expected: List<Rect>, actual: List<Rect>) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (a, b) ->
            val label = "Expected $expected, found $actual"
            assertEquals(label, a.left, b.left, 2f)
            assertEquals(label, a.top, b.top, 2f)
            assertEquals(label, a.right, b.right, 2f)
            assertEquals(label, a.bottom, b.bottom, 2f)
        }
    }

    @Test fun headerPlayerKeepsArtworkTextAndControlsOnOnePath() = checkPlayer(
        OverlayPreferences.ExpandedPlayPausePosition.HEADER,
        OverlayPreferences.ExpandedVisualizerPosition.BESIDE_APP_ACTIONS,
        OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_ARTIST,
    )

    @Test fun narrowerAodKeepsTitleAndArtworkAlignedInBothDirections() {
        aod = aod.copy(widthPercent = 80, blackWithOutline = false)
        checkPlayer(
            OverlayPreferences.ExpandedPlayPausePosition.HEADER,
            OverlayPreferences.ExpandedVisualizerPosition.BESIDE_APP_ACTIONS,
            OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_ARTIST,
        )
    }

    @Test fun playbackButtonsAndSkipControlsReleaseSpaceForTheProgressBar() = checkPlayer(
        OverlayPreferences.ExpandedPlayPausePosition.PLAYBACK_ROW,
        OverlayPreferences.ExpandedVisualizerPosition.BESIDE_PLAYBACK,
        OverlayPreferences.ExpandedAudioOutputPosition.TOP_RIGHT,
    )

    @Test fun cornerChipsKeepTheirPositionAsTheTopLeftControlCloses() = checkPlayer(
        OverlayPreferences.ExpandedPlayPausePosition.PLAYBACK_ROW,
        OverlayPreferences.ExpandedVisualizerPosition.TOP_RIGHT,
        OverlayPreferences.ExpandedAudioOutputPosition.TOP_LEFT,
    )

    @Test fun crowdedTimestampsMoveBackBesideTheTrackAsTheButtonsRetract() = checkPlayer(
        OverlayPreferences.ExpandedPlayPausePosition.PLAYBACK_ROW,
        OverlayPreferences.ExpandedVisualizerPosition.BESIDE_PLAYBACK,
        OverlayPreferences.ExpandedAudioOutputPosition.TOP_RIGHT,
        actionNames = listOf("Star", "Shuffle", "Repeat"),
    )

    private fun checkPlayer(
        playPosition: OverlayPreferences.ExpandedPlayPausePosition,
        visualizerPosition: OverlayPreferences.ExpandedVisualizerPosition,
        outputPosition: OverlayPreferences.ExpandedAudioOutputPosition,
        actionNames: List<String> = listOf("Star"),
    ) {
        val withSkips = playPosition == OverlayPreferences.ExpandedPlayPausePosition.PLAYBACK_ROW
        val skips = OverlayPreferences.expandedSkipPositionFlow.value
        val play = OverlayPreferences.expandedPlayPausePositionFlow.value
        val artwork = OverlayPreferences.expandedArtworkPositionFlow.value
        val visualizer = OverlayPreferences.expandedVisualizerPositionFlow.value
        val elements = OverlayPreferences.expandedElementVisibilityFlow.value
        val output = OverlayPreferences.expandedAudioOutputPositionFlow.value
        val actions = OverlayPreferences.expandedAppActionsPositionFlow.value
        val timestamps = OverlayPreferences.progressTimestampPlacementFlow.value
        try {
            OverlayPreferences.setExpandedSkipPosition(context, OverlayPreferences.ExpandedSkipPosition.BESIDE_PROGRESS)
            OverlayPreferences.setExpandedPlayPausePosition(context, playPosition)
            OverlayPreferences.setExpandedArtworkPosition(context, OverlayPreferences.ExpandedArtworkPosition.BESIDE)
            OverlayPreferences.setExpandedVisualizerPosition(context, visualizerPosition)
            OverlayPreferences.setExpandedElementVisibility(context, elements.copy(skipPrevious = withSkips, skipNext = withSkips))
            OverlayPreferences.setExpandedAudioOutputPosition(context, outputPosition)
            OverlayPreferences.setExpandedAppActionsPosition(context, OverlayPreferences.ExpandedAppActionsPosition.BESIDE_PROGRESS)
            OverlayPreferences.setProgressTimestampPlacement(context, OverlayPreferences.ProgressTimestampPlacement.BESIDE)
            val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            show(MediaTrackInfo(title = "Sample song", artist = "Artist", durationMs = 180_000, albumArt = bitmap,
                canSetPlaybackSpeed = withSkips,
                sessionActions = actionNames.map {
                    MediaSessionAction(it.lowercase(), it, iconResourceId = android.R.drawable.btn_star, iconPackageName = "android")
                }))
            val initial = geometry()
            val playButton = compose.onNodeWithContentDescription("Play")
            val playSize = playButton.fetchSemanticsNode().boundsInRoot.size
            val sleep = start()
            sample(true, sleep, 0f)
            val first = geometry()
            val seek = compose.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true,
            )
            fun track() = seek.fetchSemanticsNode().boundsInRoot
            val tracks = mutableListOf<Rect>()
            // Measure consecutive frames on both sides of the halfway point. Only the
            // common clock should ease the geometry, including when a minimum size is hit.
            val frames = (0..20).map { step ->
                sample(true, sleep, step / 20f)
                tracks += track()
                geometry()
            }
            // Moving the timestamps below the wave must not release a timestamp's
            // entire width at once as the skip buttons collapse or return.
            val maxStep = 20f * compose.density.density
            tracks.zipWithNext().forEach { (from, to) ->
                assertTrue("Seek bar jumped from $from to $to",
                    kotlin.math.abs(from.left - to.left) < maxStep && kotlin.math.abs(from.right - to.right) < maxStep)
            }
            sample(true, sleep, .5f)
            val middle = geometry()
            sample(false, sleep, .5f)
            val reversed = geometry()
            assertSameFrame(listOf(tracks[10]), listOf(track()))
            val half = playButton.assertExists().fetchSemanticsNode().boundsInRoot.size
            assertEquals(playSize.width / 2, half.width, 2f)
            assertEquals(playSize.height / 2, half.height, 2f)
            sample(true, sleep, 1f)
            val end = geometry()
            sample(true, null, 1f)
            val atRest = geometry()
            assertSameFrame(listOf(tracks.last()), listOf(track()))
            if (lock.widthPercent == aod.widthPercent) assertEquals(initial.first().width, atRest.first().width, 1f)
            compose.onNodeWithContentDescription("Play", useUnmergedTree = true).assertDoesNotExist()
            val wake = start()
            sample(false, wake, 1f)
            val waking = geometry()
            sample(false, wake, .5f)
            val wakeMidpoint = geometry()
            assertSameFrame(listOf(tracks[10]), listOf(track()))
            sample(false, wake, 0f)
            val awake = geometry()
            sample(false, null, 0f)
            val settled = geometry()
            assertSameFrame(listOf(tracks.first()), listOf(track()))
            frames.forEachIndexed { step, actual ->
                val expected = initial.zip(atRest) { a, b -> lerp(a, b, step / 20f) }
                assertSameFrame(expected, actual)
            }
            assertSameFrame(initial, first)
            assertSameFrame(middle, reversed)
            assertSameFrame(end, atRest)
            assertSameFrame(atRest, waking)
            assertSameFrame(middle, wakeMidpoint)
            assertSameFrame(initial, awake)
            assertSameFrame(awake, settled)
        } finally {
            OverlayPreferences.setExpandedSkipPosition(context, skips)
            OverlayPreferences.setExpandedPlayPausePosition(context, play)
            OverlayPreferences.setExpandedArtworkPosition(context, artwork)
            OverlayPreferences.setExpandedVisualizerPosition(context, visualizer)
            OverlayPreferences.setExpandedElementVisibility(context, elements)
            OverlayPreferences.setExpandedAudioOutputPosition(context, output)
            OverlayPreferences.setExpandedAppActionsPosition(context, actions)
            OverlayPreferences.setProgressTimestampPlacement(context, timestamps)
        }
    }

    @Test fun aScrollableStackKeepsTheLastDisplayedPlayerSizeUntilItsControlsMove() {
        val art = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val media = MediaTrackInfo(title = "First", artist = "Artist", durationMs = 180_000, albumArt = art,
            sessionActions = listOf(MediaSessionAction("star", "Star", iconResourceId = android.R.drawable.btn_star,
                iconPackageName = "android")))
        val cards = List(4) { index ->
            CustomIsland("row$index", visibility = CustomIslandVisibility.ALWAYS, components = listOf(
                CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Row $index"),
                CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Details"),
            ))
        }
        show(media, cards, flashlight = true, musicFirst = true)
        val player = compose.onNode(hasTestTag("expanded-list-card") and hasAnyDescendant(hasText("First")),
            useUnmergedTree = true)
        fun height() = player.fetchSemanticsNode().size.height.toFloat()
        val lockHeight = height()
        val sleep = start()
        val heights = (0..8).map { step ->
            sample(true, sleep, step / 8f)
            height()
        }
        sample(true, null, 1f)
        val ambientHeight = height()
        assertTrue("Player controls should collapse $heights", lockHeight > ambientHeight)
        val wake = start()
        for (step in 8 downTo 0) {
            val expected = lockHeight + (ambientHeight - lockHeight) * step / 8f
            assertEquals("Sleep $heights", expected, heights[step], 1f)
            sample(false, wake, step / 8f)
            assertEquals("Wake step $step", expected, height(), 1f)
        }
    }

    @Test fun customButtonsAndTheNextCardMoveTogetherWhenTheAmbientCountIsLower() {
        aod = aod.copy(maxCards = 2)
        fun label(text: String) = CustomIslandComponent(kind = CustomComponentKind.TEXT, text = text)
        val player = CustomIsland("player", visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.MUSIC, components = listOf(label("Before"),
                CustomIslandComponent(kind = CustomComponentKind.BUTTONS), label("After")))
        val next = CustomIsland("next", visibility = CustomIslandVisibility.ALWAYS, components = listOf(label("Next")))
        show(media = MediaTrackInfo(title = "Last player"), custom = listOf(player, next))
        fun frames() = listOf("Before", "After", "Next").map {
            compose.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        }
        val initial = frames()
        val last = compose.onNodeWithText("Last player", useUnmergedTree = true)
        val lastWidth = last.fetchSemanticsNode().boundsInRoot.width
        val sleep = start()
        sample(true, sleep, 0f)
        assertSameFrame(initial, frames())
        sample(true, sleep, .5f)
        val middle = frames()
        val leaving = last.fetchSemanticsNode().boundsInRoot
        assertTrue(leaving.width > 0f && leaving.width < lastWidth)
        sample(false, sleep, .5f)
        assertSameFrame(middle, frames())
        sample(true, sleep, 1f)
        val end = frames()
        sample(true, null, 1f)
        assertSameFrame(end, frames())
        compose.onNodeWithText("Last player").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play", useUnmergedTree = true).assertDoesNotExist()
        fun gap(positions: List<Rect>) = positions[1].top - positions[0].bottom
        assertTrue(gap(initial) > gap(middle) && gap(middle) > gap(end))
        val wake = start()
        sample(false, wake, 1f)
        assertSameFrame(end, frames())
        sample(false, wake, .5f)
        assertSameFrame(middle, frames())
        sample(false, wake, 0f)
        assertSameFrame(initial, frames())
    }

    @Test fun customPageStaysSelectedWhileItsButtonsAndDotsContract() {
        val pages = CustomIsland("pages", visibility = CustomIslandVisibility.ALWAYS, extraPages = listOf("second"),
            components = listOf(
                CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "First"),
                CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Selected", pageId = "second"),
                CustomIslandComponent(kind = CustomComponentKind.BUTTONS, pageId = "second"),
            ))
        show(custom = listOf(pages))
        val card = compose.onNodeWithTag("expanded-list-card")
        card.performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(1200)
        val selected = compose.onNodeWithText("Selected", useUnmergedTree = true)
        fun frames() = listOf(card, selected).map { it.fetchSemanticsNode().boundsInRoot }
        val initial = frames()
        val sleep = start()
        sample(true, sleep, 0f)
        assertSameFrame(initial, frames())
        sample(true, sleep, .5f)
        val middle = frames()
        sample(true, sleep, 1f)
        val end = frames()
        sample(true, null, 1f)
        assertSameFrame(end, frames())
        assertTrue(initial[0].height > middle[0].height && middle[0].height > end[0].height)
        compose.onNodeWithContentDescription("Page 2 of 2", useUnmergedTree = true).assertDoesNotExist()
        val wake = start()
        sample(false, wake, 1f)
        assertSameFrame(end, frames())
        sample(false, wake, .5f)
        assertSameFrame(middle, frames())
        sample(false, wake, 0f)
        assertSameFrame(initial, frames())
        sample(false, null, 0f)
        compose.onNodeWithContentDescription("Page 2 of 2").assertIsSelected()
    }

    @Test fun buttonsOnlyPageMorphsToReadableContentAndReturnsToTheSelectedPage() {
        val pages = CustomIsland("controls", visibility = CustomIslandVisibility.ALWAYS, extraPages = listOf("details"),
            components = listOf(
                CustomIslandComponent(kind = CustomComponentKind.BUTTONS),
                CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Details", pageId = "details"),
                CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "More", pageId = "details"),
            ))
        show(custom = listOf(pages))
        val details = compose.onNodeWithText("Details", useUnmergedTree = true)
        val card = compose.onNodeWithTag("expanded-list-card")
        val initial = card.fetchSemanticsNode().boundsInRoot
        val sleep = start()
        sample(true, sleep, 0f)
        assertSameFrame(listOf(initial), listOf(card.fetchSemanticsNode().boundsInRoot))
        sample(true, sleep, .5f)
        val middle = details.fetchSemanticsNode().boundsInRoot
        sample(true, sleep, 1f)
        val end = details.fetchSemanticsNode().boundsInRoot
        sample(true, null, 1f)
        assertSameFrame(listOf(end), listOf(details.fetchSemanticsNode().boundsInRoot))
        assertEquals(end.width / 2, middle.width, 2f)
        val wake = start()
        sample(false, wake, .5f)
        assertSameFrame(listOf(middle), listOf(details.fetchSemanticsNode().boundsInRoot))
        sample(false, null, 0f)
        compose.onNodeWithContentDescription("Page 1 of 2").assertIsSelected()
        assertSameFrame(listOf(initial), listOf(card.fetchSemanticsNode().boundsInRoot))
    }

    @Test fun openDismissGroupStaysInsideTheListWhileClosingAndReversing() {
        val item = CustomIsland("trip", visibility = CustomIslandVisibility.ALWAYS,
            components = listOf(CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Pickup")))
        show(custom = listOf(item))
        val card = compose.onNodeWithTag("expanded-list-card")
        val closed = card.fetchSemanticsNode().boundsInRoot
        card.performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(1000)
        val dismiss = compose.onNodeWithText("Dismiss", useUnmergedTree = true)
        val label = dismiss.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val open = card.fetchSemanticsNode().boundsInRoot
        assertTrue(open.right < closed.right)
        val sleep = start()
        sample(true, sleep, 0f)
        assertSameFrame(listOf(open), listOf(card.fetchSemanticsNode().boundsInRoot))
        sample(true, sleep, .5f)
        val middle = card.fetchSemanticsNode().boundsInRoot
        val half = dismiss.fetchSemanticsNode().boundsInRoot
        assertEquals(label.width / 2, half.width, 2f)
        assertEquals(label.height / 2, half.height, 2f)
        compose.onNodeWithText("Dismiss").assertDoesNotExist()
        sample(false, sleep, .5f)
        assertSameFrame(listOf(middle, half), listOf(card.fetchSemanticsNode().boundsInRoot,
            dismiss.fetchSemanticsNode().boundsInRoot))
        sample(true, sleep, 1f)
        val end = card.fetchSemanticsNode().boundsInRoot
        sample(true, null, 1f)
        dismiss.assertDoesNotExist()
        assertSameFrame(listOf(end), listOf(card.fetchSemanticsNode().boundsInRoot))
    }

    @Test fun notificationAndFlashlightControlsShrinkWhileTheLabelsRemainInPlace() {
        val action = NotificationActivityAction("Map", PendingIntent.getBroadcast(context, 12,
            Intent("TEST_MAP").setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE))
        val activity = glance("route", "Travel", "Ride", "Ready", "", 1)
            .copy(kind = NotificationActivityKind.LIVE_UPDATE, actions = listOf(action))
        show(activity = activity, flashlight = true)
        val button = compose.onNodeWithText("Map", useUnmergedTree = true)
        val initialWidth = button.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.width
        fun frames() = compose.onAllNodesWithTag("expanded-list-card").fetchSemanticsNodes().map { it.boundsInRoot } +
            compose.onNodeWithText("Ride", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val initial = frames()
        val sleep = start()
        sample(true, sleep, 0f)
        assertSameFrame(initial, frames())
        sample(true, sleep, .5f)
        val middle = frames()
        compose.onNodeWithText("Map").assertDoesNotExist()
        sample(false, sleep, .5f)
        assertSameFrame(middle, frames())
        assertEquals(initialWidth / 2, button.fetchSemanticsNode().boundsInRoot.width, 2f)
        sample(true, sleep, 1f)
        val end = frames()
        sample(true, null, 1f)
        assertSameFrame(end, frames())
        button.assertDoesNotExist()
        val wake = start()
        sample(false, wake, 1f)
        assertSameFrame(end, frames())
        sample(false, wake, .5f)
        assertSameFrame(middle, frames())
        sample(false, wake, 0f)
        assertSameFrame(initial, frames())
    }

    @Test fun embeddedNotificationKeepsItsTextAndShrinksOnlyItsButton() {
        val pkg = InstrumentationRegistry.getInstrumentation().context.packageName
        val view = RemoteViews(pkg, TestR.layout.notification_fixture).apply {
            setTextViewText(TestR.id.route, "Platform 4")
            setInt(TestR.id.route, "setBackgroundColor", Color.MAGENTA)
        }
        val item = CustomNotification("route", pkg, "transit", "Next departure", "", 1L, emptyList(),
            visibility = Notification.VISIBILITY_PUBLIC, customContentView = view)
        val island = CustomIsland("train", visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.NOTIFICATION,
            notificationRule = CustomNotificationRule(packageName = pkg),
            components = listOf(CustomIslandComponent(kind = CustomComponentKind.NOTIFICATION_CONTENT)))
        aod = aod.copy(widthPercent = 80)
        show(custom = listOf(island), notification = item)
        val card = compose.onNodeWithTag("expanded-list-card")
        val body = compose.onNodeWithContentDescription("Notification content", useUnmergedTree = true)
        val initial = card.fetchSemanticsNode().boundsInRoot
        val sleep = start()
        sample(true, sleep, 0f)
        assertSameFrame(listOf(initial), listOf(card.fetchSemanticsNode().boundsInRoot))
        body.assertHeightIsEqualTo(96.dp)
        for (onAod in listOf(true, false)) {
            sample(onAod, sleep, .5f)
            val bitmap = body.assertHasNoClickAction().assertHeightIsEqualTo(72.dp).captureToImage().asAndroidBitmap()
            assertEquals(Color.MAGENTA, bitmap.getPixel(bitmap.width / 4, bitmap.height / 4))
            assertEquals(Color.GREEN, bitmap.getPixel(bitmap.width / 3, bitmap.height * 5 / 6))
            assertNotEquals(Color.GREEN, bitmap.getPixel(bitmap.width / 8, bitmap.height * 5 / 6))
        }
        sample(true, sleep, 1f)
        body.assertHeightIsEqualTo(48.dp)
        val end = card.fetchSemanticsNode().boundsInRoot
        sample(true, null, 1f)
        assertSameFrame(listOf(end), listOf(card.fetchSemanticsNode().boundsInRoot))
        body.assertHeightIsEqualTo(48.dp)
        val wake = start()
        sample(false, wake, 1f)
        assertSameFrame(listOf(end), listOf(card.fetchSemanticsNode().boundsInRoot))
        sample(false, wake, 0f)
        assertSameFrame(listOf(initial), listOf(card.fetchSemanticsNode().boundsInRoot))
    }

    @Test @SdkSuppress(minSdkVersion = 33)
    fun bottomAlignedWakeNeverMovesTheWindowAboveTheStack() {
        lateinit var activity: Activity
        compose.setContent { activity = checkNotNull(LocalActivity.current) }
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
        val controller = compose.runOnIdle { IslandOverlayViewController(activity, type) }
        val savedLock = OverlayPreferences.getExpandedListLayout(activity, false)
        val savedAod = OverlayPreferences.getExpandedListLayout(activity, true)
        val opening = OverlayPreferences.getFingerprintOpening(activity)
        val active = CustomIslandStore.settings.value.activeIslands
        val id = checkNotNull(CustomIslandStore.create())
        try {
            active.forEach { CustomIslandStore.setIslandActive(it.id, false) }
            CustomIslandStore.editComponents(id) { listOf(
                CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Bottom card"),
                CustomIslandComponent(kind = CustomComponentKind.BUTTONS),
            ) }
            CustomIslandStore.setVisibility(id, CustomIslandVisibility.ALWAYS)
            CustomIslandStore.setIslandActive(id, true)
            val window = compose.runOnIdle {
                OverlayPreferences.setFingerprintOpening(activity, FingerprintOpening(true, 25.6f))
                OverlayPreferences.setExpandedListLayout(activity, false, lock.copy(maxCards = 1))
                OverlayPreferences.setExpandedListLayout(activity, true, aod.copy(maxCards = 1))
                controller.show(OverlayPresentation.AMBIENT_LIST)
                WindowInspector.getGlobalWindowViews().single {
                    (it.layoutParams as? WindowManager.LayoutParams)?.type == type &&
                        (it is ComposeView || it is ViewGroup && it.descendants.any { child -> child is ComposeView })
                }
            }
            val card = compose.onNode(hasTestTag("expanded-list-card") and hasAnyDescendant(hasText("Bottom card")),
                useUnmergedTree = true).fetchSemanticsNode().layoutInfo
            val screen = expandedListScreenSize(activity)
            // Burn-in padding, drift and the ambient outline, with room for pixel rounding.
            val allowance = with(compose.density) { 9.dp.roundToPx() }
            val location = IntArray(2)
            data class Frame(val gravity: Int, val top: Int, val height: Int, val cardY: Int, val cardHeight: Int)
            val frames = mutableListOf<Frame>()
            // Sampling only after Compose becomes idle misses a WindowManager relayout
            // that can present the previous buffer in the new position for one draw.
            val listener = ViewTreeObserver.OnDrawListener {
                window.getLocationOnScreen(location)
                val params = window.layoutParams as WindowManager.LayoutParams
                val y = if (card.isAttached) card.coordinates.positionInRoot().y.toInt() else -1
                frames += Frame(params.gravity and Gravity.VERTICAL_GRAVITY_MASK, location[1], window.height,
                    y, card.height)
            }
            compose.mainClock.autoAdvance = false
            compose.runOnIdle { window.viewTreeObserver.addOnDrawListener(listener) }
            for (mode in listOf(OverlayPresentation.LOCK_LIST, OverlayPresentation.AMBIENT_LIST)) {
                compose.runOnIdle { controller.show(mode) }
                repeat(36) {
                    compose.mainClock.advanceTimeByFrame()
                    compose.waitForIdle()
                }
            }
            compose.runOnIdle { window.viewTreeObserver.removeOnDrawListener(listener) }
            assertTrue("No moving frames", frames.map { it.cardHeight }.distinct().size > 2)
            for (frame in frames) {
                assertEquals(frame.toString(), Gravity.BOTTOM, frame.gravity)
                assertEquals(frame.toString(), screen.height, frame.top + frame.height)
                assertTrue(frame.toString(), frame.cardY in 0..allowance)
                assertTrue(frame.toString(), frame.height - frame.cardY - frame.cardHeight in -1..allowance)
            }
        } finally {
            compose.mainClock.autoAdvance = true
            compose.runOnUiThread { controller.destroy() }
            CustomIslandStore.remove(id)
            active.forEach { CustomIslandStore.setIslandActive(it.id, true) }
            OverlayPreferences.setFingerprintOpening(activity, opening)
            OverlayPreferences.setExpandedListLayout(activity, false, savedLock)
            OverlayPreferences.setExpandedListLayout(activity, true, savedAod)
        }
    }

    @Test fun attachedWindowCarriesTheSameLabelBetweenDifferentBottomInsets() = checkWindow(aod, false)

    @Test fun resizingTheWindowAlsoKeepsTheFingerprintOffsetOnTheSamePath() =
        checkWindow(aod.copy(widthPercent = 80), true)

    private fun checkWindow(target: ExpandedListLayout, dodge: Boolean) {
        lateinit var activity: Activity
        compose.setContent { activity = checkNotNull(LocalActivity.current) }
        val controller = compose.runOnIdle {
            IslandOverlayViewController(activity, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL)
        }
        val lockLayout = OverlayPreferences.getExpandedListLayout(activity, false)
        val aodLayout = OverlayPreferences.getExpandedListLayout(activity, true)
        val opacity = OverlayPreferences.expandedBackgroundOpacity.value
        val opening = OverlayPreferences.getFingerprintOpening(activity)
        val incoming = checkNotNull(CustomIslandStore.create())
        val first = checkNotNull(CustomIslandStore.create())
        val id = checkNotNull(CustomIslandStore.create())
        try {
            CustomIslandStore.editComponents(incoming) { listOf(CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "New card")) }
            CustomIslandStore.setVisibility(incoming, CustomIslandVisibility.ALWAYS)
            CustomIslandStore.editComponents(first) { listOf(CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Other card")) }
            CustomIslandStore.setVisibility(first, CustomIslandVisibility.ALWAYS)
            CustomIslandStore.setIslandActive(first, true)
            val label = "Window movement"
            CustomIslandStore.editComponents(id) { listOf(CustomIslandComponent(kind = CustomComponentKind.TEXT, text = label)) }
            CustomIslandStore.setVisibility(id, CustomIslandVisibility.ALWAYS)
            CustomIslandStore.setIslandActive(id, true)
            compose.runOnIdle {
                OverlayPreferences.setExpandedBackgroundOpacity(activity, 1f)
                OverlayPreferences.setFingerprintOpening(activity, FingerprintOpening(dodge, 29f))
                OverlayPreferences.setExpandedListLayout(activity, false, lock.copy(bottomPercent = 26))
                OverlayPreferences.setExpandedListLayout(activity, true, target.copy(bottomPercent = 6))
                controller.show(OverlayPresentation.LOCK_LIST)
            }
            val text = compose.onNodeWithText(label, useUnmergedTree = true)
            fun top() = text.fetchSemanticsNode().positionOnScreen.y
            val initial = top()
            compose.mainClock.autoAdvance = false
            fun move(mode: OverlayPresentation): List<Float> {
                val start = top()
                compose.runOnIdle { controller.show(mode) }
                val path = mutableListOf(start, top())
                repeat(48) { frame ->
                    if (frame == 14 && mode == OverlayPresentation.LOCK_LIST) {
                        CustomIslandStore.setIslandActive(incoming, true)
                    }
                    compose.mainClock.advanceTimeByFrame()
                    path.add(top())
                }
                compose.mainClock.advanceTimeBy(600)
                path.add(top())
                return path
            }
            val sleep = move(OverlayPresentation.AMBIENT_LIST)
            val wake = move(OverlayPresentation.LOCK_LIST)
            for (path in listOf(sleep, wake.reversed())) {
                val distance = path.last() - path.first()
                assertTrue("No travel $path", distance > 100f)
                assertTrue("Discontinuity $path", path.zipWithNext().all { (a, b) ->
                    b - a in -2f..(distance * .18f)
                })
            }
            assertEquals(initial, wake.last(), 2f)
            if (!dodge) {
                // The new leading card should grow above the settled rows without
                // briefly lifting them as the bottom-anchored window grows.
                val landed = wake.dropWhile { kotlin.math.abs(it - initial) > 2f }
                assertTrue("Rows bounced after wake $landed", landed.all { kotlin.math.abs(it - initial) <= 2f })
            }
            compose.onNodeWithText("New card", useUnmergedTree = true).assertIsDisplayed()
            // Returning to wrap-content must still allow live cards to grow.
            val card = compose.onNode(hasTestTag("expanded-list-card") and hasAnyDescendant(hasText(label)), useUnmergedTree = true)
            val height = card.fetchSemanticsNode().size.height
            compose.mainClock.autoAdvance = true
            CustomIslandStore.editComponents(id) { it + CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "New line") }
            compose.onNodeWithText("New line", useUnmergedTree = true).assertIsDisplayed()
            assertTrue(card.fetchSemanticsNode().size.height > height)
        } finally {
            compose.mainClock.autoAdvance = true
            compose.runOnUiThread { controller.destroy() }
            CustomIslandStore.remove(id)
            CustomIslandStore.remove(first)
            CustomIslandStore.remove(incoming)
            OverlayPreferences.setExpandedBackgroundOpacity(activity, opacity)
            OverlayPreferences.setFingerprintOpening(activity, opening)
            OverlayPreferences.setExpandedListLayout(activity, false, lockLayout)
            OverlayPreferences.setExpandedListLayout(activity, true, aodLayout)
        }
    }
}
