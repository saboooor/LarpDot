package ca.saboor.larpdot.service

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages temporary per-activity snoozes (in-memory) and persistent notification channel mutes
 * (backed by [OverlayPreferences]) so users can silence noisy activities directly from the island.
 */
object ActivityMuteStore {
    const val DEFAULT_SNOOZE_DURATION_MS = 60L * 60L * 1000L // 1 hour
    const val SHORT_SNOOZE_DURATION_MS = 15L * 60L * 1000L // 15 minutes
    const val UNTIL_DISMISSED_EXPIRY = Long.MAX_VALUE

    private val snoozedKeys = ConcurrentHashMap<String, Long>()
    private val _versionFlow = MutableStateFlow(0L)
    val versionFlow: StateFlow<Long> = _versionFlow.asStateFlow()

    private val _activeSnoozedKeysFlow = MutableStateFlow<Set<String>>(emptySet())
    val activeSnoozedKeysFlow: StateFlow<Set<String>> = _activeSnoozedKeysFlow.asStateFlow()

    val mutedChannelsFlow: StateFlow<Set<String>>
        get() = OverlayPreferences.mutedNotificationChannelsFlow

    fun channelKey(packageName: String, channelId: String): String =
        "${packageName.trim()}|${channelId.trim()}"

    fun parseChannelKey(entry: String): Pair<String, String>? {
        val separator = entry.indexOf('|')
        if (separator <= 0 || separator >= entry.lastIndex) return null
        val pkg = entry.substring(0, separator).trim()
        val channel = entry.substring(separator + 1).trim()
        if (pkg.isEmpty() || channel.isEmpty()) return null
        return pkg to channel
    }

    fun snoozeActivity(
        key: String,
        durationMs: Long = DEFAULT_SNOOZE_DURATION_MS,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ) {
        if (key.isBlank()) return
        val expiresAt = if (durationMs == UNTIL_DISMISSED_EXPIRY || durationMs <= 0L) {
            UNTIL_DISMISSED_EXPIRY
        } else {
            // Keep the until-dismissed sentinel reserved even if a timed deadline overflows.
            nowElapsedMs + minOf(durationMs, UNTIL_DISMISSED_EXPIRY - 1 - nowElapsedMs)
        }
        snoozedKeys[key] = expiresAt
        publishSnoozeChange(nowElapsedMs)
    }

    fun clearSnooze(key: String) {
        if (snoozedKeys.remove(key) != null) {
            publishSnoozeChange()
        }
    }

    fun pruneRemovedKeys(activeKeys: Set<String>, nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        pruneSnoozes(activeKeys, nowElapsedMs)
    }

    // A quiet notification may never be reposted. Wait for the earliest deadline,
    // recalculating on edits and wake because elapsedRealtime includes deep sleep.
    internal suspend fun observeSnoozeExpiry(
        screenOn: StateFlow<Boolean>,
        elapsedMs: () -> Long = SystemClock::elapsedRealtime,
    ) {
        combine(versionFlow, screenOn) { _, _ -> snoozedKeys.values.minOrNull() }
            .collectLatest { deadline ->
                if (deadline == null || deadline == UNTIL_DISMISSED_EXPIRY) return@collectLatest
                var now = elapsedMs()
                while (now < deadline) {
                    delay(deadline - now)
                    now = elapsedMs()
                }
                pruneSnoozes(activeKeys = null, nowElapsedMs = now)
            }
    }

    private fun pruneSnoozes(activeKeys: Set<String>?, nowElapsedMs: Long) {
        var changed = false
        for ((key, expiresAt) in snoozedKeys.entries) {
            val expired = expiresAt != UNTIL_DISMISSED_EXPIRY && nowElapsedMs >= expiresAt
            val gone = expiresAt == UNTIL_DISMISSED_EXPIRY && activeKeys != null && key !in activeKeys
            if ((expired || gone) && snoozedKeys.remove(key, expiresAt)) {
                changed = true
            }
        }
        if (changed) {
            publishSnoozeChange(nowElapsedMs)
        }
    }

    fun clearAllSnoozes() {
        if (snoozedKeys.isNotEmpty()) {
            snoozedKeys.clear()
            publishSnoozeChange()
        }
    }

    fun isSnoozed(key: String, nowElapsedMs: Long = SystemClock.elapsedRealtime()): Boolean {
        val expiresAt = snoozedKeys[key] ?: return false
        if (expiresAt != UNTIL_DISMISSED_EXPIRY && nowElapsedMs >= expiresAt) {
            if (snoozedKeys.remove(key, expiresAt)) {
                publishSnoozeChange(nowElapsedMs)
                return false
            }
            val updatedExpiry = snoozedKeys[key] ?: return false
            return updatedExpiry == UNTIL_DISMISSED_EXPIRY || nowElapsedMs < updatedExpiry
        }
        return true
    }

    fun muteChannel(context: Context, packageName: String, channelId: String) {
        if (packageName.isBlank() || channelId.isBlank()) return
        OverlayPreferences.addMutedNotificationChannel(context, channelKey(packageName, channelId))
        bumpVersion()
    }

    fun unmuteChannel(context: Context, entry: String) {
        OverlayPreferences.removeMutedNotificationChannel(context, entry)
        bumpVersion()
    }

    fun clearMutedChannels(context: Context) {
        OverlayPreferences.setMutedNotificationChannels(context, emptySet())
        bumpVersion()
    }

    fun isChannelMuted(packageName: String, channelId: String?): Boolean {
        if (packageName.isBlank() || channelId.isNullOrBlank()) return false
        return channelKey(packageName, channelId) in OverlayPreferences.mutedNotificationChannelsFlow.value
    }

    fun isMutedOrSnoozed(
        key: String,
        packageName: String,
        channelId: String?,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ): Boolean = isSnoozed(key, nowElapsedMs) || isChannelMuted(packageName, channelId)

    internal fun resetForTest() {
        snoozedKeys.clear()
        _activeSnoozedKeysFlow.value = emptySet()
        _versionFlow.value = 0L
    }

    private fun publishSnoozeChange(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        // An expiry and a fresh snooze can publish from different threads.
        synchronized(snoozedKeys) {
            _activeSnoozedKeysFlow.value = snoozedKeys.entries.mapNotNull { (key, expiresAt) ->
                if (expiresAt == UNTIL_DISMISSED_EXPIRY || nowElapsedMs < expiresAt) key else null
            }.toSet()
        }
        bumpVersion()
    }

    private fun bumpVersion() {
        _versionFlow.update { it + 1L }
        runCatching { ca.saboor.larpdot.notification.NotificationActivityState.refreshVisibility() }
    }
}
