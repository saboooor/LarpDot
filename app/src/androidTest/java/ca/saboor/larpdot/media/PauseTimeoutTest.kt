package ca.saboor.larpdot.media

import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.OverlayPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PauseTimeoutTest {
    @Test fun changingTimeoutWhilePausedUsesTheOriginalPause() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val saved = OverlayPreferences.getMusicPauseTimeoutSeconds(context)
        val session = MediaSession(context, "PauseTimeoutTest")
        fun state(value: Int) = PlaybackState.Builder().setState(value, 0, 1f).build()
        try {
            instrumentation.runOnMainSync {
                MediaPlaybackState.initialize(context)
                OverlayPreferences.setMusicPauseTimeoutSeconds(context, 1)
                session.setMetadata(MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "Pause test").build())
                session.setPlaybackState(state(PlaybackState.STATE_PLAYING))
                MediaPlaybackState.updateFromControllers(listOf(session.controller))
                assertTrue(MediaPlaybackState.currentTrack.value.isPlaying)
                session.setPlaybackState(state(PlaybackState.STATE_PAUSED))
            }
            runBlocking {
                withTimeout(5_000) { MediaPlaybackState.currentTrack.first { !it.isPlaying } }
                assertTrue(MediaPlaybackState.isMusicActive.value)
                OverlayPreferences.setMusicPauseTimeoutSeconds(context, 0)
                assertNull(withTimeoutOrNull(1_500) { MediaPlaybackState.isMusicActive.first { !it } })

                // The original one-second deadline has passed. Do not grant another second.
                OverlayPreferences.setMusicPauseTimeoutSeconds(context, 1)
                withTimeout(800) { MediaPlaybackState.isMusicActive.first { !it } }
            }
        } finally {
            instrumentation.runOnMainSync {
                MediaPlaybackState.clear()
                session.release()
                OverlayPreferences.setMusicPauseTimeoutSeconds(context, saved)
            }
        }
    }
}
