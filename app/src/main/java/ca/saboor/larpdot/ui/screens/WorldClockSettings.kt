package ca.saboor.larpdot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.service.clockCity
import ca.saboor.larpdot.service.clockZone
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.theme.LarpIcons
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun WorldClockSettings(
    settings: NotificationActivitySettings,
    update: (NotificationActivitySettings.() -> NotificationActivitySettings) -> Unit,
    showPreview: () -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val zone = remember(settings.worldClockZone) { clockZone(settings.worldClockZone) }
    val active = settings.worldClockEnabled && zone != null
    fun select(id: String) {
        update { copy(worldClockEnabled = true, worldClockZone = id) }
        choosing = false
        showPreview()
    }
    LarpSwitchRow("World clock", active, { enabled ->
        when {
            !enabled -> update { copy(worldClockEnabled = false) }
            zone != null -> select(zone.id)
            else -> choosing = true
        }
    }, subtitle = "Show another city's time while unlocked. Expand to compare dates and plan ahead.")
    if (active) {
        TextButton(shapes = ButtonDefaults.shapes(), onClick = { choosing = true }) {
            Icon(LarpIcons.Edit, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(clockCity(settings.worldClockZone))
        }
    }
    if (choosing) ClockPicker(settings.worldClockZone, { choosing = false }, ::select)
}

@Composable
private fun ClockPicker(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val zones by produceState<List<String>?>(null) {
        value = withContext(Dispatchers.Default) {
            val regions = setOf("Africa", "America", "Antarctica", "Arctic", "Asia", "Atlantic",
                "Australia", "Europe", "Indian", "Pacific")
            listOf("UTC") + ZoneId.getAvailableZoneIds().filter { it.substringBefore('/') in regions }.sortedBy(::clockCity)
        }
    }
    val now = remember { Instant.now() }
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(zones, query) {
        val search = query.trim().replace(' ', '_')
        zones.orEmpty().filter { it.contains(search, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a time zone") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text("Search cities or regions") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (matches.isEmpty()) Text(if (zones == null) "Loading time zones…" else "No matching time zones")
                else key(query) {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(matches, key = { it }) { id ->
                            val offset = remember(id) { clockZone(id)?.rules?.getOffset(now) }
                            TextButton(onClick = { onPick(id) }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                                    Text(clockCity(id), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if ('/' in id) Text(id.substringBeforeLast('/').replace('_', ' '),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (id == current) Icon(LarpIcons.Check, "Selected", Modifier.size(18.dp))
                                if (offset != null) Text(if (offset.totalSeconds == 0) "UTC" else "UTC$offset")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
