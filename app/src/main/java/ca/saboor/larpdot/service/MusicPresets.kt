package ca.saboor.larpdot.service

import android.content.Context
import ca.saboor.larpdot.service.OverlayPreferences as Prefs
import ca.saboor.larpdot.service.OverlayPreferences.ExpandedBackgroundStyle
import ca.saboor.larpdot.service.OverlayPreferences.MinimizedMusicSideContent
import ca.saboor.larpdot.service.OverlayPreferences.MusicColorMode
import ca.saboor.larpdot.service.OverlayPreferences.NestedAlbumArtShape

/** Only the visual settings owned by the Music editor. No playback, capture or network options. */
internal data class MusicLook(
    val left: MinimizedMusicSideContent = MinimizedMusicSideContent.ALBUM_ART,
    val right: MinimizedMusicSideContent = MinimizedMusicSideContent.VISUALIZER,
    val compactStyle: Prefs.AlbumArtStyle = Prefs.AlbumArtStyle.NESTED,
    val compactShape: NestedAlbumArtShape = NestedAlbumArtShape.ROUNDED_SQUARE,
    val compactRotation: Float = 0f,
    val compactRing: Boolean = true,
    val compactGlow: Boolean = true,
    val width: Float = 1f,
    val background: Prefs.MusicExpandedBackground = Prefs.MusicExpandedBackground(),
    val glow: Boolean = true,
    val glowSides: Prefs.ExpandedGlowSides = Prefs.ExpandedGlowSides(),
    val showArt: Boolean = true,
    val artShape: NestedAlbumArtShape = NestedAlbumArtShape.ROUNDED_SQUARE,
    val artRotation: Float = 0f,
    val artPosition: Prefs.ExpandedArtworkPosition = Prefs.ExpandedArtworkPosition.BESIDE,
    val artSize: Prefs.ExpandedArtworkSize = Prefs.ExpandedArtworkSize.SMALL,
    val artRing: Boolean = true,
    val textSize: Prefs.ExpandedTrackTextSize = Prefs.ExpandedTrackTextSize.LARGE,
    val titleColor: MusicColorMode = MusicColorMode.WHITE,
    val detailsColor: MusicColorMode = MusicColorMode.WHITE,
    val outputStyle: Prefs.AudioOutputStyle = Prefs.AudioOutputStyle.CHIP,
    val outputPosition: Prefs.ExpandedAudioOutputPosition = Prefs.ExpandedAudioOutputPosition.BESIDE_ARTIST,
    val outputBackground: Boolean = true,
    val actionsPosition: Prefs.ExpandedAppActionsPosition = Prefs.ExpandedAppActionsPosition.BESIDE_PROGRESS,
    val playPosition: Prefs.ExpandedPlayPausePosition = Prefs.ExpandedPlayPausePosition.AUTO,
    val skipPosition: Prefs.ExpandedSkipPosition = Prefs.ExpandedSkipPosition.AUTO,
    val buttons: Prefs.PlaybackControlsStyle = Prefs.PlaybackControlsStyle(),
    val playColor: MusicColorMode = MusicColorMode.WHITE,
    val wavyProgress: Boolean = true,
    val progressColor: MusicColorMode = MusicColorMode.SOLID,
    val timestamps: Prefs.ProgressTimestampPlacement = Prefs.ProgressTimestampPlacement.HIDDEN,
    val bars: Prefs.ExpandedVisualizerStyle = Prefs.ExpandedVisualizerStyle.ROUNDED,
    val barPosition: Prefs.ExpandedVisualizerPosition = Prefs.ExpandedVisualizerPosition.HEADER,
    val barColor: MusicColorMode = MusicColorMode.GRADIENT,
) {
    fun applyTo(context: Context) = Prefs.withBatchEdit(context) {
        Prefs.setMinimizedMusicLeftSide(context, left)
        Prefs.setMinimizedMusicRightSide(context, right)
        Prefs.setMinimizedAlbumArtStyle(context, compactStyle)
        Prefs.setMinimizedAlbumArtShape(context, compactShape)
        Prefs.setMinimizedAlbumArtRotation(context, compactRotation)
        Prefs.setShowMinimizedProgressOutlineEnabled(context, compactRing)
        Prefs.setShowMinimizedDominantColorGlowEnabled(context, compactGlow)
        Prefs.setExpandedPlayerWidthFraction(context, width)
        Prefs.setMusicExpandedBackground(context, background)
        Prefs.setShowExpandedDominantColorGlowEnabled(context, glow)
        Prefs.setExpandedGlowSides(context, glowSides)
        Prefs.setShowExpandedAlbumArtEnabled(context, showArt)
        Prefs.setExpandedAlbumArtShape(context, artShape)
        Prefs.setExpandedAlbumArtRotation(context, artRotation)
        Prefs.setExpandedArtworkPosition(context, artPosition)
        Prefs.setExpandedArtworkSize(context, artSize)
        Prefs.setShowExpandedProgressOutlineEnabled(context, artRing)
        Prefs.setExpandedTrackTextSize(context, textSize)
        Prefs.setTrackInfoStyle(context, Prefs.getTrackInfoStyle(context).copy(
            titleColorMode = titleColor, detailsColorMode = detailsColor,
        ))
        Prefs.setAudioOutputStyle(context, outputStyle)
        Prefs.setExpandedAudioOutputPosition(context, outputPosition)
        Prefs.setAudioOutputBackgroundEnabled(context, outputBackground)
        Prefs.setExpandedAppActionsPosition(context, actionsPosition)
        Prefs.setExpandedPlayPausePosition(context, playPosition)
        Prefs.setExpandedSkipPosition(context, skipPosition)
        Prefs.setPlaybackControlsStyle(context, buttons)
        Prefs.setPlayPauseColorMode(context, playColor)
        Prefs.setShowProgressSquigglesEnabled(context, wavyProgress)
        Prefs.setProgressBarColorMode(context, progressColor)
        Prefs.setProgressTimestampPlacement(context, timestamps)
        Prefs.setExpandedVisualizerStyle(context, bars)
        Prefs.setExpandedVisualizerPosition(context, barPosition)
        Prefs.setVisualizerColorMode(context, barColor)
    }

    companion object {
        // Read the same initialized values as the live preview, including any manual edits.
        fun current() = MusicLook(
            left = Prefs.minimizedMusicLeftSideFlow.value,
            right = Prefs.minimizedMusicRightSideFlow.value,
            compactStyle = Prefs.minimizedAlbumArtStyleFlow.value,
            compactShape = Prefs.minimizedAlbumArtShapeFlow.value,
            compactRotation = Prefs.minimizedAlbumArtRotationFlow.value,
            compactRing = Prefs.showMinimizedProgressOutlineFlow.value,
            compactGlow = Prefs.showMinimizedDominantColorGlowFlow.value,
            width = Prefs.expandedPlayerWidthFractionFlow.value,
            background = Prefs.musicExpandedBackgroundFlow.value,
            glow = Prefs.showExpandedDominantColorGlowFlow.value,
            glowSides = Prefs.expandedGlowSidesFlow.value,
            showArt = Prefs.showExpandedAlbumArtFlow.value,
            artShape = Prefs.expandedAlbumArtShapeFlow.value,
            artRotation = Prefs.expandedAlbumArtRotationFlow.value,
            artPosition = Prefs.expandedArtworkPositionFlow.value,
            artSize = Prefs.expandedArtworkSizeFlow.value,
            artRing = Prefs.showExpandedProgressOutlineFlow.value,
            textSize = Prefs.expandedTrackTextSizeFlow.value,
            titleColor = Prefs.trackInfoStyleFlow.value.titleColorMode,
            detailsColor = Prefs.trackInfoStyleFlow.value.detailsColorMode,
            outputStyle = Prefs.audioOutputStyleFlow.value,
            outputPosition = Prefs.expandedAudioOutputPositionFlow.value,
            outputBackground = Prefs.audioOutputBackgroundFlow.value,
            actionsPosition = Prefs.expandedAppActionsPositionFlow.value,
            playPosition = Prefs.expandedPlayPausePositionFlow.value,
            skipPosition = Prefs.expandedSkipPositionFlow.value,
            buttons = Prefs.playbackControlsStyleFlow.value,
            playColor = Prefs.playPauseColorModeFlow.value,
            wavyProgress = Prefs.showProgressSquigglesFlow.value,
            progressColor = Prefs.progressBarColorModeFlow.value,
            timestamps = Prefs.progressTimestampPlacementFlow.value,
            bars = Prefs.expandedVisualizerStyleFlow.value,
            barPosition = Prefs.expandedVisualizerPositionFlow.value,
            barColor = Prefs.visualizerColorModeFlow.value,
        )
    }
}

