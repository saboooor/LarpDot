@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.overlay

import ca.saboor.larpdot.service.HotspotUsage

import ca.saboor.larpdot.service.SystemEventManager

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.notification.EarbudBatteryLevels
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.ActivityMuteStore
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.BatteryStatusFormatter
import ca.saboor.larpdot.ui.components.RollingCounterText
import ca.saboor.larpdot.ui.components.RollingText
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal enum class ActivitySemanticActionRole {
    POSITIVE,
    DESTRUCTIVE,
    NEUTRAL,
}

internal fun classifyActivityActionRole(
    kind: NotificationActivityKind,
    actionTitle: String,
): ActivitySemanticActionRole {
    val t = actionTitle.trim().lowercase()
    if (t.isEmpty()) return ActivitySemanticActionRole.NEUTRAL
    return when (kind) {
        NotificationActivityKind.CALL -> when {
            t.contains("answer") || t.contains("accept") || t.contains("pick up") || t.contains("join") ->
                ActivitySemanticActionRole.POSITIVE
            t.contains("decline") || t.contains("reject") || t.contains("hang up") ||
                t.contains("end") || t.contains("dismiss") || t.contains("leave") ->
                ActivitySemanticActionRole.DESTRUCTIVE
            else -> ActivitySemanticActionRole.NEUTRAL
        }
        NotificationActivityKind.NAVIGATION -> when {
            t.contains("end") || t.contains("exit") || t.contains("stop") || t.contains("cancel") ->
                ActivitySemanticActionRole.DESTRUCTIVE
            else -> ActivitySemanticActionRole.NEUTRAL
        }
        NotificationActivityKind.TIMER -> when {
            t.contains("stop") || t.contains("dismiss") || t.contains("delete") || t.contains("cancel") ->
                ActivitySemanticActionRole.DESTRUCTIVE
            t.contains("resume") || t.contains("start") || t.contains("pause") ->
                ActivitySemanticActionRole.POSITIVE
            else -> ActivitySemanticActionRole.NEUTRAL
        }
        NotificationActivityKind.SCREEN_RECORDING -> when {
            t.contains("stop") || t.contains("disconnect") || t.contains("end") || t.contains("cancel") ->
                ActivitySemanticActionRole.DESTRUCTIVE
            t.contains("pause") || t.contains("resume") ->
                ActivitySemanticActionRole.POSITIVE
            else -> ActivitySemanticActionRole.NEUTRAL
        }
        else -> ActivitySemanticActionRole.NEUTRAL
    }
}

@Composable
internal fun semanticActionButtonColors(
    kind: NotificationActivityKind,
    actionTitle: String,
    defaultColors: ButtonColors,
    accentColor: Color,
): ButtonColors = when (classifyActivityActionRole(kind, actionTitle)) {
    ActivitySemanticActionRole.POSITIVE -> {
        val bg = if (kind == NotificationActivityKind.CALL) Color(0xFF2E9E5B) else accentColor
        ButtonDefaults.buttonColors(containerColor = bg, contentColor = Color.White)
    }
    ActivitySemanticActionRole.DESTRUCTIVE -> ButtonDefaults.buttonColors(
        containerColor = Color(0xFFD9383A),
        contentColor = Color.White,
    )
    ActivitySemanticActionRole.NEUTRAL -> defaultColors
}

/** Subtle directional & radial ambient tint so expanded activity cards share Music's visual depth. */
@Composable
internal fun ExpandedActivityAmbientGlow(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.drawWithCache {
            val topGlow = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to accentColor.copy(alpha = 0.28f),
                    0.55f to accentColor.copy(alpha = 0.10f),
                    1.00f to Color.Transparent,
                ),
                center = Offset(size.width * 0.18f, size.height * 0.12f),
                radius = maxOf(size.width, size.height) * 0.92f,
            )
            val bottomGlow = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.50f to Color.Transparent,
                    1.00f to accentColor.copy(alpha = 0.16f),
                ),
            )
            onDrawBehind {
                drawRect(topGlow)
                drawRect(bottomGlow)
            }
        },
    )
}

