@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.activity.compose.BackHandler
import ca.saboor.larpdot.service.getApplicationInfoCompat
import ca.saboor.larpdot.service.queryIntentActivitiesCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.BindSubPageTopBar
import ca.saboor.larpdot.ui.components.LarpAppIcon
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.withFloatingNavigationPadding
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class AppEntry(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
)

private enum class BlacklistFilter(val label: String, val icon: ImageVector) {
    ALL("All", LarpIcons.Apps),
    USER("User", LarpIcons.Android),
    BLACKLISTED("Blocked", LarpIcons.Block),
}

@Composable
fun AppBlacklistScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)

    val blacklistedPackages by OverlayPreferences.blacklistedPackagesFlow.collectAsState()
    val appBlacklistEnabled by OverlayPreferences.appBlacklistEnabledFlow.collectAsState()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showClearDialog by rememberSaveable(blacklistedPackages) { mutableStateOf(false) }
    var selectedFilterIndex by rememberSaveable { mutableIntStateOf(0) }
    val currentFilter = BlacklistFilter.entries[selectedFilterIndex]

    var appList by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivitiesCompat(mainIntent)

            val ourPkg = context.packageName
            val seenPackages = mutableSetOf<String>()
            val result = mutableListOf<AppEntry>()

            for (resolve in resolveInfos) {
                val pkg = resolve.activityInfo?.packageName ?: continue
                if (pkg == ourPkg || !seenPackages.add(pkg)) continue

                val label = runCatching { resolve.loadLabel(pm).toString() }.getOrDefault(pkg)
                val isSystem = runCatching {
                    (resolve.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                }.getOrDefault(false)

                result.add(AppEntry(packageName = pkg, label = label, isSystemApp = isSystem))
            }

            // Include any currently blacklisted packages even if not a standard launcher activity
            val blacklisted = OverlayPreferences.getBlacklistedPackages(context)
            for (pkg in blacklisted) {
                if (pkg != ourPkg && seenPackages.add(pkg)) {
                    val appInfo = runCatching { pm.getApplicationInfoCompat(pkg) }.getOrNull()
                    val label = appInfo?.let { pm.getApplicationLabel(it).toString() } ?: pkg
                    val isSystem = appInfo?.let { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 } ?: false
                    result.add(AppEntry(packageName = pkg, label = label, isSystemApp = isSystem))
                }
            }

            result.sortedBy { it.label.lowercase() }
        }
        appList = list
        isLoading = false
    }

    val filterBlacklistKey = if (currentFilter == BlacklistFilter.BLACKLISTED) blacklistedPackages else null
    val filteredApps = remember(appList, searchQuery, currentFilter, filterBlacklistKey) {
        val trimmedQuery = searchQuery.trim()
        appList.filter { app ->
            val matchesFilter = when (currentFilter) {
                BlacklistFilter.ALL -> true
                BlacklistFilter.USER -> !app.isSystemApp
                BlacklistFilter.BLACKLISTED -> filterBlacklistKey?.contains(app.packageName) == true
            }
            val matchesQuery = trimmedQuery.isEmpty() ||
                app.label.contains(trimmedQuery, ignoreCase = true) ||
                app.packageName.contains(trimmedQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    BindSubPageTopBar(
        key = "app_blacklist",
        title = "App Blacklist",
        subtitle = if (blacklistedPackages.isEmpty()) {
            "No apps blacklisted"
        } else {
            "${blacklistedPackages.size} app${if (blacklistedPackages.size == 1) "" else "s"} blacklisted"
        },
        onBack = onBack,
        actions = if (blacklistedPackages.isNotEmpty()) {
            {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { showClearDialog = true }) {
                    Text("Clear All")
                }
            }
        } else null,
    )

    if (showClearDialog && blacklistedPackages.isNotEmpty()) {
        val count = blacklistedPackages.size
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.blacklist_clear_title)) },
            text = { Text(pluralStringResource(R.plurals.blacklist_clear_message, count, count)) },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        showClearDialog = false
                        OverlayPreferences.clearBlacklistedPackages(context)
                    },
                ) {
                    Text(stringResource(R.string.blacklist_clear))
                }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
    ) {
        LarpCard {
            LarpSwitchRow(
                title = "Enable App Blacklist",
                subtitle = "Hide media and notifications from selected apps",
                icon = LarpIcons.Block,
                checked = appBlacklistEnabled,
                onCheckedChange = { OverlayPreferences.setAppBlacklistEnabled(context, it) },
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    text = "Search apps",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = LarpIcons.Search,
                    contentDescription = "Search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = LarpIcons.Clear,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedBorderColor = Color.Transparent,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
            ),
        )

        Spacer(modifier = Modifier.height(10.dp))

        LarpConnectedButtons(
            options = BlacklistFilter.entries.mapIndexed { index, filter ->
                LarpButtonOption(
                    checked = selectedFilterIndex == index,
                    label = filter.label,
                    icon = filter.icon,
                    onCheckedChange = { selectedFilterIndex = index },
                )
            },
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator(modifier = Modifier.size(32.dp))
            }
        } else if (filteredApps.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (searchQuery.isNotEmpty()) {
                        "No matching apps"
                    } else if (currentFilter == BlacklistFilter.BLACKLISTED) {
                        "No blocked apps"
                    } else {
                        "No apps found"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 6.dp).withFloatingNavigationPadding(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(filteredApps, key = { it.packageName }) { app ->
                    val isBlacklisted = blacklistedPackages.contains(app.packageName)

                    LarpListItem(
                        title = app.label,
                        subtitle = app.packageName,
                        highlighted = isBlacklisted,
                        modifier = Modifier.animateItem(placementSpec = null),
                        leading = {
                            LarpAppIcon(
                                packageName = app.packageName,
                                contentDescription = app.label,
                                size = 38.dp,
                                cornerRadius = 10.dp,
                                fallbackIcon = LarpIcons.Android,
                                fallbackContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            )
                        },
                        onClick = {
                            OverlayPreferences.toggleBlacklistedPackage(context, app.packageName)
                        },
                        trailing = {
                            Switch(
                                checked = isBlacklisted,
                                onCheckedChange = {
                                    OverlayPreferences.toggleBlacklistedPackage(context, app.packageName)
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}
