package ca.saboor.larpdot.ui.overlay

import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.WorldClockInfo
import ca.saboor.larpdot.service.clockCity
import ca.saboor.larpdot.ui.theme.LarpIcons
import java.time.ZonedDateTime

@Composable
internal fun WorldClockPanel(clock: WorldClockInfo, inset: Dp, modifier: Modifier) {
    var hours by remember(clock.zone) { mutableIntStateOf(0) }
    val shown = remember(clock, hours) { clock.shifted(hours) }
    Column(
        modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = inset.coerceAtLeast(30.dp), bottom = 8.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Row(Modifier.fillMaxWidth().islandSpread(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ClockColumn("Here", shown.local, shown, Modifier.weight(1f))
            ClockColumn(clockCity(shown.zone.id), shown.remote, shown, Modifier.weight(1f))
        }
        Text(shown.difference(), Modifier.islandSpread(), color = Color.LightGray,
            style = MaterialTheme.typography.bodySmall)
        if (listControlsVisible) {
            Row(Modifier.fillMaxWidth().listControlMotion().islandSpread(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = { hours-- }, enabled = hours > -24) {
                    Icon(LarpIcons.Remove, "One hour earlier", tint = if (hours > -24) Color.White else Color.Gray)
                }
                TextButton(onClick = { hours = 0 }, enabled = hours != 0,
                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White, disabledContentColor = Color.LightGray)) {
                    val label = when {
                        hours == 0 -> "Now"
                        hours > 0 -> "+$hours h · Reset"
                        else -> "$hours h · Reset"
                    }
                    Text(label, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                IconButton(onClick = { hours++ }, enabled = hours < 24) {
                    Icon(LarpIcons.Add, "One hour later", tint = if (hours < 24) Color.White else Color.Gray)
                }
            }
        }
    }
}

@Composable
private fun ClockColumn(label: String, time: ZonedDateTime, clock: WorldClockInfo, modifier: Modifier) {
    val daytime = time.hour in 6..17
    val locale = LocalConfiguration.current.locales[0]
    val timePattern = remember(locale, clock.use24Hour) { clock.timePattern(locale) }
    val datePattern = remember(locale) { DateFormat.getBestDateTimePattern(locale, "MMMEd") }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(if (daytime) LarpIcons.WbSunny else LarpIcons.Bedtime, contentDescription = null,
                modifier = Modifier.size(16.dp), tint = if (daytime) Color(0xFFFFD77C) else Color(0xFFBBC8FF))
            Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(clock.time(time, locale, timePattern), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Text(clock.date(time, locale, datePattern), color = Color.LightGray,
            style = MaterialTheme.typography.bodySmall)
    }
}
