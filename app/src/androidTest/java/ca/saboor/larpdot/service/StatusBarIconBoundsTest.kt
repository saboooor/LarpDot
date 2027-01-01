package ca.saboor.larpdot.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.ui.unit.IntRect
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test

class StatusBarIconBoundsTest {
    @Test fun visibleIconsSurviveAnInvisibleComposeHolder() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val expected = mutableSetOf<IntRect>()
        var cleared = false
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                fun View.node(id: String? = null, visible: Boolean = true, update: (AccessibilityNodeInfo) -> Unit = {}) {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    accessibilityDelegate = object : View.AccessibilityDelegate() {
                        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                            super.onInitializeAccessibilityNodeInfo(host, info)
                            info.isVisibleToUser = visible
                            info.viewIdResourceName = id?.let { "com.android.systemui:id/$it" }
                            update(info)
                        }
                    }
                }
                val holder = FrameLayout(activity).apply { node(visible = false) }
                val start = FrameLayout(activity).apply { node("status_bar_start_side_content") }
                val key = View(activity).apply { node() }
                val end = FrameLayout(activity).apply {
                    node("system_icons") { if (cleared) it.removeChild(key) }
                }
                val clock = TextView(activity).apply {
                    node { if (cleared) it.setBoundsInScreen(android.graphics.Rect(10, 15, 76, 45)) }
                }
                start.addView(clock, 90, 50)
                end.addView(key, FrameLayout.LayoutParams(40, 40).apply { leftMargin = 300 })
                end.addView(View(activity).apply { node(visible = false) }, 120, 60)
                holder.addView(start)
                holder.addView(end)
                activity.setContentView(holder)
                holder.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    expected.clear()
                    for (icon in listOf(clock, key)) {
                        val (x, y) = IntArray(2).also { icon.getLocationOnScreen(it) }
                        expected += IntRect(x, y, x + icon.width, y + icon.height)
                    }
                }
            }
            instrumentation.waitForIdleSync()
            val actual = mutableSetOf<IntRect>()
            val deadline = android.os.SystemClock.uptimeMillis() + 3000
            do {
                val root = automation.rootInActiveWindow
                if (root?.packageName == instrumentation.targetContext.packageName) {
                    actual.clear()
                    StatusBarIconBounds.collectIcons(root, actual)
                    if (actual.size == 2) break
                }
                android.os.SystemClock.sleep(50)
            } while (android.os.SystemClock.uptimeMillis() < deadline)
            assertEquals(2, expected.size)
            assertEquals(expected, actual)
            // SystemUI can change its icon list and clock without a window event.
            scenario.onActivity { cleared = true }
            actual.clear()
            StatusBarIconBounds.collectIcons(requireNotNull(automation.rootInActiveWindow), actual)
            assertEquals(setOf(IntRect(10, 15, 76, 45)), actual)
        }
    }

    @Test fun launcherExposesVisibleIconsOnBothSides() {
        // OEMs can omit the icon tree. This fixture targets a known AOSP emulator in portrait.
        assumeTrue(InstrumentationRegistry.getArguments().getString("statusBarFixture") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val info = automation.serviceInfo
        val originalFlags = info.flags
        try {
            info.flags = originalFlags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            automation.serviceInfo = info
            val middle = instrumentation.targetContext.resources.displayMetrics.widthPixels / 2
            // Android 8 can report just the launcher until the next window change.
            // Wait for accessibility events from the round trip to settle before sampling.
            if (android.os.Build.VERSION.SDK_INT < 28) {
                ActivityScenario.launch(ComponentActivity::class.java).use { instrumentation.waitForIdleSync() }
                automation.waitForIdle(100, 5000)
            }
            val deadline = android.os.SystemClock.uptimeMillis() + 5000
            do {
                val icons = StatusBarIconBounds.read(automation.windows.orEmpty())
                if (icons.any { it.right <= middle } && icons.any { it.left >= middle }) return
                android.os.SystemClock.sleep(100)
            } while (android.os.SystemClock.uptimeMillis() < deadline)
            fail("No status-bar icons found on both sides of the camera")
        } finally {
            info.flags = originalFlags
            automation.serviceInfo = info
        }
    }
}
