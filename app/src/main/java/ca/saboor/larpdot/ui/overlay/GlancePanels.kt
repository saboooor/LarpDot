package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.notification.NetworkSpeed
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.*
import ca.saboor.larpdot.ui.theme.LarpIcons

private val wifiIcons by lazy { List(5) { receptionIcon(true, it) } }
private val cellularIcons by lazy { List(5) { receptionIcon(false, it) } }

internal fun signalIcon(wifi: Boolean, bars: Int): ImageVector =
    (if (wifi) wifiIcons else cellularIcons)[bars.coerceIn(0, 4)]

private fun receptionIcon(wifi: Boolean, bars: Int): ImageVector = ImageVector.Builder(
    name = (if (wifi) "wifi_" else "cellular_") + bars,
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).apply {
    repeat(4) { i ->
        path(
            stroke = SolidColor(Color.White),
            strokeAlpha = if (i < bars) 1f else 0.32f,
            strokeLineWidth = if (!wifi) 3.6f else if (i == 0) 4f else 2.4f,
            strokeLineCap = StrokeCap.Round,
        ) {
            if (!wifi) {
                val x = 4.2f + 5.2f * i
                moveTo(x, 19.5f)
                lineTo(x, 17f - 4.3f * i)
            } else if (i == 0) {
                moveTo(12f, 19f)
                lineTo(12f, 19.1f)
            } else {
                val halfWidth = 3.25f * i
                val y = 19f - 3.25f * i
                moveTo(12f - halfWidth, y)
                quadTo(12f, y - 2.9f * i, 12f + halfWidth, y)
            }
        }
    }
}.build()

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
    info.worldClock?.let { clock ->
        WorldClockPanel(clock, inset, modifier)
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
        if (info.networkSpeeds.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().islandSpread(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    val peak = info.networkSpeeds.maxOf { maxOf(it.download, it.upload) }.coerceAtLeast(1L)
                    SpeedColumn("Download", LarpIcons.Download, Color(0xFF80DBFF), info.networkSpeeds,
                        peak, Modifier.weight(1f), NetworkSpeed::download)
                    SpeedColumn("Upload", LarpIcons.Upload, Color(0xFFA7E9B6), info.networkSpeeds,
                        peak, Modifier.weight(1f), NetworkSpeed::upload)
                }
            }
        } else if (signal != null) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    ActivityIcon(info, Modifier.size(40.dp).islandSpread())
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
            if (info.storageUsedFraction != null) item {
                LinearProgressIndicator(
                    progress = { info.storageUsedFraction },
                    modifier = Modifier.fillMaxWidth().islandSpread().padding(vertical = 8.dp).height(8.dp),
                    color = info.notificationColor?.let { Color(it) } ?: Color.White,
                    trackColor = Color.White.copy(alpha = .18f),
                )
            }
        }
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
            if (!listControlsVisible) return@item
            Row(Modifier.listControlMotion().islandSpread(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (event.contentIntent != null) TextButton(
                    enabled = !preview,
                    colors = ButtonDefaults.textButtonColors(disabledContentColor = Color.White.copy(alpha = .65f)),
                    onClick = {
                        NotificationActionUnlock.run(c) {
                            val current = if (event.key == IslandGlances.CALENDAR)
                                IslandGlances.agenda.value.firstOrNull { it.calendarInstance == event.calendarInstance }
                            else NotificationActivityState.eligibleActivities.value.firstOrNull { it.key == info.key }
                            current?.let { NotificationActivityState.open(c, it) }
                        }
                    },
                ) {
                    Text(when (info.key) {
                        IslandGlances.SIGNAL, IslandGlances.SPEED -> "Network settings"
                        IslandGlances.STORAGE -> "Storage settings"
                        else -> "Open"
                    })
                }
                if (info.key == IslandGlances.CALENDAR) TextButton(onClick = { IslandGlances.hideEvent(c, event) }) { Text("Hide event") }
                val controls = LocalIslandControlFeedback.current
                info.actions.forEach { action -> TextButton(onClick = { controls.performNotificationAction(c, info.key, action) }) { Text(action.title) } }
            }
        }
    }
}

@Composable
private fun SpeedColumn(
    label: String,
    icon: ImageVector,
    tint: Color,
    samples: List<NetworkSpeed>,
    peak: Long,
    modifier: Modifier,
    rate: (NetworkSpeed) -> Long,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = tint)
            Text(label, color = tint, style = MaterialTheme.typography.labelLarge)
        }
        Text(formatNetworkSpeed(rate(samples.last())), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Canvas(Modifier.fillMaxWidth().height(26.dp)) {
            val step = size.width / SPEED_SAMPLES
            val corners = CornerRadius(step * .25f)
            samples.forEachIndexed { index, sample ->
                val height = size.height * (rate(sample) / peak.toFloat())
                val x = (SPEED_SAMPLES - samples.size + index) * step
                drawRoundRect(tint.copy(alpha = .18f), Offset(x, 0f), Size(step * .72f, size.height), corners)
                drawRoundRect(tint, Offset(x, size.height - height), Size(step * .72f, height), corners)
            }
        }
    }
}
