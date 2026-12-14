package ca.saboor.larpdot.ui.screens

import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.DestinationService
import ca.saboor.larpdot.ui.components.LarpCard

@Composable
internal fun DestinationSettings() {
    val c = LocalContext.current
    val enabled by OverlayPreferences.isEnabledFlow.collectAsState()
    val settings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val trip by DestinationService.trip.collectAsState()
    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var coords by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    val parts = coords.trim().split(',')
    val lat = parts.getOrNull(0)?.trim()?.toDoubleOrNull()
    val lon = parts.getOrNull(1)?.trim()?.toDoubleOrNull()
    val valid = parts.size == 2 && lat != null && lat in -90.0..90.0 && lon != null && lon in -180.0..180.0
    fun start() {
        if (valid && DestinationService.allowed(c)) {
            runCatching { DestinationService.start(c, name, lat, lon) }
                .onSuccess { editing = false; error = "" }.onFailure { error = "Couldn’t start tracking. Try again while LarpDot is open." }
        } else error = "Allow location while using LarpDot to start tracking."
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }
    LarpCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Destination tracking", style = MaterialTheme.typography.titleMedium)
            val active = trip
            if (active == null) {
                Text("Track the straight-line distance to a place using your phone’s location.", style = MaterialTheme.typography.bodyMedium)
                TextButton(enabled = enabled && settings.enabled, onClick = { editing = true; error = "" }) { Text("Choose destination") }
            } else {
                Text("${active.name} · ${if (active.paused) "Paused · " else ""}${active.distance}")
                Row {
                    TextButton(onClick = { c.startService(DestinationService.control(c, if (active.paused) "resume" else "pause", active)) }) {
                        Text(if (active.paused) "Resume" else "Pause")
                    }
                    TextButton(onClick = { c.startService(DestinationService.control(c, "stop", active)) }) { Text("Stop") }
                }
            }
        }
    }
    if (editing) AlertDialog(onDismissRequest = { editing = false }, title = { Text("Choose destination") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Place name (optional)") })
            OutlinedTextField(coords, { coords = it }, singleLine = true, label = { Text("Latitude, longitude") },
                placeholder = { Text("43.6532, -79.3832") }, isError = coords.isNotBlank() && !valid)
            Text("Location stays on this device. Pause or stop from the island. Allow notifications to see the same controls in the shade.")
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } }, confirmButton = { TextButton(enabled = valid, onClick = {
            val needed = buildList {
                if (!DestinationService.allowed(c)) {
                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                    add(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
                if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            if (needed.isEmpty()) start() else permission.launch(needed.toTypedArray())
        }) { Text("Start tracking") } }, dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } })
}
