package ca.saboor.larpdot.service

import android.content.Context
import android.text.format.DateFormat
import ca.saboor.larpdot.notification.NotificationActivityInfo
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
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

    internal fun timePattern(locale: Locale): String =
        DateFormat.getBestDateTimePattern(locale, if (use24Hour) "Hm" else "hm")

    internal fun time(value: ZonedDateTime, locale: Locale = Locale.getDefault(), pattern: String? = null): String {
        // Some ICU locales return just "h:mm" for "hm", making noon and midnight indistinguishable.
        val unambiguous = pattern?.takeIf { use24Hour || 'a' in it }
        return clockText(value, locale, unambiguous, if (use24Hour) "HH:mm" else "h:mm a")
    }

    internal fun date(value: ZonedDateTime, locale: Locale, pattern: String): String =
        clockText(value, locale, pattern, "EEE, MMM d")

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

// Format the city's own wall time, including its date on the other side of midnight.
private fun clockText(value: ZonedDateTime, locale: Locale, pattern: String?, fallback: String): String {
    val formatter = try {
        DateTimeFormatter.ofPattern(pattern ?: fallback, locale)
    } catch (_: IllegalArgumentException) {
        // A platform ICU pattern can contain symbols unsupported by java.time.
        DateTimeFormatter.ofPattern(fallback, locale)
    }
    return value.format(formatter.withDecimalStyle(DecimalStyle.of(locale)))
}

internal fun worldClockGlance(
    clock: WorldClockInfo,
    locale: Locale = Locale.getDefault(),
    timePattern: String? = null,
) = glance(
    IslandGlances.WORLD_CLOCK, "World clock", clockCity(clock.zone.id), clock.difference(),
    clock.time(clock.remote, locale, timePattern), 0L,
).copy(worldClock = clock)

internal fun worldClockGlance(context: Context, local: ZonedDateTime, zone: ZoneId): NotificationActivityInfo {
    val clock = WorldClockInfo(local, zone, DateFormat.is24HourFormat(context))
    val locale = context.resources.configuration.locales[0]
    return worldClockGlance(clock, locale, clock.timePattern(locale))
}

internal suspend fun watchWorldClock(c: Context, zone: ZoneId) {
    try {
        minuteTicks().collect { now ->
            val local = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
            publishGlance(IslandGlances.WORLD_CLOCK, worldClockGlance(c, local, zone))
        }
    } finally {
        publishGlance(IslandGlances.WORLD_CLOCK, null)
    }
}
