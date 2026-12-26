package ca.saboor.larpdot.starlink

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DishReportTest {
    @Test fun outagesLeadAndMatchingAlertsAreNotRepeated() {
        val status = StarlinkStatus(
            outage = "Thermal shutdown",
            alerts = setOf(StarlinkAlert.SlowEthernet, StarlinkAlert.ThermalShutdown),
            currentlyObstructed = true,
            dropRate = .125f,
        )
        val report = status.campfireReport(Locale.US)
        assertEquals("Thermal shutdown", report.summary)
        assertEquals(listOf("Slow Ethernet link", "Obstructed", "12.5% packet loss"), report.detail.lines())
        assertEquals("Obstructed", StarlinkStatus(currentlyObstructed = true).campfireReport().summary)
        assertEquals("", StarlinkStatus(outage = "Obstructed", currentlyObstructed = true).campfireReport().detail)
    }

    @Test fun everyAlertIsNamedInStablePriorityOrder() {
        val status = StarlinkStatus(alerts = StarlinkAlert.entries.toSet())
        val report = status.campfireReport()
        assertEquals(report, status.copy(alerts = status.alerts.reversed().toSet()).campfireReport())
        assertEquals("Thermal shutdown", report.summary)
        assertEquals(listOf("Thermal throttling", "Dish motors stuck", "Unexpected location", "Mast tilted",
            "Slow Ethernet link"), report.detail.lines())
        assertEquals(StarlinkAlert.entries.size, report.detail.lines().size + 1)
    }

    @Test fun onlySignificantLossReplacesTheStateAndNumbersFollowTheLocale() {
        val connected = StarlinkStatus(state = StarlinkState.Connected, dropRate = .04f)
        assertEquals(DishReport("Connected", "4.0% packet loss"), connected.campfireReport(Locale.US))
        assertEquals(DishReport("5,0% packet loss", ""), connected.copy(dropRate = .05f).campfireReport(Locale.FRANCE))
        assertEquals("100.0% packet loss", connected.copy(dropRate = 1f).campfireReport(Locale.US).summary)
    }

    @Test fun badMeasurementsDoNotCreateAlertsOrHideValidReadings() {
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, -.01f, 1.01f)) {
            val status = StarlinkStatus(dropRate = bad, obstructionFraction = bad, pingMs = Float.NaN,
                downlinkBps = Float.POSITIVE_INFINITY, uplinkBps = 1_200_000f, uptimeS = 3660L)
            assertFalse(status.degraded)
            assertEquals(DishReport("Dish reachable", "Upload  1.2 Mbps\nUptime  1h 1m"), status.campfireReport(Locale.US))
        }
        assertEquals("", StarlinkStatus(pingMs = -1f, uptimeS = -1).campfireReport().detail)
    }

    @Test fun dishFrameKeepsOtherMetricsAlongsideTheAlert() {
        // Slow Ethernet, 12.5% ping loss, download 1 Mbps.
        val payload = byteArrayOf(0xa2.toByte(), 0x7d, 17,
            0xea.toByte(), 0x3e, 2, 0x30, 1,
            0xdd.toByte(), 0x3e, 0, 0, 0, 0x3e,
            0xfd.toByte(), 0x3e, 0, 0x24, 0x74, 0x49)
        val status = checkNotNull(StarlinkClient.parseResponse(byteArrayOf(0, 0, 0, 0, payload.size.toByte()) + payload))
        assertEquals(DishReport("Slow Ethernet link", "12.5% packet loss\nDownload  1.0 Mbps"), status.campfireReport(Locale.US))
    }
}
