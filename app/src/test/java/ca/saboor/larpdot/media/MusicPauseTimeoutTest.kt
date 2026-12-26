package ca.saboor.larpdot.media

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicPauseTimeoutTest {
    @Test fun wakeRechecksElapsedTimeAndRespectsAnExtension() = runBlocking {
        val seconds = MutableStateFlow(5)
        val screenOn = MutableStateFlow(true)
        var now = 1_000L
        val checked = Channel<Unit>(Channel.CONFLATED)
        val job = launch {
            MediaPlaybackState.awaitPauseTimeout(1_000L, seconds, screenOn) {
                checked.trySend(Unit)
                now
            }
        }
        withTimeout(5_000) {
            checked.receive()
            seconds.value = 30
            checked.receive()
            now = 8_000L
            screenOn.value = false
            checked.receive()
            assertTrue(job.isActive)
            now = 32_000L
            screenOn.value = true
            job.join()
        }
    }

    @Test fun alwaysCanBeShortenedOrCancelledWithoutWaitingForMetadata() = runBlocking {
        val seconds = MutableStateFlow(0)
        val screenOn = MutableStateFlow(true)
        val job = launch {
            MediaPlaybackState.awaitPauseTimeout(1_000L, seconds, screenOn) { 8_000L }
        }
        withTimeout(5_000) {
            seconds.subscriptionCount.first { it > 0 }
            seconds.value = 5
            job.join()

            seconds.value = 0
            val resumed = launch {
                MediaPlaybackState.awaitPauseTimeout(1_000L, seconds, screenOn) { 8_000L }
                error("Resuming playback should cancel the pending timeout")
            }
            seconds.subscriptionCount.first { it > 0 }
            resumed.cancelAndJoin()
        }
    }
}
