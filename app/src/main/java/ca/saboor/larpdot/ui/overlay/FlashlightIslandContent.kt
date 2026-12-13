@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.overlay

import ca.saboor.larpdot.ui.theme.LarpIcons

import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.Shader
import android.os.Build
import ca.saboor.larpdot.service.OverlayPreferences
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.VerticalSlider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.flashlight.FlashlightController
import ca.saboor.larpdot.ui.components.RollingAnnotatedMarqueeText
import kotlin.math.abs
import kotlin.math.roundToInt
import ca.saboor.larpdot.ui.theme.LarpMotion

val FlashlightWhite = Color.White

internal data class FlashlightGlowSpec(
    val alpha: Float,
    val isBoosted: Boolean,
)

internal fun computeFlashlightGlowSpec(
    isOn: Boolean,
    torchStrength: Int,
    standardMaxStrength: Int,
    maxStrength: Int,
): FlashlightGlowSpec {
    if (!isOn) return FlashlightGlowSpec(alpha = 0f, isBoosted = false)
    val safeMax = maxStrength.coerceAtLeast(1)
    val safeStandard = standardMaxStrength.coerceIn(1, safeMax)
    val level = torchStrength.coerceIn(1, safeMax)
    val isBoosted = level > safeStandard
    val fraction = if (safeMax > 1) level.toFloat() / safeMax else 1f
    val baseAlpha = 0.08f + fraction * 0.18f + (if (isBoosted) 0.06f else 0f)
    return FlashlightGlowSpec(
        alpha = baseAlpha.coerceIn(0f, 0.32f),
        isBoosted = isBoosted,
    )
}

internal fun computeFlashlightSliderSteps(maxStrength: Int): Int = when {
    maxStrength <= 2 -> 0
    maxStrength <= 10 -> maxStrength - 2
    else -> 7
}

/** Percentages use the standard torch maximum as 100%; boosted levels may exceed it. */
fun getFlashlightPercentValue(torchStrength: Int, maxStrength: Int, standardMaxStrength: Int = maxStrength): Int {
    val level = torchStrength.coerceIn(1, maxStrength.coerceAtLeast(1))
    return (level.toFloat() / standardMaxStrength.coerceAtLeast(1) * 100).roundToInt().coerceAtLeast(1)
}

/** Percentages use the standard torch maximum as 100%; boosted levels may exceed it. */
fun getFlashlightPercentText(torchStrength: Int, maxStrength: Int, standardMaxStrength: Int = maxStrength): String =
    "${getFlashlightPercentValue(torchStrength, maxStrength, standardMaxStrength)}%"

/** Strength as a perimeter fraction; binary flashlights show a full outline when on. */
fun getFlashlightStrengthFraction(torchStrength: Int, maxStrength: Int): Float =
    if (maxStrength > 1) torchStrength.coerceIn(1, maxStrength).toFloat() / maxStrength else 1f

@Composable
fun rememberCompactFlashlightStatus(): String {
    val torchStrength by FlashlightController.torchStrength.collectAsState()
    val maxStrength by FlashlightController.maxStrength.collectAsState()
    val standardMaximum by FlashlightController.standardMaxStrength.collectAsState()
    return remember(torchStrength, maxStrength, standardMaximum) {
        getFlashlightPercentText(torchStrength, maxStrength, standardMaximum)
    }
}

@Composable
internal fun CompactFlashlightIcon(size: Dp, iconAnchor: IslandElementAnchor? = null) {
    Icon(
        imageVector = LarpIcons.FlashlightOn,
        contentDescription = "Flashlight Active",
        tint = FlashlightWhite,
        modifier = Modifier
            .size(size)
            .morphingElement(iconAnchor)
            .drawWithCache {
                val radius = (this.size.minDimension * 0.85f).coerceAtLeast(1f)
                val glow = Brush.radialGradient(
                    0f to FlashlightWhite.copy(alpha = 0.55f),
                    0.45f to FlashlightWhite.copy(alpha = 0.2f),
                    1f to FlashlightWhite.copy(alpha = 0f),
                    radius = radius,
                )
                onDrawBehind {
                    drawCircle(brush = glow, radius = radius)
                }
            },
    )
}

/**
 * Minimized pill content when Flashlight is active:
 * Symmetrically aligned capsule keeping the camera cutout centered.
 */
@Composable
internal fun rememberFlashlightCornerWings(
    status: String,
    thickness: Dp,
    placement: CompactWingPlacement,
): CompactMediaWings {
    val left by OverlayPreferences.minimizedFlashlightLeftSideFlow.collectAsState()
    val right by OverlayPreferences.minimizedFlashlightRightSideFlow.collectAsState()
    val text = rememberCompactStatusTextWidthDp(status)
    val ring = compactBatteryRingDiameter(thickness)
    fun extent(side: OverlayPreferences.MinimizedFlashlightSideContent, padOuter: Boolean): Float {
        val inset = if (padOuter) 8.dp else 0.dp
        return when (side) {
            OverlayPreferences.MinimizedFlashlightSideContent.ICON -> (18.dp + inset).value
            OverlayPreferences.MinimizedFlashlightSideContent.PERCENTAGE -> if (text > 0.dp) (text + inset).value else 0f
            OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS -> if (status.removeSuffix("%").isNotBlank()) {
                (ring + if (padOuter) compactEndInset(thickness, ring) else 0.dp).value
            } else 0f
        }
    }
    return CompactMediaWings(
        extent(left, placement != CompactWingPlacement.TRAILING),
        extent(right, placement != CompactWingPlacement.LEADING),
    )
}

