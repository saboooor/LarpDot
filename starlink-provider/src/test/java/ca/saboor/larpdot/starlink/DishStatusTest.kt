package ca.saboor.larpdot.starlink

import org.junit.Assert.*
import org.junit.Test

class DishStatusTest {
    @Test fun readsConnectedDishWithUptimeAndDownlink() {
        // Response.dish_get_status = 2004; device_state.uptime_s = 3600;
        // state = 1; downlink_throughput_bps = 1,000,000 (fixed32).
        val payload = byteArrayOf(0xa2.toByte(), 0x7d, 14, 0x12, 3, 8, 0x90.toByte(), 0x1c,
            0xf0.toByte(), 0x3e, 1, 0xfd.toByte(), 0x3e, 0, 0x24, 0x74, 0x49)
        val status = StarlinkClient.parseResponse(byteArrayOf(0, 0, 0, 0, payload.size.toByte()) + payload)!!
        assertEquals(StarlinkState.Connected, status.state)
        assertEquals(3600L, status.uptimeS)
        assertEquals(1_000_000f, status.downlinkBps)
    }
    @Test fun recognizesOutagesOnFirmwareWithoutTheLegacyStateField() {
        val response = byteArrayOf(0, 0, 0, 0, 8, 0xa2.toByte(), 0x7d, 5, 0xb2.toByte(), 0x3f, 2, 8, 6)
        assertEquals("Obstructed", StarlinkClient.parseResponse(response)?.outage)
    }
    @Test fun rejectsIncompleteOrOversizedFrames() {
        assertNull(StarlinkClient.parseResponse(byteArrayOf(0, 0, 0, 0, 5, 1)))
        assertNull(StarlinkClient.parseResponse(byteArrayOf(0, 0x7f, -1, -1, -1)))
    }
}
