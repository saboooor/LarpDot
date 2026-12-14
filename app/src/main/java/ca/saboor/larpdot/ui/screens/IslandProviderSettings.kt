package ca.saboor.larpdot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.IslandProviders
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.SectionHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

@Composable
internal fun rememberInstalledIslandProviders(): List<IslandProviders.Provider>? {
    val context = LocalContext.current
    val providers by produceState<List<IslandProviders.Provider>?>(null, context) {
        IslandProviders.packageChanges(context).collectLatest {
            value = withContext(Dispatchers.IO) { IslandProviders.discover(context) }
        }
    }
    return providers
}

@Composable
internal fun IslandProviderSettings(installed: List<IslandProviders.Provider>?) {
    val context = LocalContext.current
    val revision by IslandProviders.revision.collectAsState()
    val sessions by IslandProviders.optionSessions.collectAsState()
    SectionHeader("Island providers")
    LarpCard {
        if (installed == null) {
            Text("Looking for installed providers…")
        } else if (installed.isEmpty()) {
            Text("No installed apps offer a LarpDot island provider.")
        } else {
            val activities by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
            Text("Choose which apps can show cards, actions and song attachments while your phone is unlocked.")
            if (!activities.enabled) Text("Turn on Live Activities to display approved providers.")
            installed.forEach { provider ->
                key(provider.component) {
                    val approved = remember(provider, revision) { IslandProviders.approved(context, provider) }
                    LarpDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().toggleable(
                            value = approved,
                            role = Role.Switch,
                            onValueChange = { IslandProviders.approve(context, provider, it) },
                        ).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(provider.label, style = MaterialTheme.typography.titleMedium)
                            Text(provider.component.flattenToShortString(), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = approved, onCheckedChange = null)
                    }
                    if (approved) sessions[provider.grant]?.let { session ->
                        for (option in session.options) key(option.id) {
                            Row(Modifier.fillMaxWidth().toggleable(value = option.checked, role = Role.Switch,
                                onValueChange = { session.set(option.id, it) }).padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(option.label, Modifier.weight(1f).padding(end = 12.dp))
                                Switch(checked = option.checked, onCheckedChange = null)
                            }
                        }
                    }
                }
            }
        }
    }
}
