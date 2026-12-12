package ca.saboor.larpdot.ui.overlay

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal val LocalIslandControlFeedback = staticCompositionLocalOf<IslandControlActions?> { null }

internal class IslandControlActions(
    private val scope: CoroutineScope,
    private val report: (error: String?) -> Unit,
) {
    private var playbackJob: Job? = null
    private var flashlightJob: Job? = null

    fun notificationActionUnavailable() = report("Notification action no longer available")

    fun replyFailed() = report("Couldn’t send reply")

    fun togglePlayback() {
        playbackJob?.cancel()
        playbackJob = scope.launch {
            when (MediaPlaybackState.togglePlayPauseAndAwait()) {
                true -> report(null)
                false -> report("Music player didn’t respond")
                null -> Unit
            }
        }
    }

    fun toggleFlashlight() = setFlashlight()

    fun turnFlashlightOn() {
        if (!FlashlightController.isTorchActiveOrPending()) setFlashlight(forceOn = true)
    }

    private fun setFlashlight(forceOn: Boolean = false) {
        flashlightJob?.cancel()
        flashlightJob = scope.launch {
            val enabled = forceOn || !FlashlightController.isTorchActiveOrPending()
            FlashlightController.setTorch(enabled)
            val outcome = withTimeoutOrNull(2_500) {
                combine(FlashlightController.isFlashlightOn, FlashlightController.lastError) { on, error ->
                    when {
                        error != null -> false
                        on == enabled -> true
                        else -> null
                    }
                }.first { it != null }
            }
            report(if (outcome == true) null else "Flashlight couldn’t turn ${if (enabled) "on" else "off"}")
        }
    }
}

internal fun IslandControlActions?.performNotificationAction(
    context: Context,
    notificationKey: String,
    action: NotificationActivityAction,
) {
    NotificationActivityState.perform(context, onUnavailable = this?.let { it::notificationActionUnavailable }) {
        NotificationActivityState.currentAction(notificationKey, action)
    }
}

@Composable
internal fun IslandControlFeedbackChip(message: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.widthIn(max = 280.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shadowElevation = 4.dp,
    ) {
        Text(message, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
    }
}
