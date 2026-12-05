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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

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
        multiplier: Float = ca.saboor.larpdot.service.OverlayPreferences.animationSpeedFlow.value.durationMultiplier,
    ): Int = (baseMillis * multiplier.coerceIn(0.5f, 2.0f)).roundToInt().coerceAtLeast(60)

    fun <T> islandVisibility(durationMillis: Int = 430) =
        tween<T>(durationMillis = scaleIslandDuration(durationMillis), easing = islandVisibilityEasing)

    fun <T> islandSpring(
        dampingRatio: Float,
        stiffness: Float,
        speedMultiplier: Float = ca.saboor.larpdot.service.OverlayPreferences.animationSpeedFlow.value.durationMultiplier,
        visibilityThreshold: T? = null,
    ): SpringSpec<T> {
        val scale = speedMultiplier.coerceIn(0.5f, 2.0f)
        return spring(
            dampingRatio = dampingRatio,
            stiffness = stiffness / (scale * scale),
            visibilityThreshold = visibilityThreshold,
        )
    }

    fun <T> islandResize(
        speedMultiplier: Float = ca.saboor.larpdot.service.OverlayPreferences.animationSpeedFlow.value.durationMultiplier,
    ) = islandSpring<T>(dampingRatio = 0.86f, stiffness = 240f, speedMultiplier = speedMultiplier)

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

/** Small, reusable blur steps for transient content layers. The resting layer has no effect. */
@Composable
internal fun rememberMotionBlur(): List<RenderEffect?> {
    val stepPx = with(LocalDensity.current) { 0.5.dp.toPx() }
    return remember(stepPx) {
        if (Build.VERSION.SDK_INT < 31) emptyList()
        else List(9) { step ->
            val radius = step * stepPx
            if (step == 0) null else BlurEffect(radius, radius)
        }
    }
}

internal fun List<RenderEffect?>.motionBlur(amount: Float): RenderEffect? =
    getOrNull((amount.coerceIn(0f, 1f) * lastIndex).roundToInt())
