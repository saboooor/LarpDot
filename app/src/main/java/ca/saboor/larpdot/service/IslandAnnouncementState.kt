package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Transient announcement banner content shown on a compact Live Update or Custom Island pill. */
data class IslandAnnouncement(
    val key: String,
    val title: String,
    val subtitle: String,
)

internal fun liveUpdateAnnouncementSignature(info: NotificationActivityInfo): String =
    "${info.title.trim()}|${info.text.orEmpty().trim()}|${info.shortCriticalText.orEmpty().trim()}"

internal fun customNotificationAnnouncementSignature(item: CustomNotification): String =
    "${item.title.trim()}|${item.text.trim()}"

internal fun shouldAnnounceUpdate(
    previousSignature: String?,
    newSignature: String,
    allowAnnouncement: Boolean,
): Boolean {
    if (!allowAnnouncement) return false
    if (newSignature.replace("|", "").isBlank()) return false
    return previousSignature != newSignature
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

internal fun buildLiveUpdateAnnouncement(info: NotificationActivityInfo): IslandAnnouncement? {
    if (info.kind != NotificationActivityKind.LIVE_UPDATE) return null
    return buildActivityAnnouncement(info)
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

/**
 * Tracks transient compact-island announcements for Live Updates and notification-backed Custom
 * Islands whenever their content is posted or updated, mirroring Music song announcements.
 */
internal object IslandAnnouncementState {
    const val DEFAULT_DURATION_MS = 3_600L

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val lock = Any()

    private val liveUpdateSignatures = mutableMapOf<String, String>()
    private val customNotificationSignatures = mutableMapOf<String, String>()

    private val _liveUpdateAnnouncement = MutableStateFlow<IslandAnnouncement?>(null)
    val liveUpdateAnnouncement: StateFlow<IslandAnnouncement?> = _liveUpdateAnnouncement.asStateFlow()

    private val _customNotificationAnnouncement = MutableStateFlow<IslandAnnouncement?>(null)
    val customNotificationAnnouncement: StateFlow<IslandAnnouncement?> = _customNotificationAnnouncement.asStateFlow()

    private var liveUpdateTimerJob: Job? = null
    private var customTimerJob: Job? = null

    fun announceActivity(
        info: NotificationActivityInfo,
        durationMs: Long = DEFAULT_DURATION_MS,
    ) {
        val announcement = buildActivityAnnouncement(info) ?: return
        triggerLiveUpdateAnnouncement(announcement, durationMs)
    }

    fun announceCustomNotification(
        item: CustomNotification,
        durationMs: Long = DEFAULT_DURATION_MS,
    ) {
        val announcement = buildCustomNotificationAnnouncement(item) ?: return
        triggerCustomAnnouncement(announcement, durationMs)
    }

    fun onLiveUpdatePosted(
        info: NotificationActivityInfo,
        allowAnnouncement: Boolean,
        durationMs: Long = DEFAULT_DURATION_MS,
    ) {
        if (info.kind != NotificationActivityKind.LIVE_UPDATE) {
            onLiveUpdateRemoved(info.key)
            return
        }
        val signature = liveUpdateAnnouncementSignature(info)
        val shouldAnnounce = synchronized(lock) {
            val previous = liveUpdateSignatures.put(info.key, signature)
            shouldAnnounceUpdate(previous, signature, allowAnnouncement)
        }
        if (!shouldAnnounce) return
        val announcement = buildLiveUpdateAnnouncement(info) ?: return
        triggerLiveUpdateAnnouncement(announcement, durationMs)
    }

    fun onLiveUpdateRemoved(key: String) {
        synchronized(lock) { liveUpdateSignatures.remove(key) }
        if (_liveUpdateAnnouncement.value?.key == key) {
            dismissLiveUpdate()
        }
    }

    fun clearLiveUpdates() {
        synchronized(lock) { liveUpdateSignatures.clear() }
        dismissLiveUpdate()
    }

    fun onCustomNotificationPosted(
        item: CustomNotification,
        allowAnnouncement: Boolean,
        durationMs: Long = DEFAULT_DURATION_MS,
    ) {
        val signature = customNotificationAnnouncementSignature(item)
        val shouldAnnounce = synchronized(lock) {
            val previous = customNotificationSignatures.put(item.key, signature)
            shouldAnnounceUpdate(previous, signature, allowAnnouncement)
        }
        if (!shouldAnnounce) return
        val announcement = buildCustomNotificationAnnouncement(item) ?: return
        triggerCustomAnnouncement(announcement, durationMs)
    }

    fun onCustomNotificationRemoved(key: String) {
        synchronized(lock) { customNotificationSignatures.remove(key) }
        if (_customNotificationAnnouncement.value?.key == key) {
            dismissCustomNotification()
        }
    }

    fun clearCustomNotifications() {
        synchronized(lock) { customNotificationSignatures.clear() }
        dismissCustomNotification()
    }

    private fun triggerLiveUpdateAnnouncement(announcement: IslandAnnouncement, durationMs: Long) {
        liveUpdateTimerJob?.cancel()
        _liveUpdateAnnouncement.value = announcement
        liveUpdateTimerJob = scope.launch {
            delay(durationMs)
            if (_liveUpdateAnnouncement.value == announcement) {
                _liveUpdateAnnouncement.value = null
            }
        }
    }

    private fun triggerCustomAnnouncement(announcement: IslandAnnouncement, durationMs: Long) {
        customTimerJob?.cancel()
        _customNotificationAnnouncement.value = announcement
        customTimerJob = scope.launch {
            delay(durationMs)
            if (_customNotificationAnnouncement.value == announcement) {
                _customNotificationAnnouncement.value = null
            }
        }
    }

    fun dismissLiveUpdate() {
        liveUpdateTimerJob?.cancel()
        liveUpdateTimerJob = null
        _liveUpdateAnnouncement.value = null
    }

    fun dismissCustomNotification() {
        customTimerJob?.cancel()
        customTimerJob = null
        _customNotificationAnnouncement.value = null
    }

    fun dismissAll() {
        dismissLiveUpdate()
        dismissCustomNotification()
    }
}
