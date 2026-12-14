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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.ShaderBrush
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
 * - Rounded-rect SDF directional specular rim & optical edge refraction (API 33+ AGSL)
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
 * Rounded-rectangle Signed Distance Field (SDF) specular rim + subtle liquid-glass edge sheen.
 * Evaluates analytic SDF normal along the outer bevel to draw directional key (top-left) and
 * fill (bottom-right) highlights plus faint chromatic dispersion on translucent glass surfaces.
 */
@Language("AGSL")
internal const val SDF_LIQUID_GLASS_RIM_SHADER = """
    uniform float2 uSize;
    uniform float uCornerRadius;
    uniform float uBevelWidth;
    uniform float uRimStrength;
    uniform float uGlassStrength;
    uniform float3 uAccentColor;

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    }

    half4 main(float2 coord) {
        float2 halfSize = uSize * 0.5;
        float r = clamp(uCornerRadius, 1.0, min(halfSize.x, halfSize.y));
        float2 p = coord - halfSize;
        float d = sdRoundedBox(p, halfSize, r);

        // Strictly inside the rounded pill/card, within the outer bevel band
        if (d > 0.0 || d < -uBevelWidth) {
            return half4(0.0);
        }

        // Analytic-style finite difference normal of the SDF
        float eps = 0.75;
        float nx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
        float ny = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
        float2 normal = normalize(float2(nx, ny) + float2(1e-5, 0.0));

        // Edge proximity (1.0 at outer perimeter, tapering smoothly inward across bevelWidth)
        float edgeT = clamp(1.0 + d / max(uBevelWidth, 1.0), 0.0, 1.0);
        // Razor-sharp hairline specular at very edge + softer bevel Fresnel glow
        float hairline = pow(edgeT, 4.5);
        float bevelGlow = pow(edgeT, 2.2);

        // Directional key light (top-left) & subtle counter fill light (bottom-right)
        float2 keyDir = normalize(float2(-0.55, -0.83));
        float2 fillDir = normalize(float2(0.50, 0.86));
        float keyLight = pow(max(dot(normal, keyDir), 0.0), 1.6);
        float fillLight = pow(max(dot(normal, fillDir), 0.0), 2.2);

        // Outer anti-aliasing fade right at d = 0
        float outerAA = smoothstep(0.0, -1.0, d);

        // Base sculpted obsidian specular rim (visible whenever outline visibility > 0)
        float rimIntensity = (0.14 + 0.52 * keyLight + 0.22 * fillLight) * hairline * uRimStrength;

        // Translucent liquid-glass inner bevel refraction sheen (only when glassReveal > 0)
        float glassSheen = (0.18 + 0.55 * keyLight + 0.28 * fillLight) * bevelGlow * uGlassStrength;

        // Subtle cool-to-warm chromatic dispersion across key/fill normals on glass cards
        float3 keyTint = mix(float3(0.88, 0.94, 1.0), uAccentColor, 0.28);
        float3 fillTint = mix(float3(1.0, 0.96, 0.92), uAccentColor, 0.18);
        float3 rimColor = mix(float3(1.0), mix(fillTint, keyTint, keyLight / max(keyLight + fillLight, 0.001)), 0.55 * uGlassStrength + 0.2);

        float alpha = clamp((rimIntensity * 0.42 + glassSheen * 0.26) * outerAA, 0.0, 0.65);
        return half4(half3(rimColor * alpha), half(alpha));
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

/**
 * Maps active horizontal/vertical over-drag into a transient content blur fraction in [0f, 0.72f],
 * inspired by Apple's Pan.maxContentBlur so stretched internals melt softly rather than look distorted.
 */
internal fun dragStretchBlurFraction(
    horizontalNormalized: Float,
    verticalPx: Float,
    maxVerticalPx: Float,
): Float {
    val h = abs(horizontalNormalized).coerceIn(0f, 1f)
    val v = if (maxVerticalPx > 0f) (abs(verticalPx) / maxVerticalPx).coerceIn(0f, 1f) else 0f
    val intensity = maxOf(h, v)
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

/**
 * Draws an Apple-style SDF specular glass rim + subtle optical edge refraction sheen on API 33+.
 * Runs strictly inside the draw phase with a cached RuntimeShader for zero recompositions.
 * Gracefully no-ops on API < 33 or when both rim and glass visibility are zero.
 */
@Composable
internal fun Modifier.islandLiquidGlassRim(
    cornerRadius: Dp,
    rimStrengthProvider: () -> Float,
    glassStrengthProvider: () -> Float = { 0f },
    accentColor: Color = Color.White,
    bevelWidth: Dp = 8.dp,
    enabled: Boolean = true,
): Modifier {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val shader = remember { RuntimeShader(SDF_LIQUID_GLASS_RIM_SHADER) }
    val brush = remember(shader) { ShaderBrush(shader) }
    return this.drawWithCache {
        val cornerPx = cornerRadius.toPx()
        val bevelPx = bevelWidth.toPx().coerceAtLeast(2f)
        onDrawWithContent {
            drawContent()
            val rim = rimStrengthProvider().coerceIn(0f, 1f)
            val glass = glassStrengthProvider().coerceIn(0f, 1f)
            if ((rim <= 0.005f && glass <= 0.005f) || size.width <= 2f || size.height <= 2f) {
                return@onDrawWithContent
            }
            shader.setFloatUniform("uSize", size.width, size.height)
            shader.setFloatUniform("uCornerRadius", cornerPx)
            shader.setFloatUniform("uBevelWidth", bevelPx)
            shader.setFloatUniform("uRimStrength", rim)
            shader.setFloatUniform("uGlassStrength", glass)
            shader.setFloatUniform("uAccentColor", accentColor.red, accentColor.green, accentColor.blue)
            drawRect(brush = brush)
        }
    }
}
