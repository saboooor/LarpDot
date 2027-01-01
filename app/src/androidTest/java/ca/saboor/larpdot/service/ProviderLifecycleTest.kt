package ca.saboor.larpdot.service

import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import ca.saboor.larpdot.ui.overlay.Campfire
import ca.saboor.larpdot.ui.overlay.ProviderExpandedCard
import org.junit.Rule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProviderLifecycleTest {
    @get:Rule val compose = createComposeRule()

    @Test fun failedBindReleasesTheConnectionBeforeRetrying() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val provider = IslandProviders.discover(inst.targetContext).single {
            it.component.packageName == inst.context.packageName
        }
        val attempt = CompletableDeferred<ServiceConnection>()
        val released = mutableSetOf<ServiceConnection>()
        val context = object : ContextWrapper(inst.targetContext) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                super.getSharedPreferences("provider_binding_test", mode)

            override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
                attempt.complete(conn)
                return false
            }

            override fun unbindService(conn: ServiceConnection) { released.add(conn) }
        }
        IslandProviders.approve(context, provider, true)
        val observer = launch(Dispatchers.Main) { IslandProviders.observe(context) }
        try {
            val connection = withTimeout(5_000) { attempt.await() }
            withContext(Dispatchers.Main) { assertTrue(connection in released) }
        } finally {
            observer.cancelAndJoin()
            IslandProviders.approve(context, provider, false)
        }
    }

    @SdkSuppress(minSdkVersion = 30)
    @Test fun providerDrawsAndReceivesTapThenShowsSnapshotDuringCollapse() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val c = instrumentation.targetContext
        val provider = IslandProviders.discover(c).single { it.component.packageName == instrumentation.context.packageName }
        val key = "glance:provider:" + provider.component.flattenToString()
        val initial = IslandProviders.approved(c, provider)
        var live by mutableStateOf(true)
        try {
            IslandProviders.approve(c, provider, true)
            compose.setContent {
                val cards by NotificationActivityState.eligibleActivities.collectAsState()
                val endpoints by IslandProviders.surfaceConnections.collectAsState()
                val endpoint = endpoints[key]
                val info = cards.firstOrNull { it.key == key }
                if (endpoint != null && info != null) ProviderExpandedCard(endpoint, info, live, Modifier.size(220.dp, 120.dp))
            }
            compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Instrumented provider").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Instrumented provider").performTouchInput { click(center) }
            compose.waitUntil(10_000) { NotificationActivityState.eligibleActivities.value.any { it.key == key && it.title == "Provider tap received" } }
            compose.runOnIdle { live = false }
            compose.onNodeWithContentDescription("Provider tap received").assertIsDisplayed()
        } finally { IslandProviders.approve(c, provider, initial) }
    }

    @Test fun providerRowUpdatesOneCardAndWithdrawsItsSibling() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val c = instrumentation.targetContext
        val provider = IslandProviders.discover(c).single { it.component.packageName == instrumentation.context.packageName }
        val key = "glance:provider:" + provider.component.flattenToString()
        val initial = IslandProviders.approved(c, provider)
        val cards = NotificationActivityState.eligibleActivities
        try {
            IslandProviders.approve(c, provider, true)
            compose.setContent { ca.saboor.larpdot.ui.screens.IslandProviderSettings(listOf(provider)) }
            compose.waitUntil(10_000) { cards.value.any { it.key == "$key#second" } }
            compose.onNodeWithText("Mark delivered").assertIsOff().performClick()
            compose.waitUntil(10_000) {
                val current = cards.value
                current.any { it.key == "$key#first" && it.title == "Order delivered" } &&
                    current.none { it.key == "$key#second" } && current.any { it.key == key }
            }
            compose.onNodeWithText("Mark delivered").assertIsOn()
            compose.runOnIdle { IslandProviders.approve(c, provider, false) }
            compose.waitUntil(10_000) { cards.value.none { it.key.startsWith(key) } }
            compose.onNodeWithText("Mark delivered").assertDoesNotExist()
        } finally { IslandProviders.approve(c, provider, initial) }
    }

    @Test fun campfireOnlyCardShowsDetailsAndDisappearsWhenRevoked() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val c = instrumentation.targetContext
        val provider = IslandProviders.discover(c).single { it.component.packageName == instrumentation.context.packageName }
        val key = "glance:provider:${provider.component.flattenToString()}#tracking"
        val initial = IslandProviders.approved(c, provider)
        try {
            IslandProviders.approve(c, provider, true)
            compose.setContent { MaterialTheme { Campfire(interactive = true) } }
            compose.waitUntil(10_000) { key in IslandProviders.campfireCards.value }
            assertFalse(NotificationActivityState.eligibleActivities.value.any { it.key == key })
            compose.onNodeWithText("On the way").assertIsDisplayed()
            compose.onNodeWithText("Expected by 6 PM").assertDoesNotExist()
            compose.onNodeWithText("Delivery tracking").performClick()
            compose.onNodeWithText("Expected by 6 PM").assertIsDisplayed()
            compose.onNodeWithText("Back").performClick()
            compose.onNodeWithText("Expected by 6 PM").assertDoesNotExist()
            IslandProviders.approve(c, provider, false)
            compose.waitUntil(5_000) { key !in IslandProviders.campfireCards.value }
            compose.onNodeWithText("Delivery tracking").assertDoesNotExist()
        } finally { IslandProviders.approve(c, provider, initial) }
    }

    @Test fun providerPublishesAfterApprovalAndWithdrawsWhenRevoked() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val c = instrumentation.targetContext
        val provider = IslandProviders.discover(c).single {
            it.component.packageName == instrumentation.context.packageName && it.component.className.endsWith(".TestIslandProvider")
        }
        val key = "glance:provider:" + provider.component.flattenToString()
        val initial = IslandProviders.approved(c, provider)
        try {
            IslandProviders.approve(c, provider, false)
            assertFalse(IslandProviders.approved(c, provider))
            IslandProviders.approve(c, provider, true)
            withTimeout(10_000) {
                val snapshot = NotificationActivityState.eligibleActivities.first { cards -> cards.any { it.key == key } }
                assertEquals("1/4", snapshot.single { it.key == key }.shortCriticalText)
                assertEquals("Current lyric", IslandProviders.attachments.first { key in it }[key]?.text)
                assertEquals("Order details", IslandProviders.campfireCards.first { key in it }[key]?.detail)
                IslandProviders.approve(c, provider, false)
                NotificationActivityState.eligibleActivities.first { cards -> cards.none { it.key == key } }
                IslandProviders.attachments.first { key !in it }
                IslandProviders.campfireCards.first { key !in it }
            }
        } finally {
            IslandProviders.approve(c, provider, initial)
        }
        Unit
    }
}
