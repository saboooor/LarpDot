package ca.saboor.larpdot.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ShizukuAccessState
import ca.saboor.larpdot.service.ShizukuCompat
import ca.saboor.larpdot.service.ShizukuLiveUpdateSuppressor
import ca.saboor.larpdot.service.customIslandDisplayInfo
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.SectionHeader
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion

@Composable
internal fun ShizukuSettings() {
    val custom by CustomIslandStore.settings.collectAsState()
    val notificationIslands = custom.islands.filter {
        it.visibility == CustomIslandVisibility.CONDITIONAL && it.condition == CustomIslandCondition.NOTIFICATION
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LarpCard {
            AccessDetails()
            NotificationSettingsError()
        }
        SectionHeader("Optional features")
        LarpCard {
            HideRightStatusBarIconsSettings(showAccess = false)
            if (Build.VERSION.SDK_INT >= 28) {
                LarpDivider()
                ProximityWakeSetting()
                if (ShizukuLiveUpdateSuppressor.isSupportedApi()) {
                    LarpDivider()
                    LiveUpdateShizukuSettings()
                }
            }
        }
        LarpCard {
            Text("Custom islands", style = MaterialTheme.typography.titleMedium)
            if (notificationIslands.isEmpty()) {
                Detail("Add a notification condition to a custom island to control its sound here.")
            }
            notificationIslands.forEachIndexed { index, island ->
                if (index > 0) LarpDivider()
                CustomIslandSilenceSetting(island)
            }
        }
        SectionHeader("Automatic features")
        LarpCard {
            if (ShizukuLiveUpdateSuppressor.isSupportedApi()) {
                LiveUpdateInfo()
                LarpDivider()
            }
            if (Build.VERSION.SDK_INT >= 33) {
                Feature(LarpIcons.GraphicEq, "Music visualizer", "With audio permission, uses Shizuku to read playback when Android’s visualizer is unavailable.")
                LarpDivider()
                Feature(LarpIcons.VolumeUp, "Lock screen volume panel", "Detects the system volume panel so islands can hide while it’s open.")
                LarpDivider()
            }
            if (Build.VERSION.SDK_INT >= 31) {
                Feature(LarpIcons.Earbuds, "Earbud batteries", "With Nearby Devices access, looks up battery levels for each earbud and the case when available.")
                LarpDivider()
            }
            if (Build.VERSION.SDK_INT >= 28) {
                Feature(LarpIcons.DoNotDisturbOn, "Do Not Disturb", "Looks up the name of the active mode.")
                LarpDivider()
                Feature(LarpIcons.TouchApp, "Quick Settings", "Passes taps through the swipe area when Accessibility can’t.")
                LarpDivider()
            }
            Feature(LarpIcons.WifiTethering, "Hotspot", "Counts devices connected to your hotspot.")
        }
    }
}

@Composable
private fun Detail(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Feature(icon: ImageVector, title: String, description: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Detail(description)
        }
    }
}

@Composable
internal fun ShizukuAccessDetails(showReady: Boolean = true) = AccessDetails(showReady)

@Composable
private fun AccessDetails(showReady: Boolean = true) {
    val status by ShizukuCompat.status.collectAsState()
    if (!showReady && status == ShizukuAccessState.READY) return
    val message = when (status) {
        ShizukuAccessState.NOT_RUNNING -> "Install or start Shizuku, then return here to allow access."
        ShizukuAccessState.UNSUPPORTED -> "Update Shizuku to use these features."
        ShizukuAccessState.NEEDS_PERMISSION -> "Allow LarpDot to use Shizuku on this device."
        ShizukuAccessState.PERMISSION_DENIED -> "Enable LarpDot in Shizuku’s authorized apps."
        ShizukuAccessState.READY -> "Access granted. Manage access in Shizuku."
    }
    Feature(LarpIcons.Security, "Shizuku access", message)
    ShizukuAccessButton(status)
}