@Composable
internal fun ActivityMetaPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = Color.White.copy(alpha = 0.88f),
    containerColor: Color = Color.White.copy(alpha = 0.12f),
    onClick: (() -> Unit)? = null,
) {
    val animatedTint by animateIslandColor(tint, baseDurationMs = 220, label = "meta_pill_tint")
    val animatedContainer by animateIslandColor(containerColor, baseDurationMs = 220, label = "meta_pill_container")
    Row(
        modifier = modifier.islandSpread()
            .islandSpringPress(enabled = onClick != null, pressedScale = 0.94f)
            .clip(RoundedCornerShape(50))
            .background(animatedContainer)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = animatedTint,
                modifier = Modifier.size(13.dp),
            )
        }
        RollingText(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = animatedTint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoOdometer = true,
        )
    }
}

internal data class NavigationTripMetrics(
    val remainingTime: String?,
    val distance: String?,
    val arrivalTime: String?,
) {
    val hasAny: Boolean get() = remainingTime != null || distance != null || arrivalTime != null
}

private val NAV_METRIC_DURATION_REGEX = Regex(
    """\b(\d+\s*(?:hr|hrs|h)\s*\d*\s*(?:min|m)?|\d+\s*(?:min|mins|m))\b""",
    RegexOption.IGNORE_CASE,
)
private val NAV_METRIC_DISTANCE_REGEX = Regex(
    """\b(\d+(?:\.\d+)?\s*(?:km|mi|m|ft|yd))\b""",
    RegexOption.IGNORE_CASE,
)
private val NAV_METRIC_ARRIVAL_REGEX = Regex(
    """\b(\d{1,2}:\d{2}\s*(?:AM|PM|am|pm)?)\b""",
)

internal fun parseNavigationTripMetrics(
    title: String,
    text: String?,
    primaryEta: String?,
): NavigationTripMetrics {
    val combined = listOfNotNull(primaryEta, text, title).joinToString(" • ")
    val remaining = primaryEta?.takeIf { NAV_METRIC_DURATION_REGEX.containsMatchIn(it) }
        ?: NAV_METRIC_DURATION_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()
    val distance = NAV_METRIC_DISTANCE_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()
    val arrival = NAV_METRIC_ARRIVAL_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()
    return NavigationTripMetrics(
        remainingTime = remaining,
        distance = distance,
        arrivalTime = arrival,
    )
}

@Composable
internal fun ExpandedNavigationStrip(
    metrics: NavigationTripMetrics,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    if (!metrics.hasAny) return
    Row(
        modifier = modifier.islandSpread()
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            metrics.remainingTime?.let { remaining ->
                NavigationMetricColumn(label = "ETA", value = remaining, valueColor = accentColor)
            }
            metrics.distance?.let { dist ->
                NavigationMetricColumn(label = "DISTANCE", value = dist, valueColor = Color.White)
            }
            metrics.arrivalTime?.let { eta ->
                NavigationMetricColumn(label = "ARRIVAL", value = eta, valueColor = Color.White.copy(alpha = 0.88f))
            }
        }
    }
}

@Composable
private fun NavigationMetricColumn(
    label: String,
    value: String,
    valueColor: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                lineHeight = 11.sp,
                letterSpacing = 0.5.sp,
            ),
            color = Color.White.copy(alpha = 0.52f),
            maxLines = 1,
        )
        RollingText(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoOdometer = true,
        )
    }
}

internal data class BatteryStatPill(
    val text: String,
    val icon: ImageVector? = null,
    val isWarning: Boolean = false,
)

