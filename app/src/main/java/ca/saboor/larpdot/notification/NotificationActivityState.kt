package ca.saboor.larpdot.notification

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.LruCache
import android.util.Log
import android.widget.Toast
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.os.BundleCompat
import ca.saboor.larpdot.R
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.service.NotificationAccessService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ca.saboor.larpdot.service.ActivityMuteStore
import ca.saboor.larpdot.service.IslandGlances
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ScreenStateTracker
import ca.saboor.larpdot.service.WorldClockInfo
import ca.saboor.larpdot.service.getApplicationInfoCompat

/** Keep the instance used by the icon transition when a repost renders the same pixels. */
internal fun reuseUnchangedNotificationBitmap(previous: Bitmap?, updated: Bitmap?): Bitmap? {
    if (previous == null || updated == null || previous.isRecycled || updated.isRecycled) return updated
    if (previous === updated) return previous
    return if (runCatching { previous.sameAs(updated) }.getOrDefault(false)) previous else updated
}

enum class NotificationActivityKind {
    LIVE_UPDATE,
    PROGRESS,
    NAVIGATION,
    CALL,
    TIMER,
    SCREEN_RECORDING,
    MESSAGE,
    BATTERY_CHARGING,
    BATTERY_LOW,
    SOUND_MODE,
    DND,
    BLUETOOTH,
    AUDIO_OUTPUT,
    SYSTEM_STATUS,
    GLANCE,
}

enum class AutoAlertMode(val label: String) {
    OFF("Off"),
    EXPAND("Expand"),
    ANNOUNCE("Announce");

    fun next(): AutoAlertMode = when (this) {
        OFF -> EXPAND
        EXPAND -> ANNOUNCE
        ANNOUNCE -> OFF
    }

    companion object {
        fun fromName(raw: String?, default: AutoAlertMode = OFF): AutoAlertMode = when {
            raw == null -> default
            raw.equals("true", ignoreCase = true) -> EXPAND
            raw.equals("false", ignoreCase = true) -> OFF
            else -> entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: default
        }

        fun fromLegacySongPref(raw: String?, default: AutoAlertMode = ANNOUNCE): AutoAlertMode = when {
            raw == null -> default
            raw.equals("true", ignoreCase = true) -> ANNOUNCE
            raw.equals("false", ignoreCase = true) -> OFF
            else -> entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: default
        }
    }
}

