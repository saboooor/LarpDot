package ca.saboor.larpdot.media

import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SessionPreviewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun metadata(title: String) = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, title).build()

    private fun withPlayers(block: (MediaSession, MediaSession) -> Unit) {
        val primary = MediaSession(instrumentation.targetContext, "Playing")
        val other = MediaSession(instrumentation.targetContext, "Paused")
        try {
            primary.setMetadata(metadata("Primary"))
            primary.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
            other.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 0, 1f).build())
            block(primary, other)
        } finally {
            instrumentation.runOnMainSync { MediaPlaybackState.clear() }
            primary.release()
            other.release()
        }
    }

    private fun attach(primary: MediaSession, other: MediaSession) {
        instrumentation.runOnMainSync {
            MediaPlaybackState.updateFromControllers(listOf(primary.controller, other.controller))
        }
    }

    private fun expectPreview(title: String?) {
        val track = runBlocking {
            withTimeout(5_000) {
                MediaPlaybackState.currentTrack.first {
                    it.nextSession?.title == title && it.sessionCount == if (title == null) 1 else 2
                }
            }
        }
        assertEquals("Primary", track.title)
    }

    @Test fun pausedPlayerCanGainAndLoseTrackMetadataWithoutAListChange() = withPlayers { primary, other ->
        attach(primary, other)
        expectPreview(null)
        other.setMetadata(metadata("Loaded"))
        expectPreview("Loaded")
        other.setMetadata(null)
        expectPreview(null)
    }

    @Test fun sameSessionTokenCanShowANewTrack() = withPlayers { primary, other ->
        other.setMetadata(metadata("First"))
        attach(primary, other)
        expectPreview("First")
        other.setMetadata(metadata("Second"))
        expectPreview("Second")
        instrumentation.runOnMainSync { MediaPlaybackState.switchSession() }
        val current = MediaPlaybackState.currentTrack.value
        assertEquals("Second", current.title)
        assertEquals("Primary", current.previousSession?.title)
        primary.setMetadata(metadata("Changed"))
        val changed = runBlocking {
            withTimeout(5_000) { MediaPlaybackState.currentTrack.first { it.previousSession?.title == "Changed" } }
        }
        assertEquals("Second", changed.title)
    }

    @Test fun directlyAttachedNeighborCanBecomeSwitchable() = withPlayers { primary, other ->
        instrumentation.runOnMainSync {
            MediaPlaybackState.updateFromControllers(listOf(primary.controller))
            assertFalse(MediaPlaybackState.attachDirectController(other.controller))
        }
        expectPreview(null)
        other.setMetadata(metadata("Loaded"))
        expectPreview("Loaded")
    }

    @Test fun closingTheSelectedPlayerPrefersTheRemainingPlayingSession() = withPlayers { primary, other ->
        val playing = MediaSession(instrumentation.targetContext, "Also playing")
        try {
            playing.setMetadata(metadata("Still playing"))
            playing.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
            instrumentation.runOnMainSync {
                MediaPlaybackState.updateFromControllers(listOf(primary.controller, other.controller, playing.controller))
            }
            expectPreview("Still playing")
            primary.release()
            val current = runBlocking {
                withTimeout(5_000) { MediaPlaybackState.currentTrack.first { it.title != "Primary" } }
            }
            assertEquals("Still playing", current.title)
            assertEquals(1, current.sessionCount)
        } finally {
            playing.release()
        }
    }

    @Test fun releasedPlayerIsRemovedWithoutWaitingForAnotherPlaybackEvent() = withPlayers { primary, other ->
        other.setMetadata(metadata("Pending"))
        attach(primary, other)
        expectPreview("Pending")
        other.release()
        expectPreview(null)
    }

    @Test fun remoteOutputFollowsRouteChangesAndTheSelectedPlayer() = withPlayers { primary, other ->
        fun expectOutput(title: String, remote: Boolean) {
            runBlocking {
                withTimeout(5_000) {
                    MediaPlaybackState.currentTrack.first { it.title == title && it.isRemotePlayback == remote }
                }
            }
        }
        val remote = object : VolumeProvider(VolumeProvider.VOLUME_CONTROL_FIXED, 1, 1) {}
        other.setMetadata(metadata("Cast"))
        other.setPlaybackToRemote(remote)
        attach(primary, other)
        expectOutput("Primary", false)
        instrumentation.runOnMainSync { MediaPlaybackState.switchSession() }
        expectOutput("Cast", true)
        other.setPlaybackToLocal(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        expectOutput("Cast", false)
        other.setPlaybackToRemote(remote)
        expectOutput("Cast", true)
        instrumentation.runOnMainSync { MediaPlaybackState.switchSession() }
        expectOutput("Primary", false)
    }
}
