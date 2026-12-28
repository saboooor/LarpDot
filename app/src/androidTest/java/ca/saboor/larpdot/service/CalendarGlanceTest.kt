package ca.saboor.larpdot.service

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.provider.CalendarContract
import androidx.core.content.PermissionChecker
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class CalendarGlanceTest {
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
        try {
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
            val start = System.currentTimeMillis() - 60_000
            val event = c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                put("calendar_id", id)
                put("title", account)
                put("eventLocation", "Studio")
                put("description", "Bring a sketchbook")
                put("dtstart", start)
                put("dtend", start + 6 * 60_000)
                put("eventTimezone", "UTC")
            })
            assertNotNull(event)
            c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                put("calendar_id", id)
                put("title", "Simultaneous meeting")
                // The Android 13 Calendar widget reads this column as a non-null string.
                put("eventLocation", "Meeting room")
                put("dtstart", start)
                put("dtend", start + 6 * 60_000)
                put("eventTimezone", "UTC")
            })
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
                OverlayPreferences.setNotificationActivitySettings(c, settings.copy(enabled = true, calendarWindowMinutes = 15))
                val info = NotificationActivityState.eligibleActivities.first { cards -> cards.any { it.title == account } }
                    .single { it.key == IslandGlances.CALENDAR }
                assertTrue(info.text.orEmpty().contains("Studio"))
                assertEquals("Now +1", info.shortCriticalText)
                assertEquals(2, IslandGlances.agenda.value.count { it.postedAtMillis == info.postedAtMillis })
                assertNotNull(info.contentIntent)
                assertEquals(account, info.calendarName)
                assertEquals(android.graphics.Color.CYAN, info.notificationColor)
                assertEquals("Bring a sketchbook", info.calendarDescription)
                IslandGlances.hideEvent(c, info)
                IslandGlances.agenda.first { events -> events.none { it.calendarInstance == info.calendarInstance } }
                assertTrue(c.getSharedPreferences("hidden_calendar_instances", 0).contains(info.calendarInstance))
                IslandGlances.hiddenAgenda.first { events -> events.any { it.calendarInstance == info.calendarInstance } }
                IslandGlances.restoreEvent(c, info.calendarInstance)
                IslandGlances.agenda.first { events -> events.any { it.calendarInstance == info.calendarInstance } }
                IslandGlances.selectCalendars(c, emptySet())
                NotificationActivityState.eligibleActivities.first { cards -> cards.none { it.key == IslandGlances.CALENDAR } }
            }
        } finally {
            IslandGlances.selectCalendars(c, selection)
            OverlayPreferences.setNotificationActivitySettings(c, settings)
            automation.adoptShellPermissionIdentity(Manifest.permission.WRITE_CALENDAR)
            try { calendarId?.let { c.contentResolver.delete(ContentUris.withAppendedId(calendars, it), null, null) } }
            finally { automation.dropShellPermissionIdentity() }
        }
        Unit
    }
}
