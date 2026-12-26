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
