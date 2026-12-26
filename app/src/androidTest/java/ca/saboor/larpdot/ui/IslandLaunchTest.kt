package ca.saboor.larpdot.ui

import android.app.PendingIntent
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.MainActivity
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.ui.overlay.islandLaunchOptions
import ca.saboor.larpdot.ui.overlay.openPlayerApp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class IslandLaunchTest {
    @get:Rule val compose = createComposeRule()

    @Test fun unusableSourcesKeepDefaultLaunchBehavior() {
        lateinit var view: View
        compose.setContent { view = LocalView.current }
        compose.runOnIdle {
            val bounds = Rect(12f, 16f, 76f, 64f)
            assertNull(view.islandLaunchOptions(bounds, reducedMotion = true))
            assertNull(view.islandLaunchOptions(null, reducedMotion = false))
            assertNull(view.islandLaunchOptions(Rect.Zero, reducedMotion = false))
            assertNull(View(view.context).islandLaunchOptions(bounds, reducedMotion = false))
        }
    }

    @Test fun mediaSessionOpensFromTheTappedBubble() = checkLaunch(media = true)

    @Test fun notificationOpensFromTheExpandedCard() = checkLaunch(media = false)

    @Suppress("DEPRECATION")
    @Test fun cancelledNotificationKeepsOnlyTheAnimationForTheLauncherFallback() {
        // The launcher may reuse the running test task, so inspect the actual start request.
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            var launcherOptions: Bundle? = null
            override fun startActivity(intent: Intent, options: Bundle?) {
                assertEquals(Intent.ACTION_MAIN, intent.action)
                launcherOptions = options
            }
        }
        val expired = PendingIntent.getActivity(context, 42, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE).also { it.cancel() }
        lateinit var view: View
        compose.setContent { view = LocalView.current }
        compose.runOnIdle {
            val options = requireNotNull(view.islandLaunchOptions(Rect(44f, 12f, 144f, 72f), reducedMotion = false))
            val expected = options.toBundle()
            assertTrue(NotificationActivityState.open(context, context.packageName, expired, options))
            val actual = requireNotNull(context.launcherOptions)
            assertEquals(expected.keySet(), actual.keySet())
            for (key in expected.keySet()) assertEquals(key, expected.get(key), actual.get(key))
        }
    }

    private fun checkLaunch(media: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        lateinit var view: View
        compose.setContent { view = LocalView.current }
        val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
        val target = PendingIntent.getActivity(
            context, 41, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val bounds = if (media) Rect(181f, 18f, 241f, 78f) else Rect(24f, 32f, 346f, 219f)
        val origin = IntArray(2)
        try {
            compose.runOnIdle {
                view.getLocationOnScreen(origin)
                val options = requireNotNull(view.islandLaunchOptions(bounds, reducedMotion = false))
                val launched = if (media) {
                    openPlayerApp(context, MediaTrackInfo(contentIntent = target), options)
                } else {
                    NotificationActivityState.open(context, context.packageName, target, options)
                }
                assertTrue(launched)
            }
            val activity = requireNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 5000))
            try {
                val expected = android.graphics.Rect(bounds.left.toInt(), bounds.top.toInt(),
                    bounds.right.toInt(), bounds.bottom.toInt()).apply { offset(origin[0], origin[1]) }
                assertEquals(expected, activity.intent.sourceBounds)
            } finally {
                instrumentation.runOnMainSync { activity.finish() }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            target.cancel()
        }
    }
}
