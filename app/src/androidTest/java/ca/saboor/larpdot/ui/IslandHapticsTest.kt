package ca.saboor.larpdot.ui

import android.os.Vibrator
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.HapticMode
import ca.saboor.larpdot.ui.overlay.IslandDragActions
import ca.saboor.larpdot.ui.overlay.IslandModel
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.islandDragGestures
import ca.saboor.larpdot.ui.overlay.islandTapGestures
import ca.saboor.larpdot.ui.overlay.rememberIslandPull
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class IslandHapticsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun playfulPressReplacesTheTrailingTickWithoutChangingTapOrHoldActions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.getSystemService(Vibrator::class.java)?.hasVibrator() == true)
        val original = OverlayPreferences.getHapticMode(context)
        val events = mutableListOf<String>()
        val feedback = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                assertEquals(HapticFeedbackType.TextHandleMove, hapticFeedbackType)
                events.add("tick")
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                Box(Modifier.size(120.dp, 60.dp).testTag("island").islandTapGestures(
                    identity = "island", enabled = true, tapToExpand = false, holdDurationMs = 300,
                    model = IslandModel(IslandType.MEDIA, onActivate = { events.add("tap") }),
                    onExpand = { events.add("hold") },
                ))
            }
        }
        try {
            for (mode in listOf(HapticMode.PLAYFUL, HapticMode.ON, HapticMode.OFF)) {
                compose.runOnIdle {
                    OverlayPreferences.setHapticMode(context, mode)
                    events.clear()
                }
                val island = compose.onNodeWithTag("island")
                island.performTouchInput { down(center); advanceEventTime(60); up() }
                island.performTouchInput { down(center); advanceEventTime(350); up() }
                island.performTouchInput { down(center); cancel() }
                compose.runOnIdle {
                    val expected = if (mode == HapticMode.ON) listOf("tick", "tap", "tick", "hold")
                        else listOf("tap", "hold")
                    assertEquals(expected, events)
                }
            }
        } finally {
            compose.runOnIdle { OverlayPreferences.setHapticMode(context, original) }
        }
    }

    @Test fun onlyPlayfulTicksOncePerSwipeAndAllModesKeepTheAction() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = OverlayPreferences.getHapticMode(context)
        var swipes = 0
        val ticks = mutableListOf<HapticFeedbackType>()
        val feedback = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks.add(hapticFeedbackType)
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                Box(Modifier.size(260.dp, 64.dp).testTag("island").islandDragGestures(
                    identity = "island", enabled = true, stretch = remember { Animatable(0f) },
                    maxStretchPx = 16f, verticalPull = rememberIslandPull("island"),
                    density = LocalDensity.current.density, actions = IslandDragActions(onSwipe = { _, _ -> swipes++ }),
                ))
            }
        }
        try {
            listOf(HapticMode.OFF, HapticMode.ON, HapticMode.PLAYFUL, HapticMode.PLAYFUL).forEachIndexed { i, mode ->
                compose.runOnIdle {
                    OverlayPreferences.setHapticMode(context, mode)
                    ticks.clear()
                }
                compose.onNodeWithTag("island").performTouchInput { swipeLeft() }
                compose.runOnIdle {
                    assertEquals(i + 1, swipes)
                    val expected = if (mode == HapticMode.PLAYFUL) listOf(HapticFeedbackType.TextHandleMove) else emptyList()
                    assertEquals(expected, ticks)
                }
            }
        } finally {
            compose.runOnIdle { OverlayPreferences.setHapticMode(context, original) }
        }
    }
}