internal fun buildBatteryStatPills(activity: NotificationActivityInfo): List<BatteryStatPill> = buildList {
    activity.batteryWatts?.takeIf { it >= 1f }?.let { watts ->
        add(BatteryStatPill(text = "${watts.roundToInt()}W", icon = LarpIcons.BatteryChargingFull))
    }
    activity.batteryTimeRemainingMs?.takeIf { it >= 60_000L }?.let { remainingMs ->
        val totalMinutes = (remainingMs / 60_000L).toInt()
        val formatted = when {
            totalMinutes >= 60 -> {
                val hours = totalMinutes / 60
                val mins = totalMinutes % 60
                if (mins > 0) "${hours}h ${mins}m left" else "${hours}h left"
            }
            else -> "$totalMinutes min left"
        }
        add(BatteryStatPill(text = formatted, icon = LarpIcons.Timer))
    }
    activity.batteryTempC?.takeIf { it in 5f..70f }?.let { tempC ->
        val warm = BatteryStatusFormatter.isBatteryWarm(tempC)
        add(
            BatteryStatPill(
                text = "${tempC.roundToInt()}°C",
                icon = LarpIcons.Thermostat,
                isWarning = warm,
            ),
        )
    }
    activity.batteryChargeLimitPercent?.takeIf { it in 50..99 }?.let { limit ->
        add(BatteryStatPill(text = "Limit $limit%"))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExpandedBatteryDashboard(
    activity: NotificationActivityInfo,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val isCharging = activity.kind == NotificationActivityKind.BATTERY_CHARGING
    val fraction = (activity.progressFraction ?: 0f).coerceIn(0f, 1f)
    val limitFraction = activity.batteryChargeLimitPercent
        ?.takeIf { it in 50..99 }
        ?.let { it / 100f }
    val shimmerProgressState = if (isCharging && !LocalIslandReducedMotion.current) {
        val transition = rememberInfiniteTransition(label = "battery_shimmer")
        transition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "battery_shimmer_pos",
        )
    } else null

    val statPills = remember(
        activity.batteryWatts,
        activity.batteryTimeRemainingMs,
        activity.batteryTempC,
        activity.batteryChargeLimitPercent,
    ) { buildBatteryStatPills(activity) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp).islandSpread()
                .drawWithCache {
                    val barH = 10.dp.toPx()
                    val barTop = (size.height - barH) / 2f
                    val corner = CornerRadius(barH / 2f, barH / 2f)
                    val trackColor = Color.White.copy(alpha = 0.14f)
                    val fillWidth = (size.width * fraction).coerceAtLeast(if (fraction > 0f) barH else 0f)
                    val fillBrush = if (fillWidth > 0f) {
                        Brush.horizontalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.80f), accentColor),
                            startX = 0f,
                            endX = fillWidth,
                        )
                    } else null
                    val bandWidth = size.width * 0.28f
                    val shimmerBrush = if (isCharging && fillWidth > 0f && bandWidth > 0f) {
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.42f),
                                Color.Transparent,
                            ),
                            startX = 0f,
                            endX = bandWidth,
                        )
                    } else null
                    val fillClipPath = if (shimmerBrush != null) {
                        Path().apply {
                            addRoundRect(
                                RoundRect(
                                    left = 0f,
                                    top = barTop,
                                    right = fillWidth,
                                    bottom = barTop + barH,
                                    cornerRadius = corner,
                                ),
                            )
                        }
                    } else null
                    val tickX = limitFraction?.let {
                        (size.width * it).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
                    }
                    val tickStroke = 2.dp.toPx()
                    onDrawBehind {
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(0f, barTop),
                            size = Size(size.width, barH),
                            cornerRadius = corner,
                        )
                        if (fillBrush != null) {
                            drawRoundRect(
                                brush = fillBrush,
                                topLeft = Offset(0f, barTop),
                                size = Size(fillWidth, barH),
                                cornerRadius = corner,
                            )
                            val shimmerProgress = shimmerProgressState?.value ?: -1f
                            if (shimmerBrush != null && fillClipPath != null && shimmerProgress in 0f..1.2f) {
                                val bandLeft = shimmerProgress * fillWidth - bandWidth / 2f
                                clipPath(fillClipPath) {
                                    translate(left = bandLeft) {
                                        drawRect(
                                            brush = shimmerBrush,
                                            topLeft = Offset(0f, barTop),
                                            size = Size(bandWidth, barH),
                                        )
                                    }
                                }
                            }
                        }
                        if (tickX != null) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.92f),
                                start = Offset(tickX, 0f),
                                end = Offset(tickX, size.height),
                                strokeWidth = tickStroke,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                },
        )

        if (statPills.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                statPills.forEach { pill ->
                    val pillColor = if (pill.isWarning) Color(0xFFFFB74D) else Color.White.copy(alpha = 0.90f)
                    val pillBg = if (pill.isWarning) Color(0xFFFF9800).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.11f)
                    ActivityMetaPill(
                        text = pill.text,
                        icon = pill.icon,
                        tint = pillColor,
                        containerColor = pillBg,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ExpandedBluetoothPodsSection(
    activity: NotificationActivityInfo,
    accentColor: Color,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val levels = activity.earbudBatteryLevels
    val hasAnyPod = levels != null && (levels.left != null || levels.right != null || levels.case != null)
    val codec = activity.bluetoothCodec?.trim()?.takeIf { it.isNotEmpty() }
    val deviceType = activity.bluetoothDeviceType?.trim()?.takeIf { it.isNotEmpty() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (levels != null && hasAnyPod) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (levels.left != null) {
                    EarbudPodTile(
                        label = "L",
                        percent = levels.left,
                        charging = levels.leftCharging,
                        icon = LarpIcons.LeftEarbud,
                        accentColor = accentColor,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (levels.case != null) {
                    EarbudPodTile(
                        label = "Case",
                        percent = levels.case,
                        charging = levels.caseCharging,
                        icon = LarpIcons.BatteryChargingFull,
                        accentColor = accentColor,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (levels.right != null) {
                    EarbudPodTile(
                        label = "R",
                        percent = levels.right,
                        charging = levels.rightCharging,
                        icon = LarpIcons.RightEarbud,
                        accentColor = accentColor,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (codec != null) {
                ActivityMetaPill(
                    text = codec,
                    icon = LarpIcons.GraphicEq,
                    tint = accentColor,
                    containerColor = accentColor.copy(alpha = 0.20f),
                )
            }
            if (deviceType != null) {
                ActivityMetaPill(
                    text = deviceType,
                    icon = LarpIcons.BluetoothConnected,
                )
            }
            Spacer(Modifier.weight(1f))
            if (LocalAmbientTime.current == null) ActivityMetaPill(
                text = "Output",
                icon = LarpIcons.Speaker,
                tint = Color.White,
                containerColor = Color.White.copy(alpha = 0.16f),
                onClick = if (preview) null else ({
                    haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                    AudioOutputTracker.openOutputSwitcher(context)
                }),
            )
        }
    }
}

@Composable
private fun EarbudPodTile(
    label: String,
    percent: Int,
    charging: Boolean,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val targetRingColor = if (charging) {
        Color(0xFF4CAF50)
    } else {
        batteryGaugeColor(NotificationActivityKind.BLUETOOTH, percent, accentColor)
    }
    val ringColor by animateIslandColor(targetRingColor, baseDurationMs = 280, label = "earbud_ring_color")
    val animatedFractionState = animateFloatAsState(
        targetValue = percent.coerceIn(0, 100) / 100f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessLow,
        ),
        label = "earbud_ring_sweep",
    )
    val chargingPulseState = if (charging && !LocalIslandReducedMotion.current) {
        val pulseTransition = rememberInfiniteTransition(label = "earbud_charging_pulse")
        pulseTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "earbud_charging_bolt",
        )
    } else null
    Column(
        modifier = modifier.islandSpread()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Spacer(
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val ringStroke = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                        val trackColor = Color.White.copy(alpha = 0.16f)
                        onDrawBehind {
                            val sweep = 360f * animatedFractionState.value
                            drawArc(
                                color = trackColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = ringStroke,
                            )
                            drawArc(
                                color = ringColor,
                                startAngle = -90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                style = ringStroke,
                            )
                        }
                    },
            )
            Icon(
                imageVector = if (charging) LarpIcons.BatteryChargingFull else icon,
                contentDescription = null,
                tint = if (charging) Color(0xFF69F0AE) else Color.White.copy(alpha = 0.90f),
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer {
                        val p = chargingPulseState?.value
                        if (p != null) {
                            val s = 0.92f + 0.16f * p
                            scaleX = s
                            scaleY = s
                            alpha = 0.68f + 0.32f * p
                        }
                    },
            )
        }
        RollingCounterText(
            text = "$percent%",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = Color.White,
            shrinkPercentSymbol = true,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = Color.White.copy(alpha = 0.58f),
            maxLines = 1,
        )
    }
}

@Composable
internal fun ExpandedCallControlsSection(
    accentColor: Color,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val am = remember(context, preview) {
        if (preview) null else context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var isMuted by remember(am) { mutableStateOf(runCatching { am?.isMicrophoneMute == true }.getOrDefault(false)) }
    var isSpeaker by remember(am) {
        mutableStateOf(
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am?.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } else {
                    @Suppress("DEPRECATION")
                    am?.isSpeakerphoneOn == true
                }
            }.getOrDefault(false),
        )
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActivityMetaPill(
            text = if (isMuted) "Muted" else "Mute",
            icon = if (isMuted) LarpIcons.VolumeOff else LarpIcons.Mic,
            tint = if (isMuted) Color.Black else Color.White,
            containerColor = if (isMuted) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.14f),
            onClick = {
                haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                if (preview) isMuted = !isMuted
                else SystemEventManager.toggleCallMute(context)?.let { isMuted = it }
            },
            modifier = Modifier.weight(1f),
        )
        ActivityMetaPill(
            text = if (isSpeaker) "Speaker On" else "Speaker",
            icon = LarpIcons.VolumeUp,
            tint = if (isSpeaker) Color.Black else Color.White,
            containerColor = if (isSpeaker) accentColor else Color.White.copy(alpha = 0.14f),
            onClick = {
                haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                if (preview) isSpeaker = !isSpeaker
                else SystemEventManager.toggleCallSpeaker(context)?.let { isSpeaker = it }
            },
            modifier = Modifier.weight(1f),
        )
        ActivityMetaPill(
            text = "Audio",
            icon = LarpIcons.BluetoothAudio,
            tint = Color.White,
            containerColor = Color.White.copy(alpha = 0.14f),
            onClick = if (preview) null else ({
                haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                AudioOutputTracker.openOutputSwitcher(context)
            }),
        )
    }
}

/** Pulsing ring drawn behind the caller avatar/icon on active or incoming calls. */
@Composable
internal fun CallAvatarPulseRing(
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val pulseState = if (!LocalIslandReducedMotion.current) {
        val transition = rememberInfiniteTransition(label = "call_avatar_pulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "call_avatar_ring",
        )
    } else null
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val baseRadius = size.minDimension * 0.44f
                    val maxRadius = size.minDimension * 0.54f
                    val ringStroke = Stroke(width = 2.dp.toPx())
                    onDrawBehind {
                        val pulse = pulseState?.value ?: 0f
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - pulse) * 0.55f),
                            radius = baseRadius + (maxRadius - baseRadius) * pulse,
                            style = ringStroke,
                        )
                    }
                },
        )
        content()
    }
}

