package ca.saboor.larpdot.notification

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.media.MediaPlaybackState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlayerActivityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val pkg = "com.example.mixed"

    private fun notice(vararg actions: String) = Notification.Builder(context, "fixture")
        .setContentTitle("Test activity")
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setOngoing(true)
        .apply {
            actions.forEach { addAction(Notification.Action.Builder(null, it, null).build()) }
        }

    private fun withPlayer(test: () -> Unit) {
        try {
            instrumentation.runOnMainSync {
                MediaPlaybackState.updateNotificationMetadata("Test item", "Artist", null, pkg)
            }
            assertEquals(pkg, MediaPlaybackState.currentTrack.value.playerPackageName)
            test()
        } finally {
            instrumentation.runOnMainSync { MediaPlaybackState.clear() }
        }
    }

    @Test fun unrelatedDownloadsAndNavigationStillPublishWhilePlaying() = withPlayer {
        fun check(notification: Notification, kind: NotificationActivityKind) {
            val sbn = StatusBarNotification(
                pkg, pkg, 1, null, Process.myUid(), Process.myPid(), 0,
                notification, Process.myUserHandle(), 1L,
            )
            try {
                NotificationActivityState.update(context, sbn, allowAnnouncement = false)
                assertEquals(kind, NotificationActivityState.eligibleActivities.value
                    .firstOrNull { it.key == sbn.key }?.kind)
            } finally {
                NotificationActivityState.remove(sbn.key)
            }
        }

        check(notice().setProgress(100, 25, false).build(), NotificationActivityKind.PROGRESS)
        check(notice("Pause", "Stop").setProgress(100, 50, false).build(), NotificationActivityKind.PROGRESS)
        check(
            notice("Stop navigation").setCategory(Notification.CATEGORY_NAVIGATION).build(),
            NotificationActivityKind.NAVIGATION,
        )
        check(notice("Resume").setCategory(Notification.CATEGORY_CALL).build(), NotificationActivityKind.CALL)
        assertFalse(NotificationActivityState.isMediaOrInternalNotification(
            notice("Like").setCategory(Notification.CATEGORY_MESSAGE).build(), pkg,
        ))
    }

    @Test fun explicitTransportAndPlaybackControlsStillBelongToMusic() = withPlayer {
        fun filtered(notification: Notification) =
            NotificationActivityState.isMediaOrInternalNotification(notification, pkg)

        assertTrue(filtered(notice().setCategory(Notification.CATEGORY_TRANSPORT).build()))
        assertTrue(filtered(notice().setStyle(Notification.MediaStyle()).build()))
        assertTrue(filtered(notice("Previous", "Pause", "Next").setProgress(100, 40, false).build()))
        assertTrue(filtered(notice("Pause").build()))
    }

    @Test fun transferControlsAreNotPlaybackEvidenceInAnInactiveMusicApp() {
        val download = notice("Resume download", "Stop").setProgress(0, 0, true).build()
        assertFalse(NotificationActivityState.isMediaOrInternalNotification(download, "com.example.music"))
    }
}
