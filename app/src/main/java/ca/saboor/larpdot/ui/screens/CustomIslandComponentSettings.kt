@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.CustomComponentKind
import ca.saboor.larpdot.service.CustomConditionJoin
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandComponent
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandNotifications
import ca.saboor.larpdot.service.CustomIslandPosition
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.CustomNotificationCondition
import ca.saboor.larpdot.service.CustomNotificationField
import ca.saboor.larpdot.service.CustomNotificationOperator
import ca.saboor.larpdot.service.CustomNotificationRule
import ca.saboor.larpdot.service.CustomTextStyle
import ca.saboor.larpdot.service.CustomTextAlignment
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.NotificationAccessService
import ca.saboor.larpdot.service.ShizukuLiveUpdateStatus
import ca.saboor.larpdot.service.ShizukuLiveUpdateSuppressor
import ca.saboor.larpdot.service.isValidNotificationPattern
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpColorPickerButton
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.overlay.supportedExpandedArtworkStyle
import ca.saboor.larpdot.ui.overlay.renderCustomIslandMarkdown
import ca.saboor.larpdot.ui.overlay.rememberCustomIslandDominantColor
import ca.saboor.larpdot.ui.components.IslandPreviewInspectorHeader
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSliderRow
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.overlay.CUSTOM_ISLAND_SYSTEM_PLACEHOLDERS
import ca.saboor.larpdot.ui.overlay.customIslandPlaceholders
import ca.saboor.larpdot.ui.overlay.placeholderIcon
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlin.math.roundToInt

@Composable
internal fun CustomIslandDimensionSettings(island: CustomIsland) {
    if (island.isSwipeDownOnly) LarpCard {
        LarpSwitchRow("Campfire", island.showCampfire, { CustomIslandStore.setCampfire(island.id, it) },
            subtitle = "Show app search, the campfire and your agenda above your widgets and components.")
    }
    val slot = island.main
    fun updateSlot(value: ca.saboor.larpdot.service.CustomIslandSlot) {
        CustomIslandStore.configureSlot(island.id, CustomIslandPosition.MAIN, value)
    }
    LarpCard {
        LarpSwitchRow(
            title = if (island.isSwipeDownOnly) "Full width" else "Fit content",
            checked = slot.autoWidth,
            onCheckedChange = { updateSlot(slot.copy(autoWidth = it)) },
            subtitle = if (island.isSwipeDownOnly) "Use 100% of the available width" else "Size the expanded island to its contents",
        )
        if (!slot.autoWidth) {
            CustomDimensionSlider("Content width", slot.width, 80..440) { updateSlot(slot.copy(width = it)) }
        }
        CustomDimensionSlider("X padding", slot.paddingX, 0..32) { updateSlot(slot.copy(paddingX = it)) }
        CustomDimensionSlider("Y padding", slot.paddingY, 0..32) { updateSlot(slot.copy(paddingY = it)) }
        LarpSwitchRow(
            title = "Full-screen widget",
            checked = slot.spanFullIsland,
            onCheckedChange = { updateSlot(slot.copy(spanFullIsland = it)) },
            subtitle = "Remove the extra top space reserved for the camera",
        )
    }
}

private val BACKGROUND_IMAGE_ROW1 = listOf(CustomIslandImage.ALBUM_ART, CustomIslandImage.NOTIFICATION_IMAGE)
private val BACKGROUND_IMAGE_ROW2 = listOf(CustomIslandImage.APP_ICON, CustomIslandImage.NOTIFICATION_ICON)

@Composable
private fun CustomBackgroundPicker(island: CustomIsland) {
    ExpandedBackgroundPicker(
        style = island.backgroundStyle, color = island.backgroundColor, sourceLabel = "App Color",
        onStyle = { CustomIslandStore.setBackgroundStyle(island.id, it) },
        onColor = { CustomIslandStore.setBackgroundColor(island.id, it) },
    )
}

