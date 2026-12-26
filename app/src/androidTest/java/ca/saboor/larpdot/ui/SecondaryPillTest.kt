package ca.saboor.larpdot.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as Pixel
import android.graphics.Paint
import android.graphics.drawable.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntRect
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.CustomIslandSources
import ca.saboor.larpdot.service.CustomNotification
import ca.saboor.larpdot.service.StatusBarIconBounds
import ca.saboor.larpdot.service.loadNotificationSmallIconBitmap
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.IslandCandidate
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.IslandStack
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.LocalLockedIslandSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SecondaryPillTest {
    @get:Rule val compose = createComposeRule()

    @Test fun smallBitmapDoesNotStretchDuringIconDecode() {
        val bitmap = Bitmap.createBitmap(36, 12, Bitmap.Config.ARGB_8888).apply { eraseColor(Pixel.WHITE) }
        val icon = Icon.createWithBitmap(bitmap)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val decoded = requireNotNull(loadNotificationSmallIconBitmap(context, icon))
        assertEquals(3f, decoded.width.toFloat() / decoded.height, 0.01f)
    }

    @Test fun customNotificationRevealsWideIconAndLabel() = checkSwipe(custom = true)

    @Test fun liveUpdateRevealsWideIconAndLabel() = checkSwipe(custom = false)

    @Test fun smallPillKeepsTheFullTextLine() = checkSwipe(custom = true, thickness = 20f)

    private fun checkSwipe(custom: Boolean, thickness: Float = 28f) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val metrics = context.resources.displayMetrics
        val d = metrics.density
        val label = "Pick up in"
        // A wide mark centered in a square, transparent notification drawable.
        val bitmap = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawRect(3f, 40f, 117f, 80f, Paint().apply { color = Pixel.WHITE })
        }
        val icon = Icon.createWithBitmap(bitmap)
        val notification = CustomNotification(
            "ride", context.packageName, "rides", label, "", 1L, emptyList(), smallIcon = icon,
        )
        val sources = CustomIslandSources(MediaTrackInfo(), null, notification, null, notification.packageName)
        val island = CustomIsland(
            id = "ride",
            left = CustomIslandSlot(image = CustomIslandImage.NOTIFICATION_ICON, width = 24, height = 24),
            right = CustomIslandSlot(text = label, width = 96, height = 24),
        )
        val activity = NotificationActivityInfo(
            "ride", context.packageName, "Taxi", label, "", NotificationActivityKind.LIVE_UPDATE,
            null, null, false, null, false, 1L, null, emptyList(),
            notificationIcon = loadNotificationSmallIconBitmap(context, icon), shortCriticalText = label,
            notificationColor = Pixel.WHITE,
        )
        val slot = if (custom) IslandSlot(IslandType.CUSTOM, customIslandId = island.id)
            else IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = activity.key)
        val stack = IslandStack(listOf(
            IslandCandidate("light", 2, IslandSlot(IslandType.FLASHLIGHT)),
            IslandCandidate("ride", 1, slot),
        ))
        lateinit var bubble: Rect
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLockedIslandSources provides sources) {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        CompactIslandOverlay(
                            cutoutInfo = CutoutInfo(metrics.widthPixels / 2f, 24f * d, thickness * d / 2, true),
                            mediaInfo = sources.media, visibleStack = stack,
                            eligibleActivities = if (custom) emptyList() else listOf(activity),
                            notificationActivity = activity.takeUnless { custom },
                            customIslands = if (custom) listOf(island) else emptyList(),
                            onExpand = { _, _, _ -> }, onExitStateChanged = {},
                            onSecondaryFrameChanged = { _, frame -> bubble = frame.bounds },
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1500)
        val closed = compose.runOnIdle { bubble }
        assertEquals(closed.height, closed.width, 1f)
        compose.onRoot().performTouchInput {
            swipe(closed.center, closed.center + Offset(90f * d, 0f), durationMillis = 280L)
        }
        compose.mainClock.advanceTimeBy(1300)
        val open = compose.runOnIdle { bubble }
        val description = if (custom) CustomIslandImage.NOTIFICATION_ICON.label else activity.appName
        val iconNode = compose.onNodeWithContentDescription(description, useUnmergedTree = true)
        val labelNode = compose.onNodeWithText(label, useUnmergedTree = true)
        val mark = iconNode.fetchSemanticsNode().boundsInRoot
        val text = labelNode.fetchSemanticsNode().boundsInRoot
        val bounds = "bubble=$open mark=$mark text=$text"
        assertEquals(bounds, 2.85f, mark.width / mark.height, 0.08f)
        val expectedHeight = if (thickness == 20f) 12f else 16f
        assertEquals(bounds, expectedHeight * d, mark.height, 1f)
        if (thickness == 20f) assertTrue(bounds, text.height > mark.height)
        val top = mark.top - open.top
        assertEquals(bounds, (thickness - expectedHeight) * d / 2, top, 1f)
        assertEquals(bounds, top, open.bottom - mark.bottom, 1f)
        assertEquals(bounds, top, mark.left - open.left, 1f)
        assertEquals(bounds, top, open.right - text.right, 1f)
        assertTrue(bounds, (text.left - mark.right) / d in 3f..8f)

        // Status icons can take space after the user has opened the pill.
        val previous = StatusBarIconBounds.visible.value
        val center = metrics.widthPixels / 2
        val room = (102f * d).toInt()
        try {
            StatusBarIconBounds.visible.value = listOf(
                IntRect(0, 0, center - room, closed.bottom.toInt()),
                IntRect(center + room, 0, metrics.widthPixels, closed.bottom.toInt()),
            )
            compose.mainClock.advanceTimeBy(1300)
            val narrowMark = iconNode.fetchSemanticsNode().boundsInRoot
            val narrowText = labelNode.fetchSemanticsNode().boundsInRoot
            assertTrue(narrowMark.width < mark.width)
            assertTrue(narrowText.width > 34f * d)
            assertTrue(narrowText.left - narrowMark.right >= 3f * d)

            // Even a completely occupied status bar must leave the revealed
            // label readable, without changing the resting size of the dot.
            StatusBarIconBounds.visible.value = listOf(
                IntRect(0, 0, center, closed.bottom.toInt()),
                IntRect(center, 0, metrics.widthPixels, closed.bottom.toInt()),
            )
            compose.mainClock.advanceTimeBy(1500)
            val crowded = labelNode.fetchSemanticsNode().boundsInRoot
            assertTrue("Revealed label $crowded in $bubble", crowded.width >= 34f * d)
            assertTrue(crowded.left >= bubble.left && crowded.right <= bubble.right)
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }
}
