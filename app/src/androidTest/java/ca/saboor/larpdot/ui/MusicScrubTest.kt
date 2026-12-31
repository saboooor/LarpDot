package ca.saboor.larpdot.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.saboor.larpdot.media.ArtworkColors
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.ExpandedMusicProgressBar
import ca.saboor.larpdot.ui.overlay.MusicScrubCallbacks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MusicScrubTest {
    @get:Rule val compose = createComposeRule()
    private var duration by mutableStateOf(120_000L)
    private var track by mutableStateOf("First")
    private val commits = mutableListOf<Pair<String, Float>>()
    private val cancels = mutableListOf<String>()
    private val bar get() = compose.onNodeWithTag("progress")

    private fun show(direction: LayoutDirection = LayoutDirection.Ltr) {
        compose.setContent {
            val playing = track
            val scrub = remember(playing, duration) {
                MusicScrubCallbacks(
                    onDrag = {},
                    onCancel = { cancels += playing },
                    onSeek = { commits += playing to it },
                )
            }
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                ExpandedMusicProgressBar(
                    isPlaying = false, activeFractionProvider = { 0.5f },
                    colors = ArtworkColors(Color.White, Color.White), colorMode = OverlayPreferences.MusicColorMode.WHITE,
                    showSquiggles = false, scrub = scrub,
                    modifier = Modifier.width(320.dp).testTag("progress"),
                )
            }
        }
        compose.waitForIdle()
    }

    @Test fun tapUsesTheSameSeekHandlerAsDrag() {
        show()
        bar.performTouchInput { click(percentOffset(.25f, .5f)) }
        assertEquals(1, commits.size)
        assertEquals(.25f, commits.single().second, .02f)
    }

    @Test fun rightToLeftScrubbingFollowsTheVisibleIndicator() {
        show(LayoutDirection.Rtl)
        bar.performTouchInput { swipe(centerRight - Offset(1f, 0f), percentOffset(.25f, .5f), 300) }
        assertEquals(.75f, commits.single().second, .02f)
        bar.performTouchInput { click(percentOffset(.8f, .5f)) }
        assertEquals(.2f, commits.last().second, .02f)
    }

    @Test fun aCancelledDragNeverCommitsAndTheNextTapStillWorks() {
        show()
        bar.performTouchInput {
            down(centerLeft + Offset(1f, 0f))
            moveTo(center)
            cancel()
        }
        assertTrue(commits.isEmpty())
        assertEquals(listOf("First"), cancels)
        bar.performTouchInput { click(center) }
        assertEquals(.5f, commits.single().second, .02f)
    }

    @Test fun trackChangeCancelsActiveScrubEvenWhenDurationIsUnchanged() {
        show()
        bar.performTouchInput {
            down(centerLeft + Offset(1f, 0f))
            moveTo(center)
        }
        compose.runOnIdle { track = "Second" }
        bar.performTouchInput { up() }
        assertTrue(commits.isEmpty())
        assertEquals(listOf("First"), cancels)
        bar.performTouchInput { swipe(centerLeft + Offset(1f, 0f), center, 300) }
        assertEquals("Second", commits.single().first)
    }

    @Test fun durationChangeReleasesAnInFlightScrub() {
        show()
        bar.performTouchInput {
            down(centerLeft + Offset(1f, 0f))
            moveTo(center)
        }
        compose.runOnIdle { duration = 90_000L }
        bar.performTouchInput { up() }
        assertTrue(commits.isEmpty())
        assertEquals(listOf("First"), cancels)
    }
}