data class NotificationActivitySettings(
    val enabled: Boolean = true,
    val liveUpdates: Boolean = true,
    val progress: Boolean = true,
    val navigation: Boolean = true,
    val calls: Boolean = true,
    val timers: Boolean = true,
    val screenRecording: Boolean = true,
    val messages: Boolean = false,
    val batteryCharging: Boolean = true,
    val batteryLow: Boolean = true,
    val soundMode: Boolean = true,
    val dnd: Boolean = true,
    val bluetooth: Boolean = true,
    val audioOutput: Boolean = true,
    val systemStatus: Boolean = true,
    val chargeLimitAlert: Boolean = false,
    val chargeLimitPercent: Int = 80,
    val lowBatteryThresholdPercent: Int = 15,
    val permanentCharging: Boolean = false,
    val permanentLowBattery: Boolean = false,
    val permanentSoundMode: Boolean = false,
    val permanentDnd: Boolean = false,
    val permanentBluetooth: Boolean = false,
    val permanentAudioOutput: Boolean = false,
    val permanentSystemStatus: Boolean = false,
    val autoExpandLiveUpdates: AutoAlertMode = AutoAlertMode.ANNOUNCE,
    val autoExpandLiveUpdatesOnChange: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandProgress: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandNavigation: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandCalls: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandTimers: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandScreenRecording: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandMessages: AutoAlertMode = AutoAlertMode.ANNOUNCE,
    val autoExpandCharging: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandLowBattery: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandChargeLimit: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandSoundMode: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandDnd: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandBluetooth: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandAudioOutput: AutoAlertMode = AutoAlertMode.OFF,
    val autoExpandSystemStatus: AutoAlertMode = AutoAlertMode.OFF,
    val progressOutline: Boolean = true,
    val minimizeStatusBarLiveUpdates: Boolean = false,
    val minimizeStatusBarLiveUpdatesOnlyWhenUnlocked: Boolean = false,
    val useAppColorForIcons: Boolean = false,
    val ambientGlow: Boolean = true,
    val buttonStyle: OverlayPreferences.PlaybackControlsStyle = DEFAULT_ACTIVITY_BUTTON_STYLE,
    val alwaysShowSecondaryInfoIds: Set<String> = emptySet(),
    val collapseRightWingIds: Set<String> = emptySet(),
    val turnDistanceMeters: Int = 0,
    val alarmWindowHours: Int = 0,
    val calendarWindowMinutes: Int = 0,
    val calendarAllDay: Boolean = false,
    val alarmRemaining: Boolean = false,
    val weakSignal: Boolean = false,
    val wifiAnnouncements: Boolean = false,
    val hotspotUsage: Boolean = false,
    val stillWhenIdle: Boolean = false,
    val pinnedClock: Boolean = false,
    val pinnedBattery: Boolean = false,
    val pinnedBatteryLowOnly: Boolean = false,
    val lockIndicator: Boolean = false,
    val networkSpeed: Boolean = false,
    val speedTransfersOnly: Boolean = true,
    val worldClockEnabled: Boolean = false,
    val worldClockZone: String = "",
    val storageThresholdPercent: Int = 0,
) {
    companion object {
        val DEFAULT_ACTIVITY_BUTTON_STYLE = OverlayPreferences.PlaybackControlsStyle(
            skipBackground = true,
            cornerRadiusDp = 20f,
            material3ButtonGroup = false,
            buttonColorMode = OverlayPreferences.ButtonColorMode.APP_COLOR,
        )

        fun secondaryInfoId(info: NotificationActivityInfo): String = when (info.kind) {
            NotificationActivityKind.LIVE_UPDATE -> "live_updates"
            NotificationActivityKind.PROGRESS -> "progress"
            NotificationActivityKind.NAVIGATION -> "navigation"
            NotificationActivityKind.CALL -> "calls"
            NotificationActivityKind.TIMER -> "timers"
            NotificationActivityKind.SCREEN_RECORDING -> "screen_recording"
            NotificationActivityKind.MESSAGE -> "messages"
            NotificationActivityKind.BATTERY_CHARGING ->
                if (info.key == "system_battery_charge_limit") "charge_limit" else "charging"
            NotificationActivityKind.BATTERY_LOW -> "low_battery"
            NotificationActivityKind.SOUND_MODE -> "sound_mode"
            NotificationActivityKind.DND -> "dnd"
            NotificationActivityKind.BLUETOOTH -> "bluetooth"
            NotificationActivityKind.AUDIO_OUTPUT -> "audio_output"
            NotificationActivityKind.SYSTEM_STATUS -> "system_status"
            NotificationActivityKind.GLANCE -> info.key
        }
    }

    fun alwaysShowsSecondaryInfo(info: NotificationActivityInfo): Boolean =
        IslandGlances.isPinned(info.key) || secondaryInfoId(info) in alwaysShowSecondaryInfoIds

    fun withAlwaysShowSecondaryInfo(id: String, enabled: Boolean): NotificationActivitySettings =
        copy(alwaysShowSecondaryInfoIds = if (enabled) alwaysShowSecondaryInfoIds + id else alwaysShowSecondaryInfoIds - id)

    fun collapsesRightWing(info: NotificationActivityInfo): Boolean =
        secondaryInfoId(info) in collapseRightWingIds

    fun withCollapseRightWing(id: String, enabled: Boolean): NotificationActivitySettings =
        copy(collapseRightWingIds = if (enabled) collapseRightWingIds + id else collapseRightWingIds - id)
    fun allows(kind: NotificationActivityKind): Boolean = enabled && when (kind) {
        NotificationActivityKind.LIVE_UPDATE -> liveUpdates
        NotificationActivityKind.PROGRESS -> progress
        NotificationActivityKind.NAVIGATION -> navigation
        NotificationActivityKind.CALL -> calls
        NotificationActivityKind.TIMER -> timers
        NotificationActivityKind.SCREEN_RECORDING -> screenRecording
        NotificationActivityKind.MESSAGE -> messages
        NotificationActivityKind.BATTERY_CHARGING -> batteryCharging
        NotificationActivityKind.BATTERY_LOW -> batteryLow
        NotificationActivityKind.SOUND_MODE -> soundMode
        NotificationActivityKind.DND -> dnd
        NotificationActivityKind.BLUETOOTH -> bluetooth
        NotificationActivityKind.AUDIO_OUTPUT -> audioOutput
        NotificationActivityKind.SYSTEM_STATUS -> systemStatus
        NotificationActivityKind.GLANCE -> true
    }

    fun alertModeOnStart(info: NotificationActivityInfo): AutoAlertMode = when (info.kind) {
        NotificationActivityKind.LIVE_UPDATE -> autoExpandLiveUpdates
        NotificationActivityKind.PROGRESS -> autoExpandProgress
        NotificationActivityKind.NAVIGATION -> autoExpandNavigation
        NotificationActivityKind.CALL -> autoExpandCalls
        NotificationActivityKind.TIMER -> autoExpandTimers
        NotificationActivityKind.SCREEN_RECORDING -> autoExpandScreenRecording
        NotificationActivityKind.MESSAGE -> autoExpandMessages
        NotificationActivityKind.BATTERY_CHARGING ->
            if (info.key == "system_battery_charge_limit") autoExpandChargeLimit else autoExpandCharging
        NotificationActivityKind.BATTERY_LOW -> autoExpandLowBattery
        NotificationActivityKind.SOUND_MODE -> autoExpandSoundMode
        NotificationActivityKind.DND -> autoExpandDnd
        NotificationActivityKind.BLUETOOTH -> autoExpandBluetooth
        NotificationActivityKind.AUDIO_OUTPUT -> autoExpandAudioOutput
        NotificationActivityKind.GLANCE -> if (info.key == "glance:wifi") AutoAlertMode.ANNOUNCE else AutoAlertMode.OFF
        NotificationActivityKind.SYSTEM_STATUS -> autoExpandSystemStatus
    }

    val announceLiveUpdateChanges: Boolean
        get() = autoExpandLiveUpdatesOnChange == AutoAlertMode.ANNOUNCE

    fun alertModeOnUpdate(info: NotificationActivityInfo): AutoAlertMode = when (info.kind) {
        NotificationActivityKind.LIVE_UPDATE ->
            if (announceLiveUpdateChanges) AutoAlertMode.ANNOUNCE else AutoAlertMode.OFF
        NotificationActivityKind.MESSAGE -> autoExpandMessages
        NotificationActivityKind.SOUND_MODE -> autoExpandSoundMode
        NotificationActivityKind.AUDIO_OUTPUT -> autoExpandAudioOutput
        NotificationActivityKind.DND -> autoExpandDnd
        NotificationActivityKind.GLANCE -> if (info.key == "glance:wifi") AutoAlertMode.ANNOUNCE else AutoAlertMode.OFF
        NotificationActivityKind.SYSTEM_STATUS -> autoExpandSystemStatus
        else -> AutoAlertMode.OFF
    }

    fun shouldAutoExpandOnStart(info: NotificationActivityInfo): Boolean =
        alertModeOnStart(info) == AutoAlertMode.EXPAND

    fun shouldAutoExpandOnUpdate(info: NotificationActivityInfo): Boolean =
        alertModeOnUpdate(info) == AutoAlertMode.EXPAND

    fun shouldAnnounceOnStart(info: NotificationActivityInfo): Boolean =
        alertModeOnStart(info) == AutoAlertMode.ANNOUNCE

    fun shouldAnnounceOnUpdate(info: NotificationActivityInfo): Boolean =
        alertModeOnUpdate(info) == AutoAlertMode.ANNOUNCE

    fun allowsAutoExpand(info: NotificationActivityInfo): Boolean =
        shouldAutoExpandOnStart(info) || shouldAutoExpandOnUpdate(info)
}

data class NotificationActivityAction(
    val title: String,
    internal val pendingIntent: PendingIntent,
)

data class NotificationReplyAction(
    val label: String,
    internal val remoteInput: RemoteInput,
    internal val pendingIntent: PendingIntent,
)

