package ca.saboor.larpdot.ui.overlay

import android.content.Intent
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.*
import ca.saboor.larpdot.ui.components.LarpAppIcon
import ca.saboor.larpdot.ui.screens.rememberLaunchableApps
import ca.saboor.larpdot.ui.theme.LarpIcons
import java.util.Date
import kotlinx.coroutines.delay

private val Ember = Color(0xFFFFBB8B)
private val Ash = Color(0xFFE6D4CA)
private val Surface = Color(0xFF29232A)
private val Mint = Color(0xFFA8DFBD)
private val Sky = Color(0xFFB5CCFF)

@Composable
internal fun CampfireLayout(
    enabled: Boolean,
    topInset: Dp,
    interactive: Boolean,
    preview: Boolean = false,
    keyboardFocus: (Boolean) -> Unit = {},
    onLaunch: () -> Unit = {},
    slots: List<IslandSlot> = emptyList(),
    onSlot: (IslandSlot) -> Unit = {},
    components: @Composable (Dp) -> Unit,
) {
    if (!enabled) {
        components(topInset)
        return
    }
    Column(Modifier.fillMaxWidth().padding(top = topInset)
        .verticalScroll(rememberScrollState(), enabled = interactive || preview)) {
        Campfire(interactive = interactive, preview = preview, keyboardFocus = keyboardFocus,
            onLaunch = onLaunch, slots = slots, onSlot = onSlot)
        components(0.dp)
    }
}