internal enum class MusicPreset(val label: String, private val look: MusicLook) {
    CLASSIC("Classic", MusicLook()),
    MONO("Mono", MusicLook(
        right = MinimizedMusicSideContent.TIME_LEFT,
        compactRing = false,
        compactGlow = false,
        width = 0.55f,
        background = Prefs.MusicExpandedBackground(
            ExpandedBackgroundStyle.NONE, Prefs.IslandBackgroundColorSetting(Prefs.IslandBackgroundColorMode.BLACK),
        ),
        glow = false,
        artRing = false,
        textSize = Prefs.ExpandedTrackTextSize.REGULAR,
        outputStyle = Prefs.AudioOutputStyle.BUTTON,
        outputPosition = Prefs.ExpandedAudioOutputPosition.BESIDE_APP_ACTIONS,
        outputBackground = false,
        playPosition = Prefs.ExpandedPlayPausePosition.HEADER,
        skipPosition = Prefs.ExpandedSkipPosition.BESIDE_PROGRESS,
        buttons = Prefs.PlaybackControlsStyle(playPauseBackground = false),
        wavyProgress = false,
        progressColor = MusicColorMode.WHITE,
        bars = Prefs.ExpandedVisualizerStyle.SLIM,
        barColor = MusicColorMode.WHITE,
    )),
    VINYL("Vinyl", MusicLook(
        right = MinimizedMusicSideContent.SONG_TITLE,
        compactShape = NestedAlbumArtShape.CIRCLE,
        width = 0.25f,
        background = Prefs.MusicExpandedBackground(ExpandedBackgroundStyle.BASIC_FADED),
        glow = false,
        artShape = NestedAlbumArtShape.CIRCLE,
        artPosition = Prefs.ExpandedArtworkPosition.ABOVE,
        artSize = Prefs.ExpandedArtworkSize.REGULAR,
        textSize = Prefs.ExpandedTrackTextSize.REGULAR,
        outputStyle = Prefs.AudioOutputStyle.BUTTON,
        outputPosition = Prefs.ExpandedAudioOutputPosition.TOP_RIGHT,
        playPosition = Prefs.ExpandedPlayPausePosition.PLAYBACK_ROW,
        skipPosition = Prefs.ExpandedSkipPosition.PLAYBACK_ROW,
        actionsPosition = Prefs.ExpandedAppActionsPosition.BELOW,
        buttons = Prefs.PlaybackControlsStyle(playPauseAccentColor = true, cornerRadiusDp = 32f),
        playColor = MusicColorMode.SOLID,
        wavyProgress = false,
        timestamps = Prefs.ProgressTimestampPlacement.BESIDE,
        bars = Prefs.ExpandedVisualizerStyle.SLIM,
        barColor = MusicColorMode.SOLID,
    )),
    COVER("Cover", MusicLook(
        compactStyle = Prefs.AlbumArtStyle.BASIC_FADED,
        compactRing = false,
        compactGlow = false,
        background = Prefs.MusicExpandedBackground(ExpandedBackgroundStyle.FULL_BACKGROUND),
        glow = false,
        showArt = false,
        artRing = false,
        outputBackground = false,
        playPosition = Prefs.ExpandedPlayPausePosition.PLAYBACK_ROW,
        skipPosition = Prefs.ExpandedSkipPosition.PLAYBACK_ROW,
        actionsPosition = Prefs.ExpandedAppActionsPosition.BESIDE,
        buttons = Prefs.PlaybackControlsStyle(skipBackground = true, cornerRadiusDp = 32f),
        wavyProgress = false,
        progressColor = MusicColorMode.WHITE,
        timestamps = Prefs.ProgressTimestampPlacement.BELOW,
        barColor = MusicColorMode.WHITE,
    )),
    PRISM("Prism", MusicLook(
        compactShape = NestedAlbumArtShape.COOKIE_9,
        background = Prefs.MusicExpandedBackground(ExpandedBackgroundStyle.PARTICLES),
        glowSides = Prefs.ExpandedGlowSides(left = true, right = true, bottom = true),
        artShape = NestedAlbumArtShape.COOKIE_9,
        artSize = Prefs.ExpandedArtworkSize.REGULAR,
        titleColor = MusicColorMode.GRADIENT,
        outputPosition = Prefs.ExpandedAudioOutputPosition.TOP_RIGHT,
        playPosition = Prefs.ExpandedPlayPausePosition.PLAYBACK_ROW,
        skipPosition = Prefs.ExpandedSkipPosition.PLAYBACK_ROW,
        buttons = Prefs.PlaybackControlsStyle(skipBackground = true, cornerRadiusDp = 26f, material3ButtonGroup = true),
        playColor = MusicColorMode.GRADIENT,
        progressColor = MusicColorMode.GRADIENT,
        barPosition = Prefs.ExpandedVisualizerPosition.BESIDE_ARTIST,
    )),
    STUDIO("Studio", MusicLook(
        left = MinimizedMusicSideContent.VISUALIZER,
        right = MinimizedMusicSideContent.TIME_ELAPSED,
        background = Prefs.MusicExpandedBackground(ExpandedBackgroundStyle.BLENDED),
        artSize = Prefs.ExpandedArtworkSize.REGULAR,
        artRing = false,
        detailsColor = MusicColorMode.SOLID,
        outputPosition = Prefs.ExpandedAudioOutputPosition.BESIDE_APP_ACTIONS,
        actionsPosition = Prefs.ExpandedAppActionsPosition.BELOW,
        playPosition = Prefs.ExpandedPlayPausePosition.PLAYBACK_ROW,
        skipPosition = Prefs.ExpandedSkipPosition.PLAYBACK_ROW,
        buttons = Prefs.PlaybackControlsStyle(playPauseAccentColor = true, skipBackground = true, cornerRadiusDp = 10f),
        playColor = MusicColorMode.SOLID,
        timestamps = Prefs.ProgressTimestampPlacement.BELOW,
        bars = Prefs.ExpandedVisualizerStyle.SLIM,
        barPosition = Prefs.ExpandedVisualizerPosition.BESIDE_PLAYBACK,
        barColor = MusicColorMode.SOLID,
    ));

    // Artwork hides the solid background. Keep its previous setting and never erase a custom RGB value.
    fun lookFor(current: MusicLook): MusicLook {
        val saved = current.background.solidColor
        val solidColor = if (look.background.artworkStyle == ExpandedBackgroundStyle.NONE) {
            saved.copy(mode = look.background.solidColor.mode)
        } else saved
        return look.copy(background = look.background.copy(solidColor = solidColor))
    }
}
