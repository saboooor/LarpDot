package ca.saboor.larpdot.service

import android.app.Activity
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager.LayoutParams
import android.view.inspector.WindowInspector
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.IntRect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the actual forwarding view inside our own test Activity, without overlay permissions. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 30)
class IslandTouchWindowTest {
    @get:Rule val compose = createComposeRule()

    private val View.params get() = layoutParams as LayoutParams

    private class Touch(private val view: View) {
        private val density = view.resources.displayMetrics.density
        private val origin = IntArray(2).also { view.getLocationOnScreen(it) }
        private var time = SystemClock.uptimeMillis() - 2000L
        private var down = time

        fun send(action: Int, yDp: Float, xDp: Float = 0f, afterMs: Long = 120L) {
            time += afterMs
            if (action == MotionEvent.ACTION_DOWN) down = time
            val event = MotionEvent.obtain(down, time, action, origin[0] + view.width / 2f + xDp * density,
                origin[1] + yDp * density, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
                offsetLocation(-origin[0].toFloat(), -origin[1].toFloat())
            }
            try {
                // Outside taps collapse the island but belong to the window underneath.
                assertEquals("Touch action $action at $yDp dp", action != MotionEvent.ACTION_OUTSIDE,
                    view.dispatchTouchEvent(event))
            } finally {
                event.recycle()
            }
        }
    }

