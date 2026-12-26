package ca.saboor.larpdot.ui.overlay

import android.app.ActivityOptions
import android.view.View
import androidx.compose.ui.geometry.Rect
import kotlin.math.roundToInt

/** Bounds are relative to the Compose root. Android adds the window's screen offset. */
internal fun View.islandLaunchOptions(bounds: Rect?, reducedMotion: Boolean): ActivityOptions? {
    if (reducedMotion || !isAttachedToWindow || bounds == null || !bounds.isFinite || bounds.isEmpty) return null
    return ActivityOptions.makeScaleUpAnimation(
        this, bounds.left.roundToInt(), bounds.top.roundToInt(),
        bounds.width.roundToInt().coerceAtLeast(1), bounds.height.roundToInt().coerceAtLeast(1),
    )
}
