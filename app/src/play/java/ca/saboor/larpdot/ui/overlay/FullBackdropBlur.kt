package ca.saboor.larpdot.ui.overlay

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal const val hasFullBackdropBlur = false

internal fun isFullBackdropBlurAvailable(): Boolean = false

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun FullBackdropBlur(
    radiusPx: Float,
    corners: BackdropBlurCorners,
    modifier: Modifier,
    onApplied: (Boolean) -> Unit,
    onUnavailable: () -> Unit,
) = Unit
