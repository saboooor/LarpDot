package ca.saboor.larpdot.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.navigation.Destination
import ca.saboor.larpdot.ui.theme.LarpMotion

private val tabPress = LarpMotion.press
private val tabRelease = LarpMotion.release

// Give Appearance more room on narrow phones. The sliding indicator follows the same weights.
internal val Destination.tabWeight: Float
    get() = when (this) {
        Destination.Islands -> .95f
        Destination.Appearance -> 1.55f
        Destination.Misc -> .8f
        Destination.Settings -> 1.05f
    }
private val totalWeight = Destination.entries.sumOf { it.tabWeight.toDouble() }.toFloat()

@Composable
internal fun FloatingNavigationTab(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) .93f else 1f,
        if (pressed) tabPress else tabRelease,
        label = "Tab press",
    )
    val tint by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        LarpMotion.timing(190), label = "Tab color",
    )
    val emphasis by animateFloatAsState(if (selected) 1.08f else 1f, tabRelease, label = "Active tab")
    Surface(
        selected = selected,
        onClick = onClick,
        interactionSource = press,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }.semantics { role = Role.Tab },
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = tint,
    ) {
        Column(
            // Let large labels use the space between the icon and the edge of the tab.
            modifier = Modifier.defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
                .padding(horizontal = 2.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp).graphicsLayer {
                scaleX = emphasis
                scaleY = emphasis
            })
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun FloatingBottomNavigation(selected: Destination, content: @Composable RowScope.() -> Unit) {
    val position by animateFloatAsState(selected.ordinal.toFloat(), tabRelease, label = "Selected tab")
    val start by animateFloatAsState(
        Destination.entries.take(selected.ordinal).sumOf { it.tabWeight.toDouble() }.toFloat(),
        tabRelease, label = "Indicator start",
    )
    val weight by animateFloatAsState(selected.tabWeight, tabRelease, label = "Indicator width")
    val indicatorColor = MaterialTheme.colorScheme.secondaryContainer
    val spacing = 6.dp
    Box(
        modifier = Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier.width(IntrinsicSize.Max).selectableGroup().padding(6.dp).drawBehind {
                    // A single indicator stays under the moving selection, even on rapid reversals.
                    val last = Destination.entries.lastIndex
                    val gap = spacing.toPx()
                    val unit = ((size.width - last * gap) / totalWeight).coerceAtLeast(0f)
                    val width = unit * weight
                    val offset = (unit * start + gap * position).coerceIn(0f, (size.width - width).coerceAtLeast(0f))
                    val left = if (layoutDirection == LayoutDirection.Ltr) offset else size.width - width - offset
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(size.height / 2f),
                    )
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing),
                content = content,
            )
        }
    }
}
