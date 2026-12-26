package ca.saboor.larpdot.starlink

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DishResponseTest {
    private val connected = byteArrayOf(0xf0.toByte(), 0x3e, 1)

    private fun frame(data: ByteArray, flag: Int = 0) =
        ByteBuffer.allocate(5 + data.size).put(flag.toByte()).putInt(data.size).put(data).array()

    private fun response(status: ByteArray) = byteArrayOf(0xa2.toByte(), 0x7d, status.size.toByte()) + status

    @Test fun rejectsIncompleteFieldsAfterAValidState() {
        val brokenFields = listOf(
            byteArrayOf(8, 0x80.toByte()), // unterminated varint
            byteArrayOf(9, 1), // short fixed64
            byteArrayOf(18, 2, 8), // truncated device state
            byteArrayOf(18, 1, 8), // complete device state with a missing uptime value
            byteArrayOf(29, 1, 2, 3), // short fixed32
            byteArrayOf(0, 1), // illegal field zero
            byteArrayOf(8) + ByteArray(9) { -1 } + byteArrayOf(2), // varint exceeds 64 bits
            byteArrayOf(18, -128, -128, -128, -128, 16), // length wraps to zero in an Int
        )
        for (broken in brokenFields) {
            assertNull(broken.contentToString(), StarlinkClient.parseResponse(frame(response(connected + broken))))
        }
        assertNull(StarlinkClient.parseResponse(frame(response(connected) + byteArrayOf(8))))
    }

    @Test fun rejectsInvalidOrIncompleteFramesEvenAfterAStatus() {
        val payload = response(connected)
        assertNull(StarlinkClient.parseResponse(frame(payload, flag = 1)))
        assertNull(StarlinkClient.parseResponse(frame(payload) + byteArrayOf(-128, 0)))
        assertNull(StarlinkClient.parseResponse(frame(payload) + byteArrayOf(-128, 0, 0, 0, 2, 1)))
        val failed = frame("grpc-status: 13\r\n".encodeToByteArray(), flag = 0x80)
        assertNull(StarlinkClient.parseResponse(frame(payload) + failed))
    }

    @Test fun rejectsAmbiguousUnaryResponses() {
        val status = response(connected)
        val truncated = response(byteArrayOf(8))
        assertNull(StarlinkClient.parseResponse(frame(status + truncated)))
        assertNull(StarlinkClient.parseResponse(frame(status) + frame(byteArrayOf())))
        assertNull(StarlinkClient.parseResponse(frame(status) + frame(status)))
    }

    @Test fun acceptsUnknownFieldsAndSuccessfulTrailers() {
        val unknown = byteArrayOf(89) + ByteArray(8) + byteArrayOf(98, 1, 0, 104, 1)
        val trailers = frame("Grpc-Status: 0\r\ngrpc-message: \r\n".encodeToByteArray(), flag = 0x80)
        val status = StarlinkClient.parseResponse(frame(response(unknown + connected)) + trailers)
        assertEquals(StarlinkState.Connected, status?.state)
    }
}
