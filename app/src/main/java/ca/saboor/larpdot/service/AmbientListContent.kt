package ca.saboor.larpdot.service

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class AmbientListContent(
    val media: MediaTrackInfo,
    val activities: List<NotificationActivityInfo>,
    val notifications: Map<String, CustomNotification>,
) {
    // Never hold a removed card or notification whose lock screen visibility changed.
    fun requiresImmediateUpdate(previous: AmbientListContent): Boolean {
        if (previous.media.hasMedia && !media.hasMedia) return true
        if (activities !== previous.activities) {
            for ((index, old) in previous.activities.withIndex()) {
                if (activities.getOrNull(index)?.key != old.key && activities.none { it.key == old.key }) return true
            }
        }
        if (notifications === previous.notifications) return false
        return previous.notifications.any { (key, old) ->
            val current = notifications[key]
            current == null || current.packageName != old.packageName ||
                current.visibility != old.visibility ||
                current.lockscreenVisibilityOverride != old.lockscreenVisibilityOverride
        }
    }
}

/**
 * One deadline shared by all cards. Only schedule a delayed publication when another event
 * arrives inside the current second. Later events replace its payload without moving the deadline.
 */
internal suspend fun Flow<AmbientListContent>.collectAmbientUpdates(
    initial: AmbientListContent,
    now: () -> Long = SystemClock::elapsedRealtime,
    onUpdate: (AmbientListContent) -> Unit,
) = coroutineScope {
    var lastUpdate = now()
    var displayed = initial
    var latest = initial
    var pending: Job? = null
    fun publish() {
        pending = null
        lastUpdate = now()
        displayed = latest
        onUpdate(displayed)
    }
    collect { next ->
        latest = next
        val remaining = lastUpdate + 1_000L - now()
        if (next == displayed) {
            pending?.cancel()
            pending = null
        } else if (remaining <= 0 || next.requiresImmediateUpdate(displayed)) {
            pending?.cancel()
            publish()
        } else if (pending == null) {
            pending = launch {
                delay(remaining)
                publish()
            }
        }
    }
}

// Leaving resting AOD cancels any pending update. The wake morph reads live data immediately.
@Composable
internal fun rememberAmbientListContent(): AmbientListContent {
    val media = MediaPlaybackState.currentTrack
    val activities = NotificationActivityState.eligibleActivities
    val notifications = CustomIslandNotifications.active
    var displayed by remember {
        mutableStateOf(AmbientListContent(media.value, activities.value, notifications.value))
    }
    LaunchedEffect(Unit) {
        // The Compose UI dispatcher also schedules a frame on each coroutine resume.
        // Use the main Handler until a value is actually ready for the renderer.
        withContext(Dispatchers.Main.immediate) {
            combine(media, activities, notifications, ::AmbientListContent)
                .collectAmbientUpdates(displayed) { displayed = it }
        }
    }
    return displayed
}
