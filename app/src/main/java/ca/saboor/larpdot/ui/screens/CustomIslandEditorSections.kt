@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandPosition
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.IslandPreviewInspectorHeader
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpColorPickerButton
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSliderRow
import ca.saboor.larpdot.ui.components.WidgetProviderPreview
import ca.saboor.larpdot.ui.overlay.CUSTOM_ISLAND_SYSTEM_PLACEHOLDERS
import ca.saboor.larpdot.ui.overlay.SwipeDownSensitivity
import ca.saboor.larpdot.ui.overlay.customIslandPlaceholders
import ca.saboor.larpdot.ui.overlay.rememberCustomIslandDominantColor
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CustomIslandVisibilitySettings(island: CustomIsland, otherSwipeDownTitle: String?) {
    LarpCard {
        Text("Show Island", style = MaterialTheme.typography.titleMedium)
        LarpConnectedButtons(
            options = CustomIslandVisibility.entries.map { visibility ->
                val enabled = visibility != CustomIslandVisibility.SWIPE_DOWN || otherSwipeDownTitle == null
                LarpButtonOption(
                    label = visibility.label,
                    checked = island.visibility == visibility,
                    enabled = enabled,
                ) {
                    if (enabled) CustomIslandStore.setVisibility(island.id, visibility)
                }
            },
            maxButtonsPerRow = 2,
        )
        if (otherSwipeDownTitle != null && !island.isSwipeDownOnly) {
            Text(
                "Only one swipe-down island is allowed ($otherSwipeDownTitle).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (island.visibility) {
            CustomIslandVisibility.ALWAYS -> Text(
                "Always shown when the overlay is enabled.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CustomIslandVisibility.IDLE -> Text(
                "Shown when no other island is active.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CustomIslandVisibility.SWIPE_DOWN -> {
                val context = LocalContext.current
                val swipeDownSensitivity by OverlayPreferences.swipeDownSensitivityFlow.collectAsState()
                Text(
                    "Opens expanded when swiping down from the camera cutout.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LarpDivider()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Swipe-Down Sensitivity",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    LarpConnectedButtons(
                        options = SwipeDownSensitivity.entries.map { option ->
                            LarpButtonOption(
                                checked = swipeDownSensitivity == option,
                                label = option.label,
                                onCheckedChange = {
                                    OverlayPreferences.setSwipeDownSensitivity(context, option)
                                },
                            )
                        },
                    )
                }
            }
            CustomIslandVisibility.CONDITIONAL -> Text(
                "Shown when its trigger condition is active. Configure it in the Condition tab.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!island.isSwipeDownOnly) {
            LarpDivider()
            SecondaryBubbleBehaviorSwitches(
                alwaysShowSecondaryInfo = island.alwaysShowSecondaryInfo,
                collapseRightWing = island.collapseRightWing,
                secondaryInfoSubtitle = "Keep right-side info visible when this island is in a secondary dot",
                onAlwaysShowSecondaryInfoChange = { CustomIslandStore.setAlwaysShowSecondaryInfo(island.id, it) },
                onCollapseRightWingChange = { CustomIslandStore.setCollapseRightWing(island.id, it) },
            )
        }
    }
}

@Composable
internal fun CustomIslandConditionSettings(island: CustomIsland) {
    LarpCard {
        Text("Condition", style = MaterialTheme.typography.titleMedium)
        if (island.visibility != CustomIslandVisibility.CONDITIONAL) {
            Text(
                "Conditions only apply when Visibility is set to Conditional.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { CustomIslandStore.setVisibility(island.id, CustomIslandVisibility.CONDITIONAL) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(LarpIcons.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Switch to Conditional Visibility")
            }
        } else {
            Text(
                "Show when active",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LarpConnectedButtons(CustomIslandCondition.entries.map { condition ->
                val icon = when (condition) {
                    CustomIslandCondition.MUSIC -> LarpIcons.MusicNote
                    CustomIslandCondition.LIVE_ACTIVITY -> LarpIcons.NotificationsActive
                    CustomIslandCondition.NOTIFICATION -> LarpIcons.Notifications
                    CustomIslandCondition.FLASHLIGHT -> LarpIcons.FlashlightOn
                }
                LarpButtonOption(condition.label, checked = island.condition == condition, icon = icon) {
                    CustomIslandStore.setCondition(island.id, condition)
                }
            })
            when (island.condition) {
                CustomIslandCondition.LIVE_ACTIVITY -> CustomLiveActivitySelector(island)
                CustomIslandCondition.NOTIFICATION -> CustomNotificationSettings(island)
                else -> Unit
            }
        }
    }
}

internal val CustomIslandPosition.editorIcon
    get() = when (this) {
        CustomIslandPosition.LEFT, CustomIslandPosition.EXPANDED_LEFT -> LarpIcons.ArrowBack
        CustomIslandPosition.RIGHT, CustomIslandPosition.EXPANDED_RIGHT -> LarpIcons.ArrowForwardIos
        CustomIslandPosition.MAIN -> LarpIcons.OpenInFull
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomIslandSlotSettings(
    island: CustomIsland,
    position: CustomIslandPosition,
    onDismiss: () -> Unit,
    onChooseWidget: () -> Unit,
    onChooseIcon: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val slot = island.slot(position)
    val widget = slot.widgetId
    val provider = remember(widget) { widget?.let(CustomIslandWidgets::info) }
    var showColorKey by rememberSaveable(widget) { mutableStateOf(false) }
    val (dominantColor, dominantLabel) = rememberCustomIslandDominantColor(island)
    LarpCard {
        IslandPreviewInspectorHeader(position.label, position.editorIcon, onDismiss)
        val options = buildList {
            add(LarpButtonOption("None", checked = !slot.hasContent && slot.text == null) {
                CustomIslandStore.configureSlot(island.id, position, slot.copy(icon = null, widgetId = null, image = null, text = null))
            })
            if (position != CustomIslandPosition.MAIN) {
                add(LarpButtonOption("Icon", checked = slot.icon != null, onCheckedChange = { onChooseIcon() }))
                add(LarpButtonOption("Text", checked = slot.text != null) {
                    CustomIslandStore.configureSlot(
                        island.id,
                        position,
                        slot.copy(icon = null, widgetId = null, image = null, text = slot.text ?: ""),
                    )
                })
            }
            if (!position.isExpandedWing) {
                add(LarpButtonOption("Widget", checked = widget != null, onCheckedChange = { onChooseWidget() }))
            }
            CustomIslandImage.entries.forEach { image ->
                add(LarpButtonOption(image.label, checked = slot.image == image) {
                    CustomIslandStore.configureSlot(island.id, position, slot.copy(icon = null, widgetId = null, image = image, text = null))
                })
            }
        }
        LarpConnectedButtons(options, scrollable = true)
        if (slot.text != null) {
            OutlinedTextField(
                value = slot.text,
                onValueChange = { value ->
                    CustomIslandStore.configureSlot(island.id, position, slot.copy(text = value.take(120)))
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Text") },
                singleLine = !position.isExpandedWing,
            )
            val placeholders = (customIslandPlaceholders(island) + CUSTOM_ISLAND_SYSTEM_PLACEHOLDERS).distinct()
            if (placeholders.isNotEmpty()) {
                FlowRow {
                    placeholders.forEach { name ->
                        TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                            val separator = if (slot.text.isBlank()) "" else " "
                            CustomIslandStore.configureSlot(
                                island.id,
                                position,
                                slot.copy(text = (slot.text + separator + "{$name}").take(120)),
                            )
                        }) { Text("{$name}") }
                    }
                }
            }
            CustomTextFormatSettings(
                style = slot.textStyle,
                dominantColor = dominantColor,
                dominantLabel = dominantLabel,
            ) { style ->
                CustomIslandStore.configureSlot(island.id, position, slot.copy(textStyle = style))
            }
        } else if (widget != null) {
            Text(
                provider?.loadLabel(context.packageManager) ?: "Widget unavailable",
                style = MaterialTheme.typography.titleSmall,
            )
            if (provider?.configure != null && activity != null) {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { CustomIslandWidgets.reconfigure(activity, widget) }) {
                    Text("Configure Widget")
                }
            }
            if (provider != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { showColorKey = true }) {
                    Text(if (slot.colorKey == null) "Color to Transparency" else "Edit Transparency Filter")
                }
            }
            var width by remember(widget, slot.width) { mutableFloatStateOf(slot.width.toFloat()) }
            LarpSliderRow(
                title = "Widget Width",
                value = width,
                valueLabel = "${width.roundToInt()} dp",
                valueRange = position.minWidth.toFloat()..position.maxWidth.toFloat(),
                onValueChange = { width = it },
                onValueChangeFinished = {
                    CustomIslandStore.configureSlot(island.id, position, slot.copy(width = width.roundToInt()))
                },
            )
            val isDefaultSize = slot.width == position.defaultWidth
            if (!isDefaultSize) {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        CustomIslandStore.configureSlot(
                            island.id,
                            position,
                            slot.copy(
                                width = position.defaultWidth,
                            ),
                        )
                    },
                ) {
                    Text("Reset Widget Size")
                }
            }
        } else if (slot.image == CustomIslandImage.NOTIFICATION_ICON) {
            LarpColorPickerButton(
                label = "Icon Color",
                selection = slot.iconColor,
                dominantColor = dominantColor,
                dominantLabel = dominantLabel,
                onSelectionChange = { color ->
                    CustomIslandStore.configureSlot(island.id, position, slot.copy(iconColor = color))
                },
            )
        } else if (slot.icon != null) {
            Text(slot.icon.label, style = MaterialTheme.typography.titleSmall)
            LarpColorPickerButton(
                label = "Icon Color",
                selection = slot.iconColor,
                dominantColor = dominantColor,
                dominantLabel = dominantLabel,
                onSelectionChange = { color ->
                    CustomIslandStore.configureSlot(island.id, position, slot.copy(iconColor = color))
                },
            )
        }
    }
    if (showColorKey && widget != null && provider != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        WidgetColorKeyDialog(widget, slot.colorKey, onDismiss = { showColorKey = false }) { filter ->
            CustomIslandStore.setWidgetColorKey(island.id, position, widget, filter)
            showColorKey = false
        }
    }
}

