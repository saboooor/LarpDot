@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.DEFAULT_STATUS_BAR_ICON_ENABLED_IDS
import ca.saboor.larpdot.service.DEFAULT_STATUS_BAR_ICON_ORDER
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ShizukuStatusBarIconController
import ca.saboor.larpdot.service.StatusBarHideableIcon
import ca.saboor.larpdot.ui.components.BindSubPageTopBar
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.withFloatingNavigationPadding
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion

@Composable
internal fun HideRightStatusBarIconsSettings(
    showAccess: Boolean = false,
    onOpenPriority: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val enabled by OverlayPreferences.hideRightStatusBarIconsFlow.collectAsState()
    val order by OverlayPreferences.hideRightStatusBarIconOrderFlow.collectAsState()
    val enabledIds by OverlayPreferences.hideRightStatusBarIconEnabledIdsFlow.collectAsState()
    val hiddenNow by ShizukuStatusBarIconController.hiddenIcons.collectAsState()
    val lastError by ShizukuStatusBarIconController.lastError.collectAsState()
    val hasDirectPerm = remember(context) {
        ShizukuStatusBarIconController.hasDirectSecureSettingsPermission(context)
    }

    val firstEnabledSummary = remember(order, enabledIds) {
        val active = order.filter { it.id in enabledIds }
        when {
            active.isEmpty() -> "No icons allowed to hide"
            else -> "Hides first: ${active.take(3).joinToString(", ") { it.label }}"
        }
    }

    LarpSwitchRow(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        title = "Hide right status bar icons",
        subtitle = "Dynamically hide right-side system icons via Shizuku to make room instead of shrinking.",
        checked = enabled,
        onCheckedChange = { OverlayPreferences.setHideRightStatusBarIcons(context, it) },
    )
    AnimatedVisibility(
        visible = enabled,
        enter = LarpMotion.reveal,
        exit = LarpMotion.conceal,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showAccess && !hasDirectPerm) {
                ShizukuAccessDetails(showReady = false)
            }
            if (!lastError.isNullOrBlank()) {
                Text(
                    text = lastError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (hiddenNow.isNotEmpty()) {
                Text(
                    text = "Currently hidden • ${hiddenNow.joinToString(", ") { it.label }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onOpenPriority != null) {
                LarpListItem(
                    title = "Icon hide priority",
                    subtitle = firstEnabledSummary,
                    subtitleMaxLines = 2,
                    icon = LarpIcons.Layers,
                    onClick = onOpenPriority,
                    trailing = {
                        Icon(
                            imageVector = LarpIcons.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    },
                )
            } else {
                Text(
                    text = "$firstEnabledSummary. Reorder in Appearance → Minimized.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun StatusBarIconPriorityScreen(
    active: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val order by OverlayPreferences.hideRightStatusBarIconOrderFlow.collectAsState()
    val enabledIds by OverlayPreferences.hideRightStatusBarIconEnabledIdsFlow.collectAsState()
    val isDefault = order == DEFAULT_STATUS_BAR_ICON_ORDER && enabledIds == DEFAULT_STATUS_BAR_ICON_ENABLED_IDS

    if (active) {
        BackHandler(onBack = onBack)
        BindSubPageTopBar(
            key = "status_bar_icon_priority",
            title = "Icon hide priority",
            subtitle = "Top icons hide first when the right side needs space",
            onBack = onBack,
            actions = if (!isDefault) {
                {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = {
                            OverlayPreferences.setHideRightStatusBarIconOrder(context, DEFAULT_STATUS_BAR_ICON_ORDER)
                            OverlayPreferences.setHideRightStatusBarIconEnabledIds(context, DEFAULT_STATUS_BAR_ICON_ENABLED_IDS)
                        },
                    ) {
                        Icon(LarpIcons.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
            } else null,
        )
    }

    val scroll = rememberLazyListState()
    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp).withFloatingNavigationPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hint") {
            Text(
                text = "Turn on icons that LarpDot may temporarily hide when the right side of the status bar gets crowded. Drag or use the arrows to choose which icon goes away first; icons lower in the list stay visible longer and return first.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "priority_list") {
            StatusBarIconPriorityCard(
                scroll = scroll,
                order = order,
                enabledIds = enabledIds,
                onOrderChange = { OverlayPreferences.setHideRightStatusBarIconOrder(context, it) },
                onToggleIcon = { icon, allow ->
                    val updated = enabledIds.toMutableSet()
                    if (allow) updated.add(icon.id) else updated.remove(icon.id)
                    OverlayPreferences.setHideRightStatusBarIconEnabledIds(context, updated)
                },
            )
        }
        if (Build.VERSION.SDK_INT >= 36) {
            item(key = "sdk_note") {
                Text(
                    text = "Some newer Android builds ignore icon hiding for certain system slots such as battery, Bluetooth, VPN, or Do Not Disturb. When an icon does not free space, LarpDot skips it and moves to the next enabled icon.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatusBarIconPriorityCard(
    scroll: LazyListState,
    order: List<StatusBarHideableIcon>,
    enabledIds: Set<String>,
    onOrderChange: (List<StatusBarHideableIcon>) -> Unit,
    onToggleIcon: (StatusBarHideableIcon, Boolean) -> Unit,
) {
    LarpCard {
        val coordinates = remember { mutableMapOf<StatusBarHideableIcon, LayoutCoordinates>() }
        val currentOrder by rememberUpdatedState(order)
        var dropTarget by remember { mutableStateOf<StatusBarHideableIcon?>(null) }
        val firstEnabled = remember(order, enabledIds) { order.firstOrNull { it.id in enabledIds } }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            order.forEachIndexed { index, item ->
                val isEnabled = item.id in enabledIds
                val isFirstToHide = item == firstEnabled
                LarpListItem(
                    title = item.label,
                    modifier = Modifier.onGloballyPositioned { coordinates[item] = it }.pointerInput(item) {
                        fun center(row: StatusBarHideableIcon): Float? =
                            coordinates[row]?.takeIf { it.isAttached }?.let {
                                it.positionInRoot().y + it.size.height / 2f
                            }
                        detectDragGesturesAfterLongPress(
                            onDragStart = { dropTarget = item },
                            onDragEnd = {
                                val from = currentOrder.indexOf(item)
                                val to = currentOrder.indexOf(dropTarget)
                                if (from >= 0 && to >= 0 && from != to) {
                                    val moved = currentOrder.toMutableList()
                                    moved.add(to, moved.removeAt(from))
                                    onOrderChange(moved)
                                }
                                dropTarget = null
                            },
                            onDragCancel = { dropTarget = null },
                        ) { change, delta ->
                            val row = coordinates[item]?.takeIf { it.isAttached } ?: return@detectDragGesturesAfterLongPress
                            change.consume()
                            val y = row.positionInRoot().y + change.position.y
                            dropTarget = currentOrder.minByOrNull { candidate ->
                                center(candidate)?.let { kotlin.math.abs(it - y) } ?: Float.MAX_VALUE
                            }
                            if (change.position.y !in 0f..row.size.height.toFloat()) scroll.dispatchRawDelta(delta.y)
                        }
                    },
                    subtitle = item.subtitle,
                    highlighted = dropTarget?.let { it == item } ?: isFirstToHide,
                    badge = if (isFirstToHide) "First" else if (!isEnabled) "Keep" else null,
                    rank = index + 1,
                    icon = item.vectorIcon(),
                    onMoveUp = {
                        if (index > 0) {
                            val updated = order.toMutableList()
                            updated.add(index - 1, updated.removeAt(index))
                            onOrderChange(updated)
                        }
                    },
                    canMoveUp = index > 0,
                    onMoveDown = {
                        if (index < order.lastIndex) {
                            val updated = order.toMutableList()
                            updated.add(index + 1, updated.removeAt(index))
                            onOrderChange(updated)
                        }
                    },
                    canMoveDown = index < order.lastIndex,
                    trailing = {
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { onToggleIcon(item, it) },
                        )
                    },
                )
            }
        }
    }
}

private fun StatusBarHideableIcon.vectorIcon(): ImageVector = when (this) {
    StatusBarHideableIcon.VOLUME -> LarpIcons.Vibration
    StatusBarHideableIcon.ALARM -> LarpIcons.Timer
    StatusBarHideableIcon.NFC -> LarpIcons.TouchApp
    StatusBarHideableIcon.ROTATE -> LarpIcons.ScreenRotation
    StatusBarHideableIcon.DATA_SAVER -> LarpIcons.Speed
    StatusBarHideableIcon.POWER_SAVER -> LarpIcons.BatterySaver
    StatusBarHideableIcon.DND -> LarpIcons.DoNotDisturbOn
    StatusBarHideableIcon.VPN -> LarpIcons.Security
    StatusBarHideableIcon.LOCATION -> LarpIcons.Navigation
    StatusBarHideableIcon.CAST -> LarpIcons.Cast
    StatusBarHideableIcon.HOTSPOT -> LarpIcons.WifiTethering
    StatusBarHideableIcon.MANAGED_PROFILE -> LarpIcons.Lock
    StatusBarHideableIcon.HEADSET -> LarpIcons.Headphones
    StatusBarHideableIcon.SPEAKERPHONE -> LarpIcons.VolumeUp
    StatusBarHideableIcon.VOLTE -> LarpIcons.Call
    StatusBarHideableIcon.BLUETOOTH -> LarpIcons.Bluetooth
    StatusBarHideableIcon.AIRPLANE_MODE -> LarpIcons.AirplanemodeActive
    StatusBarHideableIcon.ETHERNET -> LarpIcons.Usb
    StatusBarHideableIcon.WIFI -> LarpIcons.WifiTethering
    StatusBarHideableIcon.MOBILE_DATA -> LarpIcons.PhoneAndroid
    StatusBarHideableIcon.BATTERY -> LarpIcons.BatteryChargingFull
}