internal fun PendingIntent.sendForActivity(context: Context, launchOptions: ActivityOptions? = null) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isActivity) {
        send()
        return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val launchMode = if (Build.VERSION.SDK_INT >= 36) {
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
        } else {
            @Suppress("DEPRECATION")
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        }
        // A cancelled PendingIntent can fall back to a direct launch. Keep the
        // PendingIntent-specific policy off the options reused for that launch.
        val options = ActivityOptions.makeBasic()
        if (launchOptions != null) options.update(launchOptions)
        options.setPendingIntentBackgroundActivityStartMode(launchMode)
        send(context, 0, null, null, null, null, options.toBundle())
    } else if (launchOptions != null) {
        send(context, 0, null, null, null, null, launchOptions.toBundle())
    } else {
        send()
    }
}

internal fun sendNotificationQuickReply(
    context: Context,
    remoteInput: RemoteInput,
    pendingIntent: PendingIntent,
    replyText: String,
    onFailure: (Throwable) -> Unit = {},
): Boolean {
    val trimmed = replyText.trim()
    if (trimmed.isEmpty() || NotificationActionUnlock.isLocked(context)) return false
    return runCatching {
        val fillInIntent = Intent()
        val results = Bundle().apply { putCharSequence(remoteInput.resultKey, trimmed) }
        RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillInIntent, results)
        pendingIntent.send(context, 0, fillInIntent)
    }.onFailure(onFailure).isSuccess
}

data class NetworkSpeed(val download: Long, val upload: Long)

data class WeakSignalInfo(
    val isWifi: Boolean,
    val bars: Int,
    val dbm: Int?,
    val linkSpeedMbps: Int?,
    val internetStatus: String,
) {
    val transport: String get() = if (isWifi) "Wi-Fi" else "Cellular"
}

data class NotificationActivityInfo(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String?,
    val kind: NotificationActivityKind,
    val progress: Int?,
    val progressMax: Int?,
    val progressIndeterminate: Boolean,
    val chronometerBaseElapsedRealtime: Long?,
    val chronometerCountsDown: Boolean,
    val postedAtMillis: Long,
    val contentIntent: PendingIntent?,
    val actions: List<NotificationActivityAction>,
    val appIcon: Bitmap? = null,
    val notificationIcon: Bitmap? = null,
    val concurrentStatuses: List<String> = emptyList(),
    val bluetoothDeviceType: String? = null,
    val bluetoothBatteryPercent: Int? = null,
    val bluetoothCodec: String? = null,
    val isPinnedShortTerm: Boolean = false,
    val maneuverIcon: Bitmap? = null,
    val earbudBatteryLevels: EarbudBatteryLevels? = null,
    val notificationColor: Int? = null,
    val shortCriticalText: String? = null,
    val isVideoCall: Boolean = false,
    val callerAvatar: Bitmap? = null,
    val progressStyle: ActivityProgressStyleData? = null,
    val batteryWatts: Float? = null,
    val batteryTempC: Float? = null,
    val batteryTimeRemainingMs: Long? = null,
    val batteryChargeLimitPercent: Int? = null,
    val isDndActive: Boolean = false,
    val channelId: String? = null,
    val replyAction: NotificationReplyAction? = null,
    val smartReplies: List<String> = emptyList(),
    val recentMessages: List<String> = emptyList(),
    internal val startedAtMillis: Long = postedAtMillis,
    val providerHeightDp: Int = 0,
    val calendarInstance: String = "",
    val calendarEnd: Long = 0,
    val calendarName: String? = null,
    val calendarDescription: String? = null,
    val weakSignalInfo: WeakSignalInfo? = null,
    val networkSpeeds: List<NetworkSpeed> = emptyList(),
    val worldClock: WorldClockInfo? = null,
    val storageUsedFraction: Float? = null,
) {
    internal val isSystemActivity: Boolean
        get() = packageName == "android" && key.startsWith("system_")

    internal val hasBackingNotification: Boolean
        get() = !isSystemActivity && kind != NotificationActivityKind.GLANCE

    internal val pairedEarbudBatteryLevels: EarbudBatteryLevels?
        get() = earbudBatteryLevels?.takeIf { it.left != null && it.right != null }

    val progressFraction: Float?
        get() = if (progress != null && progressMax != null && progressMax > 0) {
            (progress.toFloat() / progressMax).coerceIn(0f, 1f)
        } else {
            null
        }
}

data class EarbudBatteryLevels(
    val left: Int?,
    val right: Int?,
    val case: Int? = null,
    val leftCharging: Boolean = false,
    val rightCharging: Boolean = false,
    val caseCharging: Boolean = false,
)

data class ActivityProgressSegment(
    val length: Int,
    val color: Int? = null,
)

data class ActivityProgressPoint(
    val position: Int,
    val color: Int? = null,
)

data class ActivityProgressStyleData(
    val progress: Int,
    val max: Int,
    val segments: List<ActivityProgressSegment>,
    val points: List<ActivityProgressPoint> = emptyList(),
)

/**
 * App-owned interpretation of ongoing system notifications. It deliberately uses only Android's
 * documented notification fields; no package-specific text dictionaries are involved.
 */
object NotificationActivityState {
    private const val MAX_CACHED_APP_ICONS = 64
    private const val MAX_CACHED_APP_LABELS = 128

    private val MEDIA_ACTION_KEYWORDS = setOf(
        "play", "pause", "resume", "stop", "next", "previous", "prev",
        "skip", "rewind", "fast forward", "like", "dislike",
        "thumbs up", "thumbs down", "favorite",
    )
    private val MEDIA_PACKAGE_HINTS = listOf("music", "youtube", "audio", "podcast", "spotify", "player")
    private val TRANSFER_ACTIONS = setOf("pause", "resume", "stop")
    private val ACTIVITY_COMPARATOR = compareBy<NotificationActivityInfo> {
        if (it.isPinnedShortTerm) 0 else priority(it.kind)
    }.thenBy { if (it.kind == NotificationActivityKind.LIVE_UPDATE) it.startedAtMillis else it.postedAtMillis }

    private data class ProgressRateSample(
        val startProgress: Int,
        val startElapsedMs: Long,
        val max: Int,
    )

    private val lock = Any()
    private val activities = linkedMapOf<String, NotificationActivityInfo>()
    private val progressSamples = mutableMapOf<String, ProgressRateSample>()
    private val appIconCache = LruCache<String, Bitmap>(MAX_CACHED_APP_ICONS)
    private val appLabelCache = LruCache<String, String>(MAX_CACHED_APP_LABELS)
    private var appContext: Context? = null

