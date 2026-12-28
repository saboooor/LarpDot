package ca.saboor.larpdot.ui

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.service.MusicLook
import ca.saboor.larpdot.service.MusicPreset
import ca.saboor.larpdot.service.OverlayPreferences as Prefs
import ca.saboor.larpdot.ui.screens.MusicScreen
import ca.saboor.larpdot.ui.theme.LarpDotTheme
import ca.saboor.larpdot.visualizer.BpmDetector
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class MusicPresetTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val original = MusicLook.current()

    @After fun restore() = original.applyTo(context)

    private fun openMusic(sideCamera: Boolean = false) {
        val metrics = context.resources.displayMetrics
        val center = metrics.widthPixels / 2f
        val radius = 8f * metrics.density
        val camera = if (sideCamera) {
            CutoutInfo(radius, center, radius, true, edge = CutoutEdge.LEFT)
        } else {
            CutoutInfo(center, 18f * metrics.density, radius, true)
        }
        val configuration = Configuration(context.resources.configuration).apply {
            if (sideCamera) orientation = Configuration.ORIENTATION_LANDSCAPE
        }
        compose.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                LarpDotTheme { MusicScreen(camera) }
            }
        }
    }

    private fun choose(preset: MusicPreset, startingLook: MusicLook = original) {
        compose.onNodeWithText(preset.label).performScrollTo().performClick()
        compose.onNodeWithText(preset.label).assertIsOn()
        compose.runOnIdle { assertEquals(preset.lookFor(startingLook), MusicLook.current()) }
    }

    @Test fun trySeveralLooksThenUndoReturnsToTheCustomStartingPoint() {
        val custom = original.copy(
            compactRotation = 24f, artRotation = 63f, width = 0.73f,
            background = Prefs.MusicExpandedBackground(
                Prefs.ExpandedBackgroundStyle.NONE,
                Prefs.IslandBackgroundColorSetting(Prefs.IslandBackgroundColorMode.CUSTOM, 0x113355),
            ),
        )
        custom.applyTo(context)
        openMusic()
        compose.onNodeWithText("Undo").assertDoesNotExist()
        MusicPreset.entries.forEach { preset ->
            choose(preset, custom)
            val color = Prefs.getMusicExpandedBackground(context).solidColor
            assertEquals(0x113355, color.rgb)
            if (preset != MusicPreset.MONO) assertEquals(custom.background.solidColor.mode, color.mode)
        }
        choose(MusicPreset.STUDIO, custom)
        compose.onNodeWithText("Undo").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(custom, MusicLook.current()) }
        compose.onNodeWithText("Undo").assertDoesNotExist()
        MusicPreset.entries.forEach { compose.onNodeWithText(it.label).assertIsOff() }
    }

    @Test fun rapidTapsKeepOneUndoPointAndAStaleUndoCannotEraseAnEdit() {
        val start = original.copy(width = 0.71f)
        start.applyTo(context)
        openMusic()
        fun click(label: String) = compose.onNodeWithText(label)
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        val mono = click("Mono")
        val vinyl = click("Vinyl")
        compose.runOnIdle {
            mono()
            vinyl()
        }
        compose.onNodeWithText("Vinyl").assertIsOn()
        compose.onNodeWithText("Undo").performClick()
        compose.runOnIdle { assertEquals(start, MusicLook.current()) }

        choose(MusicPreset.STUDIO)
        val undo = click("Undo")
        compose.runOnIdle {
            Prefs.setExpandedPlayerWidthFraction(context, 0.62f)
            undo()
            assertEquals(0.62f, MusicLook.current().width)
        }
        compose.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test fun manualEditClearsTheMatchAndBecomesTheNextUndoPoint() {
        MusicPreset.CLASSIC.lookFor(original).applyTo(context)
        openMusic()
        compose.onNodeWithText("Classic").assertIsOn()
        choose(MusicPreset.COVER)
        compose.onNodeWithText("Album Art").performScrollTo().performClick()
        compose.onNodeWithText("Show Album Art").assertIsOff().performClick()
        compose.onNodeWithContentDescription("Close Expanded Album Art settings").performClick()
        compose.onNodeWithText("Cover").assertIsOff()
        compose.onNodeWithText("Undo").assertDoesNotExist()
        choose(MusicPreset.PRISM)
        compose.onNodeWithText("Undo").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(MusicPreset.COVER.lookFor(original).copy(showArt = true), MusicLook.current()) }
    }

    @Test fun changingLooksLeavesVisibilityAudioAndBehaviourAlone() {
        val enabled = Prefs.isShowMusicIslandEnabled(context)
        val visibility = Prefs.getExpandedElementVisibility(context)
        val track = Prefs.getTrackInfoStyle(context)
        val fallback = Prefs.isVisualizerPreviewFallbackEnabled(context)
        val seek = Prefs.getMusicQuickSeekSeconds(context)
        val bands = Prefs.getWaveformBandCount(context)
        try {
            val hidden = visibility.copy(mainControls = false, upNext = false, syncedLyrics = true)
            Prefs.setShowMusicIslandEnabled(context, false)
            Prefs.setExpandedElementVisibility(context, hidden)
            Prefs.setTrackInfoStyle(context, track.copy(showArtist = false, showAlbum = true))
            Prefs.setVisualizerPreviewFallbackEnabled(context, false)
            Prefs.setMusicQuickSeekSeconds(context, 30)
            Prefs.setWaveformBandCount(context, 0)
            for (preset in MusicPreset.entries) {
                preset.lookFor(original).applyTo(context)
                assertFalse(Prefs.isShowMusicIslandEnabled(context))
                assertEquals(hidden, Prefs.getExpandedElementVisibility(context))
                assertEquals(false, Prefs.getTrackInfoStyle(context).showArtist)
                assertEquals(true, Prefs.getTrackInfoStyle(context).showAlbum)
                assertEquals(false, Prefs.isVisualizerPreviewFallbackEnabled(context))
                assertEquals(30, Prefs.getMusicQuickSeekSeconds(context))
                assertEquals(0, Prefs.getWaveformBandCount(context))
            }
        } finally {
            Prefs.setShowMusicIslandEnabled(context, enabled)
            Prefs.setExpandedElementVisibility(context, visibility)
            Prefs.setTrackInfoStyle(context, track)
            Prefs.setVisualizerPreviewFallbackEnabled(context, fallback)
            Prefs.setMusicQuickSeekSeconds(context, seek)
            Prefs.setWaveformBandCount(context, bands)
        }
    }

    @Test fun rotatedCameraKeepsTheMinimizedPresetVisible() {
        org.junit.Assume.assumeFalse(MediaPlaybackState.currentTrack.value.hasMedia)
        MusicPreset.MONO.lookFor(original).applyTo(context)
        openMusic(sideCamera = true)
        // Mono only shows the remaining time in the minimized player.
        compose.onNodeWithText("-2:08").assertIsDisplayed()
    }

    @Test fun exampleShowsTrackAndTimeWithoutLookingUpItsTempo() {
        org.junit.Assume.assumeFalse(MediaPlaybackState.currentTrack.value.hasMedia)
        val visibility = Prefs.getExpandedElementVisibility(context)
        val track = Prefs.getTrackInfoStyle(context)
        try {
            // Presets deliberately preserve these switches, even on devices with track info hidden.
            Prefs.setExpandedElementVisibility(context, visibility.copy(trackInfo = true, progress = true))
            Prefs.setTrackInfoStyle(context, track.copy(showTitle = true, showArtist = true, showAlbum = false))
            MusicPreset.STUDIO.lookFor(original).applyTo(context)
            openMusic()
            compose.onNodeWithText("Afterglow").assertIsDisplayed()
            compose.onNodeWithText("LarpDot preview").assertIsDisplayed()
            compose.onNodeWithText("-2:08").assertIsDisplayed()
            compose.runOnIdle {
                assertFalse(BpmDetector.isDetecting.value)
                assertNull(BpmDetector.detectedTrack.value)
            }
        } finally {
            Prefs.setExpandedElementVisibility(context, visibility)
            Prefs.setTrackInfoStyle(context, track)
        }
    }
}
