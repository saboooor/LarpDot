package ca.saboor.larpdot.service

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.content.edit
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.notification.NotificationActivityState
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal sealed class PromotedRestoreToken {
    data object NotificationManagerAllow : PromotedRestoreToken()
    data class AppOpMode(val mode: Int) : PromotedRestoreToken()

    fun serialize(): String = when (this) {
        NotificationManagerAllow -> "nm:allow"
        is AppOpMode -> "op:$mode"
    }

    companion object {
        fun deserialize(raw: String): PromotedRestoreToken? = when {
            raw == "nm:allow" -> NotificationManagerAllow
            raw.startsWith("op:") -> raw.removePrefix("op:").toIntOrNull()?.let(::AppOpMode)
            else -> null
        }
    }
}

internal data class MinimizedChannelRestoreToken(
    val originalImportance: Int,
    val wasUserLockedImportance: Boolean,
)

internal interface LiveUpdatePromotionBackend {
    fun isReady(): Boolean
    fun revokePromotion(packageName: String, uid: Int): PromotedRestoreToken?
    fun restorePromotion(packageName: String, uid: Int, token: PromotedRestoreToken): Boolean
    fun minimizeChannel(packageName: String, uid: Int, channelId: String): MinimizedChannelRestoreToken? = null
    fun upgradeMinimizedChannelToSilent(packageName: String, uid: Int, channelId: String): Boolean = true
    fun restoreChannel(
        packageName: String,
        uid: Int,
        channelId: String,
        token: MinimizedChannelRestoreToken,
    ): Boolean = true
    fun lastErrorMessage(): String? = null
}

internal data class PersistedSuppressedPackage(
    val packageName: String,
    val uid: Int,
    val restoreToken: PromotedRestoreToken,
)

internal data class PersistedMinimizedChannel(
    val packageName: String,
    val uid: Int,
    val channelId: String,
    val restoreToken: MinimizedChannelRestoreToken,
)

internal interface SuppressedPackageStore {
    fun load(): List<PersistedSuppressedPackage>
    fun save(entries: List<PersistedSuppressedPackage>)
    fun loadMinimizedChannels(): List<PersistedMinimizedChannel> = emptyList()
    fun saveMinimizedChannels(entries: List<PersistedMinimizedChannel>) {}
}

/**
 * Tracks promoted Live Update notification keys per package (and optionally per notification
 * channel) so revoking promotion or minimizing the channel does not trigger an immediate re-enable
 * when Android reposts the demoted notification under the same key.
 */