@Composable
internal fun CompactFlashlightContent(
    cutoutDiameterDp: Dp,
    modifier: Modifier = Modifier,
    isLandscape: Boolean = false,
    trailingWingFraction: Float = 0.5f,
    status: String = rememberCompactFlashlightStatus(),
    leftSide: OverlayPreferences.MinimizedFlashlightSideContent = OverlayPreferences.minimizedFlashlightLeftSideFlow.collectAsState().value,
    rightSide: OverlayPreferences.MinimizedFlashlightSideContent = OverlayPreferences.minimizedFlashlightRightSideFlow.collectAsState().value,
    onIconClick: (() -> Unit)? = null,
    onRadialClick: (() -> Unit)? = null,
    onBackgroundClick: (() -> Unit)? = null,
    highlightIcon: Boolean = false,
    highlightRadial: Boolean = false,
    iconAnchor: IslandElementAnchor? = null,
    progressAnchor: IslandElementAnchor? = null,
    cutoutSpan: Dp = cutoutDiameterDp,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    wingGap: Dp = 0.dp,
) {
    val accentColor = FlashlightWhite
    val highlightColor = MaterialTheme.colorScheme.primary
    val torchStrength by FlashlightController.torchStrength.collectAsState()
    val maxStrength by FlashlightController.maxStrength.collectAsState()
    val strengthFraction = getFlashlightStrengthFraction(torchStrength, maxStrength)
    val percentLabel = status.removeSuffix("%").trim()
    val compactRingDiameter = compactBatteryRingDiameter(cutoutDiameterDp)
    val compactRingInset = compactEndInset(cutoutDiameterDp, compactRingDiameter)

    val isPercentage = status.contains('%')
    val formattedStatus = remember(status) { formatCompactStatus(status) }

    val leftHasIcon = leftSide == OverlayPreferences.MinimizedFlashlightSideContent.ICON
    val rightHasIcon = rightSide == OverlayPreferences.MinimizedFlashlightSideContent.ICON
    val leftHasRadial = leftSide == OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS
    val rightHasRadial = rightSide == OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS
    val leftIconAnchor = if (leftHasIcon) iconAnchor else null
    val rightIconAnchor = if (rightHasIcon && !leftHasIcon) iconAnchor else null
    val rightProgressAnchor = if (rightHasRadial) progressAnchor else null
    val leftProgressAnchor = if (leftHasRadial && !rightHasRadial) progressAnchor else null

    val statusStyle = compactActivityStatusStyle(status, compactFontSize = false)
    val summary = @Composable {
        RollingAnnotatedMarqueeText(
            rawText = status,
            annotatedText = formattedStatus,
            color = accentColor,
            style = statusStyle,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            fadeWidth = 6.dp,
            fillWidth = false,
            minFontSize = 10.5.sp,
        )
    }

    @Composable
    fun RenderFlashlightWingContent(
        side: OverlayPreferences.MinimizedFlashlightSideContent,
        wingIconAnchor: IslandElementAnchor?,
        wingProgressAnchor: IslandElementAnchor?,
    ) {
        when (side) {
            OverlayPreferences.MinimizedFlashlightSideContent.ICON -> {
                CompactFlashlightIcon(size = 18.dp, iconAnchor = wingIconAnchor)
            }
            OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS -> {
                if (percentLabel.isNotEmpty()) {
                    RadialProgressGauge(
                        progress = strengthFraction,
                        text = percentLabel,
                        color = FlashlightWhite,
                        diameter = compactRingDiameter,
                        modifier = Modifier.morphingElement(wingProgressAnchor),
                    )
                }
            }
            OverlayPreferences.MinimizedFlashlightSideContent.PERCENTAGE -> {
                if (status.isNotEmpty()) {
                    if (isLandscape) {
                        RollingAnnotatedMarqueeText(
                            rawText = status,
                            annotatedText = formattedStatus,
                            color = accentColor,
                            style = statusStyle.copy(fontSize = if (isPercentage) 12.5.sp else 13.5.sp),
                            fadeWidth = 6.dp,
                            fillWidth = false,
                            minFontSize = 10.sp,
                            modifier = Modifier.verticalActivityLabel(),
                        )
                    } else {
                        summary()
                    }
                }
            }
        }
    }

    val wingsTogether = wingPlacement != CompactWingPlacement.SPLIT
    val leadingInset = when {
        wingPlacement == CompactWingPlacement.TRAILING -> 0.dp
        leftHasRadial && percentLabel.isNotEmpty() -> compactRingInset
        else -> 8.dp
    }
    val trailingInset = when {
        wingPlacement == CompactWingPlacement.LEADING -> 0.dp
        rightHasRadial && percentLabel.isNotEmpty() -> compactRingInset
        else -> 8.dp
    }
    if (isLandscape) {
        Column(
            modifier = modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (wingPlacement == CompactWingPlacement.TRAILING) Spacer(modifier = Modifier.height(cutoutSpan))
            Box(
                modifier = Modifier
                    .weight((1f - trailingWingFraction).coerceAtLeast(0.001f))
                    .fillMaxWidth()
                    .padding(top = leadingInset),
                contentAlignment = if (wingsTogether) Alignment.BottomCenter else Alignment.TopCenter,
            ) {
                RenderFlashlightWingContent(leftSide, leftIconAnchor, leftProgressAnchor)
            }
            Spacer(Modifier.height(if (wingPlacement == CompactWingPlacement.SPLIT) cutoutSpan else wingGap))
            Box(
                modifier = Modifier
                    .weight(trailingWingFraction.coerceAtLeast(0.001f))
                    .fillMaxWidth()
                    .padding(bottom = trailingInset),
                contentAlignment = if (!wingsTogether && rightHasRadial && percentLabel.isNotEmpty()) Alignment.BottomCenter else Alignment.TopCenter,
            ) {
                RenderFlashlightWingContent(rightSide, rightIconAnchor, rightProgressAnchor)
            }
            if (wingPlacement == CompactWingPlacement.LEADING) Spacer(modifier = Modifier.height(cutoutSpan))
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxSize()
                .then(if (onBackgroundClick != null) Modifier.clickable(onClick = onBackgroundClick) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val startHighlightShape = RoundedCornerShape(
                topStart = cutoutDiameterDp / 2f,
                bottomStart = cutoutDiameterDp / 2f,
            )
            val endHighlightShape = RoundedCornerShape(
                topEnd = cutoutDiameterDp / 2f,
                bottomEnd = cutoutDiameterDp / 2f,
            )
            val leadingWeight = (1f - trailingWingFraction).coerceIn(0f, 1f)
            val trailingWeight = trailingWingFraction.coerceIn(0f, 1f)
            if (wingPlacement == CompactWingPlacement.TRAILING) Spacer(modifier = Modifier.width(cutoutSpan))
            if (leadingWeight > 0.001f) {
                Box(
                    modifier = Modifier
                        .weight(leadingWeight)
                        .fillMaxHeight()
                        .swipeAnchoredWing(wingPlacement, trailing = false)
                        .then(if (onIconClick != null) Modifier.clickable(onClick = onIconClick) else Modifier)
                        .then(
                            if (highlightIcon) Modifier.border(1.5.dp, highlightColor, startHighlightShape)
                            else Modifier
                        )
                        .padding(start = leadingInset),
                    contentAlignment = if (wingsTogether && trailingWeight > 0.001f) {
                        Alignment.CenterEnd
                    } else Alignment.CenterStart,
                ) {
                    RenderFlashlightWingContent(leftSide, leftIconAnchor, leftProgressAnchor)
                }
            }
            Spacer(Modifier.width(if (wingPlacement == CompactWingPlacement.SPLIT) cutoutSpan else wingGap))
            if (trailingWeight > 0.001f) {
                Box(
                    modifier = Modifier
                        .weight(trailingWeight)
                        .fillMaxHeight()
                        .swipeAnchoredWing(wingPlacement, trailing = true)
                        .then(if (onRadialClick != null) Modifier.clickable(onClick = onRadialClick) else Modifier)
                        .then(
                            if (highlightRadial) Modifier.border(1.5.dp, highlightColor, endHighlightShape)
                            else Modifier
                        )
                        .padding(end = trailingInset),
                    contentAlignment = if (wingsTogether && leadingWeight > 0.001f) {
                        Alignment.CenterStart
                    } else Alignment.CenterEnd,
                ) {
                    RenderFlashlightWingContent(rightSide, rightIconAnchor, rightProgressAnchor)
                }
            }
            if (wingPlacement == CompactWingPlacement.LEADING) Spacer(modifier = Modifier.width(cutoutSpan))
        }
    }
}

private val BeamHighlightShape = RoundedCornerShape(14.dp)

@Composable
internal fun ExpandedFlashlightAmbientGlow(
    isHorizontal: Boolean,
    modifier: Modifier = Modifier,
) {
    val isFlashlightOn by FlashlightController.isFlashlightOn.collectAsState()
    val torchStrength by FlashlightController.torchStrength.collectAsState()
    val maxStrength by FlashlightController.maxStrength.collectAsState()
    val standardMaxStrength by FlashlightController.standardMaxStrength.collectAsState()
    val glowSpec = computeFlashlightGlowSpec(
        isOn = isFlashlightOn,
        torchStrength = torchStrength,
        standardMaxStrength = standardMaxStrength,
        maxStrength = maxStrength,
    )
    val animatedGlowAlphaState = animateFloatAsState(
        targetValue = glowSpec.alpha,
        animationSpec = LarpMotion.fade(220),
        label = "flashlight_ambient_glow",
    )
    Box(
        modifier = modifier.drawWithCache {
            val glowColor = if (glowSpec.isBoosted) Color(0xFFFFDF9E) else FlashlightWhite
            val origin = if (isHorizontal) {
                Offset(size.width * 0.14f, size.height * 0.5f)
            } else {
                Offset(size.width * 0.5f, size.height * 0.78f)
            }
            val radius = maxOf(size.width, size.height) * 0.95f
            val brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to glowColor,
                    0.55f to glowColor.copy(alpha = 0.35f),
                    1.00f to Color.Transparent,
                ),
                center = origin,
                radius = radius.coerceAtLeast(1f),
            )
            onDrawBehind {
                val alpha = animatedGlowAlphaState.value
                if (alpha > 0.005f) {
                    drawRect(brush = brush, alpha = alpha)
                }
            }
        },
    )
}

