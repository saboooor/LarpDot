package ca.saboor.larpdot.service

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarAgendaTest {
    private fun CalendarAgenda.event(start: Long, title: String) {
        add(start) { glance(IslandGlances.CALENDAR, "Calendar", title, "", "", start) }
    }

    @Test fun localMidnightDeterminesOrderOnBothSidesOfUtc() {
        val day = Instant.parse("2026-12-26T00:00:00Z").toEpochMilli()
        val toronto = CalendarAgenda()
        toronto.event(IslandGlances.localAllDayBoundary(day, ZoneId.of("America/Toronto")), "Tomorrow")
        toronto.event(Instant.parse("2026-12-26T04:45:00Z").toEpochMilli(), "Tonight")
        assertEquals(listOf("Tonight", "Tomorrow"), toronto.events.map { it.title })

        val tokyo = CalendarAgenda()
        tokyo.event(Instant.parse("2026-12-25T15:35:00Z").toEpochMilli(), "Meeting")
        tokyo.event(IslandGlances.localAllDayBoundary(day, ZoneId.of("Asia/Tokyo")), "All day")
        assertEquals(listOf("All day", "Meeting"), tokyo.events.map { it.title })
    }

    @Test fun hiddenEventsFollowEditedEndTimesEvenAfterTheOldEndPasses() {
        fun hidden(instance: String, end: Long) = glance(IslandGlances.CALENDAR, "Calendar", "Meeting", "", "", 10)
            .copy(calendarInstance = instance, calendarEnd = end)
        val changes = calendarExpiryChanges(
            mapOf("1:10" to 20L, "1:30" to 80L, "2:10" to 70L, "3:10" to 40L, "4:10" to 60L),
            listOf(hidden("1:10", 55), hidden("1:30", 50), hidden("2:10", 70)), now = 40,
        )
        // Update only the affected occurrences. A future dismissal may be on another calendar.
        assertEquals(mapOf("1:10" to 55L, "1:30" to 50L, "3:10" to null), changes)
    }

    @Test fun emptyCalendarsOnlyClearExpiredOrInvalidDismissals() {
        val saved = mapOf("expired" to 10L, "future" to 12L, "invalid" to "unknown")
        val changes = calendarExpiryChanges(saved, emptyList(), now = 11)
        assertEquals(mapOf("expired" to null, "invalid" to null), changes)
        assertEquals(emptyMap<String, Long?>(), calendarExpiryChanges(emptyMap<String, Long>(), emptyList(), 11))
    }

    @Test fun earlierEventsDisplaceLaterGroupsWithoutSplittingTies() {
        val agenda = CalendarAgenda(limit = 2)
        agenda.event(30, "Later")
        agenda.event(30, "Later too")
        agenda.event(20, "Second")
        agenda.event(10, "First")
        agenda.event(20, "Also second")
        agenda.add(40) { error("Do not create a card past the cutoff") }
        assertEquals(listOf("First", "Second", "Also second"), agenda.events.map { it.title })
    }
}
