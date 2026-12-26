package ca.saboor.larpdot.ui

import android.app.Notification
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.AmbientListContent
import ca.saboor.larpdot.service.CustomNotification
import ca.saboor.larpdot.service.collectAmbientUpdates
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AmbientListContentTest {
    private val download = NotificationActivityInfo(
        "job", "example", "Download", "Downloading", "File", NotificationActivityKind.PROGRESS,
        0, 100, false, null, false, 1L, null, emptyList(),
    )
    private val notification = CustomNotification(
        "job", "example", "downloads", "Downloading", "File", 1L, emptyList(),
        visibility = Notification.VISIBILITY_PUBLIC,
    )
    private val initial = AmbientListContent(
        MediaTrackInfo(title = "Song"), listOf(download), mapOf("job" to notification),
    )

    @Test fun continuousUpdatesShareOneDeadlineAndPublishTheLatestValues() = runTest {
        val input = MutableStateFlow(initial)
        val rendered = mutableListOf<Pair<Long, AmbientListContent>>()
        val collector = launch {
            input.collectAmbientUpdates(initial, { currentTime }) { rendered.add(currentTime to it) }
        }
        runCurrent()
        for (n in 1..45) {
            input.value = initial.copy(
                media = initial.media.copy(positionMs = n * 50L),
                activities = listOf(download.copy(progress = n)),
                notifications = mapOf("job" to notification.copy(text = "$n%")),
            )
            advanceTimeBy(50)
        }
        assertEquals(listOf(1_000L, 2_000L), rendered.map { it.first })
        assertEquals(listOf(20, 40), rendered.map { it.second.activities.single().progress })
        advanceTimeBy(60_000)
        assertEquals(3, rendered.size)
        assertEquals(3_000L to input.value, rendered.last())
        input.value = initial
        runCurrent()
        assertEquals(currentTime to initial, rendered.last())
        collector.cancelAndJoin()
    }

    @Test fun privacyAndRemovalSupersedePendingProgressImmediately() = runTest {
        val input = MutableStateFlow(initial)
        val rendered = mutableListOf<AmbientListContent>()
        val collector = launch { input.collectAmbientUpdates(initial, { currentTime }) { rendered.add(it) } }
        runCurrent()
        input.value = initial.copy(activities = listOf(download.copy(progress = 10)))
        advanceTimeBy(100)
        assertTrue(rendered.isEmpty())
        val secret = initial.copy(notifications = mapOf("job" to notification.copy(visibility = Notification.VISIBILITY_SECRET)))
        val ranked = initial.copy(notifications = mapOf("job" to notification.copy(
            lockscreenVisibilityOverride = Notification.VISIBILITY_PRIVATE,
        )))
        assertTrue(ranked.requiresImmediateUpdate(initial))
        val removed = secret.copy(activities = emptyList())
        val cleared = removed.copy(notifications = emptyMap())
        val stopped = cleared.copy(media = MediaTrackInfo())
        for (update in listOf(secret, removed, cleared, stopped)) {
            input.value = update
            runCurrent()
            assertEquals(update, rendered.last())
        }
        advanceTimeBy(2_000)
        assertEquals(listOf(secret, removed, cleared, stopped), rendered)
        collector.cancelAndJoin()
    }

    @Test fun cancelledOrRevertedChangesNeverReachTheNextScreen() = runTest {
        val input = MutableStateFlow(initial)
        val collector = launch { input.collectAmbientUpdates(initial, { currentTime }) { fail("Stale AOD update") } }
        runCurrent()
        val update = initial.copy(media = initial.media.copy(title = "Next track"))
        input.value = update
        advanceTimeBy(100)
        input.value = initial
        advanceTimeBy(1_000)
        // Start another AOD session and cancel its pending update on wake.
        collector.cancelAndJoin()
        val next = launch { input.collectAmbientUpdates(initial, { currentTime }) { fail("Update after wake") } }
        runCurrent()
        input.value = update
        advanceTimeBy(100)
        next.cancelAndJoin()
        advanceTimeBy(1_000)
    }
}
