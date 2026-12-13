package ca.saboor.larpdot.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState

internal data class AutomationIslandPayload(
    val id: String,
    val title: String,
    val subtitle: String?,
    val badge: String?,
    val progress: Int?,
    val progressMax: Int?,
    val accentColor: Int?,
    val durationMs: Long,
)

/**
 * Broadcast API for Tasker, MacroDroid, and Home Assistant automations.
 *
 * Opt-in via [OverlayPreferences.isAutomationIntentsEnabled].
 *
 * Supported actions:
 * - [ACTION_SHOW_ISLAND]: Show or update a dynamic island card.
 *   Extras: `id` (String), `title` (String, required), `subtitle` (String), `badge` (String),
 *   `progress` (Int), `progress_max` (Int), `accent` (String `#RRGGBB` or Int color), `duration_ms` (Long).
 * - [ACTION_DISMISS_ISLAND]: Dismiss an automation island (`id`, or omit / `*` to dismiss all).
 * - [ACTION_SET_OVERLAY_ENABLED]: Enable/disable LarpDot overlay (`enabled` Boolean, omit to toggle).
 */
class AutomationBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (!OverlayPreferences.isAutomationIntentsEnabled(context)) return

        when (action) {
            ACTION_SHOW_ISLAND -> {
                val payload = parseShowIntent(intent) ?: return
                AutomationIslandController.show(payload)
            }
            ACTION_DISMISS_ISLAND -> {
                val id = intent.getStringExtra(EXTRA_ID)
                AutomationIslandController.dismiss(id)
            }
            ACTION_SET_OVERLAY_ENABLED -> {
                val desired = if (intent.hasExtra(EXTRA_ENABLED)) {
                    intent.getBooleanExtra(EXTRA_ENABLED, true)
                } else {
                    !OverlayPreferences.isOverlayEnabled(context)
                }
                OverlayPreferences.setOverlayEnabled(context, desired)
                if (desired && !DotAccessibilityService.isServiceConnected.value) {
                    DotOverlayService.start(context)
                } else if (!desired) {
                    DotOverlayService.stop(context)
                }
            }
        }
    }

    companion object {
        const val ACTION_SHOW_ISLAND = "ca.saboor.larpdot.ACTION_SHOW_ISLAND"
        const val ACTION_DISMISS_ISLAND = "ca.saboor.larpdot.ACTION_DISMISS_ISLAND"
        const val ACTION_SET_OVERLAY_ENABLED = "ca.saboor.larpdot.ACTION_SET_OVERLAY_ENABLED"

        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SUBTITLE = "subtitle"
        const val EXTRA_BADGE = "badge"
        const val EXTRA_PROGRESS = "progress"
        const val EXTRA_PROGRESS_MAX = "progress_max"
        const val EXTRA_ACCENT = "accent"
        const val EXTRA_DURATION_MS = "duration_ms"
        const val EXTRA_ENABLED = "enabled"

        private val SAFE_ID_REGEX = Regex("[^a-zA-Z0-9_-]")
        private const val MAX_DURATION_MS = 24L * 60L * 60L * 1000L

        internal fun sanitizeId(raw: String?): String =
            raw?.trim()
                ?.replace(SAFE_ID_REGEX, "_")
                ?.take(48)
                ?.takeIf(String::isNotEmpty)
                ?: "default"

        internal fun parseAccentColor(rawHex: String?, rawInt: Int?): Int? {
            if (rawInt != null && rawInt != 0) return rawInt
            val hex = rawHex?.trim()?.takeIf(String::isNotEmpty) ?: return null
            val normalized = if (hex.startsWith("#")) hex else "#$hex"
            if (normalized.length != 7 && normalized.length != 9) return null
            val parsed = normalized.substring(1).toLongOrNull(16) ?: return null
            return if (normalized.length == 7) {
                (0xFF000000L or parsed).toInt()
            } else {
                parsed.toInt()
            }
        }

        internal fun parseShowFields(
            id: String?,
            title: String?,
            subtitle: String?,
            badge: String?,
            progress: Int?,
            progressMax: Int?,
            accentHex: String?,
            accentInt: Int?,
            durationMs: Long,
        ): AutomationIslandPayload? {
            val cleanTitle = title?.trim()?.take(120)?.takeIf(String::isNotEmpty) ?: return null
            val cleanSubtitle = subtitle?.trim()?.take(200)?.takeIf(String::isNotEmpty)
            val cleanBadge = badge?.trim()?.take(24)?.takeIf(String::isNotEmpty)
            val resolvedMax = when {
                progressMax != null && progressMax > 0 -> progressMax
                progress != null -> 100
                else -> null
            }
            val resolvedProgress = if (progress != null && resolvedMax != null) {
                progress.coerceIn(0, resolvedMax)
            } else null
            return AutomationIslandPayload(
                id = sanitizeId(id),
                title = cleanTitle,
                subtitle = cleanSubtitle,
                badge = cleanBadge,
                progress = resolvedProgress,
                progressMax = resolvedMax,
                accentColor = parseAccentColor(accentHex, accentInt),
                durationMs = durationMs.coerceIn(0L, MAX_DURATION_MS),
            )
        }

        private fun parseShowIntent(intent: Intent): AutomationIslandPayload? {
            val hasProgress = intent.hasExtra(EXTRA_PROGRESS)
            val hasMax = intent.hasExtra(EXTRA_PROGRESS_MAX)
            val accentInt = if (intent.hasExtra(EXTRA_ACCENT)) {
                runCatching { intent.getIntExtra(EXTRA_ACCENT, 0) }.getOrNull()?.takeIf { it != 0 }
            } else null
            return parseShowFields(
                id = intent.getStringExtra(EXTRA_ID),
                title = intent.getStringExtra(EXTRA_TITLE),
                subtitle = intent.getStringExtra(EXTRA_SUBTITLE),
                badge = intent.getStringExtra(EXTRA_BADGE),
                progress = if (hasProgress) intent.getIntExtra(EXTRA_PROGRESS, 0) else null,
                progressMax = if (hasMax) intent.getIntExtra(EXTRA_PROGRESS_MAX, 100) else null,
                accentHex = intent.getStringExtra(EXTRA_ACCENT),
                accentInt = accentInt,
                durationMs = intent.getLongExtra(EXTRA_DURATION_MS, 0L),
            )
        }
    }
}

