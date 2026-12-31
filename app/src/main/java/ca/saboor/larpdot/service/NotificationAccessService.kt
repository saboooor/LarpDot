package ca.saboor.larpdot.service

import android.app.Notification
import android.app.NotificationChannel
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.os.BundleCompat
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Service to listen for system notifications and active media sessions
 * when Notification Access is granted.
 */
class NotificationAccessService : NotificationListenerService() {
    private var mediaSessionManager: MediaSessionManager? = null
    private val listenerScope = MainScope()
    private var blacklistObserver: Job? = null

    private fun isMediaNotification(notification: Notification): Boolean {
        val extras = notification.extras ?: return false
        return extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
            extras.getString(Notification.EXTRA_TEMPLATE)?.contains("MediaStyle") == true ||
            notification.category == Notification.CATEGORY_TRANSPORT
    }

    private fun capArtworkBitmap(bitmap: Bitmap, maxDimensionPx: Int = 512): Bitmap {
        if (bitmap.isRecycled) return bitmap
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDimensionPx || maxSide <= 0) return bitmap
        val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
        val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return runCatching { bitmap.scale(targetW, targetH) }
            .getOrDefault(bitmap)
    }

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        if (activeService === this) MediaPlaybackState.updateFromControllers(controllers)
    }

    private val listenerComponent by lazy { ComponentName(this, NotificationAccessService::class.java) }

    private fun refreshMediaSessions(restoring: Set<String>? = null) {
        val manager = mediaSessionManager ?: return
        val sessions = manager.getActiveSessions(listenerComponent)
        if (restoring == null || sessions.any { it.packageName in restoring }) {
            MediaPlaybackState.updateFromControllers(sessions)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaPlaybackState.initialize(this)
        NotificationActivityState.initialize(this)
        activeService = this
        _isListenerConnected.value = true
        mediaSessionManager = getSystemService(MediaSessionManager::class.java)
        observeBlacklist()
        runCatching {
            mediaSessionManager?.addOnActiveSessionsChangedListener(sessionsChangedListener, listenerComponent)
            refreshMediaSessions()
        }.onFailure { Log.w(TAG, "Could not connect to media sessions", it) }
        restoreNotifications()
    }

    private fun observeBlacklist() {
        blacklistObserver?.cancel()
        val enabled = OverlayPreferences.appBlacklistEnabledFlow
        val packages = OverlayPreferences.blacklistedPackagesFlow
        var previous = if (enabled.value) packages.value else emptySet()
        blacklistObserver = listenerScope.launch {
            combine(enabled, packages) { on, apps -> if (on) apps else emptySet() }.collect { blocked ->
                if (activeService !== this@NotificationAccessService || previous == blocked) return@collect
                val allowedAgain = previous - blocked
                previous = blocked
                CustomIslandNotifications.removeBlocked(blocked)
                NotificationActivityState.refreshVisibility()
                // Android does not repost notifications or sessions when a local filter changes.
                if (allowedAgain.isNotEmpty()) {
                    runCatching { refreshMediaSessions(allowedAgain) }
                        .onFailure { Log.w(TAG, "Could not refresh media sessions", it) }
                    restoreNotifications(allowedAgain)
                } else if (ShizukuCompat.status.value == ShizukuAccessState.READY) {
                    reconcileLiveUpdates()
                }
            }
        }
    }

    private fun restoreNotifications(packages: Set<String>? = null) {
        runCatching { activeNotifications }.onSuccess { notifications ->
            val ranking = runCatching { currentRanking }.getOrNull()
            notifications?.forEach { sbn ->
                if (packages != null && sbn.packageName !in packages) return@forEach
                updateNotificationActivities(sbn, allowAnnouncement = false, rankingMap = ranking)
                if (MediaPlaybackState.isPackageBlacklisted(sbn.packageName)) return@forEach
                runCatching {
                    val notif = sbn.notification ?: return@forEach
                    if (!isMediaNotification(notif)) return@forEach
                    updateMediaControls(sbn, notif, extractMediaSessionToken(notif.extras))
                }.onFailure { Log.w(TAG, "Could not restore media notification", it) }
            }
            ShizukuLiveUpdateSuppressor.reconcileActiveNotifications(this, notifications)
        }.onFailure { Log.w(TAG, "Could not read active notifications", it) }
    }

    private fun updateNotificationActivities(
        sbn: StatusBarNotification,
        allowAnnouncement: Boolean = true,
        rankingMap: RankingMap? = null,
    ) {
        val resolvedRanking = rankingMap ?: runCatching { currentRanking }.getOrNull()
        runCatching { NotificationActivityState.update(this, sbn, allowAnnouncement = allowAnnouncement) }
            .onFailure { NotificationActivityState.remove(sbn.key) }
        runCatching {
            CustomIslandNotifications.post(
                sbn = sbn,
                context = this,
                allowAnnouncement = allowAnnouncement,
                rankingMap = resolvedRanking,
            )
        }.onFailure { CustomIslandNotifications.remove(sbn.key) }
        runCatching { ShizukuLiveUpdateSuppressor.onNotificationPosted(this, sbn) }
        if (sbn.isOngoing && sbn.packageName in DndModeResolver.MODE_NOTIFICATION_PACKAGES) {
            SystemEventManager.refreshActiveDoNotDisturbMode(this)
        }
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        super.onNotificationRankingUpdate(rankingMap)
        if (activeService !== this) return
        runCatching { CustomIslandNotifications.updateRankings(rankingMap) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null || activeService !== this) return
        updateNotificationActivities(sbn)

        try {
            val notif = sbn.notification
            val extras = notif?.extras
            if (extras == null || !isMediaNotification(notif) || MediaPlaybackState.isPackageBlacklisted(sbn.packageName)) {
                MediaPlaybackState.removeNotificationControls(sbn.key)
                return
            }
            handleMediaNotification(sbn, notif, extras)
        } catch (_: Exception) {}
    }

    private fun extractMediaSessionToken(extras: android.os.Bundle?): MediaSession.Token? =
        extras?.let { BundleCompat.getParcelable(it, Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java) }

    private fun updateMediaControls(
        sbn: StatusBarNotification,
        notif: Notification,
        sessionToken: MediaSession.Token?,
    ) {
        val extraMediaActions = notif.actions.orEmpty().mapNotNull { action ->
            val label = action.title?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val isExtraControl = EXTRA_MEDIA_ACTION_KEYWORDS.any { label.contains(it, ignoreCase = true) }
            if (isExtraControl && action.actionIntent != null && action.remoteInputs.isNullOrEmpty()) {
                label to action.actionIntent
            } else null
        }
        MediaPlaybackState.updateNotificationControls(
            key = sbn.key,
            packageName = sbn.packageName,
            sessionToken = sessionToken,
            contentIntent = notif.contentIntent,
            actions = extraMediaActions,
        )
    }

    private fun handleMediaNotification(
        sbn: StatusBarNotification,
        notif: Notification,
        extras: android.os.Bundle,
    ) {
        val sessionToken = extractMediaSessionToken(extras)
        updateMediaControls(sbn, notif, sessionToken)
        val controller = sessionToken?.let { runCatching { MediaController(this, it) }.getOrNull() }
        if (controller == null) {
            refreshMediaSessions()
        } else if (!MediaPlaybackState.attachDirectController(controller)) {
            return
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val artwork = extractMediaArtwork(notif, extras)

        if (artwork != null || title != null) {
            val boundedArtwork = artwork?.let { capArtworkBitmap(it) }
            val resolvedAppName = NotificationActivityState.getOrLoadAppLabel(this, sbn.packageName)
                .takeUnless { it == sbn.packageName }
            MediaPlaybackState.updateNotificationMetadata(
                title = title,
                artist = artist,
                artwork = boundedArtwork,
                packageName = sbn.packageName,
                appName = resolvedAppName,
                sessionToken = sessionToken,
            )
        }
    }

    private fun extractMediaArtwork(notif: Notification, extras: android.os.Bundle): Bitmap? {
        val direct = BundleCompat.getParcelable(extras, Notification.EXTRA_PICTURE, Bitmap::class.java)
            ?: BundleCompat.getParcelable(extras, Notification.EXTRA_LARGE_ICON_BIG, Bitmap::class.java)
        if (direct != null) return direct
        val largeIcon = notif.getLargeIcon() ?: return null
        return runCatching {
            val drawable = largeIcon.loadDrawable(this) ?: return@runCatching null
            if (drawable is BitmapDrawable) {
                drawable.bitmap
            } else if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                val bm = createBitmap(
                    drawable.intrinsicWidth.coerceAtMost(256),
                    drawable.intrinsicHeight.coerceAtMost(256),
                    Bitmap.Config.ARGB_8888,
                )
                val canvas = Canvas(bm)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bm
            } else null
        }.getOrNull()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        handleNotificationRemoved(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
        handleNotificationRemoved(sbn)
    }

    private fun handleNotificationRemoved(sbn: StatusBarNotification?) {
        if (activeService !== this) return
        sbn?.key?.let {
            MediaPlaybackState.removeNotificationControls(it)
            NotificationActivityState.remove(it)
            CustomIslandNotifications.remove(it)
            ShizukuLiveUpdateSuppressor.onNotificationRemoved(this, it)
        }

        if (sbn?.notification?.let(::isMediaNotification) == true) {
            runCatching { refreshMediaSessions() }
        }
    }

    override fun onListenerDisconnected() {
        stopListening()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        stopListening()
        listenerScope.cancel()
        super.onDestroy()
    }

    private fun stopListening() {
        blacklistObserver?.cancel()
        blacklistObserver = null
        runCatching { mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
        mediaSessionManager = null
        if (activeService !== this) return
        activeService = null
        _isListenerConnected.value = false
        CustomIslandNotifications.clear()
        NotificationActivityState.clearNotificationActivities()
        ShizukuLiveUpdateSuppressor.restoreAll(this)
        MediaPlaybackState.clear()
    }

    companion object {
        private const val TAG = "NotificationAccess"
        private val EXTRA_MEDIA_ACTION_KEYWORDS = listOf(
            "favorite", "favourite", "like", "thumb", "shuffle", "repeat", "heart",
        )
        private val _isListenerConnected = MutableStateFlow(false)
        val isListenerConnected: StateFlow<Boolean> = _isListenerConnected.asStateFlow()

        @Volatile
        private var activeService: NotificationAccessService? = null

        fun reconcileLiveUpdates() {
            val service = activeService ?: return
            if (!_isListenerConnected.value) return
            runCatching { service.activeNotifications }.onSuccess { notifications ->
                ShizukuLiveUpdateSuppressor.reconcileActiveNotifications(service, notifications)
            }.onFailure {
                Log.w(TAG, "Could not read active notifications for Live Update reconcile", it)
            }
        }

        fun activeNotificationsSnapshot(): List<StatusBarNotification> {
            val service = activeService ?: return emptyList()
            if (!_isListenerConnected.value) return emptyList()
            return runCatching { service.activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
        }

        internal suspend fun dismissNotification(key: String): Boolean = withContext(Dispatchers.IO) {
            val service = activeService ?: return@withContext false
            if (!_isListenerConnected.value) return@withContext false
            if (runCatching { service.cancelNotification(key) }.isFailure) return@withContext false
            // The platform handles the request asynchronously and can reject an ongoing notification.
            delay(500)
            runCatching { service.getActiveNotifications(arrayOf(key))?.isEmpty() == true }.getOrDefault(false)
        }

        fun resolveNotificationChannel(key: String): NotificationChannel? {
            val service = activeService ?: return null
            if (!_isListenerConnected.value) return null
            return runCatching {
                val map = service.currentRanking ?: return null
                val ranking = Ranking()
                if (map.getRanking(key, ranking)) ranking.channel else null
            }.getOrNull()
        }
    }
}
