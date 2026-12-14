package ca.saboor.larpdot.ui.overlay

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.ui.theme.CompactIslandBackgroundColor
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import org.intellij.lang.annotations.Language
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/**
 * Liquid physics & AGSL shader effects modeled after Apple's Dynamic Island (MenuBarCore):
 * - Smoothstep alpha-threshold metaball mitosis & recombination (AlphaThresholdStart=0.5, End=0.7)
 * - Asymmetric rubberbanding (YRubberbandingStretch=1.0 vs YRubberbandingCompress=0.25)
 * - Volume-preserving incompressible squash/stretch and drag-linked content blur
 * - Touch-weighted directional press lean
 */

internal const val APPLE_ALPHA_THRESHOLD_START = 0.50f
internal const val APPLE_ALPHA_THRESHOLD_END = 0.70f
internal const val APPLE_Y_RUBBERBAND_STRETCH = 1.0f
internal const val APPLE_Y_RUBBERBAND_COMPRESS = 0.25f

/**
 * Smoothstep alpha-threshold shader matching Apple's kCAFilterAlphaSmoothThreshold.
 * Paired with a Gaussian blur on the silhouette layer, this produces anti-aliased concave
 * liquid bridges when secondary bubbles split from or recombine into the primary island.
 */
@Language("AGSL")
internal const val METABALL_ALPHA_SMOOTH_THRESHOLD_SHADER = """
    uniform shader content;
    uniform float uThresholdStart;
    uniform float uThresholdEnd;

    half4 main(float2 coord) {
        half4 sample = content.eval(coord);
        float a = smoothstep(uThresholdStart, uThresholdEnd, float(sample.a));
        return half4(0.0, 0.0, 0.0, half(a));
    }
"""

/**
 * Returns peak mitosis activity in [0f, 1f] across a set of secondary bubble reveal states.
 * Zero when all bubbles are settled (0f or 1f); peaks at 1f mid-split/recombination.
 */
internal fun computeMitosisActivity(reveals: List<Float>): Float {
    var peak = 0f
    for (r in reveals) {
        val clamped = r.coerceIn(0f, 1f)
        if (clamped > 0.01f && clamped < 0.99f) {
            val activity = sin(clamped * PI).toFloat().coerceIn(0f, 1f)
            if (activity > peak) peak = activity
        }
    }
    return peak
}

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

/**
 * Describes a single pill/bubble silhouette inside the compact island row/column for
 * smoothstep metaball mitosis rendering. Coordinates are in the compact container's local space.
 */
internal data class MitosisPillSpec(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val cornerRadius: Float,
    val alpha: Float = 1f,
)

private class MitosisRenderEffectCache {
    var blurStep: Int = -1
    var effect: ComposeRenderEffect? = null
}

/**
 * Renders the unified solid-black liquid metaball bridge behind the compact primary pill and
 * spawning/merging secondary bubbles using Gaussian blur + smoothstep alpha thresholding
 * (API 33+ AGSL; API 31-32 ColorMatrix fallback; graceful no-op on API < 31 or at rest).
 */
@Composable
internal fun IslandMitosisBackdrop(
    activity: Float,
    pills: List<MitosisPillSpec>,
    modifier: Modifier = Modifier,
    maxBlurDp: Dp = 9.dp,
    bleedDp: Dp = 16.dp,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    if (LocalIslandReducedMotion.current || LocalIslandStill.current) return
    val clampedActivity = activity.coerceIn(0f, 1f)
    if (clampedActivity <= 0.01f || pills.size < 2) return

    val density = LocalDensity.current
    val maxBlurPx = with(density) { maxBlurDp.toPx() }
    val bleedPx = with(density) { bleedDp.toPx() }
    val blurPx = (maxBlurPx * clampedActivity).coerceAtLeast(1f)
    // Quantize blur radius to 1px buckets to avoid rebuilding RenderEffect on tiny subpixel deltas
    val blurStep = blurPx.toInt().coerceAtLeast(1)

    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(METABALL_ALPHA_SMOOTH_THRESHOLD_SHADER).apply {
                setFloatUniform("uThresholdStart", APPLE_ALPHA_THRESHOLD_START)
                setFloatUniform("uThresholdEnd", APPLE_ALPHA_THRESHOLD_END)
            }
        } else null
    }
    val cache = remember { MitosisRenderEffectCache() }
    val effect = remember(blurStep, shader) {
        if (cache.blurStep != blurStep || cache.effect == null) {
            val radius = blurStep.toFloat()
            val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
            val combined = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
                RenderEffect.createChainEffect(
                    RenderEffect.createRuntimeShaderEffect(shader, "content"),
                    blur,
                )
            } else {
                // API 31-32 ColorMatrix alpha threshold approximation: outA = clamp(18 * a - 9.5, 0, 1)
                val cm = ColorMatrix(
                    floatArrayOf(
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 18f, -2420f,
                    ),
                )
                RenderEffect.createChainEffect(
                    RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm)),
                    blur,
                )
            }
            cache.blurStep = blurStep
            cache.effect = combined.asComposeRenderEffect()
        }
        cache.effect
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                renderEffect = effect
                clip = false
            },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(0.dp),
        ) {
            for (pill in pills) {
                if (pill.width <= 0.5f || pill.height <= 0.5f || pill.alpha <= 0.01f) continue
                val left = pill.centerX - pill.width / 2f + bleedPx
                val top = pill.centerY - pill.height / 2f + bleedPx
                val r = pill.cornerRadius.coerceIn(0f, minOf(pill.width, pill.height) / 2f)
                drawRoundRect(
                    color = CompactIslandBackgroundColor.copy(alpha = pill.alpha.coerceIn(0f, 1f)),
                    topLeft = Offset(left, top),
                    size = Size(pill.width, pill.height),
                    cornerRadius = CornerRadius(r, r),
                )
            }
        }
    }
}
