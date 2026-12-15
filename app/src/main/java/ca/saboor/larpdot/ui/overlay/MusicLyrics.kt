package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.media.*
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.IslandProviders
import ca.saboor.larpdot.service.ScreenStateTracker
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.LocalIslandStill

@Composable
internal fun musicLyricsContent(track: MediaTrackInfo, lookupLyrics: Boolean): (@Composable () -> Unit)? {
    val locked by ScreenStateTracker.isDeviceLocked.collectAsState()
    if (locked) return null
    val items by IslandProviders.attachments.collectAsState()
    val matching = remember(items, track.hasMedia, track.title, track.artist) {
        items.filterValues { it.matches(track) }
    }
    if (matching.isNotEmpty()) {
        val context = LocalContext.current
        return {
            Column {
                matching.forEach { (provider, attachment) ->
                    key(provider, track.title, track.artist) {
                        val action = attachment.action
                        val click = if (action == null) Modifier else Modifier.clickable {
                            NotificationActionUnlock.run(context) {
                                if (IslandProviders.attachments.value[provider] == attachment &&
                                    attachment.matches(MediaPlaybackState.currentTrack.value)
                                ) {
                                    NotificationActivityState.open(context, attachment.owner, action)
                                }
                            }
                        }
                        MusicLyricLine(attachment.text, click)
                    }
                }
            }
        }
    }
    if (!lookupLyrics || track.title.isBlank() || track.artist.isBlank()) return null
    val song = LyricsTrack(track.title, track.artist, track.album, track.durationMs / 1000)
    val line = key(song) {
        val lines by produceState<List<LyricLine>>(emptyList()) { value = SyncedLyrics.load(song) }
        if (lines.isEmpty()) null else {
            val position = rememberLiveMediaPositionMs(track)
            remember(lines, position) { derivedStateOf { lines.lineAt(position.value) } }.value
        }
    } ?: return null
    return { key(song) { MusicLyricLine(line) } }
}

@Composable
internal fun MusicLyricLine(text: String, modifier: Modifier = Modifier) {
    val label: @Composable (String) -> Unit = { line ->
        Text(
            text = line,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            color = Color.White,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Box(
        modifier.fillMaxWidth().islandSpread().clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = .12f)).padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        if (LocalIslandReducedMotion.current || LocalIslandStill.current) {
            label(text)
        } else {
            AnimatedContent(
                targetState = text,
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    (slideInVertically(LarpMotion.timing(300)) { it / 2 } + fadeIn(LarpMotion.fade(260))) togetherWith
                        (slideOutVertically(LarpMotion.timing(220)) { -it / 2 } + fadeOut(LarpMotion.fade(160)))
                },
                label = "lyric line",
            ) { line -> label(line) }
        }
    }
}