@Composable
private fun rememberChronometerNow(baseElapsedRealtime: Long): Long {
    LocalAmbientTime.current?.let { return it }
    var now by remember(baseElapsedRealtime) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(baseElapsedRealtime) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(500L)
        }
    }
    return now
}

/** Live ticking tabular-numeral readout for calls & active clock timer notifications. */
@Composable
internal fun rememberLiveChronometerText(
    baseElapsedRealtime: Long?,
    countsDown: Boolean,
): String? {
    if (baseElapsedRealtime == null) return null
    val now = rememberChronometerNow(baseElapsedRealtime)
    val deltaMs = if (countsDown) {
        (baseElapsedRealtime - now).coerceAtLeast(0L)
    } else {
        (now - baseElapsedRealtime).coerceAtLeast(0L)
    }
    return formatChronometerDuration(deltaMs)
}

@Composable
internal fun rememberIsTimerUrgent(
    baseElapsedRealtime: Long?,
    countsDown: Boolean,
): Boolean {
    if (!countsDown || baseElapsedRealtime == null) return false
    val now = rememberChronometerNow(baseElapsedRealtime)
    return isTimerUrgent(baseElapsedRealtime, countsDown = true, nowElapsedRealtime = now)
}

internal fun formatChronometerDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L).toInt()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}

