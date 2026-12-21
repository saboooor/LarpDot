@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandNotifications
import ca.saboor.larpdot.service.queryIntentActivitiesCompat
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandTapAction
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomNotificationRule
import ca.saboor.larpdot.service.CustomUpdateField
import ca.saboor.larpdot.service.CustomUpdateFilter
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.overlay.customIslandSources
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CustomIslandBehaviorSettings(island: CustomIsland) {
    val options = if (island.isSwipeDownOnly) {
        listOf(CustomIslandTapAction.OPEN_APP, CustomIslandTapAction.NONE)
    } else CustomIslandTapAction.entries
    val selected = island.tapAction.takeIf { it in options } ?: CustomIslandTapAction.NONE
    LarpCard {
        Text("Tap action", style = MaterialTheme.typography.titleMedium)
        LarpConnectedButtons(
            options = options.map { action ->
                LarpButtonOption(action.label, checked = selected == action) {
                    CustomIslandStore.setTapAction(island.id, action)
                }
            },
            scrollable = true,
        )
        when (selected) {
            CustomIslandTapAction.OPEN_APP -> CustomTapAppOption(island)
            CustomIslandTapAction.OPEN_NOTIFICATION, CustomIslandTapAction.RUN_NOTIFICATION_ACTION -> {
                val hasNotificationSource = island.visibility == CustomIslandVisibility.CONDITIONAL &&
                    (island.condition == CustomIslandCondition.LIVE_ACTIVITY || island.condition == CustomIslandCondition.NOTIFICATION)
                if (!hasNotificationSource) {
                    Text("Choose a Notification or Live Activity condition to use this action.", style = MaterialTheme.typography.bodySmall)
                } else if (island.tapAction == CustomIslandTapAction.RUN_NOTIFICATION_ACTION) {
                    CustomTapNotificationAction(island)
                }
            }
            else -> Unit
        }
        if (island.hasExpandedContent && !island.isSwipeDownOnly) {
            Text("Long-press to open the expanded island.", style = MaterialTheme.typography.bodySmall)
        }
        if (island.isSwipeDownOnly) {
            SwipeDownGestureSettings()
        } else if (island.visibility == CustomIslandVisibility.CONDITIONAL && island.condition == CustomIslandCondition.NOTIFICATION) {
            AutoAlertModeSelectorRow(
                title = "On show", subtitle = "When a matching notification first appears",
                mode = island.effectiveAlertMode, onModeChange = { CustomIslandStore.setAlertMode(island.id, it) },
            )
            AutoAlertModeSelectorRow(
                title = "On update", subtitle = "When the matching notification changes",
                mode = island.effectiveUpdateAlertMode, onModeChange = { CustomIslandStore.setUpdateAlertMode(island.id, it) },
            )
            if (island.effectiveUpdateAlertMode != AutoAlertMode.OFF) {
                CustomUpdateFilterSelector(island.updateFilter, island.notificationRule, island.effectiveUpdateAlertMode) {
                    CustomIslandStore.setUpdateFilter(island.id, it)
                }
            }
        }
    }
}