/**
 * Unified Dynamic Island Flashlight Card supporting all combinations of:
 * - Beam style: Blurred, Regular, Slider
 * - Orientation: Vertical, Horizontal
 * - Optional radial progress ring around the flashlight toggle button
 */
@Composable
internal fun ExpandedFlashlightContent(
    modifier: Modifier = Modifier,
    topContentInset: Dp = 0.dp,
    onBackgroundClick: (() -> Unit)? = null,
    onBeamClick: (() -> Unit)? = null,
    onButtonClick: (() -> Unit)? = null,
    highlightBeam: Boolean = false,
    highlightButton: Boolean = false,
    iconAnchor: IslandElementAnchor? = null,
    progressAnchor: IslandElementAnchor? = null,
    backgroundShape: Shape = RectangleShape,
    drawAmbientGlow: Boolean = true,
    showHiddenElements: Boolean = false,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val controlActions = LocalIslandControlFeedback.current
    val toggle: () -> Unit = {
        if (controlActions != null) controlActions.toggleFlashlight() else {
            hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
            FlashlightController.toggleFlashlight()
        }
    }
    val currentToggle by rememberUpdatedState(toggle)
    val isFlashlightOn by FlashlightController.isFlashlightOn.collectAsState()
    val torchStrength by FlashlightController.torchStrength.collectAsState()
    val maxStrength by FlashlightController.maxStrength.collectAsState()
    val accentColor = FlashlightWhite
    val highlightColor = MaterialTheme.colorScheme.primary
    val radialEnabled by OverlayPreferences.showExpandedFlashlightOutlineFlow.collectAsState()
    val stepDotsEnabled by OverlayPreferences.showFlashlightStepDotsFlow.collectAsState()
    val showExpandedRadial = radialEnabled || showHiddenElements
    val showStepDots = stepDotsEnabled || showHiddenElements
    val beamStyle by OverlayPreferences.flashlightBeamStyleFlow.collectAsState()
    val orientation by OverlayPreferences.flashlightOrientationFlow.collectAsState()
    val isHorizontal = orientation == OverlayPreferences.FlashlightOrientation.HORIZONTAL
    val isSlider = beamStyle == OverlayPreferences.FlashlightBeamStyle.SLIDER
    val useBlurredBeam = beamStyle == OverlayPreferences.FlashlightBeamStyle.BLURRED &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    val strengthFraction = if (isFlashlightOn) getFlashlightStrengthFraction(torchStrength, maxStrength) else 0f
    var liveBeamFraction by remember {
        val initial = if (maxStrength > 1) {
            (torchStrength.toFloat() / maxStrength).coerceIn(0.05f, 1.0f)
        } else {
            1.0f
        }
        mutableFloatStateOf(initial)
    }
    var isBeamDragging by remember { mutableStateOf(false) }
    LaunchedEffect(torchStrength, maxStrength) {
        if (!isBeamDragging && maxStrength > 1) {
            liveBeamFraction = (torchStrength.toFloat() / maxStrength).coerceIn(0.05f, 1.0f)
        }
    }
    val radialProgress = if (!isFlashlightOn) 0f else if (isSlider) strengthFraction else liveBeamFraction

    val backgroundTapModifier = when {
        onBackgroundClick != null -> Modifier.pointerInput(onBackgroundClick) {
            detectTapGestures(onTap = { onBackgroundClick() })
        }
        !isSlider -> Modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { currentToggle() },
            )
        }
        else -> Modifier
    }

    val handleButtonClick: () -> Unit = {
        toggle()
        onButtonClick?.invoke()
    }

    Box(modifier = modifier.fillMaxSize().then(backgroundTapModifier)) {
        if (drawAmbientGlow) {
            ExpandedFlashlightAmbientGlow(
                isHorizontal = isHorizontal,
                modifier = Modifier.matchParentSize().clip(backgroundShape),
            )
        }
        if (isHorizontal) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (topContentInset > 0.dp) topContentInset else 8.dp,
                        bottom = 8.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isSlider) 8.dp else 4.dp),
            ) {
                FlashlightTorchToggleButton(
                    isFlashlightOn = isFlashlightOn,
                    accentColor = accentColor,
                    inactiveTint = if (isSlider) Color.Gray else Color.White.copy(alpha = 0.40f),
                    showExpandedRadial = showExpandedRadial,
                    progress = radialProgress,
                    buttonSize = 48.dp,
                    iconSize = 28.dp,
                    ringSize = 44.dp,
                    iconRotationDegrees = if (isSlider) 0f else 90f,
                    highlight = highlightButton,
                    highlightColor = highlightColor,
                    contentDescription = if (isFlashlightOn) "Turn off flashlight" else "Turn on flashlight",
                    onClick = handleButtonClick,
                    iconAnchor = iconAnchor,
                    progressAnchor = progressAnchor,
                )
                if (isSlider) {
                    FlashlightSliderControl(
                        horizontal = true,
                        isFlashlightOn = isFlashlightOn,
                        torchStrength = torchStrength,
                        maxStrength = maxStrength,
                        showStepDots = showStepDots,
                        accentColor = accentColor,
                        highlight = highlightBeam,
                        highlightColor = highlightColor,
                        onControlClick = onBeamClick,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    FlashlightBeamControl(
                        horizontal = true,
                        blurred = useBlurredBeam,
                        isFlashlightOn = isFlashlightOn,
                        maxStrength = maxStrength,
                        showStepDots = showStepDots,
                        accentColor = accentColor,
                        intensityFraction = liveBeamFraction,
                        onFractionChange = { liveBeamFraction = it },
                        onDraggingChange = { isBeamDragging = it },
                        highlight = highlightBeam,
                        highlightColor = highlightColor,
                        onBeamClick = onBeamClick,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (topContentInset > 0.dp) topContentInset else 16.dp,
                        bottom = 14.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isSlider) 8.dp else 0.dp),
            ) {
                if (isSlider) {
                    FlashlightSliderControl(
                        horizontal = false,
                        isFlashlightOn = isFlashlightOn,
                        torchStrength = torchStrength,
                        maxStrength = maxStrength,
                        showStepDots = showStepDots,
                        accentColor = accentColor,
                        highlight = highlightBeam,
                        highlightColor = highlightColor,
                        onControlClick = onBeamClick,
                        modifier = Modifier.weight(1f).width(76.dp),
                    )
                } else {
                    FlashlightBeamControl(
                        horizontal = false,
                        blurred = useBlurredBeam,
                        isFlashlightOn = isFlashlightOn,
                        maxStrength = maxStrength,
                        showStepDots = showStepDots,
                        accentColor = accentColor,
                        intensityFraction = liveBeamFraction,
                        onFractionChange = { liveBeamFraction = it },
                        onDraggingChange = { isBeamDragging = it },
                        highlight = highlightBeam,
                        highlightColor = highlightColor,
                        onBeamClick = onBeamClick,
                        modifier = Modifier.weight(1f).width(140.dp),
                    )
                }
                FlashlightTorchToggleButton(
                    isFlashlightOn = isFlashlightOn,
                    accentColor = accentColor,
                    inactiveTint = Color.White.copy(alpha = 0.40f),
                    showExpandedRadial = showExpandedRadial,
                    progress = radialProgress,
                    buttonSize = 44.dp,
                    iconSize = 32.dp,
                    ringSize = 42.dp,
                    iconRotationDegrees = 0f,
                    highlight = highlightButton,
                    highlightColor = highlightColor,
                    contentDescription = if (isFlashlightOn) "Turn Off" else "Turn On",
                    onClick = handleButtonClick,
                    iconAnchor = iconAnchor,
                    progressAnchor = progressAnchor,
                )
            }
        }
    }
}

