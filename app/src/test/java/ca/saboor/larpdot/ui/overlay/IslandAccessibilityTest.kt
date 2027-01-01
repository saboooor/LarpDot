package ca.saboor.larpdot.ui.overlay

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.ui.theme.LarpIcons
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], manifest = Config.NONE, application = Application::class)
class IslandAccessibilityTest {
    private val host = View(RuntimeEnvironment.getApplication())
    private val bridge = IslandAccessibility(host)
    private val events = mutableListOf<String>()
    private fun action(label: String, event: String) = CustomAccessibilityAction(label) {
        events += event
        true
    }

    private fun commands() = host.createAccessibilityNodeInfo().actionList.filter { it.label != null }
    private fun invoke(id: Int) = host.performAccessibilityAction(id, null)

    private fun OverlayTestComposition.expanded(key: String, request: Int = 1) {
        val app = RuntimeEnvironment.getApplication()
        // Identity tokens only. No app-provided action is invoked by this fixture.
        fun button(label: String, id: Int) = NotificationActivityAction(
            label,
            PendingIntent.getBroadcast(app, id, Intent("local.clock.test"), PendingIntent.FLAG_IMMUTABLE),
        )
        val clock = NotificationActivityInfo(
            key = key, packageName = "local.clock", appName = "Clock",
            title = "Private timer label", text = null, kind = NotificationActivityKind.TIMER,
            progress = null, progressMax = null, progressIndeterminate = false,
            chronometerBaseElapsedRealtime = 123_456L, chronometerCountsDown = true,
            postedAtMillis = 1L, contentIntent = null,
            actions = listOf(button("Dismiss", request), button("Add", 10), button("Add", 11)),
        )
        bridge.setMode(isExpanded = true, fallback = null)
        setContent {
            CompositionLocalProvider(LocalContext provides app, LocalIslandAccessibility provides bridge) {
                ExpandedIslandActions(
                    expandedType = IslandType.NOTIFICATION_ACTIVITY, customName = null, isPlaying = false,
                    notificationActivity = clock, activityActionsOpen = true, actionsInHeader = false,
                    onCollapse = { events += "collapse" },
                    sideActions = listOf(IslandSideAction("Dismiss", LarpIcons.Close) { events += "island" }),
                    revealActivityActions = null, onClosePanel = {},
                )
            }
        }
    }

    @Test fun expandedButtonsMatchTheVisibleNotificationCommandsEvenWhenTitlesRepeat() {
        OverlayTestComposition().use { composition ->
            composition.expanded("first")
            val labels = commands().map { it.label.toString() }
            assertEquals(2, labels.count { it.startsWith("Add") })
            assertTrue("Dismiss" in labels)
            assertTrue("Dismiss (notification)" in labels)
            assertEquals(labels.size, labels.distinct().size)
            assertFalse(host.contentDescription.toString().contains("Private"))
        }
    }

    @Test fun sameNamedExpandedCardsDoNotInheritEachOthersCommands() {
        OverlayTestComposition().use { composition ->
            composition.expanded("first")
            val first = commands().single { it.label == "Dismiss" }
            composition.expanded("second")
            val second = commands().single { it.label == "Dismiss" }
            assertNotEquals(first.id, second.id)
            assertFalse(invoke(first.id))
            assertTrue(invoke(second.id))
            assertEquals(listOf("island"), events)
        }
    }

    @Test fun replacingTheIntentBehindTheSameTitleInvalidatesTheOldButton() {
        OverlayTestComposition().use { composition ->
            composition.expanded("same", request = 1)
            val first = commands().map { it.id }
            composition.expanded("same", request = 2)
            assertNotEquals(first, commands().map { it.id })
        }
    }

    @Test fun islandAndNotificationDismissCommandsRemainSeparatelyAddressable() {
        bridge.setMode(isExpanded = true, fallback = null)
        bridge.update(ExpandedIslandAccessibilityOwner, "Expanded Live Activity", listOf(
            action("Dismiss", "island"), action("Dismiss", "clock"),
        ))
        val commands = commands()
        assertEquals(2, commands.size)
        assertNotEquals(commands.first().id, commands.last().id)
        assertNotEquals(commands.first().label, commands.last().label)
        assertTrue(invoke(commands.last().id))
        assertTrue(invoke(commands.first().id))
        assertEquals(listOf("clock", "island"), events)
    }

    @Test fun repeatedPrivateLabelsInSeparateBubblesHaveDistinctSpokenNames() {
        bridge.update("slot-a", "Live Activity", listOf(action("Expand Live Activity", "a")))
        bridge.update("slot-b", "Live Activity", listOf(action("Expand Live Activity", "b")))
        val commands = commands()
        assertEquals(2, commands.map { it.label }.distinct().size)
        assertTrue(invoke(commands.last().id))
        assertEquals(listOf("b"), events)
        bridge.remove("slot-b")
        assertFalse(invoke(commands.last().id))
        assertEquals("Live Activity", host.contentDescription)
    }

    @Test fun staleCommandCannotActOnTheNextIslandInTheSameSlot() {
        val owner = PrimaryIslandAccessibilityOwner
        bridge.update(owner, "Clock", listOf(action("Dismiss island", "old")))
        val previous = commands().single()
        bridge.update(owner, "Journey", listOf(action("Dismiss island", "new")))
        assertFalse(invoke(previous.id))
        assertTrue(events.isEmpty())
        assertTrue(invoke(commands().single().id))
        assertEquals(listOf("new"), events)
    }

    @Test fun hidingAndShowingANotificationButtonInvalidatesTheOldCommand() {
        val owner = ExpandedIslandAccessibilityOwner
        bridge.setMode(isExpanded = true, fallback = null)
        bridge.update(owner, "Expanded Live Activity", listOf(action("Stop", "old")))
        val previous = commands().single()
        bridge.update(owner, "Expanded Live Activity", listOf(action("Show actions", "reveal")))
        assertFalse(invoke(previous.id))
        bridge.update(owner, "Expanded Live Activity", listOf(action("Stop", "new")))
        assertFalse(invoke(previous.id))
        assertTrue(invoke(commands().single().id))
        assertEquals(listOf("new"), events)
    }

    @Test fun aRecompositionUpdatesTheHandlerWithoutChangingTheCommandId() {
        bridge.update("slot", "Clock", listOf(action("Pause", "stale")))
        val id = commands().single().id
        bridge.update("slot", "Clock", listOf(action("Pause", "current")))
        assertEquals(id, commands().single().id)
        assertTrue(invoke(id))
        assertEquals(listOf("current"), events)
    }

    @Test fun hiddenCommandsCannotRunAndAnEmptyCameraZoneKeepsItsFallback() {
        val click = AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.id
        bridge.setMode(isExpanded = false) { events += "camera" }
        assertTrue(invoke(click))
        bridge.update("slot", "Timer", listOf(action("Expand", "compact")))
        val compact = commands().single()
        bridge.setMode(isExpanded = true, fallback = null)
        assertFalse(invoke(compact.id))
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, host.importantForAccessibility)
        bridge.update(ExpandedIslandAccessibilityOwner, "Timer", listOf(action("Collapse", "expanded")))
        val expanded = commands().single()
        assertTrue(invoke(expanded.id))
        bridge.setMode(isExpanded = false) { events += "camera" }
        assertFalse(invoke(expanded.id))
        assertTrue(invoke(compact.id))
        assertEquals(listOf("camera", "expanded", "compact"), events)
    }
}
