package ca.saboor.larpdot.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import ca.saboor.larpdot.ui.components.RollingCounterText
import ca.saboor.larpdot.ui.components.RollingMarqueeText
import ca.saboor.larpdot.ui.components.RollingText
import org.junit.Rule
import org.junit.Test

class RollingTextTransitionTest {
    @get:Rule val compose = createComposeRule()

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
        count("2", 1)
        compose.runOnUiThread { changed = false }
        compose.mainClock.advanceTimeBy(1200)
        count("First track", 1)
        count("Second track", 0)
        count("Connecting", 1)
        count("Connected", 0)
        count("1", 2)
        count("2", 0)
    }
}