@Composable
private fun FlashlightTorchToggleButton(
    isFlashlightOn: Boolean,
    accentColor: Color,
    inactiveTint: Color,
    showExpandedRadial: Boolean,
    progress: Float,
    buttonSize: Dp,
    iconSize: Dp,
    ringSize: Dp,
    iconRotationDegrees: Float,
    highlight: Boolean,
    highlightColor: Color,
    contentDescription: String,
    onClick: () -> Unit,
    iconAnchor: IslandElementAnchor?,
    progressAnchor: IslandElementAnchor?,
    modifier: Modifier = Modifier,
) {
    val toggleScale = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(isFlashlightOn) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        toggleScale.animateTo(
            targetValue = 1.18f,
            animationSpec = tween(durationMillis = 80, easing = FastOutSlowInEasing),
        )
        toggleScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.45f,
                stiffness = Spring.StiffnessMedium,
            ),
        )
    }
    val animatedTint by animateIslandColor(
        targetColor = if (isFlashlightOn) accentColor else inactiveTint,
        baseDurationMs = 220,
        label = "flashlight_toggle_tint",
    )
    IconButton(
        shapes = IconButtonDefaults.shapes(),
        onClick = onClick,
        modifier = modifier
            .islandSpringPress(pressedScale = 0.90f)
            .size(buttonSize)
            .then(if (highlight) Modifier.border(1.5.dp, highlightColor, CircleShape) else Modifier),
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = isFlashlightOn,
                transitionSpec = { islandIconSwapTransition(180) },
                label = "flashlight_toggle_icon",
                modifier = Modifier
                    .graphicsLayer {
                        rotationZ = iconRotationDegrees
                        val s = toggleScale.value
                        scaleX = s
                        scaleY = s
                    }
                    .morphingElement(iconAnchor),
            ) { torchOn ->
                Icon(
                    imageVector = if (torchOn) LarpIcons.FlashlightOn else LarpIcons.FlashlightOff,
                    contentDescription = contentDescription,
                    tint = animatedTint,
                    modifier = Modifier.size(if (showExpandedRadial) 22.dp else iconSize),
                )
            }
            if (showExpandedRadial) {
                RadialProgressRing(
                    progress = progress,
                    color = accentColor,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(ringSize).morphingElement(progressAnchor),
                )
            }
        }
    }
}

