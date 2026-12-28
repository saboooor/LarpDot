package ca.saboor.larpdot.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import ca.saboor.larpdot.ui.components.RollingCounterText
import ca.saboor.larpdot.ui.components.RollingMarqueeText
import ca.saboor.larpdot.ui.components.RollingText
import ca.saboor.larpdot.ui.overlay.MediaTimeDisplay
import ca.saboor.larpdot.ui.overlay.rememberMediaTimestamp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class RollingTextTransitionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun timestampIgnoresSubsecondTicksButTracksSeeksAndFractionalDurations() {
        val position = mutableLongStateOf(0L)
        var display by mutableStateOf(MediaTimeDisplay.ELAPSED)
        val labels = mutableListOf<String>()
        compose.setContent {
            val timestamp = rememberMediaTimestamp(position, display, 65_550L)
            SideEffect { labels.add(timestamp) }
        }
        fun tick(time: Long) {
            compose.runOnIdle { position.longValue = time }
            compose.waitForIdle()
        }
        compose.waitForIdle()
        val initial = labels.size
        for (step in 1..9) tick(step * 100L)
        assertEquals(initial, labels.size)
        tick(1_000L)
        assertEquals("0:01", labels.last())
        tick(12_500L)
        compose.runOnIdle { display = MediaTimeDisplay.REMAINING }
        compose.waitForIdle()
        assertEquals("-0:53", labels.last())
        tick(12_551L)
        assertEquals("-0:52", labels.last())
        tick(500L)
        assertEquals("-1:05", labels.last())
        compose.runOnIdle { display = MediaTimeDisplay.TOTAL }
        compose.waitForIdle()
        val fixed = labels.size
        tick(64_000L)
        assertEquals(fixed, labels.size)
        assertEquals("1:05", labels.last())
    }

    @Test fun firstChangeRollsAndCanBeInterruptedByTheOriginalValue() {
        var changed by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                Column {
                    RollingText(if (changed) "Connected" else "Connecting")
                    RollingMarqueeText(if (changed) "Second track" else "First track")
                    RollingCounterText(if (changed) "0:12" else "0:11")
                }
            }
        }

        fun count(label: String, expected: Int) {
            compose.onAllNodesWithText(label, useUnmergedTree = true).assertCountEquals(expected)
        }
        compose.mainClock.advanceTimeByFrame()
        count("First track", 1)
        count("Connecting", 1)
        count("1", 2)
        compose.runOnUiThread { changed = true }
        compose.mainClock.advanceTimeBy(64)
        count("First track", 1)
        count("Second track", 1)
        count("Connecting", 1)
        count("Connected", 1)
        count("1", 2)
        compose.onAllNodesWithText("0:12").assertCountEquals(1)
        compose.onAllNodesWithText("0:11").assertCountEquals(0)
        compose.onAllNodesWithText("2").assertCountEquals(0)
        count("2", 1)
        compose.runOnUiThread { changed = false }
        compose.mainClock.advanceTimeBy(1200)
        count("First track", 1)
        count("Second track", 0)
        count("Connecting", 1)
        count("Connected", 0)
        count("1", 2)
        count("2", 0)
        compose.onAllNodesWithText("0:11").assertCountEquals(1)
        compose.onAllNodesWithText("0:12").assertCountEquals(0)
    }
}