internal class LiveUpdateSuppressionTracker(
    private val ownPackageName: String,
    private val backend: LiveUpdatePromotionBackend,
    private val store: SuppressedPackageStore? = null,
) {
    private data class SuppressedEntry(
        val uid: Int,
        val restoreToken: PromotedRestoreToken,
    )

    private data class ChannelKey(
        val packageName: String,
        val channelId: String,
    )

    private data class MinimizedChannelEntry(
        val uid: Int,
        val restoreToken: MinimizedChannelRestoreToken,
    )

    private enum class ChannelMinimizeReason {
        LIVE_UPDATE,
        CUSTOM_ISLAND,
    }

    private val lock = Any()
    private val trackedKeysByPackage = mutableMapOf<String, MutableSet<String>>()
    private val packageByKey = mutableMapOf<String, String>()
    private val suppressedPackages = mutableMapOf<String, SuppressedEntry>()

    private val trackedKeysByChannel = mutableMapOf<ChannelKey, MutableSet<String>>()
    private val channelByKey = mutableMapOf<String, ChannelKey>()
    private val channelReasonsByKey = mutableMapOf<String, MutableSet<ChannelMinimizeReason>>()
    private val minimizedChannels = mutableMapOf<ChannelKey, MinimizedChannelEntry>()

    init {
        store?.load()?.forEach { entry ->
            suppressedPackages[entry.packageName] = SuppressedEntry(entry.uid, entry.restoreToken)
        }
        store?.loadMinimizedChannels()?.forEach { entry ->
            minimizedChannels[ChannelKey(entry.packageName, entry.channelId)] =
                MinimizedChannelEntry(entry.uid, entry.restoreToken)
        }
    }

    fun markPromotedKey(key: String, packageName: String, channelId: String = "") {
        if (packageName.isBlank() || packageName == ownPackageName) return
        synchronized(lock) {
            trackedKeysByPackage.getOrPut(packageName) { mutableSetOf() }.add(key)
            packageByKey[key] = packageName
            if (channelId.isNotBlank()) {
                val ck = ChannelKey(packageName, channelId)
                trackedKeysByChannel.getOrPut(ck) { mutableSetOf() }.add(key)
                channelByKey[key] = ck
                channelReasonsByKey.getOrPut(key) { mutableSetOf() }.add(ChannelMinimizeReason.LIVE_UPDATE)
            }
        }
    }

    private fun removeChannelReasonLocked(
        key: String,
        reason: ChannelMinimizeReason,
    ): Triple<ChannelKey, Int, MinimizedChannelRestoreToken>? {
        val reasons = channelReasonsByKey[key] ?: return null
        if (!reasons.remove(reason)) return null
        if (reasons.isNotEmpty()) return null
        return untrackChannelKeyLocked(key)?.let { ck ->
            minimizedChannels[ck]?.let { Triple(ck, it.uid, it.restoreToken) }
        }
    }

    /** Returns the channel when its last tracked notification is removed. */
    private fun untrackChannelKeyLocked(key: String): ChannelKey? {
        channelReasonsByKey.remove(key)
        val ck = channelByKey.remove(key) ?: return null
        val keys = trackedKeysByChannel[ck]
        keys?.remove(key)
        if (keys.isNullOrEmpty()) {
            trackedKeysByChannel.remove(ck)
            return ck
        }
        return null
    }

    fun onNotificationPosted(
        key: String,
        packageName: String,
        uid: Int,
        isPromoted: Boolean,
        enabled: Boolean,
        channelId: String = "",
        minimizeChannel: Boolean = false,
        minimizeForCustomIsland: Boolean = false,
    ) {
        if (packageName.isBlank() || packageName == ownPackageName) return
        if (!enabled && !minimizeForCustomIsland) {
            val (channelToRestore, hasSuppressedPackages) = synchronized(lock) {
                removeChannelReasonLocked(key, ChannelMinimizeReason.CUSTOM_ISLAND) to suppressedPackages.isNotEmpty()
            }
            if (channelToRestore != null) {
                restoreChannelsAndPersist(listOf(channelToRestore))
            }
            if (hasSuppressedPackages) {
                restorePromotionsOnly()
            }
            return
        }

        var channelToRestore: Triple<ChannelKey, Int, MinimizedChannelRestoreToken>? = null
        val (shouldRevokePromotion, shouldMinimizeChannel) = synchronized(lock) {
            val alreadyTrackedForLiveUpdate = key in packageByKey
            val trackForLiveUpdate = enabled && (isPromoted || alreadyTrackedForLiveUpdate)
            if (trackForLiveUpdate) {
                trackedKeysByPackage.getOrPut(packageName) { mutableSetOf() }.add(key)
                packageByKey[key] = packageName
            }

            val wantsLiveUpdateChannel = trackForLiveUpdate && minimizeChannel && channelId.isNotBlank()
            val wantsCustomChannel = minimizeForCustomIsland && channelId.isNotBlank()

            if (!wantsLiveUpdateChannel) {
                channelToRestore = removeChannelReasonLocked(key, ChannelMinimizeReason.LIVE_UPDATE) ?: channelToRestore
            }
            if (!wantsCustomChannel) {
                channelToRestore = removeChannelReasonLocked(key, ChannelMinimizeReason.CUSTOM_ISLAND) ?: channelToRestore
            }

            val ck = if (wantsLiveUpdateChannel || wantsCustomChannel) {
                ChannelKey(packageName, channelId).also {
                    val previousCk = channelByKey[key]
                    if (previousCk != null && previousCk != it) {
                        trackedKeysByChannel[previousCk]?.remove(key)
                        if (trackedKeysByChannel[previousCk].isNullOrEmpty()) {
                            trackedKeysByChannel.remove(previousCk)
                        }
                    }
                    trackedKeysByChannel.getOrPut(it) { mutableSetOf() }.add(key)
                    channelByKey[key] = it
                    val reasons = channelReasonsByKey.getOrPut(key) { mutableSetOf() }
                    if (wantsLiveUpdateChannel) reasons.add(ChannelMinimizeReason.LIVE_UPDATE)
                    if (wantsCustomChannel) reasons.add(ChannelMinimizeReason.CUSTOM_ISLAND)
                }
            } else null

            val revoke = trackForLiveUpdate && packageName !in suppressedPackages
            val minimize = ck != null && ck !in minimizedChannels
            revoke to minimize
        }

        if (channelToRestore != null) {
            restoreChannelsAndPersist(listOf(channelToRestore))
        }

        if ((!shouldRevokePromotion && !shouldMinimizeChannel) || !backend.isReady()) return

        if (shouldRevokePromotion) {
            val token = backend.revokePromotion(packageName, uid)
            if (token != null) {
                synchronized(lock) {
                    val stillTracked = trackedKeysByPackage[packageName]?.isNotEmpty() == true
                    if (!stillTracked) {
                        backend.restorePromotion(packageName, uid, token)
                    } else {
                        suppressedPackages[packageName] = SuppressedEntry(uid, token)
                        persistLocked()
                    }
                }
            }
        }

        if (shouldMinimizeChannel && channelId.isNotBlank()) {
            val ck = ChannelKey(packageName, channelId)
            val channelToken = backend.minimizeChannel(packageName, uid, channelId)
            if (channelToken != null) {
                synchronized(lock) {
                    val stillTracked = trackedKeysByChannel[ck]?.isNotEmpty() == true
                    if (!stillTracked) {
                        backend.restoreChannel(packageName, uid, channelId, channelToken)
                    } else {
                        minimizedChannels[ck] = MinimizedChannelEntry(uid, channelToken)
                        persistChannelsLocked()
                    }
                }
            }
        }
    }

    fun onNotificationRemoved(key: String) {
        val (packageToRestore, channelToRestore) = synchronized(lock) {
            val pkg = packageByKey.remove(key)
            val pkgRestore = if (pkg != null) {
                val keys = trackedKeysByPackage[pkg]
                keys?.remove(key)
                if (keys.isNullOrEmpty()) {
                    trackedKeysByPackage.remove(pkg)
                    suppressedPackages[pkg]?.let { Triple(pkg, it.uid, it.restoreToken) }
                } else null
            } else null

            val chRestore = untrackChannelKeyLocked(key)?.let { ck ->
                minimizedChannels[ck]?.let { Triple(ck, it.uid, it.restoreToken) }
            }

            pkgRestore to chRestore
        }

        if (channelToRestore != null) {
            restoreChannelsAndPersist(listOf(channelToRestore))
        }

        if (packageToRestore != null) {
            restorePackagesAndPersist(listOf(packageToRestore))
        }
    }

    fun reconcileActiveKeys(
        activeKeys: Set<String>,
        enabled: Boolean,
        minimizeChannel: Boolean = true,
        customIslandMinimizedKeys: Set<String> = emptySet(),
        eligibleKeys: Set<String> = activeKeys,
    ) {
        if (!enabled && customIslandMinimizedKeys.isEmpty()) {
            restoreAll()
            return
        }
        val packagesToRestore = mutableListOf<Triple<String, Int, PromotedRestoreToken>>()
        val channelsToRestore = synchronized(lock) {
            if (!enabled) {
                trackedKeysByPackage.clear()
                packageByKey.clear()
            } else {
                val stalePackageKeys = packageByKey.keys.filter { it !in activeKeys || it !in eligibleKeys }
                stalePackageKeys.forEach { staleKey ->
                    val pkg = packageByKey.remove(staleKey)
                    if (pkg != null) {
                        val keys = trackedKeysByPackage[pkg]
                        keys?.remove(staleKey)
                        if (keys.isNullOrEmpty()) trackedKeysByPackage.remove(pkg)
                    }
                }
            }

            val trackedChannelKeys = channelByKey.keys.toList()
            trackedChannelKeys.forEach { trackedKey ->
                val reasons = channelReasonsByKey[trackedKey]
                if (trackedKey !in activeKeys) {
                    untrackChannelKeyLocked(trackedKey)
                } else {
                    if (!enabled || !minimizeChannel || trackedKey !in eligibleKeys) {
                        reasons?.remove(ChannelMinimizeReason.LIVE_UPDATE)
                    }
                    if (trackedKey !in customIslandMinimizedKeys) {
                        reasons?.remove(ChannelMinimizeReason.CUSTOM_ISLAND)
                    }
                    if (reasons.isNullOrEmpty()) {
                        untrackChannelKeyLocked(trackedKey)
                    }
                }
            }

            suppressedPackages.forEach { (pkg, entry) ->
                if (trackedKeysByPackage[pkg].isNullOrEmpty()) {
                    packagesToRestore += Triple(pkg, entry.uid, entry.restoreToken)
                }
            }
            untrackedChannelsToRestoreLocked()
        }
        restoreChannelsAndPersist(channelsToRestore)
        restorePackagesAndPersist(packagesToRestore)
    }

    private fun restorePromotionsOnly() {
        val pkgEntries = synchronized(lock) {
            trackedKeysByPackage.clear()
            packageByKey.clear()
            suppressedPackages.entries.map { (pkg, entry) -> Triple(pkg, entry.uid, entry.restoreToken) }
        }
        restorePackagesAndPersist(pkgEntries, checkTracked = false)
    }

    fun restoreLiveUpdateChannels() {
        val channelsToRestore = synchronized(lock) {
            channelByKey.keys.toList().forEach { key ->
                val reasons = channelReasonsByKey[key]
                reasons?.remove(ChannelMinimizeReason.LIVE_UPDATE)
                if (reasons.isNullOrEmpty()) {
                    untrackChannelKeyLocked(key)
                }
            }
            untrackedChannelsToRestoreLocked()
        }
        restoreChannelsAndPersist(channelsToRestore)
    }

    private fun untrackedChannelsToRestoreLocked(): List<Triple<ChannelKey, Int, MinimizedChannelRestoreToken>> =
        minimizedChannels.mapNotNull { (channel, entry) ->
            if (trackedKeysByChannel[channel].isNullOrEmpty()) Triple(channel, entry.uid, entry.restoreToken) else null
        }

    fun hasPendingChannel(packageName: String, channelId: String, uid: Int): Boolean = synchronized(lock) {
        val channel = ChannelKey(packageName, channelId)
        minimizedChannels[channel]?.uid == uid && trackedKeysByChannel[channel].isNullOrEmpty()
    }

    fun retryPendingChannel(packageName: String, channelId: String, uid: Int) {
        val channel = ChannelKey(packageName, channelId)
        val token = synchronized(lock) {
            if (!hasPendingChannel(packageName, channelId, uid)) return
            minimizedChannels.getValue(channel).restoreToken
        }
        restoreChannelsAndPersist(listOf(Triple(channel, uid, token)))
    }

    fun restoreAllChannels() {
        val entries = synchronized(lock) {
            trackedKeysByChannel.clear()
            channelByKey.clear()
            channelReasonsByKey.clear()
            minimizedChannels.entries.map { (ck, entry) -> Triple(ck, entry.uid, entry.restoreToken) }
        }
        restoreChannelsAndPersist(entries, checkTracked = false)
    }

    fun restoreAll() {
        val (pkgEntries, channelEntries) = synchronized(lock) {
            trackedKeysByPackage.clear()
            packageByKey.clear()
            trackedKeysByChannel.clear()
            channelByKey.clear()
            channelReasonsByKey.clear()
            val pkgs = suppressedPackages.entries.map { (pkg, entry) -> Triple(pkg, entry.uid, entry.restoreToken) }
            val chs = minimizedChannels.entries.map { (ck, entry) -> Triple(ck, entry.uid, entry.restoreToken) }
            pkgs to chs
        }
        restoreChannelsAndPersist(channelEntries, checkTracked = false)
        restorePackagesAndPersist(pkgEntries, checkTracked = false)
    }

    private fun restoreChannelsAndPersist(
        entries: List<Triple<ChannelKey, Int, MinimizedChannelRestoreToken>>,
        checkTracked: Boolean = true,
    ) {
        if (entries.isEmpty()) return
        val restored = mutableListOf<ChannelKey>()
        entries.forEach { (ck, uid, token) ->
            if (backend.restoreChannel(ck.packageName, uid, ck.channelId, token)) {
                restored += ck
            }
        }
        if (restored.isEmpty()) return
        synchronized(lock) {
            var changed = false
            restored.forEach { ck ->
                if (!checkTracked || trackedKeysByChannel[ck].isNullOrEmpty()) {
                    if (minimizedChannels.remove(ck) != null) changed = true
                }
            }
            if (changed) persistChannelsLocked()
        }
    }

    private fun restorePackagesAndPersist(
        entries: List<Triple<String, Int, PromotedRestoreToken>>,
        checkTracked: Boolean = true,
    ) {
        if (entries.isEmpty()) return
        val restored = mutableListOf<String>()
        entries.forEach { (pkg, uid, token) ->
            if (backend.restorePromotion(pkg, uid, token)) {
                restored += pkg
            }
        }
        if (restored.isEmpty()) return
        synchronized(lock) {
            var changed = false
            restored.forEach { pkg ->
                if (!checkTracked || trackedKeysByPackage[pkg].isNullOrEmpty()) {
                    if (suppressedPackages.remove(pkg) != null) changed = true
                }
            }
            if (changed) persistLocked()
        }
    }

    /**
     * Upgrades any channels that were previously lowered to IMPORTANCE_MIN by older builds:
     * - Restores channels whose original importance was already silent (<= IMPORTANCE_LOW).
     * - Bumps channels whose original importance was alerting (> IMPORTANCE_LOW) from MIN to LOW.
     */
    fun upgradeLegacyMinimizedChannels(silentImportance: Int = NotificationManager.IMPORTANCE_LOW) {
        val snapshot = synchronized(lock) {
            minimizedChannels.entries.map { (ck, entry) -> Triple(ck, entry.uid, entry.restoreToken) }
        }
        if (snapshot.isEmpty() || !backend.isReady()) return
        val restored = mutableSetOf<ChannelKey>()
        snapshot.forEach { (ck, uid, token) ->
            if (token.originalImportance <= silentImportance) {
                if (backend.restoreChannel(ck.packageName, uid, ck.channelId, token)) {
                    restored += ck
                }
            } else {
                backend.upgradeMinimizedChannelToSilent(ck.packageName, uid, ck.channelId)
            }
        }
        if (restored.isNotEmpty()) {
            synchronized(lock) {
                restored.forEach { ck ->
                    minimizedChannels.remove(ck)
                    trackedKeysByChannel.remove(ck)?.forEach { key ->
                        channelByKey.remove(key)
                        channelReasonsByKey.remove(key)
                    }
                }
                persistChannelsLocked()
            }
        }
    }

    fun suppressedPackageNames(): Set<String> = synchronized(lock) { suppressedPackages.keys.toSet() }

    fun suppressedPackageCount(): Int = synchronized(lock) { suppressedPackages.size }

    fun minimizedChannelIds(): Set<Pair<String, String>> =
        synchronized(lock) { minimizedChannels.keys.map { it.packageName to it.channelId }.toSet() }

    fun isTrackedKey(key: String): Boolean = synchronized(lock) { key in packageByKey }

    fun isKeyTrackedForRemoval(key: String): Boolean = synchronized(lock) {
        key in packageByKey || key in channelByKey || key in channelReasonsByKey
    }

    private fun persistLocked() {
        store?.save(
            suppressedPackages.map { (pkg, entry) ->
                PersistedSuppressedPackage(pkg, entry.uid, entry.restoreToken)
            },
        )
    }

    private fun persistChannelsLocked() {
        store?.saveMinimizedChannels(
            minimizedChannels.map { (ck, entry) ->
                PersistedMinimizedChannel(ck.packageName, entry.uid, ck.channelId, entry.restoreToken)
            },
        )
    }
}

