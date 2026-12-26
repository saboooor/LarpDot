package ca.saboor.larpdot.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationReplyAction
import ca.saboor.larpdot.service.ActivityMuteStore
import ca.saboor.larpdot.ui.components.LiveActivitiesPreview
import ca.saboor.larpdot.ui.components.LiveActivityPreviewSample
import ca.saboor.larpdot.ui.components.rememberActivityPreviewSample
import ca.saboor.larpdot.ui.overlay.CompactIslandFrame
import ca.saboor.larpdot.ui.overlay.ExpandedIslandSideActions
import ca.saboor.larpdot.ui.overlay.ExpandedNotificationActivityContent
import ca.saboor.larpdot.ui.overlay.islandSideActions
import ca.saboor.larpdot.ui.overlay.IslandSurfaceOverlay
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.LocalAmbientTime
import ca.saboor.larpdot.ui.overlay.expandedActivitySize
import ca.saboor.larpdot.ui.overlay.hasExpandableActions
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ActivityHeaderActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun fittingActionsSitBesideTextAndStayClickableWithoutASecondRow() {
        var clicked = ""
        val ambient = mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalAmbientTime provides if (ambient.value) 1L else null) {
                    val sample = rememberActivityPreviewSample(LiveActivityPreviewSample.LIVE_UPDATE)
                    val action = sample.actions.first()
                    val activity = sample.copy(title = "Order", text = "Ready", shortCriticalText = null,
                        progress = null, progressMax = null, actions = listOf(action.copy(title = "Map"), action.copy(title = "Call")))
                    val size = expandedActivitySize(activity, 350.dp, 220.dp, 32.dp, spanIconLeftOfCutout = true, preview = true)
                    ExpandedNotificationActivityContent(
                        activity, size.width, Modifier.size(size.width, size.height),
                        topContentInset = 32.dp, spanIconLeftOfCutout = true, preview = true,
                        actionsInHeader = size.actionsInHeader, actionsEnabled = true, actionsReveal = 1f,
                        onNotificationAction = { clicked = it.title },
                    )
                }
            }
        }
        val title = compose.onNodeWithText("Order").assertIsDisplayed().getUnclippedBoundsInRoot()
        val first = compose.onNodeWithText("Map").assertIsDisplayed().getUnclippedBoundsInRoot()
        val second = compose.onNodeWithText("Call").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("title=$title first=$first second=$second", first.left > title.right &&
            first.top < title.bottom && first.right < second.left && first.top == second.top)
        compose.onNodeWithText("Call").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals("Call", clicked)
            ambient.value = true
        }
        compose.onNodeWithText("Order").assertIsDisplayed()
        compose.onNodeWithText("Map").assertDoesNotExist()
        compose.onNodeWithText("Call").assertDoesNotExist()
    }

    @Test fun expandedOverlayShowsFittingActionsImmediately() {
        compose.setContent {
            MaterialTheme {
                val x = LocalWindowInfo.current.containerSize.width / 2f
                val activity = rememberActivityPreviewSample(LiveActivityPreviewSample.LIVE_UPDATE).copy(
                    title = "Ride", text = "Here", progress = null, progressMax = null, shortCriticalText = null,
                )
                IslandSurfaceOverlay(
                    cutoutInfo = CutoutInfo(x, 44f, 24f, true),
                    mediaInfo = MediaTrackInfo(), notificationActivity = activity,
                    expandedType = IslandType.NOTIFICATION_ACTIVITY, fromTinyDot = false, isExpanded = true,
                    sourceFrame = CompactIslandFrame(Rect(x - 44f, 20f, x + 44f, 68f)),
                    returnFrame = null, onCollapse = {}, onCompactHiddenChanged = {}, onExitFinished = {},
                    compactPressScale = ScaleFactor(1f, 1f), compactStretch = 0f,
                )
            }
        }
        val message = compose.onNodeWithText("Message").assertIsDisplayed().assertIsEnabled()
        val title = compose.onNodeWithText("Ride", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(message.getUnclippedBoundsInRoot().left > title.right)
    }

    @Test fun previewLeftSwipeUsesTheCardHeightAndKeepsManagementActionsLocal() {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(340.dp)) {
                    LiveActivitiesPreview(CutoutInfo(170f, 24f, 12f, true), LiveActivityPreviewSample.LIVE_UPDATE)
                }
            }
        }
        val card = compose.onNodeWithContentDescription("Expanded live activity preview")
        card.performTouchInput { swipeLeft() }
        val bounds = card.fetchSemanticsNode().boundsInRoot
        val top = compose.onNodeWithText("Dismiss").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val bottom = compose.onNodeWithText("Mute channel").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(bounds.top, top.top, 1f)
        assertEquals(bounds.bottom, bottom.bottom, 1f)
        compose.onNodeWithText("Snooze 1h").performClick()
        compose.onNodeWithText("Dismiss").assertDoesNotExist()
        assertFalse(ActivityMuteStore.isSnoozed("preview_live_update"))
    }

    @Test fun shortCardWithLargeTextKeepsAllThreeButtonsAccessible() {
        compose.setContent {
            val sample = rememberActivityPreviewSample(LiveActivityPreviewSample.LIVE_UPDATE)
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                ExpandedIslandSideActions(
                    actions = islandSideActions(sample, {}, {}, preview = true),
                    enabled = true,
                    modifier = Modifier.size(84.dp, 84.dp),
                )
            }
        }
        listOf("Dismiss", "Snooze 1h", "Mute channel").forEach {
            compose.onNodeWithContentDescription(it).assertIsDisplayed().assertHasClickAction()
        }
    }

    @Test fun narrowCardKeepsSwipeDownForActions() {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(240.dp)) {
                    LiveActivitiesPreview(CutoutInfo(120f, 24f, 12f, true), LiveActivityPreviewSample.LIVE_UPDATE)
                }
            }
        }
        compose.onNodeWithText("Message").assertDoesNotExist()
        compose.onNodeWithContentDescription("Expanded live activity preview").performTouchInput { swipeDown() }
        compose.onNodeWithText("Message").assertIsDisplayed()
    }

    @Test fun longLabelsAndTrailingContentCountTowardTheLimit() {
        compose.setContent {
            MaterialTheme {
                val sample = rememberActivityPreviewSample(LiveActivityPreviewSample.LIVE_UPDATE)
                val short = sample.copy(title = "Trip", text = "Soon", shortCriticalText = null,
                    progress = null, progressMax = null)
                val long = short.copy(actions = listOf(short.actions.first().copy(title = "Send a message to your driver")))
                val wide = expandedActivitySize(short, 330.dp, 220.dp, 0.dp, preview = true)
                val tight = expandedActivitySize(long, 250.dp, 220.dp, 0.dp, preview = true)
                assertTrue(wide.actionsInHeader)
                assertFalse(short.hasExpandableActions(wide.actionsInHeader))
                val reply = NotificationReplyAction("Reply", android.app.RemoteInput.Builder("message").build(),
                    short.actions.first().pendingIntent)
                assertTrue(short.copy(replyAction = reply).hasExpandableActions(wide.actionsInHeader))
                assertFalse(tight.actionsInHeader)
                assertTrue(long.hasExpandableActions(tight.actionsInHeader))
                val timer = rememberActivityPreviewSample(LiveActivityPreviewSample.TIMER)
                assertFalse(expandedActivitySize(timer, 320.dp, 220.dp, 0.dp, preview = true).actionsInHeader)
            }
        }
    }
}
