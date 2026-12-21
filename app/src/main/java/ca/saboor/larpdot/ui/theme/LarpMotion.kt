package ca.saboor.larpdot.ui.theme

import android.os.Build
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.OverlayPreferences
import kotlin.math.roundToInt

@Composable
internal fun islandAnimationDurationMultiplier(): Float {
    val speed by OverlayPreferences.animationSpeedFlow.collectAsState()
    val holdDurationMs by OverlayPreferences.holdToExpandDurationMsFlow.collectAsState()
    return speed.durationMultiplierFor(holdDurationMs)
}

internal object LarpMotion {
    private const val durationScale = 0.72f
    val standard = CubicBezierEasing(0.35f, 0f, 0.2f, 1f)
    val settle = CubicBezierEasing(0.18f, 0.75f, 0.25f, 1f)
    private val islandVisibilityEasing = CubicBezierEasing(0.32f, 0f, 0.16f, 1f)

    fun <T> timing(durationMillis: Int, delayMillis: Int = 0, easing: Easing = standard) =
        tween<T>((durationMillis * durationScale).roundToInt(), (delayMillis * durationScale).roundToInt(), easing)

    fun <T> fade(durationMillis: Int = 240) = timing<T>(durationMillis)

    fun scaleIslandDuration(
        baseMillis: Int,
        multiplier: Float = OverlayPreferences.animationDurationMultiplier,
    ): Int = (baseMillis * multiplier.coerceIn(0.5f, 2.0f)).roundToInt().coerceAtLeast(60)

    fun <T> islandVisibility(durationMillis: Int = 430) =
        tween<T>(durationMillis = scaleIslandDuration(durationMillis), easing = islandVisibilityEasing)

    fun <T> islandSpring(
        dampingRatio: Float,
        stiffness: Float,
        speedMultiplier: Float = OverlayPreferences.animationDurationMultiplier,
        visibilityThreshold: T? = null,
    ): SpringSpec<T> {
        val scale = speedMultiplier.coerceIn(0.5f, 2.0f)
        return spring(
            dampingRatio = dampingRatio,
            stiffness = stiffness / (scale * scale),
            visibilityThreshold = visibilityThreshold,
        )
    }

    // Context response scaling modeled after Apple MenuBarCore TransitionPolicy
    const val MOMENTARY_ARRIVAL_RESPONSE_SCALE = 1.1f
    const val MOMENTARY_DEPARTURE_RESPONSE_SCALE = 0.8f
    const val EXPANDED_REPLACEMENT_RESPONSE_SCALE = 0.75f

    // Only autonomous card transitions use these timings. Gestures already
    // carry the user's velocity and secondary bubbles have their own response.
    fun expandedShellSpring(
        opening: Boolean,
        fromGesture: Boolean,
        campfire: Boolean,
        speedMultiplier: Float,
        visibilityThreshold: Float,
    ) = when {
        opening && campfire -> islandSettleSpring(speedMultiplier, visibilityThreshold)
        opening -> islandPresentSpring(speedMultiplier, if (fromGesture) 1f else .94f, visibilityThreshold)
        else -> islandDismissSpring(speedMultiplier, if (fromGesture) 1f else .85f, visibilityThreshold)
    }

    fun <T> islandResize(
        speedMultiplier: Float = OverlayPreferences.animationDurationMultiplier,
        responseScale: Float = 1f,
    ) = islandSpring<T>(
        dampingRatio = 0.86f,
        stiffness = 240f,
        speedMultiplier = speedMultiplier * responseScale,
    )

    /** Present/expand shell spring: organic ~0.816 damping overshoot (MenuBarCore Accessories.presentSpring). */
    fun <T> islandPresentSpring(
        speedMultiplier: Float = OverlayPreferences.animationDurationMultiplier,
        responseScale: Float = 1f,
        visibilityThreshold: T? = null,
    ) = islandSpring(
        dampingRatio = 0.816f,
        stiffness = 235f,
        speedMultiplier = speedMultiplier * responseScale,
        visibilityThreshold = visibilityThreshold,
    )

