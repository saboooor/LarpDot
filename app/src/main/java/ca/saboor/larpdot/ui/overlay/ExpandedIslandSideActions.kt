package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.service.ActivityMuteStore
import ca.saboor.larpdot.ui.theme.LarpIcons

internal data class IslandSideAction(val label: String, val icon: ImageVector, val perform: () -> Unit) {
    fun accessibilityAction() = CustomAccessibilityAction(label) { perform(); true }
}

@Composable
internal fun islandSideActions(
    activity: NotificationActivityInfo?,
    onDismiss: (() -> Unit)?,
    onSilenced: () -> Unit,
    preview: Boolean = false,
): List<IslandSideAction> {
    if (onDismiss == null) return emptyList()
    val dismiss = IslandSideAction(stringResource(R.string.island_dismiss), LarpIcons.Close, onDismiss)
    if (activity == null || !activity.hasBackingNotification) return listOf(dismiss)

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    fun silence(action: () -> Unit) {
        if (preview) {
            onSilenced()
            return
        }
        haptic.performIslandHaptic(HapticFeedbackType.LongPress)
        NotificationActionUnlock.run(context) {
            action()
            onSilenced()
        }
    }

    return buildList {
        add(dismiss)
        add(IslandSideAction(stringResource(R.string.island_snooze_hour), LarpIcons.Timer) {
            silence { ActivityMuteStore.snoozeActivity(activity.key) }
        })
        val channel = activity.channelId
        if (!channel.isNullOrBlank()) {
            add(IslandSideAction(stringResource(R.string.island_mute_channel), LarpIcons.VolumeOff) {
                silence { ActivityMuteStore.muteChannel(context, activity.packageName, channel) }
            })
        }
    }
}

@Composable
internal fun ExpandedIslandSideActions(
    actions: List<IslandSideAction>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return
    val style = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val names = actions.map { it.label }
    val labels = remember(measurer, style, names) {
        names.map { measurer.measure(it, style, maxLines = 1).size }
    }
    BoxWithConstraints(modifier) {
        val gap = 3.dp
        val rowHeight = (maxHeight - gap * actions.lastIndex) / actions.size
        // Use the same format for the whole group. Short cards and large fonts can
        // leave too little space for text, so keep the full name on each icon.
        val labelHeight = with(density) { labels.maxOf { it.height }.toDp() }
        val labelWidth = with(density) { labels.maxOf { it.width }.toDp() }
        val showLabel = rowHeight >= labelHeight + 4.dp && maxWidth >= labelWidth + 12.dp
        val showIcon = !showLabel || rowHeight >= labelHeight + 36.dp
        val colors = MaterialTheme.colorScheme
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            actions.forEachIndexed { index, action ->
                val top = if (index == 0) 24.dp else 6.dp
                val bottom = if (index == actions.lastIndex) 24.dp else 6.dp
                Surface(
                    onClick = action.perform,
                    enabled = enabled,
                    modifier = Modifier.weight(1f).fillMaxWidth().semantics { role = Role.Button },
                    shape = RoundedCornerShape(top, top, bottom, bottom),
                    color = if (index == 0) colors.errorContainer else colors.secondaryContainer,
                    contentColor = if (index == 0) colors.onErrorContainer else colors.onSecondaryContainer,
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        if (showIcon) {
                            Icon(
                                action.icon,
                                contentDescription = if (showLabel) null else action.label,
                                modifier = Modifier.size(if (rowHeight >= 72.dp) 26.dp else 20.dp),
                            )
                        }
                        if (showLabel) {
                            Text(action.label, style = style, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
