package ca.saboor.larpdot.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.AnnouncementTimer
import ca.saboor.larpdot.ui.components.AnnouncementMarquee
import ca.saboor.larpdot.ui.components.LocalAnnouncementMarquee
import ca.saboor.larpdot.ui.components.MarqueeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class AnnouncementMarqueeTest {
    @get:Rule val compose = createComposeRule()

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
