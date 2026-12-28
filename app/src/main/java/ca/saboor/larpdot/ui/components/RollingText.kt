package ca.saboor.larpdot.ui.components

import ca.saboor.larpdot.ui.theme.LocalIslandStill
import ca.saboor.larpdot.ui.theme.islandAnimationDurationMultiplier
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlin.math.roundToInt

private val CLOCK_TIME_REGEX = Regex("""^(-?)(\d{1,2}):(\d{2})(?::(\d{2}))?$""")
private val LEADING_NUMBER_REGEX = Regex("""(-?\d+(?:\.\d+)?)""")
private val ROLLING_COUNTER_CANDIDATE_REGEX = Regex("""^[+\-]?\d[\d:.,/%°×xX\s]*(?:BPM|ms|min|hr|km|mi|ft|yd|MB|GB|KB|W|C|F|s|m|h)?$""", RegexOption.IGNORE_CASE)

/**
 * Parses a comparable numeric magnitude from counter/timer/metric text so vertical roll
 * direction matches whether a value increased (+1, rolls upward) or decreased (-1, rolls downward).
 */
internal fun parseRollingNumericValue(text: String): Double? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    val clockMatch = CLOCK_TIME_REGEX.matchEntire(trimmed)
    if (clockMatch != null) {
        val part1 = clockMatch.groupValues[2].toLongOrNull() ?: return null
        val part2 = clockMatch.groupValues[3].toLongOrNull() ?: return null
        val part3 = clockMatch.groupValues[4].takeIf(String::isNotEmpty)?.toLongOrNull()
        val totalSeconds = if (part3 != null) {
            part1 * 3600L + part2 * 60L + part3
        } else {
            part1 * 60L + part2
        }
        // Remaining countdowns like "-1:24" -> "-1:23" decrease in remaining seconds, so magnitude drops.
        return totalSeconds.toDouble()
    }
    val numMatch = LEADING_NUMBER_REGEX.find(trimmed) ?: return null
    return numMatch.groupValues[1].toDoubleOrNull()
}

/**
 * Returns +1 to roll upward (new content slides in from bottom) or -1 to roll downward
 * (new content slides in from top).
 */
internal fun inferRollDirection(
    previous: String,
    current: String,
    forcedDirection: Int? = null,
): Int {
    if (forcedDirection != null && forcedDirection != 0) {
        return if (forcedDirection > 0) 1 else -1
    }
    val prevVal = parseRollingNumericValue(previous)
    val currVal = parseRollingNumericValue(current)
    return when {
        prevVal != null && currVal != null && currVal != prevVal -> if (currVal > prevVal) 1 else -1
        else -> 1
    }
}

/**
 * Returns true when [text] is a compact numeric/timer/metric string that looks great with
 * per-character odometer digit rolling.
 */
internal fun isRollingCounterCandidate(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.length > 14) return false
    if (!trimmed.any(Char::isDigit)) return false
    return ROLLING_COUNTER_CANDIDATE_REGEX.matches(trimmed)
}

internal fun rollingDurationMs(baseMs: Int, speedMultiplier: Float): Int =
    (baseMs * speedMultiplier.coerceIn(0.45f, 2.0f)).roundToInt().coerceAtLeast(80)

@Composable
internal fun rememberRollDirection(text: String, forcedDirection: Int? = null): IntState {
    if (LocalIslandStill.current) return remember { mutableIntStateOf(1) }
    var previousText by remember { mutableStateOf(text) }
    val direction = remember { mutableIntStateOf(forcedDirection ?: 1) }
    if (text != previousText) {
        direction.intValue = inferRollDirection(previousText, text, forcedDirection)
    }
    SideEffect { previousText = text }
    return direction
}

@Composable
private fun currentRollingDurationMs(baseMs: Int): Int {
    if (LocalIslandStill.current) return 0
    return rollingDurationMs(baseMs, islandAnimationDurationMultiplier())
}

private fun TextAlign?.counterArrangement(): Arrangement.Horizontal = when (this) {
    TextAlign.End, TextAlign.Right -> Arrangement.End
    TextAlign.Center -> Arrangement.Center
    else -> Arrangement.Start
}

