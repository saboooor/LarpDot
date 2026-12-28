package ca.saboor.larpdot.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.service.ForegroundAppTracker
import ca.saboor.larpdot.service.IslandGlances
import ca.saboor.larpdot.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun NavigationDistanceSetting(
    settings: NotificationActivitySettings,
    update: (NotificationActivitySettings.() -> NotificationActivitySettings) -> Unit,
) {
    LarpOptionGroupRow("Expand near a turn", listOf(0, 50, 100, 200, 500), settings.turnDistanceMeters,
        { if (it == 0) "Off" else "${it} m" }, { update { copy(turnDistanceMeters = it) } },
        enabled = settings.navigation, subtitle = "Expand once as you approach each navigation instruction.")
}

@Composable
internal fun HotspotUsageSetting(
    settings: NotificationActivitySettings,
    update: (NotificationActivitySettings.() -> NotificationActivitySettings) -> Unit,
) {
    val c = LocalContext.current
    LarpSwitchRow("Hotspot usage", settings.hotspotUsage, { update { copy(hotspotUsage = it) } },
        enabled = settings.systemStatus, subtitle = "Show shared data with Usage Access and connected devices when available through Shizuku.")
    val usageAccess by ForegroundAppTracker.hasUsageAccess.collectAsState()
    if (settings.hotspotUsage && !usageAccess) {
        TextButton(onClick = { ForegroundAppTracker.openUsageAccessSettings(c) }) { Text("Grant Usage Access") }
    }
}

@Composable
internal fun UpcomingEventSettings(
    settings: NotificationActivitySettings,
    update: (NotificationActivitySettings.() -> NotificationActivitySettings) -> Unit,
) {
    val c = LocalContext.current
    SectionHeader(title = "Upcoming events")
    LarpCard {
        LarpOptionGroupRow("Next alarm", listOf(0, 1, 3, 6, 12, 24), settings.alarmWindowHours,
            { if (it == 0) "Off" else "${it}h" }, { update { copy(alarmWindowHours = it) } },
            subtitle = "Show the next system alarm within this window.")
        if (settings.alarmWindowHours > 0) LarpSwitchRow("Show countdown", settings.alarmRemaining,
            { update { copy(alarmRemaining = it) } }, subtitle = "Show time remaining in the compact island.")
        LarpDivider()
        fun canRead() = c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        var granted by remember { mutableStateOf(canRead()) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = canRead() }
        var pendingWindow by rememberSaveable { mutableIntStateOf(30) }
        var denied by rememberSaveable { mutableStateOf(false) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            granted = it
            denied = !it
            if (it) update { copy(calendarWindowMinutes = pendingWindow) }
        }
        LarpOptionGroupRow("Calendar", listOf(0, 15, 30, 60, 120), settings.calendarWindowMinutes,
            { if (it == 0) "Off" else "${it}m" }, {
                if (it == 0 || granted) update { copy(calendarWindowMinutes = it) } else {
                    pendingWindow = it
                    permission.launch(Manifest.permission.READ_CALENDAR)
                }
            }, subtitle = "Show event titles, times, locations, descriptions and calendar labels from selected calendars while unlocked.")
        if (!granted && (denied || settings.calendarWindowMinutes > 0)) {
            TextButton(onClick = {
                c.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", c.packageName, null)))
            }) { Text("Calendar permission settings") }
        }
        if (granted && settings.calendarWindowMinutes > 0) {
            LarpSwitchRow("Include all-day events", settings.calendarAllDay, { update { copy(calendarAllDay = it) } })
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            val calendars by produceState<List<Pair<String, String>>?>(null, c, lifecycle) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    value = null
                    value = withContext(Dispatchers.IO) { IslandGlances.calendars(c) }
                }
            }
            CalendarSourceSelection(calendars)
        }
    }
}

@Composable
internal fun CalendarSourceSelection(sources: List<Pair<String, String>>?) {
    val c = LocalContext.current
    val calendars = sources.orEmpty()
    var selected by remember(c) { mutableStateOf(IslandGlances.calendarIds(c)) }
    fun select(ids: Set<String>?) {
        selected = ids
        IslandGlances.selectCalendars(c, ids)
    }

    // An empty selection hides every event. Only take a snapshot when sources
    // are available, but always allow clearing an existing filter.
    LarpSwitchRow(
        "All visible calendars", selected == null,
        onCheckedChange = { select(if (it) null else calendars.map { cal -> cal.first }.toSet()) },
        enabled = selected != null || calendars.isNotEmpty(),
        subtitle = when {
            sources == null -> "Loading calendars…"
            calendars.isEmpty() -> "No visible calendars found"
            else -> null
        },
    )
    if (selected != null) calendars.forEach { (id, name) ->
        LarpSwitchRow(name, id in selected.orEmpty(), { select(if (it) selected.orEmpty() + id else selected.orEmpty() - id) })
    }
}