    /** Dismiss/collapse shell spring: critically damped (1.0f) for crisp zero-bounce return (MenuBarCore Accessories.dismissSpring). */
    fun <T> islandDismissSpring(
        speedMultiplier: Float = OverlayPreferences.animationDurationMultiplier,
        responseScale: Float = 1f,
        visibilityThreshold: T? = null,
    ) = islandSpring(
        dampingRatio = 1.0f,
        stiffness = 310f,
        speedMultiplier = speedMultiplier * responseScale,
        visibilityThreshold = visibilityThreshold,
    )

    /** Velocity-preserving content fade/cross-blur spring on present (MenuBarCore presentFadeSpring: damping=0.98). */
    fun <T> islandContentPresentSpring(
        speedMultiplier: Float = OverlayPreferences.animationDurationMultiplier,
        visibilityThreshold: T? = null,
    ) = islandSpring(
        dampingRatio = 0.98f,
        stiffness = 310f,
        speedMultiplier = speedMultiplier,
        visibilityThreshold = visibilityThreshold,
    )

    /** Velocity-preserving content fade/cross-blur spring on dismiss (MenuBarCore dismissFadeSpring: damping=1.0). */
    fun <T> islandContentDismissSpring(
        speedMultiplier: Float = OverlayPreferences.animationDurationMultiplier,
        visibilityThreshold: T? = null,
    ) = islandSpring(
        dampingRatio = 1.0f,
        stiffness = 480f,
        speedMultiplier = speedMultiplier,
        visibilityThreshold = visibilityThreshold,
    )

    /** Rubbery settle spring after drag/stretch release (MenuBarCore Pan.settleSpring: damping=0.60). */
    fun <T> islandSettleSpring(
        speedMultiplier: Float = OverlayPreferences.animationDurationMultiplier,
        visibilityThreshold: T? = null,
    ) = islandSpring(
        dampingRatio = 0.62f,
        stiffness = 280f,
        speedMultiplier = speedMultiplier,
        visibilityThreshold = visibilityThreshold,
    )

    /** Secondary bubbles keep their asymmetric arrival and departure curves at either speed. */
    fun <T> islandSecondaryRevealSpring(
        entering: Boolean,
        speedMultiplier: Float = OverlayPreferences.animationDurationMultiplier,
        visibilityThreshold: T? = null,
        liquid: Boolean = false,
    ): SpringSpec<T> {
        val speed = if (liquid) speedMultiplier * 1.2f else speedMultiplier
        val base = if (entering) {
            islandPresentSpring(speed, MOMENTARY_ARRIVAL_RESPONSE_SCALE, visibilityThreshold)
        } else {
            islandDismissSpring(speed, MOMENTARY_DEPARTURE_RESPONSE_SCALE, visibilityThreshold)
        }
        if (!liquid) return base

        // Quarter stiffness doubles the duration after the shared speed clamp, even on Smooth.
        return spring(
            dampingRatio = base.dampingRatio,
            stiffness = base.stiffness / 4f,
            visibilityThreshold = visibilityThreshold,
        )
    }

    fun <T> quickSpring(dampingRatio: Float, stiffness: Float, visibilityThreshold: T? = null) =
        spring(dampingRatio, stiffness / (durationScale * durationScale), visibilityThreshold)

    fun <T> resize() = spring<T>(dampingRatio = 0.92f, stiffness = 360f)

    val release = quickSpring<Float>(dampingRatio = 0.8f, stiffness = 420f)
    val press = quickSpring<Float>(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)

    val reveal = fadeIn(timing(220, delayMillis = 30, easing = settle)) +
        expandVertically(resize(), expandFrom = Alignment.Top)
    val conceal = fadeOut(fade(150)) +
        shrinkVertically(resize(), shrinkTowards = Alignment.Top)