@Composable
internal fun Campfire(
    modifier: Modifier = Modifier,
    interactive: Boolean,
    keyboardFocus: (Boolean) -> Unit = {},
    onLaunch: () -> Unit = {},
    preview: Boolean = false,
    slots: List<IslandSlot> = emptyList(),
    onSlot: (IslandSlot) -> Unit = {},
) {
    val locked by ScreenStateTracker.isDeviceLocked.collectAsState()
    var searching by remember(interactive, locked) { mutableStateOf(false) }
    val focus by rememberUpdatedState(keyboardFocus)
    if (searching) DisposableEffect(Unit) {
        focus(true)
        onDispose { focus(false) }
    }
    Column(modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
        .background(Color(0xFF1B181D), RoundedCornerShape(22.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Campfire", Modifier.weight(1f).semantics { heading() }, color = Color.White,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (!locked || preview) {
                IconButton(onClick = { searching = !searching }, enabled = interactive) {
                    Box(Modifier.size(36.dp).background(Surface, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (searching) LarpIcons.Close else LarpIcons.Search,
                            if (searching) "Done" else "Search apps", tint = Ember, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        when {
            locked && !preview -> CampfireRow("Unlock to view Campfire", "", LarpIcons.Lock, Ember)
            searching -> CampfireSearch(onLaunch)
            else -> {
                val context = LocalContext.current
                val now by produceState(System.currentTimeMillis()) {
                    while (true) {
                        value = System.currentTimeMillis()
                        delay(60_000L - value % 60_000L)
                    }
                }
                val date = Date(now)
                val device by SystemEventManager.placeholderData.collectAsState()
                CampfireClock(DateFormat.getTimeFormat(context).format(date), DateFormat.getLongDateFormat(context).format(date))
                CampfireStatus(if (preview) 76 else device.batteryPercent, if (preview) "Earbuds" else device.bluetoothDevice)
                if (preview) {
                    SectionLabel("Coming up")
                    CampfireRow("Next alarm · 7:30 AM", "Tomorrow", LarpIcons.Timer, Ember)
                    CampfireRow("Team lunch", "12:30 PM", LarpIcons.Layers, Sky, date = date)
                } else {
                    CampfireFeed(now, slots, interactive, onSlot, onLaunch)
                }
            }
        }
    }
}

@Composable
private fun CampfireClock(time: String, date: String) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(
        Brush.horizontalGradient(listOf(Color(0xFF312731), Color(0xFF63404A), Color(0xFF463446))))) {
        Image(painterResource(R.drawable.campfire_landscape), null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
        Column(Modifier.fillMaxWidth(.64f).heightIn(min = 90.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center) {
            Text(time, color = Color.White, style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold)
            Text(date, color = Ash, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun CampfireStatus(battery: Int?, bluetooth: String?) {
    if (battery == null && bluetooth == null) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (battery != null) {
            Column(Modifier.weight(1f).background(Color(0xFF23302C), RoundedCornerShape(12.dp)).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Battery", Modifier.weight(1f), color = Mint, style = MaterialTheme.typography.labelMedium)
                    Text("${battery}%", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Mint.copy(alpha = .18f))) {
                    Spacer(Modifier.fillMaxWidth(battery.coerceIn(0, 100) / 100f).fillMaxHeight().background(Mint, CircleShape))
                }
            }
        }
        if (bluetooth != null) {
            Row(Modifier.weight(1f).background(Color(0xFF262C3B), RoundedCornerShape(12.dp)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(LarpIcons.BluetoothConnected, null, Modifier.size(18.dp), tint = Sky)
                Column {
                    Text("Connected", color = Sky, style = MaterialTheme.typography.labelSmall)
                    Text(bluetooth, color = Color.White, style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CampfireFeed(now: Long, slots: List<IslandSlot>, interactive: Boolean, onSlot: (IslandSlot) -> Unit, onLaunch: () -> Unit) {
    val c = LocalContext.current
    val track by MediaPlaybackState.currentTrack.collectAsState()
    val activities by NotificationActivityState.eligibleActivities.collectAsState()
    val agenda by IslandGlances.agenda.collectAsState()
    val settings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val custom by CustomIslandStore.settings.collectAsState()
    val nextAlarm = remember(now) { IslandGlances.nextAlarm(c, now) }
    val visibleSlots = slots.filter { slot ->
        when (slot.type) {
            IslandType.CUSTOM -> custom.islands.any { it.id == slot.customIslandId }
            IslandType.NOTIFICATION_ACTIVITY -> slot.activityKey != IslandGlances.CALENDAR &&
                slot.activityKey != IslandGlances.PINNED && slot.activityKey != IslandGlances.ALARM && activities.any { it.key == slot.activityKey }
            else -> true
        }
    }
    if (visibleSlots.isNotEmpty()) SectionLabel("Active islands")
    for (slot in visibleSlots) {
        val open = if (interactive) ({ onSlot(slot) }) else null
        when (slot.type) {
            IslandType.MEDIA -> CampfireRow(track.title, track.artist, LarpIcons.MusicNote, Sky, bitmap = track.albumArt, onClick = open)
            IslandType.FLASHLIGHT -> CampfireRow("Flashlight", "", LarpIcons.FlashlightOn, Ember, onClick = open)
            IslandType.CUSTOM -> custom.islands.firstOrNull { it.id == slot.customIslandId }?.let {
                CampfireRow(it.name.ifBlank { "Custom island" }, "", LarpIcons.BubbleChart, Mint, onClick = open.takeIf { _ -> it.hasExpandedContent })
            }
            IslandType.NOTIFICATION_ACTIVITY -> activities.firstOrNull { it.key == slot.activityKey }?.let {
                CampfireRow(it.title, if (it.key == IslandGlances.CODE) "" else it.text.orEmpty(),
                    activityIcon(it), Sky, bitmap = it.appIcon, onClick = open)
            }
        }
    }
    val events = if (settings.enabled) agenda else emptyList()
    if (nextAlarm != null || events.isNotEmpty()) SectionLabel("Coming up")
    nextAlarm?.let { alarm ->
        CampfireRow(alarm.title, alarm.text.orEmpty(), LarpIcons.Timer, Ember, onClick = if (interactive) ({
            NotificationActionUnlock.run(c) { if (NotificationActivityState.open(c, alarm)) onLaunch() }
        }) else null)
    }
    for (event in events) {
        val accent = event.notificationColor?.let { lerp(Color(it), Color.White, .45f) } ?: Sky
        CampfireRow(event.title, event.text.orEmpty(), LarpIcons.Layers, accent, date = Date(event.postedAtMillis),
            onClick = if (interactive && event.contentIntent != null) ({
                NotificationActionUnlock.run(c) {
                    val current = IslandGlances.agenda.value.firstOrNull { it.calendarInstance == event.calendarInstance }
                    if (current != null && NotificationActivityState.open(c, current)) onLaunch()
                }
            }) else null)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() },
        color = Ash, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun CampfireRow(
    title: String, detail: String, icon: ImageVector, accent: Color,
    bitmap: Bitmap? = null, date: Date? = null, packageName: String? = null, onClick: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(accent.copy(alpha = .13f)),
            contentAlignment = Alignment.Center) {
            when {
                date != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(DateFormat.format("MMM", date).toString(), color = accent, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    Text(DateFormat.format("d", date).toString(), color = Color.White,
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                packageName != null -> LarpAppIcon(packageName, null, 32.dp, fallbackTint = accent)
                bitmap != null && !bitmap.isRecycled -> Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else -> Icon(icon, null, Modifier.size(20.dp), tint = accent)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, color = Ash, style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (onClick != null) Icon(LarpIcons.ArrowForwardIos, null, Modifier.size(14.dp), tint = Ash)
    }
}

@Composable
private fun CampfireSearch(onLaunch: () -> Unit) {
    val c = LocalContext.current
    val apps = rememberLaunchableApps()
    var query by remember { mutableStateOf("") }
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        requester.requestFocus()
        keyboard?.show()
    }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(requester), singleLine = true,
        label = { Text("App name") }, shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedBorderColor = Ember, focusedLabelColor = Ember, cursorColor = Ember))
    val matches = remember(apps, query) { apps.orEmpty().filter { it.second.contains(query.trim(), true) } }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 190.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (matches.isEmpty()) item {
            Text(if (apps == null) "Loading apps…" else "No matching apps", Modifier.padding(8.dp),
                color = Ash, style = MaterialTheme.typography.bodySmall)
        }
        items(matches, key = { it.first }) { (pkg, label) ->
            CampfireRow(label, "", LarpIcons.Apps, Ember, packageName = pkg) {
                NotificationActionUnlock.run(c) {
                    val intent = c.packageManager.getLaunchIntentForPackage(pkg) ?: return@run
                    if (runCatching { c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) onLaunch()
                }
            }
        }
    }
}