    private val _eligibleActivities = MutableStateFlow<List<NotificationActivityInfo>>(emptyList())
    internal val eligibleActivities = _eligibleActivities.asStateFlow()

    private val _current = MutableStateFlow<NotificationActivityInfo?>(null)
    val current: StateFlow<NotificationActivityInfo?> = _current.asStateFlow()

    private val _shortTermActivities = MutableStateFlow<List<NotificationActivityInfo>>(emptyList())
    val shortTermActivities = _shortTermActivities.asStateFlow()

    private var settings: NotificationActivitySettings = NotificationActivitySettings()
    private val suppressedInitialAlertKeys = mutableSetOf<String>()
    private var previouslyBlocked = emptySet<String>()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var isBlacklistObserverStarted = false

    internal fun consumeSuppressedInitialAlertKeys(): Set<String> = synchronized(lock) {
        if (suppressedInitialAlertKeys.isEmpty()) emptySet()
        else suppressedInitialAlertKeys.toSet().also { suppressedInitialAlertKeys.clear() }
    }

    fun isPackageBlacklisted(packageName: String?): Boolean =
        OverlayPreferences.isPackageBlacklisted(packageName)

    fun initialize(context: Context) {
        appContext = context.applicationContext
        // Hydrate blacklist & muted channel flows once so high-frequency notification updates read strictly from memory.
        OverlayPreferences.isAppBlacklistEnabled(appContext!!)
        OverlayPreferences.getMutedNotificationChannels(appContext!!)
        if (!isBlacklistObserverStarted) {
            isBlacklistObserverStarted = true
            scope.launch { ActivityMuteStore.observeSnoozeExpiry(ScreenStateTracker.isScreenOn) }
            scope.launch {
                combine(
                    OverlayPreferences.appBlacklistEnabledFlow,
                    OverlayPreferences.blacklistedPackagesFlow,
                    OverlayPreferences.mutedNotificationChannelsFlow,
                    ActivityMuteStore.versionFlow,
                ) { enabled, blacklisted, mutedChannels, version ->
                    Triple(enabled, blacklisted, mutedChannels.size.toLong() xor version)
                }.collectLatest {
                    synchronized(lock) {
                        publishBestLocked()
                    }
                }
            }
        }
    }

    fun refreshVisibility() {
        synchronized(lock) {
            publishBestLocked()
        }
    }

    fun configure(newSettings: NotificationActivitySettings) {
        synchronized(lock) {
            settings = newSettings
            publishBestLocked()
        }
    }

    fun update(context: Context, sbn: StatusBarNotification, allowAnnouncement: Boolean = true) {
        appContext = context.applicationContext
        if (isPackageBlacklisted(sbn.packageName)) {
            remove(sbn.key)
            return
        }
        val parsed = parse(context, sbn)
        if (parsed == null) {
            remove(sbn.key)
            return
        }
        synchronized(lock) {
            if (!allowAnnouncement && !activities.containsKey(sbn.key)) {
                suppressedInitialAlertKeys.add(sbn.key)
            }
            val previous = activities[sbn.key]
            activities[sbn.key] = if (previous == null) parsed else parsed.copy(
                startedAtMillis = if (previous.kind == parsed.kind) previous.startedAtMillis else parsed.postedAtMillis,
                notificationIcon = reuseUnchangedNotificationBitmap(previous.notificationIcon, parsed.notificationIcon),
                maneuverIcon = reuseUnchangedNotificationBitmap(previous.maneuverIcon, parsed.maneuverIcon),
                callerAvatar = reuseUnchangedNotificationBitmap(previous.callerAvatar, parsed.callerAvatar),
            )
            publishBestLocked()
        }
    }

    fun remove(key: String) {
        synchronized(lock) {
            suppressedInitialAlertKeys.remove(key)
            progressSamples.remove(key)
            if (activities.remove(key) != null) {
                ActivityMuteStore.pruneRemovedKeys(activities.keys)
                publishBestLocked()
            }
        }
        ca.saboor.larpdot.service.IslandAnnouncementState.onLiveUpdateRemoved(key)
    }

    fun sendQuickReply(
        context: Context,
        replyAction: NotificationReplyAction,
        replyText: String,
    ): Boolean = sendNotificationQuickReply(context, replyAction.remoteInput, replyAction.pendingIntent, replyText) {
        Log.w("NotificationActivity", "Could not send quick reply", it)
    }

    internal fun clearNotificationActivities() {
        synchronized(lock) {
            suppressedInitialAlertKeys.clear()
            progressSamples.clear()
            activities.values.removeAll { !it.isSystemActivity && it.kind != NotificationActivityKind.GLANCE }
            publishBestLocked()
        }
        ca.saboor.larpdot.service.IslandAnnouncementState.clearLiveUpdates()
    }

    fun open(context: Context, activity: NotificationActivityInfo, launchOptions: ActivityOptions? = null): Boolean =
        open(context, activity.packageName, activity.contentIntent, launchOptions)

    internal fun open(
        context: Context, packageName: String, contentIntent: PendingIntent?, launchOptions: ActivityOptions? = null,
    ): Boolean {
        if (contentIntent != null && send(contentIntent, context, launchOptions)) return true
        return openApp(context, packageName, launchOptions)
    }