@Composable
internal fun CustomWidgetPicker(onDismiss: () -> Unit, onPick: (AppWidgetProviderInfo) -> Unit) {
    val context = LocalContext.current
    val widgets by produceState<List<Triple<AppWidgetProviderInfo, String, String>>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val packages = context.packageManager
            CustomIslandWidgets.providers().map { provider ->
                val packageName = provider.provider.packageName
                val app = resolveAppLabel(context, packageName)
                val label = provider.loadLabel(packages).orEmpty().ifBlank { app }
                Triple(provider, label, app)
            }.sortedWith(compareBy({ it.third.lowercase() }, { it.second.lowercase() }))
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(widgets, query) {
        val list = widgets.orEmpty()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) list
        else list.filter { (_, label, app) ->
            label.contains(trimmed, ignoreCase = true) || app.contains(trimmed, ignoreCase = true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a Widget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!widgets.isNullOrEmpty()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search widgets") },
                        singleLine = true,
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { query = "" }) {
                                    Icon(LarpIcons.Clear, contentDescription = "Clear search")
                                }
                            }
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (filtered.isEmpty()) {
                    Text(
                        when {
                            widgets == null -> "Loading widgets…"
                            widgets.isNullOrEmpty() -> "No installed apps provide widgets."
                            else -> "No matching widgets."
                        },
                    )
                } else {
                    LazyColumn(
                        Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filtered, key = { it.first.provider.flattenToString() }) { (provider, label, app) ->
                            Surface(
                                onClick = { onPick(provider) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    WidgetProviderPreview(provider, Modifier.fillMaxWidth().height(104.dp))
                                    Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (app != label) Text(app, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
    )
}
