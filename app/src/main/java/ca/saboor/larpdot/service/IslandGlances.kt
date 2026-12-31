package ca.saboor.larpdot.service

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.core.content.edit
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date

internal fun glance(key: String, label: String, title: String, detail: String, compact: String,
                    time: Long, open: PendingIntent? = null, owner: String = "android") =
    NotificationActivityInfo(key, owner, label, title, detail, NotificationActivityKind.GLANCE,
        null, null, false, null, false, time, open, emptyList(), shortCriticalText = compact)

internal fun publishGlance(key: String, value: NotificationActivityInfo?) {
    if (value == null) NotificationActivityState.removeSystemActivity(key)
    else NotificationActivityState.postSystemActivity(value)
}

/** All-day rows arrive in UTC order, but their local midnight can precede or
 * follow a timed event. Limit by local start and keep every tie at the cutoff. */
internal class CalendarAgenda(private val limit: Int = Int.MAX_VALUE) {
    private val items = mutableListOf<NotificationActivityInfo>()
    val events: List<NotificationActivityInfo> get() = items

    fun add(start: Long, create: () -> NotificationActivityInfo) {
        if (limit <= 0 || items.size >= limit && start > items.last().postedAtMillis) return
        val index = items.indexOfLast { it.postedAtMillis <= start } + 1
        items.add(index, create())
        if (items.size > limit && index < limit) {
            val cutoff = items[limit - 1].postedAtMillis
            while (items.last().postedAtMillis > cutoff) items.removeAt(items.lastIndex)
        }
    }
}

internal object IslandGlances {
    const val ALARM = "glance:alarm"
    const val CALENDAR = "glance:calendar"
    const val SIGNAL = "glance:signal"
    const val SPEED = "glance:speed"
    const val STORAGE = "glance:storage"
    const val PINNED = "glance:pinned"
    const val WORLD_CLOCK = "glance:world_clock"
    const val LOCK = "glance:lock"

    fun isPinned(key: String?): Boolean = key == PINNED || key == SPEED || key == WORLD_CLOCK || key == STORAGE

    internal val agenda = MutableStateFlow<List<NotificationActivityInfo>>(emptyList())
    internal val hiddenAgenda = MutableStateFlow<List<NotificationActivityInfo>>(emptyList())
    fun restoreEvent(c: Context, instance: String) {
        c.getSharedPreferences("hidden_calendar_instances", 0).edit { remove(instance) }
        calendarRevision.update { it + 1 }
    }

    fun hideEvent(c: Context, event: NotificationActivityInfo) {
        if (event.key != CALENDAR || event.calendarInstance.isBlank()) return
        val current = agenda.value.firstOrNull { it.calendarInstance == event.calendarInstance } ?: return
        c.getSharedPreferences("hidden_calendar_instances", 0).edit {
            putLong(current.calendarInstance, current.calendarEnd)
        }
        calendarRevision.update { it + 1 }
    }

    private val calendarRevision = MutableStateFlow(0)
    fun calendarIds(c: Context): Set<String>? =
        c.getSharedPreferences("calendar_sources", 0).getStringSet("ids", null)?.toSet()

    fun selectCalendars(c: Context, ids: Set<String>?) {
        c.getSharedPreferences("calendar_sources", 0).edit { putStringSet("ids", ids) }
        calendarRevision.update { it + 1 }
    }