@Composable
internal fun CustomIslandBackgroundSettings(island: CustomIsland) {
    LarpCard {
        CustomBackgroundPicker(island)
        if (island.backgroundStyle != OverlayPreferences.ExpandedBackgroundStyle.NONE) {
            LarpDivider()
            Text("Background Image", style = MaterialTheme.typography.titleMedium)
            val activeImage = island.effectiveBackgroundImage
            LarpConnectedButtons(
                options = BACKGROUND_IMAGE_ROW1.map { image ->
                    LarpButtonOption(
                        label = image.label,
                        icon = image.placeholderIcon,
                        checked = activeImage == image,
                        onCheckedChange = { CustomIslandStore.setBackgroundImage(island.id, image) },
                    )
                },
            )
            LarpConnectedButtons(
                options = BACKGROUND_IMAGE_ROW2.map { image ->
                    LarpButtonOption(
                        label = image.label,
                        icon = image.placeholderIcon,
                        checked = activeImage == image,
                        onCheckedChange = { CustomIslandStore.setBackgroundImage(island.id, image) },
                    )
                },
            )
        }
    }
}

internal val CustomComponentKind.editorIcon
    get() = when (this) {
        CustomComponentKind.WIDGET -> LarpIcons.Apps
        CustomComponentKind.TEXT -> LarpIcons.FormatSize
        CustomComponentKind.BUTTONS -> LarpIcons.Tune
        CustomComponentKind.ALBUM_ART,
        CustomComponentKind.NOTIFICATION_IMAGE,
        CustomComponentKind.APP_ICON,
        CustomComponentKind.NOTIFICATION_ICON -> requireNotNull(image).placeholderIcon
        CustomComponentKind.NOTIFICATION_CONTENT -> LarpIcons.Notifications
    }

@Composable
internal fun CustomIslandComponentInspector(
    island: CustomIsland,
    component: CustomIslandComponent,
    onDismiss: () -> Unit,
    onPageChange: (String) -> Unit,
) {
    val components = island.componentsOnPage(component.pageId)
    val index = components.indexOfFirst { it.id == component.id }
    LarpCard {
        IslandPreviewInspectorHeader(component.kind.label, component.kind.editorIcon, onDismiss)
        CustomComponentSettings(island, component)
        LarpDivider()
        if (island.extraPages.isNotEmpty()) {
            val pages = island.pageIds
            val pageIndex = pages.indexOf(component.pageId)
            FlowRow {
                for (target in listOf(pageIndex - 1, pageIndex + 1).filter { it in pages.indices }) {
                    TextButton(onClick = {
                        CustomIslandStore.editComponents(island.id) { items ->
                            items.filterNot { it.id == component.id } + component.copy(pageId = pages[target])
                        }
                        onPageChange(pages[target])
                    }) { Text("Move to page ${target + 1}") }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                enabled = index > 0,
                onClick = { moveComponent(island.id, component.id, -1) },
            ) {
                Icon(LarpIcons.KeyboardArrowUp, "Move component up")
            }
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                enabled = index in 0 until components.lastIndex,
                onClick = { moveComponent(island.id, component.id, 1) },
            ) {
                Icon(LarpIcons.KeyboardArrowDown, "Move component down")
            }
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                CustomIslandStore.editComponents(island.id) { it.filterNot { item -> item.id == component.id } }
                onDismiss()
            }) {
                Icon(LarpIcons.DeleteOutline, "Remove component")
            }
        }
    }
}

private fun moveComponent(islandId: String, componentId: String, offset: Int) {
    CustomIslandStore.editComponents(islandId) { components ->
        val index = components.indexOfFirst { it.id == componentId }
        val component = components.getOrNull(index) ?: return@editComponents components
        val siblings = components.indices.filter { components[it].pageId == component.pageId }
        val target = siblings.getOrNull(siblings.indexOf(index) + offset) ?: return@editComponents components
        components.toMutableList().apply { add(target, removeAt(index)) }
    }
}