@Composable
internal fun ExpandedExpressiveProgressSection(
    progressFraction: Float?,
    indeterminate: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalIslandReducedMotion.current
    Row(
        modifier = modifier.fillMaxWidth().islandSpread(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val progress = progressFraction?.coerceIn(0f, 1f)?.takeUnless { indeterminate }
        when {
            reducedMotion -> LinearProgressIndicator(
                progress = { progress ?: 0f },
                modifier = Modifier.weight(1f),
                color = accentColor,
                trackColor = Color.White.copy(alpha = 0.20f),
            )
            progress == null -> LinearWavyProgressIndicator(
                modifier = Modifier.weight(1f),
                color = accentColor,
                trackColor = Color.White.copy(alpha = 0.20f),
            )
            else -> LinearWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.weight(1f),
                color = accentColor,
                trackColor = Color.White.copy(alpha = 0.20f),
            )
        }
        if (progress != null || reducedMotion) {
            Text(
                text = if (progress == null) "In progress" else "${(progress * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = accentColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun ExpandedDndSection(
    activity: NotificationActivityInfo,
    accentColor: Color,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val activityActive = activity.isDndActive || !activity.title.contains("Off", ignoreCase = true)
    var previewActive by remember(activity.key, activityActive) { mutableStateOf(activityActive) }
    val isActive = if (preview) previewActive else activityActive
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = {
                haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                if (preview) previewActive = !isActive
                else SystemEventManager.setDoNotDisturbActive(context, !isActive)
            },
            shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(50)),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isActive) Color.White.copy(alpha = 0.92f) else accentColor,
                contentColor = if (isActive) Color.Black else Color.White,
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier
                .weight(1f).islandSpread()
                .islandSpringPress(pressedScale = 0.94f)
                .heightIn(min = 38.dp),
        ) {
            Icon(LarpIcons.DoNotDisturbOn, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (isActive) "Turn Off" else "Turn On",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Button(
            onClick = {
                haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                SystemEventManager.openDoNotDisturbSettings(context)
            },
            enabled = !preview,
            shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(50)),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White.copy(alpha = 0.14f),
                contentColor = Color.White,
                disabledContainerColor = Color.White.copy(alpha = 0.14f),
                disabledContentColor = Color.White,
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier.islandSpread()
                .islandSpringPress(pressedScale = 0.94f)
                .heightIn(min = 38.dp),
        ) {
            Icon(LarpIcons.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text("Settings", maxLines = 1)
        }
    }
}

@Composable
internal fun ExpandedSystemStatusSection(
    activity: NotificationActivityInfo,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val (categoryLabel, categoryIcon, thermalLevel) = remember(activity.key, activity.title) {
        when (activity.key) {
            "system_status_vpn" -> Triple("VPN Active", LarpIcons.Security, null)
            "system_status_airplane" -> Triple("Airplane", LarpIcons.AirplanemodeActive, null)
            SystemEventManager.SYSTEM_STATUS_HOTSPOT_KEY -> Triple("Hotspot", LarpIcons.WifiTethering, null)
            "system_status_display" -> Triple("Display", LarpIcons.Tv, null)
            "system_status_usb", "system_status_usb_mode" -> Triple("USB", LarpIcons.Usb, null)
            "system_status_thermal" -> {
                val lvl = when {
                    activity.title.contains("Emergency", ignoreCase = true) -> 1.0f
                    activity.title.contains("Overheating", ignoreCase = true) -> 0.78f
                    else -> 0.55f
                }
                Triple("Thermal", LarpIcons.Thermostat, lvl)
            }
            else -> Triple("System", LarpIcons.Info, null)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (thermalLevel != null) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp).islandSpread()
                    .drawWithCache {
                        val r = CornerRadius(size.height / 2f, size.height / 2f)
                        val trackColor = Color.White.copy(alpha = 0.14f)
                        val fillBrush = Brush.horizontalGradient(
                            colors = listOf(Color(0xFFFFB74D), Color(0xFFFF5252)),
                        )
                        val fillSize = Size(size.width * thermalLevel, size.height)
                        onDrawBehind {
                            drawRoundRect(color = trackColor, size = size, cornerRadius = r)
                            drawRoundRect(brush = fillBrush, size = fillSize, cornerRadius = r)
                        }
                    },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActivityMetaPill(
                text = if (activity.key == SystemEventManager.SYSTEM_STATUS_HOTSPOT_KEY) HotspotUsage.summary.collectAsState().value ?: categoryLabel else categoryLabel,
                icon = categoryIcon,
                tint = accentColor,
                containerColor = accentColor.copy(alpha = 0.20f),
            )
            Spacer(Modifier.weight(1f))
            if (LocalAmbientTime.current == null) ActivityMetaPill(
                text = "Manage",
                icon = LarpIcons.Settings,
                tint = Color.White,
                containerColor = Color.White.copy(alpha = 0.16f),
                onClick = {
                    haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                    SystemEventManager.openSystemStatusSettings(context, activity.key)
                },
            )
        }
    }
}