internal object ShizukuLiveUpdateSuppressor {
    private const val TAG = "ShizukuLiveUpdates"
    private const val PREFS_NAME = "larpdot_live_update_suppression"
    private const val KEY_SUPPRESSED_ENTRIES = "suppressed_entries"
    private const val KEY_MINIMIZED_CHANNELS = "minimized_channels"
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    // Notification.FLAG_PROMOTED_ONGOING = 262144 (0x00040000) in Android 16 (API 36).
    private const val FLAG_PROMOTED_ONGOING = 0x00040000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val _suppressedCount = MutableStateFlow(0)
    val suppressedCount: StateFlow<Int> = _suppressedCount.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private lateinit var notificationSettings: NotificationSettingsConnection
    private val cachedChannels = ConcurrentHashMap<Pair<String, String>, NotificationChannel>()

    @Volatile
    private var initialized = false

    @Volatile
    private var legacyChannelsUpgraded = false

    @Volatile
    private var tracker: LiveUpdateSuppressionTracker? = null

    fun isSupportedApi(): Boolean = Build.VERSION.SDK_INT >= 36

    fun isTrackedKey(key: String): Boolean = tracker?.isTrackedKey(key) == true

    private fun publishState() {
        _suppressedCount.value = tracker?.suppressedPackageCount() ?: 0
        _lastError.value = ShizukuPromotionBackend.lastErrorMessage()
    }

