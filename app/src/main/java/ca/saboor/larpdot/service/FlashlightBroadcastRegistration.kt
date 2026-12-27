package ca.saboor.larpdot.service

import android.content.Context
import android.content.IntentFilter

/** Registers the same torch action while either overlay host is active. */
internal class FlashlightBroadcastRegistration {
    private val receiver = FlashlightToggleReceiver()
    private var registered = false

    fun register(context: Context) {
        if (registered) return
        val filter = IntentFilter("ca.saboor.larpdot.ACTION_TOGGLE_FLASHLIGHT")
        registered = context.tryRegisterReceiver(receiver, filter, exported = true)
    }

    fun unregister(context: Context) {
        if (!registered) return
        context.releaseReceiver(receiver)
        registered = false
    }
}
