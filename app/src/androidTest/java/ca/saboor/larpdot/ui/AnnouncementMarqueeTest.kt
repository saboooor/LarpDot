package ca.saboor.larpdot.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onChildAt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.service.AnnouncementTimer
import ca.saboor.larpdot.ui.components.AnnouncementMarquee
import ca.saboor.larpdot.ui.components.LocalAnnouncementMarquee
import ca.saboor.larpdot.ui.components.LocalIslandTextWidthAnimating
import ca.saboor.larpdot.ui.components.MarqueeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class AnnouncementMarqueeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun resizingAnOverflowingLabelKeepsMovingAndNewContentStartsAtTheBeginning() {
        var text by mutableStateOf("A long label that should keep scrolling through clock updates")
        var width by mutableStateOf(72.dp)
        var moving by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalIslandTextWidthAnimating provides moving) {
                MarqueeText(text, Modifier.width(width), minFontSize = 10.sp, initialDelayMillis = 300, velocity = 40.dp)
            }
        }
        fun scrollX() = compose.onNodeWithText(text, useUnmergedTree = true).onChildAt(0)
            .fetchSemanticsNode().layoutInfo.coordinates.positionInRoot().x
        compose.mainClock.advanceTimeBy(900)
        var last = scrollX()
        assertTrue(last < 0f)
        for (step in 0..7) {
            compose.runOnIdle {
                moving = step % 2 == 0
                width = (72 + step % 3).dp
            }
            compose.mainClock.advanceTimeBy(112)
            val next = scrollX()
            assertTrue("Step $step should advance from $last, got $next", next < last)
            last = next
        }
        compose.runOnIdle { text = "New long label that still needs a marquee in this space" }
        compose.mainClock.advanceTimeBy(96)
        assertEquals(0f, scrollX(), 1f)
    }

    @Test fun scrollingKeepsOneStableAccessibilityTargetAsTheNextCopyEnters() {
        val label = "Pick up in ten minutes"
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MarqueeText(label, Modifier.width(72.dp), initialDelayMillis = 200, velocity = 160.dp)
        }
        compose.mainClock.advanceTimeBy(64)
        val target = compose.onNodeWithText(label)
        val initial = target.fetchSemanticsNode().boundsInRoot
        assertTrue(initial.width > 0)
        var passedEnd = false
        repeat(24) {
            compose.mainClock.advanceTimeBy(96)
            val glyphs = compose.onNodeWithText(label, useUnmergedTree = true).onChildAt(0)
                .fetchSemanticsNode().layoutInfo.coordinates
            if (glyphs.positionInRoot().x + glyphs.size.width <= initial.left) passedEnd = true
            assertEquals(initial, target.fetchSemanticsNode().boundsInRoot)
        }
        assertTrue("The second copy should take over during the test", passedEnd)
    }

    @Test fun longestVisibleLineFinishesAndShortReplacementUsesNormalTimeout() {
        val timer = AnnouncementTimer()
        val expired = AtomicBoolean()
        val short = "OK"
        val long = "This announcement is much longer than the island"
        val medium = "Another scrolling line"
        var showLongLines by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val reading by timer.reading.collectAsState()
            CompositionLocalProvider(LocalAnnouncementMarquee provides reading?.let { AnnouncementMarquee(it, setOf(short, medium, long)) }) {
                Column(Modifier.width(70.dp)) {
                    MarqueeText(short)
                    if (showLongLines) {
                        MarqueeText(medium, initialDelayMillis = 50, velocity = 2000.dp)
                        MarqueeText(long, initialDelayMillis = 50, velocity = 200.dp)
                    }
                }
            }
        }
        fun start() = compose.runOnUiThread {
            timer.start(CoroutineScope(Dispatchers.Main), 500L) { expired.set(true) }
        }
        start()
        compose.mainClock.advanceTimeBy(400)
        // Let the wall-clock timeout elapse while the long line's animation clock is held.
        android.os.SystemClock.sleep(650)
        assertFalse(expired.get())
        compose.mainClock.advanceTimeBy(4000)
        compose.waitUntil(2000) { expired.get() }
        expired.set(false)
        compose.runOnUiThread {
            showLongLines = false
            timer.start(CoroutineScope(Dispatchers.Main), 300L) { expired.set(true) }
        }
        compose.mainClock.advanceTimeBy(64)
        compose.waitUntil(2000) { expired.get() }
    }
}
