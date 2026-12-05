package ca.saboor.larpdot.ui.overlay

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import ca.saboor.larpdot.media.ArtworkColors
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.OverlayPreferences.MusicColorMode
import ca.saboor.larpdot.visualizer.musicGradientBrush

@Composable
internal fun musicArtworkColors(media: MediaTrackInfo): ArtworkColors =
    if (media.albumArt != null) media.artworkColors else ArtworkColors(
        MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary,
    )

internal fun ArtworkColors.forMusicElement(mode: MusicColorMode): ArtworkColors = when (mode) {
    MusicColorMode.GRADIENT -> this
    MusicColorMode.SOLID -> ArtworkColors(primary, primary)
    MusicColorMode.WHITE -> ArtworkColors(Color.White, Color.White)
}

internal fun Modifier.musicGradientMask(colors: ArtworkColors?): Modifier =
    if (colors == null) this else graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val brush = size.musicGradientBrush(colors.primary, colors.secondary)
            onDrawWithContent {
                drawContent()
                drawRect(brush, blendMode = BlendMode.SrcIn)
            }
        }

internal fun Modifier.musicGradientBackground(colors: ArtworkColors?): Modifier =
    if (colors == null) this else drawWithCache {
        val brush = size.musicGradientBrush(colors.primary, colors.secondary)
        onDrawBehind { drawRect(brush) }
    }