@Composable
internal fun ExpandedScreenRecordingSection(
    activity: NotificationActivityInfo,
    modifier: Modifier = Modifier,
) {
    val combined = remember(activity.title, activity.text) {
        "${activity.title} ${activity.text.orEmpty()}".lowercase()
    }
    val isCasting = combined.contains("cast") || combined.contains("mirror") || combined.contains("sharing")
    val liveRed = Color(0xFFFF453A)
    val pulseAlpha = if (!LocalIslandReducedMotion.current) {
        val pulseTransition = rememberInfiniteTransition(label = "screen_rec_pulse")
        pulseTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "screen_rec_dot",
        )
    } else null

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.islandSpread()
                .clip(RoundedCornerShape(50))
                .background(liveRed.copy(alpha = 0.18f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Spacer(
                modifier = Modifier
                    .size(8.dp)
                    .drawWithCache {
                        onDrawBehind {
                            drawCircle(color = liveRed.copy(alpha = pulseAlpha?.value ?: 1f))
                        }
                    },
            )
            Text(
                text = if (isCasting) "CASTING" else "RECORDING",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = liveRed,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExpandedQuickReplySection(
    activity: NotificationActivityInfo,
    accentColor: Color,
    onRequestKeyboardFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val controlActions = LocalIslandControlFeedback.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val replyAction = activity.replyAction ?: return
    var replyDraft by remember(activity.key) { mutableStateOf("") }
    var isComposing by remember(activity.key) { mutableStateOf(false) }
    var sentFeedback by remember(activity.key) { mutableStateOf<String?>(null) }

    DisposableEffect(isComposing) {
        if (isComposing) onRequestKeyboardFocus(true)
        onDispose {
            if (isComposing) onRequestKeyboardFocus(false)
        }
    }

    fun submitReply(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
        if (NotificationActivityState.sendQuickReply(context, replyAction, clean)) {
            sentFeedback = clean
            replyDraft = ""
            isComposing = false
            onRequestKeyboardFocus(false)
        } else controlActions?.replyFailed()
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (activity.recentMessages.size > 1) {
            Column(
                modifier = Modifier.islandSpread()
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                activity.recentMessages.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (activity.smartReplies.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                activity.smartReplies.forEach { suggestion ->
                    val isSent = sentFeedback == suggestion
                    ActivityMetaPill(
                        text = if (isSent) "Sent" else suggestion,
                        icon = if (isSent) LarpIcons.Check else null,
                        tint = if (isSent) Color(0xFF66BB6A) else Color.White,
                        containerColor = if (isSent) Color(0xFF66BB6A).copy(alpha = 0.22f) else accentColor.copy(alpha = 0.22f),
                        onClick = { submitReply(suggestion) },
                    )
                }
            }
        }

        if (isComposing) {
            Row(
                modifier = Modifier.islandSpread()
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicTextField(
                    value = replyDraft,
                    onValueChange = { replyDraft = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                    cursorBrush = SolidColor(accentColor),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitReply(replyDraft) }),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            if (replyDraft.isEmpty()) {
                                Text(
                                    text = "${replyAction.label}…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.55f),
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .islandSpringPress(enabled = replyDraft.isNotBlank(), pressedScale = 0.90f)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (replyDraft.isNotBlank()) accentColor else Color.White.copy(alpha = 0.14f))
                        .clickable(enabled = replyDraft.isNotBlank()) { submitReply(replyDraft) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = LarpIcons.ArrowForwardIos,
                        contentDescription = "Send reply",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActivityMetaPill(
                    text = sentFeedback?.let { "Replied • Send another" } ?: replyAction.label,
                    icon = LarpIcons.ChatBubble,
                    tint = Color.White,
                    containerColor = Color.White.copy(alpha = 0.15f),
                    onClick = {
                        haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                        isComposing = true
                    },
                )
            }
        }
    }
}

internal val expandedActivityMuteOptionHeight = 32.dp
internal val expandedActivityMuteOptionSpacing = 6.dp

@Composable
internal fun ExpandedActivityMuteOptions(
    activity: NotificationActivityInfo,
    onCancel: () -> Unit,
    onDismissed: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val optionModifier = Modifier.heightIn(min = expandedActivityMuteOptionHeight)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(expandedActivityMuteOptionSpacing),
        horizontalAlignment = Alignment.End,
    ) {
        ActivityMetaPill(
            text = "Snooze 1h",
            modifier = optionModifier,
            icon = LarpIcons.Timer,
            tint = Color.White,
            containerColor = Color.White.copy(alpha = 0.16f),
            onClick = {
                haptic.performIslandHaptic(HapticFeedbackType.LongPress)
                ActivityMuteStore.snoozeActivity(activity.key)
                onDismissed()
            },
        )
        if (!activity.channelId.isNullOrBlank()) {
            ActivityMetaPill(
                text = "Mute channel",
                modifier = optionModifier,
                icon = LarpIcons.Block,
                tint = Color(0xFFFF8A80),
                containerColor = Color(0xFFD9383A).copy(alpha = 0.24f),
                onClick = {
                    haptic.performIslandHaptic(HapticFeedbackType.LongPress)
                    ActivityMuteStore.muteChannel(context, activity.packageName, activity.channelId)
                    onDismissed()
                },
            )
        }
        ActivityMetaPill(
            text = "Cancel",
            modifier = optionModifier,
            tint = Color.White.copy(alpha = 0.65f),
            containerColor = Color.White.copy(alpha = 0.08f),
            onClick = onCancel,
        )
    }
}
