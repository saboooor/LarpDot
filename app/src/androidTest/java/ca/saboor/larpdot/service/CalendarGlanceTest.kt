package ca.saboor.larpdot.service

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.provider.CalendarContract
import androidx.core.content.PermissionChecker
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.notification.NotificationActivityState
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalendarGlanceTest {
    @Test fun leavingTheCalendarCancelsTheProviderAndDiscardsLateRows() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelled = CountDownLatch(1)
        val interrupted = CompletableDeferred<Boolean>()
        var published = false
        withTimeout(5_000) {
            val reader = launch {
                readCalendar { signal ->
                    signal.setOnCancelListener { cancelled.countDown() }
                    started.complete(Unit)
                    interrupted.complete(cancelled.await(3, TimeUnit.SECONDS))
                }
                published = true
            }
            started.await()
            reader.cancelAndJoin()
            assertTrue(interrupted.await())
        }
        assertFalse(published)
    }

    @Test fun actionsDistinguishOccurrencesAndRefreshEditsOnEveryAndroidVersion() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val begin = Instant.parse("2026-12-10T16:00:00Z").toEpochMilli()
        val first = CalendarOccurrence(10, begin, begin + 600_000, false)
        val edited = CalendarOccurrence(10, begin, begin + 900_000, false)
        val later = CalendarOccurrence(10, begin + 3_600_000, begin + 4_200_000, false)
        val other = CalendarOccurrence(11, begin, begin + 600_000, false)
        val actions = listOf(first, edited, later, other).map { requireNotNull(it.open(c)) }
        try {
            assertEquals(actions[0], actions[1])
            assertNotEquals(actions[0], actions[2])
            assertNotEquals(actions[0], actions[3])
            assertEquals(begin + 900_000, edited.viewIntent().getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0))
            assertFalse(edited.viewIntent().getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true))
        } finally {
            actions.forEach { it.cancel() }
        }
    }

    @Test fun openKeepsProviderTimesForAllDayEvents() {
        val begin = Instant.parse("2026-03-08T00:00:00Z").toEpochMilli()
        val end = begin + 86_400_000
        val day = CalendarOccurrence(10, begin, end, true).viewIntent()
        assertEquals(Intent.ACTION_VIEW, day.action)
        assertEquals(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, 10), day.data)
        assertEquals(begin, day.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0))
        assertEquals(end, day.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0))
        assertTrue(day.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false))
    }

    @SdkSuppress(minSdkVersion = 29)
    @Test fun selectedCalendarPublishesUpcomingEventAndWithdrawsOnDeselection() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val c = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        val settings = OverlayPreferences.getNotificationActivitySettings(c)
        val selection = IslandGlances.calendarIds(c)
        val account = "LarpDot test " + System.nanoTime()
        val calendars = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter("account_name", account).appendQueryParameter("account_type", "LOCAL").build()
        automation.adoptShellPermissionIdentity(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        var calendarId: Long? = null
        var hiddenInstance: String? = null
        try {
            // Reading while the fixture is being inserted can publish an incomplete agenda on reruns.
            IslandGlances.selectCalendars(c, emptySet())
            val calendar = c.contentResolver.insert(calendars, ContentValues().apply {
                put("account_name", account)
                put("account_type", "LOCAL")
                put("name", account)
                put("calendar_displayName", account)
                put("ownerAccount", account)
                put("calendar_access_level", CalendarContract.Calendars.CAL_ACCESS_OWNER)
                put("calendar_color", android.graphics.Color.CYAN)
                put("visible", 1)
                put("sync_events", 1)
            })!!
            val id = ContentUris.parseId(calendar)
            calendarId = id
            val start = System.currentTimeMillis() / 1_000 * 1_000 - 60_000
            val event = c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                put("calendar_id", id)
                put("title", account)
                put("eventLocation", "Studio")
                put("description", "Bring a sketchbook")
                put("dtstart", start)
                put("dtend", start + 6 * 60_000)
                put("eventTimezone", "UTC")
            })!!
            c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                put("calendar_id", id)
                put("title", "Simultaneous meeting")
                // The Android 13 Calendar widget reads this column as a non-null string.
                put("eventLocation", "Meeting room")
                put("dtstart", start)
                put("dtend", start + 6 * 60_000)
                put("eventTimezone", "UTC")
            })
            val series = c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                put("calendar_id", id)
                put("title", "Hourly meeting")
                put("eventLocation", "Room 1")
                put("dtstart", start + 10 * 60_000)
                put("duration", "PT10M")
                val date = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.US).withZone(ZoneOffset.UTC)
                put("rdate", listOf(10, 70).joinToString(",") { date.format(Instant.ofEpochMilli(start + it * 60_000L)) })
                put("eventTimezone", "UTC")
            })!!
            // Drop the shell identity before granting the app's own access. At startup
            // the permission bit can be set before AppOps allows the provider to return rows.
            automation.dropShellPermissionIdentity()
            val readCalendar = Manifest.permission.READ_CALENDAR
            automation.grantRuntimePermission(c.packageName, readCalendar)
            withTimeout(10_000) {
                while (PermissionChecker.checkSelfPermission(c, readCalendar) != PermissionChecker.PERMISSION_GRANTED) {
                    delay(20)
                }
                IslandGlances.selectCalendars(c, setOf(id.toString()))
                OverlayPreferences.setNotificationActivitySettings(c, settings.copy(enabled = true, calendarWindowMinutes = 120))
                IslandGlances.agenda.first { events -> events.size == 4 && events.first().title == account }
                val info = NotificationActivityState.eligibleActivities.first { cards -> cards.any { it.title == account } }
                    .single { it.key == IslandGlances.CALENDAR }
                assertTrue(info.text.orEmpty().contains("Studio"))
                assertEquals("Now +1", info.shortCriticalText)
                assertEquals(2, IslandGlances.agenda.value.count { it.postedAtMillis == info.postedAtMillis })
                assertNotNull(info.contentIntent)
                assertEquals(account, info.calendarName)
                assertEquals(android.graphics.Color.CYAN, info.notificationColor)
                assertEquals("Bring a sketchbook", info.calendarDescription)
                val prefix = "${ContentUris.parseId(series)}:"
                val meetings = IslandGlances.agenda.value.filter { it.calendarInstance.startsWith(prefix) }
                assertEquals(listOf(start + 10 * 60_000, start + 70 * 60_000), meetings.map { it.postedAtMillis })
                assertNotNull(meetings[0].contentIntent)
                assertNotNull(meetings[1].contentIntent)
                assertNotEquals(meetings[0].contentIntent, meetings[1].contentIntent)
                hiddenInstance = info.calendarInstance
                IslandGlances.hideEvent(c, info)
                IslandGlances.agenda.first { events -> events.none { it.calendarInstance == info.calendarInstance } }
                assertTrue(c.getSharedPreferences("hidden_calendar_instances", 0).contains(info.calendarInstance))
                IslandGlances.hiddenAgenda.first { events -> events.any { it.calendarInstance == info.calendarInstance } }
                // An organizer can extend an event after it was hidden.
                val extendedEnd = start + 20 * 60_000
                automation.adoptShellPermissionIdentity(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                try {
                    assertEquals(1, c.contentResolver.update(event, ContentValues().apply {
                        put("dtstart", start)
                        put("dtend", extendedEnd)
                        put("eventTimezone", "UTC")
                    }, null, null))
                } finally {
                    automation.dropShellPermissionIdentity()
                }
                IslandGlances.selectCalendars(c, setOf(id.toString()))
                IslandGlances.hiddenAgenda.first { entries ->
                    entries.any { it.calendarInstance == info.calendarInstance && it.calendarEnd == extendedEnd }
                }
                assertEquals(extendedEnd, c.getSharedPreferences("hidden_calendar_instances", 0)
                    .getLong(info.calendarInstance, -1L))
                IslandGlances.restoreEvent(c, info.calendarInstance)
                hiddenInstance = null
                IslandGlances.agenda.first { events -> events.any { it.calendarInstance == info.calendarInstance } }
                IslandGlances.selectCalendars(c, emptySet())
                NotificationActivityState.eligibleActivities.first { cards -> cards.none { it.key == IslandGlances.CALENDAR } }
            }
        } finally {
            hiddenInstance?.let { IslandGlances.restoreEvent(c, it) }
            IslandGlances.selectCalendars(c, selection)
            OverlayPreferences.setNotificationActivitySettings(c, settings)
            automation.adoptShellPermissionIdentity(Manifest.permission.WRITE_CALENDAR)
            try { calendarId?.let { c.contentResolver.delete(ContentUris.withAppendedId(calendars, it), null, null) } }
            finally { automation.dropShellPermissionIdentity() }
        }
        Unit
    }
}
