package ca.saboor.larpdot.media

import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpNextQueueTest {
    @Test fun replacedQueuesAndSessionsDoNotReuseOldTitles() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val first = MediaSession(context, "First")
        val second = MediaSession(context, "Second")
        fun item(id: Long, title: String) = MediaSession.QueueItem(
            MediaDescription.Builder().setTitle(title).build(), id,
        )
        fun playing(id: Long) = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0, 1f)
            .setActiveQueueItemId(id)
            .build()
        fun attach(session: MediaSession, next: String) {
            instrumentation.runOnMainSync {
                session.setQueue(listOf(item(1, "Item"), item(2, next), item(3, "Last")))
                session.setPlaybackState(playing(1))
                MediaPlaybackState.updateFromControllers(listOf(session.controller))
            }
        }
        suspend fun expect(title: String?) {
            withTimeout(5_000) { MediaPlaybackState.currentTrack.first { it.upNext?.title == title } }
        }
        try {
            attach(first, "Original")
            expect("Original")
            first.setQueue(listOf(item(1, "Item"), item(2, "Replacement")))
            expect("Replacement")
            attach(second, "Other session")
            expect("Other session")
            second.setPlaybackState(playing(2))
            expect("Last")
            // Metadata can arrive before the queue ID is updated.
            second.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Item").build())
            expect("Other session")
            second.setQueue(emptyList())
            expect(null)
        } finally {
            instrumentation.runOnMainSync {
                MediaPlaybackState.clear()
                first.release()
                second.release()
            }
        }
    }
}
