package ca.saboor.larpdot.ui.overlay

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.AlbumArtStyle
import ca.saboor.larpdot.service.OverlayPreferences.ExpandedBackgroundStyle

internal fun supportsRenderBlur(sdk: Int = Build.VERSION.SDK_INT): Boolean =
    sdk >= Build.VERSION_CODES.S

internal fun supportsProgressiveBlur(sdk: Int = Build.VERSION.SDK_INT): Boolean =
    sdk >= Build.VERSION_CODES.TIRAMISU

internal fun supportedMinimizedArtworkStyle(style: AlbumArtStyle, sdk: Int = Build.VERSION.SDK_INT): AlbumArtStyle =
    if (style == AlbumArtStyle.BLENDED && !supportsProgressiveBlur(sdk)) AlbumArtStyle.NESTED else style

internal fun supportedExpandedArtworkStyle(
    style: ExpandedBackgroundStyle,
    sdk: Int = Build.VERSION.SDK_INT,
): ExpandedBackgroundStyle = when {
    style == ExpandedBackgroundStyle.BLENDED && !supportsProgressiveBlur(sdk) -> ExpandedBackgroundStyle.BASIC_FADED
    style == ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND && !supportsRenderBlur(sdk) -> ExpandedBackgroundStyle.FULL_BACKGROUND
    else -> style
}

@Composable
internal fun rememberMinimizedArtworkStyle(): AlbumArtStyle =
    supportedMinimizedArtworkStyle(OverlayPreferences.minimizedAlbumArtStyleFlow.collectAsState().value)