@Composable
private fun CustomComponentSettings(island: CustomIsland, component: CustomIslandComponent) {
    fun update(edit: (CustomIslandComponent) -> CustomIslandComponent) {
        CustomIslandStore.editComponents(island.id) { items -> items.map { if (it.id == component.id) edit(it) else it } }
    }
    when (component.kind) {
        CustomComponentKind.TEXT -> {
            val text = remember(component.text, component.textStyle) { editableComponentText(component) }
            OutlinedTextField(
                text,
                { value -> update { it.copy(text = value.take(1500), textStyle = it.textStyle ?: CustomTextStyle()) } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Text") },
                minLines = 2,
            )
            FlowRow {
                (customIslandPlaceholders(island) + CUSTOM_ISLAND_SYSTEM_PLACEHOLDERS).distinct().forEach { name ->
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        update {
                            val existing = editableComponentText(it)
                            val separator = if (existing.isBlank()) "" else " "
                            it.copy(
                                text = (existing + separator + "{$name}").take(1500),
                                textStyle = it.textStyle ?: CustomTextStyle(),
                            )
                        }
                    }) { Text("{${name}}") }
                }
            }
            val (dominantColor, dominantLabel) = rememberCustomIslandDominantColor(island)
            CustomTextFormatSettings(
                style = component.textStyle ?: CustomTextStyle(),
                dominantColor = dominantColor,
                dominantLabel = dominantLabel,
            ) { style ->
                update { it.copy(text = editableComponentText(it), textStyle = style) }
            }
        }
        CustomComponentKind.WIDGET -> {
            val id = component.widgetId ?: return
            val context = LocalContext.current
            val activity = LocalActivity.current
            val info = remember(id) { CustomIslandWidgets.info(id) }
            var showFilter by rememberSaveable(id) { mutableStateOf(false) }
            Text(remember(id) { CustomIslandWidgets.widgetLabels(context, id)?.label } ?: "Widget unavailable")
            CustomDimensionSlider("Widget height", component.height, 24..300) { height -> update { it.copy(height = height) } }
            FlowRow {
                if (info?.configure != null && activity != null) {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { CustomIslandWidgets.reconfigure(activity, id) },
                    ) {
                        Text("Configure widget")
                    }
                }
                if (info != null && Build.VERSION.SDK_INT >= 33) {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { showFilter = true }) { Text("Color to Transparency") }
                }
            }
            if (showFilter && Build.VERSION.SDK_INT >= 33) {
                WidgetColorKeyDialog(id, component.colorKey, onDismiss = { showFilter = false }) { filter ->
                    update { it.copy(colorKey = filter) }
                    showFilter = false
                }
            }
        }
        CustomComponentKind.ALBUM_ART,
        CustomComponentKind.NOTIFICATION_IMAGE,
        CustomComponentKind.APP_ICON,
        CustomComponentKind.NOTIFICATION_ICON -> {
            val imageKind = requireNotNull(component.kind.image)
            val isBackground = island.backgroundStyle != OverlayPreferences.ExpandedBackgroundStyle.NONE &&
                island.effectiveBackgroundImage == imageKind
            CustomDimensionSlider("Image Height", component.height, 24..300) { height -> update { it.copy(height = height) } }
            LarpDivider()
            LarpSwitchRow(
                title = "Use as Island Background",
                subtitle = "Show ${imageKind.label.lowercase()} behind the expanded island",
                checked = isBackground,
                onCheckedChange = { enabled ->
                    if (enabled) {
                        val targetStyle = if (island.backgroundStyle == OverlayPreferences.ExpandedBackgroundStyle.NONE) {
                            supportedExpandedArtworkStyle(OverlayPreferences.ExpandedBackgroundStyle.BLENDED)
                        } else island.backgroundStyle
                        CustomIslandStore.setBackground(island.id, targetStyle, imageKind)
                    } else if (isBackground) {
                        CustomIslandStore.setBackgroundStyle(island.id, OverlayPreferences.ExpandedBackgroundStyle.NONE)
                    }
                },
            )
            if (isBackground) {
                CustomBackgroundPicker(island)
            }
        }
        CustomComponentKind.NOTIFICATION_CONTENT -> {
            Text(
                "Shows the matched notification's custom view (for example, live transit trackers or custom progress layouts) directly inside the expanded island.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        CustomComponentKind.BUTTONS -> {
            val forPlayback = island.visibility == CustomIslandVisibility.CONDITIONAL &&
                island.condition == CustomIslandCondition.MUSIC
            PlaybackButtonStyleSettings(component.buttonStyle, forPlayback = forPlayback) { style ->
                update { it.copy(buttonStyle = style) }
            }
        }
    }
}

private fun editableComponentText(component: CustomIslandComponent): String =
    if (component.textStyle == null) renderCustomIslandMarkdown(component.text, emptyMap()).text else component.text