internal fun rollingVerticalTransition(
    direction: Int,
    durationMs: Int,
    travelFraction: Float = 1f,
    withSubtleScale: Boolean = false,
): ContentTransform {
    if (durationMs == 0) return ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null)
    val sign = if (direction >= 0) 1 else -1
    val enterSlide = slideInVertically(
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = if (durationMs <= 180) Spring.StiffnessMedium else Spring.StiffnessMediumLow,
        ),
        initialOffsetY = { fullHeight -> (fullHeight * travelFraction * sign).roundToInt() },
    )
    val exitSlide = slideOutVertically(
        animationSpec = tween(durationMillis = (durationMs * 0.85f).roundToInt().coerceAtLeast(60), easing = FastOutSlowInEasing),
        targetOffsetY = { fullHeight -> (-fullHeight * travelFraction * sign).roundToInt() },
    )
    val enterFade = fadeIn(
        animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
    )
    val exitFade = fadeOut(
        animationSpec = tween(durationMillis = (durationMs * 0.68f).roundToInt().coerceAtLeast(50), easing = FastOutSlowInEasing),
    )
    val enter = if (withSubtleScale) {
        enterSlide + enterFade + scaleIn(
            initialScale = 0.96f,
            animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
        )
    } else {
        enterSlide + enterFade
    }
    return ContentTransform(
        targetContentEnter = enter,
        initialContentExit = exitSlide + exitFade,
        sizeTransform = SizeTransform(clip = true),
    )
}

// Opening the player can mount two timestamps and several labels in one frame. A new
// label has nothing to roll from. Create its transition only on the first replacement,
// then keep it alive so subsequent updates can interrupt an in-flight roll.
@Composable
private fun <T : Any> RollingContent(
    targetState: T,
    label: String,
    transitionSpec: () -> ContentTransform,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    contentKey: (T) -> Any? = { it },
    content: @Composable (T) -> Unit,
) {
    if (LocalIslandStill.current) {
        Box(modifier, contentAlignment = contentAlignment) { content(targetState) }
        return
    }
    var initial by remember { mutableStateOf<T?>(targetState) }
    if (initial == targetState) {
        Box(modifier, contentAlignment = contentAlignment) { content(targetState) }
        return
    }

    val state = remember { MutableTransitionState(checkNotNull(initial)) }
    if (initial != null) SideEffect { initial = null }
    state.targetState = targetState
    rememberTransition(state, label).AnimatedContent(
        modifier = modifier,
        contentAlignment = contentAlignment,
        contentKey = contentKey,
        transitionSpec = { transitionSpec() },
    ) { content(it) }
}

internal fun TextStyle.rollingCounterStyle(): TextStyle =
    if (fontFeatureSettings.isNullOrEmpty()) copy(fontFeatureSettings = "tnum") else this

internal fun TextStyle.rollingPercentStyle(): TextStyle =
    copy(fontSize = if (fontSize != TextUnit.Unspecified) fontSize * 0.78f else 0.78.em)

/**
 * Per-character vertical odometer text for timers, chronometers, timestamps, percentages,
 * BPM readouts, playback speeds, and numeric metrics.
 *
 * Uses right-aligned slot keys so adding/removing leading digits (e.g. `9:59` -> `10:00` or
 * `99%` -> `100%`) keeps unchanged trailing digits anchored instead of re-rolling every column.
 */
