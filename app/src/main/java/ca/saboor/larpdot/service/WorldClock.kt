package ca.saboor.larpdot.service

import android.content.Context
import android.text.format.DateFormat
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

internal fun clockZone(id: String?): ZoneId? {
    if (id.isNullOrBlank() || id.length > 80) return null
    return try {
        ZoneId.of(id)
    } catch (_: DateTimeException) {
        null
    }
}

internal fun clockCity(id: String) = id.substringAfterLast('/').replace('_', ' ')

data class WorldClockInfo(val local: ZonedDateTime, val zone: ZoneId, val use24Hour: Boolean) {
    val remote: ZonedDateTime get() = local.withZoneSameInstant(zone)

    // Shift one instant, then convert. Either city can cross a daylight-saving boundary.
    internal fun shifted(hours: Int) = copy(local = local.plusHours(hours.toLong()))

    internal fun time(value: ZonedDateTime, locale: Locale = Locale.getDefault()): String =
        value.format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale))

    internal fun difference(): String {
        val minutes = (remote.offset.totalSeconds - local.offset.totalSeconds) / 60
        if (minutes == 0) return "Same time"
        val hours = abs(minutes) / 60
        val remainder = abs(minutes) % 60
        return buildString {
            if (hours != 0) append("$hours h ")
            if (remainder != 0) append("$remainder min ")
            append(if (minutes > 0) "ahead" else "behind")
        }
    }
}

internal fun worldClockGlance(clock: WorldClockInfo) = glance(
    IslandGlances.WORLD_CLOCK, "World clock", clockCity(clock.zone.id), clock.difference(),
    clock.time(clock.remote), 0L,
).copy(worldClock = clock)

internal suspend fun watchWorldClock(c: Context, zone: ZoneId) {
    try {
        minuteTicks().collect { now ->
            val local = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
            publishGlance(IslandGlances.WORLD_CLOCK, worldClockGlance(WorldClockInfo(local, zone, DateFormat.is24HourFormat(c))))
        }
    } finally {
        publishGlance(IslandGlances.WORLD_CLOCK, null)
    }
}