@Composable
private fun CustomUpdateFilterSelector(
    filter: CustomUpdateFilter,
    rule: CustomNotificationRule,
    mode: AutoAlertMode,
    onChange: (CustomUpdateFilter) -> Unit,
) {
    val declared = remember(rule) { rule.declaredCapturePlaceholders() }
    val missing = remember(declared, filter.captures) { filter.captures - declared.toSet() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (mode == AutoAlertMode.ANNOUNCE) "Announcement triggers" else "Expansion triggers",
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            when {
                filter.anyUpdate -> "Any update includes reposts with unchanged text. Select fields to limit alerts."
                filter.fields.size + filter.captures.size > 1 -> "Triggers when any selected value changes."
                filter.fields.isNotEmpty() -> filter.fields.single().description
                else -> "Only when {${filter.captures.single()}} changes."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LarpConnectedButtons(
            singleSelection = false,
            maxButtonsPerRow = 2,
            options = buildList {
                add(LarpButtonOption("Any update", filter.anyUpdate, icon = LarpIcons.NotificationsActive) {
                    onChange(CustomUpdateFilter())
                })
                for (field in CustomUpdateField.entries) {
                    val icon = when (field) {
                        CustomUpdateField.TITLE -> LarpIcons.FormatSize
                        CustomUpdateField.CONTENT -> LarpIcons.ChatBubble
                        CustomUpdateField.PROGRESS -> LarpIcons.DonutLarge
                        CustomUpdateField.ACTIONS -> LarpIcons.TouchApp
                        CustomUpdateField.SENDER -> LarpIcons.Share
                        CustomUpdateField.MESSAGES -> LarpIcons.ChatBubble
                        CustomUpdateField.CHANNEL -> LarpIcons.Layers
                    }
                    add(LarpButtonOption(field.label, field in filter.fields, icon = icon) { checked ->
                        onChange(filter.copy(fields = if (checked) filter.fields + field else filter.fields - field))
                    })
                }
            },
        )
        if (declared.isNotEmpty() || missing.isNotEmpty()) {
            Text("Captured values", style = MaterialTheme.typography.titleSmall)
            LarpConnectedButtons(
                singleSelection = false,
                maxButtonsPerRow = 2,
                options = (declared + missing).map { name ->
                    LarpButtonOption("{$name}", name in filter.captures, icon = LarpIcons.Tune) { checked ->
                        onChange(filter.copy(captures = if (checked) filter.captures + name else filter.captures - name))
                    }
                },
            )
            if (missing.isNotEmpty()) {
                Text(
                    "Remove ${missing.joinToString { "{$it}" }} or add the missing values back under Condition.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun CustomTapNotificationAction(island: CustomIsland) {
    val recent by CustomIslandNotifications.recent.collectAsState()
    val sources = customIslandSources(island)
    val labels = remember(island.condition, island.notificationRule, recent, sources.notificationActions) {
        val activeLabels = sources.notificationActions.map { it.title }
        val recentLabels = if (island.condition == CustomIslandCondition.NOTIFICATION) {
            recent.filter(island.notificationRule::matches).flatMap { it.actionLabels }
        } else emptyList()
        (activeLabels + recentLabels).distinct()
    }
    OutlinedTextField(
        island.notificationActionTitle,
        { CustomIslandStore.setNotificationActionTitle(island.id, it) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Action label") },
        singleLine = true,
    )
    if (labels.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEach { label ->
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { CustomIslandStore.setNotificationActionTitle(island.id, label) },
                ) {
                    Text(label)
                }
            }
        }
    }
}

@Composable
private fun CustomTapAppOption(island: CustomIsland) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val appName = remember(island.tapAppPackage, context) {
        island.tapAppPackage?.let { resolveAppLabel(context, it) }
    }
    OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { open = true }) {
        Icon(LarpIcons.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(appName ?: "Choose App")
    }
    if (appName != null) {
        TextButton(shapes = ButtonDefaults.shapes(), onClick = { CustomIslandStore.setTapAppPackage(island.id, null) }) {
            Icon(LarpIcons.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Use Source App")
        }
    } else {
        Text("Defaults to the app supplying the island’s content.", style = MaterialTheme.typography.bodySmall)
    }
    if (open) {
        CustomTapAppPicker(onDismiss = { open = false }) {
            CustomIslandStore.setTapAppPackage(island.id, it)
            open = false
        }
    }
}

@Composable
private fun CustomTapAppPicker(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val apps = rememberLaunchableApps()
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(apps, query) {
        val list = apps.orEmpty()
        if (query.isEmpty()) list
        else list.filter { (id, label) ->
            label.contains(query, ignoreCase = true) || id.contains(query, ignoreCase = true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose App") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text("Search apps") }, singleLine = true)
                if (filtered.isEmpty()) Text(if (apps == null) "Loading apps…" else "No matching apps")
                else LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(filtered, key = { it.first }) { (id, label) ->
                        TextButton(shapes = ButtonDefaults.shapes(), onClick = { onPick(id) }, modifier = Modifier.fillMaxWidth()) {
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun rememberLaunchableApps(): List<Pair<String, String>>? {
    val context = LocalContext.current
    return produceState<List<Pair<String, String>>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            runCatching {
                pm.queryIntentActivitiesCompat(intent)
                    .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                    .distinctBy { it.first }
                    .sortedBy { it.second.lowercase() }
            }.getOrDefault(emptyList())
        }
    }.value
}
