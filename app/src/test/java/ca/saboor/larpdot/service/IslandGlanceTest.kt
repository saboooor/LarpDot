package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.WeakSignalInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class IslandGlanceTest {
    private fun route(title: String, detail: String = "", chip: String? = null) =
        glance("maps", "Maps", title, detail, "", 0).copy(kind = NotificationActivityKind.NAVIGATION, shortCriticalText = chip)

    @Test fun readsManeuverDistanceWithoutTreatingTripTotalsAsTurns() {
        assertEquals(152.4, NavigationApproach.parse(route("In 500 ft, turn right"))!!.second, 0.001)
        assertEquals(402.336, NavigationApproach.parse(route("Keep left in 0.25 mi"))!!.second, 0.001)
        assertEquals(300.0, NavigationApproach.parse(route("Turn right", "3 km remaining", "0,3 km"))!!.second, 0.001)
        assertEquals(1000.0, NavigationApproach.parse(route("1,000 m", "Take exit 4"))!!.second, 0.001)
        assertNull(NavigationApproach.parse(route("Turn left", "100 m remaining · ETA 10:20")))
        assertEquals(100.0, NavigationApproach.parse(route("100 m", "Rue du Port"))!!.second, 0.001)
        assertNull(NavigationApproach.parse(route("200 m remaining to destination")))
        assertNull(NavigationApproach.parse(route("15 min · 4 mi", "Arrive at 10:20")))
    }

    @Test fun readsLocalizedDistancesInTheTitleInstructionAndChip() {
        assertEquals(150.0, NavigationApproach.parse(route("In ١٥٠ m, turn right"))!!.second, 0.001)
        assertEquals(250.0, NavigationApproach.parse(route("Keep left in ०.२५ km"))!!.second, 0.001)
        assertEquals(1000.0, NavigationApproach.parse(route("Take exit 4", chip = "１,０００ m"))!!.second, 0.001)
        assertEquals(250.0, NavigationApproach.parse(route("𝟚𝟝𝟘 m", "Rue du Port"))!!.second, 0.001)
        assertEquals(300.0, NavigationApproach.parse(route("Turn left", chip = "٠٫٣ km"))!!.second, 0.001)
        assertEquals(1000.0, NavigationApproach.parse(route("١٬٠٠٠ m", "Turn left"))!!.second, 0.001)
        assertNull(NavigationApproach.parse(route("Turn right in ${"9".repeat(320)} km")))
    }

    @Test fun distancesBelowOneUseADecimalCommaEvenWithThreeDigits() {
        fun meters(distance: String) = NavigationApproach.parse(route("Turn left", chip = distance))!!.second
        assertEquals(1.0, meters("0,001 km"), 0.001)
        assertEquals(150.0, meters("０,１５０ km"), 0.001)
        assertEquals(201.168, meters("०,१२५ mi"), 0.001)
        assertEquals(1_000.0, meters("1,000 m"), 0.001)
        assertEquals(12_345.0, meters("١٢٬٣٤٥ m"), 0.001)
    }

    @Test fun changingDigitStyleDoesNotRepeatTheTurnAlert() {
        val tracker = NavigationApproach.Tracker()
        val turn = route("In ١٥٠ m, turn right")
        assertEquals(listOf(turn), tracker.update(listOf(turn), 200))
        assertTrue(tracker.update(listOf(route("In 150 m, turn right")), 200).isEmpty())
    }

    @Test fun aRepeatedDistanceCanMoveBetweenTheTitleTextAndChipWithoutAnotherAlert() {
        val tracker = NavigationApproach.Tracker()
        fun alerts(title: String, text: String = "", chip: String? = null) =
            tracker.update(listOf(route(title, text, chip)), 200).size
        assertEquals(1, alerts("180 m", "In 180 m, turn left onto King Street"))
        assertEquals(0, alerts("120 m", "In 120 m, turn left onto King Street"))
        assertEquals(0, alerts("70 m", "Turn left onto King Street in 70 m"))
        assertEquals(0, alerts("Turn left onto King Street", "2 km remaining", "50 m"))
        assertEquals(1, alerts("40 m", "Turn left onto Queen Street in 40 m"))
        assertEquals(0, alerts("Turn left", "Turn left onto Queen Street in 30 m", "25 m"))
    }

    @Test fun chipOrTrailingDistanceCannotTurnATripSummaryIntoAManeuver() {
        assertNull(NavigationApproach.parse(route("200 m remaining to destination", chip = "200 m")))
        assertNull(NavigationApproach.parse(route("1 min to destination in 100 m")))
        assertNull(NavigationApproach.parse(route("Destination · ETA 10:20", "80 m")))
        assertNull(NavigationApproach.parse(route("Destination • ETA 10:20", "80 m")))
        assertNull(NavigationApproach.parse(route("120 m • 2 min", "Turn right")))
        assertNull(NavigationApproach.parse(route("80 m", "Driving • ETA 10:20")))
        assertEquals("take exit 4" to 90.0, NavigationApproach.parse(
            route("90 m", "Take exit 4 in 90 m • ETA 10:20")))
        assertEquals("turn right", NavigationApproach.parse(
            route("200 m remaining to destination", "Turn right in 100 m", "100 m"))?.first)
    }

    @Test fun nonbreakingSpacesWorkWithinGroupedNumbersAndAroundDirections() {
        assertEquals(150.0, NavigationApproach.parse(route("In\u00a0150\u202fm, turn right"))!!.second, 0.001)
        assertEquals(9000.0, NavigationApproach.parse(route("Take exit 3 in 9\u202f000 m"))!!.second, 0.001)
        assertEquals(12000.0, NavigationApproach.parse(route("١٢\u00a0٠٠٠\u00a0m", "Rue du Port"))!!.second, 0.001)
        assertNull(NavigationApproach.parse(route("2\u202f50 m", "Take exit 2")))
    }

    @Test fun aNonNavigationUpdateEndsTheOldApproachWithThatKey() {
        val tracker = NavigationApproach.Tracker()
        val turn = route("Turn right in 100 m")
        assertEquals(listOf(turn), tracker.update(listOf(turn), 200))
        assertTrue(tracker.update(listOf(turn.copy(kind = NotificationActivityKind.LIVE_UPDATE)), 200).isEmpty())
        assertEquals(listOf(turn), tracker.update(listOf(turn), 200))
    }

    @Test fun aDistanceOnTheManeuverWinsOverALooseNumberAndTheNextInstruction() {
        assertEquals("turn left" to 800.0, NavigationApproach.parse(
            route("50 m", "Turn left in 800 m, then keep right in 40 m")))
        assertEquals("turn left" to 200.0, NavigationApproach.parse(
            route("In 200 m, Turn left then take exit 3 in 40 m")))
        assertEquals("turn left" to 80.0, NavigationApproach.parse(
            route("80 m · Turn left in 80 m")))
        assertEquals("take exit 12" to 60.0, NavigationApproach.parse(
            route("Take exit 12 in 100 m", chip = "60 m")))
        assertEquals("take exit 13" to 70.0, NavigationApproach.parse(
            route("Take exit 13 in 70 m")))
    }

    @Test fun triggersOnceUntilAnotherManeuverOrANewApproach() {
        val tracker = NavigationApproach.Tracker()
        fun triggers(distance: Int, turn: String = "Turn left") =
            tracker.update(listOf(route("$turn in $distance m")), 200).size
        assertEquals(0, triggers(400))
        assertEquals(1, triggers(200))
        assertEquals(0, triggers(210))
        assertEquals(0, triggers(150))
        assertEquals(1, triggers(100, "Keep right"))
        assertEquals(0, triggers(400, "Keep right"))
        assertEquals(1, triggers(100, "Keep right"))
        tracker.update(emptyList(), 200)
        assertEquals(1, triggers(100, "Keep right"))
    }

    @Test fun unrelatedEditsKeepTheSamePinnedStatus() {
        val clock = NotificationActivitySettings(pinnedClock = true)
        assertNull(clock.copy(pinnedClock = false).pinnedStatus())
        assertEquals(clock.pinnedStatus(), clock.copy(pinnedBatteryLowOnly = true, lowBatteryThresholdPercent = 20).pinnedStatus())
        val both = clock.copy(pinnedBattery = true)
        assertNotEquals(clock.pinnedStatus(), both.pinnedStatus())
        assertEquals(both.pinnedStatus(), both.copy(progressOutline = !both.progressOutline, lowBatteryThresholdPercent = 20).pinnedStatus())
        assertNotEquals(both.pinnedStatus(), both.copy(pinnedBatteryLowOnly = true).pinnedStatus())
    }

    @Test fun pinnedStatusOnlyCollectsVisibleSources() = runBlocking {
        val clock = NotificationActivitySettings(pinnedClock = true)
        val battery = NotificationActivitySettings(pinnedBattery = true, pinnedBatteryLowOnly = true, lowBatteryThresholdPercent = 15)
        val unused = flow<Nothing> { error("Unused source was collected") }
        assertEquals(listOf("8:00"), clock.pinnedStatus()!!.labels(flowOf("8:00"), unused).toList())
        assertEquals(listOf("", "15%", "14%", ""), battery.pinnedStatus()!!.labels(
            unused, flowOf(null, 16, 15, 15, 14, 17),
        ).toList())
        assertEquals(listOf("8:00 · 51%"), clock.copy(pinnedBattery = true).pinnedStatus()!!.labels(
            flowOf("8:00"), flowOf(51),
        ).toList())
    }

    @Test fun onlyChangesToActiveScheduleOptionsRestartTheWatcher() {
        val events = NotificationActivitySettings(calendarWindowMinutes = 15)
        assertFalse(IslandGlances.sameScheduleSettings(events, null))
        assertFalse(IslandGlances.sameScheduleSettings(null, events))
        assertTrue(IslandGlances.sameScheduleSettings(events, events.copy(progressOutline = !events.progressOutline)))
        assertTrue(IslandGlances.sameScheduleSettings(events, events.copy(alarmRemaining = true)))
        assertFalse(IslandGlances.sameScheduleSettings(events, events.copy(calendarAllDay = true)))
        assertFalse(IslandGlances.sameScheduleSettings(events, events.copy(calendarWindowMinutes = 30)))

        val alarms = NotificationActivitySettings(alarmWindowHours = 1)
        assertTrue(IslandGlances.sameScheduleSettings(alarms, alarms.copy(calendarAllDay = true)))
        assertFalse(IslandGlances.sameScheduleSettings(alarms, alarms.copy(alarmRemaining = true)))
        assertFalse(IslandGlances.sameScheduleSettings(alarms, alarms.copy(alarmWindowHours = 2)))
    }

    @Test fun alarmCountdownRoundsUpAndAllDayBoundariesFollowLocalCalendarDates() {
        assertEquals("1m", IslandGlances.relativeMinutes(1))
        assertEquals("1h 0m", IslandGlances.relativeMinutes(3_600_000L))
        val march8 = Instant.parse("2026-03-08T00:00:00Z").toEpochMilli()
        val zone = ZoneId.of("America/Toronto")
        val start = IslandGlances.localAllDayBoundary(march8, zone)
        val finish = IslandGlances.localAllDayBoundary(march8 + 86_400_000L, zone)
        assertEquals(Instant.parse("2026-03-08T05:00:00Z").toEpochMilli(), start)
        assertEquals(23 * 3_600_000L, finish - start)
    }

    @Test fun searchRanksStartsThenWordsThenSubstrings() {
        val labels = listOf("Dreamap", "Offline Map", "Maps", "Weather")
        val matches = ca.saboor.larpdot.ui.overlay.CampfireSearchIndex(labels) { it }.matches("map")
        assertEquals(listOf("Maps", "Offline Map", "Dreamap"), matches)
    }

    @Test fun statusBarLimitsOnlyTheWingTouchingAnIcon() {
        val icons = listOf(androidx.compose.ui.unit.IntRect(0, 3, 60, 18),
            androidx.compose.ui.unit.IntRect(83, 120, 160, 140))
        assertEquals(27f to 90f, statusBarWingRoom(icons, 100f, 10f, 20f, 18f, 200f, 3f))
        assertEquals(90f to 90f, statusBarWingRoom(emptyList(), 100f, 10f, 20f, 18f, 200f, 3f))
        assertEquals(0f to 0f, statusBarWingRoom(listOf(androidx.compose.ui.unit.IntRect(92, 0, 110, 20)),
            100f, 10f, 20f, 18f, 200f, 3f))
    }

    @Test fun statusBarGapYieldsToTheContentButNeverExtendsIntoAnIconSlot() {
        val icons = listOf(
            androidx.compose.ui.unit.IntRect(475, 0, 538, 200),
            androidx.compose.ui.unit.IntRect(873, 61, 920, 139),
        )
        fun room(width: Float) = statusBarWingRoom(
            icons, centerX = 671.5f, centerY = 100f, span = 96f, height = 96f,
            screenWidth = 1344f, margin = 10f, preferredWidth = width,
        )
        assertEquals(75.5f to 143.5f, room(70f))
        assertEquals(85f to 143.5f, room(85f))
        assertEquals(85.5f to 143.5f, room(90f))
    }

    @Test fun clockWidthChangesAccumulateAgainstTheLastLayout() {
        var room = 40f
        fun update(measured: Float): Float {
            room = stableStatusBarRoomPx(room, measured, preferredWidth = 24f, density = 1f)
            return room
        }
        for (width in 39 downTo 38) assertEquals(40f, update(width.toFloat()))
        assertEquals(37f, update(37f))
        for (width in 38..45) assertEquals(37f, update(width.toFloat()))
        assertEquals(46f, update(46f))
        assertEquals(0f, update(0f))
        assertEquals(72f, update(72f))
    }

    @Test fun clockToleranceCannotSpendTheIconGapTwice() {
        val density = 2.3125f
        val preferred = 30.6f * density
        fun room(gap: Int): Float {
            val measured = statusBarWingRoom(
                listOf(androidx.compose.ui.unit.IntRect(0, 0, 90 - gap, 20)),
                100f, 10f, 20f, 18f, 200f, STATUS_ICON_MARGIN_DP * density, preferred,
            ).first
            return stableStatusBarRoomPx(75f, measured, preferred, density)
        }
        assertEquals(75f, room(79))
        assertEquals(preferred, room(71))
        assertEquals(70f, room(70))
    }

    @Test fun providerOrderAppliesToBothTheCurrentAndSecondaryActivity() {
        val item = IslandPriorityItem.Provider("org.test/.Weather")
        assertEquals(item, IslandPriorityItem.fromName(item.name))
        val alarm = glance(IslandGlances.ALARM, "Alarm", "Alarm", "", "8:00", 0L)
        for (suffix in listOf("", "#forecast")) {
            val weather = glance("glance:provider:" + item.component + suffix, "Weather", "Sunny", "", "20°", 0L)
            for (primary in listOf(weather, alarm)) {
                fun slots(order: List<IslandPriorityItem>) = builtInIslandSlots(true, false, primary, emptyList(),
                    priorityOrder = order, eligibleActivities = listOf(weather, alarm)).ordered.map { it.content }
                val high = slots(listOf(item, IslandPriorityItem.MEDIA))
                assertEquals(weather.key, high.first().activityKey)
                val low = slots(listOf(IslandPriorityItem.MEDIA, item))
                assertNull(low.first().activityKey)
            }
        }
    }

    @Test fun attachmentsFollowTheTrackAndOptionalArtist() {
        val song = ca.saboor.larpdot.media.MediaTrackInfo(title = "Same Title", artist = "First Artist")
        val attachment = IslandProviders.Attachment("com.example", "same title", "first artist", "Lyrics", null)
        assertTrue(attachment.matches(song))
        assertFalse(attachment.matches(song.copy(artist = "Second Artist")))
        assertTrue(attachment.copy(artist = "").matches(song))
        assertFalse(attachment.matches(song.copy(title = "Next song")))
    }

    @Test fun weakSignalCardClearsOnRecoveryAndSupportsMissingCellMeasurements() {
        val reading = WeakSignalInfo(isWifi = false, bars = 0, dbm = null, linkSpeedMbps = null,
            internetStatus = "Internet unconfirmed")
        for (bars in 0..1) {
            val weak = reading.copy(bars = bars)
            val card = requireNotNull(weakSignalGlance(weak))
            assertEquals("Cellular", card.shortCriticalText)
            assertEquals("$bars of 4 bars", card.text)
            assertEquals(weak, card.weakSignalInfo)
        }
        assertNull(weakSignalGlance(reading.copy(bars = 2)))
        assertNull(weakSignalGlance(reading.copy(bars = -1)))
    }

    @Test fun tetheringCountDistinguishesUnavailableFromEmpty() {
        assertNull(HotspotUsage.countClients("Permission denied"))
        assertEquals(0, HotspotUsage.countClients("Client Information:\n  <empty>\nOther:"))
        assertEquals(2, HotspotUsage.countClients("Client Information:\n  {wlan=[client: /1, client: /2]}\nOther:\n  {client: /3}"))
    }

    @Test fun additionalEnabledCardsGetSeparateIslandSlots() {
        val alarm = glance("glance:alarm", "Clock", "Next alarm", "", "07:00", 100)
        val calendar = glance(IslandGlances.CALENDAR, "Calendar", "Meeting", "", "10:00", 0)
        val route = route("Turn left")
        fun visible(locked: Boolean) = builtInIslandSlots(false, false, route, emptyList(),
            eligibleActivities = listOf(route, calendar, alarm), deviceLocked = locked).ordered.map { it.content.activityKey }
        assertEquals(setOf(route.key, alarm.key, calendar.key), visible(false).toSet())
        assertEquals(listOf(route.key), visible(true))
    }
}