@Composable
fun RollingCounterText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    forcedDirection: Int? = null,
    shrinkPercentSymbol: Boolean = false,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
) {
    val direction by rememberRollDirection(text, forcedDirection)

    val effectiveStyle = remember(style, fontWeight) {
        val base = if (fontWeight != null) style.copy(fontWeight = fontWeight) else style
        base.rollingCounterStyle()
    }
    val durationMs = currentRollingDurationMs(220)

    Row(
        // A transition can draw old and new digits together. Expose only the current value.
        modifier = modifier.clipToBounds().clearAndSetSemantics { this.text = AnnotatedString(text) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = horizontalArrangement,
    ) {
        val len = text.length
        for (i in 0 until len) {
            val ch = text[i]
            val slotKey = len - 1 - i
            key(slotKey) {
                val charStyle = if (shrinkPercentSymbol && ch == '%') {
                    effectiveStyle.rollingPercentStyle()
                } else {
                    effectiveStyle
                }
                RollingContent(
                    targetState = ch,
                    transitionSpec = {
                        rollingVerticalTransition(
                            direction = direction,
                            durationMs = durationMs,
                            travelFraction = 1.0f,
                            withSubtleScale = false,
                        )
                    },
                    label = "rolling_digit_$slotKey",
                ) { animatedChar ->
                    Text(
                        text = animatedChar.toString(),
                        color = color,
                        style = charStyle,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * Smooth vertical rolling text for changing titles, subtitles, status badges, and pills.
 * When [autoOdometer] is true and [text] is a compact numeric/timer value, automatically delegates
 * to [RollingCounterText] for per-digit odometer rolling.
 */
@Composable
fun RollingText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = 1,
    softWrap: Boolean = maxLines > 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    autoOdometer: Boolean = false,
    shrinkPercentSymbol: Boolean = false,
    forcedDirection: Int? = null,
) {
    if (autoOdometer && maxLines == 1 && isRollingCounterCandidate(text)) {
        RollingCounterText(
            text = text,
            modifier = modifier,
            color = color,
            style = style,
            fontWeight = fontWeight,
            forcedDirection = forcedDirection,
            shrinkPercentSymbol = shrinkPercentSymbol,
            horizontalArrangement = textAlign.counterArrangement(),
        )
        return
    }

    val direction by rememberRollDirection(text, forcedDirection)

    val durationMs = currentRollingDurationMs(230)

    RollingContent(
        targetState = text,
        modifier = modifier.clipToBounds(),
        contentAlignment = textAlign.contentAlignment(),
        transitionSpec = {
            rollingVerticalTransition(
                direction = direction,
                durationMs = durationMs,
                travelFraction = 0.48f,
                withSubtleScale = true,
            )
        },
        label = "rolling_text",
    ) { target ->
        Text(
            text = target,
            color = color,
            style = style,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            softWrap = softWrap,
            overflow = overflow,
        )
    }
}

/**
 * Single-line marquee text that smoothly glides vertically whenever [text] changes,
 * while preserving horizontal marquee scrolling for overflowing labels.
 */
@Composable
fun RollingMarqueeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    textAlign: TextAlign = TextAlign.Start,
    fadeWidth: Dp = 12.dp,
    initialDelayMillis: Int = 1500,
    repeatDelayMillis: Int = 1500,
    velocity: Dp = 28.dp,
    fillWidth: Boolean = true,
    minFontSize: TextUnit = TextUnit.Unspecified,
    autoOdometer: Boolean = false,
    shrinkPercentSymbol: Boolean = false,
    forcedDirection: Int? = null,
) {
    if (autoOdometer && isRollingCounterCandidate(text)) {
        RollingCounterText(
            text = text,
            modifier = modifier,
            color = color,
            style = style,
            forcedDirection = forcedDirection,
            shrinkPercentSymbol = shrinkPercentSymbol,
            horizontalArrangement = textAlign.counterArrangement(),
        )
        return
    }

    val direction by rememberRollDirection(text, forcedDirection)

    val durationMs = currentRollingDurationMs(240)

    RollingContent(
        targetState = text,
        modifier = modifier.clipToBounds(),
        contentAlignment = textAlign.contentAlignment(),
        transitionSpec = {
            rollingVerticalTransition(
                direction = direction,
                durationMs = durationMs,
                travelFraction = 0.55f,
                withSubtleScale = true,
            )
        },
        label = "rolling_marquee_text",
    ) { target ->
        MarqueeText(
            text = target,
            color = color,
            style = style,
            textAlign = textAlign,
            fadeWidth = fadeWidth,
            initialDelayMillis = initialDelayMillis,
            repeatDelayMillis = repeatDelayMillis,
            velocity = velocity,
            fillWidth = fillWidth,
            minFontSize = minFontSize,
        )
    }
}

/**
 * AnnotatedString variant of [RollingMarqueeText] for compact status strings with shrunk `%`.
 */
@Composable
fun RollingAnnotatedMarqueeText(
    rawText: String,
    annotatedText: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    textAlign: TextAlign = TextAlign.Start,
    fadeWidth: Dp = 6.dp,
    fillWidth: Boolean = false,
    minFontSize: TextUnit = TextUnit.Unspecified,
    forcedDirection: Int? = null,
) {
    if (isRollingCounterCandidate(rawText)) {
        RollingCounterText(
            text = rawText,
            modifier = modifier,
            color = color,
            style = style,
            forcedDirection = forcedDirection,
            shrinkPercentSymbol = rawText.contains('%'),
            horizontalArrangement = textAlign.counterArrangement(),
        )
        return
    }

    val direction by rememberRollDirection(rawText, forcedDirection)

    val durationMs = currentRollingDurationMs(230)

    RollingContent(
        targetState = rawText to annotatedText,
        contentKey = { it.first },
        modifier = modifier.clipToBounds(),
        contentAlignment = textAlign.contentAlignment(),
        transitionSpec = {
            rollingVerticalTransition(
                direction = direction,
                durationMs = durationMs,
                travelFraction = 0.55f,
                withSubtleScale = true,
            )
        },
        label = "rolling_annotated_marquee_text",
    ) { (_, targetAnnotated) ->
        MarqueeText(
            text = targetAnnotated,
            color = color,
            style = style,
            textAlign = textAlign,
            fadeWidth = fadeWidth,
            fillWidth = fillWidth,
            minFontSize = minFontSize,
        )
    }
}
