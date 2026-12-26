package ca.saboor.larpdot.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A launch request can succeed even if Android never brings the activity to the front.
 * Keep this local to island visibility so it never produces a synthetic app switch. */
internal class PendingIslandLaunch(private val timeoutMs: Long = 1_500L) {
    var packageName by mutableStateOf<String?>(null)
        private set
    private var confirmation: Job? = null

    fun start(target: String?, scope: CoroutineScope, foreground: StateFlow<String?>, update: () -> Unit) {
        if (target.isNullOrBlank() || target == "android" || target == foreground.value) return
        confirmation?.cancel()
        packageName = target
        update()
        confirmation = scope.launch {
            withTimeoutOrNull(timeoutMs) { foreground.first { it == target } }
            packageName = null
            update()
        }
    }

    fun clear() {
        confirmation?.cancel()
        confirmation = null
        packageName = null
    }
}
