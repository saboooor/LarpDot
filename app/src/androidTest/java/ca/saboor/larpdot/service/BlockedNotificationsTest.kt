package ca.saboor.larpdot.service

import android.app.Notification
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.notification.NotificationActivityState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BlockedNotificationsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val pkg = "com.example.blocked"

    private fun notification(id: Int) = StatusBarNotification(
        pkg, pkg, id, null, 10000, 0, 0,
        Notification.Builder(context, "fixture")
            .setContentTitle("Download $id")
            .setOngoing(true)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(100, id, false)
            .build(),
        UserHandle.getUserHandleForUid(10000), id.toLong(),
    )

    private fun withFilter(test: () -> Unit) {
        val enabled = OverlayPreferences.isAppBlacklistEnabled(context)
        val saved = OverlayPreferences.getBlacklistedPackages(context)
        try {
            OverlayPreferences.setBlacklistedPackages(context, saved - pkg)
            OverlayPreferences.setAppBlacklistEnabled(context, true)
            test()
        } finally {
            OverlayPreferences.setBlacklistedPackages(context, saved)
            OverlayPreferences.setAppBlacklistEnabled(context, enabled)
        }
    }

    @Test fun blockingRemovesActiveAndRecentCustomContentAndRejectsReposts() = withFilter {
        val active = notification(1)
        val removed = notification(2)
        val blocked = setOf(pkg)
        try {
            CustomIslandNotifications.post(active, context)
            CustomIslandNotifications.post(removed, context)
            CustomIslandNotifications.remove(removed.key)
            assertTrue(active.key in CustomIslandNotifications.active.value)
            assertTrue(CustomIslandNotifications.recent.value.any { it.key == removed.key })

            OverlayPreferences.addBlacklistedPackage(context, pkg)
            CustomIslandNotifications.removeBlocked(blocked)
            CustomIslandNotifications.post(active, context)
            assertFalse(active.key in CustomIslandNotifications.active.value)
            assertFalse(CustomIslandNotifications.recent.value.any { it.packageName == pkg })

            OverlayPreferences.setAppBlacklistEnabled(context, false)
            CustomIslandNotifications.post(active, context, allowAnnouncement = false)
            assertTrue(active.key in CustomIslandNotifications.active.value)
            assertTrue(active.key in CustomIslandNotifications.consumeSuppressedInitialAlertKeys())
        } finally {
            CustomIslandNotifications.removeBlocked(blocked)
        }
    }

    @Test fun unblockingAnExistingActivityDoesNotRepeatItsAnnouncement() = withFilter {
        val item = notification(3)
        val activities = NotificationActivityState
        try {
            activities.update(context, item)
            assertTrue(activities.eligibleActivities.value.any { it.key == item.key })
            OverlayPreferences.addBlacklistedPackage(context, pkg)
            activities.refreshVisibility()
            assertFalse(activities.eligibleActivities.value.any { it.key == item.key })
            activities.consumeSuppressedInitialAlertKeys()

            OverlayPreferences.removeBlacklistedPackage(context, pkg)
            activities.refreshVisibility()
            assertTrue(activities.eligibleActivities.value.any { it.key == item.key })
            assertTrue(item.key in activities.consumeSuppressedInitialAlertKeys())
        } finally {
            activities.remove(item.key)
        }
    }
}