    private fun withIsland(
        compact: Boolean = false,
        test: (IslandOverlayViewController, View, Touch) -> Unit,
    ) {
        lateinit var activity: Activity
        compose.setContent { activity = checkNotNull(LocalActivity.current) }
        val type = LayoutParams.TYPE_APPLICATION_PANEL
        val settings = CustomIslandStore.settings.value
        val id = checkNotNull(CustomIslandStore.openSwipeDownEditor())
        val primary = if (compact) checkNotNull(CustomIslandStore.create()) else null
        val controller = compose.runOnIdle { IslandOverlayViewController(activity, type) }
        try {
            compose.runOnIdle {
                // A saved compact card can treat the idle swipe fixture's UP as its own tap.
                settings.activeIslands.forEach { CustomIslandStore.setIslandActive(it.id, false) }
                if (primary != null) {
                    CustomIslandStore.editComponents(primary) {
                        listOf(CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Recording"))
                    }
                    CustomIslandStore.setVisibility(primary, CustomIslandVisibility.ALWAYS)
                    CustomIslandStore.setIslandActive(primary, true)
                }
                CustomIslandStore.setCampfire(id, true)
                CustomIslandStore.setSwipeDownEnabled(true)
                controller.show()
            }
            fun touchView() = WindowInspector.getGlobalWindowViews().firstOrNull {
                it.javaClass == View::class.java && it.params.type == type && it.isShown && it.width > 1
            }
            compose.waitUntil(5000) { compose.runOnUiThread {
                touchView() != null && (!compact || controller.compactIslandRightEdgePxFlow.value > 0f)
            } }
            val view = compose.runOnIdle { checkNotNull(touchView()) }
            test(controller, view, compose.runOnIdle { Touch(view) })
        } finally {
            compose.runOnIdle {
                controller.destroy()
                if (primary != null) CustomIslandStore.remove(primary)
                settings.activeIslands.forEach { CustomIslandStore.setIslandActive(it.id, true) }
                CustomIslandStore.setCampfire(id, settings.existingSwipeDownIsland?.showCampfire == true)
                CustomIslandStore.setSwipeDownEnabled(settings.swipeDownIsland != null)
            }
        }
    }

    @Test fun topPressGetsStatusBarControlBeforeTheFirstMove() = withIsland { _, view, touch ->
        var controls = 0
        val listener = WindowInsetsController.OnControllableInsetsChangedListener { _, types ->
            controls = types
        }
        compose.runOnIdle {
            assertFalse(view.hasWindowFocus())
            view.windowInsetsController!!.addOnControllableInsetsChangedListener(listener)
            touch.send(MotionEvent.ACTION_DOWN, 7f)
            assertEquals(0, view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        }
        try {
            // Focus and controllable insets can arrive in either order.
            compose.waitUntil(1800) { compose.runOnUiThread {
                view.hasWindowFocus() && controls and WindowInsets.Type.statusBars() != 0
            } }
            compose.runOnUiThread {
                touch.send(MotionEvent.ACTION_MOVE, 48f, afterMs = 40L)
                touch.send(MotionEvent.ACTION_CANCEL, 48f)
            }
            compose.waitUntil(1800) { compose.runOnUiThread { !view.hasWindowFocus() } }
        } finally {
            compose.runOnUiThread { view.windowInsetsController?.removeOnControllableInsetsChangedListener(listener) }
        }
    }

    @Test fun heldPullKeepsTheSameWindowAndCancelCannotOpenSearch() = withIsland(compact = true) { controller, view, touch ->
        val original = compose.runOnIdle { view.params }
        val behavior = compose.runOnIdle { view.windowInsetsController!!.systemBarsBehavior }
        compose.runOnIdle {
            assertTrue(view.params.flags and LayoutParams.FLAG_NOT_FOCUSABLE != 0)
            touch.send(MotionEvent.ACTION_DOWN, 8f)
            assertEquals(0, view.params.flags and LayoutParams.FLAG_NOT_FOCUSABLE)
            touch.send(MotionEvent.ACTION_MOVE, 19f, afterMs = 25L)
            assertEquals(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                view.windowInsetsController!!.systemBarsBehavior)
            assertTrue(view.params.flags and LayoutParams.FLAG_ALT_FOCUSABLE_IM != 0)
            assertTrue(view.params.flags and LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
            assertEquals(0, view.params.flags and LayoutParams.FLAG_NOT_FOCUSABLE)
            touch.send(MotionEvent.ACTION_MOVE, 90f)
            controller.updateOverlayLayout()
        }
        compose.runOnIdle {
            assertTrue(controller.isExpandedOrMorphingFlow.value)
            assertTrue(view.isShown)
            assertEquals(listOf(original.x, original.y, original.width, original.height),
                view.params.let { listOf(it.x, it.y, it.width, it.height) })
            touch.send(MotionEvent.ACTION_MOVE, 80f)
            touch.send(MotionEvent.ACTION_CANCEL, 0f)
            assertEquals(original.flags, view.params.flags)
            assertEquals(behavior, view.windowInsetsController!!.systemBarsBehavior)
        }
        compose.waitUntil(5000) { !controller.isExpandedOrMorphingFlow.value }
        compose.runOnIdle {
            assertEquals(0, view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
            assertTrue(view.isShown)
        }
    }

    @Test fun aLongHoldReleasesWindowFocusAndKeepsTrackingOutsideTheIsland() = withIsland { controller, view, touch ->
        compose.runOnIdle {
            touch.send(MotionEvent.ACTION_DOWN, 8f)
            touch.send(MotionEvent.ACTION_MOVE, 40f)
            assertEquals(0, view.params.flags and LayoutParams.FLAG_NOT_FOCUSABLE)
        }
        compose.waitUntil(2500) { compose.runOnUiThread {
            view.params.flags and LayoutParams.FLAG_NOT_FOCUSABLE != 0
        } }
        compose.runOnIdle {
            assertTrue(controller.isExpandedOrMorphingFlow.value)
            touch.send(MotionEvent.ACTION_MOVE, 140f)
            touch.send(MotionEvent.ACTION_MOVE, 12f)
            touch.send(MotionEvent.ACTION_UP, 12f)
        }
        compose.waitUntil(5000) { !controller.isExpandedOrMorphingFlow.value }
    }

    @Test fun idleTapAndUpwardSwipeReleaseTheWindowWithoutOpeningCampfire() = withIsland { controller, view, touch ->
        compose.runOnIdle {
            val flags = view.params.flags
            touch.send(MotionEvent.ACTION_DOWN, 8f)
            touch.send(MotionEvent.ACTION_UP, 8f, afterMs = 40L)
            assertEquals(flags, view.params.flags)
            touch.send(MotionEvent.ACTION_DOWN, 12f)
            touch.send(MotionEvent.ACTION_MOVE, -8f, afterMs = 30L)
            assertEquals(flags, view.params.flags)
            touch.send(MotionEvent.ACTION_UP, -12f)
            assertFalse(controller.isExpandedOrMorphingFlow.value)
        }
    }

    @Test fun fastPullWithPauseFollowsTheFingerUntilRelease() = withIsland { controller, view, touch ->
        compose.runOnIdle {
            touch.send(MotionEvent.ACTION_DOWN, 8f)
            touch.send(MotionEvent.ACTION_MOVE, 95f, afterMs = 45L)
        }
        compose.runOnIdle {
            assertTrue(controller.isExpandedOrMorphingFlow.value)
            assertEquals(0, view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
            touch.send(MotionEvent.ACTION_UP, 95f, afterMs = 320L)
        }
        compose.waitUntil(5000) { compose.runOnUiThread {
            view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0
        } }
    }

    @Test fun sidewaysDragsReturnControlToTheForegroundWindow() = withIsland { controller, view, touch ->
        compose.runOnIdle {
            touch.send(MotionEvent.ACTION_DOWN, 8f)
            touch.send(MotionEvent.ACTION_MOVE, 15f, xDp = 32f)
            assertTrue(view.params.flags and LayoutParams.FLAG_NOT_FOCUSABLE != 0)
            assertFalse(controller.isExpandedOrMorphingFlow.value)
            touch.send(MotionEvent.ACTION_UP, 15f, xDp = 32f)
        }
    }

    @Test fun pointerReorderingAndHandoffKeepTheSameDisplacement() {
        val pointer = IslandTouchPointer()
        fun event(action: Int, vararg fingers: Pair<Int, Float>) {
            val properties = Array(fingers.size) { i -> MotionEvent.PointerProperties().apply {
                id = fingers[i].first
                toolType = MotionEvent.TOOL_TYPE_FINGER
            } }
            val coords = Array(fingers.size) { i -> MotionEvent.PointerCoords().apply {
                x = 100f
                y = fingers[i].second
            } }
            val motion = MotionEvent.obtain(0L, 1L, action, fingers.size, properties, coords,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try {
                motion.offsetLocation(0f, -25f)
                if (action == MotionEvent.ACTION_DOWN) pointer.start(motion) else pointer.sample(motion)
                if (motion.actionMasked == MotionEvent.ACTION_POINTER_UP) pointer.handOff(motion)
            } finally {
                motion.recycle()
            }
        }
        event(MotionEvent.ACTION_DOWN, 3 to 30f)
        event(MotionEvent.ACTION_POINTER_DOWN, 9 to 300f, 3 to 50f)
        event(MotionEvent.ACTION_MOVE, 9 to 340f, 3 to 80f)
        assertEquals(50f, pointer.delta.y, 0f)
        event(MotionEvent.ACTION_POINTER_UP, 3 to 80f, 9 to 340f)
        assertEquals(9, pointer.id)
        event(MotionEvent.ACTION_MOVE, 9 to 330f)
        assertEquals(40f, pointer.delta.y, 0f)
    }

    @Test fun aShortFlickOpensCampfireEvenWhenTheLastMoveStopsBeforeLift() = withIsland { controller, view, touch ->
        compose.runOnIdle {
            touch.send(MotionEvent.ACTION_DOWN, 5f)
            touch.send(MotionEvent.ACTION_MOVE, 17f, afterMs = 32L)
            touch.send(MotionEvent.ACTION_UP, 17f, afterMs = 55L)
        }
        compose.waitUntil(5000) { compose.runOnUiThread {
            controller.isExpandedOrMorphingFlow.value && view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0
        } }
    }

    @Test fun tappingOutsideCollapsesTheExpandedIsland() = withIsland { controller, view, touch ->
        compose.runOnIdle {
            touch.send(MotionEvent.ACTION_DOWN, 5f)
            touch.send(MotionEvent.ACTION_UP, 24f, afterMs = 32L)
        }
        compose.waitUntil(5000) { compose.runOnUiThread {
            controller.isExpandedOrMorphingFlow.value && view.isShown &&
                view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0
        } }
        compose.runOnIdle { touch.send(MotionEvent.ACTION_OUTSIDE, 0f) }
        compose.waitUntil(5000) { !controller.isExpandedOrMorphingFlow.value }
    }

    @Test fun crowdedIslandReleasesItsTouchAreaButKeepsTheCameraGesture() = withIsland(compact = true) { controller, view, _ ->
        val previous = StatusBarIconBounds.visible.value
        val width = view.resources.displayMetrics.widthPixels
        try {
            StatusBarIconBounds.visible.value = listOf(IntRect(0, 0, width, width / 4))
            compose.waitUntil(5000) { controller.compactIslandRightEdgePxFlow.value == 0f }
            compose.runOnIdle {
                assertTrue(view.isShown)
                val touch = Touch(view)
                touch.send(MotionEvent.ACTION_DOWN, 5f)
                touch.send(MotionEvent.ACTION_MOVE, 17f, afterMs = 32L)
                touch.send(MotionEvent.ACTION_UP, 17f, afterMs = 55L)
            }
            compose.waitUntil(5000) { compose.runOnUiThread {
                view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0
            } }
        } finally {
            StatusBarIconBounds.visible.value = previous
        }
    }

    @Test fun aFlickCanFinishBeforeTheFirstMoveOnALiveIsland() = withIsland(compact = true) { _, view, touch ->
        compose.runOnIdle {
            touch.send(MotionEvent.ACTION_DOWN, 12f)
            touch.send(MotionEvent.ACTION_UP, 24f, afterMs = 32L)
        }
        compose.waitUntil(5000) { compose.runOnUiThread {
            view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0
        } }
    }

    @Test fun aSlowShortSwipeDoesNotOpenCampfire() = withIsland { controller, _, touch ->
        compose.runOnIdle {
            touch.send(MotionEvent.ACTION_DOWN, 5f)
            touch.send(MotionEvent.ACTION_UP, 17f, afterMs = 300L)
            assertFalse(controller.isExpandedOrMorphingFlow.value)
        }
    }

    @Test fun nearbyRestartResumesButOnlyRealUpCommits() = withIsland { controller, view, touch ->
        compose.runOnIdle {
            touch.send(MotionEvent.ACTION_DOWN, 8f)
            touch.send(MotionEvent.ACTION_MOVE, 28f)
            touch.send(MotionEvent.ACTION_CANCEL, 0f)
            touch.send(MotionEvent.ACTION_DOWN, 28f)
            touch.send(MotionEvent.ACTION_MOVE, 41f)
            assertTrue(controller.isExpandedOrMorphingFlow.value)
            assertEquals(0, view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
            touch.send(MotionEvent.ACTION_UP, 41f)
        }
        compose.waitUntil(5000) { compose.runOnUiThread {
            view.isShown && view.params.flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0
        } }
        compose.runOnIdle { assertTrue(view.params.flags and LayoutParams.FLAG_NOT_FOCUSABLE != 0) }
    }
}
