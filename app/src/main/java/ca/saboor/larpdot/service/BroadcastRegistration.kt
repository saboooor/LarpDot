package ca.saboor.larpdot.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.util.Log
import androidx.core.content.ContextCompat

/** Android can refuse a receiver. A successful registration may still have no sticky intent. */
internal fun Context.tryRegisterReceiver(
    receiver: BroadcastReceiver,
    filter: IntentFilter,
    exported: Boolean = false,
): Boolean = try {
    val flags = if (exported) ContextCompat.RECEIVER_EXPORTED else ContextCompat.RECEIVER_NOT_EXPORTED
    ContextCompat.registerReceiver(this, receiver, filter, flags)
    true
} catch (error: RuntimeException) {
    Log.w("LarpDot", "Could not register broadcast receiver", error)
    false
}

internal fun Context.releaseReceiver(receiver: BroadcastReceiver) {
    try {
        unregisterReceiver(receiver)
    } catch (_: IllegalArgumentException) {
        // Android may already have detached it during teardown.
    }
}
