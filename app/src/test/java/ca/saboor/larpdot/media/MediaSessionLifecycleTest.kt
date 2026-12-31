package ca.saboor.larpdot.media

import android.app.Application
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Looper
import ca.saboor.larpdot.service.OverlayPreferences
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], manifest = Config.NONE, application = Application::class)
class MediaSessionLifecycleTest {
    private val context = RuntimeEnvironment.getApplication()
    private val main = shadowOf(Looper.getMainLooper())
    private val current get() = MediaPlaybackState.currentTrack.value

    private fun playback(state: Int) = PlaybackState.Builder().setState(state, 0L, 1f).build()

    private fun player(title: String, state: Int): MediaController {
        val session = MediaSession(context, title)
        val controller = MediaController(context, session.sessionToken)
        shadowOf(controller).apply {
            setPackageName(context.packageName)
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build())
            setPlaybackState(playback(state))
        }
        return controller
    }

    private fun MediaController.report(state: Int) {
        shadowOf(this).executeOnPlaybackStateChanged(playback(state))
        main.idle()
    }

    @After fun tearDown() {
        MediaPlaybackState.clear()
        main.idle()
    }

    @Test fun anotherPlayingSessionPostingDoesNotOverrideAManualChoice() {
        val playing = player("Playing", PlaybackState.STATE_PLAYING)
        val paused = player("Paused", PlaybackState.STATE_PAUSED)
        MediaPlaybackState.updateFromControllers(listOf(playing, paused))
        MediaPlaybackState.switchToSession(1)
        assertEquals("Paused", current.title)
        assertFalse(MediaPlaybackState.attachDirectController(playing))
        assertEquals("Paused", current.title)
        main.idleFor(Duration.ofSeconds(16))
        assertTrue(MediaPlaybackState.attachDirectController(playing))
        assertEquals("Playing", current.title)
    }

    @Test fun lastPlayingNeighborPausingStartsTheSelectedPlayersTimeoutOnce() {
        OverlayPreferences.setMusicPauseTimeoutSeconds(context, 1)
        val playing = player("Playing", PlaybackState.STATE_PLAYING)
        val paused = player("Paused", PlaybackState.STATE_PAUSED)
        MediaPlaybackState.updateFromControllers(listOf(playing, paused))
        MediaPlaybackState.switchToSession(1)
        assertEquals("Paused", current.title)
        playing.report(PlaybackState.STATE_PAUSED)
        assertTrue(MediaPlaybackState.isMusicActive.value)
        assertTrue(MediaPlaybackState.lastPauseTime > 0L)
        main.idleFor(Duration.ofMillis(700))
        playing.report(PlaybackState.STATE_PAUSED)
        main.idleFor(Duration.ofMillis(400))
        assertFalse(MediaPlaybackState.isMusicActive.value)
    }

    @Test fun playingNeighborBecomesSelectedWithoutAListOrNotificationUpdate() {
        val first = player("First", PlaybackState.STATE_PAUSED)
        val second = player("Second", PlaybackState.STATE_PAUSED)
        MediaPlaybackState.updateFromControllers(listOf(first, second))
        assertEquals("First", current.title)
        second.report(PlaybackState.STATE_PLAYING)
        assertEquals("Second", current.title)
        assertTrue(current.isPlaying)
    }

    @Test fun pausingFromBufferingStillHonorsTheConfiguredTimeout() {
        OverlayPreferences.setMusicPauseTimeoutSeconds(context, 1)
        val player = player("Player", PlaybackState.STATE_BUFFERING)
        MediaPlaybackState.updateFromControllers(listOf(player))
        assertTrue(MediaPlaybackState.isMusicActive.value)
        player.report(PlaybackState.STATE_PAUSED)
        assertTrue(MediaPlaybackState.isMusicActive.value)
        main.idleFor(Duration.ofMillis(1100))
        assertFalse(MediaPlaybackState.isMusicActive.value)
    }

    @Test fun aSelectedPlayerPausingHandsOffToTheOtherPlayingSession() {
        val first = player("First", PlaybackState.STATE_PLAYING)
        val second = player("Second", PlaybackState.STATE_PLAYING)
        MediaPlaybackState.updateFromControllers(listOf(first, second))
        assertEquals("First", current.title)
        first.report(PlaybackState.STATE_PAUSED)
        assertEquals("Second", current.title)
        assertTrue(current.isPlaying)
        assertEquals(0L, MediaPlaybackState.lastPauseTime)
    }

    @Test fun aNeighborsPlaybackCanResumeWithoutStealingTheManualChoice() {
        OverlayPreferences.setMusicPauseTimeoutSeconds(context, 1)
        val first = player("First", PlaybackState.STATE_PAUSED)
        val second = player("Second", PlaybackState.STATE_PAUSED)
        MediaPlaybackState.updateFromControllers(listOf(first, second))
        MediaPlaybackState.switchToSession(1)
        first.report(PlaybackState.STATE_PLAYING)
        assertEquals("Second", current.title)
        assertEquals(0L, MediaPlaybackState.lastPauseTime)
        main.idleFor(Duration.ofMillis(1100))
        assertTrue(MediaPlaybackState.isMusicActive.value)
        first.report(PlaybackState.STATE_PAUSED)
        assertEquals("Second", current.title)
        main.idleFor(Duration.ofMillis(1100))
        assertFalse(MediaPlaybackState.isMusicActive.value)
    }
}
