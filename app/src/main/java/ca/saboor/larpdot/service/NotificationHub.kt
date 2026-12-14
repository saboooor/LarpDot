package ca.saboor.larpdot.service

import android.content.Context
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext

internal object NotificationHub {
    data class Group(val pkg: String, val label: String, val icon: android.graphics.Bitmap?, val items: List<CustomNotification>)
    val groups = MutableStateFlow<List<Group>>(emptyList())

    private fun visible(c: Context, n: CustomNotification) = n.packageName != c.packageName &&
        !OverlayPreferences.isPackageBlacklisted(n.packageName) &&
        !ActivityMuteStore.isMutedOrSnoozed(n.key, n.packageName, n.channelId)

    suspend fun observe(c: Context) {
        try {
            combine(CustomIslandNotifications.active, OverlayPreferences.blacklistedPackagesFlow,
                OverlayPreferences.appBlacklistEnabledFlow, ActivityMuteStore.versionFlow,
                OverlayPreferences.mutedNotificationChannelsFlow) { all, _, _, _, _ -> all }
                .collectLatest { all ->
                    val sorted = withContext(Dispatchers.IO) {
                        all.values.filter { visible(c, it) }.sortedByDescending { it.postedAt }
                            .groupBy { it.packageName }.map { (pkg, items) ->
                                Group(pkg, NotificationActivityState.getOrLoadAppLabel(c, pkg),
                                    NotificationActivityState.getOrLoadAppIcon(c, pkg) ?: items.first().smallIcon?.let { loadNotificationSmallIconBitmap(c, it) }, items)
                            }
                    }
                    groups.value = sorted
                    val count = sorted.sumOf { it.items.size }
                    publishGlance(IslandGlances.HUB, if (count == 0) null else glance(IslandGlances.HUB, "Notifications",
                        "Notification hub", "$count active notifications", if (sorted.size > 3) "+${sorted.size - 3}" else count.toString(),
                        sorted.first().items.first().postedAt))
                }
        } finally {
            groups.value = emptyList()
            publishGlance(IslandGlances.HUB, null)
        }
    }

    fun open(c: Context, key: String) = NotificationActionUnlock.run(c) {
        CustomIslandNotifications.active.value[key]?.takeIf { visible(c, it) }?.let {
            NotificationActivityState.open(c, it.packageName, it.contentIntent)
        }
    }
}
