package ca.saboor.larpdot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.media.ArtworkColors
import ca.saboor.larpdot.media.MediaSessionAction
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.ProgressTimestampPlacement
import ca.saboor.larpdot.ui.overlay.*
import ca.saboor.larpdot.ui.theme.LarpDotTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class MusicProgressLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var sensor by mutableStateOf<IntRect?>(null)
    private var width by mutableStateOf(368.dp)
    private var shift by mutableStateOf(0.dp)
    private var placement by mutableStateOf(ProgressTimestampPlacement.BESIDE)
    private val indicator get() = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true,
    )
    private fun track() = indicator.fetchSemanticsNode().boundsInRoot
    private fun labels() = compose.onAllNodesWithText(":", useUnmergedTree = true)
        .fetchSemanticsNodes().map { it.boundsInRoot }
    private fun opening(): IntRect {
        val card = compose.onNodeWithTag("player").fetchSemanticsNode()
        val bar = indicator.fetchSemanticsNode()
        val x = (card.positionOnScreen.x + card.size.width / 2).roundToInt()
        val y = (bar.positionOnScreen.y + bar.size.height / 2).roundToInt()
        val r = with(compose.density) { 40.dp.roundToPx() }
        return IntRect(x - r, y - r, x + r, y + r)
    }

    private fun withPlayer(ambient: Boolean = false, test: () -> Unit) {
        val prefs = OverlayPreferences
        val actions = prefs.getExpandedAppActionsPosition(context)
        val audio = prefs.getExpandedAudioOutputPosition(context)
        val visualizer = prefs.getExpandedVisualizerPosition(context)
        try {
            prefs.setExpandedAppActionsPosition(context, OverlayPreferences.ExpandedAppActionsPosition.BESIDE_PROGRESS)
            prefs.setExpandedAudioOutputPosition(context, OverlayPreferences.ExpandedAudioOutputPosition.TOP_RIGHT)
            prefs.setExpandedVisualizerPosition(context, OverlayPreferences.ExpandedVisualizerPosition.BESIDE_APP_ACTIONS)
            val song = MediaTrackInfo(title = "Song", artist = "Artist", positionMs = 81_000, durationMs = 192_000,
                sessionActions = listOf("Star", "Shuffle", "Repeat").map {
                    MediaSessionAction(it, it, iconResourceId = android.R.drawable.btn_star, iconPackageName = "android")
                })
            compose.setContent {
                LarpDotTheme(darkTheme = true) {
                    CompositionLocalProvider(
                        LocalFingerprintSensor provides sensor,
                        LocalListMotion provides if (ambient) ListMotion(null, true, false) else null,
                    ) {
                        Box(Modifier.offset(y = shift).width(width).background(Color.Black).testTag("player")) {
                            ExpandedIslandContent(
                                mediaInfo = song, cutoutDiameterDp = 0.dp, cutoutCenterX = width / 2,
                                cutoutCenterY = 0.dp, cardWidth = width, isExpanded = true, onCollapse = {},
                                progressProvider = { .42f }, timestampPlacement = placement,
                                showProgressSquiggles = false, bpmPulseEnabled = false, waveformBandCount = 5,
                                elementVisibility = OverlayPreferences.ExpandedElementVisibility(
                                    skipPrevious = false, skipNext = false, bpm = false,
                                ),
                            )
                        }
                    }
                }
            }
            compose.waitForIdle()
            test()
        } finally {
            prefs.setExpandedAppActionsPosition(context, actions)
            prefs.setExpandedAudioOutputPosition(context, audio)
            prefs.setExpandedVisualizerPosition(context, visualizer)
        }
    }

    @Test fun playerFitsAroundSensorAndRestoresBothSidesWhenItMovesAway() = withPlayer {
        val normal = track()
        val player = compose.onNodeWithTag("player")
        val height = player.fetchSemanticsNode().size.height
        val cutout = opening()
        val left = cutout.left - (player.fetchSemanticsNode().positionOnScreen.x - player.fetchSemanticsNode().boundsInRoot.left)
        val right = left + cutout.width
        val clearance = with(compose.density) { 4.dp.roundToPx() }
        assertTrue(labels().size == 2 && labels().all { it.center.y in normal.top..normal.bottom })
        compose.runOnIdle { sensor = cutout }
        val short = track()
        assertEquals("Track $short, opening $cutout", left - clearance, short.right, 2f)
        assertTrue(short.width < normal.width)
        assertEquals(height, player.fetchSemanticsNode().size.height)
        assertTrue("Track $short, labels ${labels()}", labels().all { it.top >= short.center.y + 6 * compose.density.density && it.right < left })
        for (action in listOf("Star", "Shuffle", "Repeat")) {
            val bounds = compose.onNodeWithContentDescription(action).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$action $bounds, right edge $right", bounds.left >= right)
        }
        compose.runOnIdle { shift = 110.dp }
        assertEquals(normal.width, track().width, 1f)
        compose.runOnIdle { shift = 0.dp }
        assertEquals(short, track())
        compose.runOnIdle { sensor = null }
        assertEquals(normal, track())
    }

    @Test fun ambientTrackSpansTheOpeningWhenOnlyTheSpaceBetweenTheTimesOverlapsIt() = withPlayer(ambient = true) {
        val full = track()
        val center = opening()
        val d = compose.density.density
        // The opening starts 3 dp below the original track center. The bar can
        // stay full width by putting the two timestamps either side of the sensor.
        compose.runOnIdle { sensor = center.translate(IntOffset(0, (43 * d).roundToInt())) }
        val above = track()
        assertTrue("Original $full, above $above", above.width > full.width)
        assertTrue(above.center.y < full.center.y)
        val times = labels()
        assertEquals(2, times.size)
        assertTrue(times.first().right < above.center.x - 40 * d)
        assertTrue(times.last().left > above.center.x + 40 * d)
        compose.runOnIdle { sensor = center }
        assertTrue(track().width < full.width * .6f)
        compose.runOnIdle { sensor = null }
        assertEquals(full, track())
    }

    @Test fun crowdedButtonsWrapTheTimesEvenWithoutAnOpening() = withPlayer {
        val full = track()
        compose.runOnIdle { width = 268.dp }
        val short = track()
        assertEquals(2, labels().size)
        assertTrue("Track $short, labels ${labels()}", labels().all { it.top >= short.center.y + 6 * compose.density.density })
        compose.onNodeWithContentDescription("Repeat").assertIsDisplayed()
        compose.runOnIdle { width = 368.dp }
        assertEquals(full, track())
        compose.runOnIdle { placement = ProgressTimestampPlacement.BELOW }
        assertTrue(labels().all { it.top >= track().center.y + 6 * compose.density.density })
        compose.runOnIdle { placement = ProgressTimestampPlacement.HIDDEN }
        assertTrue(labels().isEmpty())
    }

    @Test fun liveActivityProgressAndPercentageShareTheLargerClearSide() {
        compose.setContent {
            CompositionLocalProvider(LocalFingerprintSensor provides sensor) {
                Box(Modifier.width(324.dp).testTag("player")) {
                    ExpandedExpressiveProgressSection(.42f, false, Color.White)
                }
            }
        }
        val full = track()
        val percent = compose.onNodeWithText("42%", useUnmergedTree = true)
        val cutout = opening()
        val dx = with(compose.density) { 40.dp.roundToPx() }
        val center = compose.onNodeWithTag("player").fetchSemanticsNode().boundsInRoot.center.x
        compose.runOnIdle { sensor = cutout.translate(IntOffset(dx, 0)) }
        val left = track()
        val leftLabel = percent.fetchSemanticsNode().boundsInRoot
        assertEquals(full.left, left.left, 1f)
        assertTrue(left.right < leftLabel.left && leftLabel.right < center)
        compose.runOnIdle { sensor = cutout.translate(IntOffset(-dx, 0)) }
        val right = track()
        assertTrue(right.left > center && right.right < percent.fetchSemanticsNode().boundsInRoot.left)
        assertEquals(left.width, right.width, 2f)
        compose.runOnIdle { sensor = null }
        assertEquals(full, track())
    }

    @Test fun shortTrackStillScrubsAcrossTheEntireSong() {
        var lastFraction = -1f
        compose.setContent {
            CompositionLocalProvider(LocalFingerprintSensor provides sensor) {
                Box(Modifier.width(324.dp).testTag("player")) {
                    MusicProgressRow(ProgressTimestampPlacement.HIDDEN, false, false, {}, {}, bar = {
                        ExpandedMusicProgressBar(
                            durationMs = 192_000, isPlaying = false, activeFractionProvider = { .42f },
                            colors = ArtworkColors(Color.White, Color.White), colorMode = OverlayPreferences.MusicColorMode.WHITE,
                            showSquiggles = false, onDragStart = {}, onDragChange = {}, onDragCancel = {},
                            onDragEnd = { lastFraction = it },
                        )
                    }, times = {})
                }
            }
        }
        val full = track()
        val cutout = opening()
        compose.runOnIdle { sensor = cutout }
        assertTrue(track().width < full.width * .5f)
        indicator.performTouchInput { swipe(centerLeft + Offset(1f, 0f), centerRight - Offset(1f, 0f), 300) }
        assertEquals(1f, lastFraction, .02f)
        indicator.performTouchInput { swipe(centerRight - Offset(1f, 0f), centerLeft + Offset(1f, 0f), 300) }
        assertEquals(0f, lastFraction, .02f)
    }
}
