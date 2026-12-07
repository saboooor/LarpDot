package ca.saboor.larpdot.service

import android.content.Context
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityState

internal data class CustomIslandSources(
    val media: MediaTrackInfo,
    val activity: NotificationActivityInfo?,
    val notification: CustomNotification?,
    val activityNotification: CustomNotification?,
    val appPackage: String?,
    val activityCustomContentNotification: CustomNotification? = null,
) {
    val notificationKey get() = notification?.key ?: activity?.key
    val image get() = (notification ?: activityNotification)?.artwork
    val notificationIcon get() = (notification ?: activityNotification)?.smallIcon
    val notificationColor get() = (notification ?: activityNotification)?.notificationColor
    val notificationContentView
        get() = notification?.contentView
            ?: activityCustomContentNotification?.customContentView
            ?: activityCustomContentNotification?.contentView
            ?: activityNotification?.contentView
    val hasCustomNotificationContent: Boolean
        get() = (notification ?: activityCustomContentNotification ?: activityNotification)?.hasCustomContent == true
    val notificationActions: List<NotificationActivityAction>
        get() {
            val target = notification ?: activityNotification
            return if (target != null) {
                mergeNotificationActions(target.actions, target.smartActions)
            } else {
                activity?.actions.orEmpty()
            }
        }
    val notificationReplyAction: CustomReplyAction?
        get() = (notification ?: activityNotification)?.replyAction
    val notificationQuickReplies: List<String>
        get() {
            val target = notification ?: activityNotification ?: return emptyList()
            val reply = target.replyAction ?: return emptyList()
            return mergeQuickReplyChoices(target.smartReplies, reply.choices)
        }
    val notificationMessages: List<CustomChatMessage>
        get() = (notification ?: activityNotification)?.messages.orEmpty()
}

internal fun CustomIsland.resolveSources(
    media: MediaTrackInfo,
    currentActivity: NotificationActivityInfo?,
    activities: List<NotificationActivityInfo>,
    notifications: Map<String, CustomNotification>,
    locked: Boolean,
    lockScreenPolicy: LockScreenNotificationPolicy = LockScreenNotificationPolicy(),
): CustomIslandSources {
    val source = condition.takeIf { visibility == CustomIslandVisibility.CONDITIONAL }
    val activity = if (source == CustomIslandCondition.LIVE_ACTIVITY) {
        val kind = activityKind
        if (kind == null) currentActivity
        else activities.asSequence().filter { it.kind == kind }.maxByOrNull { it.postedAtMillis }
    } else null
    val visibleNotifications = if (locked) {
        notifications.values.filter { it.isVisibleOnLockScreen(lockScreenPolicy) }
    } else {
        notifications.values
    }
    val notification = if (source == CustomIslandCondition.NOTIFICATION) matchingNotification(visibleNotifications) else null
    val activityNotification = activity?.let { act ->
        notifications[act.key]?.takeIf { !locked || it.isVisibleOnLockScreen(lockScreenPolicy) }
    }
    val activityCustomContentNotification = activity?.let { act ->
        findAppCustomNotificationContent(act, notifications, locked, lockScreenPolicy)
    }
    val app = when (source) {
        CustomIslandCondition.NOTIFICATION -> notification?.packageName
        CustomIslandCondition.LIVE_ACTIVITY -> activity?.packageName
        else -> media.playerPackageName
    }
    return CustomIslandSources(
        media = media,
        activity = activity,
        notification = notification,
        activityNotification = activityNotification,
        appPackage = app,
        activityCustomContentNotification = activityCustomContentNotification,
    )
}

private fun CustomIsland.currentSources(
    locked: Boolean,
    lockScreenPolicy: LockScreenNotificationPolicy = ScreenStateTracker.lockScreenNotificationPolicy.value,
): CustomIslandSources = resolveSources(
    MediaPlaybackState.currentTrack.value,
    NotificationActivityState.current.value,
    NotificationActivityState.eligibleActivities.value,
    CustomIslandNotifications.active.value,
    locked,
    lockScreenPolicy,
)

internal fun CustomIsland.performCurrentNotificationAction(
    key: String?,
    action: NotificationActivityAction,
    onUnavailable: (() -> Unit)? = null,
) {
    if (key == null || ScreenStateTracker.isDeviceLocked.value) return
    val sources = currentSources(locked = false)
    if (sources.notificationKey == key && action in sources.notificationActions) {
        NotificationActivityState.perform(action, onUnavailable)
    } else onUnavailable?.invoke()
}

internal fun CustomIsland.sendCurrentQuickReply(
    context: Context,
    key: String?,
    replyText: String,
): Boolean {
    if (key == null || ScreenStateTracker.isDeviceLocked.value) return false
    val sources = currentSources(locked = false)
    val replyAction = sources.notificationReplyAction ?: return false
    if (sources.notificationKey != key) return false
    return CustomIslandNotifications.sendQuickReply(context, replyAction, replyText)
}

internal fun CustomIsland.runTapAction(
    context: Context,
    expand: () -> Unit,
    onAppLaunched: ((packageName: String?) -> Unit)? = null,
) {
    val isLocked = ScreenStateTracker.isDeviceLocked.value
    val lockPolicy = ScreenStateTracker.lockScreenNotificationPolicy.value
    val handled = when (tapAction) {
        CustomIslandTapAction.EXPAND -> {
            expand()
            true
        }
        CustomIslandTapAction.NONE -> true
        CustomIslandTapAction.OPEN_APP -> {
            val app = tapAppPackage ?: currentSources(isLocked, lockPolicy).appPackage
            val opened = app != null && NotificationActivityState.openApp(context, app)
            if (opened) onAppLaunched?.invoke(app)
            opened
        }
        CustomIslandTapAction.OPEN_NOTIFICATION -> {
            val sources = currentSources(isLocked, lockPolicy)
            val notification = sources.notification ?: sources.activityNotification
            val (opened, launchedPkg) = when {
                notification != null -> NotificationActivityState.open(context, notification.packageName, notification.contentIntent) to notification.packageName
                sources.activity != null -> NotificationActivityState.open(context, sources.activity) to sources.activity.packageName
                else -> false to null
            }
            if (opened) onAppLaunched?.invoke(launchedPkg)
            opened || isLocked
        }
        CustomIslandTapAction.RUN_NOTIFICATION_ACTION -> {
            if (isLocked) true
            else {
                val title = notificationActionTitle.trim()
                val action = currentSources(locked = false).notificationActions
                    .firstOrNull { it.title.equals(title, ignoreCase = true) }
                if (action != null) {
                    NotificationActivityState.perform(action)
                    true
                } else false
            }
        }
    }
    if (!handled && hasExpandedContent) {
        expand()
    }
}
