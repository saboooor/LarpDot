package ca.saboor.larpdot.service

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ActivityMuteStoreTest {
    @Before @After fun reset() = ActivityMuteStore.resetForTest()

    @Test fun overflowingTimedSnoozeStaysDistinctFromUntilDismissed() {
        val store = ActivityMuteStore
        store.snoozeActivity("timed", Long.MAX_VALUE - 1, nowElapsedMs = 100)
        store.snoozeActivity("dismissed", store.UNTIL_DISMISSED_EXPIRY, nowElapsedMs = 100)
        store.pruneRemovedKeys(emptySet(), nowElapsedMs = 101)
        assertEquals(setOf("timed"), store.activeSnoozedKeysFlow.value)
        assertFalse(store.isSnoozed("timed", nowElapsedMs = Long.MAX_VALUE - 1))
    }

    @Test fun timedSnoozeExpiresWithoutAnotherNotificationOrLookup() = runBlocking {
        val store = ActivityMuteStore
        val now = { System.nanoTime() / 1_000_000 }
        store.snoozeActivity("quiet", 30L, now())
        val version = store.versionFlow.value
        val observer = launch { store.observeSnoozeExpiry(MutableStateFlow(true), now) }
        withTimeout(2_000) { store.activeSnoozedKeysFlow.first { it.isEmpty() } }
        observer.cancel()
        assertTrue(store.versionFlow.value > version)
    }

    @Test fun wakeExpiresOnlyDueKeysAndHonorsRenewedDeadlines() = runBlocking {
        val store = ActivityMuteStore
        val screenOn = MutableStateFlow(false)
        var now = 1_000L
        val reads = Channel<Unit>(Channel.CONFLATED)
        store.snoozeActivity("renewed", 10_000, now)
        store.snoozeActivity("until-removed", ActivityMuteStore.UNTIL_DISMISSED_EXPIRY, now)
        val observer = launch {
            store.observeSnoozeExpiry(screenOn) {
                reads.trySend(Unit)
                now
            }
        }
        withTimeout(2_000) {
            reads.receive()
            store.snoozeActivity("renewed", 90_000, now)
            store.snoozeActivity("due", 20_000, now)
            reads.receive()
            now += 30_000
            screenOn.value = true
            store.activeSnoozedKeysFlow.first { "due" !in it }
        }
        observer.cancel()
        assertEquals(setOf("renewed", "until-removed"), store.activeSnoozedKeysFlow.value)
    }
}
