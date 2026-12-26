package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.*
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.motionFraction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal const val EXPANDED_CONTENT_START = .23f
private const val BACKGROUND_CONCEAL_MS = 90
private const val MORPH_VISIBILITY_THRESHOLD = .0015f

internal fun expandedContentAlpha(progress: Float, travelingArtwork: Boolean): Float =
    if (travelingArtwork) motionFraction(progress, .33f, .91f)
    else motionFraction(progress, EXPANDED_CONTENT_START, .85f)

// Reach zero with zero velocity while matching the original slope outside the eased range.
internal fun easeMorphDistance(distance: Float, range: Float): Float {
    val fraction = (distance / range).coerceAtMost(1f)
    return distance * fraction * (2f - fraction)
}

internal fun islandMorphFraction(raw: Float): Float {
    val progress = raw.coerceIn(0f, 1f)
    return if (progress <= .5f) easeMorphDistance(progress, .08f)
    else 1f - easeMorphDistance(1f - progress, .08f)
}

/** A caught spring can have different shell and content positions. Preserve
 * both at the grab point and converge exactly at either end of the drag. */
internal fun caughtContentProgress(start: Float, content: Float, position: Float): Float = when {
    position == start -> content
    position <= 0f -> 0f
    position >= 1f -> 1f
    position < start -> content * (position / start)
    else -> content + (1f - content) * ((position - start) / (1f - start))
}

