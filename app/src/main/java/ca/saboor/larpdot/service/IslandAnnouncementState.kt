package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActivityInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Transient announcement banner content shown on a compact Live Update or Custom Island pill. */
data class IslandAnnouncement(
    val key: String,
    val title: String,
    val subtitle: String,
    val customIslandIds: Set<String> = emptySet(),
)

internal fun CustomIsland.notificationAlertMode(
    notification: CustomNotification,
    previousMatchKey: String?,
    previous: CustomNotification?,
): AutoAlertMode {
    if (previous == null) return effectiveAlertMode
    if (previous === notification) return AutoAlertMode.OFF

    val titleChanged = previous.title.trim() != notification.title.trim()
    val contentChanged = previous.text.trim() != notification.text.trim()
    val isUpdate = previousMatchKey == notification.key
    if (!isUpdate || updateFilter.anyUpdate) {
        // Keep the original repost behavior for "Any update" and newly matching notifications.
        if (!titleChanged && !contentChanged && previous.postedAt == notification.postedAt) return AutoAlertMode.OFF
        return if (isUpdate) effectiveUpdateAlertMode else effectiveAlertMode
    }
    if (effectiveUpdateAlertMode == AutoAlertMode.OFF) return AutoAlertMode.OFF
    val channelChanged = previous.channelId != notification.channelId
    val fieldChanged = updateFilter.fields.any { field ->
        when (field) {
            CustomUpdateField.TITLE -> titleChanged
            CustomUpdateField.CONTENT -> contentChanged
            CustomUpdateField.CHANNEL -> channelChanged
            CustomUpdateField.ACTIONS -> previous.actionLabels != notification.actionLabels
            CustomUpdateField.PROGRESS -> previous.progress != notification.progress
            CustomUpdateField.SENDER -> latestConversationSender(previous.messages) != latestConversationSender(notification.messages)
            CustomUpdateField.MESSAGES -> previous.messages != notification.messages
        }
    }
    if (fieldChanged) return effectiveUpdateAlertMode
    if (updateFilter.captures.isNotEmpty() && (titleChanged || contentChanged || channelChanged)) {
        val before = notificationRule.extractCaptureValues(previous)
        val after = notificationRule.extractCaptureValues(notification)
        if (updateFilter.captures.any { before[it]?.text != after[it]?.text }) return effectiveUpdateAlertMode
    }
    return AutoAlertMode.OFF
}

internal fun buildActivityAnnouncement(info: NotificationActivityInfo): IslandAnnouncement? {
    val title = info.title.trim().ifBlank { info.appName.trim() }
    val rawText = info.text?.trim().orEmpty()
    val critical = info.shortCriticalText?.trim().orEmpty()
    val fallbackDetail = when {
        info.bluetoothBatteryPercent != null -> "${info.bluetoothBatteryPercent}%"
        info.progress != null && info.progressMax != null && info.progressMax > 0 ->
            "${((info.progress * 100f) / info.progressMax).toInt().coerceIn(0, 100)}%"
        else -> ""
    }
    val subtitle = when {
        rawText.isNotEmpty() && !rawText.equals(title, ignoreCase = true) -> rawText
        critical.isNotEmpty() && !critical.equals(title, ignoreCase = true) -> critical
        fallbackDetail.isNotEmpty() && !fallbackDetail.equals(title, ignoreCase = true) -> fallbackDetail
        else -> ""
    }
    if (title.isBlank() && subtitle.isBlank()) return null
    return IslandAnnouncement(key = info.key, title = title, subtitle = subtitle)
}

internal fun buildCustomNotificationAnnouncement(item: CustomNotification): IslandAnnouncement? {
    val title = item.title.trim()
    val rawText = item.text.trim()
    val subtitle = if (rawText.equals(title, ignoreCase = true)) "" else rawText
    if (title.isBlank() && subtitle.isBlank()) return null
    val resolvedTitle = title.ifBlank { subtitle }
    val resolvedSubtitle = if (title.isBlank()) "" else subtitle
    return IslandAnnouncement(key = item.key, title = resolvedTitle, subtitle = resolvedSubtitle)
}

/** Each presentation has its own readers, so a replaced or dismissed announcement cannot hold its successor. */
internal class AnnouncementReading {
    private val readers = MutableStateFlow(0)
    fun begin() { readers.update { it + 1 } }
    fun finish() { readers.update { it - 1 } }
    suspend fun awaitFinished() { readers.first { it == 0 } }
}

internal class AnnouncementTimer {
    val reading = MutableStateFlow<AnnouncementReading?>(null)
    private var job: Job? = null

    fun start(scope: CoroutineScope, durationMs: Long, expire: () -> Unit) {
        job?.cancel()
        val current = AnnouncementReading()
        reading.value = current
        job = scope.launch {
            delay(durationMs)
            current.awaitFinished()
            if (reading.value === current) {
                reading.value = null
                expire()
            }
        }
    }

    fun cancel() {
        job?.cancel()
        reading.value = null
    }
}

/**
 * Tracks transient compact-island announcements for Live Updates and notification-backed Custom
 * Islands whenever their content is posted or updated, mirroring Music song announcements.
 */
internal object IslandAnnouncementState {
    const val DEFAULT_DURATION_MS = 3_600L

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private class AnnouncementChannel {
        private val _state = MutableStateFlow<IslandAnnouncement?>(null)
        val state: StateFlow<IslandAnnouncement?> = _state.asStateFlow()
        val timer = AnnouncementTimer()

        fun trigger(announcement: IslandAnnouncement, durationMs: Long) {
            _state.value = announcement
            timer.start(scope, durationMs) { _state.value = null }
        }

        fun removeKey(key: String) {
            if (_state.value?.key == key) dismiss()
        }

        fun dismiss() {
            timer.cancel()
            _state.value = null
        }
    }

    private val liveUpdateChannel = AnnouncementChannel()
    private val customChannel = AnnouncementChannel()

    val liveReading = liveUpdateChannel.timer.reading
    val customReading = customChannel.timer.reading

    val liveUpdateAnnouncement: StateFlow<IslandAnnouncement?> = liveUpdateChannel.state
    val customNotificationAnnouncement: StateFlow<IslandAnnouncement?> = customChannel.state

    fun announceActivity(
        info: NotificationActivityInfo,
        durationMs: Long = DEFAULT_DURATION_MS,
    ) {
        val announcement = buildActivityAnnouncement(info) ?: return
        liveUpdateChannel.trigger(announcement, durationMs)
    }

    fun announceCustomNotification(
        item: CustomNotification,
        islandIds: Set<String>,
        durationMs: Long = DEFAULT_DURATION_MS,
    ) {
        val announcement = buildCustomNotificationAnnouncement(item) ?: return
        customChannel.trigger(announcement.copy(customIslandIds = islandIds), durationMs)
    }

    fun onLiveUpdateRemoved(key: String) = liveUpdateChannel.removeKey(key)

    fun clearLiveUpdates() = liveUpdateChannel.dismiss()

    fun onCustomNotificationRemoved(key: String) = customChannel.removeKey(key)

    fun clearCustomNotifications() = customChannel.dismiss()

    fun dismissLiveUpdate() = liveUpdateChannel.dismiss()

    fun dismissCustomNotification() = customChannel.dismiss()

    fun dismissAll() {
        liveUpdateChannel.dismiss()
        customChannel.dismiss()
    }
}