    fun horizontalSlideTransition(
        direction: Int,
        travelPx: Int,
        enterDelayMillis: Int = 20,
    ): ContentTransform {
        val enter = fadeIn(timing(250, delayMillis = enterDelayMillis, easing = standard)) +
            slideInHorizontally(timing(280, easing = settle)) { direction * travelPx }
        val exit = fadeOut(fade(160)) +
            slideOutHorizontally(fade(200)) { -direction * travelPx / 2 }
        return ContentTransform(
            targetContentEnter = enter,
            initialContentExit = exit,
            sizeTransform = null,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object QuickExpressiveMotion : MotionScheme {
    private val expressive = MotionScheme.expressive()
    private val defaultSpatial: FiniteAnimationSpec<Any> = faster(expressive.defaultSpatialSpec())
    private val fastSpatial: FiniteAnimationSpec<Any> = faster(expressive.fastSpatialSpec())
    private val slowSpatial: FiniteAnimationSpec<Any> = faster(expressive.slowSpatialSpec())
    private val defaultEffects: FiniteAnimationSpec<Any> = faster(expressive.defaultEffectsSpec())
    private val fastEffects: FiniteAnimationSpec<Any> = faster(expressive.fastEffectsSpec())
    private val slowEffects: FiniteAnimationSpec<Any> = faster(expressive.slowEffectsSpec())

    @Suppress("UNCHECKED_CAST")
    override fun <T> defaultSpatialSpec() = defaultSpatial as FiniteAnimationSpec<T>
    @Suppress("UNCHECKED_CAST")
    override fun <T> fastSpatialSpec() = fastSpatial as FiniteAnimationSpec<T>
    @Suppress("UNCHECKED_CAST")
    override fun <T> slowSpatialSpec() = slowSpatial as FiniteAnimationSpec<T>
    @Suppress("UNCHECKED_CAST")
    override fun <T> defaultEffectsSpec() = defaultEffects as FiniteAnimationSpec<T>
    @Suppress("UNCHECKED_CAST")
    override fun <T> fastEffectsSpec() = fastEffects as FiniteAnimationSpec<T>
    @Suppress("UNCHECKED_CAST")
    override fun <T> slowEffectsSpec() = slowEffects as FiniteAnimationSpec<T>

    private fun <T> faster(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
        if (spec is SpringSpec) LarpMotion.quickSpring(spec.dampingRatio, spec.stiffness, spec.visibilityThreshold)
        else spec
}

private val motionItemFadeIn = LarpMotion.fade<Float>()
private val motionItemPlacement = LarpMotion.resize<androidx.compose.ui.unit.IntOffset>()
private val motionItemFadeOut = LarpMotion.fade<Float>(140)

internal fun LazyListScope.motionItem(key: String, content: @Composable () -> Unit) {
    item(key = key) {
        Column(Modifier.animateItem(
            fadeInSpec = motionItemFadeIn,
            placementSpec = motionItemPlacement,
            fadeOutSpec = motionItemFadeOut,
        )) {
            content()
        }
    }
}

internal fun motionFraction(value: Float, start: Float, end: Float): Float {
    val fraction = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return fraction * fraction * (3f - 2f * fraction)
}

/** Reusable cross-blur steps up to 7dp (modeled after MenuBarCore hiddenBlurRadius=8pt). Resting layer has no effect. */
@Composable
internal fun rememberMotionBlur(): List<RenderEffect?> {
    val stepPx = with(LocalDensity.current) { 0.5.dp.toPx() }
    return remember(stepPx) {
        if (Build.VERSION.SDK_INT < 31) emptyList()
        else List(15) { step ->
            val radius = step * stepPx
            if (step == 0) null else BlurEffect(radius, radius)
        }
    }
}

internal fun List<RenderEffect?>.motionBlur(amount: Float): RenderEffect? =
    getOrNull((amount.coerceIn(0f, 1f) * lastIndex).roundToInt())
