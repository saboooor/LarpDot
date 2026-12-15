package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.*

@Composable
internal fun HubIcons(modifier: Modifier = Modifier) {
    val groups by NotificationHub.groups.collectAsState()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        groups.take(3).forEach { group ->
            group.icon?.let { Image(it.asImageBitmap(), group.label, Modifier.size(16.dp)) }
        }
    }
}

@Composable
internal fun ReceptionBars(bars: Int, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.semantics { contentDescription = "$bars of 4 signal bars" }) {
        val step = size.width / 4f
        val width = step * 0.72f
        repeat(4) { i ->
            val height = size.height * (0.30f + 0.23f * i)
            drawRoundRect(
                color = if (i < bars) color else color.copy(alpha = 0.32f),
                topLeft = Offset(i * step + (step - width) / 2f, size.height - height),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 4f),
            )
        }
    }
}

@Composable
internal fun GlancePanel(info: NotificationActivityInfo, inset: Dp, modifier: Modifier, providerLive: Boolean = false, preview: Boolean = false) {
    val c = LocalContext.current
    val locked by ScreenStateTracker.isDeviceLocked.collectAsState()
    if (locked && info.key != IslandGlances.LOCK) return
    if (info.providerHeightDp > 0 && android.os.Build.VERSION.SDK_INT >= 30) {
        val connections by IslandProviders.surfaceConnections.collectAsState()
        connections[info.key]?.let { endpoint ->
            ProviderExpandedCard(endpoint, info, providerLive, modifier.padding(start = 12.dp, end = 12.dp, top = inset.coerceAtLeast(22.dp), bottom = 12.dp))
            return
        }
    }
    val digits = if (info.key == IslandGlances.CODE) VerificationCards.displayCode.collectAsState().value else null
    if (info.key == IslandGlances.HUB) {
        val groups by NotificationHub.groups.collectAsState()
        var expanded by rememberSaveable { mutableStateOf<String?>(null) }
        LazyColumn(modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = inset.coerceAtLeast(30.dp), bottom = 8.dp)) {
            groups.forEach { group ->
                item(key = group.pkg) {
                    Row(Modifier.fillMaxWidth().islandSpread().clickable { expanded = group.pkg.takeUnless { it == expanded } }.padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.icon?.let { Image(it.asImageBitmap(), null, Modifier.size(22.dp)) }
                        Text(group.label, Modifier.weight(1f), color = Color.White)
                        Text(group.items.size.toString(), color = Color.LightGray)
                    }
                }
                if (expanded == group.pkg) items(group.items, key = { "notification:" + it.key }) { n ->
                    Column(Modifier.fillMaxWidth().islandSpread().clickable { NotificationHub.open(c, n.key) }.padding(vertical = 6.dp)) {
                        Text(n.title.ifBlank { group.label }, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (n.text.isNotBlank()) Text(n.text, color = Color.LightGray, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        return
    }
    val agenda by IslandGlances.agenda.collectAsState()
    val simultaneous = if (info.key == IslandGlances.CALENDAR) agenda.filter { it.postedAtMillis == info.postedAtMillis } else emptyList()
    var selected by remember(info.calendarInstance) { mutableStateOf(info.calendarInstance) }
    val event = simultaneous.firstOrNull { it.calendarInstance == selected } ?: info
    LazyColumn(modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = inset.coerceAtLeast(30.dp), bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (simultaneous.size > 1) items(simultaneous, key = { it.calendarInstance }) { other ->
            FilterChip(modifier = Modifier.islandSpread(), selected = other.calendarInstance == event.calendarInstance,
                onClick = { selected = other.calendarInstance }, label = { Text(other.title) })
        }
        val signal = info.weakSignalInfo
        if (signal != null) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    ReceptionBars(signal.bars, rememberActivityAccentColor(info), Modifier.size(42.dp, 32.dp).islandSpread())
                    Column(Modifier.islandSpread()) {
                        Text(info.title, color = Color.White, style = MaterialTheme.typography.titleMedium)
                        val strength = listOfNotNull(info.text, signal.dbm?.let { "$it dBm" }).joinToString(" · ")
                        Text(strength, color = Color.LightGray, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item {
                Text(signal.internetStatus, color = Color.White, modifier = Modifier.islandSpread().padding(top = 6.dp),
                    style = MaterialTheme.typography.bodyMedium)
            }
            signal.linkSpeedMbps?.let { speed -> item {
                Text("Wi-Fi link speed · $speed Mbps", modifier = Modifier.islandSpread(), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
            } }
        } else {
            item { Text(event.title, Modifier.islandSpread().morphingIslandText(event.title), color = Color.White, style = MaterialTheme.typography.titleMedium) }
            event.text?.takeIf(String::isNotBlank)?.let { item { Text(it, Modifier.islandSpread().morphingIslandText(it), color = Color.LightGray) } }
        }
        if (digits != null) item { Text(digits, Modifier.islandSpread(), color = Color.White, style = MaterialTheme.typography.headlineMedium) }
        if (info.key == IslandGlances.CALENDAR) {
            event.calendarName?.let { name -> item {
                Row(Modifier.islandSpread(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(10.dp).background(event.notificationColor?.let { Color(it) } ?: Color.Gray, androidx.compose.foundation.shape.CircleShape))
                    Text(name, color = Color.White)
                }
            } }
            event.calendarDescription?.takeIf { it.isNotBlank() }?.let { item { Text(it, Modifier.islandSpread(), color = Color.LightGray) } }
        }
        item {
            Row(Modifier.islandSpread(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (event.contentIntent != null) TextButton(enabled = !preview, onClick = {
                    NotificationActionUnlock.run(c) {
                        val current = if (event.key == IslandGlances.CALENDAR)
                            IslandGlances.agenda.value.firstOrNull { it.calendarInstance == event.calendarInstance }
                        else NotificationActivityState.eligibleActivities.value.firstOrNull { it.key == info.key }
                        current?.let { NotificationActivityState.open(c, it) }
                    }
                }) { Text(if (signal != null) "Network settings" else "Open") }
                if (info.key == IslandGlances.CALENDAR) TextButton(onClick = { IslandGlances.hideEvent(c, event) }) { Text("Hide event") }
                if (digits != null) TextButton(onClick = { VerificationCards.copy(c, digits) }) { Text("Copy code") }
                val controls = LocalIslandControlFeedback.current
                info.actions.forEach { action -> TextButton(onClick = { controls.performNotificationAction(c, info.key, action) }) { Text(action.title) } }
            }
        }
    }
}