@Composable
internal fun CustomTextFormatSettings(
    style: CustomTextStyle,
    dominantColor: Color? = null,
    dominantLabel: String = "App Color",
    onChange: (CustomTextStyle) -> Unit,
) {
    var size by remember(style.size) { mutableFloatStateOf(style.size.toFloat()) }
    LarpSliderRow(
        title = "Text Size",
        valueLabel = "${size.roundToInt()} sp",
        value = size,
        valueRange = 8f..64f,
        onValueChange = { size = it },
        onValueChangeFinished = { onChange(style.copy(size = size.roundToInt())) },
    )
    LarpConnectedButtons(
        options = listOf(
            LarpButtonOption("Bold", style.bold) { onChange(style.copy(bold = it)) },
            LarpButtonOption("Italic", style.italic) { onChange(style.copy(italic = it)) },
            LarpButtonOption("Underline", style.underline) { onChange(style.copy(underline = it)) },
        ),
        singleSelection = false,
    )
    LarpConnectedButtons(CustomTextAlignment.entries.map { alignment ->
        val label = alignment.name.lowercase().replaceFirstChar { it.titlecase() }
        LarpButtonOption(label, style.alignment == alignment) { onChange(style.copy(alignment = alignment)) }
    })
    LarpColorPickerButton(
        label = "Text Color",
        selection = style.colorChoice,
        dominantColor = dominantColor,
        dominantLabel = dominantLabel,
        onSelectionChange = { choice ->
            onChange(style.copy(rgb = choice.rgb, colorMode = choice.mode))
        },
    )
}

@Composable
private fun CustomDimensionSlider(title: String, value: Int, range: IntRange, onCommit: (Int) -> Unit) {
    var draft by remember(value) { mutableFloatStateOf(value.toFloat()) }
    LarpSliderRow(title, "${draft.roundToInt()} dp", draft, range.first.toFloat()..range.last.toFloat(),
        onValueChange = { draft = it }, onValueChangeFinished = { onCommit(draft.roundToInt()) })
}

@Composable
internal fun CustomLiveActivitySelector(island: CustomIsland) {
    var open by remember { mutableStateOf(false) }
    fun label(kind: NotificationActivityKind?) = kind?.name?.lowercase()?.replace('_', ' ')
        ?.replaceFirstChar { it.titlecase() } ?: "Any live activity"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box {
            OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { open = true }) {
                Icon(LarpIcons.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(label(island.activityKind))
                Spacer(Modifier.width(4.dp))
                Icon(LarpIcons.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                (listOf(null) + NotificationActivityKind.entries).forEach { kind ->
                    DropdownMenuItem(text = { Text(label(kind)) }, onClick = {
                        CustomIslandStore.setActivityKind(island.id, kind)
                        open = false
                    })
                }
            }
        }
        LarpSwitchRow(
            title = "Has custom notification content",
            subtitle = "Only show when the app has an active notification with a custom view",
            checked = island.notificationRule.requireCustomContent,
            onCheckedChange = { requireCustom ->
                CustomIslandStore.setNotificationRule(
                    island.id,
                    island.notificationRule.copy(requireCustomContent = requireCustom),
                )
            },
        )
    }
}

