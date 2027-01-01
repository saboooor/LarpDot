package ca.saboor.larpdot.service

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Opt-in smoke tests for a disposable emulator with Wi-Fi initially connected. */
class EmulatorConnectivityTest {
    @get:Rule val compose = createComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun requireTestEmulator() {
        assumeTrue(Build.HARDWARE in setOf("ranchu", "goldfish") &&
            InstrumentationRegistry.getArguments().getString("emulatorConnectivity") == "true")
    }

    @Test fun searchOpensTheWorkCopyOfAnAppInstalledInBothProfiles() {
        requireTestEmulator()
        val launcher = inst.targetContext.getSystemService(android.content.pm.LauncherApps::class.java)
        val profile = launcher.profiles.firstOrNull { it != android.os.Process.myUserHandle() }
        assumeTrue(profile != null)
        val app = launcher.getActivityList(inst.targetContext.packageName, profile).first()
        val workLabel = inst.targetContext.packageManager.getUserBadgedLabel(app.label, app.user).toString()
        var launched = false
        compose.setContent { MaterialTheme {
            ca.saboor.larpdot.ui.CampfireTestOverlay(CustomIsland(id = "search", visibility = CustomIslandVisibility.SWIPE_DOWN,
                showCampfire = true), onLaunch = { launched = true })
        } }
        compose.onNode(hasSetTextAction()).performTextInput(app.label.toString())
        val label = if (workLabel == app.label.toString()) "Work profile" else workLabel
        compose.waitUntil(8_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(label).performClick()
        compose.waitUntil(5_000) { launched }
    }

    @Test fun wifiWatcherCanRestartAfterAndroidRefusesRegistration() = runBlocking {
        requireTestEmulator()
        val c = inst.targetContext
        val cm = c.getSystemService(ConnectivityManager::class.java)!!
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        val registered = mutableListOf<ConnectivityManager.NetworkCallback>()
        try {
            // Fill this test app's callback quota on the disposable emulator.
            while (registered.size < 101) {
                val callback = object : ConnectivityManager.NetworkCallback() {}
                if (runCatching { cm.registerNetworkCallback(request, callback) }.isFailure) break
                registered.add(callback)
            }
            assumeTrue(registered.size in 1..100)
            withTimeout(3_000) { watchWifiChanges(c) }
        } finally {
            registered.forEach { cm.unregisterNetworkCallback(it) }
        }
        // Android releases the quota asynchronously. Once it does, a new watcher
        // must stay subscribed until we cancel it.
        withTimeout(5_000) {
            while (withTimeoutOrNull(1_000) { watchWifiChanges(c) } != null) delay(100)
        }
    }

    @Test fun wifiTransitionsAnnounceAndExpire() = runBlocking {
        requireTestEmulator()
        val c = inst.targetContext
        val settings = OverlayPreferences.getNotificationActivitySettings(c)
        fun wifi(enabled: Boolean) {
            inst.uiAutomation.executeShellCommand("svc wifi " + if (enabled) "enable" else "disable").close()
        }
        try {
            OverlayPreferences.setNotificationActivitySettings(c, settings.copy(enabled = true, wifiAnnouncements = true))
            delay(1200)
            assertFalse(NotificationActivityState.eligibleActivities.value.any { it.key == "glance:wifi" })
            wifi(false)
            withTimeout(10_000) { NotificationActivityState.eligibleActivities.first { cards -> cards.any { it.title == "Wi-Fi disconnected" } } }
            wifi(true)
            withTimeout(20_000) { NotificationActivityState.eligibleActivities.first { cards -> cards.any { it.title == "Wi-Fi connected" } } }
            withTimeout(8_000) { NotificationActivityState.eligibleActivities.first { cards -> cards.none { it.key == "glance:wifi" } } }
        } finally { wifi(true); OverlayPreferences.setNotificationActivitySettings(c, settings) }
        Unit
    }
}
