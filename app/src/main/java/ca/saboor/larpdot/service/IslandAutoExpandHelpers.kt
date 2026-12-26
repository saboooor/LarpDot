package ca.saboor.larpdot.service

import android.view.View
import android.view.WindowManager
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivitySettings

internal const val AUTO_EXPAND_DURATION_MS = 3_500L
internal const val AUTO_EXPAND_QUEUE_GAP_MS = 160L
internal const val AUTO_EXPAND_MUSIC_KEY = "__auto_expand_music__"
internal const val AUTO_EXPAND_CUSTOM_PREFIX = "__auto_expand_custom__:"

internal fun View.performIslandHaptic(feedbackConstant: Int) {
    if (OverlayPreferences.hapticsEnabled) {
        performHapticFeedback(feedbackConstant)
    }
}

internal fun resolveExpandedAutoCollapseDelayMs(timeoutSeconds: Int): Long? =
    if (timeoutSeconds <= 0) null else timeoutSeconds.toLong() * 1000L

/**
 * Coalesces repeated requests on a single thread into at most one scheduled execution per turn.
 */
internal class CoalescingTrigger(
    private val schedule: (Runnable) -> Unit,
    private val cancel: (Runnable) -> Unit,
    private val action: () -> Unit,
) {
    private var pending = false
    private val runnable = Runnable {
        if (!pending) return@Runnable
        pending = false
        action()
    }

    fun request() {
        if (pending) return
        pending = true
        schedule(runnable)
    }

    fun cancelPending() {
        if (!pending) return
        pending = false
        cancel(runnable)
    }

    val isPending: Boolean get() = pending
}

internal fun WindowManager.LayoutParams.geometryDiffersFrom(other: WindowManager.LayoutParams?): Boolean =
    other == null ||
        width != other.width ||
        height != other.height ||
        x != other.x ||
        y != other.y ||
        flags != other.flags ||
        gravity != other.gravity ||
        preferredRefreshRate != other.preferredRefreshRate

internal class AutoExpandAlertQueue {
    private val queued = ArrayDeque<NotificationActivityInfo>()

    fun isNotEmpty(): Boolean = queued.isNotEmpty()

    fun enqueue(info: NotificationActivityInfo) {
        val existingIndex = queued.indexOfFirst { it.key == info.key }
        if (existingIndex >= 0) {
            queued[existingIndex] = info
        } else {
            queued.addLast(info)
        }
    }

    fun updateLive(liveShortTerms: List<NotificationActivityInfo>) {
        if (queued.isEmpty()) return
        val liveByKey = liveShortTerms.associateBy { it.key }
        for (i in queued.indices) {
            liveByKey[queued[i].key]?.let { queued[i] = it }
        }
    }

    fun pollNext(isDismissed: (String) -> Boolean): NotificationActivityInfo? {
        while (queued.isNotEmpty()) {
            val next = queued.removeFirst()
            if (!isDismissed(next.key)) return next
        }
        return null
    }

    fun clear() {
        queued.clear()
    }
}

internal fun autoExpandActivitySignature(info: NotificationActivityInfo): String =
    if (info.kind == NotificationActivityKind.LIVE_UPDATE) {
        "${info.title}\u0000${info.text.orEmpty()}\u0000${info.shortCriticalText.orEmpty()}"
    } else {
        info.title
    }

private fun selectPendingAlertActivities(
    activities: List<NotificationActivityInfo>,
    seenSignatures: Map<String, String>,
    isDismissed: (String) -> Boolean,
    shouldStart: (NotificationActivityInfo) -> Boolean,
    shouldUpdate: (NotificationActivityInfo) -> Boolean,
): List<NotificationActivityInfo> = activities
    .filter { !isDismissed(it.key) }
    .filter { info ->
        val previous = seenSignatures[info.key]
        val current = autoExpandActivitySignature(info)
        if (previous == null) shouldStart(info) else previous != current && shouldUpdate(info)
    }
    .sortedWith(compareBy({ it.postedAtMillis }, { it.key }))

internal fun selectAutoExpandActivities(
    activities: List<NotificationActivityInfo>,
    seenSignatures: Map<String, String>,
    settings: NotificationActivitySettings,
    isDismissed: (String) -> Boolean,
): List<NotificationActivityInfo> = selectPendingAlertActivities(
    activities = activities,
    seenSignatures = seenSignatures,
    isDismissed = isDismissed,
    shouldStart = settings::shouldAutoExpandOnStart,
    shouldUpdate = settings::shouldAutoExpandOnUpdate,
)

internal fun selectAutoAnnounceActivities(
    activities: List<NotificationActivityInfo>,
    seenSignatures: Map<String, String>,
    settings: NotificationActivitySettings,
    isDismissed: (String) -> Boolean,
): List<NotificationActivityInfo> = selectPendingAlertActivities(
    activities = activities,
    seenSignatures = seenSignatures,
    isDismissed = isDismissed,
    shouldStart = settings::shouldAnnounceOnStart,
    shouldUpdate = settings::shouldAnnounceOnUpdate,
)

internal fun selectAutoExpandActivity(
    activities: List<NotificationActivityInfo>,
    seenSignatures: Map<String, String>,
    settings: NotificationActivitySettings,
    isDismissed: (String) -> Boolean,
): NotificationActivityInfo? = selectAutoExpandActivities(
    activities = activities,
    seenSignatures = seenSignatures,
    settings = settings,
    isDismissed = isDismissed,
).lastOrNull()

internal fun isPermanentShortTermAlert(
    info: NotificationActivityInfo,
    settings: NotificationActivitySettings,
): Boolean = when (info.kind) {
    NotificationActivityKind.BATTERY_CHARGING -> info.key == "system_battery_charging" && settings.permanentCharging
    NotificationActivityKind.BATTERY_LOW -> settings.permanentLowBattery
    NotificationActivityKind.SOUND_MODE -> settings.permanentSoundMode
    NotificationActivityKind.DND -> settings.permanentDnd &&
        !isDndOffTitle(info.title)
    NotificationActivityKind.BLUETOOTH -> settings.permanentBluetooth &&
        info.text?.contains("Disconnected", ignoreCase = true) != true
    NotificationActivityKind.AUDIO_OUTPUT -> settings.permanentAudioOutput
    NotificationActivityKind.SYSTEM_STATUS -> (settings.permanentSystemStatus || info.key == SystemEventManager.SYSTEM_STATUS_THERMAL_KEY) &&
        !isSystemStatusInactiveTitle(info.title)
    else -> false
}
