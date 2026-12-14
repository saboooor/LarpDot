package ca.saboor.larpdot.service

import android.Manifest
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.ui.screens.DestinationSettings
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DestinationServiceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun startsFromSettingsAndReleasesLocationServiceOnStop() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val c = inst.targetContext
        inst.uiAutomation.grantRuntimePermission(c.packageName, Manifest.permission.ACCESS_COARSE_LOCATION)
        inst.uiAutomation.grantRuntimePermission(c.packageName, Manifest.permission.ACCESS_FINE_LOCATION)
        if (android.os.Build.VERSION.SDK_INT >= 33) inst.uiAutomation.grantRuntimePermission(c.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val simulate = InstrumentationRegistry.getArguments().getString("simulateTrip") == "true" &&
            android.os.Build.HARDWARE in setOf("ranchu", "goldfish")
        fun locationCommand(command: String) {
            val result = inst.uiAutomation.executeShellCommand("cmd location providers $command")
            val output = android.os.ParcelFileDescriptor.AutoCloseInputStream(result).bufferedReader().use { it.readText() }
            assertTrue(output, output.isBlank())
        }
        try {
            if (simulate) {
                locationCommand("add-test-provider gps")
                locationCommand("set-test-provider-enabled gps true")
            }
            compose.setContent { MaterialTheme { DestinationSettings() } }
            compose.onNodeWithText("Choose destination").performClick()
            compose.onNodeWithText("Start tracking").assertIsNotEnabled()
            compose.onNodeWithText("Place name (optional)").performTextInput("Harbour")
            compose.onNodeWithText("Latitude, longitude").performTextInput("43.645, -79.380")
            compose.onNodeWithText("Start tracking").performClick()
            compose.waitUntil(10_000) { DestinationService.trip.value?.name == "Harbour" }
            if (simulate) {
                locationCommand("set-test-provider-location gps --location 43.600,-79.380")
                compose.waitUntil(10_000) { DestinationService.trip.value?.remaining?.let { it in 4_900f..5_100f } == true }
            }
            compose.onNodeWithText("Pause").performClick()
            compose.waitUntil(5_000) { DestinationService.trip.value?.paused == true }
            assertTrue(NotificationActivityState.eligibleActivities.value.any { it.key == DestinationService.KEY })
            compose.onNodeWithText("Resume").performClick()
            compose.waitUntil(5_000) { DestinationService.trip.value?.paused == false }
            if (simulate) {
                locationCommand("set-test-provider-location gps --location 43.630,-79.380")
                compose.waitUntil(10_000) { DestinationService.trip.value?.remaining?.let { it in 1_600f..1_720f } == true }
                assertTrue((DestinationService.trip.value?.progress ?: 0) > 60)
            }
            compose.onNodeWithText("Stop").performClick()
            compose.waitUntil(5_000) { DestinationService.trip.value == null }
            assertFalse(NotificationActivityState.eligibleActivities.value.any { it.key == DestinationService.KEY })
        } finally {
            c.stopService(Intent(c, DestinationService::class.java))
            if (simulate) locationCommand("remove-test-provider gps")
        }
    }
}