    internal fun openApp(context: Context, packageName: String, launchOptions: ActivityOptions? = null): Boolean {
        if (packageName.isBlank()) return false
        return runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent, launchOptions?.toBundle())
            true
        }.getOrDefault(false)
    }

    // The unlock prompt can tear down the overlay before Android finishes cancelling the notification.
    internal fun dismissNotification(context: Context, key: String) {
        val app = context.applicationContext
        scope.launch(Dispatchers.Main.immediate) {
            if (!NotificationAccessService.dismissNotification(key)) {
                Toast.makeText(app, R.string.notification_dismiss_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
    }

    internal fun currentAction(key: String, action: NotificationActivityAction): NotificationActivityAction? =
        synchronized(lock) { activities[key]?.actions?.firstOrNull { it == action } }

    internal fun perform(
        context: Context,
        onUnavailable: (() -> Unit)? = null,
        resolveAction: () -> NotificationActivityAction?,
    ) {
        NotificationActionUnlock.run(context) {
            if (send(resolveAction()?.pendingIntent, context)) return@run
            if (onUnavailable != null) onUnavailable()
            else Toast.makeText(context, "This notification action is no longer available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun send(pendingIntent: PendingIntent?, context: Context, launchOptions: ActivityOptions? = null): Boolean {
        if (pendingIntent == null) return false
        return runCatching {
            pendingIntent.sendForActivity(context, launchOptions)
        }.onFailure {
            Log.w("NotificationActivity", "Could not send notification intent", it)
        }.isSuccess
    }

    internal fun replaceProviderCards(previous: Set<String>, cards: List<NotificationActivityInfo>) {
        val removed = previous - cards.map { it.key }.toSet()
        synchronized(lock) {
            for (key in removed) activities.remove(key)
            for (card in cards) activities[card.key] = card
            if (removed.isNotEmpty()) ActivityMuteStore.pruneRemovedKeys(activities.keys)
            publishBestLocked()
        }
        removed.forEach(ca.saboor.larpdot.service.IslandAnnouncementState::onLiveUpdateRemoved)
    }

    fun postSystemActivity(info: NotificationActivityInfo) {
        synchronized(lock) {
            activities[info.key] = info
            publishBestLocked()
        }
    }

    private inline fun updateBluetoothActivity(
        key: String,
        transform: (NotificationActivityInfo) -> NotificationActivityInfo,
    ) {
        synchronized(lock) {
            val current = activities[key] ?: return
            if (current.kind != NotificationActivityKind.BLUETOOTH) return
            val updated = transform(current)
            if (updated == current) return
            activities[key] = updated
            publishBestLocked()
        }
    }

    fun updateBluetoothBattery(key: String, batteryPercent: Int?) =
        updateBluetoothActivity(key) { it.copy(bluetoothBatteryPercent = batteryPercent) }

    fun updateEarbudBatteries(key: String, levels: EarbudBatteryLevels?) =
        updateBluetoothActivity(key) { it.copy(earbudBatteryLevels = levels) }

    fun updateBluetoothCodec(key: String, codec: String?) =
        updateBluetoothActivity(key) { it.copy(bluetoothCodec = codec) }

    fun updateBluetoothTitle(key: String, title: String) {
        if (title.isBlank()) return
        updateBluetoothActivity(key) { it.copy(title = title) }
    }

    fun removeSystemActivity(key: String) = remove(key)

    private fun publishBestLocked() {
        val blocked = if (OverlayPreferences.appBlacklistEnabledFlow.value) {
            OverlayPreferences.blacklistedPackagesFlow.value
        } else emptySet()
        val eligible = ArrayList<NotificationActivityInfo>(activities.size)
        val shortTerm = ArrayList<NotificationActivityInfo>()
        for (info in activities.values) {
            if (settings.allows(info.kind) &&
                info.packageName !in blocked &&
                !ActivityMuteStore.isMutedOrSnoozed(info.key, info.packageName, info.channelId)
            ) {
                // Re-exposing an existing notification is not a new post.
                if (info.hasBackingNotification && info.packageName in previouslyBlocked) {
                    suppressedInitialAlertKeys.add(info.key)
                }
                eligible.add(info)
                if (info.isSystemActivity) shortTerm.add(info)
            }
        }
        previouslyBlocked = blocked
        shortTerm.sortBy { it.key }
        _eligibleActivities.value = eligible
        _shortTermActivities.value = shortTerm
        _current.value = selectBestActivity(eligible)
    }

    internal fun selectBestActivity(eligible: List<NotificationActivityInfo>): NotificationActivityInfo? {
        if (eligible.isEmpty()) return null
        var bestNonShortTerm: NotificationActivityInfo? = null
        var bestAny: NotificationActivityInfo? = null
        for (info in eligible) {
            if (bestAny == null || ACTIVITY_COMPARATOR.compare(info, bestAny) > 0) {
                bestAny = info
            }
            if (!info.isSystemActivity && (bestNonShortTerm == null || ACTIVITY_COMPARATOR.compare(info, bestNonShortTerm) > 0)) {
                bestNonShortTerm = info
            }
        }
        return bestNonShortTerm ?: bestAny
    }

    private fun priority(kind: NotificationActivityKind): Int = when (kind) {
        NotificationActivityKind.CALL -> 6
        NotificationActivityKind.SCREEN_RECORDING -> 6
        NotificationActivityKind.BATTERY_LOW -> 5
        NotificationActivityKind.BATTERY_CHARGING -> 5
        NotificationActivityKind.SOUND_MODE -> 4
        NotificationActivityKind.DND -> 4
        NotificationActivityKind.BLUETOOTH -> 4
        NotificationActivityKind.AUDIO_OUTPUT -> 4
        NotificationActivityKind.SYSTEM_STATUS -> 4
        NotificationActivityKind.GLANCE -> 0
        NotificationActivityKind.NAVIGATION -> 3
        NotificationActivityKind.LIVE_UPDATE -> 3
        NotificationActivityKind.MESSAGE -> 3
        NotificationActivityKind.TIMER -> 2
        NotificationActivityKind.PROGRESS -> 1
    }

    fun getOrLoadAppIcon(context: Context, packageName: String): Bitmap? {
        synchronized(appIconCache) {
            appIconCache.get(packageName)?.takeUnless { it.isRecycled }?.let { return it }
        }
        val loaded = runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable)
        }.getOrNull() ?: return null
        synchronized(appIconCache) {
            appIconCache.put(packageName, loaded)
        }
        return loaded
    }

    internal fun drawableToBitmap(drawable: Drawable, sizePx: Int = 96): Bitmap {
        val maxDimension = (sizePx * 2).coerceAtLeast(sizePx)
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val b = drawable.bitmap
            if (!b.isRecycled && b.width == b.height) {
                return if (b.width <= maxDimension) b
                else runCatching { b.scale(maxDimension, maxDimension) }.getOrDefault(b)
            }
        }
        val size = if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
            maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight).coerceAtMost(maxDimension)
        } else {
            sizePx
        }
        val bitmap = createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    internal fun isMediaOrInternalNotification(notification: Notification, packageName: String): Boolean {
        if (packageName == "com.chiller3.pixellight") {
            return true
        }

        if (notification.category == Notification.CATEGORY_TRANSPORT) {
            return true
        }

        val extras = notification.extras
        if (extras != null) {
            if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
                extras.containsKey("android.mediaSession") ||
                extras.containsKey("android.compactActions")
            ) {
                return true
            }

            val template = extras.getString(Notification.EXTRA_TEMPLATE)
            if (template != null && template.contains("MediaStyle", ignoreCase = true)) {
                return true
            }
        }

        // A player can also host a call, directions, messages or a download.
        when (notification.category) {
            Notification.CATEGORY_CALL, Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_MESSAGE -> return false
        }
        val actions = notification.actions
        if (actions.isNullOrEmpty()) return false
        val activeMediaPackage = MediaPlaybackState.currentTrack.value.playerPackageName
        if (packageName != activeMediaPackage && MEDIA_PACKAGE_HINTS.none { packageName.contains(it, ignoreCase = true) }) {
            return false
        }

        val hasProgress = notification.category == Notification.CATEGORY_PROGRESS ||
            (extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0) > 0 ||
            extras?.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) == true
        return actions.any { action ->
            val title = action.title?.toString()?.lowercase()?.trim().orEmpty()
            MEDIA_ACTION_KEYWORDS.any { keyword ->
                title.startsWith(keyword) && (title.length == keyword.length || title[keyword.length] == ' ') &&
                    (!hasProgress || keyword !in TRANSFER_ACTIONS)
            }
        }
    }

    private fun parse(context: Context, sbn: StatusBarNotification): NotificationActivityInfo? {
        if (sbn.packageName == context.packageName) return null
        val notification = sbn.notification ?: return null
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null

        if (isMediaOrInternalNotification(notification, sbn.packageName)) return null

        val extras = notification.extras ?: return null
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val hasProgress = progressMax > 0 || indeterminate
        val usesChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val shortCriticalText = extractShortCriticalText(notification)
        val isLiveUpdate = isLiveUpdateNotification(notification, shortCriticalText, isOngoing) ||
            ca.saboor.larpdot.service.ShizukuLiveUpdateSuppressor.isTrackedKey(sbn.key)
        val channelId = notification.channelId?.trim()?.takeIf(String::isNotEmpty)
        val rawActions = notification.actions.orEmpty()
        val replyAction = rawActions.firstNotNullOfOrNull { action ->
            val remoteInput = action.remoteInputs?.firstOrNull { it.allowFreeFormInput } ?: return@firstNotNullOfOrNull null
            val intent = action.actionIntent ?: return@firstNotNullOfOrNull null
            val label = action.title?.toString()?.trim()?.takeIf(String::isNotEmpty)
                ?: remoteInput.label?.toString()?.trim()?.takeIf(String::isNotEmpty)
                ?: "Reply"
            NotificationReplyAction(label = label, remoteInput = remoteInput, pendingIntent = intent)
        }
        val rawTitle = firstText(
            extras.getCharSequence(Notification.EXTRA_TITLE),
            extras.getCharSequence(Notification.EXTRA_TITLE_BIG),
        )
        val rawText = firstText(
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
            extras.getCharSequence(Notification.EXTRA_TEXT),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT),
        )
        val rawActionTitles = rawActions.mapNotNull { it.title?.toString()?.trim()?.takeIf(String::isNotEmpty) }
        val isScreenRecording = isOngoing && isScreenRecordingNotification(rawTitle, rawText, channelId, rawActionTitles)
        val isReplyableMessage = !isOngoing &&
            replyAction != null &&
            (notification.category == Notification.CATEGORY_MESSAGE ||
                extras.getString(Notification.EXTRA_TEMPLATE)?.contains("MessagingStyle", ignoreCase = true) == true)

        val kind = when {
            notification.category == Notification.CATEGORY_CALL && isOngoing -> NotificationActivityKind.CALL
            isScreenRecording -> NotificationActivityKind.SCREEN_RECORDING
            notification.category == Notification.CATEGORY_NAVIGATION && isOngoing -> NotificationActivityKind.NAVIGATION
            usesChronometer && isOngoing -> NotificationActivityKind.TIMER
            isLiveUpdate -> NotificationActivityKind.LIVE_UPDATE
            hasProgress && (isOngoing || !sbn.isClearable) -> NotificationActivityKind.PROGRESS
            isReplyableMessage -> NotificationActivityKind.MESSAGE
            else -> return null
        }

        val appName = getOrLoadAppLabel(context, sbn.packageName)
        val title = rawTitle ?: appName
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()
        val baseText = deduplicateNotificationText(
            title,
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
            extras.getCharSequence(Notification.EXTRA_TEXT),
            subText,
            extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT),
        )
        val inboxLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty()
            .mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .joinToString("\n")
        val textWithSub = appendDistinctSubText(inboxLines.ifBlank { baseText.orEmpty() }.takeIf { it.isNotBlank() }, title, subText)
        val progressStyle = if (kind == NotificationActivityKind.LIVE_UPDATE || kind == NotificationActivityKind.PROGRESS) {
            extractProgressStyleData(context, notification)
        } else null
        val effectiveIndeterminate = indeterminate && progressStyle == null
        val effectiveProgressMax = progressMax.takeIf { it > 0 } ?: progressStyle?.max?.takeIf { it > 0 } ?: 0
        val effectiveProgress = if (progressMax > 0) progress else (progressStyle?.progress ?: progress)
        val effectiveHasProgress = effectiveProgressMax > 0 || effectiveIndeterminate

        val estimatedEta = if (kind == NotificationActivityKind.PROGRESS &&
            !effectiveIndeterminate &&
            effectiveProgressMax > 0
        ) {
            updateAndEstimateProgressEta(sbn.key, effectiveProgress, effectiveProgressMax, SystemClock.elapsedRealtime())
        } else null
        val text = if (estimatedEta != null && !containsTimeOrEta(title) && !containsTimeOrEta(textWithSub)) {
            if (textWithSub.isNullOrBlank()) estimatedEta else "$textWithSub • $estimatedEta"
        } else {
            textWithSub
        }

        val whenElapsed = notification.`when`.takeIf { it > 0L }?.let { wallTime ->
            SystemClock.elapsedRealtime() + (wallTime - System.currentTimeMillis())
        }

        val appIcon = getOrLoadAppIcon(context, sbn.packageName)
        val notificationIcon = if (kind == NotificationActivityKind.LIVE_UPDATE || kind == NotificationActivityKind.PROGRESS) {
            runCatching {
                notification.smallIcon?.let { icon ->
                    ca.saboor.larpdot.service.loadNotificationSmallIconBitmap(context, icon)
                }
            }.getOrNull()
        } else null
        val maneuverIcon = if (kind == NotificationActivityKind.NAVIGATION) {
            runCatching {
                notification.getLargeIcon()?.loadDrawable(context)?.let { drawableToBitmap(it) }
            }.getOrNull()
        } else null
        val isVideoCall = kind == NotificationActivityKind.CALL && isVideoCallNotification(extras, title, text)
        val callerAvatar = if (kind == NotificationActivityKind.CALL || kind == NotificationActivityKind.MESSAGE) {
            extractCallerAvatar(context, notification, extras)
        } else null
        val smartReplies = extractSmartReplies(replyAction, rawActions)
        val recentMessages = extractRecentMessagingLines(extras)

        return NotificationActivityInfo(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            title = title,
            text = text,
            kind = kind,
            progress = effectiveProgress.takeIf { effectiveHasProgress && !effectiveIndeterminate },
            progressMax = effectiveProgressMax.takeIf { it > 0 },
            progressIndeterminate = effectiveIndeterminate,
            chronometerBaseElapsedRealtime = whenElapsed.takeIf {
                usesChronometer || kind == NotificationActivityKind.CALL || kind == NotificationActivityKind.SCREEN_RECORDING
            },
            chronometerCountsDown = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false),
            postedAtMillis = sbn.postTime,
            contentIntent = notification.contentIntent,
            actions = rawActions.mapNotNull { action ->
                if (action.remoteInputs?.any { it.allowFreeFormInput } == true) return@mapNotNull null
                val label = action.title?.toString()?.trim().orEmpty()
                if (label.isEmpty() || action.actionIntent == null) null
                else NotificationActivityAction(label, action.actionIntent)
            }.take(3),
            appIcon = appIcon,
            notificationIcon = notificationIcon,
            maneuverIcon = maneuverIcon,
            notificationColor = notification.color.takeIf { it != Notification.COLOR_DEFAULT },
            shortCriticalText = shortCriticalText,
            isVideoCall = isVideoCall,
            callerAvatar = callerAvatar,
            progressStyle = progressStyle,
            channelId = channelId,
            replyAction = replyAction,
            smartReplies = smartReplies,
            recentMessages = recentMessages,
        )
    }

    internal fun isScreenRecordingNotification(
        title: String?,
        text: String?,
        channelId: String?,
        actionTitles: List<String>,
    ): Boolean {
        val combined = "${title.orEmpty()} ${text.orEmpty()} ${channelId.orEmpty()}".lowercase()
        val matchesKeyword = combined.contains("screen record") ||
            combined.contains("recording screen") ||
            combined.contains("screen_record") ||
            combined.contains("screenrecord") ||
            combined.contains("casting screen") ||
            combined.contains("screen cast") ||
            combined.contains("screencast") ||
            combined.contains("sharing screen") ||
            combined.contains("sharing your screen") ||
            combined.contains("media projection") ||
            combined.contains("mirroring screen")
        if (!matchesKeyword) return false
        if (actionTitles.isEmpty()) return true
        return actionTitles.any { titleAction ->
            val lower = titleAction.lowercase()
            lower.contains("stop") || lower.contains("disconnect") || lower.contains("pause") || lower.contains("cancel")
        } || combined.contains("recording") || combined.contains("casting") || combined.contains("sharing")
    }

    private fun extractSmartReplies(
        replyAction: NotificationReplyAction?,
        rawActions: Array<out Notification.Action>,
    ): List<String> {
        if (replyAction == null) return emptyList()
        val choices = replyAction.remoteInput.choices.orEmpty()
            .mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
        if (choices.isNotEmpty()) return choices.distinct().take(4)
        return rawActions.asSequence()
            .filter { it.remoteInputs.isNullOrEmpty() && it.actionIntent != null }
            .mapNotNull { it.title?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .filter { label ->
                val lower = label.lowercase()
                lower != "reply" && lower != "mark as read" && lower != "mute" && lower != "delete" && label.length <= 28
            }
            .distinct()
            .take(3)
            .toList()
    }

    private fun extractRecentMessagingLines(extras: Bundle): List<String> {
        val parcelables = runCatching {
            BundleCompat.getParcelableArray(extras, Notification.EXTRA_MESSAGES, Bundle::class.java)
        }.getOrNull() ?: return emptyList()
        return parcelables.mapNotNull { parcelable ->
            val msgBundle = parcelable as? Bundle ?: return@mapNotNull null
            val msgText = msgBundle.getCharSequence("text")?.toString()?.trim()?.takeIf(String::isNotEmpty)
                ?: return@mapNotNull null
            val sender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                BundleCompat.getParcelable(msgBundle, "sender_person", Person::class.java)?.name?.toString()?.trim()
            } else {
                null
            } ?: msgBundle.getCharSequence("sender")?.toString()?.trim()
            if (!sender.isNullOrBlank()) "$sender: $msgText" else msgText
        }.takeLast(3)
    }

    private fun updateAndEstimateProgressEta(
        key: String,
        progress: Int,
        max: Int,
        nowElapsedMs: Long,
    ): String? {
        val sample = synchronized(lock) {
            val existing = progressSamples[key]
            if (existing == null || existing.max != max || progress < existing.startProgress) {
                val fresh = ProgressRateSample(startProgress = progress, startElapsedMs = nowElapsedMs, max = max)
                progressSamples[key] = fresh
                fresh
            } else {
                existing
            }
        }
        val remainingMs = estimateProgressRemainingMs(
            startProgress = sample.startProgress,
            startElapsedMs = sample.startElapsedMs,
            currentProgress = progress,
            currentElapsedMs = nowElapsedMs,
            progressMax = max,
        ) ?: return null
        return formatEstimatedProgressRemaining(remainingMs)
    }

    private fun extractProgressStyleData(
        context: Context,
        notification: Notification,
    ): ActivityProgressStyleData? {
        if (Build.VERSION.SDK_INT < 36) return null
        val template = notification.extras?.getString(Notification.EXTRA_TEMPLATE) ?: return null
        if (!template.contains("ProgressStyle", ignoreCase = true)) return null
        return runCatching {
            val style = Notification.Builder.recoverBuilder(context, notification).style as? Notification.ProgressStyle
                ?: return@runCatching null
            val segments = style.progressSegments.mapNotNull { seg ->
                val length = seg.length
                if (length <= 0) null
                else ActivityProgressSegment(
                    length = length,
                    color = seg.color.takeIf { it != 0 && it != Notification.COLOR_DEFAULT },
                )
            }
            val points = style.progressPoints.map { pt ->
                ActivityProgressPoint(
                    position = pt.position.coerceAtLeast(0),
                    color = pt.color.takeIf { it != 0 && it != Notification.COLOR_DEFAULT },
                )
            }
            val max = style.progressMax.takeIf { it > 0 } ?: segments.sumOf { it.length }
            if (max <= 0 || (segments.isEmpty() && points.isEmpty())) return@runCatching null
            ActivityProgressStyleData(
                progress = style.progress.coerceIn(0, max),
                max = max,
                segments = segments,
                points = points,
            )
        }.getOrNull()
    }

    internal fun isVideoCallText(title: String?, text: String?): Boolean {
        val combined = "${title.orEmpty()} ${text.orEmpty()}".lowercase()
        return combined.contains("video call") ||
            combined.contains("videochat") ||
            combined.contains("video chat")
    }

    private fun isVideoCallNotification(extras: Bundle, title: String, text: String?): Boolean =
        extras.getBoolean("android.callIsVideo", false) || isVideoCallText(title, text)

    private fun extractCallerAvatar(context: Context, notification: Notification, extras: Bundle): Bitmap? {
        val personDrawable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                BundleCompat.getParcelable(extras, Notification.EXTRA_CALL_PERSON, Person::class.java)
                    ?.icon
                    ?.loadDrawable(context)
            }.getOrNull()
        } else null
        val drawable = personDrawable ?: runCatching {
            notification.getLargeIcon()?.loadDrawable(context)
        }.getOrNull() ?: return null
        return runCatching { drawableToBitmap(drawable) }.getOrNull()
    }

    private fun extractShortCriticalText(notification: Notification): String? {
        val direct = if (Build.VERSION.SDK_INT >= 36) {
            runCatching { notification.shortCriticalText }.getOrNull()
        } else null
        val fromExtras = notification.extras?.getCharSequence("android.shortCriticalText")?.toString()
        return (direct ?: fromExtras)?.trim()?.takeIf(String::isNotEmpty)?.take(24)
    }

    private fun isLiveUpdateNotification(
        notification: Notification,
        shortCriticalText: String?,
        isOngoing: Boolean,
    ): Boolean {
        val hasPromotedFlag = (notification.flags and 0x00040000) != 0
        val extras = notification.extras
        val requestedPromoted = extras?.getBoolean("android.requestPromotedOngoing", false) == true
        val isProgressStyle = extras?.getString(Notification.EXTRA_TEMPLATE)
            ?.contains("ProgressStyle", ignoreCase = true) == true
        return hasPromotedFlag || requestedPromoted || (isOngoing && isProgressStyle) || (isOngoing && shortCriticalText != null)
    }

    private fun firstText(vararg values: CharSequence?): String? = values.firstNotNullOfOrNull {
        it?.toString()?.trim()?.takeIf(String::isNotEmpty)
    }

    internal fun deduplicateNotificationText(title: String, vararg candidates: CharSequence?): String? {
        val cleanTitle = title.trim()
        return candidates.firstNotNullOfOrNull { raw ->
            val value = raw?.toString()?.trim()?.takeIf(String::isNotEmpty) ?: return@firstNotNullOfOrNull null
            if (value.equals(cleanTitle, ignoreCase = true)) null else value
        }
    }

    internal fun appendDistinctSubText(baseText: String?, title: String, subText: String?): String? {
        val cleanSub = subText?.trim()?.takeIf { it.isNotEmpty() } ?: return baseText
        if (cleanSub.equals(title.trim(), ignoreCase = true)) return baseText
        val cleanBase = baseText?.trim()?.takeIf { it.isNotEmpty() } ?: return cleanSub
        if (cleanBase.equals(cleanSub, ignoreCase = true) || cleanBase.contains(cleanSub, ignoreCase = true)) {
            return cleanBase
        }
        return "$cleanBase • $cleanSub"
    }

    private val EXISTING_TIME_OR_ETA_REGEX = Regex(
        """(?:\bleft\b|\bremaining\b|\b\d+\s*(?:sec|secs|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours)\b|\b\d+:\d{2}\b)""",
        RegexOption.IGNORE_CASE,
    )

    internal fun containsTimeOrEta(text: String?): Boolean =
        !text.isNullOrBlank() && EXISTING_TIME_OR_ETA_REGEX.containsMatchIn(text)

    internal fun estimateProgressRemainingMs(
        startProgress: Int,
        startElapsedMs: Long,
        currentProgress: Int,
        currentElapsedMs: Long,
        progressMax: Int,
    ): Long? {
        if (progressMax <= 0) return null
        val gained = currentProgress - startProgress
        val remaining = progressMax - currentProgress
        val elapsedMs = currentElapsedMs - startElapsedMs
        if (gained <= 0 || remaining <= 0 || elapsedMs < 1_500L) return null
        val ratePerMs = gained.toDouble() / elapsedMs.toDouble()
        if (ratePerMs <= 0.0) return null
        val estMs = (remaining.toDouble() / ratePerMs).toLong()
        return estMs.takeIf { it in 1_000L..86_400_000L }
    }

    internal fun formatEstimatedProgressRemaining(remainingMs: Long): String {
        val totalSeconds = (remainingMs / 1_000L).coerceAtLeast(1L)
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0 -> if (minutes > 0) "~${hours}h ${minutes}m left" else "~${hours}h left"
            minutes > 0 -> "~${minutes}m left"
            else -> "~${seconds}s left"
        }
    }

    fun getOrLoadAppLabel(context: Context, packageName: String): String {
        if (packageName.isBlank()) return ""
        synchronized(appLabelCache) {
            appLabelCache.get(packageName)?.let { return it }
        }
        val label = runCatching {
            val info = context.packageManager.getApplicationInfoCompat(packageName)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: packageName
        synchronized(appLabelCache) {
            appLabelCache.put(packageName, label)
        }
        return label
    }
}