internal object AutomationIslandController {
    private const val KEY_PREFIX = "automation_"
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    // Broadcasts, taps and dismiss callbacks all run on the main thread.
    private val activeKeys = mutableMapOf<String, Runnable?>()

    fun keyFor(id: String): String = "$KEY_PREFIX${AutomationBroadcastReceiver.sanitizeId(id)}"

    fun show(payload: AutomationIslandPayload) {
        val key = keyFor(payload.id)
        cancelPendingDismiss(key)
        val info = NotificationActivityInfo(
            key = key,
            packageName = "ca.saboor.larpdot",
            appName = "Automation",
            title = payload.title,
            text = payload.subtitle,
            kind = NotificationActivityKind.LIVE_UPDATE,
            progress = payload.progress,
            progressMax = payload.progressMax,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = false,
            postedAtMillis = System.currentTimeMillis(),
            contentIntent = null,
            actions = emptyList(),
            notificationColor = payload.accentColor ?: Color.parseColor("#4CAF50"),
            shortCriticalText = payload.badge,
        )
        NotificationActivityState.postSystemActivity(info)
        if (payload.durationMs > 0L) {
            val runnable = Runnable { dismiss(payload.id) }
            activeKeys[key] = runnable
            mainHandler.postDelayed(runnable, payload.durationMs)
        } else {
            activeKeys[key] = null
        }
    }

    fun dismiss(id: String?) {
        if (id.isNullOrBlank() || id.trim() == "*") {
            val keys = activeKeys.keys.toList()
            keys.forEach { key ->
                cancelPendingDismiss(key)
                activeKeys.remove(key)
                NotificationActivityState.removeSystemActivity(key)
            }
            return
        }
        val key = keyFor(id)
        cancelPendingDismiss(key)
        activeKeys.remove(key)
        NotificationActivityState.removeSystemActivity(key)
    }

    private fun cancelPendingDismiss(key: String) {
        activeKeys[key]?.let { mainHandler.removeCallbacks(it) }
    }
}
