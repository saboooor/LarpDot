package ca.saboor.larpdot.ui.overlay

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], manifest = Config.NONE, application = Application::class)
class NotificationChronometerTest {
    // Read the actual compact and expanded composables at the same synthetic elapsed time.
    // No notification listener, window or live clock app is involved.
    private fun readouts(offsetMs: Long, countsDown: Boolean = true, still: Boolean = false): Pair<String, String?> {
        val recomposer = Recomposer(Dispatchers.Main)
        val applier = object : AbstractApplier<Unit>(Unit) {
            override fun insertBottomUp(index: Int, instance: Unit) = Unit
            override fun insertTopDown(index: Int, instance: Unit) = Unit
            override fun move(from: Int, to: Int, count: Int) = Unit
            override fun remove(index: Int, count: Int) = Unit
            override fun onClear() = Unit
        }
        val composition = Composition(applier, recomposer)
        val activity = NotificationActivityInfo(
            key = "clock:1", packageName = "local.clock", appName = "Clock",
            title = "Tea", text = null, kind = NotificationActivityKind.TIMER,
            progress = null, progressMax = null, progressIndeterminate = false,
            chronometerBaseElapsedRealtime = SystemClock.elapsedRealtime() + offsetMs,
            chronometerCountsDown = countsDown,
            postedAtMillis = 1L, contentIntent = null, actions = emptyList(),
        )
        var compact = ""
        var expanded: String? = null
        try {
            composition.setContent {
                CompositionLocalProvider(LocalIslandStill provides still) {
                    compact = rememberCompactActivityStatus(activity)
                    expanded = rememberLiveChronometerText(activity.chronometerBaseElapsedRealtime, countsDown)
                }
            }
            return compact to expanded
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
    }

    @Test fun expiredCountdownNeverStartsCountingUpAfterCollapse() {
        assertEquals("00:00" to "00:00", readouts(0))
        assertEquals("00:00" to "00:00", readouts(-15_000))
        assertEquals("00:00" to "00:00", readouts(-3_726_000))
    }

    @Test fun remainingTimeDoesNotReachZeroDuringItsLastSecond() {
        assertEquals("00:01" to "00:01", readouts(1))
        assertEquals("00:01" to "00:01", readouts(999))
        assertEquals("00:01" to "00:01", readouts(1_000))
        assertEquals("01:01" to "01:01", readouts(60_001))
        assertEquals("1:00:00" to "1:00:00", readouts(3_599_999))
    }

    @Test fun elapsedTimeIgnoresFutureStartsAndOnlyCountsWholeSeconds() {
        assertEquals("00:00" to "00:00", readouts(8_000, countsDown = false))
        assertEquals("00:00" to "00:00", readouts(-999, countsDown = false))
        assertEquals("01:02" to "01:02", readouts(-62_999, countsDown = false))
    }

    @Test fun stillModeNeverAddsMinutesAfterExpiry() {
        assertEquals("2m", readouts(96_000, still = true).first)
        assertEquals("<1m", readouts(13_000, still = true).first)
        assertEquals("0m", readouts(-96_000, still = true).first)
        assertEquals("1m", readouts(-96_000, countsDown = false, still = true).first)
    }

    @Test fun ticksMeetTheNextDisplayBoundaryInsteadOfDriftingFromTheOpeningTime() {
        fun next(ms: Long, down: Boolean = true, still: Boolean = false) =
            nextChronometerTickMs(1_000L + ms, 1_000L, down, still)

        assertEquals(240L, next(1_240L))
        assertEquals(1_000L, next(1_000L))
        assertEquals(1L, next(1L))
        assertNull(next(0L))
        assertNull(next(-1L, still = true))
        assertEquals(760L, next(-1_240L, down = false))
        assertEquals(25_000L, next(85_000L, still = true))
        assertEquals(35_000L, next(-85_000L, down = false, still = true))
        assertEquals(1L, next(60_000L, still = true))
    }

    @Test fun largeNotificationTimestampsDoNotWrapToNegativeHours() {
        assertEquals("596523:14:08", formatChronometerDuration(2_147_483_648_000L))
    }
}