@Composable
internal fun CustomNotificationSettings(island: CustomIsland) {
    val context = LocalContext.current
    val shizukuStatus by ShizukuLiveUpdateSuppressor.status.collectAsState()
    val shizukuLastError by ShizukuLiveUpdateSuppressor.lastError.collectAsState()
    var picking by rememberSaveable { mutableStateOf(false) }
    var choosingApps by rememberSaveable { mutableStateOf(false) }
    val rule = island.notificationRule
    val packages = rule.sourcePackages
    fun save(value: CustomNotificationRule) = CustomIslandStore.setNotificationRule(island.id, value)
    val conditions = rule.effectiveConditions
    fun saveConditions(updated: List<CustomNotificationCondition>) {
        val normalized = updated.mapIndexed { idx, condition ->
            if (idx == 0) condition.copy(join = CustomConditionJoin.AND) else condition
        }
        save(rule.copy(titleContains = "", textContains = "", conditions = normalized))
    }

    LaunchedEffect(Unit) {
        ShizukuLiveUpdateSuppressor.initialize(context)
        ShizukuLiveUpdateSuppressor.refreshStatus()
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { choosingApps = true }) {
            Icon(LarpIcons.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Choose apps")
        }
        OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { picking = true }) {
            Icon(LarpIcons.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Choose recent notification")
        }
    }
    LarpSwitchRow(
        title = "Has custom notification content",
        subtitle = "Only match notifications with a custom view; leave apps empty to match any app",
        checked = rule.requireCustomContent,
        onCheckedChange = { save(rule.copy(requireCustomContent = it)) },
    )
    if (packages.isNotEmpty() || rule.requireCustomContent) {
        val labels = remember(context, packages) { packages.map { resolveAppLabel(context, it) } }
        Text(
            if (labels.isNotEmpty()) labels.joinToString(", ") else "Any app with custom notification content",
            style = MaterialTheme.typography.bodySmall,
        )
        if (rule.channelId.isNotBlank()) {
            LarpSwitchRow(
                title = "Match notification channel",
                subtitle = if (packages.size > 1) "Applies to ${labels.first()}" else null,
                checked = rule.matchChannel,
                onCheckedChange = { save(rule.copy(matchChannel = it)) },
            )
        }
        val needsShizuku = rule.minimizeNotification && shizukuStatus != ShizukuLiveUpdateStatus.READY
        LarpSwitchRow(
            title = "Silence notification",
            subtitle = when {
                !rule.minimizeNotification ->
                    "Temporarily set the notification channel to silent via Shizuku while active to hide its status bar icon without collapsing it"
                shizukuStatus == ShizukuLiveUpdateStatus.READY && !shizukuLastError.isNullOrBlank() ->
                    "Shizuku error: $shizukuLastError"
                shizukuStatus == ShizukuLiveUpdateStatus.READY ->
                    "Sets the notification channel to silent and restores it when dismissed"
                shizukuStatus == ShizukuLiveUpdateStatus.NEEDS_PERMISSION ->
                    "Allow LarpDot in Shizuku to silence notifications"
                shizukuStatus == ShizukuLiveUpdateStatus.PERMISSION_DENIED ->
                    "Shizuku permission denied — enable LarpDot in Shizuku"
                else -> "Start Shizuku to silence notifications"
            },
            icon = LarpIcons.VolumeOff,
            checked = rule.minimizeNotification,
            onCheckedChange = { minimize ->
                save(rule.copy(minimizeNotification = minimize))
                if (minimize && shizukuStatus == ShizukuLiveUpdateStatus.NEEDS_PERMISSION) {
                    ShizukuLiveUpdateSuppressor.requestPermission()
                } else if (shizukuStatus == ShizukuLiveUpdateStatus.READY) {
                    NotificationAccessService.reconcileLiveUpdates()
                }
            },
        )
        AnimatedVisibility(
            visible = rule.minimizeNotification,
            enter = LarpMotion.reveal,
            exit = LarpMotion.conceal,
        ) {
            LarpSwitchRow(
                title = "Only when unlocked",
                subtitle = "Restore while locked so it still shows on the lock screen while hiding the status bar icon",
                icon = LarpIcons.Lock,
                checked = rule.minimizeOnlyWhenUnlocked,
                onCheckedChange = { onlyWhenUnlocked ->
                    save(rule.copy(minimizeOnlyWhenUnlocked = onlyWhenUnlocked))
                    if (shizukuStatus == ShizukuLiveUpdateStatus.READY) {
                        NotificationAccessService.reconcileLiveUpdates()
                    }
                },
            )
        }
        if (needsShizuku) {
            ShizukuLiveUpdateActionButton(status = shizukuStatus)
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (conditions.isEmpty()) {
                Text(
                    "Matches notifications from the selected apps. Add conditions to filter by title, description, or channel.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                conditions.forEachIndexed { index, condition ->
                    if (index > 0) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            LarpConnectedButtons(
                                options = CustomConditionJoin.entries.map { join ->
                                    LarpButtonOption(
                                        label = join.label,
                                        checked = condition.join == join,
                                        onCheckedChange = {
                                            saveConditions(
                                                conditions.mapIndexed { i, item ->
                                                    if (i == index) item.copy(join = join) else item
                                                },
                                            )
                                        },
                                    )
                                },
                                modifier = Modifier.width(164.dp),
                            )
                        }
                    }

                    val patternValid = remember(condition.pattern) { isValidNotificationPattern(condition.pattern) }
                    val maxLen = if (condition.field == CustomNotificationField.TEXT) 1000 else 250
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LarpConnectedButtons(
                                    options = CustomNotificationField.entries.map { field ->
                                        LarpButtonOption(
                                            label = field.label,
                                            checked = condition.field == field,
                                            onCheckedChange = {
                                                saveConditions(
                                                    conditions.mapIndexed { i, item ->
                                                        if (i == index) item.copy(field = field) else item
                                                    },
                                                )
                                            },
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = {
                                        saveConditions(conditions.filterIndexed { i, _ -> i != index })
                                    },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = LarpIcons.DeleteOutline,
                                        contentDescription = "Remove condition",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            LarpConnectedButtons(
                                options = CustomNotificationOperator.entries.map { operator ->
                                    LarpButtonOption(
                                        label = operator.label.replaceFirstChar { it.titlecase() },
                                        checked = condition.operator == operator,
                                        onCheckedChange = {
                                            saveConditions(
                                                conditions.mapIndexed { i, item ->
                                                    if (i == index) item.copy(operator = operator) else item
                                                },
                                            )
                                        },
                                    )
                                },
                            )

                            OutlinedTextField(
                                value = condition.pattern,
                                onValueChange = { value ->
                                    saveConditions(
                                        conditions.mapIndexed { i, item ->
                                            if (i == index) item.copy(pattern = value.take(maxLen)) else item
                                        },
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = condition.field != CustomNotificationField.TEXT,
                                isError = !patternValid,
                                label = { Text("${condition.field.label} ${condition.operator.label}") },
                                supportingText = if (!patternValid) {
                                    { Text("Invalid regex") }
                                } else null,
                            )
                        }
                    }
                }
            }

            FilledTonalButton(
                shapes = ButtonDefaults.shapes(),
                onClick = {
                    val defaultJoin = conditions.lastOrNull()?.join ?: CustomConditionJoin.AND
                    saveConditions(
                        conditions + CustomNotificationCondition(
                            field = CustomNotificationField.TITLE,
                            operator = CustomNotificationOperator.CONTAINS,
                            pattern = "",
                            join = if (conditions.isEmpty()) CustomConditionJoin.AND else defaultJoin,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(LarpIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add condition")
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    saveConditions(
                        conditions + CustomNotificationCondition(
                            field = CustomNotificationField.TITLE,
                            operator = CustomNotificationOperator.CONTAINS,
                            pattern = "(*)",
                            join = CustomConditionJoin.AND,
                        ),
                    )
                }) { Text("+ Capture (*)") }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    saveConditions(
                        conditions + CustomNotificationCondition(
                            field = CustomNotificationField.TITLE,
                            operator = CustomNotificationOperator.CONTAINS,
                            pattern = "(?<value>*)",
                            join = CustomConditionJoin.AND,
                        ),
                    )
                }) { Text("+ Named (?<value>*)") }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    saveConditions(
                        conditions + CustomNotificationCondition(
                            field = CustomNotificationField.TEXT,
                            operator = CustomNotificationOperator.NOT_CONTAINS,
                            pattern = "",
                            join = CustomConditionJoin.AND,
                        ),
                    )
                }) { Text("+ Exclude text") }
            }

            val capturePlaceholders = remember(rule) { rule.declaredCapturePlaceholders() }
            if (capturePlaceholders.isNotEmpty()) {
                Text(
                    "Captured placeholders: ${capturePlaceholders.joinToString(", ") { "{$it}" }} (available in wing and expanded text).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            LiveNotificationRuleTestCard(rule = rule)
            Text(
                "Supports * and ? wildcards, (...) capture groups (e.g. Get off in (*) stops), or /regex/ with (?<name>...). AND binds before OR.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (choosingApps) {
        val recent by CustomIslandNotifications.recent.collectAsState()
        val recentPackages = remember(recent) { recent.map { it.packageName }.distinct() }
        NotificationAppsPicker(
            selectedPackages = packages,
            recentPackages = recentPackages,
            onDismiss = { choosingApps = false },
            onApply = {
                save(rule.withSourcePackages(it))
                choosingApps = false
            },
        )
    }
    if (picking) {
        val recent by CustomIslandNotifications.recent.collectAsState()
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Recent notifications") },
            text = {
                if (recent.isEmpty()) Text("No recent notifications. Notification access is required.")
                else LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(recent, key = { it.key }) { item ->
                        TextButton(shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth(), onClick = {
                            val updated = when {
                                packages.isEmpty() -> rule.withSourcePackages(listOf(item.packageName)).copy(
                                    channelId = item.channelId,
                                    conditions = listOfNotNull(item.title.takeIf(String::isNotBlank)?.let { title ->
                                        CustomNotificationCondition(
                                            field = CustomNotificationField.TITLE,
                                            operator = CustomNotificationOperator.CONTAINS,
                                            pattern = title,
                                        )
                                    }),
                                )
                                item.packageName == rule.packageName -> rule.copy(channelId = item.channelId)
                                else -> rule.withSourcePackages(packages + item.packageName)
                            }
                            save(updated)
                            picking = false
                        }) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(item.title.ifBlank { item.packageName }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val meta = if (item.hasCustomContent) "${item.packageName} • Custom content" else item.packageName
                                Text(meta, style = MaterialTheme.typography.labelSmall)
                                if (item.text.isNotBlank()) Text(item.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NotificationAppsPicker(
    selectedPackages: List<String>,
    recentPackages: List<String>,
    onDismiss: () -> Unit,
    onApply: (List<String>) -> Unit,
) {
    val context = LocalContext.current
    val installed = rememberLaunchableApps()
    var selected by rememberSaveable { mutableStateOf(LinkedHashSet(selectedPackages)) }
    var query by rememberSaveable { mutableStateOf("") }
    val apps = remember(context, installed, recentPackages, selectedPackages) {
        val known = installed.orEmpty()
        val knownPackages = known.map { it.first }.toSet()
        val extra = (recentPackages + selectedPackages).distinct()
            .filter { it.isNotBlank() && it !in knownPackages }
            .map { it to resolveAppLabel(context, it) }
        (known + extra).sortedBy { it.second.lowercase() }
    }
    val filtered = remember(apps, query) {
        if (query.isEmpty()) apps
        else apps.filter { (packageName, label) ->
            label.contains(query, ignoreCase = true) || packageName.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose apps") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Notifications from any selected app can trigger this island.")
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filtered.isEmpty()) {
                    Text(if (installed == null) "Loading apps…" else "No matching apps")
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(filtered, key = { it.first }) { (packageName, label) ->
                            val checked = packageName in selected
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .toggleable(checked, role = Role.Checkbox) { enabled ->
                                        selected = LinkedHashSet(selected).apply {
                                            if (enabled) add(packageName) else remove(packageName)
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked, onCheckedChange = null)
                                Column {
                                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (label != packageName) {
                                        Text(packageName, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = { onApply(selected.toList()) }) {
                Text("Apply (${selected.size})")
            }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LiveNotificationRuleTestCard(
    rule: CustomNotificationRule,
) {
    val activeMap by CustomIslandNotifications.active.collectAsState()
    val recentNotifications by CustomIslandNotifications.recent.collectAsState()
    val activeNotifications = remember(activeMap) { activeMap.values.toList() }
    val activeMatches = remember(rule, activeNotifications) {
        activeNotifications.filter(rule::matches)
    }
    val recentFromApps = remember(rule, recentNotifications) {
        if (rule.sourcePackages.isEmpty() && rule.requireCustomContent) recentNotifications
        else recentNotifications.filter { rule.matchesPackage(it.packageName) }
    }
    val recentMatches = remember(rule, recentFromApps) {
        recentFromApps.filter(rule::matches)
    }
    val sampleMatch = activeMatches.firstOrNull() ?: recentMatches.firstOrNull()
    val sampleCaptures = remember(rule, sampleMatch) {
        sampleMatch?.let(rule::extractCaptures).orEmpty()
            .filterKeys { !it.startsWith("group") }
    }
    val statusText = when {
        activeMatches.isNotEmpty() ->
            "Matches ${activeMatches.size} active notification${if (activeMatches.size == 1) "" else "s"}"
        recentMatches.isNotEmpty() ->
            "Matches ${recentMatches.size} recent notification${if (recentMatches.size == 1) "" else "s"}"
        recentFromApps.isNotEmpty() ->
            if (rule.sourcePackages.isEmpty()) "No recent notifications with custom content"
            else "No match against ${recentFromApps.size} recent notification${if (recentFromApps.size == 1) "" else "s"} from the selected apps"
        else ->
            if (rule.sourcePackages.isEmpty()) "No recent notifications seen yet"
            else "No recent notifications seen from the selected apps yet"
    }
    val statusColor = when {
        activeMatches.isNotEmpty() || recentMatches.isNotEmpty() -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "Live Rule Test",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor,
            )
            if (sampleMatch != null) {
                if (sampleMatch.title.isNotBlank()) {
                    Text(
                        text = sampleMatch.title,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (sampleMatch.text.isNotBlank()) {
                    Text(
                        text = sampleMatch.text,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (sampleCaptures.isNotEmpty()) {
                    val formatted = sampleCaptures.entries.joinToString(" • ") { (k, v) -> "{$k} = \"$v\"" }
                    Text(
                        text = formatted,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
