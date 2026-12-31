package ca.saboor.larpdot.media

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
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
import org.junit.Assert.assertNull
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

    private fun intent(action: String) =
        PendingIntent.getActivity(context, 0, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)

    private fun post(
        owner: MediaController?,
        launch: PendingIntent? = null,
        actions: List<Pair<String, PendingIntent>> = emptyList(),
        key: String = owner?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "app",
    ) {
        MediaPlaybackState.updateNotificationControls(key, context.packageName, owner?.sessionToken, launch, actions)
    }

    private fun MediaController.withActions(vararg labels: String) = apply {
        val state = PlaybackState.Builder(playbackState)
        labels.forEach { state.addCustomAction(it.lowercase(), it, android.R.drawable.btn_star) }
        shadowOf(this).setPlaybackState(state.build())
    }

    @Test fun samePackageDifferentSessionNeverReceivesAnotherPlayersLaunchTarget() {
        val first = player("First", PlaybackState.STATE_PLAYING)
        val second = player("Second", PlaybackState.STATE_PAUSED)
        MediaPlaybackState.updateFromControllers(listOf(first, second))
        val launch = intent("second")
        post(second, launch)
        assertNull(current.contentIntent)
        MediaPlaybackState.switchToSession(1)
        assertEquals(launch, current.contentIntent)
        MediaPlaybackState.switchToSession(0)
        assertNull(current.contentIntent)
    }

    @Test fun tokenlessNotificationsAreUsefulOnlyForAnUnambiguousPlayer() {
        val first = player("First", PlaybackState.STATE_PLAYING)
        val second = player("Second", PlaybackState.STATE_PAUSED)
        val launch = intent("app")
        MediaPlaybackState.updateFromControllers(listOf(first))
        post(null, launch)
        assertEquals(launch, current.contentIntent)
        MediaPlaybackState.updateFromControllers(listOf(first, second))
        assertNull(current.contentIntent)
        MediaPlaybackState.updateFromControllers(listOf(first))
        assertEquals(launch, current.contentIntent)
    }

    @Test fun replacingAnActiveNotificationCanClearItsLaunchTarget() {
        val first = player("First", PlaybackState.STATE_PLAYING)
        MediaPlaybackState.updateFromControllers(listOf(first))
        post(first, intent("launch"))
        post(first, null)
        assertNull(current.contentIntent)
        first.report(PlaybackState.STATE_PAUSED)
        assertNull(current.contentIntent)
    }

    @Test fun switchingPlayersRestoresEachPlayersOwnControlsWithoutWaitingForARepost() {
        val first = player("First", PlaybackState.STATE_PLAYING).withActions("Like")
        val second = player("Second", PlaybackState.STATE_PAUSED).withActions("Like")
        MediaPlaybackState.updateFromControllers(listOf(first, second))
        val firstLike = intent("like1")
        val secondLike = intent("like2")
        post(first, actions = listOf("Like" to firstLike))
        post(second, actions = listOf("Like" to secondLike))
        assertEquals(firstLike, current.sessionActions.single().pendingIntent)
        MediaPlaybackState.switchToSession(1)
        assertEquals(secondLike, current.sessionActions.single().pendingIntent)
        MediaPlaybackState.switchToSession(0)
        assertEquals(firstLike, current.sessionActions.single().pendingIntent)
    }

    @Test fun oppositeActionsCannotMatchBySubstring() {
        val first = player("First", PlaybackState.STATE_PLAYING).withActions("Like", "Dislike")
        MediaPlaybackState.updateFromControllers(listOf(first))
        val like = intent("like")
        val dislike = intent("dislike")
        post(first, actions = listOf("Like" to like, "Dislike" to dislike))
        assertEquals(like, current.sessionActions.single { it.id == "like" }.pendingIntent)
        assertEquals(dislike, current.sessionActions.single { it.id == "dislike" }.pendingIntent)
        post(first, actions = listOf("Like" to like))
        assertNull(current.sessionActions.single { it.id == "dislike" }.pendingIntent)
    }

    @Test fun aReusedNotificationKeyMovesBothTheLaunchTargetAndActions() {
        val first = player("First", PlaybackState.STATE_PLAYING).withActions("Like")
        val second = player("Second", PlaybackState.STATE_PAUSED).withActions("Like")
        MediaPlaybackState.updateFromControllers(listOf(first, second))
        val launch = intent("launch")
        val like = intent("like")
        post(first, launch, listOf("Like" to like), key = "reused")
        assertEquals(launch, current.contentIntent)
        assertEquals(like, current.sessionActions.single().pendingIntent)
        post(second, launch, listOf("Like" to like), key = "reused")
        assertNull(current.contentIntent)
        assertNull(current.sessionActions.single().pendingIntent)
        MediaPlaybackState.switchToSession(1)
        assertEquals(launch, current.contentIntent)
        assertEquals(like, current.sessionActions.single().pendingIntent)
        MediaPlaybackState.removeNotificationControls("reused")
        assertNull(current.contentIntent)
        assertNull(current.sessionActions.single().pendingIntent)
        assertEquals(android.R.drawable.btn_star, current.sessionActions.single().iconResourceId)
    }

    @Test fun aSessionNotificationWinsOverPackageFallbackInEitherOrder() {
        val first = player("First", PlaybackState.STATE_PLAYING)
        MediaPlaybackState.updateFromControllers(listOf(first))
        val exact = intent("player")
        val generic = intent("generic")
        post(first, exact, key = "player")
        post(null, generic, key = "app")
        assertEquals(exact, current.contentIntent)
        MediaPlaybackState.removeNotificationControls("player")
        assertEquals(generic, current.contentIntent)
        post(first, exact, key = "player")
        assertEquals(exact, current.contentIntent)
        MediaPlaybackState.removeNotificationControls("app")
        assertEquals(exact, current.contentIntent)
    }

    @Test fun aDelayedClickCannotToggleAnIdenticalActionInAnotherSession() {
        val first = player("First", PlaybackState.STATE_PLAYING).withActions("Like")
        val second = player("Second", PlaybackState.STATE_PAUSED).withActions("Like")
        MediaPlaybackState.updateFromControllers(listOf(first, second))
        val delayed = current.sessionActions.single()
        MediaPlaybackState.switchToSession(1)
        assertFalse(current.sessionActions.single().active)
        MediaPlaybackState.performSessionAction(delayed)
        assertFalse(current.sessionActions.single().active)
    }

    @Test fun aCancelledActionWithoutALiveFallbackDoesNotStaySelected() {
        val first = player("First", PlaybackState.STATE_PLAYING).withActions("Like")
        MediaPlaybackState.updateFromControllers(listOf(first))
        val like = intent("like")
        post(first, actions = listOf("Like" to like))
        val action = current.sessionActions.single()
        like.cancel()
        shadowOf(first).setPlaybackState(playback(PlaybackState.STATE_PLAYING))
        MediaPlaybackState.performSessionAction(action)
        assertFalse(current.sessionActions.single().active)
    }

    @Test fun aSessionGapDoesNotDropControlsThatAreStillPosted() {
        val first = player("First", PlaybackState.STATE_PLAYING)
        val player = intent("player")
        MediaPlaybackState.updateFromControllers(listOf(first))
        post(first, player)
        MediaPlaybackState.updateFromControllers(emptyList())
        assertNull(current.contentIntent)
        MediaPlaybackState.updateFromControllers(listOf(first))
        assertEquals(player, current.contentIntent)
        MediaPlaybackState.clear()
        MediaPlaybackState.updateFromControllers(listOf(first))
        assertNull(current.contentIntent)
    }

    private fun chapter(id: String) = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, "Chapter")
        .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, id)
        .putLong(MediaMetadata.METADATA_KEY_DURATION, 120_000L)
        .build()

    @Test fun aDelayedSeekCannotMoveAnotherSessionWithIdenticalMetadata() {
        val first = player("First", PlaybackState.STATE_PAUSED)
        val second = player("Second", PlaybackState.STATE_PAUSED)
        shadowOf(first).setMetadata(chapter("same"))
        shadowOf(second).setMetadata(chapter("same"))
        MediaPlaybackState.updateFromControllers(listOf(first, second))
        val old = requireNotNull(current.seekTarget)
        MediaPlaybackState.switchToSession(1)
        MediaPlaybackState.seekTo(old, 60_000L)
        MediaPlaybackState.seekBy(old, 10_000L)
        assertEquals(0L, MediaPlaybackState.positionMs.value)
        val selected = requireNotNull(current.seekTarget)
        MediaPlaybackState.seekTo(selected, 60_000L)
        assertEquals(60_000L, MediaPlaybackState.positionMs.value)
        MediaPlaybackState.seekBy(selected, 10_000L)
        assertEquals(70_000L, MediaPlaybackState.positionMs.value)
    }

    @Test fun aMediaIdChangeInvalidatesTheSeekEvenWithTheSameTitleAndLength() {
        val player = player("Book", PlaybackState.STATE_PAUSED)
        shadowOf(player).setMetadata(chapter("1"))
        MediaPlaybackState.updateFromControllers(listOf(player))
        val first = requireNotNull(current.seekTarget)
        shadowOf(player).executeOnMetadataChanged(chapter("2"))
        main.idle()
        assertEquals("2", current.mediaId)
        MediaPlaybackState.seekTo(first, 45_000L)
        assertEquals(0L, MediaPlaybackState.positionMs.value)
        MediaPlaybackState.seekTo(requireNotNull(current.seekTarget), 180_000L)
        assertEquals(120_000L, MediaPlaybackState.positionMs.value)
    }
}