@Stable
internal class IslandExpansionMotion(
    private val scope: CoroutineScope,
    private val reduced: State<Boolean>,
    private val ready: State<Boolean>,
    private val pull: State<Float?>,
) {
    private val shell = Animatable(0f)
    private val content = Animatable(0f)
    val transparency = Animatable(0f)
    val shellRunning get() = shell.isRunning
    val contentRunning get() = content.isRunning

    // Animatable clears velocity on cancellation. Keep the last frame's
    // samples outside snapshot state so a retarget can inherit them.
    private var shellVelocity = 0f
    private var contentVelocity = 0f
    private var lastPull by mutableStateOf<Float?>(null)
    private var drag by mutableStateOf<Float?>(null)
    private var dragStart by mutableFloatStateOf(1f)
    private var contentStart by mutableFloatStateOf(1f)
    private var returning: Job? = null
    private var releaseVelocity = 0f
    val dragging get() = drag != null
    var collapseFrom by mutableStateOf<Float?>(null)
        private set
    var activityCollapseStartAlpha by mutableStateOf<Float?>(null)
        private set

    val raw by derivedStateOf {
        if (reduced.value) shell.value else drag ?: pull.value ?: lastPull ?: shell.value
    }
    // The first page must be measured before moving either edge.
    val expansion = derivedStateOf { if (ready.value) islandMorphFraction(raw) else 0f }
    val contentExpansion = derivedStateOf {
        val held = drag
        when {
            reduced.value -> content.value
            held != null -> caughtContentProgress(dragStart, contentStart, held)
            else -> pull.value ?: lastPull ?: content.value
        }.coerceIn(0f, 1f)
    }

    fun recordPull(progress: Float) { lastPull = progress }

    fun pullUp(distance: Float, travel: Float) {
        if (drag == null && (distance >= 0f || raw <= 0f)) return
        if (drag == null || returning != null) {
            val start = raw.coerceIn(0f, 1f)
            val visibleContent = contentExpansion.value
            returning?.cancel()
            returning = null
            releaseVelocity = 0f
            dragStart = start
            contentStart = visibleContent
            collapseFrom = islandMorphFraction(start)
        }
        drag = islandSwipeReveal(dragStart, distance, travel)
    }

    fun release(collapsed: Boolean, velocity: Float, travel: Float) {
        val position = drag ?: return
        releaseVelocity = islandSwipeProgressVelocity(velocity, travel)
        if (collapsed) return
        returning?.cancel()
        returning = scope.launch {
            Animatable(position).animateTo(1f, LarpMotion.islandSettleSpring(), initialVelocity = releaseVelocity) {
                drag = value
                // A dismiss can interrupt this return after it has reversed direction.
                releaseVelocity = this.velocity
            }
            drag = null
            collapseFrom = null
            returning = null
        }
    }

    suspend fun transition(
        expanded: Boolean, interactive: Boolean, swipeDown: Boolean, pullVelocity: Float,
        activity: Boolean, backgroundOpacity: Float, onCompactHidden: (Boolean) -> Unit,
    ) = coroutineScope {
        returning?.cancel()
        returning = null
        if (interactive) {
            drag = null
            collapseFrom = null
            return@coroutineScope
        }
        val target = if (expanded) 1f else 0f
        if (reduced.value) {
            shellVelocity = 0f
            contentVelocity = 0f
            drag = null
            lastPull = null
            if (!expanded) transparency.snapTo(0f)
            shell.snapTo(target)
            content.snapTo(target)
            if (expanded && !swipeDown) onCompactHidden(true)
            return@coroutineScope
        }

        val velocity = when {
            dragging -> releaseVelocity
            lastPull != null -> pullVelocity
            // A flick can be released before Compose sees any interactive frame.
            expanded && swipeDown && pullVelocity > 0f -> pullVelocity
            else -> null
        }
        if (velocity != null) {
            // Transfer the exact final finger sample before giving control back to the springs.
            val heldContent = contentExpansion.value
            shell.snapTo(raw)
            content.snapTo(heldContent)
            drag = null
            lastPull = null
        }
        if (expanded) {
            collapseFrom = null
            activityCollapseStartAlpha = null
            // Keep the compact surface until the shared elements are laid out.
            if (!swipeDown) launch {
                withFrameNanos { }
                onCompactHidden(true)
            }
        } else {
            if (collapseFrom == null) collapseFrom = expansion.value
            if (activity) activityCollapseStartAlpha = islandBackgroundAlpha(backgroundOpacity, transparency.value)
        }

        val speed = OverlayPreferences.animationDurationMultiplier
        if (!expanded && transparency.value > 0f) {
            val concealMs = LarpMotion.scaleIslandDuration(BACKGROUND_CONCEAL_MS, speed)
            launch { transparency.animateTo(0f, LarpMotion.fade(concealMs)) }
        }
        launch {
            val spec = if (expanded) LarpMotion.islandContentPresentSpring(speed, MORPH_VISIBILITY_THRESHOLD)
                else LarpMotion.islandContentDismissSpring(speed, MORPH_VISIBILITY_THRESHOLD)
            content.animateTo(target, spec, initialVelocity = velocity ?: contentVelocity) {
                contentVelocity = this.velocity
            }
            contentVelocity = 0f
        }
        val spring = LarpMotion.expandedShellSpring(expanded, velocity != null, swipeDown, speed, MORPH_VISIBILITY_THRESHOLD)
        shell.animateTo(target, spring, initialVelocity = velocity ?: shellVelocity) {
            shellVelocity = this.velocity
        }
        shellVelocity = 0f
    }
}

@Composable
internal fun rememberIslandExpansionMotion(
    expanded: Boolean, swipeDown: Boolean, reduced: Boolean, measured: Boolean,
    interactiveProgress: Float?, pullVelocity: Float, activity: Boolean, backgroundOpacity: Float,
    onCompactHidden: (Boolean) -> Unit, onExitFinished: () -> Unit,
): IslandExpansionMotion {
    val scope = rememberCoroutineScope()
    val reducedState = rememberUpdatedState(reduced)
    val ready = rememberUpdatedState(!swipeDown || measured)
    val pull = rememberUpdatedState(interactiveProgress)
    val motion = remember { IslandExpansionMotion(scope, reducedState, ready, pull) }
    if (interactiveProgress != null) SideEffect { motion.recordPull(interactiveProgress) }
    if (swipeDown) {
        val covered by remember(motion) { derivedStateOf { motion.expansion.value >= .5f } }
        LaunchedEffect(covered) { onCompactHidden(covered) }
    }
    val interactive = interactiveProgress != null
    LaunchedEffect(expanded, interactive, reduced) {
        motion.transition(expanded, interactive, swipeDown, pullVelocity, activity, backgroundOpacity, onCompactHidden)
        if (!expanded && !interactive) onExitFinished()
    }
    return motion
}
