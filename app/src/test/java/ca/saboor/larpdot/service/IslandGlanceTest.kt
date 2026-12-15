package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.WeakSignalInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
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

    @Test fun verificationCodesRequireContextAndBoundedDigits() {
        assertEquals("005021", VerificationCards.extract("Your verification code is 005021"))
        assertEquals("0317", VerificationCards.extract("0317 is your OTP."))
        assertEquals("123456", VerificationCards.extract("Votre code de vérification : 123-456"))
        assertEquals("3D90H", VerificationCards.extract("Código de verificación: 3D90H"))
        assertEquals("234567", VerificationCards.extract("验证码：234 567"))
        assertEquals("098765", VerificationCards.extract("Verification code: G-098765"))
        assertEquals("7a1B9", VerificationCards.extract("@example.com #7a1B9"))
        assertNull(VerificationCards.extract("Order 123456 is your OTP"))
        assertNull(VerificationCards.extract("Verification code: 4321 USD"))
        assertNull(VerificationCards.extract("Order 123456 is ready"))
        assertNull(VerificationCards.extract("Verification code: 1234567890"))
    }

    @Test fun searchRanksStartsThenWordsThenSubstrings() {
        val labels = listOf("Dreamap", "Offline Map", "Maps", "Weather")
        val matches = labels.mapNotNull { label ->
            ca.saboor.larpdot.ui.overlay.campfireSearchRank(label, "map")?.let { it to label }
        }.sortedBy { it.first }.map { it.second }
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
        val hub = glance("glance:hub", "Notifications", "Notification hub", "", "2", 0)
        val route = route("Turn left")
        fun visible(locked: Boolean) = builtInIslandSlots(false, false, route, emptyList(),
            eligibleActivities = listOf(route, hub, alarm), deviceLocked = locked).ordered.map { it.content.activityKey }
        assertEquals(setOf(route.key, alarm.key, hub.key), visible(false).toSet())
        assertEquals(listOf(route.key), visible(true))
    }
}