    suspend fun calendars(c: Context): List<Pair<String, String>> = readCalendar { signal ->
        runCatching {
            val cols = arrayOf("_id", "calendar_displayName")
            c.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, cols, "visible=1", null,
                "calendar_displayName", signal)?.use { rows ->
                buildList {
                    while (rows.moveToNext()) {
                        signal.throwIfCanceled()
                        add(rows.getString(0) to rows.getString(1).orEmpty())
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    fun start(c: Context) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val available = combine(OverlayPreferences.isEnabledFlow, ScreenStateTracker.isScreenOn,
            ScreenStateTracker.isDeviceLocked) { enabled, screen, locked -> enabled && screen && !locked }
        val settings = combine(available, OverlayPreferences.notificationActivitySettingsFlow) { active, prefs ->
            prefs.takeIf { active && it.enabled }
        }
        scope.launch {
            settings.distinctUntilChanged(::sameScheduleSettings).collectLatest { opts ->
                if (opts != null && (opts.alarmWindowHours > 0 || opts.calendarWindowMinutes > 0))
                    watchSchedule(c, opts)
            }
        }
        scope.launch {
            settings.map { if (it?.worldClockEnabled == true) it.worldClockZone else null }
                .distinctUntilChanged().collectLatest { id ->
                    clockZone(id)?.let { watchWorldClock(c, it) }
                }
        }
        scope.launch {
            settings.map { it?.pinnedStatus() }.distinctUntilChanged().collectLatest {
                if (it != null) watchPinned(c, it)
            }
        }
        scope.launch {
            combine(OverlayPreferences.isEnabledFlow, OverlayPreferences.notificationActivitySettingsFlow, ScreenStateTracker.isScreenOn) {
                enabled, prefs, screen -> enabled && prefs.enabled && prefs.lockIndicator && screen
            }.distinctUntilChanged().collectLatest { enabled ->
                if (enabled) watchLockIndicator()
            }
        }
        scope.launch { settings.map { it?.wifiAnnouncements == true }.distinctUntilChanged().collectLatest { if (it) watchWifiChanges(c) } }
        scope.launch { settings.map { it?.weakSignal == true }.distinctUntilChanged().collectLatest { if (it) watchWeakSignal(c) } }
        scope.launch {
            settings.map { it?.storageThresholdPercent ?: 0 }.distinctUntilChanged().collectLatest { threshold ->
                if (threshold > 0 && threshold in storageThresholds) watchStorage(c, threshold)
            }
        }
        scope.launch {
            settings.map { it?.takeIf { prefs -> prefs.networkSpeed }?.speedTransfersOnly }
                .distinctUntilChanged().collectLatest { transfersOnly ->
                    if (transfersOnly != null) watchNetworkSpeed(c, transfersOnly)
                }
        }
        scope.launch { settings.map { it != null }.distinctUntilChanged().collectLatest { if (it) IslandProviders.observe(c) } }
        scope.launch { settings.map { it?.hotspotUsage == true && it.systemStatus }.distinctUntilChanged().collectLatest { if (it) HotspotUsage.observe(c) } }
    }

    internal fun sameScheduleSettings(a: NotificationActivitySettings?, b: NotificationActivitySettings?): Boolean {
        if (a == null || b == null) return a == b
        return a.calendarWindowMinutes == b.calendarWindowMinutes &&
            a.alarmWindowHours == b.alarmWindowHours &&
            (a.calendarWindowMinutes == 0 || a.calendarAllDay == b.calendarAllDay) &&
            (a.alarmWindowHours == 0 || a.alarmRemaining == b.alarmRemaining)
    }

    private suspend fun watchSchedule(c: Context, s: NotificationActivitySettings) = coroutineScope {
        val changes = Channel<Unit>(Channel.CONFLATED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { changes.trySend(Unit) }
        }
        val filter = IntentFilter().apply {
            if (s.alarmWindowHours > 0) addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { changes.trySend(Unit) }
        }
        val registered = c.tryRegisterReceiver(receiver, filter)
        val revisions = if (s.calendarWindowMinutes > 0) {
            // Subscribe before the initial query. Only subsequent revisions need another read.
            launch(start = CoroutineStart.UNDISPATCHED) {
                calendarRevision.drop(1).collect { changes.trySend(Unit) }
            }
        } else null
        var observingCalendar = false
        try {
            if (s.calendarWindowMinutes > 0) observingCalendar = runCatching {
                c.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
            }.isSuccess
            while (isActive) {
                val now = System.currentTimeMillis()
                if (s.alarmWindowHours > 0) publishGlance(ALARM, nextAlarm(c, now, s))
                if (s.calendarWindowMinutes > 0) {
                    val revision = calendarRevision.value
                    val snapshot = readCalendar { signal -> upcomingEvents(c, now, s, signal) }
                    // A source change, hide or restore already queued a new read.
                    if (revision == calendarRevision.value) publishCalendar(c, snapshot)
                }
                withTimeoutOrNull(60_000L - now % 60_000L) { changes.receive() }
            }
        } finally {
            revisions?.cancel()
            if (registered) c.releaseReceiver(receiver)
            if (observingCalendar) runCatching { c.contentResolver.unregisterContentObserver(observer) }
            changes.close()
            publishGlance(ALARM, null)
            agenda.value = emptyList()
            hiddenAgenda.value = emptyList()
            publishGlance(CALENDAR, null)
        }
    }

    internal fun nextAlarm(c: Context, now: Long, s: NotificationActivitySettings? = null): NotificationActivityInfo? {
        val alarm = c.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return null
        val remaining = alarm.triggerTime - now
        if (remaining <= 0 || (s != null && remaining > s.alarmWindowHours * 3_600_000L)) return null
        val clock = DateFormat.getTimeFormat(c).format(Date(alarm.triggerTime))
        return glance(ALARM, "Clock", "Next alarm · $clock", "In ${relativeMinutes(remaining)}",
            if (s?.alarmRemaining == true) relativeMinutes(remaining) else clock, alarm.triggerTime, alarm.showIntent ?: PendingIntent.getActivity(c, 0,
                Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), PendingIntent.FLAG_IMMUTABLE), alarm.showIntent?.creatorPackage ?: "android")
    }

    private class CalendarSnapshot(
        val events: List<NotificationActivityInfo> = emptyList(),
        val hidden: List<NotificationActivityInfo> = emptyList(),
        val expiries: Map<String, Long?> = emptyMap(),
    )

    private fun publishCalendar(c: Context, snapshot: CalendarSnapshot) {
        if (snapshot.expiries.isNotEmpty()) c.getSharedPreferences("hidden_calendar_instances", 0).edit {
            for ((key, end) in snapshot.expiries) {
                if (end == null) remove(key) else putLong(key, end)
            }
        }
        hiddenAgenda.value = snapshot.hidden
        agenda.value = snapshot.events
        publishGlance(CALENDAR, snapshot.events.firstOrNull()?.let { first ->
            val others = snapshot.events.count { it.postedAtMillis == first.postedAtMillis } - 1
            if (others > 0) first.copy(shortCriticalText = "${first.shortCriticalText} +$others") else first
        })
    }

    private fun upcomingEvents(
        c: Context, now: Long, s: NotificationActivitySettings, signal: CancellationSignal,
    ): CalendarSnapshot {
        if (c.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return CalendarSnapshot()
        val end = now + s.calendarWindowMinutes * 60_000L
        val dayMargin = if (s.calendarAllDay) 86_400_000L else 0L
        val ids = calendarIds(c)
        if (ids?.isEmpty() == true) return CalendarSnapshot()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            ContentUris.appendId(this, now - dayMargin)
            ContentUris.appendId(this, end + dayMargin)
        }.build()
        val hidden = c.getSharedPreferences("hidden_calendar_instances", 0).all
        return runCatching {
            val result = CalendarAgenda(limit = 10)
            val dismissed = CalendarAgenda()
            val format = DateFormat.getTimeFormat(c)
            c.contentResolver.query(uri, arrayOf("event_id", "calendar_id", "title", "begin", "end", "eventLocation", "allDay", "calendar_displayName", "calendar_color", "description"),
                "visible=1 AND (eventStatus!=2 OR eventStatus IS NULL)", null, "begin ASC, event_id ASC", signal)?.use { rows ->
                while (rows.moveToNext()) {
                    signal.throwIfCanceled()
                    if (ids != null && rows.getString(1) !in ids) continue
                    val allDay = rows.getInt(6) != 0
                    if (allDay && !s.calendarAllDay) continue
                    val occurrence = CalendarOccurrence(rows.getLong(0), rows.getLong(3), rows.getLong(4), allDay)
                    val start = occurrence.start
                    val finish = occurrence.finish
                    if (start > end || finish <= now) continue
                    val instance = occurrence.instance
                    val target = if (instance in hidden) dismissed else result
                    target.add(start) {
                        val open = occurrence.open(c)
                        val time = if (allDay) "All day" else "${format.format(Date(start))} – ${format.format(Date(finish))}"
                        glance(CALENDAR, "Calendar", rows.getString(2).orEmpty().ifBlank { "Calendar event" },
                            listOfNotNull(time, rows.getString(5)?.takeIf(String::isNotBlank)).joinToString(" · "),
                            if (allDay) time else if (start <= now) "Now" else "in ${relativeMinutes(start - now)}", start, open).copy(
                                calendarInstance = instance, calendarEnd = finish, calendarName = rows.getString(7),
                                notificationColor = if (rows.isNull(8)) null else rows.getInt(8),
                                calendarDescription = rows.getString(9)?.take(2000),
                            )
                    }
                }
            } ?: return CalendarSnapshot()
            CalendarSnapshot(result.events, dismissed.events, calendarExpiryChanges(hidden, dismissed.events, now))
        }.getOrElse { CalendarSnapshot() }
    }

    internal fun localAllDayBoundary(utcMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    internal fun relativeMinutes(millis: Long): String {
        val minutes = (millis + 59_999) / 60_000
        return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
    }
}
