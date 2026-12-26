package ca.saboor.larpdot.ui.overlay

import androidx.compose.ui.unit.IntRect
import org.junit.Assert.*
import org.junit.Test

class MusicProgressLayoutTest {
    private val sensor = IntRect(150, 550, 250, 650)

    @Test fun rowsFollowTheCircularOpeningWithClearanceAndDirection() {
        val row = IntRect(20, 590, 360, 610)
        assertEquals(FingerprintSpace(126, 106), fingerprintSpace(sensor, row, 4))
        assertEquals(FingerprintSpace(106, 126), fingerprintSpace(sensor, row, 4, rtl = true))
        // The near edge of this row is 30 px from the center, leaving a 40 px half chord.
        assertEquals(FingerprintSpace(140, 120), fingerprintSpace(sensor, IntRect(20, 550, 360, 570), 0))
        assertNull(fingerprintSpace(sensor, IntRect(20, 500, 360, 546), 4))
        assertNull(fingerprintSpace(sensor, IntRect(254, 590, 360, 610), 4))
    }

    @Test fun actionsStayOnTheFarSideWhileTheTrackUsesAllTheNearSpace() {
        val widths = intArrayOf(72, 96, 20)
        val full = progressSlots(330, null, widths, 0)
        assertArrayEquals(intArrayOf(214, 96, 20), full.widths)
        val split = progressSlots(330, FingerprintSpace(121, 121), widths, 0)
        assertArrayEquals(intArrayOf(0, 214, 310), split.x)
        assertArrayEquals(intArrayOf(121, 96, 20), split.widths)
    }

    @Test fun offCenterReaderAndSkipButtonsUseTheLargestContinuousTrack() {
        val widths = intArrayOf(36, 72, 36, 30)
        val layout = progressSlots(340, FingerprintSpace(60, 200), widths, 1)
        assertArrayEquals(intArrayOf(0, 140, 274, 310), layout.x)
        assertArrayEquals(intArrayOf(36, 134, 36, 30), layout.widths)
        val center = progressSlots(340, FingerprintSpace(138, 122), intArrayOf(36, 64, 36, 90), 1)
        assertArrayEquals(intArrayOf(0, 36, 102, 250), center.x)
        assertArrayEquals(intArrayOf(36, 66, 36, 90), center.widths)
    }

    @Test fun controlsAndTrackNeverOverlapOrCrossTheOpening() {
        for (width in listOf(224, 270, 332, 390)) {
            for (x in 0..width step 3) {
                val start = (x - 44).coerceAtLeast(0)
                val end = (width - x - 44).coerceAtLeast(0)
                val slots = progressSlots(width, FingerprintSpace(start, end), intArrayOf(36, 76, 36, 90, 20), 1)
                var previous = 0
                for (index in slots.widths.indices) {
                    val left = slots.x[index]
                    val right = left + slots.widths[index]
                    assertTrue(left >= previous && right <= width)
                    assertTrue(right <= start || left >= width - end)
                    assertTrue(slots.widths[index] > 0)
                    previous = right
                }
            }
        }
    }
}
