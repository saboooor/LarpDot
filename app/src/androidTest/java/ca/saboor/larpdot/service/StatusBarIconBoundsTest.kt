package ca.saboor.larpdot.service

import android.accessibilityservice.AccessibilityServiceInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test

class StatusBarIconBoundsTest {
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