    private data class SuppressionInputs(
        val access: ShizukuAccessState,
        val hideDuplicates: Boolean,
        val silenceLiveUpdates: Boolean,
        val customRules: Set<CustomNotificationRule>,
        val eligibleKeys: Set<String> = emptySet(),
    )

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val appContext = context.applicationContext
        notificationSettings = NotificationSettingsConnection(appContext)
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        tracker = LiveUpdateSuppressionTracker(
            ownPackageName = appContext.packageName,
            backend = ShizukuPromotionBackend,
            store = PrefsSuppressedPackageStore(prefs),
        )
        publishState()

        scope.launch {
            // Recheck promotion when a card is muted, snoozed or excluded, even if
            // Android leaves the underlying notification posted.
            val eligibleKeys = NotificationActivityState.eligibleActivities.map { activities ->
                activities.filter { it.hasBackingNotification }.mapTo(mutableSetOf()) { it.key }
            }.distinctUntilChanged()
            combine(
                OverlayPreferences.isEnabledFlow,
                OverlayPreferences.notificationActivitySettingsFlow,
                CustomIslandStore.settings,
                ShizukuCompat.status,
                ScreenStateTracker.isDeviceLocked,
            ) { overlayEnabled, activitySettings, customSettings, shizukuStatus, deviceLocked ->
                val liveUpdatesActive = isSuppressionEnabled(overlayEnabled, activitySettings, shizukuStatus)
                val minimizeLiveUpdatesNow = liveUpdatesActive && shouldMinimizeChannelForLockState(
                    minimizeEnabled = activitySettings.minimizeStatusBarLiveUpdates,
                    onlyWhenUnlocked = activitySettings.minimizeStatusBarLiveUpdatesOnlyWhenUnlocked,
                    deviceLocked = deviceLocked,
                )
                // Track the actual rules. One island can stop silencing its channel
                // while another still has the option enabled.
                val rules = if (overlayEnabled) customSettings.activeIslands.mapNotNullTo(mutableSetOf()) { island ->
                    island.notificationRule.takeIf { rule ->
                        island.visibility == CustomIslandVisibility.CONDITIONAL &&
                            island.condition == CustomIslandCondition.NOTIFICATION &&
                            shouldMinimizeChannelForLockState(
                                rule.minimizeNotification, rule.minimizeOnlyWhenUnlocked, deviceLocked,
                            )
                    }
                } else emptySet()
                SuppressionInputs(shizukuStatus, liveUpdatesActive, minimizeLiveUpdatesNow, rules)
            }.combine(eligibleKeys) { policy, keys ->
                if (policy.hideDuplicates) policy.copy(eligibleKeys = keys) else policy
            }.distinctUntilChanged().collect { policy ->
                val shizukuStatus = policy.access
                if (shizukuStatus != ShizukuAccessState.READY) ShizukuPromotionBackend.resetChannelAccess()
                if (shizukuStatus == ShizukuAccessState.READY && !legacyChannelsUpgraded) {
                    legacyChannelsUpgraded = true
                    tracker?.upgradeLegacyMinimizedChannels()
                }

                if (!policy.hideDuplicates && policy.customRules.isEmpty()) {
                    ShizukuPromotionBackend.clearError()
                    if (shizukuStatus == ShizukuAccessState.READY) {
                        tracker?.restoreAll()
                    }
                    publishState()
                } else if (shizukuStatus == ShizukuAccessState.READY) {
                    if (!policy.silenceLiveUpdates) {
                        tracker?.restoreLiveUpdateChannels()
                        publishState()
                    }
                    NotificationAccessService.reconcileLiveUpdates()
                }
            }
        }
    }

    private fun shouldMinimizeForCustomIsland(
        overlayEnabled: Boolean,
        key: String,
        deviceLocked: Boolean = ScreenStateTracker.isDeviceLocked.value,
    ): Boolean {
        if (!overlayEnabled) return false
        val customNotification = CustomIslandNotifications.active.value[key] ?: return false
        return matchesMinimizedCustomIsland(
            notification = customNotification,
            customIslands = CustomIslandStore.settings.value.activeIslands,
            deviceLocked = deviceLocked,
        )
    }

    private data class SuppressionPolicy(
        val overlayEnabled: Boolean,
        val deviceLocked: Boolean,
        val enabled: Boolean,
        val minimizeChannel: Boolean,
    )

    private fun currentSuppressionPolicy(context: Context): SuppressionPolicy {
        val overlayEnabled = OverlayPreferences.isOverlayEnabled(context)
        val settings = OverlayPreferences.getNotificationActivitySettings(context)
        val deviceLocked = ScreenStateTracker.isDeviceLocked.value
        val enabled = isSuppressionEnabled(overlayEnabled, settings, ShizukuCompat.status.value)
        val minimizeChannel = enabled && shouldMinimizeChannelForLockState(
            minimizeEnabled = settings.minimizeStatusBarLiveUpdates,
            onlyWhenUnlocked = settings.minimizeStatusBarLiveUpdatesOnlyWhenUnlocked,
            deviceLocked = deviceLocked,
        )
        return SuppressionPolicy(overlayEnabled, deviceLocked, enabled, minimizeChannel)
    }

    fun onNotificationPosted(context: Context, sbn: StatusBarNotification) {
        initialize(context)
        if (ShizukuCompat.status.value != ShizukuAccessState.READY) return
        val policy = currentSuppressionPolicy(context)
        val minimizeForCustom = shouldMinimizeForCustomIsland(policy.overlayEnabled, sbn.key, policy.deviceLocked)
        val key = sbn.key
        val eligible = policy.enabled && NotificationActivityState.eligibleActivities.value.any { it.key == key }
        val promoted = eligible && isPromotedLiveUpdate(sbn.notification)
        val pkg = sbn.packageName
        val channelId = sbn.notification?.channelId.orEmpty()
        val pending = Build.VERSION.SDK_INT >= 29 && tracker?.hasPendingChannel(pkg, channelId, sbn.uid) == true
        val track = promoted || minimizeForCustom || tracker?.isKeyTrackedForRemoval(key) == true
        if (!track && !pending) return
        if (channelId.isNotBlank() && (pending || minimizeForCustom || (eligible && policy.minimizeChannel))) {
            NotificationAccessService.resolveNotificationChannel(key)?.takeIf { it.id == channelId }?.let { ch ->
                cachedChannels[pkg to channelId] = ch
            }
        }
        if (promoted) {
            tracker?.markPromotedKey(key, pkg, if (policy.minimizeChannel) channelId else "")
        }
        val uid = resolvePackageUid(context, sbn) ?: return
        scope.launch {
            if (pending && !minimizeForCustom && !(promoted && policy.minimizeChannel)) {
                tracker?.retryPendingChannel(pkg, channelId, uid)
            }
            if (track) tracker?.onNotificationPosted(
                key = key,
                packageName = pkg,
                uid = uid,
                isPromoted = promoted,
                enabled = policy.enabled,
                channelId = channelId,
                minimizeChannel = policy.minimizeChannel,
                minimizeForCustomIsland = minimizeForCustom,
            )
            publishState()
        }
    }

    fun onNotificationRemoved(context: Context, key: String) {
        initialize(context)
        scope.launch {
            val currentTracker = tracker ?: return@launch
            if (!currentTracker.isKeyTrackedForRemoval(key)) return@launch
            currentTracker.onNotificationRemoved(key)
            publishState()
        }
    }

    fun reconcileActiveNotifications(context: Context, activeNotifications: Array<StatusBarNotification>?) {
        initialize(context)
        if (ShizukuCompat.status.value != ShizukuAccessState.READY) return
        val policy = currentSuppressionPolicy(context)
        val eligibleKeys = NotificationActivityState.eligibleActivities.value.mapTo(mutableSetOf()) { it.key }
        val activeKeys = activeNotifications?.map { it.key }?.toSet().orEmpty()
        val customMinimizedKeys = activeNotifications
            ?.filter { shouldMinimizeForCustomIsland(policy.overlayEnabled, it.key, policy.deviceLocked) }
            ?.map { it.key }
            ?.toSet()
            .orEmpty()
        if (policy.enabled || customMinimizedKeys.isNotEmpty()) {
            activeNotifications?.forEach { sbn ->
                val chId = sbn.notification?.channelId.orEmpty()
                val forCustom = sbn.key in customMinimizedKeys
                if (chId.isNotBlank() && (forCustom || (policy.minimizeChannel && sbn.key in eligibleKeys))) {
                    NotificationAccessService.resolveNotificationChannel(sbn.key)?.let { ch ->
                        cachedChannels[sbn.packageName to chId] = ch
                    }
                }
                if (policy.enabled && sbn.key in eligibleKeys && isPromotedLiveUpdate(sbn.notification)) {
                    tracker?.markPromotedKey(sbn.key, sbn.packageName, if (policy.minimizeChannel) chId else "")
                }
            }
        }
        scope.launch {
            tracker?.reconcileActiveKeys(
                activeKeys = activeKeys,
                enabled = policy.enabled,
                minimizeChannel = policy.minimizeChannel,
                customIslandMinimizedKeys = customMinimizedKeys,
                eligibleKeys = eligibleKeys,
            )
            if (policy.enabled || customMinimizedKeys.isNotEmpty()) {
                activeNotifications?.forEach { sbn ->
                    val promoted = policy.enabled && sbn.key in eligibleKeys && isPromotedLiveUpdate(sbn.notification)
                    val forCustom = sbn.key in customMinimizedKeys
                    if ((policy.enabled && (promoted || isTrackedKey(sbn.key))) || forCustom) {
                        val uid = resolvePackageUid(context, sbn) ?: return@forEach
                        tracker?.onNotificationPosted(
                            key = sbn.key,
                            packageName = sbn.packageName,
                            uid = uid,
                            isPromoted = promoted,
                            enabled = policy.enabled,
                            channelId = sbn.notification?.channelId.orEmpty(),
                            minimizeChannel = policy.minimizeChannel,
                            minimizeForCustomIsland = forCustom,
                        )
                    }
                }
            }
            publishState()
        }
    }

    fun restoreAll(context: Context) {
        initialize(context)
        scope.launch {
            tracker?.restoreAll()
            ShizukuPromotionBackend.clearError()
            publishState()
        }
    }

    internal fun isSuppressionEnabled(
        overlayEnabled: Boolean,
        settings: NotificationActivitySettings,
        access: ShizukuAccessState,
        supported: Boolean = isSupportedApi(),
    ): Boolean = supported && access == ShizukuAccessState.READY &&
        overlayEnabled && settings.enabled && settings.liveUpdates

    internal fun shouldMinimizeChannelForLockState(
        minimizeEnabled: Boolean,
        onlyWhenUnlocked: Boolean,
        deviceLocked: Boolean,
    ): Boolean = minimizeEnabled && (!onlyWhenUnlocked || !deviceLocked)

    internal fun shouldSilenceChannelImportance(originalImportance: Int): Boolean =
        originalImportance > NotificationManager.IMPORTANCE_LOW

    internal fun isPromotedLiveUpdate(notification: Notification?): Boolean {
        if (notification == null) return false
        val hasFlag = (notification.flags and FLAG_PROMOTED_ONGOING) != 0
        if (hasFlag) return true
        val extras = notification.extras
        if (extras?.getBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, false) == true) return true
        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        if (!isOngoing) return false
        val isProgressStyle = extras?.getString(Notification.EXTRA_TEMPLATE)
            ?.contains("ProgressStyle", ignoreCase = true) == true
        if (isProgressStyle) return true
        val hasCriticalText = (if (Build.VERSION.SDK_INT >= 36) {
            runCatching { !notification.shortCriticalText.isNullOrBlank() }.getOrDefault(false)
        } else false) || !extras?.getCharSequence("android.shortCriticalText").isNullOrBlank()
        return hasCriticalText
    }

    private fun resolvePackageUid(context: Context, sbn: StatusBarNotification): Int? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sbn.uid > 0) {
            return sbn.uid
        }
        return runCatching {
            context.packageManager.getApplicationInfoCompat(sbn.packageName).uid
        }.getOrNull()
    }

    private class PrefsSuppressedPackageStore(
        private val prefs: SharedPreferences,
    ) : SuppressedPackageStore {
        override fun load(): List<PersistedSuppressedPackage> =
            prefs.getStringSet(KEY_SUPPRESSED_ENTRIES, emptySet()).orEmpty().mapNotNull { raw ->
                val parts = raw.split('|')
                if (parts.size != 3) return@mapNotNull null
                val uid = parts[1].toIntOrNull() ?: return@mapNotNull null
                val token = PromotedRestoreToken.deserialize(parts[2]) ?: return@mapNotNull null
                PersistedSuppressedPackage(parts[0], uid, token)
            }

        override fun save(entries: List<PersistedSuppressedPackage>) {
            val serialized = entries.mapTo(HashSet()) { entry ->
                "${entry.packageName}|${entry.uid}|${entry.restoreToken.serialize()}"
            }
            prefs.edit { putStringSet(KEY_SUPPRESSED_ENTRIES, serialized) }
        }

        override fun loadMinimizedChannels(): List<PersistedMinimizedChannel> =
            prefs.getStringSet(KEY_MINIMIZED_CHANNELS, emptySet()).orEmpty().mapNotNull { raw ->
                val parts = raw.split('|')
                if (parts.size != 5) return@mapNotNull null
                val uid = parts[1].toIntOrNull() ?: return@mapNotNull null
                val channelId = runCatching {
                    String(Base64.getUrlDecoder().decode(parts[2]), Charsets.UTF_8)
                }.getOrNull()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                val importance = parts[3].toIntOrNull() ?: return@mapNotNull null
                val locked = parts[4] == "1"
                PersistedMinimizedChannel(
                    packageName = parts[0],
                    uid = uid,
                    channelId = channelId,
                    restoreToken = MinimizedChannelRestoreToken(importance, locked),
                )
            }

        override fun saveMinimizedChannels(entries: List<PersistedMinimizedChannel>) {
            val serialized = entries.mapTo(HashSet()) { entry ->
                val encodedChannel = Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(entry.channelId.toByteArray(Charsets.UTF_8))
                val lockedFlag = if (entry.restoreToken.wasUserLockedImportance) "1" else "0"
                "${entry.packageName}|${entry.uid}|$encodedChannel|${entry.restoreToken.originalImportance}|$lockedFlag"
            }
            prefs.edit { putStringSet(KEY_MINIMIZED_CHANNELS, serialized) }
        }
    }

    private object ShizukuPromotionBackend : LiveUpdatePromotionBackend {
        @Volatile
        private var lastError: String? = null

        // On some builds the shell can only see a channel through an active
        // notification's ranking. Keep its restore token across restarts.
        private val awaitingRanking = mutableSetOf<Pair<String, String>>()

        override fun lastErrorMessage(): String? = lastError

        fun resetChannelAccess() = awaitingRanking.clear()

        fun clearError() {
            lastError = null
        }

        private fun unwrap(error: Throwable): Throwable =
            if (error is java.lang.reflect.InvocationTargetException && error.cause != null) error.cause!! else error

        override fun isReady(): Boolean = ShizukuCompat.isBinderReadyAndPermitted()

        override fun revokePromotion(packageName: String, uid: Int): PromotedRestoreToken? {
            if (Build.VERSION.SDK_INT < 36 || !isReady()) return null
            var nmError: String? = null
            // Prefer NotificationManagerService.setCanBePromoted(pkg, uid, false, fromUser=true) so
            // Android updates the App Notifications -> Live Updates toggle and demotes the status-bar chip in-place.
            val viaNotificationManager = runCatching {
                val nm = notificationSettings.get()
                val canPromote = nm.canPromote(packageName, uid)
                if (!canPromote) {
                    Log.d(TAG, "$packageName already has Live Updates disabled; skipping revoke")
                    return null
                }
                if (!nm.setPromotion(packageName, uid, false)) {
                    throw NoSuchMethodException("setCanBePromoted not found on INotificationManager")
                }
                val after = runCatching { nm.canPromote(packageName, uid) }.getOrNull()
                if (after == true) {
                    throw IllegalStateException("setCanBePromoted did not disable promotion for $packageName")
                }
                Log.i(TAG, "Revoked Live Updates via INotificationManager for $packageName (uid=$uid)")
                lastError = null
                PromotedRestoreToken.NotificationManagerAllow
            }.onFailure { err ->
                val root = unwrap(err)
                nmError = "${root.javaClass.simpleName}: ${root.message ?: "failed"}"
                Log.w(TAG, "INotificationManager.setCanBePromoted failed for $packageName, trying AppOps", root)
            }.getOrNull()

            if (viaNotificationManager != null) return viaNotificationManager

            return runCatching {
                val remote = notificationSettings.get()
                val currentMode = remote.promotionMode(packageName, uid)
                if (currentMode == AppOpsManager.MODE_IGNORED || currentMode == AppOpsManager.MODE_ERRORED) {
                    return@runCatching null
                }
                val applied = remote.setPromotionMode(packageName, uid, AppOpsManager.MODE_IGNORED)
                if (applied) {
                    Log.i(TAG, "Revoked Live Updates via AppOps for $packageName (uid=$uid, prev=$currentMode)")
                    lastError = null
                    PromotedRestoreToken.AppOpMode(currentMode)
                } else {
                    null
                }
            }.onFailure { err ->
                val root = unwrap(err)
                lastError = nmError ?: "${root.javaClass.simpleName}: ${root.message ?: "failed"}"
                Log.w(TAG, "Failed to revoke promoted notifications for $packageName", root)
            }.getOrNull()
        }

        override fun restorePromotion(
            packageName: String,
            uid: Int,
            token: PromotedRestoreToken,
        ): Boolean {
            if (Build.VERSION.SDK_INT < 36 || !isReady()) return false
            return when (token) {
                PromotedRestoreToken.NotificationManagerAllow -> runCatching {
                    val nm = notificationSettings.get()
                    val ok = nm.setPromotion(packageName, uid, true)
                    if (ok) {
                        Log.i(TAG, "Restored Live Updates via INotificationManager for $packageName (uid=$uid)")
                        lastError = null
                    }
                    ok
                }.onFailure { err ->
                    val root = unwrap(err)
                    lastError = "${root.javaClass.simpleName}: ${root.message ?: "restore failed"}"
                    Log.w(TAG, "Failed to restore promoted notifications via NM for $packageName", root)
                }.getOrDefault(false)

                is PromotedRestoreToken.AppOpMode -> runCatching {
                    val remote = notificationSettings.get()
                    val ok = remote.setPromotionMode(packageName, uid, token.mode)
                    if (ok) {
                        Log.i(TAG, "Restored Live Updates via AppOps for $packageName (uid=$uid, mode=${token.mode})")
                        lastError = null
                    }
                    ok
                }.onFailure { err ->
                    val root = unwrap(err)
                    lastError = "${root.javaClass.simpleName}: ${root.message ?: "restore failed"}"
                    Log.w(TAG, "Failed to restore promoted notifications via AppOps for $packageName", root)
                }.getOrDefault(false)
            }
        }

        override fun minimizeChannel(
            packageName: String,
            uid: Int,
            channelId: String,
        ): MinimizedChannelRestoreToken? {
            if (!isReady() || channelId.isBlank()) return null
            return runCatching {
                val nm = notificationSettings.get()
                val channel = runCatching {
                    nm.getChannel(packageName, uid, channelId)
                }.getOrNull() ?: cachedChannels[packageName to channelId]
                    ?: return@runCatching null
                val originalImportance = channel.importance
                if (!shouldSilenceChannelImportance(originalImportance)) {
                    return@runCatching null
                }
                val wasLocked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    channel.hasUserSetImportance()
                } else false
                cachedChannels[packageName to channelId] =
                    nm.setImportance(packageName, uid, channel, NotificationManager.IMPORTANCE_LOW, true)
                Log.i(TAG, "Temporarily silenced channel $channelId for $packageName (orig=$originalImportance)")
                MinimizedChannelRestoreToken(
                    originalImportance = originalImportance,
                    wasUserLockedImportance = wasLocked,
                )
            }.onFailure { err ->
                val root = unwrap(err)
                lastError = "${root.javaClass.simpleName}: ${root.message ?: "silence failed"}"
                Log.w(TAG, "Failed to silence channel $channelId for $packageName", root)
            }.getOrNull()
        }

        override fun upgradeMinimizedChannelToSilent(
            packageName: String,
            uid: Int,
            channelId: String,
        ): Boolean {
            if (!isReady() || channelId.isBlank()) return false
            return runCatching {
                val nm = notificationSettings.get()
                val channel = runCatching {
                    nm.getChannel(packageName, uid, channelId)
                }.getOrNull() ?: return@runCatching false
                if (channel.importance != NotificationManager.IMPORTANCE_MIN) return@runCatching true
                cachedChannels[packageName to channelId] =
                    nm.setImportance(packageName, uid, channel, NotificationManager.IMPORTANCE_LOW, true)
                Log.i(TAG, "Upgraded legacy minimized channel $channelId for $packageName to silent (importance=LOW)")
                true
            }.getOrDefault(false)
        }

        override fun restoreChannel(
            packageName: String,
            uid: Int,
            channelId: String,
            token: MinimizedChannelRestoreToken,
        ): Boolean {
            if (!isReady() || channelId.isBlank()) return false
            return runCatching {
                val nm = notificationSettings.get()
                val key = packageName to channelId
                val channel = if (key in awaitingRanking) {
                    cachedChannels[key] ?: return false
                } else {
                    runCatching { nm.getChannel(packageName, uid, channelId) }.getOrElse { error ->
                        cachedChannels[key] ?: run {
                            if (error !is SecurityException && error.message?.startsWith("Disallowed call for uid") != true) throw error
                            awaitingRanking.add(key)
                            return false
                        }
                    } ?: cachedChannels[key] ?: return true
                }
                // Never overwrite an importance the user changed after we silenced it.
                if (channel.importance == NotificationManager.IMPORTANCE_LOW ||
                    channel.importance == NotificationManager.IMPORTANCE_MIN
                ) {
                    nm.setImportance(packageName, uid, channel, token.originalImportance, token.wasUserLockedImportance)
                }
                awaitingRanking.remove(key)
                cachedChannels.remove(key)
                Log.i(TAG, "Restored channel $channelId for $packageName (importance=${token.originalImportance})")
                true
            }.onFailure { err ->
                val root = unwrap(err)
                lastError = "${root.javaClass.simpleName}: ${root.message ?: "channel restore failed"}"
                Log.w(TAG, "Failed to restore channel $channelId for $packageName", root)
            }.getOrDefault(false)
        }
    }
}
