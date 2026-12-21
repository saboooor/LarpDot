package ca.saboor.larpdot.ui.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.pow

internal const val APPLE_Y_RUBBERBAND_STRETCH = 1.0f
internal const val APPLE_Y_RUBBERBAND_COMPRESS = 0.25f

/**
 * Asymmetric hyperbolic rubber-band curve matching Apple's Pan physics:
 * compressing in the negative direction (toward the top bezel/cutout) resists ~4x stiffer
 * than stretching outward.
 */
internal fun asymmetricRubberbandOffset(
    distance: Float,
    maxTravel: Float,
    compressNegative: Boolean = true,
): Float {
    if (distance == 0f || maxTravel <= 0f) return 0f
    val limit = if (compressNegative && distance < 0f) {
        maxTravel * APPLE_Y_RUBBERBAND_COMPRESS
    } else {
        maxTravel * APPLE_Y_RUBBERBAND_STRETCH
    }
    return limit * distance / (limit + abs(distance))
}

/**
 * Derivative factor of [asymmetricRubberbandOffset] so release velocity matches the visual
 * velocity of the resisted surface rather than raw finger speed.
 */
internal fun asymmetricRubberbandVelocityRatio(
    distance: Float,
    maxTravel: Float,
    compressNegative: Boolean = true,
): Float {
    if (maxTravel <= 0f) return 1f
    val limit = if (compressNegative && distance < 0f) {
        maxTravel * APPLE_Y_RUBBERBAND_COMPRESS
    } else {
        maxTravel * APPLE_Y_RUBBERBAND_STRETCH
    }
    val ratio = limit / (limit + abs(distance))
    return ratio * ratio
}

/**
 * Volume-preserving cross-axis squash/stretch for incompressible fluid feel.
 * When one axis stretches to S > 1, the perpendicular axis gently narrows by 1 / S^coupling.
 */
internal fun incompressibleCrossAxisScale(
    primaryScale: Float,
    coupling: Float = 0.34f,
): Float {
    val safe = primaryScale.coerceIn(0.65f, 1.45f)
    return safe.toDouble().pow(-coupling.toDouble()).toFloat().coerceIn(0.88f, 1.08f)
}

/** Maps vertical over-drag into a content blur fraction in [0f, 0.72f]. */
internal fun verticalPullBlurFraction(verticalPx: Float, maxVerticalPx: Float): Float {
    val intensity = if (maxVerticalPx > 0f) (abs(verticalPx) / maxVerticalPx).coerceIn(0f, 1f) else 0f
    if (intensity <= 0.12f) return 0f
    val ramp = ((intensity - 0.12f) / 0.88f).coerceIn(0f, 1f)
    return (ramp * ramp * 0.72f).coerceIn(0f, 0.72f)
}

/**
 * Normalizes a pointer position inside an island to [-1f, +1f] relative to its center
 * for Apple-style touch-weighted directional lean.
 */
internal fun computeTouchLeanNormalized(position: Offset, size: IntSize): Offset {
    if (size.width <= 0 || size.height <= 0) return Offset.Zero
    val nx = ((position.x / size.width.toFloat()) * 2f - 1f).coerceIn(-1f, 1f)
    val ny = ((position.y / size.height.toFloat()) * 2f - 1f).coerceIn(-1f, 1f)
    return Offset(nx, ny)
}

/** Biases a TransformOrigin pivot slightly toward the touch point (0.5f when centered). */
internal fun touchBiasPivot(normalized: Float, bias: Float = 0.16f): Float =
    (0.5f + normalized.coerceIn(-1f, 1f) * bias).coerceIn(0.25f, 0.75f)
