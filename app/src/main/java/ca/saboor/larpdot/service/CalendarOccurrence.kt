package ca.saboor.larpdot.service

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.provider.CalendarContract
import ca.saboor.larpdot.notification.NotificationActivityInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Tell the provider when the screen locks, the island is disabled or the picker closes. */
internal suspend fun <T> readCalendar(query: (CancellationSignal) -> T): T = withContext(Dispatchers.IO) {
    suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        if (continuation.isActive) continuation.resumeWith(runCatching { query(signal) })
    }
}

/** Use the original provider times for identity and opening, even when an all-day
 * event is displayed at local midnight. */
internal class CalendarOccurrence(
    private val eventId: Long,
    private val begin: Long,
    private val end: Long,
    private val allDay: Boolean,
) {
    val instance get() = "$eventId:$begin"
    val start get() = if (allDay) IslandGlances.localAllDayBoundary(begin) else begin
    val finish get() = if (allDay) IslandGlances.localAllDayBoundary(end) else end

    fun viewIntent(): Intent {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        return Intent(Intent.ACTION_VIEW, uri).apply {
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
            // Extras alone don't distinguish two occurrences of a series to PendingIntent.
            if (Build.VERSION.SDK_INT >= 29) identifier = begin.toString()
        }
    }

    // The request code separates occurrences on Android 8 and 9. Refresh edits to the end time.
    fun open(context: Context): PendingIntent? = try {
        PendingIntent.getActivity(context, begin.hashCode(), viewIntent(),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    } catch (_: RuntimeException) {
        // A device may deny the action. Keep the event and the rest of the agenda readable.
        null
    }
}

/** Only discard an expired dismissal after checking for changes to the event.
 * An edit or a time-zone change can move its end past the original expiry. */
internal fun calendarExpiryChanges(
    saved: Map<String, *>, hidden: List<NotificationActivityInfo>, now: Long,
): Map<String, Long?> {
    if (saved.isEmpty()) return emptyMap()
    val current = hidden.associate { it.calendarInstance to it.calendarEnd }
    return buildMap {
        for ((instance, expiry) in saved) {
            val end = current[instance]
            if (end != null) {
                if (end != expiry) put(instance, end)
            } else if (expiry !is Long || expiry <= now) {
                put(instance, null)
            }
        }
    }
}
