package ca.saboor.larpdot.service

import android.content.Context
import android.text.format.DateFormat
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