private fun Modifier.previewTapDetector(onTap: (() -> Unit)?): Modifier =
    if (onTap == null) this
    else pointerInput(onTap) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val startPos = down.position
            var moved = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - startPos).getDistance() > viewConfiguration.touchSlop) {
                    moved = true
                }
                if (!change.pressed) {
                    if (!moved) onTap()
                    break
                }
            }
        }
    }

@Composable
private fun FlashlightSliderControl(
    horizontal: Boolean,
    isFlashlightOn: Boolean,
    torchStrength: Int,
    maxStrength: Int,
    showStepDots: Boolean,
    accentColor: Color,
    highlight: Boolean,
    highlightColor: Color,
    onControlClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val sliderMax = maxStrength.coerceAtLeast(2).toFloat()
    val sliderValue = torchStrength.toFloat().coerceIn(1f, sliderMax)
    val sliderSteps = if (showStepDots) computeFlashlightSliderSteps(maxStrength) else 0
    val sliderState = remember(sliderMax, sliderSteps) {
        SliderState(value = sliderValue, steps = sliderSteps, trackRange = 1f..sliderMax)
    }
    LaunchedEffect(sliderValue, sliderState) {
        if (!sliderState.isDragging) {
            sliderState.value = sliderValue
        }
    }
    val sliderColors = SliderDefaults.colors(
        thumbColor = accentColor,
        activeTrackColor = accentColor,
        inactiveTrackColor = accentColor.copy(alpha = 0.25f),
        activeTickColor = Color.Black.copy(alpha = 0.45f),
        inactiveTickColor = accentColor.copy(alpha = 0.45f),
    )
    var lastSliderLevel by remember { mutableIntStateOf(torchStrength) }
    val onValueChange: (Float) -> Unit = { newValue ->
        sliderState.value = newValue
        val nextLevel = newValue.roundToInt().coerceIn(1, maxStrength.coerceAtLeast(1))
        if (nextLevel != lastSliderLevel) {
            lastSliderLevel = nextLevel
            hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
        }
        FlashlightController.setStrength(nextLevel)
    }
    val onValueChangeFinished: () -> Unit = {
        val level = FlashlightController.torchStrength.value
        FlashlightController.flushStrength(level)
        sliderState.value = level.toFloat().coerceIn(1f, sliderMax)
    }
    val enabled = isFlashlightOn && maxStrength > 1

    Box(
        modifier = modifier
            .then(if (highlight) Modifier.border(1.5.dp, highlightColor, BeamHighlightShape) else Modifier)
            .previewTapDetector(onControlClick)
            .padding(horizontal = if (horizontal) 4.dp else 0.dp, vertical = if (horizontal) 0.dp else 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (horizontal) {
            Slider(
                state = sliderState,
                modifier = Modifier.fillMaxWidth(),
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                enabled = enabled,
                colors = sliderColors,
            )
        } else {
            VerticalSlider(
                state = sliderState,
                modifier = Modifier.fillMaxHeight(),
                enabled = enabled,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                topToBottom = false,
                colors = sliderColors,
            )
        }
    }
}

@Composable
private fun FlashlightBeamControl(
    horizontal: Boolean,
    blurred: Boolean,
    isFlashlightOn: Boolean,
    maxStrength: Int,
    showStepDots: Boolean,
    accentColor: Color,
    intensityFraction: Float,
    onFractionChange: (Float) -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    highlight: Boolean,
    highlightColor: Color,
    onBeamClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val hapticFeedback = LocalHapticFeedback.current
    val controlActions by rememberUpdatedState(LocalIslandControlFeedback.current)
    val currentMaxStrength by rememberUpdatedState(maxStrength)
    val currentIsFlashlightOn by rememberUpdatedState(isFlashlightOn)
    val currentFraction by rememberUpdatedState(intensityFraction)
    val currentOnFractionChange by rememberUpdatedState(onFractionChange)
    val currentOnDraggingChange by rememberUpdatedState(onDraggingChange)
    val beamColor = accentColor

    // Smooth transition for on/off toggle (cone fades in/out); read strictly inside Canvas draw phase
    val onOffProgressState = animateFloatAsState(
        targetValue = if (isFlashlightOn) 1f else 0f,
        animationSpec = LarpMotion.fade(if (isFlashlightOn) 260 else 200),
        label = "anim_on_off",
    )

    var lastHapticStep by remember { mutableIntStateOf((intensityFraction * 4).toInt()) }

    val outerBlurPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.FILL
        }
    }
    val coreBlurPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.FILL
        }
    }
    val composeBeamPath = remember { Path() }
    val nativeBeamPath = remember { AndroidPath() }
    val nativeCorePath = remember { AndroidPath() }
    val outerBlurFilter = remember(density) {
        BlurMaskFilter(with(density) { 14.dp.toPx() }, BlurMaskFilter.Blur.NORMAL)
    }
    val coreBlurFilter = remember(density) {
        BlurMaskFilter(with(density) { 4.dp.toPx() }, BlurMaskFilter.Blur.NORMAL)
    }
    // Cache blur LinearGradient shaders and fallback Brush across identical draw passes
    val shaderCacheKey = remember { FloatArray(5) { Float.NaN } }
    val fallbackBrushHolder = remember { arrayOfNulls<Brush>(1) }

    Box(
        modifier = modifier
            .then(if (highlight) Modifier.border(1.5.dp, highlightColor, BeamHighlightShape) else Modifier)
            .pointerInput(onBeamClick) {
                detectTapGestures(
                    onTap = {
                        if (onBeamClick != null) {
                            onBeamClick()
                        } else {
                            val actions = controlActions
                            if (actions != null) actions.toggleFlashlight() else {
                                hapticFeedback.performIslandHaptic(HapticFeedbackType.LongPress)
                                FlashlightController.toggleFlashlight()
                            }
                        }
                    },
                )
            }
            .pointerInput(horizontal) {
                detectDragGestures(
                    onDragStart = {
                        currentOnDraggingChange(true)
                        if (!currentIsFlashlightOn) {
                            controlActions?.turnFlashlightOn() ?: FlashlightController.turnOn()
                        }
                    },
                    onDragEnd = {
                        currentOnDraggingChange(false)
                        val finalStrength = (currentFraction * currentMaxStrength).roundToInt().coerceIn(1, currentMaxStrength)
                        FlashlightController.flushStrength(finalStrength)
                    },
                    onDragCancel = {
                        currentOnDraggingChange(false)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val deltaFraction = if (horizontal) {
                            dragAmount.x / 180f
                        } else {
                            -dragAmount.y / 150f
                        }
                        val newFraction = (currentFraction + deltaFraction).coerceIn(0.05f, 1.0f)
                        if (abs(newFraction - currentFraction) > 0.005f) {
                            val currentStep = (newFraction * 4).toInt()
                            if (currentStep != lastHapticStep || newFraction >= 0.99f || newFraction <= 0.06f) {
                                lastHapticStep = currentStep
                                hapticFeedback.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                            }
                            currentOnFractionChange(newFraction)
                            val newLevel = (newFraction * currentMaxStrength).roundToInt().coerceIn(1, currentMaxStrength)
                            FlashlightController.setStrength(newLevel)
                        }
                    },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val onOffProgress = onOffProgressState.value
            val fraction = intensityFraction.coerceIn(0.05f, 1.0f)
            val barThickness = 6.dp.toPx()
            val beamBaseSpan = 16.dp.toPx()
            val beamArgb = beamColor.toArgb().toFloat()
            val orientationFlag = if (horizontal) 1f else 0f

            val axisCenter: Float
            val beamOrigin: Float
            val minTravel: Float
            val maxTravel: Float
            val currentSlider: Float
            val endBeamSpan: Float
            if (horizontal) {
                axisCenter = size.height / 2f
                beamOrigin = 4.dp.toPx()
                minTravel = beamOrigin + 18.dp.toPx()
                maxTravel = (size.width - 12.dp.toPx()).coerceAtLeast(minTravel + 1f)
                currentSlider = minTravel + (maxTravel - minTravel) * fraction
                val travelProgress = ((currentSlider - minTravel) / (maxTravel - minTravel)).coerceIn(0f, 1f)
                val maxEndSpan = (size.height - 16.dp.toPx()).coerceAtLeast(24.dp.toPx()).coerceAtMost(72.dp.toPx())
                val minEndSpan = minOf(28.dp.toPx(), maxEndSpan)
                endBeamSpan = minEndSpan + (maxEndSpan - minEndSpan) * travelProgress
            } else {
                axisCenter = size.width / 2f
                beamOrigin = size.height - 4.dp.toPx()
                maxTravel = 10.dp.toPx()
                minTravel = (beamOrigin - 16.dp.toPx()).coerceAtLeast(maxTravel + 1f)
                currentSlider = minTravel - ((minTravel - maxTravel) * fraction)
                val travelProgress = ((minTravel - currentSlider) / (minTravel - maxTravel)).coerceIn(0f, 1f)
                val maxTopWidth = (size.width - 18.dp.toPx()).coerceAtLeast(42.dp.toPx())
                endBeamSpan = (42.dp.toPx() + 68.dp.toPx() * travelProgress).coerceAtMost(maxTopWidth)
            }

            fun populateNativeTrapezoid(path: AndroidPath, baseHalf: Float, endHalf: Float) {
                path.rewind()
                if (horizontal) {
                    path.moveTo(beamOrigin, axisCenter - baseHalf)
                    path.lineTo(currentSlider, axisCenter - endHalf)
                    path.lineTo(currentSlider, axisCenter + endHalf)
                    path.lineTo(beamOrigin, axisCenter + baseHalf)
                } else {
                    path.moveTo(axisCenter - baseHalf, beamOrigin)
                    path.lineTo(axisCenter - endHalf, currentSlider)
                    path.lineTo(axisCenter + endHalf, currentSlider)
                    path.lineTo(axisCenter + baseHalf, beamOrigin)
                }
                path.close()
            }

            val shaderDirty = shaderCacheKey[0] != currentSlider ||
                shaderCacheKey[1] != beamOrigin ||
                shaderCacheKey[2] != onOffProgress ||
                shaderCacheKey[3] != beamArgb ||
                shaderCacheKey[4] != orientationFlag

            fun updateShaderCacheKey() {
                shaderCacheKey[0] = currentSlider
                shaderCacheKey[1] = beamOrigin
                shaderCacheKey[2] = onOffProgress
                shaderCacheKey[3] = beamArgb
                shaderCacheKey[4] = orientationFlag
            }

            if (onOffProgress > 0.002f && blurred) {
                populateNativeTrapezoid(nativeBeamPath, beamBaseSpan / 2f, endBeamSpan / 2f)
                populateNativeTrapezoid(nativeCorePath, beamBaseSpan * 0.45f, (endBeamSpan * 0.62f) / 2f)
                if (shaderDirty) {
                    updateShaderCacheKey()
                    val x0 = if (horizontal) currentSlider else 0f
                    val y0 = if (horizontal) 0f else currentSlider
                    val x1 = if (horizontal) beamOrigin else 0f
                    val y1 = if (horizontal) 0f else beamOrigin
                    outerBlurPaint.maskFilter = outerBlurFilter
                    outerBlurPaint.shader = LinearGradient(
                        x0, y0, x1, y1,
                        beamColor.copy(alpha = 0.72f * onOffProgress).toArgb(),
                        beamColor.copy(alpha = 0.10f * onOffProgress).toArgb(),
                        Shader.TileMode.CLAMP,
                    )
                    coreBlurPaint.maskFilter = coreBlurFilter
                    coreBlurPaint.shader = LinearGradient(
                        x0, y0, x1, y1,
                        beamColor.copy(alpha = 0.34f * onOffProgress).toArgb(),
                        beamColor.copy(alpha = 0.22f * onOffProgress).toArgb(),
                        Shader.TileMode.CLAMP,
                    )
                }
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawPath(nativeBeamPath, outerBlurPaint)
                    canvas.nativeCanvas.drawPath(nativeCorePath, coreBlurPaint)
                }
            } else {
                composeBeamPath.rewind()
                if (horizontal) {
                    composeBeamPath.moveTo(beamOrigin, axisCenter - beamBaseSpan / 2f)
                    composeBeamPath.lineTo(currentSlider, axisCenter - endBeamSpan / 2f)
                    composeBeamPath.lineTo(currentSlider, axisCenter + endBeamSpan / 2f)
                    composeBeamPath.lineTo(beamOrigin, axisCenter + beamBaseSpan / 2f)
                } else {
                    composeBeamPath.moveTo(axisCenter - beamBaseSpan / 2f, beamOrigin)
                    composeBeamPath.lineTo(axisCenter - endBeamSpan / 2f, currentSlider)
                    composeBeamPath.lineTo(axisCenter + endBeamSpan / 2f, currentSlider)
                    composeBeamPath.lineTo(axisCenter + beamBaseSpan / 2f, beamOrigin)
                }
                composeBeamPath.close()

                if (onOffProgress > 0.002f) {
                    if (fallbackBrushHolder[0] == null || shaderDirty) {
                        updateShaderCacheKey()
                        fallbackBrushHolder[0] = if (horizontal) {
                            Brush.horizontalGradient(
                                colors = listOf(
                                    beamColor.copy(alpha = 0.12f * onOffProgress),
                                    beamColor.copy(alpha = 0.45f * onOffProgress),
                                    beamColor.copy(alpha = 0.85f * onOffProgress),
                                ),
                                startX = beamOrigin,
                                endX = currentSlider,
                            )
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    beamColor.copy(alpha = 0.85f * onOffProgress),
                                    beamColor.copy(alpha = 0.45f * onOffProgress),
                                    beamColor.copy(alpha = 0.12f * onOffProgress),
                                ),
                                startY = currentSlider,
                                endY = beamOrigin,
                            )
                        }
                    }
                    drawPath(path = composeBeamPath, brush = fallbackBrushHolder[0]!!)
                } else {
                    drawPath(path = composeBeamPath, color = Color.White.copy(alpha = 0.04f))
                }
            }

            // Discrete brightness notch ticks along the travel range with proximity bloom near handle
            val tickCount = if (showStepDots) computeFlashlightSliderSteps(maxStrength) else 0
            if (tickCount > 0) {
                val tickRadius = 1.6.dp.toPx()
                for (i in 1..tickCount) {
                    val t = i.toFloat() / (tickCount + 1)
                    val tickPos = minTravel + (maxTravel - minTravel) * t
                    val lit = isFlashlightOn && if (horizontal) tickPos <= currentSlider else tickPos >= currentSlider
                    val bloom = computeStepDotBloomFactor(
                        tickFraction = t,
                        activeFraction = fraction,
                        isFlashlightOn = isFlashlightOn,
                    )
                    val center = if (horizontal) Offset(tickPos, axisCenter) else Offset(axisCenter, tickPos)
                    if (bloom > 1.3f && onOffProgress > 0.05f) {
                        drawCircle(
                            color = beamColor.copy(alpha = 0.34f * onOffProgress),
                            radius = tickRadius * bloom * 1.9f,
                            center = center,
                        )
                    }
                    val dotColor = when {
                        bloom > 1.3f -> Color.White.copy(alpha = 0.90f)
                        lit -> Color.Black.copy(alpha = 0.28f)
                        else -> Color.White.copy(alpha = 0.22f)
                    }
                    drawCircle(
                        color = dotColor,
                        radius = tickRadius * bloom,
                        center = center,
                    )
                }
            }

            // Pill handle at the end of the beam
            val sliderColor = if (isFlashlightOn) beamColor else Color.White.copy(alpha = 0.35f)
            drawRoundRect(
                color = sliderColor,
                topLeft = if (horizontal) {
                    Offset(currentSlider - barThickness / 2f, axisCenter - endBeamSpan / 2f)
                } else {
                    Offset(axisCenter - endBeamSpan / 2f, currentSlider - barThickness / 2f)
                },
                size = if (horizontal) Size(barThickness, endBeamSpan) else Size(endBeamSpan, barThickness),
                cornerRadius = CornerRadius(barThickness / 2f, barThickness / 2f),
            )
        }
    }
}
