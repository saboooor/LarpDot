package ca.saboor.larpdot.service

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.text.format.DateFormat
import ca.saboor.larpdot.notification.NotificationActionUnlock
import java.util.Date
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal suspend fun watchPinned(c: Context, settings: ca.saboor.larpdot.notification.NotificationActivitySettings) {
    val clock = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(DateFormat.getTimeFormat(c).format(Date(now)))
            delay(60_000 - now % 60_000)
        }
    }
    try {
        combine(clock, SystemEventManager.placeholderData) { time, system ->
            listOfNotNull(time.takeIf { settings.pinnedClock }, system.batteryPercent?.takeIf {
                settings.pinnedBattery && (!settings.pinnedBatteryLowOnly || it <= settings.lowBatteryThresholdPercent)
            }?.let { "$it%" }).joinToString(" · ")
        }.distinctUntilChanged().collect { label ->
            publishGlance(IslandGlances.PINNED, label.takeIf(String::isNotEmpty)?.let {
                glance(IslandGlances.PINNED, "Status", "Clock & battery", it, it, 0)
            })
        }
    } finally { publishGlance(IslandGlances.PINNED, null) }
}

internal suspend fun watchLockIndicator() {
    var previouslyLocked = false
    try {
        ScreenStateTracker.isDeviceLocked.collectLatest { locked ->
            if (locked || previouslyLocked) {
                previouslyLocked = locked
                val label = if (locked) "Locked" else "Unlocked"
                publishGlance(IslandGlances.LOCK, glance(IslandGlances.LOCK, "Device", label, "", label, 0))
                if (!locked) { delay(2200); publishGlance(IslandGlances.LOCK, null) }
            }
        }
    } finally { publishGlance(IslandGlances.LOCK, null) }
}

internal object VerificationCards {
    private val adjacentCode = Regex("""(?i)\b(?:verification code|security code|login code|one[- ]time (?:code|password)|OTP|passcode)\s*(?:is\s*)?[:\-]?\s*(\d{4,8})\b|\b(\d{4,8})\s+(?:is\s+)?(?:your\s+)?(?:verification code|security code|login code|one[- ]time (?:code|password)|OTP|passcode)\b""")
    internal fun extract(text: String): String? = adjacentCode.find(text)?.let { it.groups[1]?.value ?: it.groups[2]?.value }
    private data class Code(val key: String, val posted: Long, val digits: String)
    private var current: Code? = null
    val displayCode = MutableStateFlow<String?>(null)
    private fun valid(c: Context, n: CustomNotification, now: Long, seconds: Int) =
        n.packageName != c.packageName && now - n.postedAt in 0 until seconds * 1000L &&
            !OverlayPreferences.isPackageBlacklisted(n.packageName) &&
            !ActivityMuteStore.isMutedOrSnoozed(n.key, n.packageName, n.channelId)

    suspend fun observe(c: Context, seconds: Int) {
        try {
            combine(CustomIslandNotifications.active, ActivityMuteStore.versionFlow, OverlayPreferences.blacklistedPackagesFlow,
                OverlayPreferences.appBlacklistEnabledFlow, OverlayPreferences.mutedNotificationChannelsFlow) { n, _, _, _, _ -> n }
                .collectLatest { all ->
                    val now = System.currentTimeMillis()
                    val newest = all.values.asSequence().filter { valid(c, it, now, seconds) }
                        .mapNotNull { n -> extract(n.title + " " + n.text)?.let { Code(n.key, n.postedAt, it) } }
                        .maxByOrNull { it.posted }
                    current = newest
                    displayCode.value = newest?.digits
                    publishGlance(IslandGlances.CODE, newest?.let { code ->
                        val n = all.getValue(code.key)
                        glance(IslandGlances.CODE, "Verification", "Verification code", "", "Code", n.postedAt, owner = n.packageName)
                    })
                    if (newest != null) {
                        delay((newest.posted + seconds * 1000L - System.currentTimeMillis()).coerceAtLeast(0))
                        current = null
                        displayCode.value = null
                        publishGlance(IslandGlances.CODE, null)
                    }
                }
        } finally { current = null; displayCode.value = null; publishGlance(IslandGlances.CODE, null) }
    }

    fun copy(c: Context, displayed: String?) {
        val selected = current ?: return
        if (displayed != selected.digits) return
        NotificationActionUnlock.run(c) {
            val n = CustomIslandNotifications.active.value[selected.key] ?: return@run
            val settings = OverlayPreferences.notificationActivitySettingsFlow.value
            if (selected != current || !OverlayPreferences.isEnabledFlow.value || !settings.enabled || !settings.verificationCodes || !valid(c, n, System.currentTimeMillis(), settings.codeTimeoutSeconds) ||
                c.getSystemService(KeyguardManager::class.java).isKeyguardLocked || extract(n.title + " " + n.text) != selected.digits) return@run
            c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Verification code", selected.digits).apply {
                description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
            })
        }
    }
}
