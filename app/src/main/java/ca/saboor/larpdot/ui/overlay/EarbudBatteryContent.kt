package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.notification.EarbudBatteryLevels
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.ui.theme.LarpIcons

private val earbudPairGap = 8.dp
internal val secondaryEarbudRingGap = 2.dp

internal fun expandedEarbudPairSize(diameter: Dp, stacked: Boolean): DpSize =
    if (stacked) DpSize(diameter, diameter * 2 + earbudPairGap)
    else DpSize(diameter * 2 + earbudPairGap, diameter)

@Composable
internal fun CompactEarbudBatteryContent(
    levels: EarbudBatteryLevels,
    thickness: Dp,
    centerGap: Dp,
    isLandscape: Boolean,
    modifier: Modifier = Modifier,
    trailingWingFraction: Float = 0.5f,
    leftAnchor: IslandElementAnchor? = null,
    rightAnchor: IslandElementAnchor? = null,
    announcement: CompactAnnouncementText? = null,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    wingGap: Dp = 0.dp,
) {
    val diameter = compactBatteryRingDiameter(thickness)
    if (announcement != null) {
        val wingExtent = diameter + compactEndInset(thickness, diameter)
        SecondaryAnnouncementWings(
            announcement, MaterialTheme.colorScheme.primary, isLandscape, wingExtent, wingExtent,
            leading = {
                CompactEarbudBattery(levels.left, left = true, charging = levels.leftCharging, diameter = diameter, modifier = Modifier.morphingElement(leftAnchor))
            },
            trailing = {
                CompactEarbudBattery(levels.right, left = false, charging = levels.rightCharging, diameter = diameter, modifier = Modifier.morphingElement(rightAnchor))
            },
        )
        return
    }
    val inset = compactEndInset(thickness, diameter)
    val wingsTogether = wingPlacement != CompactWingPlacement.SPLIT
    val leadingWeight = if (isLandscape && !wingsTogether) 1f else (1f - trailingWingFraction).coerceIn(0f, 1f)
    val trailingWeight = if (isLandscape && !wingsTogether) 1f else trailingWingFraction.coerceIn(0f, 1f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier
                .then(if (isLandscape) Modifier.verticalActivityLabel() else Modifier)
                .fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (wingPlacement == CompactWingPlacement.TRAILING) Spacer(Modifier.width(centerGap))
            if (leadingWeight > 0.001f) {
                Box(
                    Modifier.weight(leadingWeight)
                        .swipeAnchoredWing(wingPlacement, trailing = false)
                        .padding(start = if (wingPlacement == CompactWingPlacement.TRAILING) 0.dp else inset),
                    contentAlignment = if (wingsTogether && trailingWeight > 0.001f) {
                        Alignment.CenterEnd
                    } else Alignment.CenterStart,
                ) {
                    CompactEarbudBattery(levels.left, left = true, charging = levels.leftCharging, diameter = diameter, modifier = Modifier.morphingElement(leftAnchor))
                }
            }
            Spacer(Modifier.width(if (wingPlacement == CompactWingPlacement.SPLIT) centerGap else wingGap))
            if (trailingWeight > 0.001f) {
                Box(
                    Modifier.weight(trailingWeight)
                        .swipeAnchoredWing(wingPlacement, trailing = true)
                        .padding(end = if (wingPlacement == CompactWingPlacement.LEADING) 0.dp else inset),
                    contentAlignment = if (wingsTogether && leadingWeight > 0.001f) {
                        Alignment.CenterStart
                    } else Alignment.CenterEnd,
                ) {
                    CompactEarbudBattery(levels.right, left = false, charging = levels.rightCharging, diameter = diameter, modifier = Modifier.morphingElement(rightAnchor))
                }
            }
            if (wingPlacement == CompactWingPlacement.LEADING) Spacer(Modifier.width(centerGap))
        }
    }
}

@Composable
private fun CompactEarbudBattery(
    percent: Int?,
    left: Boolean,
    charging: Boolean,
    diameter: Dp,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val ringColor = if (charging) {
        Color(0xFF4CAF50)
    } else {
        percent?.let { batteryGaugeColor(NotificationActivityKind.BLUETOOTH, it, primary) } ?: primary
    }
    RadialProgressIcon(
        progress = percent?.div(100f),
        color = ringColor,
        diameter = diameter,
        modifier = modifier.earbudBatterySemantics(left, percent, charging),
    ) { iconSize ->
        EarbudIcon(left, iconSize)
    }
}

@Composable
internal fun ExpandedEarbudBatteryContent(
    levels: EarbudBatteryLevels,
    diameter: Dp,
    stacked: Boolean,
    leftAnchor: IslandElementAnchor?,
    rightAnchor: IslandElementAnchor?,
    modifier: Modifier = Modifier,
) {
    val gauges = @Composable {
        ExpandedEarbudBattery(levels.left, left = true, charging = levels.leftCharging, diameter = diameter, modifier = Modifier.morphingElement(leftAnchor))
        ExpandedEarbudBattery(levels.right, left = false, charging = levels.rightCharging, diameter = diameter, modifier = Modifier.morphingElement(rightAnchor))
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        if (stacked) {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(earbudPairGap)) { gauges() }
        } else {
            Row(modifier, horizontalArrangement = Arrangement.spacedBy(earbudPairGap)) { gauges() }
        }
    }
}

@Composable
private fun ExpandedEarbudBattery(
    percent: Int?,
    left: Boolean,
    charging: Boolean,
    diameter: Dp,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val ringColor = if (charging) {
        Color(0xFF4CAF50)
    } else {
        percent?.let { batteryGaugeColor(NotificationActivityKind.BLUETOOTH, it, primary) } ?: primary
    }
    ExpandedActivityGauge(
        percent = percent,
        color = ringColor,
        diameter = diameter,
        modifier = modifier.earbudBatterySemantics(left, percent, charging),
    )
}

@Composable
private fun EarbudIcon(left: Boolean, size: Dp) {
    Icon(
        imageVector = if (left) LarpIcons.LeftEarbud else LarpIcons.RightEarbud,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(size),
    )
}

private fun Modifier.earbudBatterySemantics(left: Boolean, percent: Int?, charging: Boolean): Modifier =
    clearAndSetSemantics {
        val side = if (left) "Left" else "Right"
        val chargeSuffix = if (charging) ", charging" else ""
        contentDescription = if (percent == null) "$side earbud battery unavailable$chargeSuffix"
        else "$side earbud battery $percent percent$chargeSuffix"
    }