@Composable
internal fun ProximityWakeSetting(showAccess: Boolean = false) {
    val context = LocalContext.current
    val wake by OverlayPreferences.wakeOnProximityBlackoutFlow.collectAsState()
    LarpSwitchRow(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        title = "Wake screen during calls",
        subtitle = "When unlocked, try to keep the screen on until you uncover the call sensor. Leave this off if you hold the phone to your ear.",
        icon = LarpIcons.Call,
        checked = wake,
        onCheckedChange = { OverlayPreferences.setWakeOnProximityBlackoutEnabled(context, it) },
    )
    if (showAccess && wake) AccessDetails(showReady = false)
}

@Composable
private fun NotificationSettingsError() {
    val status by ShizukuCompat.status.collectAsState()
    val error by ShizukuLiveUpdateSuppressor.lastError.collectAsState()
    if (status == ShizukuAccessState.READY && !error.isNullOrBlank()) {
        Text("Notification settings error • $error", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LiveUpdateInfo() {
    val count by ShizukuLiveUpdateSuppressor.suppressedCount.collectAsState()
    Feature(
        LarpIcons.NotificationsActive,
        "Live Update icons",
        "Hides an app’s duplicate Live Updates in the status bar while its island is active. Restores the app’s setting when its last update ends.",
    )
    if (count > 0) Detail("Apps with hidden Live Updates • $count")
}

@Composable
internal fun LiveUpdateShizukuSettings(showAccess: Boolean = false) {
    val context = LocalContext.current
    val settings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    if (showAccess) {
        LiveUpdateInfo()
        AccessDetails(showReady = false)
        NotificationSettingsError()
    }
    SilenceSettings(
        title = if (showAccess) "Silence Notification" else "Silence Live Updates",
        enabled = settings.minimizeStatusBarLiveUpdates,
        unlockedOnly = settings.minimizeStatusBarLiveUpdatesOnlyWhenUnlocked,
    ) { silence, unlockedOnly ->
        OverlayPreferences.setNotificationActivitySettings(
            context,
            OverlayPreferences.notificationActivitySettingsFlow.value.copy(
                minimizeStatusBarLiveUpdates = silence,
                minimizeStatusBarLiveUpdatesOnlyWhenUnlocked = unlockedOnly,
            ),
        )
    }
}

@Composable
internal fun CustomIslandSilenceSetting(island: CustomIsland, showAccess: Boolean = false) {
    val context = LocalContext.current
    val rule = island.notificationRule
    val title = if (showAccess) "Silence notification" else remember(context, island) {
        val name = customIslandDisplayInfo(island, resolveAppName = { resolveAppLabel(context, it) }) { null }.title
        "Silence $name"
    }
    SilenceSettings(title, rule.minimizeNotification, rule.minimizeOnlyWhenUnlocked) { silence, unlockedOnly ->
        CustomIslandStore.setNotificationRule(
            island.id,
            rule.copy(minimizeNotification = silence, minimizeOnlyWhenUnlocked = unlockedOnly),
        )
    }
    if (showAccess && rule.minimizeNotification) {
        AccessDetails(showReady = false)
        NotificationSettingsError()
    }
}

@Composable
private fun SilenceSettings(
    title: String,
    enabled: Boolean,
    unlockedOnly: Boolean,
    update: (Boolean, Boolean) -> Unit,
) {
    LarpSwitchRow(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        title = title,
        subtitle = "Silence the entire notification channel while the island is active.",
        icon = LarpIcons.VolumeOff,
        checked = enabled,
        onCheckedChange = { update(it, unlockedOnly) },
    )
    AnimatedVisibility(visible = enabled, enter = LarpMotion.reveal, exit = LarpMotion.conceal) {
        LarpSwitchRow(
            modifier = Modifier.semantics(mergeDescendants = true) {},
            title = "Only When Unlocked",
            subtitle = "Restore the channel while the phone is locked.",
            icon = LarpIcons.Lock,
            checked = unlockedOnly,
            onCheckedChange = { update(enabled, it) },
        )
    }
}
