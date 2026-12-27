package ca.saboor.larpdot.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BroadcastRegistrationTest {
    private class LimitedContext : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        var reject = true
        var attempts = 0
        var releases = 0

        override fun getApplicationContext(): Context = this

        private fun register(): Intent? {
            attempts++
            if (reject) throw SecurityException("Receiver not allowed")
            return null // Successfully registered without a sticky broadcast.
        }

        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter): Intent? = register()
        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter, flags: Int): Intent? = register()
        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter, permission: String?, scheduler: Handler?): Intent? = register()
        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter, permission: String?, scheduler: Handler?, flags: Int): Intent? = register()

        override fun unregisterReceiver(receiver: BroadcastReceiver) {
            releases++
            throw IllegalArgumentException("Receiver already detached")
        }
    }

    @Test fun discoveryStillGetsAnInitialRefreshWithoutPackageBroadcasts() = runBlocking {
        val context = LimitedContext()
        withTimeout(3_000) { IslandProviders.packageChanges(context).first() }
        assertEquals(1, context.attempts)
        assertEquals(0, context.releases)
        context.reject = false
        withTimeout(3_000) { IslandProviders.packageChanges(context).first() }
        assertEquals(2, context.attempts)
        assertEquals(1, context.releases)
    }

    @Test fun weakSignalCanKeepItsNetworkCallbackWithoutRssiBroadcasts() = runBlocking(Dispatchers.Main) {
        val context = LimitedContext()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { watchWeakSignal(context) }
        try {
            assertEquals(1, context.attempts)
            assertTrue(job.isActive)
        } finally {
            job.cancelAndJoin()
        }
        assertEquals(0, context.releases)
    }

    @Test fun torchReceiverRetriesOnlyFailedRegistrationsAndToleratesSystemTeardown() {
        val context = LimitedContext()
        val registration = FlashlightBroadcastRegistration()
        registration.register(context)
        registration.unregister(context)
        assertEquals(0, context.releases)
        context.reject = false
        registration.register(context)
        registration.register(context)
        registration.unregister(context)
        registration.unregister(context)
        assertEquals(2, context.attempts)
        assertEquals(1, context.releases)
    }
}
