package ca.saboor.larpdot.notification

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.NavigationApproach
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationNotificationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Suppress("DEPRECATION") // Public constructor for a synthetic notification on API 26.
    private fun notice(title: String, text: String, summary: String?, chip: String?): StatusBarNotification {
        val pkg = "com.example.directions"
        val notification = Notification.Builder(context, "directions")
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(summary)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .build()
        if (chip != null) notification.extras.putCharSequence("android.shortCriticalText", chip)
        return StatusBarNotification(pkg, pkg, 14, null, Process.myUid(), Process.myPid(), 0,
            notification, Process.myUserHandle(), 1L)
    }

    @Test fun changingTheEtaOrRepeatingTheDistanceDoesNotAnnounceTheTurnAgain() {
        val tracker = NavigationApproach.Tracker()
        val first = notice("١٨٠\u202fm", "In 180 m, turn right onto Lake Road", "ETA 10:20", null)
        fun update(sbn: StatusBarNotification): Int {
            NotificationActivityState.update(context, sbn, allowAnnouncement = false)
            val activity = NotificationActivityState.eligibleActivities.value.single { it.key == sbn.key }
            assertEquals(NotificationActivityKind.NAVIGATION, activity.kind)
            assertTrue(activity.text.orEmpty().contains("ETA"))
            return tracker.update(listOf(activity), 200).size
        }
        try {
            assertEquals(1, update(first))
            assertEquals(0, update(notice("120 m", "Turn right onto Lake Road in 120 m", "ETA 10:21", null)))
            assertEquals(0, update(notice("Turn right onto Lake Road", "2 km remaining", "ETA 10:21", "90 m")))
            assertEquals(1, update(notice("Take exit 5", "2 km remaining", "ETA 10:21", "80 m")))
            assertEquals(0, update(notice("70 m remaining to destination", "ETA 10:22", null, "70 m")))
        } finally {
            NotificationActivityState.remove(first.key)
        }
    }
}
