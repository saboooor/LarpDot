package ca.saboor.larpdot.service

import android.app.ActivityOptions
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
    private val contentNotification get() = notification ?: activityCustomContentNotification ?: activityNotification
    val notificationContentView
        get() = contentNotification?.customContentView ?: contentNotification?.contentView ?: activityNotification?.contentView
    val notificationContentText: String
        get() {
            val item = contentNotification
            val title = item?.title.orEmpty().ifBlank { activity?.title.orEmpty() }
            val body = item?.text.orEmpty().ifBlank { formatConversationHistory(item?.messages.orEmpty()) }
                .ifBlank { activity?.text.orEmpty() }
            return listOf(title, body).filter(String::isNotBlank).distinct().joinToString("\n")
        }
    val hasCustomNotificationContent: Boolean
        get() = contentNotification?.hasCustomContent == true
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

internal fun CustomIsland.currentSources(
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
    context: Context,
    key: String?,
    action: NotificationActivityAction,
    onUnavailable: (() -> Unit)? = null,
) {
    if (key == null) return
    NotificationActivityState.perform(context, onUnavailable) {
        val sources = currentSources(locked = false)
        action.takeIf { sources.notificationKey == key && it in sources.notificationActions }
    }
}

internal fun CustomIsland.sendCurrentQuickReply(
    context: Context,
    key: String?,
    replyText: String,
): Boolean {
    if (key == null) return false
    val sources = currentSources(locked = false)
    val replyAction = sources.notificationReplyAction ?: return false
    if (sources.notificationKey != key) return false
    return CustomIslandNotifications.sendQuickReply(context, replyAction, replyText)
}

internal fun CustomIsland.runTapAction(
    context: Context,
    expand: () -> Unit,
    displayedSources: CustomIslandSources? = null,
    launchOptions: ActivityOptions? = null,
    onAppLaunched: ((String?) -> Unit)? = null,
) {
    val isLocked = ScreenStateTracker.isDeviceLocked.value
    val lockPolicy = ScreenStateTracker.lockScreenNotificationPolicy.value
    fun tapSources() = displayedSources ?: currentSources(isLocked, lockPolicy)
    val handled = when (tapAction) {
        CustomIslandTapAction.EXPAND -> {
            expand()
            true
        }
        CustomIslandTapAction.NONE -> true
        CustomIslandTapAction.OPEN_APP -> {
            val app = tapAppPackage ?: tapSources().appPackage
            val opened = app != null && NotificationActivityState.openApp(context, app, launchOptions)
            if (opened) onAppLaunched?.invoke(app)
            opened
        }
        CustomIslandTapAction.OPEN_NOTIFICATION -> {
            val sources = tapSources()
            val notification = sources.notification ?: sources.activityNotification
            val opened = when {
                notification != null -> NotificationActivityState.open(
                    context, notification.packageName, notification.contentIntent, launchOptions,
                )
                sources.activity != null -> NotificationActivityState.open(context, sources.activity, launchOptions)
                else -> false
            }
            if (opened) onAppLaunched?.invoke(notification?.packageName ?: sources.activity?.packageName)
            opened || isLocked
        }
        CustomIslandTapAction.RUN_NOTIFICATION_ACTION -> {
            val sources = tapSources()
            val title = notificationActionTitle.trim()
            val action = sources.notificationActions.firstOrNull { it.title.equals(title, ignoreCase = true) }
            if (action != null) performCurrentNotificationAction(context, sources.notificationKey, action)
            action != null || isLocked
        }
    }
    if (!handled && hasExpandedContent) {
        expand()
    }
}
